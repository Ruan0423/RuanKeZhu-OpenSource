package mount

import (
	"context"
	"encoding/json"
	"errors"
	"math"
	"math/rand"
	"strconv"
	"strings"
	"sync"
	"time"

	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/observability"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/secretbox"
	"github.com/Ruan0423/RuanKeZhu-OpenSource/server/internal/store"
)

const (
	successHold   = 15 * time.Second
	retryCooldown = 30 * time.Second
)

type Config struct {
	PollInterval    time.Duration
	UpstreamTimeout time.Duration
	MaxCookies      int
	WZJBaseURL      string
	DFYBaseURL      string
	DFYAppBaseURL   string
	WZJUserAgent    string
	DFYUserAgent    string
}

func (c Config) normalized() Config {
	if c.PollInterval <= 0 {
		c.PollInterval = 10 * time.Second
	}
	if c.UpstreamTimeout <= 0 {
		c.UpstreamTimeout = 10 * time.Second
	}
	if c.MaxCookies <= 0 {
		c.MaxCookies = 200
	}
	if c.WZJBaseURL == "" {
		c.WZJBaseURL = "https://v18.teachermate.cn"
	}
	if c.DFYBaseURL == "" {
		c.DFYBaseURL = "https://www.duifene.com"
	}
	if c.DFYAppBaseURL == "" {
		c.DFYAppBaseURL = "https://dfapp.duifene.com"
	}
	if c.WZJUserAgent == "" {
		c.WZJUserAgent = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_0 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 MicroMessenger/8.0.40(0x1800282a) NetType/WIFI Language/zh_CN"
	}
	if c.DFYUserAgent == "" {
		c.DFYUserAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36"
	}
	return c
}

type Manager struct {
	changes sync.Mutex
	store   *store.Store
	box     *secretbox.Box
	logger  *observability.Logger
	cfg     Config
	wzj     *WzjClient
	dfy     *DfyClient
	dfyApp  *DfyAppClient

	mu    sync.Mutex
	tasks map[string]*task
}

type task struct {
	platform  string
	accountID string
	wzjConfig *wzjConfig
	dfyConfig *dfyConfig

	mu                  sync.Mutex
	isStopped           bool
	running             bool
	state               string
	message             string
	signCount           int
	lastSignAt          string
	lastActiveAt        string
	lastSuccessAt       int64
	hasQRUnsupported    bool
	seen                map[string]bool
	attempts            map[string]int64
	dfyRateLimitedUntil int64

	ctx    context.Context
	cancel context.CancelFunc
	done   chan struct{}
}

type mountPayload struct {
	WZJ *wzjConfig `json:"wzj,omitempty"`
	DFY *dfyConfig `json:"dfy,omitempty"`
}

func NewManager(s *store.Store, box *secretbox.Box, logger *observability.Logger, cfg Config) *Manager {
	cfg = cfg.normalized()
	return &Manager{
		store:  s,
		box:    box,
		logger: logger,
		cfg:    cfg,
		wzj:    NewWzjClient(cfg.WZJBaseURL, cfg.WZJUserAgent, cfg.UpstreamTimeout),
		dfy:    NewDfyClient(cfg.DFYBaseURL, cfg.DFYUserAgent, cfg.UpstreamTimeout),
		dfyApp: NewDfyAppClient(cfg.DFYAppBaseURL, dfyAppUserAgent, cfg.UpstreamTimeout),
		tasks:  map[string]*task{},
	}
}

func (m *Manager) Restore(ctx context.Context) error {
	rows, err := m.store.QueryContext(ctx,
		`SELECT platform, account_id, status, encrypted_payload FROM mount_tasks`)
	if err != nil {
		return err
	}
	type restored struct {
		platform  string
		accountID string
		status    string
		payload   string
	}
	var items []restored
	for rows.Next() {
		var item restored
		if err := rows.Scan(&item.platform, &item.accountID, &item.status, &item.payload); err != nil {
			rows.Close()
			return err
		}
		items = append(items, item)
	}
	rows.Close()
	if err := rows.Err(); err != nil {
		return err
	}
	for _, item := range items {
		var payload mountPayload
		plain, err := m.box.Open([]byte(item.payload), m.aad(item.platform, item.accountID))
		if err != nil || json.Unmarshal(plain, &payload) != nil {
			return errors.New("无法解密挂载数据，请检查 APP_MASTER_KEY")
		}
		t := &task{
			platform: item.platform, accountID: item.accountID,
			wzjConfig: payload.WZJ, dfyConfig: payload.DFY,
			state: item.status, running: item.status != "login_expired",
			seen: map[string]bool{}, attempts: map[string]int64{},
			lastActiveAt: nowRFC3339(),
		}
		if t.state == "" {
			t.state = "listening"
		}
		if t.state == "login_expired" {
			t.running = false
			m.mu.Lock()
			m.tasks[m.key(t.platform, t.accountID)] = t
			m.mu.Unlock()
			continue
		}
		runCtx, cancel := context.WithCancel(context.Background())
		t.ctx = runCtx
		t.cancel = cancel
		t.done = make(chan struct{})
		m.mu.Lock()
		m.tasks[m.key(t.platform, t.accountID)] = t
		m.mu.Unlock()
		go m.runLoop(t)
		m.logger.Info("mount_restored", "platform", t.platform)
	}
	return nil
}

func (m *Manager) Shutdown() {
	m.mu.Lock()
	items := make([]*task, 0, len(m.tasks))
	for _, t := range m.tasks {
		items = append(items, t)
	}
	m.mu.Unlock()
	for _, t := range items {
		if t.cancel != nil {
			t.cancel()
		}
	}
	for _, t := range items {
		if t.done == nil {
			continue
		}
		select {
		case <-t.done:
		case <-time.After(5 * time.Second):
		}
	}
}

func (m *Manager) Start(ctx context.Context, input StartInput) (*Status, error) {
	m.changes.Lock()
	defer m.changes.Unlock()
	validated, err := validateStart(input, m.cfg.MaxCookies)
	if err != nil {
		return nil, err
	}
	key := m.key(validated.Platform, validated.AccountID)
	m.mu.Lock()
	existing := m.tasks[key]
	m.mu.Unlock()
	if existing != nil {
		m.remove(existing, false)
	}
	runCtx, cancel := context.WithCancel(context.Background())
	t := &task{
		platform: validated.Platform, accountID: validated.AccountID,
		wzjConfig: validated.WZJ, dfyConfig: validated.DFY,
		running: true, state: "listening", message: "挂载已开启，正在轮询签到",
		lastActiveAt: nowRFC3339(), seen: map[string]bool{}, attempts: map[string]int64{},
		ctx: runCtx, cancel: cancel, done: make(chan struct{}),
	}
	m.mu.Lock()
	m.tasks[key] = t
	m.mu.Unlock()
	if err := m.persist(t); err != nil {
		m.remove(t, false)
		return nil, err
	}
	go m.runLoop(t)
	m.logger.Info("mount_started", "platform", t.platform)
	status := t.snapshot()
	return &status, nil
}

func (m *Manager) Stop(ctx context.Context, input StopInput) (*Status, error) {
	m.changes.Lock()
	defer m.changes.Unlock()
	platform, accountID, err := validateStop(input)
	if err != nil {
		return nil, err
	}
	key := m.key(platform, accountID)
	m.mu.Lock()
	t := m.tasks[key]
	m.mu.Unlock()
	if t == nil {
		return &Status{Running: false, State: "stopped", Message: "挂载已停止"}, nil
	}
	status := t.snapshot()
	m.remove(t, true)
	status.Running = false
	status.State = "stopped"
	status.Message = "挂载已停止"
	m.logger.Info("mount_stopped", "platform", platform)
	return &status, nil
}

func (m *Manager) Status(ctx context.Context, platform, accountID string) (*Status, error) {
	platform, accountID, err := validateStatusQuery(platform, accountID)
	if err != nil {
		return nil, err
	}
	m.mu.Lock()
	t := m.tasks[m.key(platform, accountID)]
	m.mu.Unlock()
	if t == nil {
		return &Status{Running: false, State: "stopped"}, nil
	}
	status := t.snapshot()
	return &status, nil
}

func (m *Manager) runLoop(t *task) {
	defer close(t.done)
	m.poll(t)
	for {
		wait := m.cfg.PollInterval
		if t.platform == "dfy" {
			wait = time.Duration(3+rand.Intn(3)) * time.Second
		}
		timer := time.NewTimer(wait)
		select {
		case <-t.ctx.Done():
			timer.Stop()
			return
		case <-timer.C:
			m.poll(t)
		}
	}
}

func (m *Manager) poll(t *task) {
	if t.ctx.Err() != nil {
		return
	}
	t.mu.Lock()
	t.lastActiveAt = nowRFC3339()
	t.mu.Unlock()
	var err error
	if t.platform == "wzj" {
		err = m.pollWzj(t)
	} else {
		err = m.pollDfy(t)
	}
	if err == nil || t.ctx.Err() != nil {
		return
	}
	if errors.Is(err, ErrMountAuth) {
		m.loginExpired(t, err.Error())
		return
	}
	if errors.Is(err, ErrMountUpstream) {
		m.setState(t, "error", err.Error(), true)
		return
	}
	m.setState(t, "error", "轮询异常，稍后重试", true)
	m.logger.Warn("mount_poll_failed", "platform", t.platform)
}

func (m *Manager) pollWzj(t *task) error {
	if t.wzjConfig == nil {
		return errors.New("微助教配置缺失")
	}
	cfg := *t.wzjConfig
	signs, err := m.wzj.FetchActiveSigns(t.ctx, cfg)
	if err != nil {
		return err
	}
	if t.ctx.Err() != nil {
		return nil
	}
	hasUnseen := false
	hasQR := false
	for _, sign := range signs {
		if t.ctx.Err() != nil {
			return nil
		}
		key := strconv.FormatInt(sign.CourseID, 10) + ":" + strconv.FormatInt(sign.SignID, 10)
		courseName := strings.TrimSpace(sign.CourseName)
		if courseName == "" {
			courseName = "未命名课程"
		}
		if sign.IsQR {
			hasQR = true
			t.mu.Lock()
			t.seen[key] = true
			t.mu.Unlock()
			m.setState(t, "error", "微助教二维码签到暂不支持云端挂载，请回 App 扫码签到", true)
			continue
		}
		t.mu.Lock()
		isSeen := t.seen[key]
		lastAttempt := t.attempts[key]
		t.mu.Unlock()
		if isSeen {
			continue
		}
		hasUnseen = true
		now := store.NowMillis()
		if now-lastAttempt < retryCooldown.Milliseconds() {
			continue
		}
		t.mu.Lock()
		t.attempts[key] = now
		t.mu.Unlock()
		if sign.IsGPS && !isValidWzjCoordinate(cfg.Latitude, cfg.Longitude) {
			m.setState(t, "error", "GPS签到需要有效坐标，已跳过："+courseName, true)
			continue
		}
		m.setState(t, "signing", "正在提交签到", true)
		if err := m.waitDelay(t); err != nil {
			return err
		}
		result, signErr := m.wzj.SignIn(t.ctx, cfg, sign)
		if signErr != nil {
			return signErr
		}
		if result.IsSuccess {
			t.mu.Lock()
			t.seen[key] = true
			t.signCount++
			t.lastSignAt = nowRFC3339()
			t.lastSuccessAt = store.NowMillis()
			t.mu.Unlock()
			message := "签到成功"
			if result.SignRank > 0 {
				message = "签到成功，排名第 " + strconv.FormatInt(result.SignRank, 10)
			}
			m.setState(t, "success", message, true)
		} else {
			m.setState(t, "error", "签到失败："+result.Message, true)
		}
	}
	t.mu.Lock()
	t.hasQRUnsupported = hasQR
	t.mu.Unlock()
	if !hasUnseen && !hasQR {
		m.maybeListening(t)
	}
	return nil
}

func (m *Manager) pollDfy(t *task) error {
	t.mu.Lock()
	if t.dfyConfig == nil {
		t.mu.Unlock()
		return errors.New("对分易配置缺失")
	}
	cfg := *t.dfyConfig
	rateLimitedUntil := t.dfyRateLimitedUntil
	t.mu.Unlock()
	if store.NowMillis() < rateLimitedUntil {
		return nil
	}
	onSession := func(session DfyAppSession) {
		m.updateDfySession(t, session)
	}
	isAppMode := cfg.AccessToken != "" && cfg.CourseID != ""
	status, err := m.fetchDfyStatus(t, cfg, isAppMode, onSession)
	if err != nil {
		if errors.Is(err, errDfyAppRateLimited) {
			m.markDfyRateLimited(t)
			return nil
		}
		return err
	}
	if t.ctx.Err() != nil {
		return nil
	}
	if !status.IsActive {
		t.mu.Lock()
		shouldReset := len(t.seen) > 0 && t.lastSuccessAt > 0 && store.NowMillis()-t.lastSuccessAt >= retryCooldown.Milliseconds()
		if shouldReset {
			t.seen = map[string]bool{}
			t.attempts = map[string]int64{}
		}
		t.mu.Unlock()
		m.maybeListening(t)
		return nil
	}
	key := dfySignKey(status)
	if status.IsAttended {
		t.mu.Lock()
		t.seen[key] = true
		t.mu.Unlock()
		m.maybeListening(t)
		return nil
	}
	if status.CreateAt != "" {
		if createdAt, ok := parseDfyAppTime(status.CreateAt); ok &&
			time.Since(createdAt) > 30*time.Minute {
			t.mu.Lock()
			t.seen[key] = true
			t.mu.Unlock()
			m.setState(t, "listening", "签到活动已过期，已忽略", true)
			return nil
		}
	}
	t.mu.Lock()
	isSeen := t.seen[key]
	lastAttempt := t.attempts[key]
	t.mu.Unlock()
	if isSeen {
		m.maybeListening(t)
		return nil
	}
	now := store.NowMillis()
	if now-lastAttempt < retryCooldown.Milliseconds() {
		return nil
	}
	t.mu.Lock()
	t.attempts[key] = now
	t.mu.Unlock()
	if err := m.waitDelay(t); err != nil {
		return err
	}
	m.setState(t, "signing", "正在提交签到", true)
	result, signErr := m.submitDfySign(t, cfg, status, isAppMode, onSession)
	if signErr != nil {
		if errors.Is(signErr, errDfyAppRateLimited) {
			m.markDfyRateLimited(t)
			return nil
		}
		return signErr
	}
	if result.IsSuccess {
		t.mu.Lock()
		t.seen[key] = true
		t.signCount++
		t.lastSignAt = nowRFC3339()
		t.lastSuccessAt = store.NowMillis()
		t.mu.Unlock()
		message := result.Message
		if message == "" {
			message = "签到成功"
		}
		m.setState(t, "success", message, true)
	} else {
		m.setState(t, "error", "签到失败："+result.Message, true)
	}
	return nil
}

func (m *Manager) fetchDfyStatus(t *task, cfg dfyConfig, isAppMode bool, onSession func(DfyAppSession)) (dfyStatus, error) {
	if isAppMode {
		status, err := m.dfyApp.FetchStatus(t.ctx, cfg, onSession)
		if err == nil {
			return status, nil
		}
		if ctxErr := t.ctx.Err(); ctxErr != nil {
			return dfyStatus{}, ctxErr
		}
		if errors.Is(err, errDfyAppUnavailable) && len(cfg.Cookies) > 0 {
			return m.dfy.FetchStatus(t.ctx, cfg)
		}
		return dfyStatus{}, err
	}
	return m.dfy.FetchStatus(t.ctx, cfg)
}

func (m *Manager) submitDfySign(t *task, cfg dfyConfig, status dfyStatus, isAppMode bool, onSession func(DfyAppSession)) (dfySignResult, error) {
	if !isAppMode || cfg.AccessToken == "" {
		return m.dfy.Sign(t.ctx, cfg, status)
	}
	result, err := m.dfyApp.Sign(t.ctx, cfg, status, onSession)
	if err == nil {
		return result, nil
	}
	if ctxErr := t.ctx.Err(); ctxErr != nil {
		return dfySignResult{}, ctxErr
	}
	if errors.Is(err, errDfyAppUnavailable) && len(cfg.Cookies) > 0 {
		return m.dfy.Sign(t.ctx, cfg, status)
	}
	return dfySignResult{}, err
}

func (m *Manager) updateDfySession(t *task, session DfyAppSession) {
	t.mu.Lock()
	if t.dfyConfig != nil {
		t.dfyConfig.AccessToken = session.AccessToken
		t.dfyConfig.RefreshToken = session.RefreshToken
		t.dfyConfig.AccessExpiresAt = session.AccessExpiresAt
		t.dfyConfig.RefreshExpiresAt = session.RefreshExpiresAt
		if session.UserTypeID != "" {
			t.dfyConfig.UserTypeID = session.UserTypeID
		}
	}
	t.mu.Unlock()
	m.persist(t)
}

func (m *Manager) markDfyRateLimited(t *task) {
	t.mu.Lock()
	t.dfyRateLimitedUntil = store.NowMillis() + 15_000
	t.mu.Unlock()
	m.setState(t, "listening", "请求过于频繁，静默 15 秒", true)
}

func (m *Manager) waitDelay(t *task) error {
	seconds := 10
	if t.wzjConfig != nil {
		seconds = t.wzjConfig.DelaySeconds
	}
	if t.dfyConfig != nil {
		seconds = t.dfyConfig.DelaySeconds
	}
	for remaining := seconds; remaining > 0; remaining-- {
		if t.ctx.Err() != nil {
			return nil
		}
		m.setState(t, "waiting", "检测到签到，剩余 "+strconv.Itoa(remaining)+" 秒", remaining == seconds)
		select {
		case <-t.ctx.Done():
			return nil
		case <-time.After(time.Second):
		}
	}
	return nil
}

func isValidWzjCoordinate(latitude, longitude float64) bool {
	if math.IsNaN(latitude) || math.IsNaN(longitude) {
		return false
	}
	return latitude >= -90 && latitude <= 90 &&
		longitude >= -180 && longitude <= 180 &&
		!(latitude == 0 && longitude == 0)
}

func (m *Manager) setState(t *task, state, message string, persist bool) {
	t.mu.Lock()
	if t.isStopped {
		t.mu.Unlock()
		return
	}
	if len(message) > 200 {
		message = message[:200]
	}
	changed := t.state != state || t.message != message
	t.state = state
	t.message = message
	t.mu.Unlock()
	if persist && changed {
		m.persist(t)
	}
}

func (m *Manager) maybeListening(t *task) {
	t.mu.Lock()
	if t.isStopped || t.state == "login_expired" || t.hasQRUnsupported {
		t.mu.Unlock()
		return
	}
	if t.state == "success" && store.NowMillis()-t.lastSuccessAt < successHold.Milliseconds() {
		t.mu.Unlock()
		return
	}
	changed := t.state != "listening"
	t.state = "listening"
	t.message = "挂载已开启，正在轮询签到"
	t.mu.Unlock()
	if changed {
		m.persist(t)
	}
}

func (m *Manager) loginExpired(t *task, message string) {
	t.mu.Lock()
	if t.state == "login_expired" {
		t.mu.Unlock()
		return
	}
	t.isStopped = true
	t.running = false
	t.state = "login_expired"
	if message == "" {
		message = "登录状态已失效"
	}
	if len(message) > 200 {
		message = message[:200]
	}
	t.message = message
	t.mu.Unlock()
	t.cancel()
	m.persist(t)
	m.logger.Warn("mount_login_expired", "platform", t.platform)
}

func (m *Manager) remove(t *task, deleteRow bool) {
	t.mu.Lock()
	wasStopped := t.isStopped
	t.isStopped = true
	t.running = false
	t.mu.Unlock()
	if !wasStopped && t.cancel != nil {
		t.cancel()
	}
	m.mu.Lock()
	key := m.key(t.platform, t.accountID)
	if m.tasks[key] == t {
		delete(m.tasks, key)
	}
	m.mu.Unlock()
	if deleteRow {
		if _, err := m.store.ExecContext(context.Background(),
			`DELETE FROM mount_tasks WHERE platform = ? AND account_id = ?`,
			t.platform, t.accountID); err != nil {
			m.logger.Warn("mount_delete_failed", "platform", t.platform)
		}
	}
}

func (m *Manager) persist(t *task) error {
	m.mu.Lock()
	defer m.mu.Unlock()
	if m.tasks[m.key(t.platform, t.accountID)] != t {
		return nil
	}
	t.mu.Lock()
	payload := mountPayload{}
	if t.wzjConfig != nil {
		cfg := *t.wzjConfig
		payload.WZJ = &cfg
	}
	if t.dfyConfig != nil {
		cfg := *t.dfyConfig
		payload.DFY = &cfg
	}
	status := t.state
	if status == "" {
		status = "listening"
	}
	t.mu.Unlock()
	data, err := json.Marshal(payload)
	if err != nil {
		return err
	}
	sealed, err := m.box.Seal(data, m.aad(t.platform, t.accountID))
	if err != nil {
		return err
	}
	now := store.NowMillis()
	_, err = m.store.ExecContext(context.Background(),
		`INSERT INTO mount_tasks (platform, account_id, status, encrypted_payload, created_at, updated_at)
		 VALUES (?, ?, ?, ?, ?, ?)
		 ON CONFLICT(platform, account_id) DO UPDATE SET
		     status = excluded.status, encrypted_payload = excluded.encrypted_payload, updated_at = excluded.updated_at`,
		t.platform, t.accountID, status, string(sealed), now, now)
	if err != nil {
		m.logger.Warn("mount_persist_failed", "platform", t.platform)
	}
	return err
}

func (m *Manager) aad(platform, accountID string) string {
	return "mount_task:" + platform + ":" + accountID
}

func (m *Manager) key(platform, accountID string) string {
	return platform + ":" + accountID
}

func (t *task) snapshot() Status {
	t.mu.Lock()
	defer t.mu.Unlock()
	latitude := 0.0
	longitude := 0.0
	if t.wzjConfig != nil {
		latitude = t.wzjConfig.Latitude
		longitude = t.wzjConfig.Longitude
	}
	dfyAccessToken := ""
	dfyRefreshToken := ""
	var dfyAccessExpiresAt int64
	var dfyRefreshExpiresAt int64
	if t.dfyConfig != nil {
		dfyAccessToken = t.dfyConfig.AccessToken
		dfyRefreshToken = t.dfyConfig.RefreshToken
		dfyAccessExpiresAt = t.dfyConfig.AccessExpiresAt
		dfyRefreshExpiresAt = t.dfyConfig.RefreshExpiresAt
	}
	return Status{
		Running:             t.running && !t.isStopped,
		State:               t.state,
		Message:             t.message,
		SignCount:           t.signCount,
		LastSignAt:          t.lastSignAt,
		LastActiveAt:        t.lastActiveAt,
		Latitude:            latitude,
		Longitude:           longitude,
		DFYAccessToken:      dfyAccessToken,
		DFYRefreshToken:     dfyRefreshToken,
		DFYAccessExpiresAt:  dfyAccessExpiresAt,
		DFYRefreshExpiresAt: dfyRefreshExpiresAt,
	}
}

func nowRFC3339() string {
	return time.Now().UTC().Format("2006-01-02T15:04:05Z")
}

func dfySignKey(status dfyStatus) string {
	if status.CheckID != "" {
		return "id:" + status.CheckID
	}
	latitude := ""
	longitude := ""
	if status.Latitude != nil {
		latitude = floatKey(*status.Latitude)
	}
	if status.Longitude != nil {
		longitude = floatKey(*status.Longitude)
	}
	return status.CheckType + ":" + status.CheckCode + ":" + status.QRState + ":" + latitude + ":" + longitude
}

func floatKey(value float64) string {
	return strconv.FormatFloat(value, 'f', -1, 64)
}
