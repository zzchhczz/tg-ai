package main

import (
	"context"
	"sync"

	"github.com/gotd/td/tg"
)

// peerCache хранит InputPeer для чатов, ключ — «человеческий» id из лога
// (123456789 для пользователя, -1234567890 для группы,
// -1001234567890 для супергруппы/канала). Без access hash написать нельзя.
type peerCache struct {
	mu    sync.RWMutex
	peers map[int64]tg.InputPeerClass
}

func newPeerCache() *peerCache {
	return &peerCache{peers: make(map[int64]tg.InputPeerClass)}
}

// RememberEntities вызывается из обработчиков апдейтов: entities приходят
// вместе с каждым сообщением.
func (c *peerCache) RememberEntities(e tg.Entities) {
	if len(e.Users) == 0 && len(e.Chats) == 0 && len(e.Channels) == 0 {
		return
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	for id, u := range e.Users {
		if u != nil && !u.Min && u.AccessHash != 0 {
			c.peers[id] = &tg.InputPeerUser{UserID: id, AccessHash: u.AccessHash}
		}
	}
	for id, ch := range e.Chats {
		if ch != nil {
			c.peers[-id] = &tg.InputPeerChat{ChatID: id}
		}
	}
	for id, ch := range e.Channels {
		if ch != nil && !ch.Min && ch.AccessHash != 0 {
			c.peers[-(channelOffset + id)] = &tg.InputPeerChannel{ChannelID: id, AccessHash: ch.AccessHash}
		}
	}
}

func (c *peerCache) rememberClasses(users []tg.UserClass, chats []tg.ChatClass) {
	c.mu.Lock()
	defer c.mu.Unlock()
	for _, uc := range users {
		if u, ok := uc.(*tg.User); ok && u.AccessHash != 0 {
			c.peers[u.ID] = &tg.InputPeerUser{UserID: u.ID, AccessHash: u.AccessHash}
		}
	}
	for _, cc := range chats {
		switch v := cc.(type) {
		case *tg.Chat:
			c.peers[-v.ID] = &tg.InputPeerChat{ChatID: v.ID}
		case *tg.Channel:
			if v.AccessHash != 0 {
				c.peers[-(channelOffset + v.ID)] = &tg.InputPeerChannel{ChannelID: v.ID, AccessHash: v.AccessHash}
			}
		}
	}
}

func (c *peerCache) get(id int64) (tg.InputPeerClass, bool) {
	c.mu.RLock()
	defer c.mu.RUnlock()
	p, ok := c.peers[id]
	return p, ok
}

// ScanDialogs загружает последние 100 диалогов в кэш (access hash'и).
func (c *peerCache) ScanDialogs(ctx context.Context, api *tg.Client) error {
	res, err := api.MessagesGetDialogs(ctx, &tg.MessagesGetDialogsRequest{
		OffsetPeer: &tg.InputPeerEmpty{},
		Limit:      100,
	})
	if err != nil {
		return err
	}
	switch d := res.(type) {
	case *tg.MessagesDialogs:
		c.rememberClasses(d.Users, d.Chats)
	case *tg.MessagesDialogsSlice:
		c.rememberClasses(d.Users, d.Chats)
	}
	return nil
}

// Resolve возвращает InputPeer по id из конфига/лога: сначала из кэша,
// если нет — обновляет список диалогов и пробует ещё раз.
func (c *peerCache) Resolve(ctx context.Context, api *tg.Client, id int64) (tg.InputPeerClass, bool) {
	if p, ok := c.get(id); ok {
		return p, true
	}
	if err := c.ScanDialogs(ctx, api); err != nil {
		return nil, false
	}
	return c.get(id)
}
