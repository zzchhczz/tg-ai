# tg-ai-mini — телефонная микро-версия для Termux

Один файл `main.go`, один бинарник. Отвечает **только в личке**: случайная
задержка `delayMin..delayMax` → OpenRouter → медленное «печатает…» → ответ.
Групп, изучения чатов и демона нет — это тест «как оно вообще себя ведёт».

## Что нужно

- Termux (F-Droid или GitHub, не Play Store).
- `pkg install golang` — версия 1.26+ (проверь `go version`).
- Ключ OpenRouter, номер и пароль 2FA.

## Шаги в Termux

```bash
pkg update && pkg install golang nano
mkdir -p ~/tg-ai-mini && cd ~/tg-ai-mini
nano main.go     # вставь сюда main.go из /workspace/tg-ai-mini
nano go.mod      # вставь сюда go.mod
```

Настройки — в самом верху `main.go`:

```go
phone    = "+79991234567"
password = "пароль-2FA"
apiKey   = "sk-or-v1-..."
allow    = map[int64]bool{} // пусто = отвечаю ВСЕМ в личке (для теста ок)
```

```bash
go mod tidy                 # скачает gotd (~1–2 минуты)
go build -o tg-ai-mini .
termux-wake-lock            # чтобы Android не усыпил Termux
./tg-ai-mini
```

Первый запуск спросит `Код из Telegram (чат с Telegram, не SMS):` — введи код
из чата с Telegram. Появится `вошли в аккаунт … слушаю личные сообщения…`.
Сессия сохранится в `session/session.json`, дальше код не спрашивается.

Напиши с другого аккаунта → в логе:

```
incoming {"chat": 123456789, "text": "привет"}
ответ через {"chat": 123456789, "delay": "1m32s"}
ответил  {"chat": 123456789, "text": "..."}
```

Если `chat` чужой — впиши `123456789: true` в `allow` (или оставь пустым,
пока тестируешь) и перезапусти.

## Фон и остановка

- Проще всего: `pkg install tmux`, `tmux new -s bot`, запустить `./tg-ai-mini`,
  отцепиться `Ctrl+B`, затем `D`. Вернуться: `tmux attach -t bot`.
- Или после первого входа: `nohup ./tg-ai-mini > log.txt 2>&1 &`, лог: `tail -f log.txt`.
- Остановить: `pkill tg-ai-mini` (или Ctrl+C / `tmux kill-session -t bot`).
- Глушить/включать бота в конкретном чате можно из своего аккаунта:
  написать `/stop` — бот там молчит, `/start` — снова отвечает.

## Ограничения этой версии

- Только личные сообщения (группы/супергруппы — в полном `tg-ai`).
- Нет изучения чатов (`ContextChats`), нет `MessagesGetHistory` на старте.
- Лимиты фиксированные: не чаще раза в `minGap` (20 с) и не больше
  `maxPerHour` (15) в час.
- `session/session.json` = доступ к аккаунту: не пересылать. Удалить файл —
  разлогиниться.
- Автоматизация личного аккаунта — серая зона правил Telegram; задержки и
  лимиты тут именно чтобы не спамить.
