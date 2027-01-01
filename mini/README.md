# tg-ai-mini — телефонная микро-версия для Termux

Один файл `main.go`, бинарник + `config.json`. Отвечает в личке и в группах
(обычные и супергруппы): случайная задержка → OpenRouter → «печатает…» → ответ.
Вывод — понятные строки на русском, настройка — ASCII-меню.

## Настройка: ASCII-меню `-setup`

```bash
./tg-ai-mini -setup
```

```
╔══════════════════════════════════════════════════════════════╗
║                   tg-ai-mini · настройка                     ║
╠══════════════════════════════════════════════════════════════╣
║  1  Telegram      …4567 · 2FA вкл                            ║
║  2  Модель        deepseek/deepseek-v4.1-flash               ║
║  3  Генерация     temp 0.85 · top_p авто · 250 ток. · …      ║
║  4  Картинки/ссылки  картинки вкл · ссылки выкл              ║
║  5  Рассуждение   off                                        ║
║  6  Тайминги      10–180 с · печать 2.5–5 · 15/час           ║
║  7  Личка         все                                        ║
║  8  Группы        группы: все · шанс 0.15 · кулдаун 300 с …  ║
║  9  Изучение      @durov, 1826187817, +2                     ║
║  10 Промпты       системный встроенный · доп. выкл           ║
╠══════════════════════════════════════════════════════════════╣
║  s  сохранить и выйти       e  открыть config.json в редакторе║
║  q  выйти без сохранения    (Enter = текущее значение)       ║
╚══════════════════════════════════════════════════════════════╝
Выбор:
```

- цифра → открыть раздел, Enter — назад в меню; `s` — сохранить, `q` — выйти без сохранения;
- `10 Промпты`: системный промпт и доп. промпт — оставить / ввести строкой /
  открыть в редакторе (`$EDITOR`, по умолчанию nano) / очистить;
- всё лежит в `config.json` (`system_prompt`, `extra_prompt` и т.д.), можно
  править и руками (`e` — редактор прямо из меню).

## Понятный вывод вместо zap-простыни

Внутренние логи gotd заглушены. В консоль идут только строки вида:

```
16:03:12  вошли в аккаунт  id=123456789  username=durov
16:03:12  study: чат изучен  chat=1826187817  название=Аня  прочитано=75  моих=41  чужих=30
16:03:14  incoming  chat=1826187817  название=Аня  фото=нет  text="привет"
16:03:14  ответ через  chat=1826187817  delay=1m12s
16:04:26  печатаю…  символов=17  прогноз=6.8s
16:04:33  ответил  chat=1826187817  text="привет, как дела?"  prompt_tokens=680  completion_tokens=18  cost_usd=0.00004
```

Пропуски тоже с причиной: `пропуск: чат не в allow`, `пропуск: пишет бот`,
`пропуск: не текст и не картинка (медиа/стикер/сервисное)`, `пропуск: группа, обычное сообщение (шанс...)`.
Отладочные строки — только при `"verbose": true` в config.json.

## @username вместо ID

Везде, где раньше требовался id, можно писать `@ник`:

- `allow` / `allow_usernames` — кому отвечать в личке (`@durov` или id);
- `group_allow` / `group_allow_usernames` — в каких группах отвечать (`@my_group` или id);
- `study_chats` — какие чаты изучить при старте (`@durov:75`, id или без `:N` → 75).

Ники разрешаются в id при запуске через `contacts.resolveUsername` (нужен
публичный юзернейм; для приватных чатов без ника — числовой id из лога).

## Ссылки (`follow_links`)

Если `"follow_links": true`, бот находит в сообщении до 3 ссылок `http(s)://…`,
скачивает страницу (таймаут 12 с, до 512 КБ), выкидывает script/style/теги и
доклеивает к сообщению `[Текст по ссылке URL] …` (до `link_max_chars` символов,
по умолчанию 3000). В логе: `читаю ссылку url=…`, `ссылка прочитана … символов=…`.

## Группы

- Слушаются и обычные группы, и супергруппы (`UpdateNewChannelMessage`).
- `group_allow` пуст → отвечать во всех группах; иначе только в указанных.
- Пинг (ответ на моё сообщение / упоминание `@твой_ник`) → отвечает всегда
  (`group_ping_always_on`).
- Обычное сообщение → шанс `group_reply_chance` (0.15) и не чаще раз в
  `group_cooldown_sec` (300 с).
- В истории группы сообщения идут как «Имя: текст».

## Изучение чатов

`study_chats`: при старте читаются последние `last` сообщений (по умолчанию 75):
твои (`out`) → примеры стиля в промпт (до `style_samples`), чужие — в «кто есть
кто» (до `max_people`). В логе: `study: чат изучен … моих=… чужих=…`.

## Запуск и фон

```bash
cd ~/tg-ai/mini && go mod tidy && go build -trimpath -ldflags="-s -w" -o tg-ai-mini .
termux-wake-lock
./tg-ai-mini                                     # первый раз спросит код из Telegram
# фон: tmux new -s bot  → ./tg-ai-mini → Ctrl+B, D;   или: nohup ./tg-ai-mini > log.txt 2>&1 &
pkill tg-ai-mini                                 # стоп
```

`/stop` и `/start` со своего аккаунта глушат/включают бота в конкретном чате.

## config.json (по умолчанию)

```json
{
  "phone": "+79991234567", "password": "пароль-2FA", "api_key": "sk-or-v1-...",
  "model": "deepseek/deepseek-v4.1-flash",
  "temperature": 0.85, "top_p": 0, "top_k": 0, "min_p": 0,
  "presence_penalty": 0, "frequency_penalty": 0, "repetition_penalty": 0,
  "max_tokens": 250, "history_limit": 10,
  "supports_images": true, "max_image_bytes": 5242880,
  "follow_links": false, "link_max_chars": 3000,
  "reasoning": "off",
  "delay_min_sec": 10, "delay_max_sec": 180,
  "typing_min_cps": 2.5, "typing_max_cps": 5, "max_typing_sec": 60,
  "min_gap_sec": 20, "max_per_hour": 15,
  "allow": [], "allow_usernames": [],
  "group_allow": [], "group_allow_usernames": [],
  "group_reply_chance": 0.15, "group_cooldown_sec": 300, "group_ping_always_on": true,
  "study_chats": [ {"username": "durov", "last": 75}, {"chat_id": 1826187817, "last": 75} ],
  "learn_people": true, "max_people": 40, "style_samples": 60,
  "system_prompt": "", "extra_prompt": "", "session_dir": "session", "verbose": false
}
```

- `reasoning`: `"off" | "low" | "medium" | "high" | "max"` → `reasoning: {effort, exclude: true}`.
- `supports_images: true` — фото из сообщения скачивается (самый крупный размер ≤
  `max_image_bytes`) и уходит модели как `image_url`.
- нули у `top_p/top_k/min_p/*_penalty` = поле не отправляется;
- `system_prompt` пуст → встроенный промпт; `extra_prompt` доклеивается в конец.
