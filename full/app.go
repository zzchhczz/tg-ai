package main

import (
	"context"
	"errors"
	"fmt"
	"sort"
	"strings"
	"sync"
	"time"

	"go.uber.org/zap"

	"github.com/gotd/td/tg"
)

// channelOffset — базовые id каналов/супергрупп в «человеческом» виде:
// -1001234567890 = -(1_000_000_000_000 + 1234567890).
// Обычные группы: -123456789, пользователи: 123456789.
const channelOffset = int64(1_000_000_000_000)

const (
	maxStyleSamples = 40  // сколько моих сообщений из ContextChats давать как пример стиля
	maxPeopleInCtx  = 30  // сколько участников перечислять в промпте
	maxReplyLen     = 3000
)

// chatMessage — сообщение в формате OpenAI/OpenRouter.
type chatMessage struct {
	Role    string `json:"role"`
	Content string `json:"content"`
}

type person struct {
	Short string // «Аня»
	Full  string // «Аня Иванова (@anna_iv, id 123456789)»
}

type chatState struct {
	// cancel отменяет ещё не отправленный ответ, если пришло новое сообщение.
	cancel context.CancelFunc
	// история для контекста модели
	history []chatMessage
	// id моих сообщений в этом чате — чтобы понимать «ответ на моё сообщение»
	ownMsgIDs map[int]bool
	// когда последний раз отвечали «самостоятельно» в группе (для Cooldown)
	lastAuto time.Time
}

// App — вся логика автоответчика.
type App struct {
	cfg      Config
	log      *zap.Logger
	api      *tg.API
	llm      *LLM
	peers    *peerCache
	groups   map[int64]GroupConfig
	username string // мой @username (для пингов)
	selfID   int64

	mu       sync.Mutex
	chats    map[int64]*chatState    // история переписок, с которыми работаем
	learned  map[int64]*chatState    // чаты из ContextChats (изучение стиля)
	people   map[int64]person        // кто есть кто
	rootCtx  context.Context
	started  time.Time

	// Глобальный «шлюз» отправки: одна отправка за раз, пауза, лимит в час.
	sendMu   sync.Mutex
	lastSent time.Time
	sentAt   []time.Time

	killedMu sync.Mutex
	killed   map[int64]bool
}

// ---------------- обработка входящих ----------------

// handleNewMessage — новые сообщения в личке и обычных группах.
func (a *App) handleNewMessage(_ context.Context, e tg.Entities, u *tg.UpdateNewMessage) error {
	msg, ok := u.Message.(*tg.Message)
	if !ok {
		return nil
	}
	return a.processMessage(e, msg)
}

// handleNewChannelMessage — новые сообщения в супергруппах и каналах
// (в MTProto супергруппа — это channel, приходят другим апдейтом).
func (a *App) handleNewChannelMessage(_ context.Context, e tg.Entities, u *tg.UpdateNewChannelMessage) error {
	msg, ok := u.Message.(*tg.Message)
	if !ok {
		return nil
	}
	return a.processMessage(e, msg)
}

// processMessage — общая обработка входящего сообщения. Здесь ничего не
// ждём: обновляем историю/контекст и планируем ответ.
func (a *App) processMessage(e tg.Entities, msg *tg.Message) error {
	a.peers.RememberEntities(e)
	a.rememberUsersFromMap(e.Users)

	chatID, ok := chatIDFromPeer(msg.PeerID)
	if !ok {
		return nil
	}
	if a.isKilled(chatID) {
		return nil
	}
	text := strings.TrimSpace(msg.Message)

	// 1. Чаты из ContextChats: копим всё, что видим, для стиля/контекста.
	if a.isLearning(chatID) && text != "" {
		a.learnAppend(chatID, msg, text)
	}

	isGroup := chatID < 0

	// 2. Личка.
	if !isGroup {
		if msg.Out || text == "" {
			return nil
		}
		if !a.isAllowedPrivate(chatID) {
			return nil
		}
		if a.skipByKeyword(text) {
			a.log.Info("skip by keyword", zap.Int64("chat", chatID))
			return nil
		}
		a.appendHistory(chatID, "user", text)
		a.log.Info("incoming", zap.Int64("chat", chatID), zap.String("text", text))
		a.scheduleReply(chatID, false)
		return nil
	}

	// 3. Группа.
	if _, ok := a.groups[chatID]; !ok {
		return nil
	}
	senderID := senderIDFromPeer(msg.FromID)

	if msg.Out {
		// Мои сообщения (с этого же аккаунта, в т.ч. с телефона).
		if text != "" {
			a.recordOwn(chatID, msg.ID, text)
		}
		return nil
	}
	if text == "" {
		return nil
	}
	if a.isBotUser(senderID, e) {
		return nil
	}

	ping := a.isPing(chatID, msg, text)
	line := fmt.Sprintf("%s: %s", a.who(senderID), text)
	if a.skipByKeyword(text) && !ping {
		a.log.Info("skip by keyword", zap.Int64("chat", chatID))
		return nil
	}
	a.appendHistory(chatID, "user", line)
	a.log.Info("incoming",
		zap.Int64("chat", chatID),
		zap.String("from", a.who(senderID)),
		zap.Bool("ping", ping),
		zap.String("text", text))

	if !a.groupAllowed(chatID, ping) {
		return nil
	}
	a.scheduleReply(chatID, ping)
	return nil
}

// groupAllowed решает, отвечать ли в группе: пинг — да, обычное сообщение —
// с шансом ReplyChance и не чаще Cooldown.
func (a *App) groupAllowed(chatID int64, ping bool) bool {
	g, ok := a.groups[chatID]
	if !ok {
		return false
	}
	if ping {
		return true
	}
	if g.ReplyChance <= 0 || randFloat() >= g.ReplyChance {
		return false
	}
	if g.Cooldown > 0 {
		a.mu.Lock()
		st := a.chatStateLocked(chatID)
		last := st.lastAuto
		a.mu.Unlock()
		if time.Since(last) < g.Cooldown {
			return false
		}
	}
	return true
}

// isPing: сообщение — ответ на моё сообщение или упоминание моего @ника.
func (a *App) isPing(chatID int64, msg *tg.Message, text string) bool {
	if hdr, ok := msg.ReplyTo.(*tg.MessageReplyHeader); ok && hdr.ReplyToMsgID != 0 {
		a.mu.Lock()
		st := a.chats[chatID]
		own := st != nil && st.ownMsgIDs[hdr.ReplyToMsgID]
		a.mu.Unlock()
		if own {
			return true
		}
	}
	if a.username != "" && strings.Contains(strings.ToLower(text), "@"+strings.ToLower(a.username)) {
		return true
	}
	return false
}

// ---------------- планирование и отправка ответа ----------------

func (a *App) scheduleReply(chatID int64, ping bool) {
	ctx, cancel := context.WithCancel(a.baseCtx())

	a.mu.Lock()
	st := a.chatStateLocked(chatID)
	if st.cancel != nil {
		st.cancel()
	}
	st.cancel = cancel
	a.mu.Unlock()

	go func() {
		defer cancel()
		sent, auto := a.reply(ctx, chatID)
		if sent && auto {
			a.mu.Lock()
			a.chatStateLocked(chatID).lastAuto = time.Now()
			a.mu.Unlock()
		}
	}()
}

// reply: пауза → OpenRouter → «печатает…» → лимиты → отправка.
// Возвращает (отправлено, был_ли_это_не_пинговый_ответ_в_группе).
func (a *App) reply(ctx context.Context, chatID int64) (bool, bool) {
	delay := randomDelay(a.cfg.DelayMin, a.cfg.DelayMax)
	a.log.Info("reply scheduled", zap.Int64("chat", chatID), zap.Duration("delay", delay))
	if !sleepCtx(ctx, delay) {
		return false, false
	}

	peer, ok := a.peers.Resolve(ctx, a.api, chatID)
	if !ok {
		a.log.Warn("can't resolve peer (access hash unknown)", zap.Int64("chat", chatID))
		return false, false
	}

	llmCtx, cancelLLM := context.WithTimeout(ctx, 90*time.Second)
	text, err := a.llm.Chat(llmCtx, a.systemPrompt(), a.history(chatID),
		a.cfg.Temperature, a.cfg.MaxTokens)
	cancelLLM()
	if err != nil {
		if ctx.Err() == nil {
			a.log.Error("llm request failed", zap.Int64("chat", chatID), zap.Error(err))
		}
		return false, false
	}
	text = sanitizeReply(text, maxReplyLen)
	if text == "" {
		a.log.Warn("empty llm reply", zap.Int64("chat", chatID))
		return false, false
	}

	if err := a.simulateTyping(ctx, peer, text); err != nil {
		return false, false
	}
	if err := a.acquireSendSlot(ctx); err != nil {
		a.log.Warn("send skipped", zap.Int64("chat", chatID), zap.Error(err))
		return false, false
	}

	msgID, err := a.send(ctx, peer, text)
	if err != nil {
		a.log.Error("send failed", zap.Int64("chat", chatID), zap.Error(err))
		return false, false
	}
	a.noteSent()
	a.recordOwn(chatID, msgID, text)
	a.log.Info("replied",
		zap.Int64("chat", chatID),
		zap.Int("chars", len([]rune(text))),
		zap.String("text", text))

	_, isGroup := a.groups[chatID]
	return true, isGroup
}

// simulateTyping держит статус «печатает…» (Telegram гасит его через ~5 с,
// поэтому обновляем каждые 4 с) суммарно около len/cps секунд.
func (a *App) simulateTyping(ctx context.Context, peer tg.InputPeerClass, text string) error {
	cps := a.cfg.TypingMinCPS + randFloat()*(a.cfg.TypingMaxCPS-a.cfg.TypingMinCPS)
	dur := time.Duration(float64(len([]rune(text))) / cps * float64(time.Second))
	if dur < 3*time.Second {
		dur = 3 * time.Second
	}
	if a.cfg.MaxTyping > 0 && dur > a.cfg.MaxTyping {
		dur = a.cfg.MaxTyping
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

// acquireSendSlot ждёт паузу с прошлой отправки и проверяет часовой лимит.
func (a *App) acquireSendSlot(ctx context.Context) error {
	a.sendMu.Lock()
	defer a.sendMu.Unlock()

	now := time.Now()
	a.sentAt = pruneOlder(a.sentAt, now.Add(-time.Hour))
	if a.cfg.MaxPerHour > 0 && len(a.sentAt) >= a.cfg.MaxPerHour {
		return fmt.Errorf("hourly limit reached: %d", a.cfg.MaxPerHour)
	}
	if a.cfg.MinGap > 0 && !a.lastSent.IsZero() {
		if wait := a.cfg.MinGap - now.Sub(a.lastSent); wait > 0 {
			if !sleepCtx(ctx, wait) {
				return ctx.Err()
			}
		}
	}
	return nil
}

func (a *App) noteSent() {
	a.sendMu.Lock()
	defer a.sendMu.Unlock()
	now := time.Now()
	a.lastSent = now
	a.sentAt = append(pruneOlder(a.sentAt, now.Add(-time.Hour)), now)
}

// send отправляет текст с повтором при FLOOD_WAIT и возвращает id сообщения.
// random_id один и тот же, чтобы Telegram не задублировал при ретрае.
func (a *App) send(ctx context.Context, peer tg.InputPeerClass, text string) (int, error) {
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
		var fw *tg.FloodWaitError
		if errors.As(err, &fw) && attempt < 2 {
			wait := time.Duration(fw.Seconds+2) * time.Second
			a.log.Warn("flood wait on send", zap.Duration("wait", wait))
			if !sleepCtx(ctx, wait) {
				return 0, ctx.Err()
			}
			continue
		}
		return 0, err
	}
	return 0, errors.New("send: attempts exhausted")
}

func messageIDFromUpdates(upd tg.UpdatesClass) int {
	switch u := upd.(type) {
	case *tg.Updates:
		for _, item := range u.Updates {
			if id, ok := item.(*tg.UpdateMessageID); ok {
				return id.ID
			}
		}
	case *tg.UpdateShortSentMessage:
		return u.ID
	}
	return 0
}

// recordOwn запоминает моё сообщение: id (для пингов) и текст в историю.
// Дедупликация по id: одно и то же сообщение приходит и из ответа на
// sendMessage, и апдейтом.
func (a *App) recordOwn(chatID int64, msgID int, text string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.chatStateLocked(chatID)
	if msgID != 0 {
		if st.ownMsgIDs[msgID] {
			return
		}
		st.ownMsgIDs[msgID] = true
	}
	if text == "" {
		return
	}
	st.history = append(st.history, chatMessage{Role: "assistant", Content: text})
	if limit := a.cfg.HistoryLimit * 2; limit > 0 && len(st.history) > limit {
		st.history = st.history[len(st.history)-limit:]
	}
}

// ---------------- изучение чатов (ContextChats) ----------------

// learnChats вычитывает последние ContextScanLimit сообщений из каждого
// чата в Cfg.ContextChats: мои сообщения — примеры стиля, пользователи —
// в «кто есть кто».
func (a *App) learnChats(ctx context.Context) {
	a.remindUnresolved()

	for _, chatID := range a.cfg.ContextChats {
		peer, ok := a.peers.Resolve(ctx, a.api, chatID)
		if !ok {
			a.log.Warn("context chat: can't resolve peer", zap.Int64("chat", chatID))
			continue
		}
		hist, err := a.api.MessagesGetHistory(ctx, &tg.MessagesGetHistoryRequest{
			Peer:  peer,
			Limit: a.cfg.ContextScanLimit,
		})
		if err != nil {
			a.log.Warn("context chat: get history failed", zap.Int64("chat", chatID), zap.Error(err))
			continue
		}

		var msgs []tg.MessageClass
		switch h := hist.(type) {
		case *tg.MessagesMessages:
			msgs = h.Messages
			a.peers.rememberClasses(h.Users, h.Chats)
			a.rememberUserClasses(h.Users)
		case *tg.MessagesMessagesSlice:
			msgs = h.Messages
			a.peers.rememberClasses(h.Users, h.Chats)
			a.rememberUserClasses(h.Users)
		case *tg.MessagesChannelMessages:
			msgs = h.Messages
			a.peers.rememberClasses(h.Users, h.Chats)
			a.rememberUserClasses(h.Users)
		}

		mine, total := 0, 0
		a.mu.Lock()
		st := &chatState{ownMsgIDs: map[int]bool{}}
		for _, mc := range msgs {
			m, ok := mc.(*tg.Message)
			if !ok || strings.TrimSpace(m.Message) == "" {
				continue
			}
			role := "user"
			if m.Out {
				role = "assistant"
				mine++
				st.ownMsgIDs[m.ID] = true
			}
			st.history = append(st.history, chatMessage{Role: role, Content: m.Message})
			total++
		}
		a.learned[chatID] = st
		a.mu.Unlock()
		a.log.Info("context chat learned",
			zap.Int64("chat", chatID), zap.Int("messages", total), zap.Int("mine", mine))
	}
}

func (a *App) remindUnresolved() {
	var missing []int64
	for _, id := range a.cfg.PrivateChats {
		if _, ok := a.peers.get(id); !ok {
			missing = append(missing, id)
		}
	}
	for _, g := range a.cfg.Groups {
		if _, ok := a.peers.get(g.ID); !ok {
			missing = append(missing, g.ID)
		}
	}
	for _, id := range a.cfg.ContextChats {
		if _, ok := a.peers.get(id); !ok {
			missing = append(missing, id)
		}
	}
	if len(missing) > 0 {
		a.log.Warn("these chat ids are not in recent dialogs — write to the bot from that chat once to learn the id/access hash",
			zap.Int64s("missing", missing))
	}
}

func (a *App) isLearning(chatID int64) bool {
	for _, id := range a.cfg.ContextChats {
		if id == chatID {
			return true
		}
	}
	return false
}

func (a *App) learnAppend(chatID int64, msg *tg.Message, text string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.learned[chatID]
	if st == nil {
		st = &chatState{ownMsgIDs: map[int]bool{}}
		a.learned[chatID] = st
	}
	role := "user"
	if msg.Out {
		role = "assistant"
		st.ownMsgIDs[msg.ID] = true
	}
	st.history = append(st.history, chatMessage{Role: role, Content: text})
	if limit := a.cfg.ContextScanLimit; limit > 0 && len(st.history) > limit {
		st.history = st.history[len(st.history)-limit:]
	}
}

// systemPrompt = персона из Cfg + блок контекста (стиль + люди).
func (a *App) systemPrompt() string {
	block := a.contextBlock()
	if block == "" {
		return a.cfg.SystemPrompt
	}
	return a.cfg.SystemPrompt + "\n\n" + block
}

// contextBlock собирает: примеры моей речи из ContextChats и список людей.
func (a *App) contextBlock() string {
	a.mu.Lock()
	defer a.mu.Unlock()

	var style []string
	for _, st := range a.learned {
		for _, m := range st.history {
			if m.Role == "assistant" {
				style = append(style, m.Content)
			}
		}
	}
	if len(style) > maxStyleSamples {
		style = style[len(style)-maxStyleSamples:]
	}

	people := make([]string, 0, len(a.people))
	for _, p := range a.people {
		people = append(people, "- "+p.Full)
	}
	sort.Strings(people)
	if len(people) > maxPeopleInCtx {
		people = people[:maxPeopleInCtx]
	}

	var b strings.Builder
	if len(style) > 0 {
		b.WriteString("[Как я пишу — мои реальные сообщения, подражай этому стилю:]\n")
		for _, s := range style {
			s = strings.ReplaceAll(strings.TrimSpace(s), "\n", " ")
			if s == "" {
				continue
			}
			if r := []rune(s); len(r) > 200 {
				s = string(r[:200]) + "…"
			}
			b.WriteString("- «")
			b.WriteString(s)
			b.WriteString("»\n")
		}
	}
	if len(people) > 0 {
		b.WriteString("\n[Люди, с которыми я общаюсь:]\n")
		for _, p := range people {
			b.WriteString(p)
			b.WriteString("\n")
		}
	}
	return strings.TrimSpace(b.String())
}

// ---------------- люди / утилиты ----------------

func (a *App) rememberUsersFromMap(users map[int64]*tg.User) {
	if len(users) == 0 {
		return
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	for _, u := range users {
		a.rememberUserLocked(u)
	}
}

func (a *App) rememberUserClasses(users []tg.UserClass) {
	if len(users) == 0 {
		return
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	for _, uc := range users {
		if u, ok := uc.(*tg.User); ok {
			a.rememberUserLocked(u)
		}
	}
}

func (a *App) rememberUserLocked(u *tg.User) {
	if u == nil || u.ID == 0 {
		return
	}
	name := strings.TrimSpace(u.FirstName + " " + u.LastName)
	if name == "" {
		name = u.FirstName
	}
	if name == "" {
		name = u.Username
	}
	if name == "" {
		name = fmt.Sprintf("id%d", u.ID)
	}
	full := fmt.Sprintf("%s (id %d", name, u.ID)
	if u.Username != "" {
		full += ", @" + u.Username
	}
	full += ")"
	a.people[u.ID] = person{Short: name, Full: full}
}

func (a *App) who(id int64) string {
	if id == 0 {
		return "кто-то"
	}
	a.mu.Lock()
	defer a.mu.Unlock()
	if p, ok := a.people[id]; ok {
		return p.Short
	}
	return fmt.Sprintf("id%d", id)
}

func (a *App) isBotUser(id int64, e tg.Entities) bool {
	if u := e.Users[id]; u != nil {
		return u.Bot
	}
	return false
}

func (a *App) isAllowedPrivate(chatID int64) bool {
	for _, id := range a.cfg.PrivateChats {
		if id == chatID {
			return true
		}
	}
	return false
}

func (a *App) skipByKeyword(text string) bool {
	lower := strings.ToLower(text)
	for _, kw := range a.cfg.SkipKeywords {
		if kw != "" && strings.Contains(lower, kw) {
			return true
		}
	}
	return false
}

// ---------------- история чатов ----------------

func (a *App) chatStateLocked(chatID int64) *chatState {
	st, ok := a.chats[chatID]
	if !ok {
		st = &chatState{ownMsgIDs: map[int]bool{}}
		a.chats[chatID] = st
	}
	return st
}

func (a *App) appendHistory(chatID int64, role, content string) {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.chatStateLocked(chatID)
	st.history = append(st.history, chatMessage{Role: role, Content: content})
	if limit := a.cfg.HistoryLimit * 2; limit > 0 && len(st.history) > limit {
		st.history = st.history[len(st.history)-limit:]
	}
}

func (a *App) history(chatID int64) []chatMessage {
	a.mu.Lock()
	defer a.mu.Unlock()
	st := a.chats[chatID]
	if st == nil {
		return nil
	}
	out := make([]chatMessage, len(st.history))
	copy(out, st.history)
	if lim := a.cfg.HistoryLimit; lim > 0 && len(out) > lim {
		out = out[len(out)-lim:]
	}
	return out
}

// baseCtx — контекст всего приложения; ставится в run() до старта клиента.
func (a *App) baseCtx() context.Context {
	a.mu.Lock()
	defer a.mu.Unlock()
	if a.rootCtx == nil {
		return context.Background()
	}
	return a.rootCtx
}

func (a *App) setBaseCtx(ctx context.Context) {
	a.mu.Lock()
	defer a.mu.Unlock()
	a.rootCtx = ctx
}

// ---------------- kill-свитч: /stop и /start ----------------

// handleControlTelegram — команды от владельца аккаунта (тебе), из любого чата:
//   /stop  — заглушить бота для этого чата
//   /start — снова включить
// Работает, только если пишет сам владелец (msg.Out).
func (a *App) handleControlTelegram(msg *tg.Message) bool {
	if !msg.Out {
		return false
	}
	chatID, ok := chatIDFromPeer(msg.PeerID)
	if !ok {
		return false
	}
	cmd := strings.ToLower(strings.TrimSpace(msg.Message))
	switch {
	case strings.HasPrefix(cmd, "/stop"):
		a.killedMu.Lock()
		a.killed[chatID] = true
		a.killedMu.Unlock()
		go a.log.Info("chat muted by owner", zap.Int64("chat", chatID))
		return true
	case strings.HasPrefix(cmd, "/start") || strings.HasPrefix(cmd, "/unmute"):
		a.killedMu.Lock()
		delete(a.killed, chatID)
		a.killedMu.Unlock()
		go a.log.Info("chat unmuted by owner", zap.Int64("chat", chatID))
		return true
	}
	return false
}

func (a *App) isKilled(chatID int64) bool {
	a.killedMu.Lock()
	defer a.killedMu.Unlock()
	return a.killed[chatID]
}

// ---------------- id из peer ----------------

func chatIDFromPeer(peer tg.PeerClass) (int64, bool) {
	switch p := peer.(type) {
	case *tg.PeerUser:
		return p.UserID, true
	case *tg.PeerChat:
		return -p.ChatID, true
	case *tg.PeerChannel:
		return -(channelOffset + p.ChannelID), true
	}
	return 0, false
}

func senderIDFromPeer(peer tg.PeerClass) int64 {
	if p, ok := peer.(*tg.PeerUser); ok {
		return p.UserID
	}
	return 0
}
