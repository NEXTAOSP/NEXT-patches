// SPDX-License-Identifier: Apache-2.0
package main

import (
	"encoding/base64"
	"strings"
	"sync"
	"time"
)

type rateBucket struct {
	tokens float64
	last   time.Time
}

type rateLimiter struct {
	mu       sync.Mutex
	buckets  map[string]*rateBucket
	perMin   float64
	capacity float64
	lastGC   time.Time
}

func newRateLimiter(perMinute, burst int) *rateLimiter {
	return &rateLimiter{
		buckets:  make(map[string]*rateBucket),
		perMin:   float64(perMinute),
		capacity: float64(burst),
		lastGC:   time.Now(),
	}
}

func (l *rateLimiter) allow(key string) bool {
	if key == "" {
		key = "unknown"
	}
	now := time.Now()
	l.mu.Lock()
	defer l.mu.Unlock()
	if now.Sub(l.lastGC) > 5*time.Minute {
		for existing, bucket := range l.buckets {
			if now.Sub(bucket.last) > 10*time.Minute {
				delete(l.buckets, existing)
			}
		}
		l.lastGC = now
	}
	bucket := l.buckets[key]
	if bucket == nil {
		bucket = &rateBucket{tokens: l.capacity, last: now}
		l.buckets[key] = bucket
	}
	bucket.tokens += now.Sub(bucket.last).Minutes() * l.perMin
	if bucket.tokens > l.capacity {
		bucket.tokens = l.capacity
	}
	bucket.last = now
	if bucket.tokens < 1 {
		return false
	}
	bucket.tokens--
	return true
}

type nonceCache struct {
	mu      sync.Mutex
	entries map[string]int64
	lastGC  int64
}

func newNonceCache() *nonceCache {
	return &nonceCache{entries: make(map[string]int64)}
}

func (c *nonceCache) accept(nonce string, now int64) bool {
	if len(nonce) < 8 || len(nonce) > 128 {
		return false
	}
	if _, err := base64.RawURLEncoding.DecodeString(strings.TrimRight(nonce, "=")); err != nil {
		return false
	}
	c.mu.Lock()
	defer c.mu.Unlock()
	if now-c.lastGC > 60 {
		for existing, seen := range c.entries {
			if now-seen > 900 {
				delete(c.entries, existing)
			}
		}
		c.lastGC = now
	}
	if _, exists := c.entries[nonce]; exists {
		return false
	}
	if len(c.entries) > 20_000 {
		// Refuse new nonces rather than growing without bound.
		return false
	}
	c.entries[nonce] = now
	return true
}

type loginEntry struct {
	fails        int
	blockedUntil time.Time
	updated      time.Time
}

type loginGuard struct {
	mu      sync.Mutex
	entries map[string]*loginEntry
}

func newLoginGuard() *loginGuard {
	return &loginGuard{entries: make(map[string]*loginEntry)}
}

func (g *loginGuard) key(username string) string {
	username = strings.ToLower(strings.TrimSpace(username))
	if len(username) > 64 {
		username = username[:64]
	}
	return username
}

func (g *loginGuard) blocked(username string) bool {
	key := g.key(username)
	g.mu.Lock()
	defer g.mu.Unlock()
	entry := g.entries[key]
	if entry == nil {
		return false
	}
	if time.Now().Before(entry.blockedUntil) {
		return true
	}
	return false
}

func (g *loginGuard) fail(username string) {
	key := g.key(username)
	now := time.Now()
	g.mu.Lock()
	defer g.mu.Unlock()
	entry := g.entries[key]
	if entry == nil {
		entry = &loginEntry{}
		g.entries[key] = entry
	}
	entry.fails++
	entry.updated = now
	switch {
	case entry.fails >= 10:
		entry.blockedUntil = now.Add(5 * time.Minute)
	case entry.fails >= 5:
		entry.blockedUntil = now.Add(30 * time.Second)
	}
	if len(g.entries) > 10_000 {
		for existing, item := range g.entries {
			if now.Sub(item.updated) > 24*time.Hour {
				delete(g.entries, existing)
			}
		}
	}
}

func (g *loginGuard) success(username string) {
	key := g.key(username)
	g.mu.Lock()
	defer g.mu.Unlock()
	delete(g.entries, key)
}
