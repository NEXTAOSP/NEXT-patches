package main

import (
	"crypto/rand"
	"encoding/hex"
	"encoding/json"
	"errors"
	"os"
	"path/filepath"
	"sort"
	"strings"
	"sync"
	"time"
)

const (
	StatusPending  = "pending"
	StatusApproved = "approved"
	StatusRejected = "rejected"
)

var (
	ErrDailyLimit  = errors.New("daily_limit_exceeded")
	ErrDuplicate   = errors.New("duplicate_question")
	ErrNotFound    = errors.New("not_found")
	ErrBadInput    = errors.New("bad_input")
	ErrBadDecision = errors.New("bad_decision")
)

type Question struct {
	ID            string `json:"id"`
	DeviceHash    string `json:"device_hash,omitempty"`
	AuthorName    string `json:"author_name"`
	Content       string `json:"content"`
	Status        string `json:"status"`
	RejectReason  string `json:"reject_reason,omitempty"`
	CreatedDate   string `json:"created_date"`
	CreatedAt     int64  `json:"created_at"`
	ApprovedAt    int64  `json:"approved_at,omitempty"`
	IsActiveToday bool   `json:"is_active_today"`
}

type Answer struct {
	ID           string `json:"id"`
	QuestionID   string `json:"question_id"`
	DeviceHash   string `json:"device_hash,omitempty"`
	AuthorName   string `json:"author_name"`
	Content      string `json:"content"`
	Status       string `json:"status"`
	RejectReason string `json:"reject_reason,omitempty"`
	IsFeatured   bool   `json:"is_featured"`
	FeaturedRank int    `json:"featured_rank"`
	CreatedAt    int64  `json:"created_at"`
}

type FeaturedConfig struct {
	Enabled      bool  `json:"enabled"`
	MaxCount     int   `json:"max_count"`
	RatioPercent int   `json:"ratio_percent"`
	UpdatedAt    int64 `json:"updated_at"`
}

type FeaturedItem struct {
	QuestionID string `json:"question_id"`
	AnswerID   string `json:"answer_id"`
	AuthorName string `json:"author_name"`
	Summary    string `json:"summary"`
	Rank       int    `json:"rank"`
}

type persistedState struct {
	Questions      []*Question    `json:"questions"`
	Answers        []*Answer      `json:"answers"`
	FeaturedConfig FeaturedConfig `json:"featured_config"`
}

type Store struct {
	mu       sync.RWMutex
	filePath string
	state    persistedState
}

func NewStore(filePath string) (*Store, error) {
	s := &Store{
		filePath: filePath,
		state: persistedState{
			Questions: []*Question{},
			Answers:   []*Answer{},
			FeaturedConfig: FeaturedConfig{
				Enabled:      true,
				MaxCount:     3,
				RatioPercent: 50,
				UpdatedAt:    time.Now().Unix(),
			},
		},
	}
	if filePath != "" {
		if b, err := os.ReadFile(filePath); err == nil && len(b) > 0 {
			if err := json.Unmarshal(b, &s.state); err != nil {
				return nil, err
			}
		}
		if s.state.Questions == nil {
			s.state.Questions = []*Question{}
		}
		if s.state.Answers == nil {
			s.state.Answers = []*Answer{}
		}
		if s.state.FeaturedConfig.MaxCount <= 0 {
			s.state.FeaturedConfig.MaxCount = 3
		}
	}
	return s, nil
}

func (s *Store) saveLocked() error {
	if s.filePath == "" {
		return nil
	}
	if err := os.MkdirAll(filepath.Dir(s.filePath), 0o755); err != nil {
		return err
	}
	b, err := json.MarshalIndent(s.state, "", "  ")
	if err != nil {
		return err
	}
	tmp := s.filePath + ".tmp"
	if err := os.WriteFile(tmp, b, 0o600); err != nil {
		return err
	}
	return os.Rename(tmp, s.filePath)
}

func genID(prefix string) string {
	var raw [8]byte
	_, _ = rand.Read(raw[:])
	return prefix + "_" + hex.EncodeToString(raw[:])
}

func normalizeText(in string) string {
	return strings.ToLower(strings.Join(strings.Fields(strings.TrimSpace(in)), " "))
}

func sanitizePublicQuestion(q *Question) Question {
	cp := *q
	cp.DeviceHash = ""
	return cp
}

func sanitizePublicAnswer(a *Answer) Answer {
	cp := *a
	cp.DeviceHash = ""
	return cp
}

func (s *Store) SubmitQuestion(deviceHash, authorName, content string, now time.Time) (Question, error) {
	deviceHash = strings.TrimSpace(deviceHash)
	authorName = strings.TrimSpace(authorName)
	content = strings.TrimSpace(content)
	if deviceHash == "" || content == "" || len([]rune(content)) > 160 {
		return Question{}, ErrBadInput
	}
	if authorName == "" {
		authorName = "匿名用户"
	}
	if len([]rune(authorName)) > 24 {
		authorName = string([]rune(authorName)[:24])
	}
	today := now.UTC().Format("2006-01-02")
	norm := normalizeText(content)

	s.mu.Lock()
	defer s.mu.Unlock()

	for _, q := range s.state.Questions {
		if q.DeviceHash == deviceHash && q.CreatedDate == today {
			return Question{}, ErrDailyLimit
		}
		if normalizeText(q.Content) == norm && q.Status != StatusRejected {
			return Question{}, ErrDuplicate
		}
	}

	q := &Question{
		ID:          genID("q"),
		DeviceHash:  deviceHash,
		AuthorName:  authorName,
		Content:     content,
		Status:      StatusPending,
		CreatedDate: today,
		CreatedAt:   now.Unix(),
	}
	s.state.Questions = append(s.state.Questions, q)
	if err := s.saveLocked(); err != nil {
		return Question{}, err
	}
	return sanitizePublicQuestion(q), nil
}

func (s *Store) SubmitAnswer(questionID, deviceHash, authorName, content string, now time.Time) (Answer, error) {
	deviceHash = strings.TrimSpace(deviceHash)
	authorName = strings.TrimSpace(authorName)
	content = strings.TrimSpace(content)
	if questionID == "" || deviceHash == "" || content == "" || len([]rune(content)) > 200 {
		return Answer{}, ErrBadInput
	}
	if authorName == "" {
		authorName = "匿名用户"
	}
	if len([]rune(authorName)) > 24 {
		authorName = string([]rune(authorName)[:24])
	}

	s.mu.Lock()
	defer s.mu.Unlock()

	var found *Question
	for _, q := range s.state.Questions {
		if q.ID == questionID && q.Status == StatusApproved {
			found = q
			break
		}
	}
	if found == nil {
		return Answer{}, ErrNotFound
	}

	a := &Answer{
		ID:         genID("a"),
		QuestionID: questionID,
		DeviceHash: deviceHash,
		AuthorName: authorName,
		Content:    content,
		Status:     StatusPending,
		CreatedAt:  now.Unix(),
	}
	s.state.Answers = append(s.state.Answers, a)
	if err := s.saveLocked(); err != nil {
		return Answer{}, err
	}
	return sanitizePublicAnswer(a), nil
}

func (s *Store) GetToday() (*Question, int, int, FeaturedConfig) {
	s.mu.RLock()
	defer s.mu.RUnlock()

	var active *Question
	for _, q := range s.state.Questions {
		if q.Status == StatusApproved && q.IsActiveToday {
			if active == nil || q.ApprovedAt > active.ApprovedAt {
				active = q
			}
		}
	}
	if active == nil {
		for _, q := range s.state.Questions {
			if q.Status == StatusApproved {
				if active == nil || q.ApprovedAt > active.ApprovedAt {
					active = q
				}
			}
		}
	}
	if active == nil {
		return nil, 0, 0, s.state.FeaturedConfig
	}
	ansCount := 0
	featCount := 0
	for _, a := range s.state.Answers {
		if a.QuestionID == active.ID && a.Status == StatusApproved {
			ansCount++
			if a.IsFeatured {
				featCount++
			}
		}
	}
	pub := sanitizePublicQuestion(active)
	return &pub, ansCount, featCount, s.state.FeaturedConfig
}

func (s *Store) ListAnswers(questionID string) ([]Answer, error) {
	s.mu.RLock()
	defer s.mu.RUnlock()

	exists := false
	for _, q := range s.state.Questions {
		if q.ID == questionID && q.Status == StatusApproved {
			exists = true
			break
		}
	}
	if !exists {
		return nil, ErrNotFound
	}
	out := []Answer{}
	for _, a := range s.state.Answers {
		if a.QuestionID == questionID && a.Status == StatusApproved {
			out = append(out, sanitizePublicAnswer(a))
		}
	}
	sort.Slice(out, func(i, j int) bool {
		if out[i].IsFeatured != out[j].IsFeatured {
			return out[i].IsFeatured
		}
		if out[i].IsFeatured && out[i].FeaturedRank != out[j].FeaturedRank {
			return out[i].FeaturedRank < out[j].FeaturedRank
		}
		return out[i].CreatedAt > out[j].CreatedAt
	})
	return out, nil
}

func (s *Store) GetFeatured() (FeaturedConfig, []FeaturedItem) {
	s.mu.RLock()
	defer s.mu.RUnlock()

	cfg := s.state.FeaturedConfig
	if !cfg.Enabled || cfg.MaxCount <= 0 {
		return cfg, []FeaturedItem{}
	}
	cands := []*Answer{}
	for _, a := range s.state.Answers {
		if a.Status == StatusApproved && a.IsFeatured {
			cands = append(cands, a)
		}
	}
	sort.Slice(cands, func(i, j int) bool {
		if cands[i].FeaturedRank != cands[j].FeaturedRank {
			return cands[i].FeaturedRank < cands[j].FeaturedRank
		}
		return cands[i].CreatedAt > cands[j].CreatedAt
	})
	limit := cfg.MaxCount
	if len(cands) < limit {
		limit = len(cands)
	}
	items := make([]FeaturedItem, 0, limit)
	for i := 0; i < limit; i++ {
		a := cands[i]
		r := []rune(a.Content)
		sum := a.Content
		if len(r) > 60 {
			sum = string(r[:60]) + "…"
		}
		items = append(items, FeaturedItem{
			QuestionID: a.QuestionID,
			AnswerID:   a.ID,
			AuthorName: a.AuthorName,
			Summary:    sum,
			Rank:       a.FeaturedRank,
		})
	}
	return cfg, items
}

func (s *Store) ListMine(deviceHash string) ([]Question, []Answer) {
	s.mu.RLock()
	defer s.mu.RUnlock()

	qs := []Question{}
	as := []Answer{}
	for _, q := range s.state.Questions {
		if q.DeviceHash == deviceHash {
			qs = append(qs, sanitizePublicQuestion(q))
		}
	}
	for _, a := range s.state.Answers {
		if a.DeviceHash == deviceHash {
			as = append(as, sanitizePublicAnswer(a))
		}
	}
	sort.Slice(qs, func(i, j int) bool { return qs[i].CreatedAt > qs[j].CreatedAt })
	sort.Slice(as, func(i, j int) bool { return as[i].CreatedAt > as[j].CreatedAt })
	return qs, as
}

func (s *Store) ListPending() ([]Question, []Answer) {
	s.mu.RLock()
	defer s.mu.RUnlock()

	qs := []Question{}
	as := []Answer{}
	for _, q := range s.state.Questions {
		if q.Status == StatusPending {
			qs = append(qs, sanitizePublicQuestion(q))
		}
	}
	for _, a := range s.state.Answers {
		if a.Status == StatusPending {
			as = append(as, sanitizePublicAnswer(a))
		}
	}
	return qs, as
}

func (s *Store) ReviewQuestion(id, decision, reason string, setToday bool, now time.Time) (Question, error) {
	if decision != StatusApproved && decision != StatusRejected {
		return Question{}, ErrBadDecision
	}
	s.mu.Lock()
	defer s.mu.Unlock()

	var target *Question
	for _, q := range s.state.Questions {
		if q.ID == id {
			target = q
			break
		}
	}
	if target == nil {
		return Question{}, ErrNotFound
	}
	target.Status = decision
	if decision == StatusApproved {
		target.RejectReason = ""
		target.ApprovedAt = now.Unix()
		if setToday {
			for _, q := range s.state.Questions {
				q.IsActiveToday = false
			}
			target.IsActiveToday = true
		}
	} else {
		target.RejectReason = strings.TrimSpace(reason)
		target.IsActiveToday = false
	}
	if err := s.saveLocked(); err != nil {
		return Question{}, err
	}
	return sanitizePublicQuestion(target), nil
}

func (s *Store) ReviewAnswer(id, decision, reason string, featured bool, rank int) (Answer, error) {
	if decision != StatusApproved && decision != StatusRejected {
		return Answer{}, ErrBadDecision
	}
	s.mu.Lock()
	defer s.mu.Unlock()

	var target *Answer
	for _, a := range s.state.Answers {
		if a.ID == id {
			target = a
			break
		}
	}
	if target == nil {
		return Answer{}, ErrNotFound
	}
	target.Status = decision
	if decision == StatusApproved {
		target.RejectReason = ""
		target.IsFeatured = featured
		if rank > 0 {
			target.FeaturedRank = rank
		} else if featured {
			target.FeaturedRank = 100
		}
	} else {
		target.RejectReason = strings.TrimSpace(reason)
		target.IsFeatured = false
		target.FeaturedRank = 0
	}
	if err := s.saveLocked(); err != nil {
		return Answer{}, err
	}
	return sanitizePublicAnswer(target), nil
}

func (s *Store) UpdateFeaturedConfig(enabled bool, maxCount, ratioPercent int, now time.Time) (FeaturedConfig, error) {
	if maxCount < 0 || maxCount > 20 || ratioPercent < 0 || ratioPercent > 100 {
		return FeaturedConfig{}, ErrBadInput
	}
	s.mu.Lock()
	defer s.mu.Unlock()

	s.state.FeaturedConfig = FeaturedConfig{
		Enabled:      enabled,
		MaxCount:     maxCount,
		RatioPercent: ratioPercent,
		UpdatedAt:    now.Unix(),
	}
	if err := s.saveLocked(); err != nil {
		return FeaturedConfig{}, err
	}
	return s.state.FeaturedConfig, nil
}
