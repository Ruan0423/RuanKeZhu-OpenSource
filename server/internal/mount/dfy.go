package mount

import (
	"context"
	"encoding/json"
	"fmt"
	"io"
	"math/rand"
	"net/http"
	"net/url"
	"regexp"
	"strconv"
	"strings"
	"time"
)

var dfyLoginBodyPatterns = []string{"登录已失效", "登录失效", "请重新登录", "请先登录", "请登录", "LoginInfo.ashx", "P.aspx?authtype", "login.aspx"}

type Cookie struct {
	Host  string `json:"host"`
	Name  string `json:"name"`
	Value string `json:"value"`
}

type dfyConfig struct {
	UID              string   `json:"uid"`
	Cookies          []Cookie `json:"cookies"`
	CourseID         string   `json:"courseId"`
	CourseName       string   `json:"courseName"`
	ClassID          string   `json:"classId"`
	DelaySeconds     int      `json:"delaySeconds"`
	UserTypeID       string   `json:"userTypeId"`
	AccessToken      string   `json:"accessToken"`
	RefreshToken     string   `json:"refreshToken"`
	AccessExpiresAt  int64    `json:"accessExpiresAt"`
	RefreshExpiresAt int64    `json:"refreshExpiresAt"`
}

type dfyStatus struct {
	IsActive         bool
	CheckType        string
	CheckID          string
	CheckCode        string
	QRState          string
	Latitude         *float64
	Longitude        *float64
	RoomID           string
	ValidAt          string
	CreateAt         string
	IsAttended       bool
	RemainingSeconds int
	Kind             string
}

type dfySignResult struct {
	IsSuccess bool
	Message   string
}

type DfyClient struct {
	client    *http.Client
	baseURL   string
	userAgent string
}

func NewDfyClient(baseURL, userAgent string, timeout time.Duration) *DfyClient {
	return &DfyClient{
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

func (c *DfyClient) buildCookieHeader(cfg dfyConfig) (string, error) {
	parts := make([]string, 0, len(cfg.Cookies))
	for _, cookie := range cfg.Cookies {
		if !isDfyHost(cookie.Host) || cookie.Name == "" {
			continue
		}
		parts = append(parts, cookie.Name+"="+cookie.Value)
	}
	if len(parts) == 0 {
		return "", fmt.Errorf("%w: 对分易 Cookie 已失效，请重新登录", ErrMountAuth)
	}
	return strings.Join(parts, "; "), nil
}

func (c *DfyClient) buildHeaders(cfg dfyConfig, extra map[string]string) (map[string]string, error) {
	cookie, err := c.buildCookieHeader(cfg)
	if err != nil {
		return nil, err
	}
	headers := map[string]string{
		"Cookie":     cookie,
		"User-Agent": c.userAgent,
		"Accept":     "text/html,application/json,text/plain,*/*",
	}
	for key, value := range extra {
		headers[key] = value
	}
	return headers, nil
}

func (c *DfyClient) buildStatusURL(cfg dfyConfig) string {
	params := url.Values{}
	params.Set("classid", cfg.ClassID)
	if cfg.CourseID != "" {
		params.Set("courseid", cfg.CourseID)
	}
	return c.baseURL + "/_CheckIn/MB/TeachCheckIn.aspx?" + params.Encode()
}

func (c *DfyClient) FetchStatus(ctx context.Context, cfg dfyConfig) (dfyStatus, error) {
	target := c.buildStatusURL(cfg)
	headers, err := c.buildHeaders(cfg, map[string]string{"Referer": target})
	if err != nil {
		return dfyStatus{}, err
	}
	body, status, location, err := c.do(ctx, http.MethodGet, target, headers, nil, "")
	if err != nil {
		if ctx.Err() != nil {
			return dfyStatus{}, ctx.Err()
		}
		return dfyStatus{}, fmt.Errorf("%w: 对分易网络请求失败", ErrMountUpstream)
	}
	if err := classifyDfy(status, location, body); err != nil {
		return dfyStatus{}, err
	}
	return parseDfyStatusPage(body), nil
}

func (c *DfyClient) Sign(ctx context.Context, cfg dfyConfig, status dfyStatus) (dfySignResult, error) {
	switch status.Kind {
	case "code":
		if status.CheckCode == "" {
			return dfySignResult{}, fmt.Errorf("%w: 未获取到签到码，请回 App 输入签到码签到", ErrMountUpstream)
		}
		return c.submitForm(ctx, cfg, "/_CheckIn/CheckIn.ashx", map[string]string{
			"action":      "studentcheckin",
			"studentid":   cfg.UID,
			"checkincode": status.CheckCode,
		})
	case "qrcode":
		if status.QRState == "" {
			return dfySignResult{}, fmt.Errorf("%w: 未获取到二维码签到参数，请回 App 扫码签到", ErrMountUpstream)
		}
		return c.submitGet(ctx, cfg, "/_CheckIn/MB/QrCodeCheckOK.aspx?state="+url.QueryEscape(status.QRState))
	case "location":
		if status.Latitude == nil || status.Longitude == nil {
			return dfySignResult{}, fmt.Errorf("%w: 未获取到教室坐标，无法定位签到", ErrMountUpstream)
		}
		return c.submitForm(ctx, cfg, "/_CheckIn/CheckInRoomHandler.ashx", map[string]string{
			"action":    "signin",
			"sid":       cfg.UID,
			"longitude": jitterCoordinate(*status.Longitude),
			"latitude":  jitterCoordinate(*status.Latitude),
		})
	}
	return dfySignResult{}, fmt.Errorf("%w: 不支持的签到类型，请回 App 手动签到", ErrMountUpstream)
}

func (c *DfyClient) submitForm(ctx context.Context, cfg dfyConfig, path string, fields map[string]string) (dfySignResult, error) {
	target := c.baseURL + path
	form := url.Values{}
	for key, value := range fields {
		form.Set(key, value)
	}
	headers, err := c.buildHeaders(cfg, map[string]string{
		"Content-Type": "application/x-www-form-urlencoded; charset=UTF-8",
		"Referer":      c.buildStatusURL(cfg),
	})
	if err != nil {
		return dfySignResult{}, err
	}
	body, status, location, err := c.do(ctx, http.MethodPost, target, headers, []byte(form.Encode()), "form")
	if err != nil {
		if ctx.Err() != nil {
			return dfySignResult{}, ctx.Err()
		}
		return dfySignResult{}, fmt.Errorf("%w: 对分易签到请求失败", ErrMountUpstream)
	}
	if err := classifyDfy(status, location, body); err != nil {
		return dfySignResult{}, err
	}
	return parseDfySignResult(body, status)
}

func (c *DfyClient) submitGet(ctx context.Context, cfg dfyConfig, path string) (dfySignResult, error) {
	target := c.baseURL + path
	headers, err := c.buildHeaders(cfg, map[string]string{"Referer": c.buildStatusURL(cfg)})
	if err != nil {
		return dfySignResult{}, err
	}
	body, status, location, err := c.do(ctx, http.MethodGet, target, headers, nil, "")
	if err != nil {
		if ctx.Err() != nil {
			return dfySignResult{}, ctx.Err()
		}
		return dfySignResult{}, fmt.Errorf("%w: 对分易签到请求失败", ErrMountUpstream)
	}
	if err := classifyDfy(status, location, body); err != nil {
		return dfySignResult{}, err
	}
	return parseDfySignResult(body, status)
}

func (c *DfyClient) do(ctx context.Context, method, target string, headers map[string]string, body []byte, contentType string) (string, int, string, error) {
	var reader io.Reader
	if body != nil {
		reader = strings.NewReader(string(body))
	}
	req, err := http.NewRequestWithContext(ctx, method, target, reader)
	if err != nil {
		return "", 0, "", err
	}
	for key, value := range headers {
		req.Header.Set(key, value)
	}
	if contentType == "form" {
		req.Header.Set("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
	}
	resp, err := c.client.Do(req)
	if err != nil {
		return "", 0, "", err
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024))
	if err != nil {
		return "", 0, "", err
	}
	return string(data), resp.StatusCode, resp.Header.Get("Location"), nil
}

func classifyDfy(status int, location, body string) error {
	if status == http.StatusUnauthorized || status == http.StatusForbidden {
		return fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
	}
	if status >= 300 && status < 400 {
		lower := strings.ToLower(location)
		if strings.Contains(lower, "login") || strings.Contains(lower, "p.aspx") || strings.Contains(lower, "authtype") ||
			strings.Contains(lower, "passport") || strings.Contains(lower, "auth") {
			return fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
		}
		return fmt.Errorf("%w: 对分易请求被重定向", ErrMountUpstream)
	}
	if status < 200 || status >= 300 {
		return fmt.Errorf("%w: 对分易请求失败", ErrMountUpstream)
	}
	sample := body
	if len(sample) > 20000 {
		sample = sample[:20000]
	}
	for _, pattern := range dfyLoginBodyPatterns {
		if strings.Contains(sample, pattern) {
			return fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
		}
	}
	return nil
}

func parseDfyStatusPage(body string) dfyStatus {
	checkType, hasCheckType := extractFirstValue(body, []string{"HFChecktype", "HFCheckType", "checkType", "checktype"})
	normalizedType := ""
	if hasCheckType {
		normalizedType = strings.ToLower(strings.TrimSpace(checkType))
	}
	isActive := normalizedType != "" && normalizedType != "0" && normalizedType != "false" &&
		normalizedType != "null" && normalizedType != "undefined" && normalizedType != "-1"
	if !isActive {
		return dfyStatus{IsActive: false}
	}
	checkID, _ := extractFirstValue(body, []string{"HFCheckId", "HFCheckID", "HFCheckInId", "HFCheckinId", "CheckId", "checkId"})
	checkCode, _ := extractFirstValue(body, []string{"HFCheckCode", "HFCheckNumber", "CheckCode", "checkincode", "checkCode"})
	qrState, hasQR := extractQRState(body)
	latitude, hasLatitude := extractNumber(body, []string{
		"HFClassRoomLatitude", "ClassRoomLatitude", "HFRoomLatitude", "RoomLatitude",
		"HFCheckLatitude", "CheckLatitude", "checkLatitude", "latitude",
	})
	longitude, hasLongitude := extractNumber(body, []string{
		"HFClassRoomLongitude", "ClassRoomLongitude", "HFRoomLongitude", "RoomLongitude",
		"HFCheckLongitude", "CheckLongitude", "checkLongitude", "longitude",
	})
	var latPtr, lonPtr *float64
	if hasLatitude && hasLongitude {
		latPtr = &latitude
		lonPtr = &longitude
	} else if first, second, ok := extractCoordinatePair(body); ok {
		latPtr = &first
		lonPtr = &second
	}
	kind := resolveDfySignKind(normalizedType, qrState, hasQR, latPtr, lonPtr, checkCode)
	return dfyStatus{
		IsActive: true, CheckType: normalizedType, CheckID: checkID, CheckCode: checkCode,
		QRState: qrState, Latitude: latPtr, Longitude: lonPtr, Kind: kind,
	}
}

func resolveDfySignKind(checkType, qrState string, hasQR bool, latitude, longitude *float64, checkCode string) string {
	switch checkType {
	case "2":
		return "qrcode"
	case "3":
		return "location"
	case "1", "4":
		return "code"
	}
	if hasQR && qrState != "" {
		return "qrcode"
	}
	if latitude != nil && longitude != nil {
		return "location"
	}
	if checkCode != "" {
		return "code"
	}
	return "unknown"
}

func extractFirstValue(body string, names []string) (string, bool) {
	for _, name := range names {
		if value, ok := extractAssignedValue(body, name); ok {
			return value, true
		}
		if value, ok := extractNamedInputValue(body, name); ok {
			return value, true
		}
	}
	return "", false
}

func extractNumber(body string, names []string) (float64, bool) {
	value, ok := extractFirstValue(body, names)
	if !ok {
		return 0, false
	}
	cleaned := strings.Map(func(r rune) rune {
		if (r >= '0' && r <= '9') || r == '+' || r == '-' || r == '.' {
			return r
		}
		return -1
	}, value)
	parsed, err := strconv.ParseFloat(cleaned, 64)
	if err != nil {
		return 0, false
	}
	return parsed, true
}

func extractCoordinatePair(body string) (float64, float64, bool) {
	latFirst := regexp.MustCompile(`(?i)(?:latitude|lat)=(-?\d+(?:\.\d+)?)[^"'&\s<>]*[&;][^"'&\s<>]*(?:longitude|lng)=(-?\d+(?:\.\d+)?)`)
	if match := latFirst.FindStringSubmatch(body); match != nil {
		lat, err1 := strconv.ParseFloat(match[1], 64)
		lon, err2 := strconv.ParseFloat(match[2], 64)
		if err1 == nil && err2 == nil {
			return lat, lon, true
		}
	}
	lonFirst := regexp.MustCompile(`(?i)(?:longitude|lng)=(-?\d+(?:\.\d+)?)[^"'&\s<>]*[&;][^"'&\s<>]*(?:latitude|lat)=(-?\d+(?:\.\d+)?)`)
	if match := lonFirst.FindStringSubmatch(body); match != nil {
		lon, err1 := strconv.ParseFloat(match[1], 64)
		lat, err2 := strconv.ParseFloat(match[2], 64)
		if err1 == nil && err2 == nil {
			return lat, lon, true
		}
	}
	return 0, 0, false
}

func extractQRState(body string) (string, bool) {
	value, ok := extractFirstValue(body, []string{
		"HFQrCodeState", "HFQRCodeState", "HFCheckQrState", "HFCheckQRState", "QRCodeState", "QrCodeState", "qrState",
	})
	if ok && value != "" {
		return value, true
	}
	pattern := regexp.MustCompile(`(?i)QrCodeCheckOK\.aspx\?state=([^"'&\s<>]+)`)
	if match := pattern.FindStringSubmatch(body); match != nil {
		return match[1], true
	}
	return "", false
}

func extractAssignedValue(body, name string) (string, bool) {
	escaped := regexp.QuoteMeta(name)
	patterns := []string{
		`(?i)(?:var|let|const)\s+` + escaped + `\s*=\s*(?:"([^"]*)"|'([^']*)'|([^;\r\n]*))`,
		`(?i)["']` + escaped + `["']\s*:\s*(?:"([^"]*)"|'([^']*)'|([^,}\r\n]*))`,
		`(?i)\b` + escaped + `\s*:\s*(?:"([^"]*)"|'([^']*)'|([^,}\r\n]*))`,
		`(?i)\b` + escaped + `\s*=\s*(?:"([^"]*)"|'([^']*)'|([^;\r\n]*))`,
	}
	for _, pattern := range patterns {
		re, err := regexp.Compile(pattern)
		if err != nil {
			continue
		}
		match := re.FindStringSubmatch(body)
		if match == nil {
			continue
		}
		for index := 1; index < len(match); index++ {
			if match[index] != "" {
				return strings.TrimSpace(match[index]), true
			}
		}
		return "", true
	}
	return "", false
}

func extractNamedInputValue(body, name string) (string, bool) {
	escaped := regexp.QuoteMeta(name)
	patterns := []string{
		`(?i)<[^>]*\b(?:id|name)=["']` + escaped + `["'][^>]*\bvalue=["']([^"']*)["'][^>]*>`,
		`(?i)<[^>]*\bvalue=["']([^"']*)["'][^>]*\b(?:id|name)=["']` + escaped + `["'][^>]*>`,
		`(?i)\b(?:id|name)=["']` + escaped + `["'][^>]*\bvalue=["']([^"']*)["']`,
		`(?i)\bvalue=["']([^"']*)["'][^>]*\b(?:id|name)=["']` + escaped + `["']`,
	}
	for _, pattern := range patterns {
		re, err := regexp.Compile(pattern)
		if err != nil {
			continue
		}
		if match := re.FindStringSubmatch(body); match != nil {
			return strings.TrimSpace(match[1]), true
		}
	}
	return "", false
}

func parseDfySignResult(body string, status int) (dfySignResult, error) {
	text := strings.TrimSpace(body)
	sample := text
	if len(sample) > 10000 {
		sample = sample[:10000]
	}
	for _, pattern := range dfyLoginBodyPatterns {
		if strings.Contains(sample, pattern) {
			return dfySignResult{}, fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
		}
	}
	if status < 200 || status >= 300 {
		return dfySignResult{}, fmt.Errorf("%w: 对分易签到请求失败", ErrMountUpstream)
	}
	if strings.HasPrefix(text, "{") || strings.HasPrefix(text, "[") {
		var root map[string]any
		if err := json.Unmarshal([]byte(text), &root); err == nil && root != nil {
			message := sanitizeMessage(firstString(root["msg"], root["message"], root["error"], root["errMsg"], root["Msg"]), "")
			if message != "" && containsAny(message, "签到失败", "失败", "错误", "已结束", "无效") {
				return dfySignResult{IsSuccess: false, Message: message}, nil
			}
			isSuccess := false
			for _, key := range []string{"success", "ok", "Success", "result"} {
				if value, ok := root[key].(bool); ok && value {
					isSuccess = true
				}
			}
			if code, ok := toInt64(root["code"]); ok && code == 0 {
				isSuccess = true
			}
			if isSuccess || containsAny(message, "签到成功", "已签到", "操作成功") {
				if message == "" {
					message = "签到成功"
				}
				return dfySignResult{IsSuccess: true, Message: message}, nil
			}
			if message == "" {
				message = "对分易签到失败"
			}
			return dfySignResult{IsSuccess: false, Message: message}, nil
		}
	}
	lowered := strings.ToLower(text)
	if lowered == "1" || lowered == "true" || lowered == "ok" {
		return dfySignResult{IsSuccess: true, Message: "签到成功"}, nil
	}
	if containsAny(text, "签到成功", "已签到", "操作成功") && !containsAny(text, "签到失败", "失败", "错误", "已结束", "无效") {
		return dfySignResult{IsSuccess: true, Message: "签到成功"}, nil
	}
	cleaned := sanitizeMessage(stripHTML(text), "")
	if cleaned != "" {
		return dfySignResult{IsSuccess: false, Message: cleaned}, nil
	}
	return dfySignResult{IsSuccess: false, Message: "对分易签到失败"}, nil
}

func stripHTML(value string) string {
	script := regexp.MustCompile(`(?is)<script[\s\S]*?</script>`)
	style := regexp.MustCompile(`(?is)<style[\s\S]*?</style>`)
	tags := regexp.MustCompile(`<[^>]+>`)
	spaces := regexp.MustCompile(`\s+`)
	result := script.ReplaceAllString(value, " ")
	result = style.ReplaceAllString(result, " ")
	result = tags.ReplaceAllString(result, " ")
	result = spaces.ReplaceAllString(result, " ")
	return strings.TrimSpace(result)
}

func jitterCoordinate(value float64) string {
	delta := (rand.Float64()*2 - 1) * 0.000089
	return strconv.FormatFloat(value+delta, 'f', 6, 64)
}

func isDfyHost(host string) bool {
	normalized := strings.ToLower(strings.TrimSpace(host))
	normalized = strings.TrimPrefix(normalized, "http://")
	normalized = strings.TrimPrefix(normalized, "https://")
	if index := strings.Index(normalized, "/"); index >= 0 {
		normalized = normalized[:index]
	}
	if index := strings.Index(normalized, ":"); index >= 0 {
		normalized = normalized[:index]
	}
	return normalized == "duifene.com" || strings.HasSuffix(normalized, ".duifene.com")
}
