# tg-ai-mini — телефонная микро-версия для Termux

Один файл `main.go`, один бинарник. Отвечает в личке (и в обычных группах, если
`allow` пуст): случайная задержка → OpenRouter → медленное «печатает…» → ответ.

## Что нужно

- Termux (F-Droid или GitHub, не Play Store), `pkg install golang` (1.26+).
- Ключ OpenRouter, номер и пароль 2FA.

## Настройки (вверху `main.go`)

```go
const (
	phone    = "+79991234567"
	password = "пароль-2FA"
	apiKey   = "sk-or-v1-..."
)

// Кому отвечать: id из лога (incoming {"chat": 123456789}).
// Пусто = отвечать всем в личке и обычным группам.
var allow = map[int64]bool{}

// Модель и её ручки. Нули = поле не отправлять (дефолт провайдера).
var settings = chatSettings{
	Model:             "deepseek/deepseek-v4.1-flash", // любая модель OpenRouter
	Temperature:       0.85,
	TopP:              0,    // 0..1, 0 = не отправлять
	TopK:              0,
	MinP:              0,
	PresencePenalty:   0,
	FrequencyPenalty:  0,
	RepetitionPenalty: 0,
	MaxTokens:         250,  // длина ответа
	HistoryLimit:      10,   // сколько последних сообщений чата давать модели

	SupportsImages: true,    // модель видит фото (deepseek v4.1 flash умеет; для текстовых — false)
	MaxImageBytes:  5 << 20, // потолок размера фото

	Reasoning: "off",        // режим рассуждения: "off" | "low" | "medium" | "high" | "max"

	LearnPeople:  true, // добавлять в промпт «кто есть кто» из studyChats
	MaxPeople:    40,   // сколько людей перечислять (0 = все)
	StyleSamples: 60,   // сколько моих сообщений из studyChats брать как стиль
}

// Чаты, которые изучить при старте: мои сообщения → примеры стиля,
// участники → «кто есть кто». Last — сколько последних сообщений прочитать.
var studyChats = []studyChat{
	// {ChatID: 123456789, Last: 200},       // личка с кем-то
	// {ChatID: -1001234567890, Last: 300},  // супергруппа
}

// Пусто = встроенный prompt ниже. Можно написать свой системный промпт.
var systemPrompt = ""

// Доп. промпт: доклеивается в конец (после выученного контекста).
var extraPrompt = ""
```

### Что даёт каждая ручка

- **`Model`** — id модели на OpenRouter. По умолчанию
  `deepseek/deepseek-v4.1-flash` ($0.05/$0.24 за 1M токенов, контекст 1M).
  Любую другую — просто строкой с openrouter.ai.
- **`Temperature`, `TopP`, `TopK`, `MinP`, `Presence/Frequency/RepetitionPenalty`** —
  семплеры; `0` = не отправлять (провайдер применит свои дефолты).
- **`Reasoning`** — `"low"`/`"medium"`/`"high"`: уезжает как
  `reasoning: {effort, exclude: true}` — модель думает дольше, но «мысли» не
  попадают в ответ. `"off"` — обычный режим. Работает для моделей с reasoning
  (deepseek v4.1 flash умеет); для остальных просто игнорируется.
- **`SupportsImages: true`** — бот скачивает фото из сообщения (самый крупный
  размер в пределах `MaxImageBytes`, либо документ `image/*`), кодирует в
  `data:`-URL и кладёт в `content` как `image_url`. **Нужна модель с image
  input** — если модель слепая, OpenRouter вернёт 400; тогда выключи обратно.
- **`studyChats`** — при старте вычитывается история: твои (`out`) сообщения
  идут в промпт как «как я пишу, подражай этому стилю» (до `StyleSamples`,
  каждое обрезается до 200 символов), а встретившиеся пользователи — в список
  «Люди, с которыми я общаюсь» (до `MaxPeople`). Чаты — по id из лога, группы
  с минусом. Медиа без текста пропускаются.
- **`systemPrompt` / `extraPrompt`** — свой системный промпт и добавка к нему.

В логе после каждого ответа печатается расход:

```
ответил {"chat": 123, "text": "...", "prompt_tokens": 680, "completion_tokens": 42, "cost_usd": 0.000044}
```

## Запуск

```bash
cd ~/tg-ai/mini
go mod tidy
go build -trimpath -ldflags="-s -w" -o tg-ai-mini .
termux-wake-lock
./tg-ai-mini
```

Первый запуск спросит код из Telegram (чат с Telegram, не SMS). Сессия ляжет
в `session/session.json`.

## Фон и остановка

- `tmux new -s bot` → `./tg-ai-mini` → `Ctrl+B`, `D`; вернуться `tmux attach -t bot`.
- Или после первого входа: `nohup ./tg-ai-mini > log.txt 2>&1 &`, `tail -f log.txt`.
- Остановить: `pkill tg-ai-mini`.
- Глушить/включать бота в конкретном чате: написать `/stop` или `/start`
  со своего аккаунта.
