package main

import (
	"crypto/hmac"
	"crypto/rand"
	"crypto/sha256"
	"encoding/hex"
	"encoding/json"
	"errors"
	"fmt"
	"log"
	"net/http"
	"os"
	"sync"
	"time"
)

const (
	maxBodyDepositBytes = 256 * 1024
	maxBodyAckBytes     = 64 * 1024
	maxPayloadHexChars  = 131072 // 64 KB binarios
	maxTotalEnvelopes   = 10000
	maxAckIDs           = 200
)

// Envelope representa un mensaje o paquete en tránsito cifrado con envoltorio v2 y padding.
// El servidor NO puede descifrar el payload y NO conoce la identidad real de emisor ni receptor.
type Envelope struct {
	ID          string    `json:"id"`
	Tag         string    `json:"tag"`
	PayloadHex  string    `json:"payloadHex"`
	TimestampMs int64     `json:"timestampMs"`
	ExpiresAt   time.Time `json:"-"`
}

type DepositRequest struct {
	Tag         string `json:"tag"`
	ID          string `json:"id"`
	PayloadHex  string `json:"payloadHex"`
	TimestampMs int64  `json:"timestampMs"`
	TTLSeconds  int64  `json:"ttlSeconds"`
}

type AckRequest struct {
	Tag      string   `json:"tag"`
	IDs      []string `json:"ids"`
	AckToken string   `json:"ackToken"`
}

type FetchResponse struct {
	Envelopes []Envelope `json:"envelopes"`
	AckToken  string     `json:"ackToken,omitempty"`
}

var errRelayFull = errors.New("relay memory limit reached")

// MailboxStore almacena en memoria los sobres indexados por buzón ciego (tag hex).
type MailboxStore struct {
	mu            sync.RWMutex
	mailboxes     map[string][]Envelope
	maxPerTag     int
	maxTotal      int
	totalEnvelope int
}

func NewMailboxStore(maxPerTag, maxTotal int) *MailboxStore {
	return &MailboxStore{
		mailboxes: make(map[string][]Envelope),
		maxPerTag: maxPerTag,
		maxTotal:  maxTotal,
	}
}

func isValidHex(s string, exactLen int) bool {
	if exactLen > 0 && len(s) != exactLen {
		return false
	}
	if len(s) == 0 || len(s)%2 != 0 {
		return false
	}
	for i := 0; i < len(s); i++ {
		c := s[i]
		isHex := (c >= '0' && c <= '9') || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F')
		if !isHex {
			return false
		}
	}
	return true
}

func clampTimestampMs(clientTs int64, now time.Time) int64 {
	nowMs := now.UnixMilli()
	minAllowed := nowMs - int64(24*time.Hour/time.Millisecond)
	maxAllowed := nowMs + int64(60*time.Second/time.Millisecond)
	if clientTs < minAllowed || clientTs > maxAllowed {
		return nowMs
	}
	return clientTs
}

func (s *MailboxStore) purgeExpiredLocked(now time.Time) {
	for tag, queue := range s.mailboxes {
		active := make([]Envelope, 0, len(queue))
		for _, env := range queue {
			if env.ExpiresAt.After(now) {
				active = append(active, env)
			} else {
				s.totalEnvelope--
			}
		}
		if len(active) == 0 {
			delete(s.mailboxes, tag)
		} else {
			s.mailboxes[tag] = active
		}
	}
	if s.totalEnvelope < 0 {
		s.totalEnvelope = 0
	}
}

func (s *MailboxStore) Deposit(req DepositRequest) error {
	s.mu.Lock()
	defer s.mu.Unlock()

	now := time.Now()
	ttl := time.Duration(req.TTLSeconds) * time.Second
	if ttl <= 0 || ttl > 7*24*time.Hour {
		ttl = 48 * time.Hour
	}

	queue := s.mailboxes[req.Tag]
	// Evitar duplicados por ID
	for _, existing := range queue {
		if existing.ID == req.ID {
			return nil
		}
	}

	if s.totalEnvelope >= s.maxTotal {
		s.purgeExpiredLocked(now)
	}

	env := Envelope{
		ID:          req.ID,
		Tag:         req.Tag,
		PayloadHex:  req.PayloadHex,
		TimestampMs: clampTimestampMs(req.TimestampMs, now),
		ExpiresAt:   now.Add(ttl),
	}

	// Limitar tamaño de cola por buzón
	if len(queue) >= s.maxPerTag {
		// Descartar el más antiguo y mantener contador global consistente
		queue = queue[1:]
		if s.totalEnvelope > 0 {
			s.totalEnvelope--
		}
	} else if s.totalEnvelope >= s.maxTotal {
		return errRelayFull
	}

	s.mailboxes[req.Tag] = append(queue, env)
	s.totalEnvelope++
	return nil
}

func (s *MailboxStore) Fetch(tag string, afterTimestampMs int64) []Envelope {
	s.mu.RLock()
	defer s.mu.RUnlock()

	queue, exists := s.mailboxes[tag]
	if !exists {
		return make([]Envelope, 0)
	}

	now := time.Now()
	results := make([]Envelope, 0, len(queue))
	for _, env := range queue {
		if env.ExpiresAt.After(now) && env.TimestampMs > afterTimestampMs {
			results = append(results, env)
		}
	}
	return results
}

func (s *MailboxStore) Ack(tag string, ids []string) int {
	s.mu.Lock()
	defer s.mu.Unlock()

	queue, exists := s.mailboxes[tag]
	if !exists {
		return 0
	}

	idMap := make(map[string]bool, len(ids))
	for _, id := range ids {
		idMap[id] = true
	}

	var remaining []Envelope
	removed := 0
	for _, env := range queue {
		if idMap[env.ID] {
			removed++
		} else {
			remaining = append(remaining, env)
		}
	}

	s.totalEnvelope -= removed
	if s.totalEnvelope < 0 {
		s.totalEnvelope = 0
	}

	if len(remaining) == 0 {
		delete(s.mailboxes, tag)
	} else {
		s.mailboxes[tag] = remaining
	}
	return removed
}

func (s *MailboxStore) PurgeExpired() {
	s.mu.Lock()
	defer s.mu.Unlock()
	s.purgeExpiredLocked(time.Now())
}

func computeAckToken(secret []byte, tag string) string {
	mac := hmac.New(sha256.New, secret)
	mac.Write([]byte("arete-relay-ack-v1:" + tag))
	return hex.EncodeToString(mac.Sum(nil))
}

func verifyAckToken(secret []byte, tag, tokenHex string) bool {
	provided, err := hex.DecodeString(tokenHex)
	if err != nil {
		return false
	}
	mac := hmac.New(sha256.New, secret)
	mac.Write([]byte("arete-relay-ack-v1:" + tag))
	expected := mac.Sum(nil)
	return hmac.Equal(provided, expected)
}

func loadAckSecret() []byte {
	if envSecret := os.Getenv("RELAY_ACK_SECRET"); envSecret != "" {
		sum := sha256.Sum256([]byte(envSecret))
		return sum[:]
	}
	secret := make([]byte, 32)
	if _, err := rand.Read(secret); err != nil {
		log.Fatalf("Error generando secreto ACK: %v", err)
	}
	return secret
}

func main() {
	port := os.Getenv("PORT")
	if port == "" {
		port = "8080"
	}

	ackSecret := loadAckSecret()
	store := NewMailboxStore(200, maxTotalEnvelopes)

	// Bucle en segundo plano de limpieza de sobres caducados
	go func() {
		ticker := time.NewTicker(5 * time.Minute)
		defer ticker.Stop()
		for range ticker.C {
			store.PurgeExpired()
		}
	}()

	mux := http.NewServeMux()

	// Healthcheck
	mux.HandleFunc("/api/v1/relay/health", func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusOK)
		w.Write([]byte(`{"status":"ok","network":"arete-blind-relay"}`))
	})

	// Deposit
	mux.HandleFunc("/api/v1/relay/deposit", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "Method Not Allowed", http.StatusMethodNotAllowed)
			return
		}
		r.Body = http.MaxBytesReader(w, r.Body, maxBodyDepositBytes)
		var req DepositRequest
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			http.Error(w, "Bad Request", http.StatusBadRequest)
			return
		}
		if !isValidHex(req.Tag, 64) ||
			len(req.ID) == 0 || len(req.ID) > 128 ||
			len(req.PayloadHex) == 0 || len(req.PayloadHex) > maxPayloadHexChars ||
			!isValidHex(req.PayloadHex, 0) {
			http.Error(w, "Invalid fields", http.StatusBadRequest)
			return
		}

		if err := store.Deposit(req); err != nil {
			if errors.Is(err, errRelayFull) {
				http.Error(w, "Service Unavailable", http.StatusServiceUnavailable)
				return
			}
			http.Error(w, "Internal Server Error", http.StatusInternalServerError)
			return
		}

		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusOK)
		w.Write([]byte(`{"status":"deposited"}`))
	})

	// Fetch
	mux.HandleFunc("/api/v1/relay/fetch", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodGet {
			http.Error(w, "Method Not Allowed", http.StatusMethodNotAllowed)
			return
		}
		tag := r.URL.Query().Get("tag")
		if !isValidHex(tag, 64) {
			http.Error(w, "Invalid tag parameter", http.StatusBadRequest)
			return
		}

		var afterMs int64
		if afterStr := r.URL.Query().Get("after"); afterStr != "" {
			fmt.Sscanf(afterStr, "%d", &afterMs)
		}

		envelopes := store.Fetch(tag, afterMs)
		resp := FetchResponse{
			Envelopes: envelopes,
			AckToken:  computeAckToken(ackSecret, tag),
		}

		w.Header().Set("Content-Type", "application/json")
		json.NewEncoder(w).Encode(resp)
	})

	// Ack
	mux.HandleFunc("/api/v1/relay/ack", func(w http.ResponseWriter, r *http.Request) {
		if r.Method != http.MethodPost {
			http.Error(w, "Method Not Allowed", http.StatusMethodNotAllowed)
			return
		}
		r.Body = http.MaxBytesReader(w, r.Body, maxBodyAckBytes)
		var req AckRequest
		if err := json.NewDecoder(r.Body).Decode(&req); err != nil {
			http.Error(w, "Bad Request", http.StatusBadRequest)
			return
		}
		if !isValidHex(req.Tag, 64) || len(req.IDs) == 0 || len(req.IDs) > maxAckIDs {
			http.Error(w, "Invalid ack payload", http.StatusBadRequest)
			return
		}
		if !verifyAckToken(ackSecret, req.Tag, req.AckToken) {
			http.Error(w, "Unauthorized", http.StatusUnauthorized)
			return
		}

		store.Ack(req.Tag, req.IDs)

		w.Header().Set("Content-Type", "application/json")
		w.WriteHeader(http.StatusOK)
		w.Write([]byte(`{"status":"acknowledged"}`))
	})

	addr := ":" + port
	srv := &http.Server{
		Addr:              addr,
		Handler:           mux,
		ReadHeaderTimeout: 5 * time.Second,
		ReadTimeout:       10 * time.Second,
		WriteTimeout:      10 * time.Second,
		IdleTimeout:       60 * time.Second,
	}
	log.Printf("Aréte Blind Relay Server iniciado en %s", addr)
	if err := srv.ListenAndServe(); err != nil {
		log.Fatalf("Error servidor HTTP: %v", err)
	}
}
