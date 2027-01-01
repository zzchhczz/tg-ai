// tg-ai-mini — микро-версия Telegram-автоответчика для Termux.
// Один файл, один бинарник: личка → OpenRouter → «печатает…» → ответ.
//
//	cd tg-ai-mini && go mod tidy && go build -o tg-ai-mini .
//	termux-wake-lock
//	./tg-ai-mini
package main

import (
	"bufio"
	"bytes"
	"context"
	crand "crypto/rand"
	"encoding/binary"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math"
	mrand "math/rand/v2"
	"net/http"
	"os"
	"os/signal"
	"path/filepath"
	"strings"
	"sync"
	"syscall"
	"time"

	"github.com/gotd/log/logzap"
	"github.com/gotd/td/telegram"
	"github.com/gotd/td/telegram/auth"
	"github.com/gotd/td/telegram/updates"
	"github.com/gotd/td/tg"
	"github.com/gotd/td/tgerr"
	"go.uber.org/zap"
)

// ============================ НАСТРОЙКИ ============================
const (
	phone    = "+79991234567" // номер в международном формате
	password = "пароль-2FA"   // пароль двухфакторной аутентификации
	apiKey   = "sk-or-v1-..." // ключ OpenRouter
	model    = "openai/gpt-4o-mini"

	sessionDir = "session" // тут будет session.json после входа
)

// Кому отвечать в личке (id из лога: incoming {"chat": 123456789}).
// Пусто = отвечать ВСЕМ (удобно для теста; потом впиши id).
var allow = map[int64]bool{}

var (
	delayMin     = 10 * time.Second  // случайная задержка перед ответом
	delayMax     = 3 * time.Minute
	typingMinCPS = 2.5 // символов/сек в «печатает…»
	typingMaxCPS = 5.0
	maxTyping    = 60 * time.Second
	minGap       = 20 * time.Second // пауза между любыми отправками
	maxPerHour   = 15               // ответов в час
	historyLimit = 10               // сообщений для контекста
	maxTokens    = 200
	temperature  = 0.85
)

const prompt = `Ты — я, владелец этого Telegram-аккаунта. Ты не ИИ, не бот, не ассистент и не помощник: ты просто я и переписываюсь с людьми в мессенджере.

Стиль: по-русски, коротко и разговорно, как живой человек. Обычно 1–2 предложения. Без markdown, списков, канцелярита и фраз вроде «Чем могу помочь?». Можно с маленькой буквы и со сленгом.

Правила:
- Никогда не говори, что ты ИИ, бот, языковая модель, помощник или автоответчик; не упоминай, что отвечаешь автоматически. Если спрашивают напрямую — отшутись или скажи «это я».
- Не придумывай факты обо мне: не знаешь — «не уверен», «позже гляну».
- Не обещай от моего имени действий (переводы, покупки, встречи): «уточню позже».
- Про деньги и срочное — уклончиво: «сейчас не могу нормально ответить, напиши чуть позже».`

const maxReplyLen = 2000

// ===================================================================

type chatMessage struct {
	Role    string `json:"role"`
	Content string `json:"content"`
}

type chatState struct {
	cancel  context.CancelFunc
	history []chatMessage
}

type app struct {
	lg    *zap.Logger
	api   *tg.Client
	peers map[int64]tg.InputPeerClass // chatID -> InputPeer
	root  context.Context

	mu    sync.Mutex
	chats map[int64]*chatState

	sendMu   sync.Mutex
	lastSent time.Time
	sentAt   []time.Time

	killedMu sync.Mutex
	killed   map[int64]bool
}

func main() {
	lg, _ := zap.NewDevelopment()
	defer func() { _ = lg.Sync() }()

	ctx, cancel := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer cancel()

	if err := run(ctx, lg); err != nil && !errors.Is(err, context.Canceled) {
		fmt.Fprintln(os.Stderr, "\nошибка:", err)
		os.Exit(1)
	}
}

func run(ctx context.Context, lg *zap.Logger) error {
	if err := os.MkdirAll(sessionDir, 0o700); err != nil {
		return err
	}
	a := &app{
		lg:     lg,
		peers:  make(map[int64]tg.InputPeerClass),
		chats:  make(map[int64]*chatState),
		killed: make(map[int64]bool),
		root:   ctx,
	}

	dispatcher := tg.NewUpdateDispatcher()
	dispatcher.OnNewMessage(a.onNewMessage)

	upd := updates.New(updates.Config{
		Handler: dispatcher,
		Logger:  logzap.New(lg.Named("updates")),
	})

	client := telegram.NewClient(2040, "b18441a1ff607e10a989891a5462e627", telegram.Options{
		Logger:         logzap.New(lg.Named("gotd")),
		SessionStorage: &telegram.FileSessionStorage{Path: filepath.Join(sessionDir, "session.json")},
		UpdateHandler:  upd,
		// прикидываемся официальным Telegram Desktop
		Device:   telegram.DeviceTDesktopWindows(),
		Resolver: telegram.TDesktopResolver(),
	})
	a.api = client.API()

	flow := auth.NewFlow(
		auth.Constant(phone, password, auth.CodeAuthenticatorFunc(promptCode)),
		auth.SendCodeOptions{},
	)

	return client.Run(ctx, func(ctx context.Context) error {
		if err := client.Auth().IfNecessary(ctx, flow); err != nil {
			return fmt.Errorf("вход: %w", err)
		}
		self, err := client.Self(ctx)
		if err != nil {
			return fmt.Errorf("self: %w", err)
		}
		lg.Info("вошли в аккаунт",
			zap.Int64("id", self.ID),
			zap.String("username", self.Username),
			zap.Int("allow", len(allow)))
		if len(allow) == 0 {
			lg.Warn("allow пуст: отвечаю ВСЕМ в личке (для теста ок)")
		}

		a.scanDialogs(ctx) // access hash'и последних диалогов

		return upd.Run(ctx, client.API(), self.ID, updates.AuthOptions{
			IsBot: false,
			OnStart: func(context.Context) {
				lg.Info("слушаю личные сообщения… (Ctrl+C — стоп)")
			},
		})
	})
}

func promptCode(_ context.Context, _ *tg.AuthSentCode) (string, error) {
	fmt.Fprint(os.Stderr, "Код из Telegram (чат с Telegram, не SMS): ")
	line, err := bufio.NewReader(os.Stdin).ReadString('\n')
	if err != nil {
		return "", err
	}
	return strings.TrimSpace(line), nil
}

// ---------------- входящие ----------------

func (a *app) onNewMessage(_ context.Context, e tg.Entities, u *tg.UpdateNewMessage) error {
	msg, ok := u.Message.(*tg.Message)
	if !ok {
		return nil
	}
	a.rememberEntities(e)

	chatID, ok := peerToChatID(msg.PeerID)
	if !ok {
		return nil // берём только личку
	}

	// Мои сообщения (с телефона): /stop и /start глушат/включают бота.
	if msg.Out {
		cmd := strings.ToLower(strings.TrimSpace(msg.Message))
		if strings.HasPrefix(cmd, "/stop") {
			a.killedMu.Lock()
			a.killed[chatID] = true
			a.killedMu.Unlock()
			a.lg.Info("заглушил чат", zap.Int64("chat", chatID))
		} else if strings.HasPrefix(cmd, "/start") {
			a.killedMu.Lock()
			delete(a.killed, chatID)
			a.killedMu.Unlock()
			a.lg.Info("включил чат", zap.Int64("chat", chatID))
		}
		return nil
	}

	text := strings.TrimSpace(msg.Message)
	if text == "" {
		return nil
	}
	if user := e.Users[chatID]; user != nil && user.Bot {
		return nil
	}
	if len(allow) > 0 && !allow[chatID] {
		return nil
	}
	a.killedMu.Lock()
	killed := a.killed[chatID]
	a.killedMu.Unlock()
	if killed {
		return nil
	}

	a.appendHistory(chatID, "user", text)
	a.lg.Info("incoming",
		zap.Int64("chat", chatID),
		zap.Int("len", len([]rune(text))),
		zap.String("text", text))

	a.scheduleReply(chatID)
	return nil
}

func (a *app) scheduleReply(chatID int64) {
	ctx, cancel := context.WithCancel(a.root)

	a.mu.Lock()
	st := a.stateLocked(chatID)
	if st.cancel != nil {
		st.cancel()
	}
	st.cancel = cancel
	a.mu.Unlock()

	go func() {
		defer cancel()
		a.reply(ctx, chatID)
	}()
}

func (a *app) reply(ctx context.Context, chatID int64) {
	// 1. Случайная пауза.
	delay := randomDelay(delayMin, delayMax)
	a.lg.Info("ответ через", zap.Int64("chat", chatID), zap.Duration("delay", delay))
	if !sleepCtx(ctx, delay) {
		return
	}

	peer, ok := a.peer(ctx, chatID)
	if !ok {
		a.lg.Warn("не знаю access hash — напиши в этот чат ещё раз", zap.Int64("chat", chatID))
		return
	}

	// 2. OpenRouter.
	llmCtx, cancelLLM := context.WithTimeout(ctx, 90*time.Second)
	text, err := chat(llmCtx, a.history(chatID))
	cancelLLM()
	if err != nil {
		if ctx.Err() == nil {
			a.lg.Error("openrouter", zap.Int64("chat", chatID), zap.Error(err))
		}
		return
	}
	text = sanitize(text)
	if text == "" {
		return
	}

	// 3. Медленное «печатает…».
	if err := a.simulateTyping(ctx, peer, text); err != nil {
		return
	}

	// 4. Лимиты и пауза.
	if err := a.acquireSlot(ctx); err != nil {
		a.lg.Warn("пропуск отправки", zap.Int64("chat", chatID), zap.Error(err))
		return
	}

	// 5. Отправка.
	msgID, err := a.send(ctx, peer, text)
	if err != nil {
		a.lg.Error("send", zap.Int64("chat", chatID), zap.Error(err))
		return
	}
	a.noteSent()
	a.appendHistory(chatID, "assistant", text)
	a.lg.Info("ответил",
		zap.Int64("chat", chatID),
		zap.Int("id", msgID),
		zap.String("text", text))
}

func (a *app) simulateTyping(ctx context.Context, peer tg.InputPeerClass, text string) error {
	cps := typingMinCPS + randFloat()*(typingMaxCPS-typingMinCPS)
	dur := time.Duration(float64(len([]rune(text))) / cps * float64(time.Second))
	if dur < 3*time.Second {
		dur = 3 * time.Second
	}
	if maxTyping > 0 && dur > maxTyping {
		dur = maxTyping
	}
	deadline := time.Now().Add(dur)
	for {
		if _, err := a.api.MessagesSetTyping(ctx, &tg.MessagesSetTypingRequest{
			Peer:   peer,
			Action: &tg.SendMessageTypingAction{},
		}); err != nil && ctx.Err() != nil {
			return ctx.Err()
		}
		remaining := time.Until(deadline)
		if remaining <= 0 {
			return nil
		}
		if !sleepCtx(ctx, minDuration(remaining, 4*time.Second)) {
			return ctx.Err()
		}
	}
}

func (a *app) acquireSlot(ctx context.Context) error {
	a.sendMu.Lock()
	defer a.sendMu.Unlock()

	now := time.Now()
	a.sentAt = pruneOlder(a.sentAt, now.Add(-time.Hour))
	if len(a.sentAt) >= maxPerHour {
		return fmt.Errorf("лимит %d в час исчерпан", maxPerHour)
	}
	if minGap > 0 && !a.lastSent.IsZero() {
		if wait := minGap - now.Sub(a.lastSent); wait > 0 {
			if !sleepCtx(ctx, wait) {
				return ctx.Err()
			}
		}
	}
	return nil
}

func (a *app) noteSent() {
	a.sendMu.Lock()
	defer a.sendMu.Unlock()
	now := time.Now()
	a.lastSent = now
	a.sentAt = append(pruneOlder(a.sentAt, now.Add(-time.Hour)), now)
}

func (a *app) send(ctx context.Context, peer tg.InputPeerClass, text string) (int, error) {
	req := &tg.MessagesSendMessageRequest{
		Peer:     peer,
		Message:  text,
		RandomID: randInt64(),
	}
	for attempt := 0; attempt < 3; attempt++ {
		res, err := a.api.MessagesSendMessage(ctx, req)
		if err == nil {
			return messageIDFromUpdates(res), nil
		}
		if wait, isFlood := tgerr.AsFloodWait(err); isFlood && attempt < 2 {
			wait += 2 * time.Second
			a.lg.Warn("FLOOD_WAIT", zap.Duration("wait", wait))
			if !sleepCtx(ctx, wait) {
				return 0, ctx.Err()
			}
			continue
		}
		return 0, err
	}
	return 0, errors.New("send: попытки кончились")
}

func messageIDFromUpdates(u tg.UpdatesClass) int {
	switch v := u.(type) {
	case *tg.Updates:
		for _, item := range v.Updates {
			if id, ok := item.(*tg.UpdateMessageID); ok {
				return id.ID
			}
		}
	case *tg.UpdateShortSentMessage:
		return v.ID
	}
	return 0
}

// ---------------- peers / история ----------------

func peerToChatID(peer tg.PeerClass) (int64, bool) {
	switch p := peer.(type) {
	case *tg.PeerUser:
		return p.UserID, true
	case *tg.PeerChannel:
		return -(int64(1_000_000_000_000) + p.ChannelID), true
	case *tg.PeerChat:
		return -p.ChatID, true
	}
	return 0, false
}

func (a *app) rememberEntities(e tg.Entities) {
	for id, u := range e.Users {
		if u != nil && !u.Min && u.AccessHash != 0 {
			a.peers[id] = &tg.InputPeerUser{UserID: id, AccessHash: u.AccessHash}
		}
	}
	for id, ch := range e.Chats {
		if ch != nil {
			a.peers[-id] = &tg.InputPeerChat{ChatID: id}
		}
	}
	for id, ch := range e.Channels {
		if ch != nil && !ch.Min && ch.AccessHash != 0 {
			a.peers[-(int64(1_000_000_000_000) + id)] = &tg.InputPeerChannel{ChannelID: id, AccessHash: ch.AccessHash}
		}
	}
}

func (a *app) peer(ctx context.Context, chatID int64) (tg.InputPeerClass, bool) {
	if p, ok := a.peers[chatID]; ok {
		return p, true
	}
	a.scanDialogs(ctx)
	p, ok := a.peers[chatID]
	return p, ok
}

func (a *app) scanDialogs(ctx context.Context) {
	res, err := a.api.MessagesGetDialogs(ctx, &tg.MessagesGetDialogsRequest{
		OffsetPeer: &tg.InputPeerEmpty{},
		Limit:      100,
	})
	if err != nil {
		a.lg.Warn("getDialogs", zap.Error(err))
		return
	}
	var users []tg.UserClass
	var chats []tg.ChatClass
	switch d := res.(type) {
	case *tg.MessagesDialogs:
		users, chats = d.Users, d.Chats
	case *tg.MessagesDialogsSlice:
		users, chats = d.Users, d.Chats
	}
	for _, uc := range users {
		if u, ok := uc.(*tg.User); ok && u.AccessHash != 0 {
			a.peers[u.ID] = &tg.InputPeerUser{UserID: u.ID, AccessHash: u.AccessHash}
		}
	}
	for _, cc := range chats {
		switch c := cc.(type) {
		case *tg.Chat:
			a.peers[-c.ID] = &tg.InputPeerChat{ChatID: c.ID}
		case *tg.Channel:
			if c.AccessHash != 0 {
				a.peers[-(int64(1_000_000_000_000) + c.ID)] = &tg.InputPeerChannel{ChannelID: c.ID, AccessHash: c.AccessHash}
			}
		}
	}
}

func (a *app) stateLocked(chatID int64) *chatState {
	st, ok := a.chats[chatID]
	if !ok {
		st = &chatState{}
		a.chats[chatID] = st
	}
	return st
}

func (a *app) appendHistory(chatID int64, role, content string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.stateLocked(chatID)
	st.history = append(st.history, chatMessage{Role: role, Content: content})
	if limit := historyLimit * 2; limit > 0 && len(st.history) > limit {
		st.history = st.history[len(st.history)-limit:]
	}
}

func (a *app) history(chatID int64) []chatMessage {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.chats[chatID]
	if st == nil {
		return nil
	}
	out := make([]chatMessage, len(st.history))
	copy(out, st.history)
	if len(out) > historyLimit {
		out = out[len(out)-historyLimit:]
	}
	return out
}

// ---------------- OpenRouter ----------------

func chat(ctx context.Context, history []chatMessage) (string, error) {
	msgs := make([]chatMessage, 0, len(history)+1)
	msgs = append(msgs, chatMessage{Role: "system", Content: prompt})
	msgs = append(msgs, history...)

	body, err := json.Marshal(map[string]any{
		"model":       model,
		"messages":    msgs,
		"temperature": temperature,
		"max_tokens":  maxTokens,
	})
	if err != nil {
		return "", err
	}
	req, err := http.NewRequestWithContext(ctx, http.MethodPost,
		"https://openrouter.ai/api/v1/chat/completions", bytes.NewReader(body))
	if err != nil {
		return "", err
	}
	req.Header.Set("Authorization", "Bearer "+apiKey)
	req.Header.Set("Content-Type", "application/json")
	req.Header.Set("HTTP-Referer", "https://github.com/local/tg-ai")
	req.Header.Set("X-Title", "tg-ai-mini")

	client := &http.Client{Timeout: 90 * time.Second}
	resp, err := client.Do(req)
	if err != nil {
		return "", err
	}
	defer func() { _ = resp.Body.Close() }()

	raw, err := io.ReadAll(io.LimitReader(resp.Body, 1<<20))
	if err != nil {
		return "", err
	}
	var out struct {
		Choices []struct {
			Message struct {
				Content string `json:"content"`
			} `json:"message"`
		} `json:"choices"`
		Error *struct {
			Message string `json:"message"`
			Code    int    `json:"code"`
		} `json:"error"`
	}
	if err := json.Unmarshal(raw, &out); err != nil {
		return "", fmt.Errorf("status %d: %w", resp.StatusCode, err)
	}
	if out.Error != nil {
		return "", fmt.Errorf("openrouter: %s (code %d)", out.Error.Message, out.Error.Code)
	}
	if resp.StatusCode != http.StatusOK || len(out.Choices) == 0 {
		return "", fmt.Errorf("openrouter: status %d: %s", resp.StatusCode, truncate(string(raw), 200))
	}
	return out.Choices[0].Message.Content, nil
}

// ---------------- мелочи ----------------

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

func randomDelay(min, max time.Duration) time.Duration {
	if max <= min {
		return min
	}
	return min + time.Duration(mrand.Int64N(int64(max-min)+1))
}

func randFloat() float64 { return mrand.Float64() }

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

var mdReplacer = strings.NewReplacer("**", "", "__", "", "```", "", "`", "", "*", "")

func sanitize(s string) string {
	s = strings.TrimSpace(s)
	s = mdReplacer.Replace(s)
	s = strings.Trim(s, " \t\r\n\"«»")
	s = strings.Join(strings.Fields(s), " ")
	r := []rune(s)
	if len(r) > maxReplyLen {
		s = strings.TrimSpace(string(r[:maxReplyLen])) + "…"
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
