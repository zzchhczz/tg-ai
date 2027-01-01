package main

import (
	"bufio"
	"context"
	"errors"
	"flag"
	"fmt"
	"io"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"strconv"
	"strings"
	"syscall"
	"time"

	"github.com/gotd/log/logzap"
	"github.com/gotd/td/telegram"
	"github.com/gotd/td/telegram/auth"
	"github.com/gotd/td/telegram/updates"
	"github.com/gotd/td/tg"
	"go.uber.org/zap"
	"go.uber.org/zap/zapcore"
)

// daemonEnv выставляется в дочернем процессе, чтобы отличить его от запуска
// в терминале.
const daemonEnv = "TGAI_DAEMON"

func main() {
	daemon := flag.Bool("daemon", false, "уйти в фон (не занимать консоль, не умирать от Ctrl+C/SSH)")
	sendCode := flag.Bool("code", false, "один раз попросить Telegram прислать код (без входа)")
	flag.Parse()

	if *daemon && os.Getenv(daemonEnv) == "" {
		if err := spawnDaemon(); err != nil {
			fmt.Fprintln(os.Stderr, "daemon:", err)
			os.Exit(1)
		}
		return
	}
	if *sendCode {
		if err := requestCode(); err != nil {
			fmt.Fprintln(os.Stderr, "code:", err)
			os.Exit(1)
		}
		return
	}

	cfg, err := Cfg.normalize()
	if err != nil {
		fmt.Fprintln(os.Stderr, "config:", err)
		os.Exit(1)
	}
	lg := newLogger(cfg)
	defer func() { _ = lg.Sync() }()

	ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer cancel()

	if err := run(ctx, cfg, lg); err != nil && !errors.Is(err, context.Canceled) {
		lg.Error("fatal", zap.Error(err))
		_ = lg.Sync()
		os.Exit(1)
	}
}

// ---------------- основной запуск ----------------

func run(ctx context.Context, cfg Config, lg *zap.Logger) error {
	if err := os.MkdirAll(cfg.SessionDir, 0o700); err != nil {
		return fmt.Errorf("session dir: %w", err)
	}
	sessionPath := filepath.Join(cfg.SessionDir, "session.json")
	_, statErr := os.Stat(sessionPath)
	hasSession := statErr == nil

	// Не запускаем второй экземпляр с тем же pid-файлом.
	if pid := readPid(cfg.PidFile); pid > 0 && pid != os.Getpid() && processAlive(pid) {
		return fmt.Errorf("уже запущен (pid %d); остановить: kill %d", pid, pid)
	}

	app := &App{
		cfg:     cfg,
		log:     lg,
		llm:     newLLM(cfg.OpenRouterKey, cfg.OpenRouterModel, cfg.OpenRouterBaseURL),
		peers:   newPeerCache(),
		groups:  make(map[int64]GroupConfig),
		chats:   make(map[int64]*chatState),
		learned: make(map[int64]*chatState),
		people:  make(map[int64]person),
		killed:  make(map[int64]bool),
		started: time.Now(),
	}
	app.setBaseCtx(ctx)
	for _, g := range cfg.Groups {
		app.groups[g.ID] = g
	}

	// Диспетчер gotd + менеджер апдейтов (нужен, иначе короткие апдейты
	// входящих в личке теряются) + крючок для локальных pts — как в
	// официальном examples/userbot.
	dispatcher := tg.NewUpdateDispatcher()
	dispatcher.OnNewMessage(app.handleNewMessage)
	dispatcher.OnNewChannelMessage(app.handleNewChannelMessage) // супергруппы

	updatesMgr := updates.New(updates.Config{
		Handler: dispatcher,
		Logger:  logzap.New(lg.Named("updates")),
	})

	client := newTelegramClient(cfg, lg, updatesMgr)
	app.api = client.API()

	// Пароль 2FA берётся из Cfg. Код спрашивается из stdin (первый вход).
	flow := auth.NewFlow(
		auth.Constant(cfg.Phone, cfg.Password, auth.CodeAuthenticatorFunc(promptCode)),
		auth.SendCodeOptions{},
	)

	lg.Info("starting",
		zap.String("session", sessionPath),
		zap.Bool("has_session", hasSession),
		zap.String("model", cfg.OpenRouterModel),
		zap.Duration("delay_min", cfg.DelayMin),
		zap.Duration("delay_max", cfg.DelayMax),
		zap.Int("private_chats", len(cfg.PrivateChats)),
		zap.Int("groups", len(cfg.Groups)),
		zap.Int("context_chats", len(cfg.ContextChats)))

	return client.Run(ctx, func(ctx context.Context) error {
		if err := client.Auth().IfNecessary(ctx, flow); err != nil {
			if !hasSession {
				return fmt.Errorf("auth: %w — если не спросило код, запусти один раз './tg-ai -code' и потом снова", err)
			}
			return fmt.Errorf("auth: %w", err)
		}

		self, err := client.Self(ctx)
		if err != nil {
			return fmt.Errorf("self: %w", err)
		}
		app.username = self.Username
		app.selfID = self.ID
		app.rememberUsersFromMap(map[int64]*tg.User{self.ID: self})
		lg.Info("logged in",
			zap.Int64("id", self.ID),
			zap.String("username", self.Username))

		if os.Getenv(daemonEnv) != "" {
			if err := os.WriteFile(cfg.PidFile, []byte(strconv.Itoa(os.Getpid())+"\n"), 0o644); err != nil {
				lg.Warn("can't write pid file", zap.Error(err))
			} else {
				defer func() { _ = os.Remove(cfg.PidFile) }()
				lg.Info("running in background", zap.Int("pid", os.Getpid()), zap.String("pid_file", cfg.PidFile))
			}
		}

		if err := app.peers.ScanDialogs(ctx, client.API()); err != nil {
			lg.Warn("scan dialogs failed", zap.Error(err))
		}
		app.learnChats(ctx)

		return updatesMgr.Run(ctx, client.API(), self.ID, updates.AuthOptions{
			IsBot: false,
			OnStart: func(context.Context) {
				lg.Info("listening for updates", zap.Int("allowed_private", len(cfg.PrivateChats)))
			},
		})
	})
}

func newTelegramClient(cfg Config, lg *zap.Logger, handler telegram.UpdateHandler) *telegram.Client {
	opts := telegram.Options{
		SessionStorage: &telegram.FileSessionStorage{Path: filepath.Join(cfg.SessionDir, "session.json")},
		UpdateHandler:  handler,
		// Прикидываемся официальным Telegram Desktop: та же DeviceModel/версия
		// в initConnection + транспорт tdesktop (obfuscated2, abridged).
		Device:   telegram.DeviceTDesktopWindows(),
		Resolver: telegram.TDesktopResolver(),
	}
	if lg != nil {
		opts.Logger = logzap.New(lg.Named("gotd"))
	}
	return telegram.NewClient(cfg.AppID, cfg.AppHash, opts)
}

// ---------------- режим -code: прислать код в Telegram ----------------

func requestCode() error {
	cfg, err := applyAppDefaults(Cfg)
	if err != nil {
		return err
	}
	if err := os.MkdirAll(cfg.SessionDir, 0o700); err != nil {
		return err
	}
	client := newTelegramClient(cfg, nil, nil)

	ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer cancel()

	return client.Run(ctx, func(ctx context.Context) error {
		if _, err := client.Auth().SendCode(ctx, cfg.Phone, auth.SendCodeOptions{}); err != nil {
			return fmt.Errorf("sendCode: %w", err)
		}
		fmt.Println("Код отправлен в Telegram (чат с Telegram, не SMS).")
		fmt.Println("Теперь запусти на сервере './tg-ai' (в SSH) или './tg-ai -daemon' — код спросит при входе.")
		return nil
	})
}

// applyAppDefaults — минимум настроек, нужный для -code, без полной проверки.
func applyAppDefaults(c Config) (Config, error) {
	if strings.TrimSpace(c.Phone) == "" {
		return c, errors.New("Cfg.Phone не заполнен")
	}
	if c.AppID == 0 {
		c.AppID = defaultAppID
	}
	if c.AppHash == "" {
		c.AppHash = defaultAppHash
	}
	if c.SessionDir == "" {
		c.SessionDir = "session"
	}
	return c, nil
}

// promptCode спрашивает код подтверждения из Telegram в терминале.
func promptCode(_ context.Context, _ *tg.AuthSentCode) (string, error) {
	fmt.Fprint(os.Stderr, "Telegram code (из чата с Telegram): ")
	line, err := bufio.NewReader(os.Stdin).ReadString('\n')
	if err != nil {
		return "", fmt.Errorf("не удалось прочитать код из терминала: %w", err)
	}
	return strings.TrimSpace(line), nil
}

// ---------------- фоновый режим ----------------

// spawnDaemon перезапускает себя отвязанным от терминала (setsid, devnull
// на stdin/stdout/stderr) и возвращает управление SSH. Ребёнок пишет лог в
// Cfg.LogFile и pid в Cfg.PidFile. Ctrl+C/закрытие SSH его не убивают.
func spawnDaemon() error {
	exe, err := os.Executable()
	if err != nil {
		return err
	}
	devnull, err := os.OpenFile(os.DevNull, os.O_RDWR, 0)
	if err != nil {
		return err
	}
	defer func() { _ = devnull.Close() }()

	cmd := exec.Command(exe)
	cmd.Env = append(os.Environ(), daemonEnv+"=1")
	cmd.Stdin = devnull
	cmd.Stdout = devnull
	cmd.Stderr = devnull
	cmd.SysProcAttr = &syscall.SysProcAttr{Setsid: true}
	if err := cmd.Start(); err != nil {
		return err
	}
	pid := cmd.Process.Pid
	_ = cmd.Process.Release()

	time.Sleep(700 * time.Millisecond)
	if !processAlive(pid) {
		return fmt.Errorf("процесс не стартовал — смотри %s", logFilePath(Cfg))
	}

	fmt.Printf("tg-ai ушёл в фон: pid %d\n", pid)
	fmt.Printf("лог:  tail -f %s\n", logFilePath(Cfg))
	fmt.Printf("стоп: kill %d\n", pid)
	return nil
}

func logFilePath(c Config) string {
	if c.LogFile != "" {
		return c.LogFile
	}
	return "tg-ai.log"
}

func readPid(path string) int {
	b, err := os.ReadFile(path)
	if err != nil {
		return 0
	}
	pid, err := strconv.Atoi(strings.TrimSpace(string(b)))
	if err != nil {
		return 0
	}
	return pid
}

func processAlive(pid int) bool {
	if pid <= 0 {
		return false
	}
	err := syscall.Kill(pid, 0)
	return err == nil || errors.Is(err, syscall.EPERM)
}

// ---------------- логи ----------------

// newLogger пишет в консоль (stderr) и в Cfg.LogFile с ротацией по размеру.
func newLogger(cfg Config) *zap.Logger {
	lvl := zap.NewAtomicLevelAt(zap.InfoLevel)
	if err := lvl.UnmarshalText([]byte(cfg.LogLevel)); err != nil {
		lvl.SetLevel(zap.InfoLevel)
	}

	enc := zap.NewDevelopmentEncoderConfig()
	enc.EncodeTime = zapcore.ISO8601TimeEncoder
	enc.EncodeLevel = zapcore.CapitalLevelEncoder
	enc.ConsoleSeparator = " "

	fileWriter := openLogWriter(cfg.LogFile)
	fileCore := zapcore.NewCore(zapcore.NewConsoleEncoder(enc), zapcore.AddSync(fileWriter), lvl)
	stderrCore := zapcore.NewCore(zapcore.NewConsoleEncoder(enc), zapcore.Lock(os.Stderr), lvl)

	lg := zap.New(zapcore.NewTee(fileCore, stderrCore))
	if os.Getenv(daemonEnv) != "" {
		// В фоне stderr уходит в /dev/null, не дублируем.
		lg = zap.New(fileCore)
	}
	return lg
}

func openLogWriter(path string) io.Writer {
	if path == "" {
		return io.Discard
	}
	if info, err := os.Stat(path); err == nil && info.Size() > 5<<20 {
		_ = os.Rename(path, path+".old")
	}
	f, err := os.OpenFile(path, os.O_CREATE|os.O_APPEND|os.O_WRONLY, 0o644)
	if err != nil {
		return os.Stderr
	}
	return f
}
