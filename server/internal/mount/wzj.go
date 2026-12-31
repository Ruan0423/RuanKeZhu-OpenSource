package mount

import (
	"bytes"
	"context"
	"encoding/json"
	"fmt"
	"io"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"
)

var loginBodyPattern = []string{"登录已失效", "未登录", "请重新登录", "请先登录", "请登录"}

type wzjConfig struct {
	OpenID       string  `json:"openid"`
	Latitude     float64 `json:"latitude"`
	Longitude    float64 `json:"longitude"`
	DelaySeconds int     `json:"delaySeconds"`
}

type wzjSign struct {
	SignID     int64
	CourseID   int64
	CourseName string
	IsQR       bool
	IsGPS      bool
}

type wzjSignResult struct {
	IsSuccess bool
	SignRank  int64
	Message   string
}

type WzjClient struct {
	client    *http.Client
	baseURL   string
	userAgent string
}

func NewWzjClient(baseURL, userAgent string, timeout time.Duration) *WzjClient {
	return &WzjClient{
		client: &http.Client{
			Timeout: timeout,
			CheckRedirect: func(req *http.Request, via []*http.Request) error {
				return http.ErrUseLastResponse
			},
		},
		baseURL:   strings.TrimRight(baseURL, "/"),
		userAgent: userAgent,
	}
}

func (c *WzjClient) headers(cfg wzjConfig, extra map[string]string) map[string]string {
	referrer := c.baseURL + "/wechat-pro/student/edit?openid=" + url.QueryEscape(cfg.OpenID)
	headers := map[string]string{
		"Openid":     cfg.OpenID,
		"referrer":   referrer,
		"User-Agent": c.userAgent,
		"Accept":     "application/json, text/plain, */*",
	}
	for key, value := range extra {
		headers[key] = value
	}
	return headers
}

func (c *WzjClient) FetchActiveSigns(ctx context.Context, cfg wzjConfig) ([]wzjSign, error) {
	target := c.baseURL + "/wechat-api/v1/class-attendance/student/active_signs"
	body, status, location, err := c.do(ctx, http.MethodGet, target, c.headers(cfg, nil), nil)
	if err != nil {
		if ctx.Err() != nil {
			return nil, ctx.Err()
		}
		return nil, fmt.Errorf("%w: 微助教网络请求失败", ErrMountUpstream)
	}
	if err := classifyWzj(status, location, body); err != nil {
		return nil, err
	}
	var root any
	if err := json.Unmarshal([]byte(body), &root); err != nil {
		return nil, fmt.Errorf("%w: 微助教返回数据格式异常", ErrMountUpstream)
	}
	items := extractWzjList(root)
	result := make([]wzjSign, 0, len(items))
	for _, item := range items {
		if sign, ok := normalizeWzjSign(item); ok {
			result = append(result, sign)
		}
	}
	return result, nil
}

func (c *WzjClient) SignIn(ctx context.Context, cfg wzjConfig, sign wzjSign) (wzjSignResult, error) {
	payload := map[string]any{
		"courseId": sign.CourseID,
		"signId":   sign.SignID,
		"lat":      cfg.Latitude,
		"lon":      cfg.Longitude,
	}
	bodyBytes, _ := json.Marshal(payload)
	target := c.baseURL + "/wechat-api/v1/class-attendance/student-sign-in"
	body, status, location, err := c.do(ctx, http.MethodPost, target, c.headers(cfg, map[string]string{"Content-Type": "application/json"}), bodyBytes)
	if err != nil {
		if ctx.Err() != nil {
			return wzjSignResult{}, ctx.Err()
		}
		return wzjSignResult{}, fmt.Errorf("%w: 微助教签到请求失败", ErrMountUpstream)
	}
	if err := classifyWzj(status, location, body); err != nil {
		return wzjSignResult{}, err
	}
	var root map[string]any
	json.Unmarshal([]byte(body), &root)
	if root == nil {
		root = map[string]any{}
	}
	signRank := int64(0)
	if data, ok := root["data"].(map[string]any); ok {
		signRank = firstInt64(data["signRank"], root["signRank"])
	} else {
		signRank = firstInt64(root["signRank"])
	}
	message := sanitizeMessage(firstString(root["msgClient"], root["msg"], root["message"]), "")
	if signRank > 0 {
		return wzjSignResult{IsSuccess: true, SignRank: signRank, Message: "签到成功"}, nil
	}
	if containsAny(message, "失败", "错误", "无效", "已结束") {
		return wzjSignResult{IsSuccess: false, Message: message}, nil
	}
	if containsAny(message, "已签到", "已经签到", "签到成功") {
		return wzjSignResult{IsSuccess: true, Message: "签到成功"}, nil
	}
	if message != "" {
		return wzjSignResult{IsSuccess: false, Message: message}, nil
	}
	if value, ok := root["success"].(bool); ok && value {
		return wzjSignResult{IsSuccess: true, Message: "签到成功"}, nil
	}
	if code, ok := toInt64(root["code"]); ok && code == 0 {
		return wzjSignResult{IsSuccess: true, Message: "签到成功"}, nil
	}
	return wzjSignResult{IsSuccess: false, Message: "微助教签到失败"}, nil
}

func (c *WzjClient) do(ctx context.Context, method, target string, headers map[string]string, body []byte) (string, int, string, error) {
	var reader io.Reader
	if body != nil {
		reader = bytes.NewReader(body)
	}
	req, err := http.NewRequestWithContext(ctx, method, target, reader)
	if err != nil {
		return "", 0, "", err
	}
	for key, value := range headers {
		req.Header.Set(key, value)
	}
	resp, err := c.client.Do(req)
	if err != nil {
		return "", 0, "", err
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 2*1024*1024))
	if err != nil {
		return "", 0, "", err
	}
	return string(data), resp.StatusCode, resp.Header.Get("Location"), nil
}

func classifyWzj(status int, location, body string) error {
	if status == http.StatusUnauthorized || status == http.StatusForbidden {
		return fmt.Errorf("%w: 微助教链接已失效，请重新绑定", ErrMountAuth)
	}
	if status >= 300 && status < 400 {
		lower := strings.ToLower(location)
		if strings.Contains(lower, "login") || strings.Contains(lower, "auth") || strings.Contains(lower, "wechat") {
			return fmt.Errorf("%w: 微助教链接已失效，请重新绑定", ErrMountAuth)
		}
		return fmt.Errorf("%w: 微助教请求被重定向", ErrMountUpstream)
	}
	if status < 200 || status >= 300 {
		return fmt.Errorf("%w: 微助教请求失败", ErrMountUpstream)
	}
	sample := body
	if len(sample) > 10000 {
		sample = sample[:10000]
	}
	for _, pattern := range loginBodyPattern {
		if strings.Contains(sample, pattern) {
			return fmt.Errorf("%w: 微助教链接已失效，请重新绑定", ErrMountAuth)
		}
	}
	return nil
}

func extractWzjList(root any) []any {
	switch value := root.(type) {
	case []any:
		return value
	case map[string]any:
		for _, key := range []string{"data", "activeSigns", "active_signs", "result", "list"} {
			candidate, ok := value[key]
			if !ok {
				continue
			}
			if array, ok := candidate.([]any); ok {
				return array
			}
			if object, ok := candidate.(map[string]any); ok {
				for _, nested := range []string{"list", "signs", "records", "items", "activeSigns", "active_signs"} {
					if array, ok := object[nested].([]any); ok {
						return array
					}
				}
			}
		}
	}
	return nil
}

func normalizeWzjSign(item any) (wzjSign, bool) {
	object, ok := item.(map[string]any)
	if !ok {
		return wzjSign{}, false
	}
	course, _ := object["course"].(map[string]any)
	signID, ok := firstInt64OK(object["signId"], object["sign_id"], object["id"])
	if !ok || signID <= 0 {
		return wzjSign{}, false
	}
	var courseCandidates []any
	courseCandidates = append(courseCandidates, object["courseId"], object["course_id"])
	if course != nil {
		courseCandidates = append(courseCandidates, course["id"], course["courseId"])
	}
	courseID, ok := firstInt64OK(courseCandidates...)
	if !ok || courseID <= 0 {
		return wzjSign{}, false
	}
	isQR := truthy(object["isQR"]) || truthy(object["isQr"]) || truthy(object["is_qr"]) ||
		truthy(object["qr"]) || firstString(object["type"]) == "qr" || firstString(object["type"]) == "QR"
	isGPS := truthy(object["isGPS"]) || truthy(object["isGps"]) || truthy(object["is_gps"])
	courseName := firstString(object["courseName"], object["course_name"], object["name"])
	if course != nil {
		if name := firstString(course["name"], course["courseName"], course["course_name"]); name != "" {
			courseName = name
		}
	}
	return wzjSign{
		SignID:     signID,
		CourseID:   courseID,
		CourseName: courseName,
		IsQR:       isQR,
		IsGPS:      isGPS,
	}, true
}

func truthy(value any) bool {
	switch v := value.(type) {
	case bool:
		return v
	case float64:
		return v == 1
	case string:
		return v == "1" || strings.EqualFold(v, "true")
	}
	return false
}

func firstInt64(values ...any) int64 {
	result, _ := firstInt64OK(values...)
	return result
}

func firstInt64OK(values ...any) (int64, bool) {
	for _, value := range values {
		if value == nil {
			continue
		}
		if parsed, ok := toInt64(value); ok {
			return parsed, true
		}
	}
	return 0, false
}

func toInt64(value any) (int64, bool) {
	switch v := value.(type) {
	case float64:
		return int64(v), true
	case int64:
		return v, true
	case int:
		return int64(v), true
	case json.Number:
		parsed, err := v.Int64()
		return parsed, err == nil
	case string:
		parsed, err := strconv.ParseInt(strings.TrimSpace(v), 10, 64)
		return parsed, err == nil
	}
	return 0, false
}

func firstString(values ...any) string {
	for _, value := range values {
		if text, ok := value.(string); ok && text != "" {
			return text
		}
	}
	return ""
}

func containsAny(text string, patterns ...string) bool {
	for _, pattern := range patterns {
		if strings.Contains(text, pattern) {
			return true
		}
	}
	return false
}

func sanitizeMessage(value, fallback string) string {
	cleaned := strings.TrimSpace(value)
	cleaned = strings.Map(func(r rune) rune {
		if r < 0x20 || r == 0x7f {
			return ' '
		}
		return r
	}, cleaned)
	if cleaned == "" {
		return fallback
	}
	if len(cleaned) > 100 {
		cleaned = cleaned[:100]
	}
	return cleaned
}
