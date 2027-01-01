# tg-ai-mini — телефонная микро-версия для Termux

Один файл `main.go`, один бинарник + `config.json`. Отвечает в личке (и в
обычных группах, если `allow` пуст): случайная задержка → OpenRouter →
медленное «печатает…» → ответ.

## Настройка: мастер `-setup`

Ничего в коде править не надо. Всё спрашивается интерактивно и пишется в
`config.json` (повторный запуск `./tg-ai-mini -setup` — переспросит с текущими
значениями, Enter = оставить):

```bash
./tg-ai-mini -setup
```

Что спрашивает:

| Блок | Вопросы |
|---|---|
| Telegram | номер, пароль 2FA |
| OpenRouter | ключ API, модель, «видит ли модель картинки?», режим рассуждения |
| Генерация | temperature, top_p, max_tokens, история сообщений |
| Тайминги | мин/макс задержка перед ответом (сек), скорость печати от/до (симв/с), макс. длительность «печатает…», пауза между отправками, ответов в час |
| Кому отвечать | id чатов через запятую (пусто = всем) |
| Изучение чатов | `id:сколько` через запятую — вычитывается история: твои сообщения → стиль, участники → «кто есть кто» |
| Промпт | доп. промпт одной строкой |

В конце предлагает открыть `config.json` в редакторе — там же `system_prompt`
(пусто = встроенный) и остальные поля.

## Запуск

```bash
cd ~/tg-ai/mini
go mod tidy
go build -trimpath -ldflags="-s -w" -o tg-ai-mini .
termux-wake-lock
./tg-ai-mini            # первый раз спросит код из Telegram (чат с Telegram)
```

Сессия ляжет в `session/session.json` (путь меняется `session_dir` в конфиге).

## Если не отвечает — смотри лог

Каждый пропуск теперь логируется с причиной:

```
пропуск: чат не в allow (добавь id в config.json → allow) {"chat": 123456789}
пропуск: пишет бот
пропуск: чат заглушён (/start со своего аккаунта — включить)
пропуск: не текст и не картинка (медиа/стикер/сервисное)
incoming  {"chat": 123456789, "фото": false, "text": "..."}
ответ через {"chat": 123456789, "delay": "1m32s"}
ответил   {"chat": 123456789, "text": "...", "prompt_tokens": 680, "completion_tokens": 42, "cost_usd": 0.000044}
openrouter {"chat": ..., "error": "..."}          ← ошибка запроса к модели
```

Фильтр, чтобы не утонуть в debug-пингах:

```bash
./tg-ai-mini 2>&1 | grep -iE "incoming|ответ|пропуск|openrouter|access hash|error"
```

## config.json целиком (значения по умолчанию)

```json
{
  "phone": "+79991234567",
  "password": "пароль-2FA",
  "api_key": "sk-or-v1-...",
  "model": "deepseek/deepseek-v4.1-flash",
  "temperature": 0.85,
  "top_p": 0,
  "top_k": 0,
  "min_p": 0,
  "presence_penalty": 0,
  "frequency_penalty": 0,
  "repetition_penalty": 0,
  "max_tokens": 250,
  "history_limit": 10,
  "supports_images": true,
  "max_image_bytes": 5242880,
  "reasoning": "off",
  "delay_min_sec": 10,
  "delay_max_sec": 180,
  "typing_min_cps": 2.5,
  "typing_max_cps": 5,
  "max_typing_sec": 60,
  "min_gap_sec": 20,
  "max_per_hour": 15,
  "allow": [],
  "study_chats": [],
  "learn_people": true,
  "max_people": 40,
  "style_samples": 60,
  "system_prompt": "",
  "extra_prompt": "",
  "session_dir": "session"
}
```

- `reasoning`: `"off"` | `"low"` | `"medium"` | `"high"` | `"max"` — уходит как
  `reasoning: {effort, exclude: true}` (мысли не попадают в ответ).
- `supports_images: true` — бот скачивает фото из сообщения (самый крупный
  размер ≤ `max_image_bytes` или документ `image/*`) и шлёт его модели как
  `image_url`. DeepSeek V4.1 Flash читает картинки нативно; для текстовой модели
  поставь `false`.
- Нули у `top_p/top_k/min_p/*_penalty` = поле не отправляется (дефолт провайдера).
- `study_chats`: `[{"chat_id": 123456789, "last": 200}]` — при старте читает
  последние `last` сообщений чата; твои (out) → примеры стиля (до `style_samples`,
  каждое обрезается до 200 символов), встреченные пользователи → список людей
  (до `max_people`, выключается `learn_people: false`).

## Фон и остановка

- `tmux new -s bot` → `./tg-ai-mini` → `Ctrl+B`, `D`; вернуться `tmux attach -t bot`.
- Или после первого входа: `nohup ./tg-ai-mini > log.txt 2>&1 &`, `tail -f log.txt`.
- Остановить: `pkill tg-ai-mini`.
- Глушить/включать бота в конкретном чате: написать `/stop` или `/start`
  со своего аккаунта.
