package mount

import (
	"bytes"
	"context"
	"encoding/json"
	"errors"
	"fmt"
	"io"
	"math"
	"math/rand"
	"net/http"
	"net/url"
	"strconv"
	"strings"
	"time"
)

var (
	errDfyAppRateLimited   = errors.New("dfy_app_rate_limited")
	errDfyAppUnavailable   = errors.New("dfy_app_unavailable")
	dfyAppSuccessMarkers   = []string{"签到成功", "已签到", "已经签到", "请勿重复签到"}
	dfyAppRateLimitMarkers = []string{"过于频繁", "请求频繁", "频繁"}
	dfyAppEmptyMarkers     = []string{"没有", "暂无", "不存在", "未找到", "无进行中", "未开始"}
)

const (
	dfyAppAccessLifetime  = 30 * 60 * 1000
	dfyAppRefreshLifetime = 7 * 24 * 60 * 60 * 1000
	dfyAppRefreshAhead    = 5 * 60 * 1000
	dfyAppUserAgent       = "okhttp/4.12.0"
)

type DfyAppSession struct {
	AccessToken      string
	RefreshToken     string
	AccessExpiresAt  int64
	RefreshExpiresAt int64
	UserID           string
	UserTypeID       string
}

type DfyAppClient struct {
	client    *http.Client
	baseURL   string
	userAgent string
}

func NewDfyAppClient(baseURL, userAgent string, timeout time.Duration) *DfyAppClient {
	if userAgent == "" {
		userAgent = dfyAppUserAgent
	}
	return &DfyAppClient{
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

func newDfyAppSession(cfg dfyConfig) DfyAppSession {
	return DfyAppSession{
		AccessToken:      cfg.AccessToken,
		RefreshToken:     cfg.RefreshToken,
		AccessExpiresAt:  cfg.AccessExpiresAt,
		RefreshExpiresAt: cfg.RefreshExpiresAt,
		UserID:           cfg.UID,
		UserTypeID:       cfg.UserTypeID,
	}
}

func (c *DfyAppClient) FetchStatus(ctx context.Context, cfg dfyConfig, onSession func(DfyAppSession)) (dfyStatus, error) {
	session := newDfyAppSession(cfg)
	root, err := c.request(ctx, &session, http.MethodGet, "/CK/GetModelByInProgress/"+url.PathEscape(cfg.CourseID), nil, onSession)
	if err != nil {
		return dfyStatus{}, err
	}
	status, hasActivity, err := parseDfyAppActivity(root)
	if err != nil {
		return dfyStatus{}, err
	}
	if !hasActivity {
		return dfyStatus{IsActive: false}, nil
	}
	if status.Kind == "location" && status.Latitude == nil && status.RoomID != "" {
		room, roomErr := c.fetchRoomCoordinates(ctx, &session, status.RoomID, onSession)
		if roomErr == nil {
			status.Latitude = room.Latitude
			status.Longitude = room.Longitude
		}
	}
	return status, nil
}

func (c *DfyAppClient) fetchRoomCoordinates(ctx context.Context, session *DfyAppSession, roomID string, onSession func(DfyAppSession)) (dfyStatus, error) {
	root, err := c.request(ctx, session, http.MethodGet, "/CK/room/GetCheckInRoomById/"+url.PathEscape(roomID), nil, onSession)
	if err != nil {
		return dfyStatus{}, err
	}
	data, _ := root["data"].(map[string]any)
	if data == nil {
		return dfyStatus{}, nil
	}
	latitude, hasLatitude := jsonFloat(data["latitude"])
	longitude, hasLongitude := jsonFloat(data["longitude"])
	if !hasLatitude || !hasLongitude {
		return dfyStatus{}, nil
	}
	return dfyStatus{Latitude: &latitude, Longitude: &longitude}, nil
}

func (c *DfyAppClient) Sign(ctx context.Context, cfg dfyConfig, status dfyStatus, onSession func(DfyAppSession)) (dfySignResult, error) {
	session := newDfyAppSession(cfg)
	var path string
	body := map[string]any{}
	switch status.Kind {
	case "code":
		if status.CheckCode == "" {
			return dfySignResult{}, fmt.Errorf("%w: 未获取到签到码，请回 App 输入签到码签到", ErrMountUpstream)
		}
		path = "/CK/StudentCheckIn"
		body["checkInCode"] = status.CheckCode
	case "qrcode":
		if status.QRState == "" {
			return dfySignResult{}, fmt.Errorf("%w: 未获取到二维码签到参数，请回 App 扫码签到", ErrMountUpstream)
		}
		path = "/CK/QrCodeCheckIn"
		body["checkInCode"] = status.QRState
	case "location":
		if status.Latitude == nil || status.Longitude == nil {
			return dfySignResult{}, fmt.Errorf("%w: 未获取到教室坐标，无法定位签到", ErrMountUpstream)
		}
		longitude, latitude := jitterDfyLocation(*status.Longitude, *status.Latitude)
		path = "/CK/CheckInSignInLocation"
		body["longitude"] = longitude
		body["latitude"] = latitude
	default:
		return dfySignResult{}, fmt.Errorf("%w: 不支持的签到类型，请回 App 手动签到", ErrMountUpstream)
	}
	root, err := c.request(ctx, &session, http.MethodPost, path, body, onSession)
	if err != nil {
		return dfySignResult{}, err
	}
	return parseDfyAppSignResult(root)
}

func (c *DfyAppClient) request(ctx context.Context, session *DfyAppSession, method, path string, body map[string]any, onSession func(DfyAppSession)) (map[string]any, error) {
	if err := c.ensureFresh(ctx, session, onSession); err != nil {
		return nil, err
	}
	root, code, err := c.execute(ctx, *session, method, path, body)
	if err != nil {
		return nil, err
	}
	if code == http.StatusUnauthorized {
		if err := c.refresh(ctx, session, onSession); err != nil {
			return nil, err
		}
		root, code, err = c.execute(ctx, *session, method, path, body)
		if err != nil {
			return nil, err
		}
	}
	if code == http.StatusUnauthorized {
		return nil, fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
	}
	if code == http.StatusForbidden || code == http.StatusNotFound || code == http.StatusMethodNotAllowed {
		return nil, fmt.Errorf("%w: %w: 对分易 App 接口不可用（HTTP %d）", ErrMountUpstream, errDfyAppUnavailable, code)
	}
	if code < 200 || code >= 300 {
		return nil, fmt.Errorf("%w: 对分易请求失败（HTTP %d）", ErrMountUpstream, code)
	}
	return root, nil
}

func (c *DfyAppClient) ensureFresh(ctx context.Context, session *DfyAppSession, onSession func(DfyAppSession)) error {
	now := time.Now().UnixMilli()
	if session.RefreshExpiresAt > now && now < session.AccessExpiresAt-dfyAppRefreshAhead {
		return nil
	}
	return c.refresh(ctx, session, onSession)
}

func (c *DfyAppClient) refresh(ctx context.Context, session *DfyAppSession, onSession func(DfyAppSession)) error {
	now := time.Now().UnixMilli()
	if session.RefreshExpiresAt > now && now < session.AccessExpiresAt-dfyAppRefreshAhead {
		return nil
	}
	if session.RefreshToken == "" || session.RefreshExpiresAt <= now {
		return fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
	}
	target := c.baseURL + "/Auth/RefreshAccessToken?OldToken=" +
		url.QueryEscape(session.AccessToken) + "&RefreshToken=" + url.QueryEscape(session.RefreshToken)
	req, err := http.NewRequestWithContext(ctx, http.MethodGet, target, nil)
	if err != nil {
		return err
	}
	req.Header.Set("Authorization", "Bearer "+session.AccessToken)
	req.Header.Set("User-Agent", c.userAgent)
	code, data, err := c.do(req)
	if err != nil {
		if ctx.Err() != nil {
			return ctx.Err()
		}
		return fmt.Errorf("%w: %w: 对分易 App 接口连接失败", ErrMountUpstream, errDfyAppUnavailable)
	}
	if code == http.StatusBadRequest || code == http.StatusUnauthorized || code == http.StatusForbidden {
		return fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
	}
	if code < 200 || code >= 300 {
		return fmt.Errorf("%w: 对分易登录续期失败（HTTP %d）", ErrMountUpstream, code)
	}
	root, err := decodeDfyAppObject(data)
	if err != nil {
		return err
	}
	if !jsonBool(root["success"]) {
		return fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
	}
	payload, _ := root["data"].(map[string]any)
	if payload == nil {
		return fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
	}
	accessToken := firstString(payload["token"], payload["accessToken"])
	refreshToken := firstString(payload["refreshToken"])
	if accessToken == "" {
		return fmt.Errorf("%w: 对分易登录已失效，请重新登录", ErrMountAuth)
	}
	session.AccessToken = accessToken
	session.AccessExpiresAt = time.Now().UnixMilli() + dfyAppAccessLifetime
	if refreshToken != "" {
		session.RefreshToken = refreshToken
		session.RefreshExpiresAt = time.Now().UnixMilli() + dfyAppRefreshLifetime
	}
	if userInfo, ok := payload["userInfo"].(map[string]any); ok {
		if value := firstString(userInfo["userId"]); value != "" {
			session.UserID = value
		}
		if value := firstString(userInfo["userTypeID"]); value != "" {
			session.UserTypeID = value
		}
	}
	if onSession != nil {
		onSession(*session)
	}
	return nil
}

func (c *DfyAppClient) execute(ctx context.Context, session DfyAppSession, method, path string, body map[string]any) (map[string]any, int, error) {
	target := c.baseURL + path
	var reader io.Reader
	if body != nil {
		payload, err := json.Marshal(body)
		if err != nil {
			return nil, 0, err
		}
		reader = bytes.NewReader(payload)
	}
	req, err := http.NewRequestWithContext(ctx, method, target, reader)
	if err != nil {
		return nil, 0, err
	}
	req.Header.Set("Authorization", "Bearer "+session.AccessToken)
	req.Header.Set("User-Agent", c.userAgent)
	req.Header.Set("Accept", "application/json")
	if body != nil {
		req.Header.Set("Content-Type", "application/json; charset=utf-8")
	}
	code, data, err := c.do(req)
	if err != nil {
		if ctx.Err() != nil {
			return nil, 0, ctx.Err()
		}
		return nil, 0, fmt.Errorf("%w: %w: 对分易 App 接口连接失败", ErrMountUpstream, errDfyAppUnavailable)
	}
	root, err := decodeDfyAppObject(data)
	if err != nil {
		return nil, 0, err
	}
	return root, code, nil
}

func (c *DfyAppClient) do(req *http.Request) (int, []byte, error) {
	resp, err := c.client.Do(req)
	if err != nil {
		return 0, nil, err
	}
	defer resp.Body.Close()
	data, err := io.ReadAll(io.LimitReader(resp.Body, 4*1024*1024))
	if err != nil {
		return 0, nil, err
	}
	return resp.StatusCode, data, nil
}

func decodeDfyAppObject(data []byte) (map[string]any, error) {
	var root map[string]any
	if err := json.Unmarshal(data, &root); err != nil || root == nil {
		return nil, fmt.Errorf("%w: %w: 对分易返回了非 JSON 数据", ErrMountUpstream, errDfyAppUnavailable)
	}
	return root, nil
}

func parseDfyAppActivity(root map[string]any) (dfyStatus, bool, error) {
	data, _ := root["data"].(map[string]any)
	if data == nil || len(data) == 0 {
		if !jsonBool(root["success"]) {
			message := firstString(root["message"])
			if containsAny(message, dfyAppRateLimitMarkers...) {
				return dfyStatus{}, false, fmt.Errorf("%w: %w: %s", ErrMountUpstream, errDfyAppRateLimited, message)
			}
			if message != "" && !containsAny(message, dfyAppEmptyMarkers...) {
				return dfyStatus{}, false, fmt.Errorf("%w: %s", ErrMountUpstream, message)
			}
		}
		return dfyStatus{IsActive: false}, false, nil
	}
	checkIn, _ := data["checkIn"].(map[string]any)
	if checkIn == nil {
		checkIn = data
	}
	activityID := firstString(checkIn["id"])
	if activityID == "" || activityID == "0" {
		return dfyStatus{IsActive: false}, false, nil
	}
	checkType := strings.TrimSpace(firstString(checkIn["checkInType"]))
	checkCode := firstString(checkIn["checkInCode"])
	qrToken := firstString(data["qrCode"])
	if qrToken == "" {
		qrToken = firstString(checkIn["qrCode"])
	}
	roomID := firstString(checkIn["roomID"])
	validDate := firstString(checkIn["validDate"])
	createAt := firstString(checkIn["createrDate"], checkIn["createDate"])
	isAttended := firstString(checkIn["checkInStatus"]) == "1" ||
		firstString(checkIn["statusID"]) == "1" ||
		firstString(checkIn["statusName"]) == "出勤"
	status := dfyStatus{
		IsActive:         true,
		CheckType:        checkType,
		CheckID:          activityID,
		CheckCode:        checkCode,
		QRState:          qrToken,
		RoomID:           roomID,
		ValidAt:          validDate,
		CreateAt:         createAt,
		IsAttended:       isAttended,
		RemainingSeconds: dfyAppRemainingSeconds(validDate),
		Kind:             resolveDfyAppKind(checkType, qrToken, checkCode),
	}
	return status, true, nil
}

func resolveDfyAppKind(checkType, qrToken, checkCode string) string {
	switch checkType {
	case "2":
		return "qrcode"
	case "3":
		return "location"
	case "1", "4":
		return "code"
	}
	if qrToken != "" {
		return "qrcode"
	}
	if checkCode != "" {
		return "code"
	}
	return "unknown"
}

func parseDfyAppSignResult(root map[string]any) (dfySignResult, error) {
	message := firstString(root["message"], root["msgbox"], root["msg"])
	if containsAny(message, dfyAppRateLimitMarkers...) {
		return dfySignResult{}, fmt.Errorf("%w: %w: %s", ErrMountUpstream, errDfyAppRateLimited, message)
	}
	isFailure := containsAny(message, "未成功", "失败")
	isSuccessText := containsAny(message, dfyAppSuccessMarkers...)
	isSuccess := false
	if isFailure {
		isSuccess = false
	} else if isSuccessText || jsonBool(root["success"]) {
		isSuccess = true
	}
	if message == "" {
		if isSuccess {
			message = "签到成功"
		} else {
			message = "对分易签到失败"
		}
	}
	return dfySignResult{IsSuccess: isSuccess, Message: message}, nil
}

func dfyAppRemainingSeconds(value string) int {
	instant, ok := parseDfyAppTime(value)
	if !ok {
		return 0
	}
	seconds := int(time.Until(instant).Seconds())
	if seconds < 0 {
		return 0
	}
	return seconds
}

func parseDfyAppTime(value string) (time.Time, bool) {
	text := strings.TrimSpace(value)
	if text == "" {
		return time.Time{}, false
	}
	if strings.Contains(text, "/Date(") {
		start := strings.Index(text, "/Date(") + len("/Date(")
		end := strings.IndexAny(text[start:], ")+-")
		if end >= 0 {
			raw := text[start : start+end]
			if millis, err := strconv.ParseInt(raw, 10, 64); err == nil {
				return time.UnixMilli(millis), true
			}
		}
	}
	formats := []string{
		time.RFC3339,
		"2006-01-02T15:04:05",
		"2006/01/02 15:04:05",
		"2006-01-02 15:04:05",
		"2006/01/02 15:04",
		"2006-01-02 15:04",
	}
	for _, format := range formats {
		if parsed, err := time.ParseInLocation(format, text, time.Local); err == nil {
			return parsed, true
		}
	}
	return time.Time{}, false
}

func jsonBool(value any) bool {
	switch v := value.(type) {
	case bool:
		return v
	case string:
		parsed, err := strconv.ParseBool(strings.TrimSpace(v))
		return err == nil && parsed
	case float64:
		return v != 0
	}
	return false
}

func jsonFloat(value any) (float64, bool) {
	switch v := value.(type) {
	case float64:
		return v, true
	case int:
		return float64(v), true
	case int64:
		return float64(v), true
	case json.Number:
		parsed, err := v.Float64()
		return parsed, err == nil
	case string:
		parsed, err := strconv.ParseFloat(strings.TrimSpace(v), 64)
		return parsed, err == nil
	}
	return 0, false
}

func jitterDfyLocation(longitude, latitude float64) (float64, float64) {
	distance := 3 + rand.Float64()*15
	direction := rand.Float64() * 2 * math.Pi
	north := distance * math.Sin(direction)
	east := distance * math.Cos(direction)
	scale := math.Abs(111320.0 * math.Cos(latitude*math.Pi/180))
	if scale < 1 {
		scale = 1
	}
	return longitude + east/scale, latitude + north/111132.92
}
