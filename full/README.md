# tg-ai — Telegram-юзербот с ИИ (Go + gotd/td + OpenRouter)

Скрипт логинится в **твой** аккаунт Telegram (MTProto, притворяется Telegram Desktop),
слушает личные сообщения и группы, отвечает за тебя текстом от OpenRouter:

- случайная задержка `DelayMin..DelayMax` (по умолчанию до 5 минут);
- медленное «печатает…» (2.5–5 символов/сек, обновляется каждые 4 с);
- **личка** — отвечает только id из `PrivateChats`;
- **группы** — из `Groups`: на пинг (ответ на моё сообщение или `@юзернейм`) отвечает
  всегда; на обычные сообщения — с шансом `ReplyChance` и не чаще `Cooldown`;
- **контекст**: чаты из `ContextChats` вычитываются при старте — твои сообщения
  идут как примеры стиля, участники — как «кто есть кто» в промпт;
- пропуск по стоп-словам, пауза `MinGap` и лимит `MaxPerHour`, `FLOOD_WAIT`-ретраи;
- `/stop` и `/start` моими сообщениями (с телефона) глушат/включают бота в чате.

## Всё настраивается в `config.go`

Открой [config.go](config.go) — в самом верху переменная `Cfg`, там всё:

```go
var Cfg = Config{
	Phone:    "+79991234567",
	Password: "пароль-2FA",
	OpenRouterKey: "sk-or-v1-...",
	PrivateChats: []int64{},   // id из лога: incoming {"chat": 123456789}
	Groups: []GroupConfig{
		{ID: -1001234567890, ReplyChance: 0.05, Cooldown: 10 * time.Minute},
	},
	ContextChats: []int64{},   // какие чаты изучить для стиля/контекста
	DelayMin: 15 * time.Second,
	DelayMax: 5 * time.Minute,
	...
	SystemPrompt: defaultSystemPrompt, // персона — тоже здесь
}
```

`APP_ID`/`APP_HASH` не трогай: встроены официальные ключи Telegram Desktop (2040),
`my.telegram.org` не нужен. Клиент шлёт `Device: DeviceTDesktopWindows()` и
`Resolver: TDesktopResolver()` — неотличим от десктопа.

## Сборка (на домашнем компе)

```bash
cd tg-ai
go mod tidy            # go >= 1.26; подтянет gotd v0.180.0
go build -trimpath -ldflags="-s -w" -o tg-ai .
```

Бинарник статический, cgo не нужен. Кросс-сборка под x86_64 VPS с ARM-машины:
`CGO_ENABLED=0 GOOS=linux GOARCH=amd64 go build -trimpath -ldflags="-s -w" -o tg-ai-linux-amd64 .`

## Запуск на сервере (Debian, чистый SSH)

```bash
mkdir -p /opt/tg-ai && cd /opt/tg-ai
scp tg-ai user@server:/opt/tg-ai/      # с домашнего компа

# 1) первый раз — в терминале, чтобы ввести код
./tg-ai
#   Telegram code (из чата с Telegram): 12345     <- вводишь код
#   ... logged in ... listening for updates

# 2) уйти в фон (переживает Ctrl+C и закрытие SSH)
./tg-ai -daemon
```

`-daemon` запускает копию себя через `setsid` с `stdin/stdout/stderr → /dev/null`
и сразу возвращает приглашение. Пишет лог `tg-ai.log` и pid `tg-ai.pid`.

```bash
tail -f tg-ai.log      # смотреть
kill $(cat tg-ai.pid)  # остановить
./tg-ai -daemon        # снова запустить
```

Если код при первом входе не спросился (или запускаешь сразу `-daemon` на новом
сервере), сначала попроси код явно — он придёт в чат с Telegram, потом запускай:

```bash
./tg-ai -code
./tg-ai -daemon
```

Хочешь systemd вместо `-daemon` — можно прогнать на сервере `bash deploy/install.sh`
(соберёт, поставит в `/opt/tg-ai`, один раз спросит код и включит юнит
`deploy/tg-ai.service`). Но `-daemon` проще: без systemd и без `.env`.

## Как узнать id чатов

Запусти в терминале с пустыми списками: в логе появится
`incoming {"chat": -1001234567890, "from": "Аня", ...}` (группы — отрицательные,
супергруппы — `-100…`, пользователи — положительные). Впиши в `config.go`,
пересобери, положи бинарник, перезапусти.

Если id из списков есть, а в логе `can't resolve peer` — напиши в этот чат
один раз (или открой его в Telegram), чтобы бот увидел access hash; при старте
также сканируются последние диалоги.

## Изучение контекста (`ContextChats`)

При старте бот для каждого id из `ContextChats` вычитывает до `ContextScanLimit`
(200) последних сообщений: твои сообщения (`out`) → в промпт как «как я пишу,
подражай»; пользователи → в «Люди, с которыми я общаюсь». Для этого нужны
`MessagesGetHistory` — обычные группы/личка/супергруппы, где ты состоишь.

## Важно про риски

- Автоматизация личного аккаунта — серая зона правил Telegram. От спама защищают
  задержки, лимиты, allowlist и стоп-слова; не задирай `ReplyChance`/`MaxPerHour`.
- `session/session.json` — ключи от аккаунта: `chmod 600`, не коммить, один
  экземпляр на аккаунт.
- Люди могут думать, что с ними говоришь ты. Это твоя ответственность —
  для важных/денежных тем лучше не отвечать автоматически (`SkipKeywords`).

## Файлы

```
main.go       запуск, Telegram-клиент (обновления, сессия), -daemon, -code, лог
app.go        обработка ЛС/групп, пинги, планирование, «печатает…», лимиты
config.go     ВСЕ настройки (Cfg) + normalize()
humanize.go   случайные задержки, random_id, чистка markdown
peers.go      кэш InputPeer (access hash), разбор id «как в логе»
openrouter.go клиент OpenRouter chat/completions
```
