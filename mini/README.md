# tg-ai-mini — телефонная микро-версия для Termux

Один файл `main.go`, один бинарник + `config.json`. Отвечает в личке **и в
группах** (обычных и супергруппах): случайная задержка → OpenRouter → медленное
«печатает…» → ответ. Настройка — интерактивный мастер `-setup`.

## Мастер настройки

```bash
./tg-ai-mini -setup      # спрашивает всё, пишет config.json; Enter = текущее значение
```

Блоки: Telegram (номер, 2FA) · OpenRouter (ключ, модель, «видит ли картинки»,
режим рассуждения) · Генерация (temperature, top_p, max_tokens, история) ·
Тайминги и лимиты (мин/макс задержка, скорость печати от/до, макс. «печатает»,
пауза между отправками, ответов в час) · Кому отвечать в личке (id) · Группы
(id групп, шанс и кулдаун ответа на обычное сообщение, всегда ли отвечать на
пинги) · Изучение чатов (`@username` или `id`, можно `:сколько`) · Доп. промпт.

## Изучение чатов: можно писать @username

Формат «Чаты для изучения»: `@durov, @my_group:75, 123456789, -1001234567890:75`

- `@username` человека, группы, супергруппы или канала — бот сам разрешит его в
  id при старте (`contacts.resolveUsername`) и запомнит для запросов;
- числовой id (из лога `incoming {"chat": ...}`; группы — с минусом);
- `:N` — сколько последних сообщений прочитать; **по умолчанию 75**;
- из этих сообщений твои (`out`) идут в промпт как примеры стиля (до
  `style_samples`, каждое обрезается до 200 символов), чужие — только
  считаются/добавляют людей в «кто есть кто» (`max_people`), а вместе они дают
  модели понимание переписки.

В логе после старта:

```
study: чат изучен {"chat": -1001234567890, "название": "Моя группа", "прочитано": 75, "моих": 31, "чужих": 40}
контекст изучен {"моих_сообщений": ..., "людей": ...}
```

## Группы

- Слушаются и обычные группы, и супергруппы/каналы (`UpdateNewChannelMessage`).
- `group_allow: []` — пусто = отвечать во всех группах; иначе только в указанных.
- Пинг (ответ на моё сообщение или упоминание `@твой_ник`) → отвечает **всегда**
  (`group_ping_always_on: true`).
- Обычное сообщение → с шансом `group_reply_chance` (0.15) и не чаще, чем раз в
  `group_cooldown_sec` (300 с) — чтобы не спамить.
- В истории чата сообщения группы идут как «Имя: текст», чтобы модель понимала,
  кто что сказал.

## Запуск

```bash
cd ~/tg-ai/mini
go mod tidy
go build -trimpath -ldflags="-s -w" -o tg-ai-mini .
termux-wake-lock
./tg-ai-mini            # первый раз спросит код из Telegram (чат с Telegram)
```

Сессия: `session/session.json` (путь — `session_dir`). Фон: `tmux new -s bot`
(`Ctrl+B`, `D`) или `nohup ./tg-ai-mini > log.txt 2>&1 &`. Стоп: `pkill tg-ai-mini`.
Глушить/включать чат с телефона: `/stop` и `/start` от своего аккаунта.

## Если не отвечает — смотри лог

```
пропуск: чат не в allow (добавь id в config.json → allow) {"chat": 123}
пропуск: группа не в group_allow ... {"chat": -100..., "название": "..."}
пропуск: пишет бот
пропуск: чат заглушён (/start ...)
пропуск: не текст и не картинка (медиа/стикер/сервисное)
пинг в группе (ответ на моё / @ник) {"chat": ..., "от": "Аня"}
incoming  {"chat": ..., "название": ..., "фото": false, "text": "..."}
ответ через {"chat": ..., "delay": "1m32s"}
ответил   {"chat": ..., "text": "...", "prompt_tokens": 680, "completion_tokens": 42, "cost_usd": 0.000044}
openrouter {"chat": ..., "error": "..."}
```

Фильтр: `./tg-ai-mini 2>&1 | grep -iE "incoming|ответ|пропуск|пинг|openrouter|error"`

## config.json (по умолчанию)

```json
{
  "phone": "+79991234567", "password": "пароль-2FA", "api_key": "sk-or-v1-...",
  "model": "deepseek/deepseek-v4.1-flash",
  "temperature": 0.85, "top_p": 0, "top_k": 0, "min_p": 0,
  "presence_penalty": 0, "frequency_penalty": 0, "repetition_penalty": 0,
  "max_tokens": 250, "history_limit": 10,
  "supports_images": true, "max_image_bytes": 5242880, "reasoning": "off",
  "delay_min_sec": 10, "delay_max_sec": 180,
  "typing_min_cps": 2.5, "typing_max_cps": 5, "max_typing_sec": 60,
  "min_gap_sec": 20, "max_per_hour": 15,
  "allow": [],
  "group_allow": [], "group_reply_chance": 0.15, "group_cooldown_sec": 300,
  "group_ping_always_on": true,
  "study_chats": [ {"username": "durov", "last": 75}, {"chat_id": 123456789, "last": 75} ],
  "learn_people": true, "max_people": 40, "style_samples": 60,
  "system_prompt": "", "extra_prompt": "", "session_dir": "session"
}
```

- `reasoning`: `"off" | "low" | "medium" | "high" | "max"` → `reasoning: {effort, exclude: true}`.
- `supports_images: true` — фото из сообщения скачивается (самый крупный размер ≤
  `max_image_bytes`) и уходит модели как `image_url`; DeepSeek V4.1 Flash видит
  картинки нативно, текстовым моделям ставь `false`.
- Нули у `top_p/top_k/min_p/*_penalty` = поле не отправляется.
- `system_prompt` пуст → встроенный промпт; `extra_prompt` доклеивается в конец.
