package main

import (
	"context"
	"crypto/subtle"
	"encoding/base64"
	"errors"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/httpapi"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/mount"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/observability"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/secretbox"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/store"
	"log"
	"net/http"
	"os"
	"os/signal"
	"syscall"
	"time"
)

func authorize(token string) func(http.Handler) http.Handler {
	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			w.Header().Set("Cache-Control", "no-store")
			got := httpapi.ParseBearer(r.Header.Get("Authorization"))
			if token == "" || subtle.ConstantTimeCompare([]byte(got), []byte(token)) != 1 {
				httpapi.RespondError(w, httpapi.ErrUnauthorized("unauthorized", "请检查挂载访问令牌"))
				return
			}
			next.ServeHTTP(w, r)
		})
	}
}
func main() {
	token := os.Getenv("MOUNT_TOKEN")
	key, err := base64.StdEncoding.DecodeString(os.Getenv("APP_MASTER_KEY"))
	if len(token) < 32 || err != nil || len(key) != 32 || token == os.Getenv("APP_MASTER_KEY") {
		log.Fatal("请分别配置 MOUNT_TOKEN 和 APP_MASTER_KEY")
	}
	box, err := secretbox.New(key, "k1")
	if err != nil {
		log.Fatal(err)
	}
	if err = os.MkdirAll("data", 0700); err != nil {
		log.Fatal(err)
	}
	db, err := store.Open("data/mount.db")
	if err != nil {
		log.Fatal(err)
	}
	defer db.Close()
	ctx, stop := signal.NotifyContext(context.Background(), os.Interrupt, syscall.SIGTERM)
	defer stop()
	logger := observability.New("info")
	svc := mount.NewManager(db, box, logger, mount.Config{})
	if err = svc.Restore(ctx); err != nil {
		log.Fatal(err)
	}
	defer svc.Shutdown()
	mux := http.NewServeMux()
	mount.RegisterRoutes(mux, svc, authorize(token))
	mux.HandleFunc("GET /healthz", func(w http.ResponseWriter, r *http.Request) { httpapi.RespondOK(w, "ok") })
	addr := os.Getenv("HTTP_ADDR")
	if addr == "" {
		addr = "127.0.0.1:8080"
	}
	server := http.Server{Addr: addr, Handler: httpapi.SecurityHeaders(httpapi.Recover(logger)(mux)), ReadTimeout: 15 * time.Second, WriteTimeout: 30 * time.Second, IdleTimeout: 60 * time.Second}
	done := make(chan struct{})
	go func() {
		<-ctx.Done()
		deadline, cancel := context.WithTimeout(context.Background(), 10*time.Second)
		defer cancel()
		server.Shutdown(deadline)
		close(done)
	}()
	log.Printf("挂载服务监听 %s", addr)
	if err = server.ListenAndServe(); !errors.Is(err, http.ErrServerClosed) {
		log.Fatal(err)
	}
	<-done
}
