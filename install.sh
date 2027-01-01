#!/usr/bin/env bash
# tg-ai — автоустановка.
#   git clone https://github.com/zzchhczz/tg-ai.git && cd tg-ai && bash install.sh
#
# Termux -> mini: собирает и запускает мастер настройки (пишет mini/config.json).
# Linux  -> full: правит full/config.go (там настройки в коде) и собирает.
# Принудительно:  bash install.sh mini   |   bash install.sh full
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"

is_termux() {
  [ -n "${PREFIX:-}" ] || return 1
  case "$PREFIX" in
    *com.termux*) return 0 ;;
    *) return 1 ;;
  esac
}

MODE="${1:-auto}"
if [ "$MODE" = "auto" ]; then
  if is_termux; then MODE=mini; else MODE=full; fi
fi

# ---------- Go ----------
if ! command -v go >/dev/null 2>&1; then
  if is_termux; then
    echo "==> Ставлю Go (pkg install golang)…"
    pkg update -y >/dev/null 2>&1 || true
    pkg install -y golang
  else
    echo "Go не найден. Нужен Go 1.26+ (https://go.dev/dl/), потом повтори:" >&2
    echo "  bash install.sh $MODE" >&2
    exit 1
  fi
fi
echo "==> $(go version)"

case "$MODE" in
  mini) DIR="$ROOT/mini"; BIN="tg-ai-mini" ;;
  full) DIR="$ROOT/full"; BIN="tg-ai" ;;
  *) echo "режим должен быть mini или full" >&2; exit 1 ;;
esac

# ---------- full: конфиг в config.go — подставляем заглушки ----------
if [ "$MODE" = "full" ] && grep -q 'sk-or-v1-\.\.\.' "$DIR/config.go"; then
  CFG="$DIR/config.go"
  echo
  echo "==> Настройки (запишутся в $CFG)"
  read -r -p "Номер Telegram (+7999…): " PHONE
  read -r -p "Пароль 2FA: " PASS
  read -r -p "Ключ OpenRouter (sk-or-v1-…): " KEY
  PHONE="$(printf '%s' "$PHONE" | tr -d '[:space:]')"
  PASS="$(printf '%s' "$PASS" | tr -d '\r\n')"
  KEY="$(printf '%s' "$KEY" | tr -d '[:space:]')"
  go_lit()  { printf '"%s"' "$(printf '%s' "$1" | sed -e 's/[\\"]/\\&/g')"; }
  sed_lit() { printf '%s' "$1" | sed -e 's/[\\&|]/\\&/g'; }
  sed -i "s|\"+79991234567\"|$(sed_lit "$(go_lit "$PHONE")")|" "$CFG"
  sed -i "s|\"пароль-2FA\"|$(sed_lit "$(go_lit "$PASS")")|" "$CFG"
  sed -i "s|\"sk-or-v1-\.\.\.\"|$(sed_lit "$(go_lit "$KEY")")|" "$CFG"
fi

# ---------- сборка ----------
cd "$DIR"
echo "==> go mod tidy"
go mod tidy
echo "==> go build (первый раз 3–5 минут, тишина — это нормально)"
go build -trimpath -ldflags="-s -w" -o "$BIN" .
echo "==> собрано: $DIR/$BIN"

# ---------- mini: мастер настройки (config.json) ----------
if [ "$MODE" = "mini" ] && [ ! -f config.json ]; then
  echo
  ./"$BIN" -setup
fi

if is_termux; then termux-wake-lock 2>/dev/null || true; fi

echo
echo "==> Сейчас запустится вход: введи код из чата с Telegram (не SMS)."
if [ "$MODE" = "full" ]; then
  echo "    После входа: Ctrl+C и в фоне —  cd $DIR && ./tg-ai -daemon"
else
  echo "    Фон: tmux (Ctrl+B, D) или nohup ./$BIN > log.txt 2>&1 &"
  echo "    Перенастроить позже: ./$BIN -setup   (правит config.json, без пересборки)"
fi
echo

exec "./$BIN"
