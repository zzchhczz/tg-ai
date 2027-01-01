package main

import (
	"errors"
	"strings"
	"time"
)

// Официальные ключи Telegram Desktop из открытого исходника tdesktop
// (github.com/telegramdesktop/tdesktop, docs/api_credentials.md).
// my.telegram.org не нужен: с этими ключами клиент представляется
// Telegram Desktop (см. newTelegramClient в main.go).
const (
	defaultAppID   = 2040
	defaultAppHash = "b18441a1ff607e10a989891a5462e627"
)

const defaultSystemPrompt = `Ты — я, владелец этого Telegram-аккаунта. Ты не ИИ, не бот, не ассистент и не помощник: ты просто я и переписываюсь с людьми в мессенджере.

Стиль: по-русски, коротко и разговорно, как живой человек. Обычно 1–2 предложения. Без markdown, списков, канцелярита и фраз вроде «Чем могу помочь?» или «Конечно!». Можно с маленькой буквы и со сленгом.

Правила:
- Никогда не говори, что ты ИИ, бот, языковая модель, помощник или автоответчик; не упоминай, что отвечаешь автоматически. Если спрашивают напрямую — отшутись или скажи «это я», без признаний.
- Не придумывай факты обо мне (где я, с кем, что делал): не знаешь — «не уверен», «позже гляну», «напишу как освобожусь».
- Не обещай от моего имени действий (переводы, покупки, встречи, звонки): «уточню позже».
- Про деньги и срочное — уклончиво: «сейчас не могу нормально ответить, напиши чуть позже».
- В группах отвечай как участник беседы, а не как бот; одно сообщение — 1–2 коротких предложения.`

// ============================================================================
//  НАСТРОЙКИ — правь только этот файл. Потом на домашнем компе:
//      go build -o tg-ai .
//  и на сервер:  scp tg-ai user@server:/opt/tg-ai/
// ============================================================================
var Cfg = Config{
	// ---------- Telegram ----------
	Phone:    "+79991234567", // номер в международном формате
	Password: "пароль-2FA",   // пароль двухфакторной аутентификации
	// APP_ID/APP_HASH трогать не нужно: встроены ключи Telegram Desktop (2040).

	// ---------- OpenRouter ----------
	OpenRouterKey:   "sk-or-v1-...",
	OpenRouterModel: "openai/gpt-4o-mini",

	// ---------- Кому отвечаем в ЛС (id аккаунтов) ----------
	// id появляется в логе при входящем: incoming {"chat": 123456789, ...}
	// Пусто = в личке не отвечаем никому.
	PrivateChats: []int64{},

	// ---------- Группы, в которых можно отвечать ----------
	// Обычные сообщения — с шансом ReplyChance (0 = только если пингуют),
	// и не чаще, чем раз в Cooldown. На пинг (ответ на моё сообщение или
	// упоминание @ника) отвечаем всегда.
	Groups: []GroupConfig{
		// {ID: -1001234567890, ReplyChance: 0.05, Cooldown: 10 * time.Minute},
	},

	// ---------- Какие чаты изучить для контекста ----------
	// При старте бот вычитывает историю этих чатов (личка/группы):
	// твои сообщения идут в примеры стиля, участники — в «кто есть кто».
	// id так же из лога.
	ContextChats:     []int64{},
	ContextScanLimit: 200,

	// ---------- Задержка перед ответом (случайная) ----------
	DelayMin: 15 * time.Second,
	DelayMax: 5 * time.Minute,

	// ---------- «Печатает…» ----------
	TypingMinCPS: 2.5, // символов в секунду
	TypingMaxCPS: 5.0,
	MaxTyping:    90 * time.Second,

	// ---------- Лимиты ----------
	MaxPerHour: 12,             // 0 = по умолчанию (12), -1 = без лимита
	MinGap:     45 * time.Second, // пауза между любыми отправками; -1 = не ждать

	// ---------- Модель ----------
	HistoryLimit: 12,   // сколько сообщений чата давать модели
	MaxTokens:    300,  // длина ответа
	Temperature:  0.85, // разброс речи
	SkipKeywords: []string{"перевод", "перевести", "деньги", "скинь", "карт"},

	// ---------- Персона ----------
	SystemPrompt: defaultSystemPrompt,

	LogLevel: "info",
}

// ---------------------------------------------------------------------------
//  Твоя история с ИИ не хранится на диске:
// ---------------------------------------------------------------------------

// Config — все настройки бота. Править нужно Cfg выше, а не это.
type Config struct {
	// Telegram
	AppID      int
	AppHash    string
	Phone      string
	Password   string
	SessionDir string

	// OpenRouter
	OpenRouterKey     string
	OpenRouterModel   string
	OpenRouterBaseURL string

	// Кому отвечать
	PrivateChats []int64
	Groups       []GroupConfig

	// Контекст
	ContextChats     []int64
	ContextScanLimit int

	// Поведение
	DelayMin     time.Duration
	DelayMax     time.Duration
	TypingMinCPS float64
	TypingMaxCPS float64
	MaxTyping    time.Duration
	MaxPerHour   int
	MinGap       time.Duration
	HistoryLimit int
	MaxTokens    int
	Temperature  float64
	SkipKeywords []string

	SystemPrompt string
	LogLevel     string
	LogFile      string
	PidFile      string
}

// GroupConfig — настройки одной группы.
type GroupConfig struct {
	// ID чата в «человеческом» виде, как в логе: -1001234567890 (супергруппа)
	// или -1234567890 (обычная группа).
	ID int64
	// Шанс ответить на обычное (не пинг) сообщение, 0..1.
	// 0 = отвечать только когда пингуют.
	ReplyChance float64
	// Не отвечать на обычные сообщения чаще, чем раз в Cooldown.
	Cooldown time.Duration
}

// normalize подставляет значения по умолчанию и проверяет обязательные поля.
func (c Config) normalize() (Config, error) {
	if strings.TrimSpace(c.Phone) == "" {
		return c, errors.New("Cfg.Phone не заполнен")
	}
	if c.Password == "" {
		return c, errors.New("Cfg.Password не заполнен (пароль 2FA)")
	}
	if strings.TrimSpace(c.OpenRouterKey) == "" {
		return c, errors.New("Cfg.OpenRouterKey не заполнен")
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
	if c.OpenRouterModel == "" {
		c.OpenRouterModel = "openai/gpt-4o-mini"
	}
	if c.OpenRouterBaseURL == "" {
		c.OpenRouterBaseURL = "https://openrouter.ai/api/v1"
	}

	if c.ContextScanLimit <= 0 {
		c.ContextScanLimit = 200
	}

	if c.DelayMin <= 0 {
		c.DelayMin = 15 * time.Second
	}
	if c.DelayMax <= 0 {
		c.DelayMax = 5 * time.Minute
	}
	if c.DelayMax < c.DelayMin {
		c.DelayMin, c.DelayMax = c.DelayMax, c.DelayMin
	}

	if c.TypingMinCPS <= 0 {
		c.TypingMinCPS = 2.5
	}
	if c.TypingMaxCPS <= 0 {
		c.TypingMaxCPS = 5.0
	}
	if c.TypingMaxCPS < c.TypingMinCPS {
		c.TypingMinCPS, c.TypingMaxCPS = c.TypingMaxCPS, c.TypingMinCPS
	}
	if c.MaxTyping <= 0 {
		c.MaxTyping = 90 * time.Second
	}

	if c.MaxPerHour == 0 {
		c.MaxPerHour = 12
	}
	if c.MinGap == 0 {
		c.MinGap = 45 * time.Second
	}

	if c.HistoryLimit <= 0 {
		c.HistoryLimit = 12
	}
	if c.MaxTokens <= 0 {
		c.MaxTokens = 300
	}
	if c.Temperature <= 0 {
		c.Temperature = 0.85
	}

	for i := range c.SkipKeywords {
		c.SkipKeywords[i] = strings.ToLower(strings.TrimSpace(c.SkipKeywords[i]))
	}

	if strings.TrimSpace(c.SystemPrompt) == "" {
		c.SystemPrompt = defaultSystemPrompt
	}
	if c.LogLevel == "" {
		c.LogLevel = "info"
	}
	if c.LogFile == "" {
		c.LogFile = "tg-ai.log"
	}
	if c.PidFile == "" {
		c.PidFile = "tg-ai.pid"
	}
	return c, nil
}
