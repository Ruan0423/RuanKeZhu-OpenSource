package httpapi

import (
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"net/http"
	"strings"
)

type APIError struct {
	Status  int
	Code    string
	Message string
}

func (e *APIError) Error() string {
	return fmt.Sprintf("%s: %s", e.Code, e.Message)
}

func Err(status int, code, message string) *APIError {
	return &APIError{Status: status, Code: code, Message: message}
}

func ErrBadRequest(code, message string) *APIError {
	return Err(http.StatusBadRequest, code, message)
}

func ErrUnauthorized(code, message string) *APIError {
	return Err(http.StatusUnauthorized, code, message)
}

func ErrNotFound(code, message string) *APIError {
	return Err(http.StatusNotFound, code, message)
}

func ErrRateLimited(message string) *APIError {
	return Err(http.StatusTooManyRequests, "rate_limited", message)
}

func ErrInternal(err error) *APIError {
	return Err(http.StatusInternalServerError, "internal_error", "服务内部错误")
}

type successEnvelope struct {
	OK   bool `json:"ok"`
	Data any  `json:"data"`
}

type errorPayload struct {
	Code    string `json:"code"`
	Message string `json:"message"`
}

type errorEnvelope struct {
	OK    bool         `json:"ok"`
	Error errorPayload `json:"error"`
}

func WriteJSON(w http.ResponseWriter, status int, payload any) {
	w.Header().Set("Content-Type", "application/json; charset=utf-8")
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(status)
	encoder := json.NewEncoder(w)
	encoder.SetEscapeHTML(false)
	encoder.Encode(payload)
}

func RespondData(w http.ResponseWriter, status int, data any) {
	WriteJSON(w, status, successEnvelope{OK: true, Data: data})
}

func RespondOK(w http.ResponseWriter, data any) {
	RespondData(w, http.StatusOK, data)
}

func RespondNoContent(w http.ResponseWriter) {
	w.Header().Set("Cache-Control", "no-store")
	w.WriteHeader(http.StatusNoContent)
}

func RespondError(w http.ResponseWriter, err error) {
	var apiErr *APIError
	if !errors.As(err, &apiErr) {
		apiErr = ErrInternal(err)
	}
	if apiErr.Status <= 0 {
		apiErr.Status = http.StatusInternalServerError
	}
	if apiErr.Code == "" {
		apiErr.Code = "internal_error"
	}
	if apiErr.Message == "" {
		apiErr.Message = "服务内部错误"
	}
	WriteJSON(w, apiErr.Status, errorEnvelope{OK: false, Error: errorPayload{Code: apiErr.Code, Message: apiErr.Message}})
}

func DecodeJSON(w http.ResponseWriter, r *http.Request, maxBytes int64, out any) error {
	if maxBytes <= 0 {
		maxBytes = 512 * 1024
	}
	r.Body = http.MaxBytesReader(w, r.Body, maxBytes)
	decoder := json.NewDecoder(r.Body)
	if err := decoder.Decode(out); err != nil {
		var maxErr *http.MaxBytesError
		if errors.As(err, &maxErr) {
			return Err(http.StatusRequestEntityTooLarge, "payload_too_large", "请求体过大")
		}
		if errors.Is(err, io.EOF) {
			return ErrBadRequest("invalid_body", "请求体不能为空")
		}
		return ErrBadRequest("invalid_body", "请求体不是有效的 JSON")
	}
	var extra any
	if err := decoder.Decode(&extra); err != io.EOF {
		return ErrBadRequest("invalid_body", "请求体只能包含一个 JSON 对象")
	}
	return nil
}

func ParseBearer(header string) string {
	const prefix = "bearer "
	if len(header) <= len(prefix) {
		return ""
	}
	if !strings.EqualFold(header[:len(prefix)], prefix) {
		return ""
	}
	return strings.TrimSpace(header[len(prefix):])
}

func SecurityHeaders(next http.Handler) http.Handler {
	return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
		w.Header().Set("X-Content-Type-Options", "nosniff")
		w.Header().Set("X-Frame-Options", "DENY")
		w.Header().Set("Referrer-Policy", "no-referrer")
		next.ServeHTTP(w, r)
	})
}

func Recover(logger interface{ Error(string, ...any) }) func(http.Handler) http.Handler {
	return func(next http.Handler) http.Handler {
		return http.HandlerFunc(func(w http.ResponseWriter, r *http.Request) {
			defer func() {
				if recovered := recover(); recovered != nil {
					logger.Error("panic_recovered", "error", fmt.Sprint(recovered))
					RespondError(w, ErrInternal(errors.New("panic")))
				}
			}()
			next.ServeHTTP(w, r)
		})
	}
}
