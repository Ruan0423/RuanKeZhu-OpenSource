package mount

import (
	"context"
	"encoding/json"
	"errors"
	"net/http"
	"strings"

	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/httpapi"
)

var (
	ErrMountAuth     = errors.New("mount_auth_expired")
	ErrMountUpstream = errors.New("mount_upstream_error")
)

type StartInput struct {
	Platform  string          `json:"platform"`
	AccountID string          `json:"accountId"`
	Config    json.RawMessage `json:"config"`
}

type StopInput struct {
	Platform  string `json:"platform"`
	AccountID string `json:"accountId"`
}

type Status struct {
	Running             bool    `json:"running"`
	State               string  `json:"state"`
	Message             string  `json:"message"`
	SignCount           int     `json:"signCount"`
	LastSignAt          string  `json:"lastSignAt"`
	LastActiveAt        string  `json:"lastActiveAt"`
	Latitude            float64 `json:"latitude"`
	Longitude           float64 `json:"longitude"`
	DFYAccessToken      string  `json:"dfyAccessToken,omitempty"`
	DFYRefreshToken     string  `json:"dfyRefreshToken,omitempty"`
	DFYAccessExpiresAt  int64   `json:"dfyAccessExpiresAt,omitempty"`
	DFYRefreshExpiresAt int64   `json:"dfyRefreshExpiresAt,omitempty"`
}

type Service interface {
	Start(ctx context.Context, input StartInput) (*Status, error)
	Stop(ctx context.Context, input StopInput) (*Status, error)
	Status(ctx context.Context, platform, accountID string) (*Status, error)
}

func RegisterRoutes(mux *http.ServeMux, svc Service, requireAuth func(http.Handler) http.Handler) {
	handler := &handlers{svc: svc}
	mux.Handle("POST /v1/mount/start", requireAuth(http.HandlerFunc(handler.start)))
	mux.Handle("POST /v1/mount/stop", requireAuth(http.HandlerFunc(handler.stop)))
	mux.Handle("GET /v1/mount/status", requireAuth(http.HandlerFunc(handler.status)))
}

type handlers struct {
	svc Service
}

func (h *handlers) start(w http.ResponseWriter, r *http.Request) {
	var input StartInput
	if err := httpapi.DecodeJSON(w, r, 1024*1024, &input); err != nil {
		httpapi.RespondError(w, err)
		return
	}
	platform := strings.ToLower(strings.TrimSpace(input.Platform))
	if platform != "wzj" && platform != "dfy" {
		httpapi.RespondError(w, httpapi.ErrBadRequest("invalid_platform", "平台参数无效"))
		return
	}
	if strings.TrimSpace(input.AccountID) == "" {
		httpapi.RespondError(w, httpapi.ErrBadRequest("invalid_account", "账号标识不能为空"))
		return
	}
	input.Platform = platform
	status, err := h.svc.Start(r.Context(), input)
	if err != nil {
		respondServiceError(w, err)
		return
	}
	httpapi.RespondOK(w, status)
}

func (h *handlers) stop(w http.ResponseWriter, r *http.Request) {
	var input StopInput
	if err := httpapi.DecodeJSON(w, r, 64*1024, &input); err != nil {
		httpapi.RespondError(w, err)
		return
	}
	platform := strings.ToLower(strings.TrimSpace(input.Platform))
	if platform != "wzj" && platform != "dfy" {
		httpapi.RespondError(w, httpapi.ErrBadRequest("invalid_platform", "平台参数无效"))
		return
	}
	input.Platform = platform
	status, err := h.svc.Stop(r.Context(), input)
	if err != nil {
		respondServiceError(w, err)
		return
	}
	httpapi.RespondOK(w, status)
}

func (h *handlers) status(w http.ResponseWriter, r *http.Request) {
	status, err := h.svc.Status(r.Context(), r.URL.Query().Get("platform"), r.URL.Query().Get("accountId"))
	if err != nil {
		respondServiceError(w, err)
		return
	}
	httpapi.RespondOK(w, status)
}

func respondServiceError(w http.ResponseWriter, err error) {
	if errors.Is(err, ErrMountAuth) {
		httpapi.RespondError(w, httpapi.Err(401, "mount_auth_expired", err.Error()))
		return
	}
	if errors.Is(err, ErrMountUpstream) {
		httpapi.RespondError(w, httpapi.Err(502, "mount_upstream_error", err.Error()))
		return
	}
	httpapi.RespondError(w, err)
}
