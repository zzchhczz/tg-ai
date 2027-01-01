#!/usr/bin/env bash
# Сборка и установка tg-ai на Debian (systemd). Запускать на сервере от root:
#   bash deploy/install.sh
# Настройки — в config.go (Phone, Password, OpenRouterKey, списки чатов).
set -euo pipefail

SRC_DIR="$(cd "$(dirname "$0")/.." && pwd)"   # папка проекта tg-ai
INSTALL_DIR="/opt/tg-ai"
SERVICE="tg-ai"

# 1. Сборка (нужен Go >= 1.26; на ARM/x86_64 — https://go.dev/dl/)
cd "$SRC_DIR"
if ! command -v go >/dev/null 2>&1; then
  echo "Go не найден. Поставь Go 1.26+ и повтори." >&2
  exit 1
fi
echo "==> go mod tidy"
go mod tidy
echo "==> go build"
go build -trimpath -ldflags="-s -w" -o "$SRC_DIR/tg-ai" .

# 2. Установка
install -d -m 700 "$INSTALL_DIR" "$INSTALL_DIR/session"
install -m 755 "$SRC_DIR/tg-ai" "$INSTALL_DIR/tg-ai"

# 3. Первый вход (код из Telegram) — один раз, интерактивно по SSH
if [ ! -f "$INSTALL_DIR/session/session.json" ]; then
  echo "==> первый вход: сейчас спросит код из Telegram (чат с Telegram, не SMS)"
  ( cd "$INSTALL_DIR" && ./tg-ai )
fi

# 4. systemd-юнит (лог в journal + tg-ai.log; pid-файл не нужен)
install -m 644 "$SRC_DIR/deploy/tg-ai.service" /etc/systemd/system/tg-ai.service
systemctl daemon-reload
systemctl enable --now "$SERVICE"
echo
echo "==> сервис запущен"
systemctl --no-pager --lines=15 status "$SERVICE" || true
echo
echo "Логи:  journalctl -u $SERVICE -f   (или tail -f $INSTALL_DIR/tg-ai.log)"
echo "Стоп:  systemctl stop $SERVICE"
