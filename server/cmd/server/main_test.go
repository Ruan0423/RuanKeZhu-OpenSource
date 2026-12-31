package main

import (
	"context"
	"crypto/rand"
	"encoding/hex"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/mount"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/observability"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/secretbox"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/store"
	"net/http"
	"net/http/httptest"
	"path/filepath"
	"strings"
	"testing"
)

func TestPrivateMount(t *testing.T) {
	upstream := httptest.NewServer(http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) { w.WriteHeader(503) }))
	defer upstream.Close()
	key := make([]byte, 32)
	if _, err := rand.Read(key); err != nil {
		t.Fatal(err)
	}
	box, err := secretbox.New(key, "k1")
	if err != nil {
		t.Fatal(err)
	}
	if _, err := rand.Read(key); err != nil {
		t.Fatal(err)
	}
	token := hex.EncodeToString(key)
	db, err := store.Open(filepath.Join(t.TempDir(), "mount.db"))
	if err != nil {
		t.Fatal(err)
	}
	defer db.Close()
	newManager := func() *mount.Manager {
		return mount.NewManager(db, box, observability.New("error"), mount.Config{WZJBaseURL: upstream.URL})
	}
	svc := newManager()
	defer func() { svc.Shutdown() }()
	mux := http.NewServeMux()
	mount.RegisterRoutes(mux, svc, authorize(token))
	check := func(method, path, auth, body string, want int) string {
		t.Helper()
		req := httptest.NewRequest(method, path, strings.NewReader(body))
		req.Header.Set("Content-Type", "application/json")
		if auth != "" {
			req.Header.Set("Authorization", "Bearer "+auth)
		}
		out := httptest.NewRecorder()
		mux.ServeHTTP(out, req)
		if out.Code != want {
			t.Fatalf("%s status=%d %s", path, out.Code, out.Body.String())
		}
		return out.Body.String()
	}
	for _, path := range []string{"/admin/", "/v1/auth/login", "/v1/billing/plans", "/v1/monitors", "/v1/ai/chat/completions"} {
		check("GET", path, token, "", 404)
	}
	path := "/v1/mount/status?platform=wzj&accountId=test"
	check("GET", path, "", "", 401)
	check("POST", "/v1/mount/start", "incorrect", "{}", 401)
	check("POST", "/v1/mount/start", token, "{}", 400)
	check("POST", "/v1/mount/start", token, `{"platform":"wzj","accountId":"test","config":{"openid":"private-test-id","latitude":30,"longitude":120}}`, 200)
	svc.Shutdown()
	var payload string
	if err = db.QueryRow("SELECT encrypted_payload FROM mount_tasks").Scan(&payload); err != nil || strings.Contains(payload, "private-test-id") {
		t.Fatal("invalid stored task", err)
	}
	svc = newManager()
	if err = svc.Restore(context.Background()); err != nil {
		t.Fatal(err)
	}
	mux = http.NewServeMux()
	mount.RegisterRoutes(mux, svc, authorize(token))
	if !strings.Contains(check("GET", path, token, "", 200), `"running":true`) {
		t.Fatal("task not restored")
	}
	check("POST", "/v1/mount/stop", token, `{"platform":"wzj","accountId":"test"}`, 200)
	if !strings.Contains(check("GET", path, token, "", 200), `"running":false`) {
		t.Fatal("task not stopped")
	}
	var n int
	if err = db.QueryRow("SELECT COUNT(*) FROM mount_tasks").Scan(&n); err != nil || n != 0 {
		t.Fatal("stopped task persisted", err)
	}
}
