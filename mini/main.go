// tg-ai-mini — микро-версия Telegram-автоответчика для Termux.
// Один файл, один бинарник: личка → OpenRouter → «печатает…» → ответ.
//
//	cd tg-ai-mini && go mod tidy && go build -o tg-ai-mini .
//	termux-wake-lock
//	./tg-ai-mini
package main

import (
	"bufio"
	"bytes"
	"context"
	crand "crypto/rand"
	"encoding/base64"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math"
	mrand "math/rand/v2"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/gotd/log/logzap"
	"github.com/gotd/td/telegram"
	"github.com/gotd/td/telegram/auth"
	"github.com/gotd/td/telegram/downloader"
	"github.com/gotd/td/telegram/updates"
	"github.com/gotd/td/tg"
	"github.com/gotd/td/tgerr"
	"go.uber.org/zap"
)

// ============================ НАСТРОЙКИ ============================
const (
	phone    = "+79991234567" // номер в международном формате
	password = "пароль-2FA"   // пароль двухфакторной аутентификации
	apiKey   = "sk-or-v1-..." // ключ OpenRouter

	sessionDir = "session" // тут будет session.json после входа
)

// Кому отвечать (id из лога: incoming {"chat": 123456789}).
// Пусто = отвечать ВСЕМ в личке и в обычных группах (удобно для теста).
var allow = map[int64]bool{}

// ---------- Модель и её параметры ----------
type chatSettings struct {
	Model             string  // id модели на OpenRouter
	Temperature       float64 // 0 = не отправлять (дефолт модели)
	TopP              float64 // 0 = не отправлять; 0..1
	TopK              int     // 0 = не отправлять
	MinP              float64 // 0 = не отправлять
	PresencePenalty   float64 // 0 = не отправлять
	FrequencyPenalty  float64 // 0 = не отправлять
	RepetitionPenalty float64 // 0 = не отправлять
	MaxTokens         int     // длина ответа
	HistoryLimit      int     // сколько последних сообщений чата давать модели

	SupportsImages bool // модель видит картинки? true → шлём фото из чата (deepseek v4.1 flash умеет; для текстовых моделей — false)
	MaxImageBytes  int  // потолок размера фото, байт

	// Режим рассуждения: "off" (выкл) | "low" | "medium" | "high" | "max"
	// (для моделей, которые умеют думать; рассуждение не попадает в ответ)
	Reasoning string

	LearnPeople  bool // добавлять в промпт «кто есть кто» из studyChats
	MaxPeople    int  // сколько людей перечислять в промпте (0 = все)
	StyleSamples int  // сколько моих сообщений из studyChats брать как пример стиля
}

var settings = chatSettings{
	Model:             "deepseek/deepseek-v4.1-flash",
	Temperature:       0.85,
	TopP:              0,
	TopK:              0,
	MinP:              0,
	PresencePenalty:   0,
	FrequencyPenalty:  0,
	RepetitionPenalty: 0,
	MaxTokens:         250,
	HistoryLimit:      10,
	SupportsImages:    true,
	MaxImageBytes:     5 << 20,
	Reasoning:         "off",
	LearnPeople:       true,
	MaxPeople:         40,
	StyleSamples:      60,
}

// Чаты, которые изучить при старте: мои сообщения → примеры стиля (в промпт),
// участники → «кто есть кто». Last — сколько последних сообщений прочитать.
// id чата — из лога: incoming {"chat": ...} (группа/супергруппа — с минусом).
var studyChats = []studyChat{
	// {ChatID: 123456789, Last: 200},       // личка с кем-то
	// {ChatID: -1001234567890, Last: 300},  // супергруппа
}

type studyChat struct {
	ChatID int64
	Last   int
}

// Системный промпт (персона). Пусто = встроенный prompt ниже.
var systemPrompt = ""

// Доп. промпт: доклеивается в конец системного (после выученного контекста).
// Например: "Если спрашивают про работу — говори, что уточню позже."
var extraPrompt = ""

// ---------- Тайминги и лимиты ----------
var (
	delayMin     = 10 * time.Second // случайная задержка перед ответом
	delayMax     = 3 * time.Minute
	typingMinCPS = 2.5 // символов/сек в «печатает…»
	typingMaxCPS = 5.0
	maxTyping    = 60 * time.Second
	minGap       = 20 * time.Second // пауза между любыми отправками
	maxPerHour   = 15               // ответов в час
)

// Встроенный системный промпт (используется, если systemPrompt пуст).
const prompt = `Ты — я, владелец этого Telegram-аккаунта. Ты не ИИ, не бот, не ассистент и не помощник: ты просто я и переписываюсь с людьми в мессенджере.

Стиль: по-русски, коротко и разговорно, как живой человек. Обычно 1–2 предложения. Без markdown, списков, канцелярита и фраз вроде «Чем могу помочь?». Можно с маленькой буквы и со сленгом.

Правила:
- Никогда не говори, что ты ИИ, бот, языковая модель, помощник или автоответчик; не упоминай, что отвечаешь автоматически. Если спрашивают напрямую — отшутись или скажи «это я».
- Не придумывай факты обо мне: не знаешь — «не уверен», «позже гляну».
- Не обещай от моего имени действий (переводы, покупки, встречи): «уточню позже».
- Про деньги и срочное — уклончиво: «сейчас не могу нормально ответить, напиши чуть позже».`

const maxReplyLen = 2000

// ===================================================================

type histMsg struct {
	Role  string // "user" | "assistant"
	Text  string
	Image string // data:image/...;base64,... — только для входящих с фото
}

type chatState struct {
	cancel  context.CancelFunc
	history []histMsg
}

type app struct {
	lg    *zap.Logger
	api   *tg.Client
	dl    *downloader.Downloader
	peers map[int64]tg.InputPeerClass // chatID -> InputPeer
	root  context.Context

	mu       sync.Mutex
	chats    map[int64]*chatState
	people   map[int64]string // id → "Имя (id 123, @ник)"
	style    []string         // мои сообщения из studyChats
	ctxBlock string           // готовый блок контекста для промпта

	sendMu   sync.Mutex
	lastSent time.Time
	sentAt   []time.Time

	killedMu sync.Mutex
	killed   map[int64]bool
}

func main() {
	lg, _ := zap.NewDevelopment()
	defer func() { _ = lg.Sync() }()

	ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer cancel()

	if err := run(ctx, lg); err != nil && !errors.Is(err, context.Canceled) {
		fmt.Fprintln(os.Stderr, "\nошибка:", err)
		os.Exit(1)
	}
}

func run(ctx context.Context, lg *zap.Logger) error {
	if err := os.MkdirAll(sessionDir, 0o700); err != nil {
		return err
	}
	a := &app{
		lg:     lg,
		dl:     downloader.NewDownloader(),
		peers:  make(map[int64]tg.InputPeerClass),
		chats:  make(map[int64]*chatState),
		people: make(map[int64]string),
		killed: make(map[int64]bool),
		root:   ctx,
	}

	dispatcher := tg.NewUpdateDispatcher()
	dispatcher.OnNewMessage(a.onNewMessage)

	upd := updates.New(updates.Config{
		Handler: dispatcher,
		Logger:  logzap.New(lg.Named("updates")),
	})

	client := telegram.NewClient(2040, "b18441a1ff607e10a989891a5462e627", telegram.Options{
		Logger:         logzap.New(lg.Named("gotd")),
		SessionStorage: &telegram.FileSessionStorage{Path: filepath.Join(sessionDir, "session.json")},
		UpdateHandler:  upd,
		// прикидываемся официальным Telegram Desktop
		Device:   telegram.DeviceTDesktopWindows(),
		Resolver: telegram.TDesktopResolver(),
	})
	a.api = client.API()

	flow := auth.NewFlow(
		auth.Constant(phone, password, auth.CodeAuthenticatorFunc(promptCode)),
		auth.SendCodeOptions{},
	)

	return client.Run(ctx, func(ctx context.Context) error {
		if err := client.Auth().IfNecessary(ctx, flow); err != nil {
			return fmt.Errorf("вход: %w", err)
		}
		self, err := client.Self(ctx)
		if err != nil {
			return fmt.Errorf("self: %w", err)
		}
		lg.Info("вошли в аккаунт",
			zap.Int64("id", self.ID),
			zap.String("username", self.Username),
			zap.Int("allow", len(allow)))
		lg.Info("настройки",
			zap.String("модель", settings.Model),
			zap.String("рассуждение", settings.Reasoning),
			zap.Bool("видит_картинки", settings.SupportsImages),
			zap.Float64("temperature", settings.Temperature),
			zap.Float64("top_p", settings.TopP),
			zap.Int("max_tokens", settings.MaxTokens),
			zap.Int("история", settings.HistoryLimit))
		if len(allow) == 0 {
			lg.Warn("allow пуст: отвечаю ВСЕМ в личке и обычным группам (для теста ок)")
		}

		a.scanDialogs(ctx) // access hash'и последних диалогов

		// Изучаем указанные чаты: стиль + люди → в промпт.
		a.study(ctx)
		lg.Info("контекст изучен",
			zap.Int("моих_сообщений", len(a.style)),
			zap.Int("людей", len(a.people)))

		return upd.Run(ctx, client.API(), self.ID, updates.AuthOptions{
			IsBot: false,
			OnStart: func(context.Context) {
				lg.Info("слушаю входящие… (Ctrl+C — стоп)")
			},
		})
	})
}

func promptCode(_ context.Context, _ *tg.AuthSentCode) (string, error) {
	fmt.Fprint(os.Stderr, "Код из Telegram (чат с Telegram, не SMS): ")
	line, err := bufio.NewReader(os.Stdin).ReadString('\n')
	if err != nil {
		return "", err
	}
	return strings.TrimSpace(line), nil
}

// ---------------- изучение чатов ----------------

func (a *app) study(ctx context.Context) {
	for _, sc := range studyChats {
		limit := sc.Last
		if limit <= 0 {
			limit = 100
		}
		peer, ok := a.peer(ctx, sc.ChatID)
		if !ok {
			a.lg.Warn("study: чат не найден (напиши в него разок или открой в Telegram)",
				zap.Int64("chat", sc.ChatID))
			continue
		}
		hist, err := a.api.MessagesGetHistory(ctx, &tg.MessagesGetHistoryRequest{
			Peer:  peer,
			Limit: limit,
		})
		if err != nil {
			a.lg.Warn("study: getHistory", zap.Int64("chat", sc.ChatID), zap.Error(err))
			continue
		}
		var msgs []tg.MessageClass
		var users []tg.UserClass
		switch h := hist.(type) {
		case *tg.MessagesMessages:
			msgs, users = h.Messages, h.Users
		case *tg.MessagesMessagesSlice:
			msgs, users = h.Messages, h.Users
		case *tg.MessagesChannelMessages:
			msgs, users = h.Messages, h.Users
		}
		a.rememberUserClasses(users)

		mine, total := 0, 0
		for _, mc := range msgs {
			m, ok := mc.(*tg.Message)
			if !ok {
				continue
			}
			text := strings.TrimSpace(m.Message)
			if text == "" {
				continue // медиа без подписи не даёт стиля
			}
			total++
			if m.Out {
				mine++
				a.addStyleSample(text)
			}
		}
		a.lg.Info("study: чат изучен",
			zap.Int64("chat", sc.ChatID),
			zap.Int("прочитано", limit),
			zap.Int("сообщений", total),
			zap.Int("моих", mine))
	}
	a.ctxBlock = a.buildContextBlock()
}

func (a *app) addStyleSample(text string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	a.style = append(a.style, text)
	if n := settings.StyleSamples; n > 0 && len(a.style) > n {
		a.style = a.style[len(a.style)-n:]
	}
}

// buildContextBlock собирает блок для промпта: примеры моей речи + люди.
func (a *app) buildContextBlock() string {
	a.mu.Lock()
	defer a.mu.Unlock()

	var b strings.Builder
	if len(a.style) > 0 {
		b.WriteString("[Как я пишу — мои реальные сообщения, подражай этому стилю:]\n")
		for _, s := range a.style {
			s = strings.ReplaceAll(strings.TrimSpace(s), "\n", " ")
			if s == "" {
				continue
			}
			if r := []rune(s); len(r) > 200 {
				s = string(r[:200]) + "…"
			}
			b.WriteString("- «" + s + "»\n")
		}
	}
	if settings.LearnPeople && len(a.people) > 0 {
		names := make([]string, 0, len(a.people))
		for _, v := range a.people {
			names = append(names, v)
		}
		sort.Strings(names)
		if n := settings.MaxPeople; n > 0 && len(names) > n {
			names = names[:n]
		}
		b.WriteString("\n[Люди, с которыми я общаюсь:]\n")
		for _, n := range names {
			b.WriteString("- " + n + "\n")
		}
	}
	return strings.TrimSpace(b.String())
}

// systemPromptText = системный промпт + выученный контекст + доп. промпт.
func (a *app) systemPromptText() string {
	base := systemPrompt
	if strings.TrimSpace(base) == "" {
		base = prompt
	}
	var b strings.Builder
	b.WriteString(strings.TrimSpace(base))
	if a.ctxBlock != "" {
		b.WriteString("\n\n")
		b.WriteString(a.ctxBlock)
	}
	if extra := strings.TrimSpace(extraPrompt); extra != "" {
		b.WriteString("\n\n")
		b.WriteString(extra)
	}
	return b.String()
}

// ---------------- входящие ----------------

func (a *app) onNewMessage(ctx context.Context, e tg.Entities, u *tg.UpdateNewMessage) error {
	msg, ok := u.Message.(*tg.Message)
	if !ok {
		return nil
	}
	a.rememberEntities(e)

	chatID, ok := peerToChatID(msg.PeerID)
	if !ok {
		return nil
	}

	// Мои сообщения (с телефона): /stop и /start глушат/включают бота.
	if msg.Out {
		cmd := strings.ToLower(strings.TrimSpace(msg.Message))
		if strings.HasPrefix(cmd, "/stop") {
			a.killedMu.Lock()
			a.killed[chatID] = true
			a.killedMu.Unlock()
			a.lg.Info("заглушил чат", zap.Int64("chat", chatID))
		} else if strings.HasPrefix(cmd, "/start") {
			a.killedMu.Lock()
			delete(a.killed, chatID)
			a.killedMu.Unlock()
			a.lg.Info("включил чат", zap.Int64("chat", chatID))
		}
		return nil
	}

	if len(allow) > 0 && !allow[chatID] {
		return nil
	}
	if user := e.Users[chatID]; user != nil && user.Bot {
		return nil
	}
	if a.isKilled(chatID) {
		return nil
	}

	text := strings.TrimSpace(msg.Message)
	image := ""
	if settings.SupportsImages {
		image = a.downloadImage(ctx, msg)
	}
	if text == "" && image == "" {
		return nil // не текст и не картинка — пропускаем
	}
	if text == "" {
		text = "[прислали фото без подписи]"
	}

	a.appendHistory(chatID, histMsg{Role: "user", Text: text, Image: image})
	a.lg.Info("incoming",
		zap.Int64("chat", chatID),
		zap.Bool("фото", image != ""),
		zap.String("text", text))

	a.scheduleReply(chatID)
	return nil
}

func (a *app) isKilled(chatID int64) bool {
	a.killedMu.Lock()
	defer a.killedMu.Unlock()
	return a.killed[chatID]
}

func (a *app) scheduleReply(chatID int64) {
	ctx, cancel := context.WithCancel(a.root)

	a.mu.Lock()
	st := a.stateLocked(chatID)
	if st.cancel != nil {
		st.cancel()
	}
	st.cancel = cancel
	a.mu.Unlock()

	go func() {
		defer cancel()
		a.reply(ctx, chatID)
	}()
}

func (a *app) reply(ctx context.Context, chatID int64) {
	// 1. Случайная пауза.
	delay := randomDelay(delayMin, delayMax)
	a.lg.Info("ответ через", zap.Int64("chat", chatID), zap.Duration("delay", delay))
	if !sleepCtx(ctx, delay) {
		return
	}

	peer, ok := a.peer(ctx, chatID)
	if !ok {
		a.lg.Warn("не знаю access hash — напиши в этот чат ещё раз", zap.Int64("chat", chatID))
		return
	}

	// 2. OpenRouter.
	llmCtx, cancelLLM := context.WithTimeout(ctx, 120*time.Second)
	text, usage, err := a.ask(llmCtx, a.history(chatID))
	cancelLLM()
	if err != nil {
		if ctx.Err() == nil {
			a.lg.Error("openrouter", zap.Int64("chat", chatID), zap.Error(err))
		}
		return
	}
	text = sanitize(text)
	if text == "" {
		a.lg.Warn("модель вернула пустой ответ", zap.Int64("chat", chatID))
		return
	}

	// 3. Медленное «печатает…».
	if err := a.simulateTyping(ctx, peer, text); err != nil {
		return
	}

	// 4. Лимиты и пауза.
	if err := a.acquireSlot(ctx); err != nil {
		a.lg.Warn("пропуск отправки", zap.Int64("chat", chatID), zap.Error(err))
		return
	}

	// 5. Отправка.
	msgID, err := a.send(ctx, peer, text)
	if err != nil {
		a.lg.Error("send", zap.Int64("chat", chatID), zap.Error(err))
		return
	}
	a.noteSent()
	a.appendHistory(chatID, histMsg{Role: "assistant", Text: text})
	a.lg.Info("ответил",
		zap.Int64("chat", chatID),
		zap.Int("id", msgID),
		zap.String("text", text),
		zap.Int("prompt_tokens", usage.promptTokens),
		zap.Int("completion_tokens", usage.completionTokens),
		zap.Float64("cost_usd", usage.cost))
}

// ---------------- картинки ----------------

// downloadImage достаёт фото из сообщения (сжатое фото или картинка файлом)
// и возвращает data URL для vision-модели. Пусто — нет картинки / не вышло.
func (a *app) downloadImage(ctx context.Context, msg *tg.Message) string {
	maxBytes := int64(settings.MaxImageBytes)
	if maxBytes <= 0 {
		maxBytes = 5 << 20
	}

	var loc tg.InputFileLocationClass
	switch media := msg.Media.(type) {
	case *tg.MessageMediaPhoto:
		photo, ok := media.Photo.(*tg.Photo)
		if !ok {
			return ""
		}
		// самый крупный PhotoSize, влезающий в лимит
		best := ""
		bestArea := -1
		for _, sc := range photo.Sizes {
			ps, is := sc.(*tg.PhotoSize)
			if !is || ps.Size <= 0 || int64(ps.Size) > maxBytes {
				continue
			}
			if area := ps.W * ps.H; area > bestArea {
				bestArea, best = area, ps.Type
			}
		}
		if best == "" {
			return ""
		}
		loc = &tg.InputPhotoFileLocation{
			ID:            photo.ID,
			AccessHash:    photo.AccessHash,
			FileReference: photo.FileReference,
			ThumbSize:     best,
		}
	case *tg.MessageMediaDocument:
		doc, ok := media.Document.(*tg.Document)
		if !ok {
			return ""
		}
		// фото «файлом» (без сжатия): document с mime image/*
		if !strings.HasPrefix(doc.MimeType, "image/") || doc.Size <= 0 || doc.Size > maxBytes {
			return ""
		}
		loc = &tg.InputDocumentFileLocation{
			ID:            doc.ID,
			AccessHash:    doc.AccessHash,
			FileReference: doc.FileReference,
		}
	default:
		return ""
	}

	var buf bytes.Buffer
	dlCtx, cancel := context.WithTimeout(ctx, 60*time.Second)
	defer cancel()
	if _, err := a.dl.Download(a.api, loc).Stream(dlCtx, &buf); err != nil {
		a.lg.Warn("скачать фото не вышло", zap.Error(err))
		return ""
	}
	if buf.Len() == 0 || int64(buf.Len()) > maxBytes {
		return ""
	}
	mime := http.DetectContentType(buf.Bytes())
	if !strings.HasPrefix(mime, "image/") {
		return ""
	}
	return "data:" + mime + ";base64," + base64.StdEncoding.EncodeToString(buf.Bytes())
}

// ---------------- «печатает…», лимиты, отправка ----------------

func (a *app) simulateTyping(ctx context.Context, peer tg.InputPeerClass, text string) error {
	cps := typingMinCPS + randFloat()*(typingMaxCPS-typingMinCPS)
	dur := time.Duration(float64(len([]rune(text))) / cps * float64(time.Second))
	if dur < 3*time.Second {
		dur = 3 * time.Second
	}
	if maxTyping > 0 && dur > maxTyping {
		dur = maxTyping
	}
	deadline := time.Now().Add(dur)
	for {
		if _, err := a.api.MessagesSetTyping(ctx, &tg.MessagesSetTypingRequest{
			Peer:   peer,
			Action: &tg.SendMessageTypingAction{},
		}); err != nil && ctx.Err() != nil {
			return ctx.Err()
		}
		remaining := time.Until(deadline)
		if remaining <= 0 {
			return nil
		}
		if !sleepCtx(ctx, minDuration(remaining, 4*time.Second)) {
			return ctx.Err()
		}
	}
}

func (a *app) acquireSlot(ctx context.Context) error {
	a.sendMu.Lock()
	defer a.sendMu.Unlock()

	now := time.Now()
	a.sentAt = pruneOlder(a.sentAt, now.Add(-time.Hour))
	if len(a.sentAt) >= maxPerHour {
		return fmt.Errorf("лимит %d в час исчерпан", maxPerHour)
	}
	if minGap > 0 && !a.lastSent.IsZero() {
		if wait := minGap - now.Sub(a.lastSent); wait > 0 {
			if !sleepCtx(ctx, wait) {
				return ctx.Err()
			}
		}
	}
	return nil
}

func (a *app) noteSent() {
	a.sendMu.Lock()
	defer a.sendMu.Unlock()
	now := time.Now()
	a.lastSent = now
	a.sentAt = append(pruneOlder(a.sentAt, now.Add(-time.Hour)), now)
}

func (a *app) send(ctx context.Context, peer tg.InputPeerClass, text string) (int, error) {
	req := &tg.MessagesSendMessageRequest{
		Peer:     peer,
		Message:  text,
		RandomID: randInt64(),
	}
	for attempt := 0; attempt < 3; attempt++ {
		res, err := a.api.MessagesSendMessage(ctx, req)
		if err == nil {
			return messageIDFromUpdates(res), nil
		}
		if wait, isFlood := tgerr.AsFloodWait(err); isFlood && attempt < 2 {
			wait += 2 * time.Second
			a.lg.Warn("FLOOD_WAIT", zap.Duration("wait", wait))
			if !sleepCtx(ctx, wait) {
				return 0, ctx.Err()
			}
			continue
		}
		return 0, err
	}
	return 0, errors.New("send: попытки кончились")
}

func messageIDFromUpdates(u tg.UpdatesClass) int {
	switch v := u.(type) {
	case *tg.Updates:
		for _, item := range v.Updates {
			if id, ok := item.(*tg.UpdateMessageID); ok {
				return id.ID
			}
		}
	case *tg.UpdateShortSentMessage:
		return v.ID
	}
	return 0
}

// ---------------- peers / история ----------------

func peerToChatID(peer tg.PeerClass) (int64, bool) {
	switch p := peer.(type) {
	case *tg.PeerUser:
		return p.UserID, true
	case *tg.PeerChannel:
		return -(int64(1_000_000_000_000) + p.ChannelID), true
	case *tg.PeerChat:
		return -p.ChatID, true
	}
	return 0, false
}

func formatUser(u *tg.User) string {
	name := strings.TrimSpace(u.FirstName + " " + u.LastName)
	if name == "" {
		name = u.Username
	}
	if name == "" {
		name = fmt.Sprintf("id%d", u.ID)
	}
	s := fmt.Sprintf("%s (id %d", name, u.ID)
	if u.Username != "" {
		s += ", @" + u.Username
	}
	return s + ")"
}

func (a *app) rememberEntities(e tg.Entities) {
	a.mu.Lock()
	defer a.mu.Unlock()
	for id, u := range e.Users {
		if u == nil {
			continue
		}
		if !u.Min && u.AccessHash != 0 {
			a.peers[id] = &tg.InputPeerUser{UserID: id, AccessHash: u.AccessHash}
		}
		a.people[id] = formatUser(u)
	}
	for id, ch := range e.Chats {
		if ch != nil {
			a.peers[-id] = &tg.InputPeerChat{ChatID: id}
		}
	}
	for id, ch := range e.Channels {
		if ch != nil && !ch.Min && ch.AccessHash != 0 {
			a.peers[-(int64(1_000_000_000_000) + id)] = &tg.InputPeerChannel{ChannelID: id, AccessHash: ch.AccessHash}
		}
	}
}

func (a *app) rememberUserClasses(users []tg.UserClass) {
	a.mu.Lock()
	defer a.mu.Unlock()
	for _, uc := range users {
		if u, ok := uc.(*tg.User); ok && u.ID != 0 {
			a.people[u.ID] = formatUser(u)
			if u.AccessHash != 0 {
				a.peers[u.ID] = &tg.InputPeerUser{UserID: u.ID, AccessHash: u.AccessHash}
			}
		}
	}
}

func (a *app) peer(ctx context.Context, chatID int64) (tg.InputPeerClass, bool) {
	a.mu.Lock()
	p, ok := a.peers[chatID]
	a.mu.Unlock()
	if ok {
		return p, true
	}
	a.scanDialogs(ctx)
	a.mu.Lock()
	p, ok = a.peers[chatID]
	a.mu.Unlock()
	return p, ok
}

func (a *app) scanDialogs(ctx context.Context) {
	res, err := a.api.MessagesGetDialogs(ctx, &tg.MessagesGetDialogsRequest{
		OffsetPeer: &tg.InputPeerEmpty{},
		Limit:      100,
	})
	if err != nil {
		a.lg.Warn("getDialogs", zap.Error(err))
		return
	}
	var users []tg.UserClass
	var chats []tg.ChatClass
	switch d := res.(type) {
	case *tg.MessagesDialogs:
		users, chats = d.Users, d.Chats
	case *tg.MessagesDialogsSlice:
		users, chats = d.Users, d.Chats
	}
	a.rememberUserClasses(users)
	a.mu.Lock()
	defer a.mu.Unlock()
	for _, cc := range chats {
		switch c := cc.(type) {
		case *tg.Chat:
			a.peers[-c.ID] = &tg.InputPeerChat{ChatID: c.ID}
		case *tg.Channel:
			if c.AccessHash != 0 {
				a.peers[-(int64(1_000_000_000_000) + c.ID)] = &tg.InputPeerChannel{ChannelID: c.ID, AccessHash: c.AccessHash}
			}
		}
	}
}

func (a *app) stateLocked(chatID int64) *chatState {
	st, ok := a.chats[chatID]
	if !ok {
		st = &chatState{}
		a.chats[chatID] = st
	}
	return st
}

func (a *app) appendHistory(chatID int64, m histMsg) {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.stateLocked(chatID)
	st.history = append(st.history, m)
	if limit := settings.HistoryLimit * 2; limit > 0 && len(st.history) > limit {
		st.history = st.history[len(st.history)-limit:]
	}
}

func (a *app) history(chatID int64) []histMsg {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.chats[chatID]
	if st == nil {
		return nil
	}
	out := make([]histMsg, len(st.history))
	copy(out, st.history)
	if lim := settings.HistoryLimit; lim > 0 && len(out) > lim {
		out = out[len(out)-lim:]
	}
	return out
}

// ---------------- OpenRouter ----------------

type usageInfo struct {
	promptTokens     int
	completionTokens int
	cost             float64
}

// buildMessages: system + история; сообщения с картинкой — content-массивом.
func buildMessages(system string, history []histMsg) []map[string]any {
	out := make([]map[string]any, 0, len(history)+1)
	out = append(out, map[string]any{"role": "system", "content": system})
	for _, h := range history {
		if h.Image != "" {
			out = append(out, map[string]any{
				"role": h.Role,
				"content": []map[string]any{
					{"type": "text", "text": h.Text},
					{"type": "image_url", "image_url": map[string]any{"url": h.Image}},
				},
			})
		} else {
			out = append(out, map[string]any{"role": h.Role, "content": h.Text})
		}
	}
	return out
}

func (a *app) ask(ctx context.Context, history []histMsg) (string, usageInfo, error) {
	var u usageInfo
	payload := map[string]any{
		"model":    settings.Model,
		"messages": buildMessages(a.systemPromptText(), history),
		"usage":    map[string]any{"include": true},
	}
	if settings.Temperature > 0 {
		payload["temperature"] = settings.Temperature
	}
	if settings.TopP > 0 {
		payload["top_p"] = settings.TopP
	}
	if settings.TopK > 0 {
		payload["top_k"] = settings.TopK
	}
	if settings.MinP > 0 {
		payload["min_p"] = settings.MinP
	}
	if settings.PresencePenalty != 0 {
		payload["presence_penalty"] = settings.PresencePenalty
	}
	if settings.FrequencyPenalty != 0 {
		payload["frequency_penalty"] = settings.FrequencyPenalty
	}
	if settings.RepetitionPenalty > 0 {
		payload["repetition_penalty"] = settings.RepetitionPenalty
	}
	if settings.MaxTokens > 0 {
		payload["max_tokens"] = settings.MaxTokens
	}
	if r := strings.ToLower(strings.TrimSpace(settings.Reasoning)); r != "" && r != "off" && r != "none" {
		payload["reasoning"] = map[string]any{"effort": r, "exclude": true}
	}

	body, err := json.Marshal(payload)
	if err != nil {
		return "", u, err
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost,
		"https://openrouter.ai/api/v1/chat/completions", bytes.NewReader(body))
	if err != nil {
		return "", u, err
	}
	req.Header.Set("Authorization", "Bearer "+apiKey)
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("HTTP-Referer", "https://github.com/zzchhczz/tg-ai")
	req.Header.Set("X-Title", "tg-ai-mini")

	client := &http.Client{Timeout: 120 * time.Second}
	resp, err := client.Do(req)
	if err != nil {
		return "", u, err
	}
	defer func() { _ = resp.Body.Close() }()

	raw, err := io.ReadAll(io.LimitReader(resp.Body, 4<<20))
	if err != nil {
		return "", u, err
	}
	var out struct {
		Choices []struct {
			Message struct {
				Content string `json:"content"`
			} `json:"message"`
		} `json:"choices"`
		Usage *struct {
			PromptTokens     int     `json:"prompt_tokens"`
			CompletionTokens int     `json:"completion_tokens"`
			Cost             float64 `json:"cost"`
		} `json:"usage"`
		Error *struct {
			Message string `json:"message"`
			Code    int    `json:"code"`
		} `json:"error"`
	}
	if err := json.Unmarshal(raw, &out); err != nil {
		return "", u, fmt.Errorf("status %d: %w", resp.StatusCode, err)
	}
	if out.Error != nil {
		return "", u, fmt.Errorf("openrouter: %s (code %d)", out.Error.Message, out.Error.Code)
	}
	if resp.StatusCode != http.StatusOK || len(out.Choices) == 0 {
		return "", u, fmt.Errorf("openrouter: status %d: %s", resp.StatusCode, truncate(string(raw), 200))
	}
	if out.Usage != nil {
		u.promptTokens = out.Usage.PromptTokens
		u.completionTokens = out.Usage.CompletionTokens
		u.cost = out.Usage.Cost
	}
	return out.Choices[0].Message.Content, u, nil
}

// ---------------- мелочи ----------------

func sleepCtx(ctx context.Context, d time.Duration) bool {
	if d <= 0 {
		return ctx.Err() == nil
	}
	t := time.NewTimer(d)
	defer t.Stop()
	select {
	case <-ctx.Done():
		return false
	case <-t.C:
		return true
	}
}

func randomDelay(min, max time.Duration) time.Duration {
	if max <= min {
		return min
	}
	return min + time.Duration(mrand.Int64N(int64(max-min)+1))
}

func randFloat() float64 { return mrand.Float64() }

func randInt64() int64 {
	var b [8]byte
	_, _ = crand.Read(b[:])
	return int64(binary.LittleEndian.Uint64(b[:]) & math.MaxInt64)
}

func minDuration(a, b time.Duration) time.Duration {
	if a < b {
		return a
	}
	return b
}

func pruneOlder(ts []time.Time, cutoff time.Time) []time.Time {
	i := 0
	for i < len(ts) && ts[i].Before(cutoff) {
		i++
	}
	return ts[i:]
}

var mdReplacer = strings.NewReplacer("**", "", "__", "", "```", "", "`", "", "*", "")

func sanitize(s string) string {
	s = strings.TrimSpace(s)
	s = mdReplacer.Replace(s)
	s = strings.Trim(s, " \t\r\n\"«»")
	s = strings.Join(strings.Fields(s), " ")
	r := []rune(s)
	if len(r) > maxReplyLen {
		s = strings.TrimSpace(string(r[:maxReplyLen])) + "…"
	}
	return s
}

func truncate(s string, n int) string {
	r := []rune(s)
	if len(r) <= n {
		return s
	}
	return string(r[:n]) + "…"
}
