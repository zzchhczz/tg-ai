// tg-ai-mini — микро-версия Telegram-автоответчика для Termux.
// Один файл, один бинарник: личка → OpenRouter → «печатает…» → ответ.
//
//	./tg-ai-mini -setup    # интерактивная настройка → config.json
//	./tg-ai-mini           # запуск (сессия в session/session.json)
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
	"flag"
	"fmt"
	"html"
	"io"
	"math"
	mrand "math/rand/v2"
	"net/http"
	"os"
	"os/exec"
	"os/signal"
	"path/filepath"
	"regexp"
	"sort"
	"strconv"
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
	"go.uber.org/zap/zapcore"
)

// ============================ КОНФИГ (config.json) ============================

// Config — всё, что пишется в config.json (мастер -setup заполняет это само).
type Config struct {
	Phone    string `json:"phone"`
	Password string `json:"password"`
	APIKey   string `json:"api_key"`

	// Модель и генерация
	Model             string  `json:"model"`
	Temperature       float64 `json:"temperature"`
	TopP              float64 `json:"top_p"` // 0 = не отправлять
	TopK              int     `json:"top_k"` // 0 = не отправлять
	MinP              float64 `json:"min_p"` // 0 = не отправлять
	PresencePenalty   float64 `json:"presence_penalty"`
	FrequencyPenalty  float64 `json:"frequency_penalty"`
	RepetitionPenalty float64 `json:"repetition_penalty"`
	MaxTokens         int     `json:"max_tokens"`
	HistoryLimit      int     `json:"history_limit"`

	// Зрение и рассуждение
	SupportsImages bool   `json:"supports_images"` // модель видит картинки
	MaxImageBytes  int    `json:"max_image_bytes"`
	Reasoning      string `json:"reasoning"` // "off" | "low" | "medium" | "high" | "max"

	// Тайминги (в секундах)
	DelayMinSec  float64 `json:"delay_min_sec"` // случайная задержка перед ответом
	DelayMaxSec  float64 `json:"delay_max_sec"`
	TypingMinCPS float64 `json:"typing_min_cps"` // скорость «печатает…», симв/сек
	TypingMaxCPS float64 `json:"typing_max_cps"`
	MaxTypingSec float64 `json:"max_typing_sec"`
	MinGapSec    float64 `json:"min_gap_sec"` // пауза между любыми отправками
	MaxPerHour   int     `json:"max_per_hour"`

	// Кому отвечать в личке: id и/или @username; пусто = всем
	Allow          []int64  `json:"allow"`
	AllowUsernames []string `json:"allow_usernames"`

	// Ссылки в сообщениях: прочитать страницу и отдать текст модели
	FollowLinks  bool `json:"follow_links"`
	LinkMaxChars int  `json:"link_max_chars"`

	// Группы (любые: обычные, супергруппы). Пусто = отвечать во всех группах.
	GroupReplyAll       bool     `json:"group_reply_all"`       // отвечать во ВСЕХ группах (иначе только из group_allow)
	GroupAllow          []int64  `json:"group_allow"`           // id групп: -123456789 или -1001234567890
	GroupAllowUsernames []string `json:"group_allow_usernames"` // @username групп/каналов
	GroupReplyChance    float64  `json:"group_reply_chance"`    // шанс ответить на обычное сообщение, 0..1 (0 = только пинги)
	GroupCooldownSec    float64  `json:"group_cooldown_sec"`    // не чаще, чем раз в N сек, на обычные сообщения
	GroupPingAlwaysOn   bool     `json:"group_ping_always_on"`  // отвечать всегда, если ответили на моё сообщение или упомянули @ник

	// Чаты, которые изучить при старте (стиль + люди). Можно писать id или @username.
	StudyChats    []studyChat `json:"study_chats"`
	LearnPeople   bool        `json:"learn_people"`
	MaxPeople     int         `json:"max_people"`
	StyleSamples  int         `json:"style_samples"`  // сколько моих реплик брать как стиль
	OthersSamples int         `json:"others_samples"` // сколько чужих реплик брать в контекст (0 = не брать)

	// Промпты; пусто = встроенный
	SystemPrompt string `json:"system_prompt"`
	ExtraPrompt  string `json:"extra_prompt"`

	SessionDir string `json:"session_dir"`
	Verbose    bool   `json:"verbose"` // показывать и отладочные строки
}

// defaultStudyLast — сколько последних сообщений чата читать по умолчанию.
const defaultStudyLast = 75

type studyChat struct {
	ChatID   int64  `json:"chat_id,omitempty"`
	Username string `json:"username,omitempty"` // @username чата/человека вместо id
	Last     int    `json:"last"`               // сколько последних сообщений прочитать
}

func defaultConfig() Config {
	return Config{
		Model:             "deepseek/deepseek-v4.1-flash",
		Temperature:       0.85,
		MaxTokens:         250,
		HistoryLimit:      10,
		SupportsImages:    true,
		MaxImageBytes:     5 << 20,
		Reasoning:         "off",
		DelayMinSec:       10,
		DelayMaxSec:       180,
		TypingMinCPS:      2.5,
		TypingMaxCPS:      5,
		MaxTypingSec:      60,
		MinGapSec:         20,
		MaxPerHour:        15,
		FollowLinks:       false,
		LinkMaxChars:      3000,
		GroupReplyChance:  0.15,
		GroupCooldownSec:  300,
		GroupPingAlwaysOn: true,
		LearnPeople:       true,
		MaxPeople:         40,
		StyleSamples:      60,
		OthersSamples:     20,
		SessionDir:        "session",
	}
}

func (c *Config) normalize() {
	d := defaultConfig()
	if strings.TrimSpace(c.Model) == "" {
		c.Model = d.Model
	}
	c.Reasoning = strings.ToLower(strings.TrimSpace(c.Reasoning))
	if c.Reasoning == "" {
		c.Reasoning = "off"
	}
	if c.MaxTokens <= 0 {
		c.MaxTokens = d.MaxTokens
	}
	if c.HistoryLimit <= 0 {
		c.HistoryLimit = d.HistoryLimit
	}
	if c.MaxImageBytes <= 0 {
		c.MaxImageBytes = d.MaxImageBytes
	}
	if c.DelayMinSec <= 0 {
		c.DelayMinSec = d.DelayMinSec
	}
	if c.DelayMaxSec <= 0 {
		c.DelayMaxSec = d.DelayMaxSec
	}
	if c.DelayMaxSec < c.DelayMinSec {
		c.DelayMinSec, c.DelayMaxSec = c.DelayMaxSec, c.DelayMinSec
	}
	if c.TypingMinCPS <= 0 {
		c.TypingMinCPS = d.TypingMinCPS
	}
	if c.TypingMaxCPS <= 0 {
		c.TypingMaxCPS = d.TypingMaxCPS
	}
	if c.TypingMaxCPS < c.TypingMinCPS {
		c.TypingMinCPS, c.TypingMaxCPS = c.TypingMaxCPS, c.TypingMinCPS
	}
	if c.MaxTypingSec <= 0 {
		c.MaxTypingSec = d.MaxTypingSec
	}
	if c.MinGapSec < 0 {
		c.MinGapSec = 0
	}
	if c.MaxPerHour <= 0 {
		c.MaxPerHour = d.MaxPerHour
	}
	if c.LinkMaxChars <= 0 {
		c.LinkMaxChars = d.LinkMaxChars
	}
	if c.GroupReplyChance < 0 {
		c.GroupReplyChance = 0
	}
	if c.GroupReplyChance > 1 {
		c.GroupReplyChance = 1
	}
	if c.GroupCooldownSec < 0 {
		c.GroupCooldownSec = 0
	}
	// study_chats: пустой last → 75 (и чужие, и мои сообщения в пределах этих 75)
	for i := range c.StudyChats {
		if c.StudyChats[i].Last <= 0 {
			c.StudyChats[i].Last = defaultStudyLast
		}
		c.StudyChats[i].Username = strings.TrimPrefix(strings.TrimSpace(c.StudyChats[i].Username), "@")
	}
	trimUsernames := func(list []string) []string {
		out := make([]string, 0, len(list))
		for _, n := range list {
			if n = strings.TrimPrefix(strings.TrimSpace(n), "@"); n != "" {
				out = append(out, n)
			}
		}
		return out
	}
	c.AllowUsernames = trimUsernames(c.AllowUsernames)
	c.GroupAllowUsernames = trimUsernames(c.GroupAllowUsernames)
	if c.MaxPeople < 0 {
		c.MaxPeople = 0
	}
	if c.StyleSamples < 0 {
		c.StyleSamples = 0
	}
	if c.OthersSamples < 0 {
		c.OthersSamples = 0
	}
	if c.SessionDir == "" {
		c.SessionDir = d.SessionDir
	}
}

func loadConfig(path string) (Config, error) {
	c := defaultConfig()
	b, err := os.ReadFile(path)
	if err != nil {
		if errors.Is(err, os.ErrNotExist) {
			return c, fmt.Errorf("нет файла %s — запусти './tg-ai-mini -setup'", path)
		}
		return c, err
	}
	if err := json.Unmarshal(b, &c); err != nil {
		return c, fmt.Errorf("%s: %w", path, err)
	}
	c.normalize()
	if strings.TrimSpace(c.Phone) == "" || strings.TrimSpace(c.APIKey) == "" {
		return c, errors.New("в config.json не заполнены phone или api_key — запусти './tg-ai-mini -setup'")
	}
	return c, nil
}

// ---- рантайм-переменные, которые заполняются из конфига ----

var (
	cfg           Config
	settings      chatSettings
	allow         = map[int64]bool{} // личка
	groupAllow    = map[int64]bool{} // разрешённые группы (пусто = в группах не отвечаем)
	groupReplyAll = false            // true = отвечать во всех группах
	studyChats    []studyChat
	systemPrompt  = ""
	extraPrompt   = ""

	groupReplyChance  = 0.15
	groupCooldown     = 5 * time.Minute
	groupPingAlwaysOn = true

	followLinks  = false
	linkMaxChars = 3000
	verbose      = false

	delayMin     = 10 * time.Second
	delayMax     = 3 * time.Minute
	typingMinCPS = 2.5
	typingMaxCPS = 5.0
	maxTyping    = 60 * time.Second
	minGap       = 20 * time.Second
	maxPerHour   = 15
)

type chatSettings struct {
	Model             string
	Temperature       float64
	TopP              float64
	TopK              int
	MinP              float64
	PresencePenalty   float64
	FrequencyPenalty  float64
	RepetitionPenalty float64
	MaxTokens         int
	HistoryLimit      int
	SupportsImages    bool
	MaxImageBytes     int
	Reasoning         string
	LearnPeople       bool
	MaxPeople         int
	StyleSamples      int
	OthersSamples     int
}

func secs(f float64) time.Duration {
	return time.Duration(f * float64(time.Second))
}

func applyConfig(c Config) {
	cfg = c
	settings = chatSettings{
		Model:             c.Model,
		Temperature:       c.Temperature,
		TopP:              c.TopP,
		TopK:              c.TopK,
		MinP:              c.MinP,
		PresencePenalty:   c.PresencePenalty,
		FrequencyPenalty:  c.FrequencyPenalty,
		RepetitionPenalty: c.RepetitionPenalty,
		MaxTokens:         c.MaxTokens,
		HistoryLimit:      c.HistoryLimit,
		SupportsImages:    c.SupportsImages,
		MaxImageBytes:     c.MaxImageBytes,
		Reasoning:         c.Reasoning,
		LearnPeople:       c.LearnPeople,
		MaxPeople:         c.MaxPeople,
		StyleSamples:      c.StyleSamples,
		OthersSamples:     c.OthersSamples,
	}
	delayMin = secs(c.DelayMinSec)
	delayMax = secs(c.DelayMaxSec)
	typingMinCPS = c.TypingMinCPS
	typingMaxCPS = c.TypingMaxCPS
	maxTyping = secs(c.MaxTypingSec)
	minGap = secs(c.MinGapSec)
	maxPerHour = c.MaxPerHour
	allow = make(map[int64]bool, len(c.Allow))
	for _, id := range c.Allow {
		allow[id] = true
	}
	groupAllow = make(map[int64]bool, len(c.GroupAllow))
	for _, id := range c.GroupAllow {
		groupAllow[id] = true
	}
	groupReplyChance = c.GroupReplyChance
	groupCooldown = secs(c.GroupCooldownSec)
	groupPingAlwaysOn = c.GroupPingAlwaysOn
	groupReplyAll = c.GroupReplyAll
	followLinks = c.FollowLinks
	linkMaxChars = c.LinkMaxChars
	verbose = c.Verbose
	studyChats = c.StudyChats
	systemPrompt = c.SystemPrompt
	extraPrompt = c.ExtraPrompt
}

// ---------------- человекочитаемый вывод ----------------

// uiLog печатает понятные строки вместо debug-простыни zap/gotd:
//
//	16:03:12  incoming  chat=123  text=привет
type uiLog struct{}

func (uiLog) Debug(msg string, fields ...zap.Field) {
	if verbose {
		printLog("debug:", msg, fields)
	}
}
func (uiLog) Info(msg string, fields ...zap.Field)  { printLog("", msg, fields) }
func (uiLog) Warn(msg string, fields ...zap.Field)  { printLog("внимание:", msg, fields) }
func (uiLog) Error(msg string, fields ...zap.Field) { printLog("ОШИБКА:", msg, fields) }

func printLog(level, msg string, fields []zap.Field) {
	var b strings.Builder
	b.WriteString(time.Now().Format("15:04:05"))
	b.WriteString("  ")
	if level != "" {
		b.WriteString(level)
		b.WriteString(" ")
	}
	b.WriteString(msg)
	for _, f := range fields {
		b.WriteString("  ")
		b.WriteString(f.Key)
		b.WriteString("=")
		b.WriteString(fieldValue(f))
	}
	fmt.Println(b.String())
}

func fieldValue(f zap.Field) string {
	switch f.Type {
	case zapcore.StringType:
		return quoteIfSpaces(f.String)
	case zapcore.BoolType:
		if f.Integer != 0 {
			return "да"
		}
		return "нет"
	case zapcore.Int64Type, zapcore.Int32Type, zapcore.Int16Type, zapcore.Int8Type,
		zapcore.Uint64Type, zapcore.Uint32Type, zapcore.UintptrType:
		return strconv.FormatInt(f.Integer, 10)
	case zapcore.Float64Type:
		return strconv.FormatFloat(math.Float64frombits(uint64(f.Integer)), 'f', -1, 64)
	case zapcore.Float32Type:
		return strconv.FormatFloat(float64(math.Float32frombits(uint32(f.Integer))), 'f', -1, 64)
	case zapcore.DurationType:
		return time.Duration(f.Integer).String()
	default:
		if f.Interface != nil {
			return fmt.Sprint(f.Interface)
		}
		if f.String != "" {
			return f.String
		}
		return strconv.FormatInt(f.Integer, 10)
	}
}

func quoteIfSpaces(s string) string {
	if s == "" {
		return `""`
	}
	if strings.ContainsAny(s, " \t\n\"") {
		return strconv.Quote(s)
	}
	return s
}

// ---------------- мастер настройки (-setup) ----------------

func runSetup(path string) error {
	c := defaultConfig()
	if b, err := os.ReadFile(path); err == nil {
		_ = json.Unmarshal(b, &c)
		c.normalize()
	}

	rd := bufio.NewReader(os.Stdin)
	readLine := func() string {
		s, _ := rd.ReadString('\n')
		return strings.TrimSpace(s)
	}
	askStr := func(label, def string) string {
		if def != "" {
			fmt.Printf("%s [%s]: ", label, def)
		} else {
			fmt.Printf("%s: ", label)
		}
		v := readLine()
		if v == "" {
			return def
		}
		return v
	}
	askFloat := func(label string, def float64) float64 {
		for {
			v := askStr(label, strconv.FormatFloat(def, 'f', -1, 64))
			f, err := strconv.ParseFloat(strings.ReplaceAll(v, ",", "."), 64)
			if err == nil {
				return f
			}
			fmt.Println("  это не число — введи ещё раз")
		}
	}
	askInt := func(label string, def int) int {
		for {
			v := askStr(label, strconv.Itoa(def))
			n, err := strconv.Atoi(strings.TrimSpace(v))
			if err == nil {
				return n
			}
			fmt.Println("  это не целое число — введи ещё раз")
		}
	}
	askBool := func(label string, def bool) bool {
		hint := "y/N"
		if def {
			hint = "Y/n"
		}
		fmt.Printf("%s [%s]: ", label, hint)
		switch strings.ToLower(readLine()) {
		case "":
			return def
		case "y", "yes", "д", "да", "1", "true", "+":
			return true
		default:
			return false
		}
	}

	pause := func() {
		fmt.Print("\nEnter — назад в меню… ")
		readLine()
	}
	openFile := func(target string) {
		editor := os.Getenv("EDITOR")
		if editor == "" {
			editor = "nano"
		}
		cmd := exec.Command(editor, target)
		cmd.Stdin, cmd.Stdout, cmd.Stderr = os.Stdin, os.Stdout, os.Stderr
		_ = cmd.Run()
	}
	openInEditor := func(dst *string) {
		f, err := os.CreateTemp("", "tgai-prompt-*.txt")
		if err != nil {
			fmt.Println("  не смог создать временный файл:", err)
			return
		}
		name := f.Name()
		_, _ = f.WriteString(*dst)
		_ = f.Close()
		defer func() { _ = os.Remove(name) }()
		openFile(name)
		if b, err := os.ReadFile(name); err == nil {
			*dst = strings.TrimSpace(string(b))
		}
	}
	header := func(t string) {
		clearScreen()
		fmt.Println()
		fmt.Println("  ── " + t + " ──")
	}

	// ---------------- разделы ----------------
	editTelegram := func() {
		header("Telegram")
		c.Phone = askStr("Номер телефона (+7999…)", c.Phone)
		c.Password = askStr("Пароль 2FA", c.Password)
	}
	editModel := func() {
		header("Модель OpenRouter")
		fmt.Println("  примеры: deepseek/deepseek-v4.1-flash (дефолт, видит картинки)")
		fmt.Println("           deepseek/deepseek-v4.1-flash-1214 (дешевле) · tencent/hy4.1-flash (дёшево)")
		c.Model = askStr("Модель", c.Model)
		c.APIKey = askStr("Ключ API OpenRouter", c.APIKey)
	}
	editGen := func() {
		header("Генерация")
		c.Temperature = askFloat("temperature (0 = не отправлять)", c.Temperature)
		c.TopP = askFloat("top_p (0 = не отправлять)", c.TopP)
		c.MaxTokens = askInt("max_tokens (длина ответа)", c.MaxTokens)
		c.HistoryLimit = askInt("Сколько последних сообщений чата помнить", c.HistoryLimit)
	}
	editMedia := func() {
		header("Картинки и ссылки")
		c.SupportsImages = askBool("Модель видит картинки (пересылать ей фото)?", c.SupportsImages)
		mb := askInt("Макс. размер фото, МБ", max(1, c.MaxImageBytes/(1<<20)))
		c.MaxImageBytes = mb << 20
		c.FollowLinks = askBool("Читать ссылки из сообщений (открыть страницу и дать текст модели)?", c.FollowLinks)
		c.LinkMaxChars = askInt("Сколько символов брать со страницы", c.LinkMaxChars)
	}
	editReasoning := func() {
		header("Режим рассуждения")
		fmt.Println("  off — быстро; low/medium/high/max — модель думает дольше")
		fmt.Println("  (мысли в ответ не попадают, но запрос дороже)")
		c.Reasoning = askStr("Режим (off/low/medium/high/max)", c.Reasoning)
	}
	editTimings := func() {
		header("Тайминги и лимиты")
		c.DelayMinSec = askFloat("Мин. задержка перед ответом, сек", c.DelayMinSec)
		c.DelayMaxSec = askFloat("Макс. задержка перед ответом, сек", c.DelayMaxSec)
		c.TypingMinCPS = askFloat("Скорость печати ОТ, симв/сек", c.TypingMinCPS)
		c.TypingMaxCPS = askFloat("Скорость печати ДО, симв/сек", c.TypingMaxCPS)
		c.MaxTypingSec = askFloat("Макс. длительность «печатает…», сек", c.MaxTypingSec)
		c.MinGapSec = askFloat("Пауза между любыми отправками, сек", c.MinGapSec)
		c.MaxPerHour = askInt("Максимум ответов в час", c.MaxPerHour)
	}
	editPrivate := func() {
		header("Кому отвечать в личке")
		fmt.Println("  id и/или @ник через запятую (например: 1826187817, @durov)")
		fmt.Println("  пусто = отвечать всем")
		ids, names := splitAllowList(askStr("Список", joinAllowList(c.Allow, c.AllowUsernames)))
		c.Allow, c.AllowUsernames = ids, names
	}
	editGroups := func() {
		header("Группы")
		fmt.Println("  id групп (-123…, -100…) и/или @ник через запятую (например: @my_chat)")
		fmt.Println("  пусто = в группах НЕ отвечать вообще (по умолчанию выключено)")
		ids, names := splitAllowList(askStr("Группы", joinAllowList(c.GroupAllow, c.GroupAllowUsernames)))
		c.GroupAllow, c.GroupAllowUsernames = ids, names
		c.GroupReplyAll = askBool("Отвечать во ВСЕХ группах (не только из списка)?", c.GroupReplyAll)
		c.GroupPingAlwaysOn = askBool("Отвечать ВСЕГДА, если ответили на моё сообщение или упомянули @ник?", c.GroupPingAlwaysOn)
		c.GroupReplyChance = askFloat("Шанс ответить на обычное сообщение в группе, 0..1 (0 = только пинги)", c.GroupReplyChance)
		c.GroupCooldownSec = askFloat("Пауза между такими ответами в группе, сек", c.GroupCooldownSec)
	}
	editStudy := func() {
		header("Изучение чатов (стиль и люди)")
		fmt.Println("  @username или id, можно с «:сколько»: «@durov:75, 1826187817:75»")
		fmt.Println("  по умолчанию 75 последних сообщений; пусто = не изучать")
		fmt.Println("  группы тоже можно (@ник или id): мои реплики помечаются «→ Кому:»")
		c.StudyChats = parseStudy(askStr("Чаты", joinStudy(c.StudyChats)))
	}
	editPrompts := func() {
		header("Промпты")
		editOne := func(title string, dst *string) {
			fmt.Printf("\n  %s\n", title)
			for {
				cur := strings.TrimSpace(*dst)
				if cur == "" {
					fmt.Println("  сейчас: (пусто)")
				} else {
					fmt.Printf("  сейчас: %s\n", truncRunes(strings.ReplaceAll(cur, "\n", " "), 70))
				}
				fmt.Println("  1 — оставить   2 — ввести строкой   3 — редактор   4 — очистить")
				fmt.Print("  Выбор: ")
				switch readLine() {
				case "", "1":
					return
				case "2":
					fmt.Print("  Текст (одна строка): ")
					if v := readLine(); v != "" {
						*dst = v
					}
					return
				case "3":
					openInEditor(dst)
					return
				case "4":
					*dst = ""
					return
				}
			}
		}
		editOne("Системный промпт (пусто = встроенная персона)", &c.SystemPrompt)
		editOne("Доп. промпт (доклеивается в конец)", &c.ExtraPrompt)
	}

	// ---------------- меню ----------------
	rule := strings.Repeat("═", 62)
	for {
		clearScreen()
		rows := [][2]string{
			{"1", "Telegram      " + maskPhone(c.Phone) + " · 2FA " + onOff(c.Password != "")},
			{"2", "Модель        " + c.Model},
			{"3", "Генерация     temp " + ftoa(c.Temperature) + " · top_p " + zeroAuto(c.TopP) +
				" · " + itoa(c.MaxTokens) + " ток. · история " + itoa(c.HistoryLimit)},
			{"4", "Картинки/ссылки  картинки " + onOff(c.SupportsImages) + " · ссылки " + onOff(c.FollowLinks)},
			{"5", "Рассуждение   " + c.Reasoning},
			{"6", "Тайминги      " + ftoa(c.DelayMinSec) + "–" + ftoa(c.DelayMaxSec) + " с · печать " +
				ftoa(c.TypingMinCPS) + "–" + ftoa(c.TypingMaxCPS) + " · " + itoa(c.MaxPerHour) + "/час"},
			{"7", "Личка         " + allowSummary(c.Allow, c.AllowUsernames, "все")},
			{"8", "Группы        " + groupSummary(&c)},
			{"9", "Изучение      " + studySummary(c.StudyChats)},
			{"10", "Промпты       системный " + promptState(c.SystemPrompt) + " · доп. " + onOff(strings.TrimSpace(c.ExtraPrompt) != "")},
		}

		fmt.Println("╔" + rule + "╗")
		fmt.Println("║" + centerRunes("tg-ai-mini · настройка", 62) + "║")
		fmt.Println("╠" + rule + "╣")
		for _, r := range rows {
			fmt.Println("║" + padRunes(" "+r[0]+"  "+r[1], 62) + "║")
		}
		fmt.Println("╠" + rule + "╣")
		fmt.Println("║" + padRunes(" s  сохранить и выйти      r  сохранить и запустить бота", 62) + "║")
		fmt.Println("║" + padRunes(" e  открыть config.json     q  выйти без сохранения", 62) + "║")
		fmt.Println("╚" + rule + "╝")
		fmt.Print("Выбор: ")

		choice := strings.ToLower(readLine())
		switch choice {
		case "1":
			editTelegram()
			pause()
		case "2":
			editModel()
			pause()
		case "3":
			editGen()
			pause()
		case "4":
			editMedia()
			pause()
		case "5":
			editReasoning()
			pause()
		case "6":
			editTimings()
			pause()
		case "7":
			editPrivate()
			pause()
		case "8":
			editGroups()
			pause()
		case "9":
			editStudy()
			pause()
		case "10":
			editPrompts()
			pause()
		case "e":
			openFile(path)
			nc := defaultConfig()
			if b, err := os.ReadFile(path); err == nil {
				if json.Unmarshal(b, &nc) == nil {
					nc.normalize()
					c = nc
				} else {
					fmt.Println("\n  config.json не распарсился — правки из редактора не применены")
					pause()
				}
			}
		case "s", "r":
			c.normalize()
			b, err := json.MarshalIndent(c, "", "  ")
			if err != nil {
				return err
			}
			if err := os.WriteFile(path, append(b, '\n'), 0o600); err != nil {
				return err
			}
			clearScreen()
			fmt.Printf("Сохранено: %s\n", path)
			if choice == "s" {
				fmt.Println("Запуск: ./tg-ai-mini   (перезапусти, если уже работает)")
				return nil
			}
			// r — сразу запустить бота с новым конфигом, без выхода в шелл
			fmt.Println("Запускаю бота…  (Ctrl+C — остановить)")
			applyConfig(c)
			ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
			defer cancel()
			if err := run(ctx, uiLog{}); err != nil && !errors.Is(err, context.Canceled) {
				return err
			}
			return nil
		case "q":
			fmt.Println("Выход без сохранения.")
			return nil
		}
	}
}

// clearScreen чистит экран (ANSI). Если терминал не понимает — просто прокрутит.
func clearScreen() {
	fmt.Print("\x1b[2J\x1b[H")
}

func ftoa(f float64) string { return strconv.FormatFloat(f, 'f', -1, 64) }
func itoa(n int) string     { return strconv.Itoa(n) }

func onOff(b bool) string {
	if b {
		return "вкл"
	}
	return "выкл"
}

func zeroAuto(f float64) string {
	if f <= 0 {
		return "авто"
	}
	return ftoa(f)
}

func maskPhone(p string) string {
	r := []rune(p)
	if len(r) <= 4 {
		if p == "" {
			return "(не задан)"
		}
		return p
	}
	return "…" + string(r[len(r)-4:])
}

func truncRunes(s string, n int) string {
	r := []rune(s)
	if len(r) <= n {
		return s
	}
	return string(r[:n]) + "…"
}

// padRunes обрезает/дополняет строку до ширины n (в рунах).
func padRunes(s string, n int) string {
	r := []rune(s)
	if len(r) > n {
		if n > 1 {
			r = append(r[:n-1], '…')
		} else {
			r = r[:n]
		}
	}
	out := string(r)
	if pad := n - len(r); pad > 0 {
		out += strings.Repeat(" ", pad)
	}
	return out
}

func centerRunes(s string, n int) string {
	r := []rune(s)
	if len(r) >= n {
		return padRunes(s, n)
	}
	left := (n - len(r)) / 2
	return strings.Repeat(" ", left) + s + strings.Repeat(" ", n-len(r)-left)
}

// allowSummary: «все» или «2 id, 1 @ник».
func allowSummary(ids []int64, names []string, emptyLabel string) string {
	if len(ids) == 0 && len(names) == 0 {
		return emptyLabel
	}
	var parts []string
	if len(ids) > 0 {
		parts = append(parts, itoa(len(ids))+" id")
	}
	if len(names) > 0 {
		parts = append(parts, itoa(len(names))+" @"+plural(names, "ник", "ника", "ников"))
	}
	return strings.Join(parts, ", ")
}

func plural(list []string, one, few, many string) string {
	n := len(list)
	switch {
	case n%10 == 1 && n%100 != 11:
		return one
	case n%10 >= 2 && n%10 <= 4 && (n%100 < 10 || n%100 >= 20):
		return few
	default:
		return many
	}
}

func groupSummary(c *Config) string {
	scope := "выкл"
	switch {
	case c.GroupReplyAll:
		scope = "во всех"
	case len(c.GroupAllow) > 0 || len(c.GroupAllowUsernames) > 0:
		scope = allowSummary(c.GroupAllow, c.GroupAllowUsernames, "выкл")
	}
	parts := []string{"группы: " + scope}
	parts = append(parts, "шанс "+ftoa(c.GroupReplyChance))
	parts = append(parts, "кулдаун "+ftoa(c.GroupCooldownSec)+" с")
	parts = append(parts, "пинг "+(map[bool]string{true: "да", false: "нет"})[c.GroupPingAlwaysOn])
	return strings.Join(parts, " · ")
}

func studySummary(list []studyChat) string {
	if len(list) == 0 {
		return "нет"
	}
	var parts []string
	for i, sc := range list {
		if i >= 2 {
			parts = append(parts, fmt.Sprintf("+%d", len(list)-2))
			break
		}
		if sc.Username != "" {
			parts = append(parts, "@"+sc.Username)
		} else {
			parts = append(parts, strconv.FormatInt(sc.ChatID, 10))
		}
	}
	return strings.Join(parts, ", ")
}

func promptState(p string) string {
	if strings.TrimSpace(p) == "" {
		return "встроенный"
	}
	return "свой (" + itoa(len([]rune(p))) + " симв)"
}

// splitAllowList: «123, @durov, -100…» → (ids, usernames).
func splitAllowList(s string) ([]int64, []string) {
	var ids []int64
	var names []string
	for _, p := range strings.Split(s, ",") {
		p = strings.TrimSpace(p)
		if p == "" {
			continue
		}
		if strings.HasPrefix(p, "@") {
			if n := strings.TrimSpace(strings.TrimPrefix(p, "@")); n != "" {
				names = append(names, n)
			}
			continue
		}
		if id, err := strconv.ParseInt(p, 10, 64); err == nil {
			ids = append(ids, id)
		}
	}
	return ids, names
}

func joinAllowList(ids []int64, names []string) string {
	parts := make([]string, 0, len(ids)+len(names))
	for _, id := range ids {
		parts = append(parts, strconv.FormatInt(id, 10))
	}
	for _, n := range names {
		parts = append(parts, "@"+n)
	}
	return strings.Join(parts, ", ")
}

// parseIDs: в списке можно писать числовые id и @username; @username
// «разрешаются» в id при запуске (см. resolveUsernames).
func parseIDs(s string) []int64 {
	var out []int64
	for _, p := range strings.Split(s, ",") {
		p = strings.TrimSpace(p)
		if p == "" || strings.HasPrefix(p, "@") {
			continue
		}
		if id, err := strconv.ParseInt(p, 10, 64); err == nil {
			out = append(out, id)
		}
	}
	return out
}

func joinIDs(ids []int64) string {
	parts := make([]string, 0, len(ids))
	for _, id := range ids {
		parts = append(parts, strconv.FormatInt(id, 10))
	}
	return strings.Join(parts, ", ")
}

// parseStudy: «@name:75, 123456789:75, -100…» → studyChat. Без «:N» → 75.
func parseStudy(s string) []studyChat {
	var out []studyChat
	for _, p := range strings.Split(s, ",") {
		p = strings.TrimSpace(p)
		if p == "" {
			continue
		}
		head, lastStr, _ := strings.Cut(p, ":")
		head = strings.TrimSpace(head)
		last := defaultStudyLast
		if strings.TrimSpace(lastStr) != "" {
			if n, err := strconv.Atoi(strings.TrimSpace(lastStr)); err == nil && n > 0 {
				last = n
			}
		}
		if strings.HasPrefix(head, "@") {
			name := strings.TrimPrefix(head, "@")
			if name != "" {
				out = append(out, studyChat{Username: name, Last: last})
			}
			continue
		}
		if id, err := strconv.ParseInt(head, 10, 64); err == nil {
			out = append(out, studyChat{ChatID: id, Last: last})
		}
	}
	return out
}

func joinStudy(list []studyChat) string {
	parts := make([]string, 0, len(list))
	for _, sc := range list {
		if sc.Username != "" {
			parts = append(parts, fmt.Sprintf("@%s:%d", sc.Username, sc.Last))
		} else {
			parts = append(parts, fmt.Sprintf("%d:%d", sc.ChatID, sc.Last))
		}
	}
	return strings.Join(parts, ", ")
}

// ============================ ПРОМПТ ============================

// Встроенный системный промпт (используется, если system_prompt в config.json пуст).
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
	cancel   context.CancelFunc
	history  []histMsg
	ownIDs   map[int]bool // id моих сообщений в этом чате (для пингов)
	lastAuto time.Time    // когда последний раз отвечали в группе на «обычное»
}

type app struct {
	lg       uiLog
	api      *tg.Client
	dl       *downloader.Downloader
	peers    map[int64]tg.InputPeerClass // chatID -> InputPeer
	root     context.Context
	username string // мой @username (для пингов)

	mu       sync.Mutex
	chats    map[int64]*chatState
	people   map[int64]string // id → "Имя (id 123, @ник)"
	titles   map[int64]string // chatID → название группы/ника
	style    []string         // мои сообщения из studyChats (с «→ Кому:»)
	others   []string         // чужие реплики из studyChats (кто как со мной говорит)
	ctxBlock string           // готовый блок контекста для промпта

	sendMu   sync.Mutex
	lastSent time.Time
	sentAt   []time.Time

	killedMu sync.Mutex
	killed   map[int64]bool
}

func main() {
	configPath := flag.String("config", "config.json", "файл настроек")
	setup := flag.Bool("setup", false, "интерактивная настройка → config.json")
	flag.Parse()

	if *setup {
		if err := runSetup(*configPath); err != nil {
			fmt.Fprintln(os.Stderr, "setup:", err)
			os.Exit(1)
		}
		return
	}

	c, err := loadConfig(*configPath)
	if err != nil {
		fmt.Fprintln(os.Stderr, "config:", err)
		os.Exit(1)
	}
	applyConfig(c)

	lg := uiLog{}

	ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer cancel()

	if err := run(ctx, lg); err != nil && !errors.Is(err, context.Canceled) {
		fmt.Fprintln(os.Stderr, "\nошибка:", err)
		os.Exit(1)
	}
}

func run(ctx context.Context, lg uiLog) error {
	if err := os.MkdirAll(cfg.SessionDir, 0o700); err != nil {
		return err
	}
	a := &app{
		lg:     lg,
		dl:     downloader.NewDownloader(),
		peers:  make(map[int64]tg.InputPeerClass),
		chats:  make(map[int64]*chatState),
		people: make(map[int64]string),
		titles: make(map[int64]string),
		killed: make(map[int64]bool),
		root:   ctx,
	}

	dispatcher := tg.NewUpdateDispatcher()
	dispatcher.OnNewMessage(a.onNewMessage)               // личка и обычные группы
	dispatcher.OnNewChannelMessage(a.onNewChannelMessage) // супергруппы и каналы

	// Внутренние логи gotd глушим — в консоль идёт только наш понятный вывод.
	nop := zap.NewNop()
	upd := updates.New(updates.Config{
		Handler: dispatcher,
		Logger:  logzap.New(nop),
	})

	client := telegram.NewClient(2040, "b18441a1ff607e10a989891a5462e627", telegram.Options{
		Logger:         logzap.New(nop),
		SessionStorage: &telegram.FileSessionStorage{Path: filepath.Join(cfg.SessionDir, "session.json")},
		UpdateHandler:  upd,
		// прикидываемся официальным Telegram Desktop
		Device:   telegram.DeviceTDesktopWindows(),
		Resolver: telegram.TDesktopResolver(),
	})
	a.api = client.API()

	flow := auth.NewFlow(
		auth.Constant(cfg.Phone, cfg.Password, auth.CodeAuthenticatorFunc(promptCode)),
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
		a.username = self.Username
		lg.Info("вошли в аккаунт",
			zap.Int64("id", self.ID),
			zap.String("username", self.Username))

		a.scanDialogs(ctx)  // access hash'и последних диалогов
		a.resolveLists(ctx) // @ники из allow / group_allow → id

		lg.Info("настройки",
			zap.String("модель", settings.Model),
			zap.String("рассуждение", settings.Reasoning),
			zap.Bool("видит_картинки", settings.SupportsImages),
			zap.Float64("temperature", settings.Temperature),
			zap.Float64("top_p", settings.TopP),
			zap.Int("max_tokens", settings.MaxTokens),
			zap.Int("история", settings.HistoryLimit),
			zap.Duration("задержка_от", delayMin),
			zap.Duration("задержка_до", delayMax),
			zap.Int("в_час", maxPerHour),
			zap.Int("allow", len(allow)),
			zap.Int("group_allow", len(groupAllow)))
		if len(allow) == 0 {
			lg.Warn("личка: allow пуст — отвечаю ВСЕМ (кого слушать — раздел «7 Личка»)")
		} else {
			lg.Info("личка: отвечаю только из списка allow", zap.Int("кому", len(allow)))
		}
		switch {
		case groupReplyAll:
			lg.Info("группы: отвечаю во ВСЕХ группах")
		case len(groupAllow) == 0:
			lg.Info("группы: выключены (раздел «8 Группы» — впиши @ник/id нужных групп)")
		default:
			lg.Info("группы: отвечаю только в разрешённых", zap.Int("сколько", len(groupAllow)))
		}

		// Изучаем указанные чаты: стиль + люди → в промпт.
		// (study_chats — только обучение; где отвечать — решают allow/group_allow)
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

// resolveLists превращает @username из allow_usernames / group_allow_usernames
// в id и добавляет их в allow / groupAllow. Вызывается после входа.
func (a *app) resolveLists(ctx context.Context) {
	for _, name := range cfg.AllowUsernames {
		if id, ok := a.resolveUsername(ctx, name); ok {
			allow[id] = true
			a.lg.Info("allow: @ник разрешён", zap.String("username", name), zap.Int64("chat", id))
		} else {
			a.lg.Warn("allow: не смог разрешить @ник", zap.String("username", name))
		}
	}
	for _, name := range cfg.GroupAllowUsernames {
		if id, ok := a.resolveUsername(ctx, name); ok {
			groupAllow[id] = true
			a.lg.Info("group_allow: @ник разрешён", zap.String("username", name), zap.Int64("chat", id))
		} else {
			a.lg.Warn("group_allow: не смог разрешить @ник", zap.String("username", name))
		}
	}
}

// ---------------- изучение чатов ----------------

func (a *app) study(ctx context.Context) {
	for _, sc := range studyChats {
		chatID := sc.ChatID
		if chatID == 0 && sc.Username != "" {
			id, ok := a.resolveUsername(ctx, sc.Username)
			if !ok {
				a.lg.Warn("study: не нашёл чат по @username", zap.String("username", sc.Username))
				continue
			}
			chatID = id
		}
		limit := sc.Last
		if limit <= 0 {
			limit = defaultStudyLast
		}
		peer, ok := a.peer(ctx, chatID)
		if !ok {
			a.lg.Warn("study: чат не найден (напиши в него разок или открой в Telegram)",
				zap.Int64("chat", chatID))
			continue
		}
		hist, err := a.api.MessagesGetHistory(ctx, &tg.MessagesGetHistoryRequest{
			Peer:  peer,
			Limit: limit,
		})
		if err != nil {
			a.lg.Warn("study: getHistory", zap.Int64("chat", chatID), zap.Error(err))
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

		// Собираем текстовые сообщения и сортируем по времени (getHistory
		// отдаёт новые первыми) — чтобы понимать, кто кому и что писал.
		byTime := make([]*tg.Message, 0, len(msgs))
		for _, mc := range msgs {
			if m, ok := mc.(*tg.Message); ok && strings.TrimSpace(m.Message) != "" {
				byTime = append(byTime, m)
			}
		}
		sort.Slice(byTime, func(i, j int) bool { return byTime[i].ID < byTime[j].ID })
		byID := make(map[int]*tg.Message, len(byTime))
		for _, m := range byTime {
			byID[m.ID] = m
		}

		mine, others := 0, 0
		prevSender := int64(0) // кто писал до меня — чтобы понять, к кому я обращаюсь
		for _, m := range byTime {
			text := strings.TrimSpace(m.Message)
			if m.Out {
				mine++
				// Кому адресовано: если это ответ — автору того сообщения,
				// иначе — тому, кто писал в чате до меня.
				to := int64(0)
				if hdr, ok := m.ReplyTo.(*tg.MessageReplyHeader); ok && hdr.ReplyToMsgID != 0 {
					if src := byID[hdr.ReplyToMsgID]; src != nil {
						if p, ok := src.FromID.(*tg.PeerUser); ok {
							to = p.UserID
						}
					}
				}
				if to == 0 {
					to = prevSender
				}
				sample := text
				if to != 0 {
					sample = "→ " + a.who(to) + ": " + text
				}
				a.addStyleSample(sample)
			} else {
				others++
				if p, ok := m.FromID.(*tg.PeerUser); ok {
					prevSender = p.UserID
				}
				if settings.OthersSamples > 0 {
					a.addOthersSample(a.who(prevSender) + ": " + text)
				}
			}
		}
		a.lg.Info("study: чат изучен",
			zap.Int64("chat", chatID),
			zap.String("название", a.title(chatID)),
			zap.Int("прочитано", limit),
			zap.Int("моих", mine),
			zap.Int("чужих", others))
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

func (a *app) addOthersSample(text string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	a.others = append(a.others, text)
	if n := settings.OthersSamples; n > 0 && len(a.others) > n {
		a.others = a.others[len(a.others)-n:]
	}
}

// buildContextBlock собирает блок для промпта: примеры моей речи + люди.
func (a *app) buildContextBlock() string {
	a.mu.Lock()
	defer a.mu.Unlock()

	var b strings.Builder
	if len(a.style) > 0 {
		b.WriteString("[Как я пишу — мои реальные сообщения (в группах «→ Кому:» — к кому я обращаюсь). Подражай стилю:]\n")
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
	if len(a.others) > 0 {
		b.WriteString("\n[Что мне пишут другие — чтобы понимать, кто как со мной общается:]\n")
		for _, s := range a.others {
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
	return a.processMessage(ctx, e, msg)
}

// onNewChannelMessage — сообщения в супергруппах и каналах.
func (a *app) onNewChannelMessage(ctx context.Context, e tg.Entities, u *tg.UpdateNewChannelMessage) error {
	msg, ok := u.Message.(*tg.Message)
	if !ok {
		return nil
	}
	return a.processMessage(ctx, e, msg)
}

// processMessage — общая обработка входящего сообщения (личка и группы).
func (a *app) processMessage(ctx context.Context, e tg.Entities, msg *tg.Message) error {
	a.rememberEntities(e)

	chatID, ok := peerToChatID(msg.PeerID)
	if !ok {
		return nil
	}
	isGroup := chatID < 0

	// Мои сообщения (с телефона): /stop и /start + запоминаем для пингов.
	if msg.Out {
		cmd := strings.ToLower(strings.TrimSpace(msg.Message))
		switch {
		case strings.HasPrefix(cmd, "/stop"):
			a.killedMu.Lock()
			a.killed[chatID] = true
			a.killedMu.Unlock()
			a.lg.Info("заглушил чат", zap.Int64("chat", chatID))
		case strings.HasPrefix(cmd, "/start"):
			a.killedMu.Lock()
			delete(a.killed, chatID)
			a.killedMu.Unlock()
			a.lg.Info("включил чат", zap.Int64("chat", chatID))
		}
		if text := strings.TrimSpace(msg.Message); text != "" {
			a.recordOwn(chatID, msg.ID, text)
		}
		return nil
	}

	if isGroup {
		if !groupReplyAll && !groupAllow[chatID] {
			a.lg.Info("пропуск: группа выключена (впиши @ник/id в раздел «8 Группы» или включи «во всех группах»)",
				zap.Int64("chat", chatID), zap.String("название", a.title(chatID)))
			return nil
		}
	} else if len(allow) > 0 && !allow[chatID] {
		a.lg.Info("пропуск: чат не в allow (добавь id в config.json → allow)",
			zap.Int64("chat", chatID))
		return nil
	}

	senderID := int64(0)
	if p, ok := msg.FromID.(*tg.PeerUser); ok {
		senderID = p.UserID
	}
	if isGroup {
		if u := e.Users[senderID]; u != nil && u.Bot {
			a.lg.Info("пропуск: пишет бот",
				zap.Int64("chat", chatID), zap.String("от", a.who(senderID)))
			return nil
		}
	} else if user := e.Users[chatID]; user != nil && user.Bot {
		a.lg.Info("пропуск: пишет бот", zap.Int64("chat", chatID))
		return nil
	}
	if a.isKilled(chatID) {
		a.lg.Info("пропуск: чат заглушён (/start со своего аккаунта — включить)",
			zap.Int64("chat", chatID))
		return nil
	}

	text := strings.TrimSpace(msg.Message)
	image := ""
	if settings.SupportsImages {
		image = a.downloadImage(ctx, msg)
	}
	if text == "" && image == "" {
		a.lg.Info("пропуск: не текст и не картинка (медиа/стикер/сервисное)",
			zap.Int64("chat", chatID))
		return nil
	}
	if text == "" {
		text = "[прислали фото без подписи]"
	}

	// Чтение ссылок из сообщения (если включено в конфиге).
	if followLinks {
		if extra := a.fetchLinks(ctx, text); extra != "" {
			text += extra
		}
	}

	if isGroup {
		ping := a.isPing(chatID, msg, text)
		if !ping && !a.groupAllowed(chatID) {
			a.lg.Debug("пропуск: группа, обычное сообщение (шанс group_reply_chance / кулдаун)",
				zap.Int64("chat", chatID), zap.String("от", a.who(senderID)))
			return nil
		}
		if ping {
			a.lg.Info("пинг в группе (ответ на моё / @ник)",
				zap.Int64("chat", chatID), zap.String("от", a.who(senderID)))
		}
		text = a.who(senderID) + ": " + text
	}

	a.appendHistory(chatID, histMsg{Role: "user", Text: text, Image: image})
	a.lg.Info("incoming",
		zap.Int64("chat", chatID),
		zap.String("название", a.title(chatID)),
		zap.Bool("фото", image != ""),
		zap.String("text", text))

	a.scheduleReply(chatID)
	return nil
}

// isPing: в группе ответили на моё сообщение или упомянули мой @ник.
func (a *app) isPing(chatID int64, msg *tg.Message, text string) bool {
	if !groupPingAlwaysOn {
		return false
	}
	if hdr, ok := msg.ReplyTo.(*tg.MessageReplyHeader); ok && hdr.ReplyToMsgID != 0 {
		a.mu.Lock()
		st := a.chats[chatID]
		own := st != nil && st.ownIDs[hdr.ReplyToMsgID]
		a.mu.Unlock()
		if own {
			return true
		}
	}
	if a.username != "" && strings.Contains(strings.ToLower(text), "@"+strings.ToLower(a.username)) {
		return true
	}
	return false
}

// groupAllowed: отвечать ли в группе на обычное (не пинг) сообщение —
// с шансом groupReplyChance и не чаще groupCooldown.
func (a *app) groupAllowed(chatID int64) bool {
	if groupReplyChance <= 0 || randFloat() >= groupReplyChance {
		return false
	}
	if groupCooldown > 0 {
		a.mu.Lock()
		st := a.chats[chatID]
		var last time.Time
		if st != nil {
			last = st.lastAuto
		}
		a.mu.Unlock()
		if time.Since(last) < groupCooldown {
			return false
		}
	}
	return true
}

// recordOwn запоминает моё сообщение: id (для пингов) и текст в историю.
func (a *app) recordOwn(chatID int64, msgID int, text string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.stateLocked(chatID)
	if msgID != 0 {
		if st.ownIDs[msgID] {
			return
		}
		st.ownIDs[msgID] = true
	}
	if text == "" {
		return
	}
	st.history = append(st.history, histMsg{Role: "assistant", Text: text})
	if limit := settings.HistoryLimit * 2; limit > 0 && len(st.history) > limit {
		st.history = st.history[len(st.history)-limit:]
	}
}

func (a *app) title(chatID int64) string {
	a.mu.Lock()
	defer a.mu.Unlock()
	return a.titles[chatID]
}

func (a *app) who(id int64) string {
	if id == 0 {
		return "кто-то"
	}
	a.mu.Lock()
	name, ok := a.people[id]
	a.mu.Unlock()
	if !ok {
		return fmt.Sprintf("id%d", id)
	}
	if i := strings.Index(name, " ("); i > 0 {
		return name[:i]
	}
	return name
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
	a.recordOwn(chatID, msgID, text) // id → для пингов «ответ на моё», текст → в историю
	if chatID < 0 {
		a.mu.Lock()
		a.stateLocked(chatID).lastAuto = time.Now()
		a.mu.Unlock()
	}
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

// ---------------- чтение ссылок ----------------

var (
	reURL    = regexp.MustCompile("https?://[^\\s<>\"'`]+")
	reScript = regexp.MustCompile(`(?is)<script[^>]*>.*?</script>`)
	reStyleR = regexp.MustCompile(`(?is)<style[^>]*>.*?</style>`)
	reNoScr  = regexp.MustCompile(`(?is)<noscript[^>]*>.*?</noscript>`)
	reTags   = regexp.MustCompile(`(?s)<[^>]+>`)
	reSpaces = regexp.MustCompile(`\s+`)
)

// fetchLinks: находит ссылки в тексте, качает страницы и возвращает
// добавку для сообщения: "[Текст по ссылке URL]\n...".
func (a *app) fetchLinks(ctx context.Context, text string) string {
	urls := reURL.FindAllString(text, 3)
	if len(urls) == 0 {
		return ""
	}
	var b strings.Builder
	for _, u := range urls {
		a.lg.Info("читаю ссылку", zap.String("url", u))
		page := fetchPageText(ctx, u, linkMaxChars)
		if page == "" {
			a.lg.Warn("ссылка: не удалось прочитать", zap.String("url", u))
			continue
		}
		a.lg.Info("ссылка прочитана", zap.String("url", u), zap.Int("символов", len([]rune(page))))
		b.WriteString("\n\n[Текст по ссылке " + u + "]\n" + page)
	}
	return b.String()
}

// fetchPageText качает страницу и вытаскивает из HTML читаемый текст.
func fetchPageText(ctx context.Context, rawURL string, maxRunes int) string {
	cctx, cancel := context.WithTimeout(ctx, 12*time.Second)
	defer cancel()
	req, err := http.NewRequestWithContext(cctx, http.MethodGet, rawURL, nil)
	if err != nil {
		return ""
	}
	req.Header.Set("User-Agent", "Mozilla/5.0 (Linux; Android 14) tg-ai-mini")
	req.Header.Set("Accept-Language", "ru,en;q=0.8")
	resp, err := http.DefaultClient.Do(req)
	if err != nil {
		return ""
	}
	defer func() { _ = resp.Body.Close() }()
	if resp.StatusCode < 200 || resp.StatusCode > 299 {
		return ""
	}
	ct := strings.ToLower(resp.Header.Get("Content-Type"))
	if ct != "" && !strings.Contains(ct, "text/") && !strings.Contains(ct, "html") &&
		!strings.Contains(ct, "xml") && !strings.Contains(ct, "json") {
		return ""
	}
	body, err := io.ReadAll(io.LimitReader(resp.Body, 512<<10))
	if err != nil {
		return ""
	}
	page := string(body)
	page = reScript.ReplaceAllString(page, " ")
	page = reStyleR.ReplaceAllString(page, " ")
	page = reNoScr.ReplaceAllString(page, " ")
	page = reTags.ReplaceAllString(page, " ")
	page = html.UnescapeString(page)
	page = reSpaces.ReplaceAllString(page, " ")
	page = strings.TrimSpace(page)
	if maxRunes > 0 {
		if r := []rune(page); len(r) > maxRunes {
			page = string(r[:maxRunes]) + "…"
		}
	}
	return page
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
	a.lg.Info("печатаю…", zap.Int("символов", len([]rune(text))), zap.Duration("прогноз", dur))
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
			a.titles[-id] = ch.Title
		}
	}
	for id, ch := range e.Channels {
		if ch != nil && !ch.Min && ch.AccessHash != 0 {
			cid := -(int64(1_000_000_000_000) + id)
			a.peers[cid] = &tg.InputPeerChannel{ChannelID: id, AccessHash: ch.AccessHash}
			a.titles[cid] = ch.Title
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

// scanDialogs подтягивает access hash'и из списка диалогов (несколько
// страниц по 100) — чтобы находить и старые группы, и людей не из топа.
func (a *app) scanDialogs(ctx context.Context) {
	var (
		offsetDate int
		offsetID   int
		offsetPeer tg.InputPeerClass = &tg.InputPeerEmpty{}
	)
	for page := 0; page < 10; page++ {
		res, err := a.api.MessagesGetDialogs(ctx, &tg.MessagesGetDialogsRequest{
			OffsetDate: offsetDate,
			OffsetID:   offsetID,
			OffsetPeer: offsetPeer,
			Limit:      100,
		})
		if err != nil {
			a.lg.Warn("getDialogs", zap.Error(err))
			return
		}
		var (
			users   []tg.UserClass
			chats   []tg.ChatClass
			dialogs []tg.DialogClass
			msgs    []tg.MessageClass
			more    bool
		)
		switch d := res.(type) {
		case *tg.MessagesDialogs:
			users, chats, dialogs, msgs = d.Users, d.Chats, d.Dialogs, d.Messages
			more = false
		case *tg.MessagesDialogsSlice:
			users, chats, dialogs, msgs = d.Users, d.Chats, d.Dialogs, d.Messages
			more = true
		default:
			return
		}
		a.rememberUserClasses(users)
		a.mu.Lock()
		for _, cc := range chats {
			switch c := cc.(type) {
			case *tg.Chat:
				a.peers[-c.ID] = &tg.InputPeerChat{ChatID: c.ID}
				a.titles[-c.ID] = c.Title
			case *tg.Channel:
				if c.AccessHash != 0 {
					cid := -(int64(1_000_000_000_000) + c.ID)
					a.peers[cid] = &tg.InputPeerChannel{ChannelID: c.ID, AccessHash: c.AccessHash}
					a.titles[cid] = c.Title
				}
			}
		}
		a.mu.Unlock()

		if !more || len(dialogs) == 0 {
			return
		}
		// следующая страница — от последнего диалога
		dl, ok := dialogs[len(dialogs)-1].(*tg.Dialog)
		if !ok {
			return
		}
		// В TL dialog.top_message — это int (id верхнего сообщения), а не объект.
		topID := dl.TopMessage
		if topID == 0 {
			return
		}
		// Дата верхнего сообщения — из d.Messages (нужна для offset_date).
		topDate := 0
		for _, mc := range msgs {
			if m, ok := mc.(*tg.Message); ok && m.ID == topID {
				topDate = m.Date
				break
			}
		}
		peerID, ok := peerToChatID(dl.Peer)
		if !ok {
			return
		}
		a.mu.Lock()
		p, ok := a.peers[peerID]
		a.mu.Unlock()
		if !ok {
			return
		}
		if offsetPeer == p && offsetID == topID {
			return // страница не сдвинулась — дальше смысла нет
		}
		offsetPeer, offsetID, offsetDate = p, topID, topDate
	}
}

// resolveUsername превращает @username (человека, группы, супергруппы,
// канала) в «человеческий» chat id и запоминает peer для запросов.
func (a *app) resolveUsername(ctx context.Context, username string) (int64, bool) {
	username = strings.TrimPrefix(strings.TrimSpace(username), "@")
	if username == "" {
		return 0, false
	}
	res, err := a.api.ContactsResolveUsername(ctx, &tg.ContactsResolveUsernameRequest{
		Username: username,
	})
	if err != nil {
		a.lg.Warn("resolve @username не удался", zap.String("username", username), zap.Error(err))
		return 0, false
	}
	a.rememberUserClasses(res.Users)
	a.mu.Lock()
	for _, cc := range res.Chats {
		switch c := cc.(type) {
		case *tg.Channel:
			if c.AccessHash != 0 {
				cid := -(int64(1_000_000_000_000) + c.ID)
				a.peers[cid] = &tg.InputPeerChannel{ChannelID: c.ID, AccessHash: c.AccessHash}
				a.titles[cid] = c.Title
			}
		case *tg.Chat:
			a.peers[-c.ID] = &tg.InputPeerChat{ChatID: c.ID}
			a.titles[-c.ID] = c.Title
		}
	}
	a.mu.Unlock()
	return peerToChatID(res.Peer)
}

func (a *app) stateLocked(chatID int64) *chatState {
	st, ok := a.chats[chatID]
	if !ok {
		st = &chatState{ownIDs: map[int]bool{}}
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
	req.Header.Set("Authorization", "Bearer "+cfg.APIKey)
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
