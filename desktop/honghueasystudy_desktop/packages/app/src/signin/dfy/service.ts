import crypto from 'crypto';
import { BrowserWindow, Notification } from 'electron';
import { store } from '../../store';
import { Logger } from '../../logger';
import type { SigninLog } from '../core/types';
import type { CloudMountStatus } from '../cloud-mount';
import {
	DuifenyiAppApi,
	DuifenyiLoginExpiredError,
	extractDfyQrState,
	isDfyAppUnavailableError,
	isDfyLoginExpiredError,
	isDfyRateLimitedError
} from './app-api';
import {
	DuifenyiCookieJar,
	webCheckSignStatus,
	webGetCourses,
	webGetProfile,
	webLogin,
	webSignWithCode,
	webSignWithLocation,
	webSignWithQr
} from './web';
import { DuifenyiMonitor } from './monitor';
import {
	DFY_STATE_ERROR,
	DFY_STATE_LISTENING,
	DFY_STATE_LOGIN_EXPIRED,
	DFY_STATE_STOPPED,
	DFY_STATE_WAITING,
	emptyDfyMonitorStatus,
	emptyDfySignStatus,
	type DuifenyiAccountView,
	type DuifenyiAppLoginResult,
	type DuifenyiAppSession,
	type DuifenyiCourse,
	type DuifenyiMonitorStatus,
	type DuifenyiProfile,
	type DuifenyiSignResult,
	type DuifenyiSignStatus,
	type StoredDfyAccount
} from './types';

const logger = Logger('signin-dfy');
const MAX_LOGS = 500;
const MAX_DELAY_SECONDS = 120;

interface DfyStoreState {
	accounts: StoredDfyAccount[];
	logs: SigninLog[];
}

const monitors = new Map<string, DuifenyiMonitor>();
const monitorStatuses = new Map<string, DuifenyiMonitorStatus>();
const lastMonitorStatuses = new Map<string, DuifenyiMonitorStatus>();
const appApis = new Map<string, DuifenyiAppApi>();

function toFiniteNumber(value: unknown, fallback: number): number {
	const num = typeof value === 'number' ? value : Number(value);
	return Number.isFinite(num) ? num : fallback;
}

function normalizeDelay(value: unknown): number {
	const num = toFiniteNumber(value, 0);
	return Math.max(0, Math.min(MAX_DELAY_SECONDS, Math.trunc(num)));
}

function errorMessage(error: unknown): string {
	if (error instanceof Error) return error.message || error.name;
	if (typeof error === 'string') return error;
	if (error && typeof (error as { message?: unknown }).message === 'string') {
		return (error as { message: string }).message;
	}
	return '';
}

function normalizeStoredAccount(raw: any): StoredDfyAccount {
	const rawCookies = Array.isArray(raw?.cookies) ? raw.cookies : [];
	const cookies = rawCookies
		.filter((item: any) => item && typeof item === 'object' && item.name)
		.map((item: any) => ({
			host: String(item.host || ''),
			name: String(item.name || ''),
			value: String(item.value ?? '')
		}));
	const rawCourses = Array.isArray(raw?.courses) ? raw.courses : [];
	const courses: DuifenyiCourse[] = rawCourses
		.filter((item: any) => item && typeof item === 'object')
		.map((item: any) => ({
			termId: String(item.termId || ''),
			termName: String(item.termName || ''),
			courseId: String(item.courseId || ''),
			courseName: String(item.courseName || ''),
			classId: String(item.classId || ''),
			className: String(item.className || '')
		}))
		.filter((item: DuifenyiCourse) => item.courseId);
	const authMode = raw?.authMode === 'app' || raw?.authMode === 'web' ? raw.authMode : '';
	return {
		uid: String(raw?.uid || ''),
		name: String(raw?.name || ''),
		studentNumber: String(raw?.studentNumber || ''),
		collegeName: String(raw?.collegeName || ''),
		loginName: String(raw?.loginName || ''),
		authMode,
		accessToken: String(raw?.accessToken || ''),
		refreshToken: String(raw?.refreshToken || ''),
		accessExpiresAt: toFiniteNumber(raw?.accessExpiresAt, 0),
		refreshExpiresAt: toFiniteNumber(raw?.refreshExpiresAt, 0),
		cookies,
		userTypeId: String(raw?.userTypeId || ''),
		courses,
		selectedCourseId: String(raw?.selectedCourseId || ''),
		selectedClassId: String(raw?.selectedClassId || ''),
		delaySeconds: normalizeDelay(raw?.delaySeconds),
		isLoggedIn: !!raw?.isLoggedIn,
		createTime: toFiniteNumber(raw?.createTime, 0),
		lastSignTime: toFiniteNumber(raw?.lastSignTime, 0),
		lastResult: String(raw?.lastResult || '')
	};
}

function getState(): DfyStoreState {
	const stored = (store.store as unknown as Record<string, unknown>).signinDfy;
	if (!stored || typeof stored !== 'object') {
		const empty: DfyStoreState = { accounts: [], logs: [] };
		persist(empty);
		return empty;
	}
	const state = stored as Partial<DfyStoreState>;
	if (!Array.isArray(state.accounts)) state.accounts = [];
	else state.accounts = state.accounts.map((item) => normalizeStoredAccount(item));
	if (!Array.isArray(state.logs)) state.logs = [];
	return state as DfyStoreState;
}

function persist(state: DfyStoreState): void {
	(store as unknown as { set: (key: string, value: unknown) => void }).set('signinDfy', state);
}

function notifyRenderers(channel: string, payload?: unknown): void {
	for (const win of BrowserWindow.getAllWindows()) {
		if (!win || win.isDestroyed()) continue;
		if (win.webContents.isDestroyed()) continue;
		win.webContents.send(channel, payload);
	}
}

function notify(title: string, body: string): void {
	try {
		if (!Notification.isSupported()) return;
		new Notification({ title, body }).show();
	} catch {
		/* empty */
	}
}

function addLog(accountId: string, level: SigninLog['level'], message: string): void {
	const state = getState();
	state.logs.push({
		id: crypto.randomBytes(8).toString('hex'),
		accountId,
		time: Date.now(),
		level,
		message
	});
	if (state.logs.length > MAX_LOGS) {
		state.logs = state.logs.slice(state.logs.length - MAX_LOGS);
	}
	persist(state);
	logger.info(`[${accountId}] [${level}] ${message}`);
	notifyRenderers('signin:dfy-changed');
}

function findAccount(uid: string): StoredDfyAccount | undefined {
	return getState().accounts.find((item) => item.uid === uid);
}

function requireAccount(uid: string): StoredDfyAccount {
	const account = findAccount(uid);
	if (!account) throw new Error('账号不存在');
	return account;
}

function authModeOf(account: StoredDfyAccount): 'app' | 'web' {
	const isTokenPresent = !!account.accessToken && !!account.refreshToken;
	if (account.authMode === 'web') return 'web';
	if (account.authMode === 'app' && isTokenPresent) return 'app';
	if (!account.authMode && isTokenPresent) return 'app';
	return 'web';
}

function isFallbackCandidate(error: unknown): boolean {
	if (isDfyAppUnavailableError(error)) return true;
	if (isDfyLoginExpiredError(error)) return true;
	const message = errorMessage(error);
	return ['禁止访问', 'HTTP 403', 'HTTP 404', 'HTTP 405', '非 JSON', 'App 接口'].some((marker) =>
		message.includes(marker)
	);
}

function updateStoredSession(uid: string, session: DuifenyiAppSession): void {
	const state = getState();
	const account = state.accounts.find((item) => item.uid === uid);
	if (!account) return;
	let isViewChanged = false;
	account.accessToken = session.accessToken;
	account.refreshToken = session.refreshToken;
	account.accessExpiresAt = session.accessExpiresAt;
	account.refreshExpiresAt = session.refreshExpiresAt;
	if (session.userName && session.userName !== account.name) {
		account.name = session.userName;
		isViewChanged = true;
	}
	if (session.loginName && session.loginName !== account.loginName) {
		account.loginName = session.loginName;
		isViewChanged = true;
	}
	if (session.userTypeId && session.userTypeId !== account.userTypeId) {
		account.userTypeId = session.userTypeId;
		isViewChanged = true;
	}
	persist(state);
	if (isViewChanged) notifyRenderers('signin:dfy-changed');
}

function getAppApi(account: StoredDfyAccount): DuifenyiAppApi {
	const uid = account.uid;
	const existing = appApis.get(uid);
	if (existing) {
		const session = existing.currentSession();
		if (
			session.accessToken === account.accessToken &&
			session.refreshToken === account.refreshToken &&
			session.userId === account.uid
		) {
			return existing;
		}
	}
	const api = new DuifenyiAppApi(
		{
			accessToken: account.accessToken,
			refreshToken: account.refreshToken,
			accessExpiresAt: account.accessExpiresAt,
			refreshExpiresAt: account.refreshExpiresAt,
			userId: account.uid,
			loginName: account.loginName,
			userName: account.name,
			userTypeId: account.userTypeId
		},
		(updated) => updateStoredSession(uid, updated)
	);
	appApis.set(uid, api);
	return api;
}

async function withAppApi<T>(
	uid: string,
	handler: (api: DuifenyiAppApi) => Promise<T>
): Promise<T> {
	const account = requireAccount(uid);
	if (!account.accessToken || !account.refreshToken) {
		throw new DuifenyiLoginExpiredError();
	}
	return handler(getAppApi(account));
}

async function withWeb<T>(
	uid: string,
	handler: (jar: DuifenyiCookieJar, account: StoredDfyAccount) => Promise<T>
): Promise<T> {
	const account = requireAccount(uid);
	const jar = new DuifenyiCookieJar(account.cookies);
	const result = await handler(jar, account);
	const snapshot = jar.snapshot();
	if (JSON.stringify(snapshot) !== JSON.stringify(account.cookies)) {
		const state = getState();
		const stored = state.accounts.find((item) => item.uid === uid);
		if (stored) {
			stored.cookies = snapshot;
			persist(state);
		}
	}
	return result;
}

function updateAuthMode(uid: string, authMode: 'app' | 'web'): void {
	const state = getState();
	const account = state.accounts.find((item) => item.uid === uid);
	if (!account) return;
	account.authMode = authMode;
	persist(state);
	notifyRenderers('signin:dfy-changed');
}

async function withAppOrFallback<T>(
	uid: string,
	appHandler: (api: DuifenyiAppApi) => Promise<T>,
	webHandler: (jar: DuifenyiCookieJar, account: StoredDfyAccount) => Promise<T>
): Promise<T> {
	const account = requireAccount(uid);
	if (!account.isLoggedIn) throw new DuifenyiLoginExpiredError();
	if (authModeOf(account) === 'web') return withWeb(uid, webHandler);
	try {
		return await withAppApi(uid, appHandler);
	} catch (error) {
		if (isFallbackCandidate(error) && account.cookies.length > 0) {
			updateAuthMode(uid, 'web');
			addLog(uid, 'info', '对分易 App 接口不可用，已切换为网页模式');
			return withWeb(uid, webHandler);
		}
		throw error;
	}
}

function markLoginExpired(uid: string): void {
	const state = getState();
	const account = state.accounts.find((item) => item.uid === uid);
	if (!account || !account.isLoggedIn) return;
	account.isLoggedIn = false;
	persist(state);
	addLog(uid, 'warn', '对分易登录已失效，请重新登录');
}

async function runDfyOperation<T>(uid: string, handler: () => Promise<T>): Promise<T> {
	try {
		return await handler();
	} catch (error) {
		if (isDfyLoginExpiredError(error)) markLoginExpired(uid);
		throw error;
	}
}

function stopMonitorSilently(uid: string): void {
	const monitor = monitors.get(uid);
	if (monitor) {
		monitor.close();
		monitors.delete(uid);
	}
}

function stopAllMonitorsSilently(): void {
	for (const monitor of monitors.values()) monitor.close();
	monitors.clear();
	monitorStatuses.clear();
	lastMonitorStatuses.clear();
}

export function getMonitorStatus(uid: string): DuifenyiMonitorStatus {
	const monitor = monitors.get(uid);
	if (monitor) {
		const status = monitor.getStatus();
		monitorStatuses.set(uid, { ...status });
		return status;
	}
	const cached = monitorStatuses.get(uid);
	if (cached) return { ...cached };
	return emptyDfyMonitorStatus();
}

function toView(account: StoredDfyAccount): DuifenyiAccountView {
	return {
		uid: account.uid,
		name: account.name || '',
		studentNumber: account.studentNumber || '',
		collegeName: account.collegeName || '',
		loginName: account.loginName || '',
		authMode: account.authMode || '',
		userTypeId: account.userTypeId || '',
		isLoggedIn: !!account.isLoggedIn,
		courses: account.courses.map((item) => ({ ...item })),
		selectedCourseId: account.selectedCourseId || '',
		selectedClassId: account.selectedClassId || '',
		delaySeconds: normalizeDelay(account.delaySeconds),
		monitor: getMonitorStatus(account.uid),
		createTime: toFiniteNumber(account.createTime, 0),
		lastSignTime: toFiniteNumber(account.lastSignTime, 0),
		lastResult: account.lastResult || ''
	};
}

export function listAccounts(): DuifenyiAccountView[] {
	return getState().accounts.map(toView);
}

export async function login(username: string, password: string): Promise<DuifenyiAccountView> {
	const loginName = String(username || '').trim();
	if (!loginName) throw new Error('请输入对分易账号');
	if (!password) throw new Error('请输入对分易密码');
	let appResult: DuifenyiAppLoginResult | null = null;
	let appError: unknown = null;
	try {
		appResult = await DuifenyiAppApi.login(loginName, password);
	} catch (error) {
		appError = error;
	}
	let webSession: Awaited<ReturnType<typeof webLogin>> | null = null;
	let webError: unknown = null;
	if (appResult) {
		try {
			webSession = await webLogin(loginName, password);
		} catch {
			webSession = null;
		}
	} else {
		try {
			webSession = await webLogin(loginName, password);
		} catch (error) {
			webError = error;
		}
	}
	if (!appResult && !webSession) {
		const appMessage = errorMessage(appError) || '未知错误';
		const webMessage = errorMessage(webError) || '未知错误';
		throw new Error(`对分易登录失败：${appMessage}；网页登录失败：${webMessage}`);
	}
	let latestSession: DuifenyiAppSession | null = appResult ? { ...appResult.session } : null;
	let appCourses: DuifenyiCourse[] | null = null;
	if (appResult) {
		const api = new DuifenyiAppApi(appResult.session, (updated) => {
			latestSession = { ...updated };
		});
		try {
			appCourses = await api.fetchCourses();
		} catch {
			appCourses = null;
		}
		latestSession = api.currentSession();
	}
	const session = latestSession;
	const courses =
		appCourses && appCourses.length ? appCourses : webSession ? webSession.courses : [];
	const uid =
		(session && session.userId) ||
		(appResult && appResult.profile.uid) ||
		(webSession && webSession.profile.uid) ||
		'';
	if (!uid) throw new DuifenyiLoginExpiredError();
	const name =
		(session && session.userName) ||
		(appResult && appResult.profile.name) ||
		(webSession && webSession.profile.name) ||
		'';
	const accountLoginName =
		(session && session.loginName) ||
		(appResult && appResult.profile.loginName) ||
		(webSession && webSession.profile.loginName) ||
		loginName;
	const normalizedSession = session ? { ...session, userId: uid } : null;
	const account: StoredDfyAccount = {
		uid,
		name,
		studentNumber: (webSession && webSession.profile.studentNumber) || '',
		collegeName: (webSession && webSession.profile.collegeName) || '',
		loginName: accountLoginName,
		authMode: appResult ? 'app' : 'web',
		accessToken: (normalizedSession && normalizedSession.accessToken) || '',
		refreshToken: (normalizedSession && normalizedSession.refreshToken) || '',
		accessExpiresAt: (normalizedSession && normalizedSession.accessExpiresAt) || 0,
		refreshExpiresAt: (normalizedSession && normalizedSession.refreshExpiresAt) || 0,
		cookies: (webSession && webSession.cookies) || [],
		userTypeId: (normalizedSession && normalizedSession.userTypeId) || '',
		courses,
		selectedCourseId: courses[0] ? courses[0].courseId : '',
		selectedClassId: courses[0] ? courses[0].classId : '',
		delaySeconds: 0,
		isLoggedIn: true,
		createTime: Date.now(),
		lastSignTime: 0,
		lastResult: ''
	};
	stopAllMonitorsSilently();
	appApis.clear();
	const state = getState();
	state.accounts = [account];
	persist(state);
	addLog(
		uid,
		'success',
		`登录成功（${account.authMode === 'app' ? 'App 模式' : '网页模式'}）`
	);
	notifyRenderers('signin:dfy-changed');
	return toView(account);
}

export function logout(uid = ''): DuifenyiAccountView[] {
	const target = String(uid || '').trim();
	const state = getState();
	const targets = target
		? state.accounts.filter((item) => item.uid === target)
		: state.accounts.slice();
	for (const account of targets) {
		stopMonitorSilently(account.uid);
		monitorStatuses.delete(account.uid);
		lastMonitorStatuses.delete(account.uid);
		appApis.delete(account.uid);
	}
	state.accounts = target
		? state.accounts.filter((item) => item.uid !== target)
		: [];
	state.logs = target
		? state.logs.filter((item) => item.accountId !== target)
		: [];
	if (!target) {
		monitorStatuses.clear();
		lastMonitorStatuses.clear();
		appApis.clear();
	}
	persist(state);
	notifyRenderers('signin:dfy-changed');
	return listAccounts();
}

async function fetchCoursesForAccount(uid: string): Promise<DuifenyiCourse[]> {
	return runDfyOperation(uid, () =>
		withAppOrFallback(
			uid,
			(api) => api.fetchCourses(),
			(jar) => webGetCourses(jar)
		)
	);
}

export async function refreshCourses(uid: string): Promise<DuifenyiAccountView> {
	const courses = await fetchCoursesForAccount(uid);
	const state = getState();
	const account = state.accounts.find((item) => item.uid === uid);
	if (!account) throw new Error('账号不存在');
	account.courses = courses;
	const isSelectedValid = courses.some(
		(item) =>
			item.courseId === account.selectedCourseId &&
			item.classId === account.selectedClassId
	);
	if (!isSelectedValid) {
		const first = courses[0];
		account.selectedCourseId = first ? first.courseId : '';
		account.selectedClassId = first ? first.classId : '';
	}
	persist(state);
	addLog(uid, 'info', `课程列表已刷新（${courses.length} 门）`);
	notifyRenderers('signin:dfy-changed');
	return toView(account);
}

export function selectCourse(
	uid: string,
	courseId: string,
	classId: string,
	delaySeconds?: number
): DuifenyiAccountView {
	const state = getState();
	const account = state.accounts.find((item) => item.uid === uid);
	if (!account) throw new Error('账号不存在');
	const targetCourseId = String(courseId || '').trim();
	const targetClassId = String(classId || '').trim();
	const course =
		account.courses.find(
			(item) => item.courseId === targetCourseId && item.classId === targetClassId
		) || account.courses.find((item) => item.courseId === targetCourseId);
	if (!course) throw new Error('课程不存在，请刷新课程列表');
	if (monitors.has(uid)) stopMonitor(uid);
	account.selectedCourseId = course.courseId;
	account.selectedClassId = course.classId;
	if (delaySeconds !== undefined) {
		const num = Number(delaySeconds);
		if (!Number.isFinite(num)) throw new Error('延迟时间格式错误');
		account.delaySeconds = normalizeDelay(num);
	}
	persist(state);
	notifyRenderers('signin:dfy-changed');
	return toView(account);
}

export function updateDelay(uid: string, delaySeconds: number): DuifenyiAccountView {
	const state = getState();
	const account = state.accounts.find((item) => item.uid === uid);
	if (!account) throw new Error('账号不存在');
	const num = Number(delaySeconds);
	if (!Number.isFinite(num)) throw new Error('延迟时间格式错误');
	account.delaySeconds = normalizeDelay(num);
	persist(state);
	notifyRenderers('signin:dfy-changed');
	return toView(account);
}

async function getProfileForMonitor(uid: string): Promise<DuifenyiProfile> {
	return runDfyOperation(uid, () =>
		withAppOrFallback(
			uid,
			async (api) => {
				const profile = await api.validateSession();
				const account = findAccount(uid);
				return {
					uid: profile.uid || (account ? account.uid : ''),
					name: profile.name || (account ? account.name : ''),
					studentNumber: account ? account.studentNumber : '',
					collegeName: account ? account.collegeName : '',
					loginName: profile.loginName || (account ? account.loginName : '')
				};
			},
			async (jar) => {
				const profile = await webGetProfile(jar);
				const account = requireAccount(uid);
				return {
					uid: profile.uid || account.uid,
					name: profile.name || account.name,
					studentNumber: profile.studentNumber || account.studentNumber,
					collegeName: profile.collegeName || account.collegeName,
					loginName: profile.loginName || account.loginName
				};
			}
		)
	);
}

async function fillRoomCoordinates(
	api: DuifenyiAppApi,
	status: DuifenyiSignStatus
): Promise<void> {
	if (!status.isActive) return;
	if (String(status.checkType || '').trim() !== '3') return;
	if (!status.roomId) return;
	if (status.longitude !== undefined && status.latitude !== undefined) return;
	try {
		const coords = await api.fetchRoomCoordinates(status.roomId);
		if (coords) {
			status.longitude = coords[0];
			status.latitude = coords[1];
		}
	} catch (error) {
		if (isDfyLoginExpiredError(error) || isDfyRateLimitedError(error)) throw error;
	}
}

async function fetchSignStatus(
	uid: string,
	courseId: string,
	classId: string
): Promise<DuifenyiSignStatus> {
	if (!courseId || !classId) throw new Error('请先选择课程');
	return runDfyOperation(uid, () =>
		withAppOrFallback(
			uid,
			async (api) => {
				const status = (await api.fetchActiveCheckIn(courseId)) || emptyDfySignStatus();
				await fillRoomCoordinates(api, status);
				return status;
			},
			(jar) => webCheckSignStatus(jar, classId)
		)
	);
}

export async function checkSignStatus(uid: string): Promise<DuifenyiSignStatus> {
	const account = requireAccount(uid);
	return fetchSignStatus(uid, account.selectedCourseId, account.selectedClassId);
}

async function performSign(
	uid: string,
	label: string,
	handler: () => Promise<DuifenyiSignResult>
): Promise<DuifenyiSignResult> {
	requireAccount(uid);
	try {
		const result = await handler();
		const state = getState();
		const stored = state.accounts.find((item) => item.uid === uid);
		if (stored) {
			stored.lastResult = result.message;
			if (result.isSuccess) stored.lastSignTime = Date.now();
			persist(state);
		}
		addLog(uid, result.isSuccess ? 'success' : 'warn', `${label}：${result.message}`);
		notify(
			`对分易${result.isSuccess ? '签到成功' : '签到失败'} - ${label}`,
			result.message
		);
		return result;
	} catch (error) {
		if (isDfyLoginExpiredError(error)) markLoginExpired(uid);
		addLog(uid, 'error', `${label}：${errorMessage(error) || '签到失败'}`);
		throw error;
	}
}

export function signWithCode(uid: string, code: string): Promise<DuifenyiSignResult> {
	const trimmed = String(code || '').trim();
	if (!trimmed) return Promise.reject(new Error('请输入签到码'));
	return performSign(uid, '签到码签到', () =>
		withAppOrFallback(
			uid,
			(api) => api.signWithCode(trimmed),
			(jar, account) => webSignWithCode(jar, account.uid, trimmed)
		)
	);
}

export function signWithQr(uid: string, content: string): Promise<DuifenyiSignResult> {
	const state = extractDfyQrState(content);
	if (!state) return Promise.reject(new Error('请输入二维码内容'));
	return performSign(uid, '二维码签到', () =>
		withAppOrFallback(
			uid,
			(api) => api.signWithQr(state),
			(jar) => webSignWithQr(jar, state)
		)
	);
}

function offsetLocation(longitude: number, latitude: number): [number, number] {
	const distance = 3 + Math.random() * 15;
	const direction = Math.random() * 2 * Math.PI;
	const north = distance * Math.sin(direction);
	const east = distance * Math.cos(direction);
	const longitudeScale = Math.max(
		Math.abs(111320 * Math.cos((latitude * Math.PI) / 180)),
		1
	);
	return [longitude + east / longitudeScale, latitude + north / 111132.92];
}

export function signWithLocation(
	uid: string,
	longitude: number,
	latitude: number
): Promise<DuifenyiSignResult> {
	const targetLongitude = Number(longitude);
	const targetLatitude = Number(latitude);
	if (
		!Number.isFinite(targetLongitude) ||
		!Number.isFinite(targetLatitude) ||
		targetLongitude < -180 ||
		targetLongitude > 180 ||
		targetLatitude < -90 ||
		targetLatitude > 90
	) {
		return Promise.reject(new Error('定位坐标无效'));
	}
	const [offsetLongitude, offsetLatitude] = offsetLocation(targetLongitude, targetLatitude);
	return performSign(uid, '定位签到', () =>
		withAppOrFallback(
			uid,
			(api) => api.signWithLocation(offsetLongitude, offsetLatitude),
			(jar, account) =>
				webSignWithLocation(jar, account.uid, targetLongitude, targetLatitude)
		)
	);
}

function handleMonitorStatus(uid: string, status: DuifenyiMonitorStatus): void {
	monitorStatuses.set(uid, { ...status });
	notifyRenderers('signin:dfy-status', { uid, status });
	const previous = lastMonitorStatuses.get(uid);
	lastMonitorStatuses.set(uid, { ...status });
	if (status.state === DFY_STATE_LOGIN_EXPIRED) {
		markLoginExpired(uid);
		return;
	}
	if (!previous) return;
	if (status.state === DFY_STATE_WAITING && previous.state !== DFY_STATE_WAITING) {
		addLog(uid, 'info', status.message || '检测到签到活动');
	}
	if (
		status.state === DFY_STATE_ERROR &&
		(previous.state !== DFY_STATE_ERROR || previous.message !== status.message)
	) {
		if (!String(status.message || '').includes('签到请求失败')) {
			addLog(uid, 'warn', status.message || '监听出错');
		}
	}
}

function createMonitor(uid: string): DuifenyiMonitor {
	return new DuifenyiMonitor({
		getProfile: () => getProfileForMonitor(uid),
		checkSignStatus: (courseId, classId) => fetchSignStatus(uid, courseId, classId),
		signWithCode: (code) => signWithCode(uid, code),
		signWithQr: (token) => signWithQr(uid, token),
		signWithLocation: (longitude, latitude) => signWithLocation(uid, longitude, latitude),
		onStatus: (status) => handleMonitorStatus(uid, status)
	});
}

export function startMonitor(uid: string, delaySeconds?: number): DuifenyiMonitorStatus {
	const account = requireAccount(uid);
	if (!account.isLoggedIn) {
		const status: DuifenyiMonitorStatus = {
			...emptyDfyMonitorStatus(),
			state: DFY_STATE_LOGIN_EXPIRED,
			message: '对分易登录已失效，请重新登录'
		};
		monitorStatuses.set(uid, status);
		notifyRenderers('signin:dfy-status', { uid, status });
		return status;
	}
	if (!account.selectedCourseId || !account.selectedClassId) {
		throw new Error('请先选择课程');
	}
	stopMonitorSilently(uid);
	const state = getState();
	const stored = state.accounts.find((item) => item.uid === uid);
	if (!stored) throw new Error('账号不存在');
	const delay =
		delaySeconds === undefined
			? normalizeDelay(stored.delaySeconds)
			: normalizeDelay(delaySeconds);
	if (delaySeconds !== undefined) {
		stored.delaySeconds = delay;
		persist(state);
	}
	const courseId = stored.selectedCourseId;
	const classId = stored.selectedClassId;
	const monitor = createMonitor(uid);
	monitors.set(uid, monitor);
	monitor.start(courseId, classId, delay);
	const status = monitor.getStatus();
	monitorStatuses.set(uid, { ...status });
	return status;
}

export function stopMonitor(uid: string): DuifenyiMonitorStatus {
	const monitor = monitors.get(uid);
	if (!monitor) return getMonitorStatus(uid);
	monitor.stop();
	const status = monitor.getStatus();
	monitor.close();
	monitors.delete(uid);
	monitorStatuses.set(uid, { ...status });
	lastMonitorStatuses.set(uid, { ...status });
	return { ...status };
}

export function getLogs(uid?: string, limit = 100): SigninLog[] {
	const logs = getState().logs;
	const filtered = uid ? logs.filter((item) => item.accountId === uid) : logs.slice();
	const safeLimit = Number.isFinite(limit) ? Math.max(0, Math.trunc(Number(limit))) : 100;
	return filtered.slice(Math.max(0, filtered.length - safeLimit));
}

export function clearLogs(uid?: string): void {
	const state = getState();
	state.logs = uid ? state.logs.filter((item) => item.accountId !== uid) : [];
	persist(state);
	notifyRenderers('signin:dfy-changed');
}

export function getMountConfig(uid: string): {
	uid: string;
	cookies: Array<{ host: string; name: string; value: string }>;
	courseId: string;
	courseName: string;
	classId: string;
	delaySeconds: number;
	accessToken: string;
	refreshToken: string;
	accessExpiresAt: number;
	refreshExpiresAt: number;
	userTypeId: string;
} | null {
	const account = findAccount(uid);
	if (!account) return null;
	const course =
		account.courses.find(
			(item) =>
				item.courseId === account.selectedCourseId &&
				item.classId === account.selectedClassId
		) || account.courses.find((item) => item.courseId === account.selectedCourseId);
	return {
		uid: account.uid,
		cookies: account.cookies.map((item) => ({ ...item })),
		courseId: account.selectedCourseId,
		courseName: course ? course.courseName : '',
		classId: account.selectedClassId,
		delaySeconds: normalizeDelay(account.delaySeconds),
		accessToken: account.accessToken || '',
		refreshToken: account.refreshToken || '',
		accessExpiresAt: toFiniteNumber(account.accessExpiresAt, 0),
		refreshExpiresAt: toFiniteNumber(account.refreshExpiresAt, 0),
		userTypeId: account.userTypeId || ''
	};
}

export function syncCloudSession(uid: string, status: CloudMountStatus): void {
	const accessToken = String(status.dfyAccessToken || '').trim();
	const refreshToken = String(status.dfyRefreshToken || '').trim();
	if (!accessToken || !refreshToken) return;
	const state = getState();
	const account = state.accounts.find((item) => item.uid === uid);
	if (!account) return;
	let isChanged = false;
	if (account.accessToken !== accessToken) {
		account.accessToken = accessToken;
		isChanged = true;
	}
	if (account.refreshToken !== refreshToken) {
		account.refreshToken = refreshToken;
		isChanged = true;
	}
	const accessExpiresAt = Number(status.dfyAccessExpiresAt);
	if (Number.isFinite(accessExpiresAt) && accessExpiresAt > 0 && account.accessExpiresAt !== accessExpiresAt) {
		account.accessExpiresAt = accessExpiresAt;
		isChanged = true;
	}
	const refreshExpiresAt = Number(status.dfyRefreshExpiresAt);
	if (Number.isFinite(refreshExpiresAt) && refreshExpiresAt > 0 && account.refreshExpiresAt !== refreshExpiresAt) {
		account.refreshExpiresAt = refreshExpiresAt;
		isChanged = true;
	}
	if (!isChanged) return;
	persist(state);
	appApis.delete(uid);
	notifyRenderers('signin:dfy-changed');
}

export function dispose(): void {
	stopAllMonitorsSilently();
	appApis.clear();
}
