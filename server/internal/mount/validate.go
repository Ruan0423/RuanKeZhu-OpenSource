package mount

import (
	"encoding/json"
	"strconv"
	"strings"

	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/httpapi"
)

type validatedStart struct {
	Platform  string
	AccountID string
	WZJ       *wzjConfig
	DFY       *dfyConfig
}

func validateStart(input StartInput, maxCookies int) (*validatedStart, error) {
	platform := strings.ToLower(strings.TrimSpace(input.Platform))
	if platform != "wzj" && platform != "dfy" {
		return nil, httpapi.ErrBadRequest("invalid_platform", "平台参数无效")
	}
	accountID := strings.TrimSpace(input.AccountID)
	if accountID == "" || len(accountID) > 256 {
		return nil, httpapi.ErrBadRequest("invalid_account", "accountId 不能为空")
	}
	result := &validatedStart{Platform: platform, AccountID: accountID}
	raw, err := decodeConfigObject(input.Config, platform)
	if err != nil {
		return nil, err
	}
	if platform == "wzj" {
		openID := stringValue(raw["openid"])
		if openID == "" {
			openID = accountID
		}
		if len(openID) > 256 {
			return nil, httpapi.ErrBadRequest("invalid_request", "微助教 openid 不能为空")
		}
		latitude, err := readCoordinate(raw["latitude"], "纬度", -90, 90)
		if err != nil {
			return nil, err
		}
		longitude, err := readCoordinate(raw["longitude"], "经度", -180, 180)
		if err != nil {
			return nil, err
		}
		if latitude == 0 && longitude == 0 {
			return nil, httpapi.ErrBadRequest("invalid_coordinate", "开启云端监听需要有效的 GPS 坐标")
		}
		result.WZJ = &wzjConfig{
			OpenID:       openID,
			Latitude:     latitude,
			Longitude:    longitude,
			DelaySeconds: readDelaySeconds(raw["delaySeconds"]),
		}
		return result, nil
	}
	uid := stringValue(raw["uid"])
	if uid == "" {
		uid = accountID
	}
	if len(uid) > 256 {
		return nil, httpapi.ErrBadRequest("invalid_request", "对分易 uid 不能为空")
	}
	classID := optionalString(raw["classId"], 128)
	if classID == "" {
		return nil, httpapi.ErrBadRequest("invalid_request", "对分易缺少 classId")
	}
	cookies, err := readOptionalCookies(raw["cookies"], maxCookies)
	if err != nil {
		return nil, err
	}
	accessToken := optionalString(raw["accessToken"], 4096)
	refreshToken := optionalString(raw["refreshToken"], 4096)
	if accessToken == "" && len(cookies) == 0 {
		return nil, httpapi.ErrBadRequest("invalid_request", "对分易缺少登录凭证")
	}
	delay := readDfyDelaySeconds(raw["delaySeconds"])
	result.DFY = &dfyConfig{
		UID: uid, Cookies: cookies,
		CourseID:   optionalString(raw["courseId"], 128),
		CourseName: optionalString(raw["courseName"], 256),
		ClassID:    classID, DelaySeconds: delay,
		UserTypeID:       optionalString(raw["userTypeId"], 16),
		AccessToken:      accessToken,
		RefreshToken:     refreshToken,
		AccessExpiresAt:  readMillis(raw["accessExpiresAt"]),
		RefreshExpiresAt: readMillis(raw["refreshExpiresAt"]),
	}
	return result, nil
}

func validateStop(input StopInput) (string, string, error) {
	platform := strings.ToLower(strings.TrimSpace(input.Platform))
	if platform != "wzj" && platform != "dfy" {
		return "", "", httpapi.ErrBadRequest("invalid_platform", "平台参数无效")
	}
	accountID := strings.TrimSpace(input.AccountID)
	if accountID == "" || len(accountID) > 256 {
		return "", "", httpapi.ErrBadRequest("invalid_account", "accountId 不能为空")
	}
	return platform, accountID, nil
}

func validateStatusQuery(platformRaw, accountRaw string) (string, string, error) {
	platform := strings.ToLower(strings.TrimSpace(platformRaw))
	if platform != "wzj" && platform != "dfy" {
		return "", "", httpapi.ErrBadRequest("invalid_platform", "平台参数无效")
	}
	accountID := strings.TrimSpace(accountRaw)
	if accountID == "" || len(accountID) > 256 {
		return "", "", httpapi.ErrBadRequest("invalid_account", "accountId 不能为空")
	}
	return platform, accountID, nil
}

func decodeConfigObject(data json.RawMessage, platform string) (map[string]any, error) {
	if len(data) == 0 || string(data) == "null" {
		return map[string]any{}, nil
	}
	var raw map[string]any
	if err := json.Unmarshal(data, &raw); err != nil {
		if platform == "wzj" {
			return nil, httpapi.ErrBadRequest("invalid_request", "微助教配置参数格式不正确")
		}
		return nil, httpapi.ErrBadRequest("invalid_request", "对分易配置参数格式不正确")
	}
	if raw == nil {
		raw = map[string]any{}
	}
	return raw, nil
}

func readCoordinate(value any, label string, min, max float64) (float64, error) {
	if value == nil || value == "" {
		return 0, nil
	}
	parsed, ok := toFloat64(value)
	if !ok || parsed < min || parsed > max {
		return 0, httpapi.ErrBadRequest("invalid_request", label+"参数无效")
	}
	return parsed, nil
}

func toFloat64(value any) (float64, bool) {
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

func optionalString(value any, maxLength int) string {
	if value == nil {
		return ""
	}
	text := ""
	switch v := value.(type) {
	case string:
		text = v
	case float64:
		text = strconv.FormatFloat(v, 'f', -1, 64)
	case json.Number:
		text = v.String()
	case int:
		text = strconv.Itoa(v)
	case int64:
		text = strconv.FormatInt(v, 10)
	default:
		return ""
	}
	text = strings.TrimSpace(text)
	if len(text) > maxLength {
		text = text[:maxLength]
	}
	return text
}

func stringValue(value any) string {
	return optionalString(value, 256)
}

func readOptionalCookies(value any, maxCookies int) ([]Cookie, error) {
	items, ok := value.([]any)
	if !ok || len(items) == 0 {
		return nil, nil
	}
	if len(items) > maxCookies {
		return nil, httpapi.ErrBadRequest("invalid_request", "对分易 Cookie 数量过多")
	}
	cookies := make([]Cookie, 0, len(items))
	for _, item := range items {
		object, ok := item.(map[string]any)
		if !ok {
			return nil, httpapi.ErrBadRequest("invalid_request", "对分易 Cookie 格式不正确")
		}
		host := strings.TrimSpace(stringValue(object["host"]))
		name := strings.TrimSpace(stringValue(object["name"]))
		if host == "" || name == "" {
			return nil, httpapi.ErrBadRequest("invalid_request", "对分易 Cookie 格式不正确")
		}
		rawValue := object["value"]
		if rawValue == nil {
			return nil, httpapi.ErrBadRequest("invalid_request", "对分易 Cookie 格式不正确")
		}
		cookies = append(cookies, Cookie{Host: host, Name: name, Value: optionalString(rawValue, 8192)})
	}
	return cookies, nil
}

func readDfyDelaySeconds(value any) int {
	if value == nil || value == "" {
		return 0
	}
	parsed, ok := toFloat64(value)
	if !ok {
		return 0
	}
	delay := int(parsed)
	if delay < 0 {
		delay = 0
	}
	if delay > 120 {
		delay = 120
	}
	return delay
}

func readMillis(value any) int64 {
	if value == nil || value == "" {
		return 0
	}
	parsed, ok := toFloat64(value)
	if !ok || parsed < 0 {
		return 0
	}
	return int64(parsed)
}

func readDelaySeconds(value any) int {
	if value == nil || value == "" {
		return 10
	}
	parsed, ok := toFloat64(value)
	if !ok {
		return 10
	}
	delay := int(parsed)
	if delay < 0 {
		delay = 0
	}
	if delay > 120 {
		delay = 120
	}
	return delay
}
