package main

import (
	"context"
	crand "crypto/rand"
	"encoding/binary"
	"math"
	mrand "math/rand/v2"
	"strings"
	"time"
)

const maxReplyLen = 3000

// sleepCtx спит d секунд; false — если контекст отменили раньше.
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

// randomDelay — равномерное случайное число в [min, max].
func randomDelay(min, max time.Duration) time.Duration {
	if max <= min {
		return min
	}
	return min + time.Duration(mrand.Int64N(int64(max-min)+1))
}

func randFloat() float64 {
	return mrand.Float64()
}

// randInt64 — положительный random_id для messages.sendMessage.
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

var markdownReplacer = strings.NewReplacer(
	"**", "", "__", "", "```", "", "`", "", "*", "",
)

// sanitizeReply убирает markdown-мусор, цитаты и лишние пробелы,
// чтобы сообщение выглядело как написанное человеком в мессенджере.
func sanitizeReply(s string, maxRunes int) string {
	s = strings.TrimSpace(s)
	s = markdownReplacer.Replace(s)
	s = strings.Trim(s, " \t\r\n\"«»")
	s = strings.Join(strings.Fields(s), " ")
	r := []rune(s)
	if maxRunes > 0 && len(r) > maxRunes {
		s = strings.TrimSpace(string(r[:maxRunes])) + "…"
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
