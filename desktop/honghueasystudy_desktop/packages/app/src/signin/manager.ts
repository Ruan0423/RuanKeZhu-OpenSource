import crypto from 'crypto';
import { dialog, Notification } from 'electron';
import { store, getDecryptedRenderData } from '../store';
import { Logger } from '../logger';
import { decryptRenderString, encryptRenderString } from '../crypto';
import {
	AUTH_FAILED,
	NO_COURSE,
	applyUserInfo,
	ensureDeviceProfile,
	ensureIdentity,
	fetchUserInfo,
	getCourses,
	loginWithResult,
	setConfiguredFid
} from './core/user';
import { TOO_FREQUENT, getActivities, getPPTActiveInfo, getSignTypeName, traverseCourseActivity } from './core/activity';
import { performSign, performSignOut, type PerformSignOptions } from './core/sign';
import { originPreSignUrl } from './core/api';
import { runAccountsSerially, sharedSignOptions } from './core/multi';
import { checkCaptchaResult, getCaptchaImage, type CaptchaData } from './core/captcha';
import {
	buildUserAgent,
	generateUniqueId,
	randomDeviceModel,
	randomizedDeviceCode,
	setSpoofClient,
	sleep
} from './core/http';
import { downloadFaceImage, fetchStoredFaceObjectId, uploadFaceImage } from './core/face';
import type {
	ChaoxingCookies,
	Course,
	FidItem,
	SigninAccountConfig,
	SigninAccountView,
	SigninActivity,
	SigninLog,
	SigninResult
} from './core/types';
import type { SigninRecord, SigninStoreState, StoredSigninAccount } from './types';
import { getRuntime, getRuntimeSnapshot } from './runtime';

const logger = Logger('signin');
const log = Logger('signin-core');

/** 课程缓存有效期（3 分钟，避免新加课程长时间不可见） */
const COURSE_CACHE_TTL = 3 * 60 * 1000;
/** 日志上限 */
const MAX_LOGS = 500;
/** 已签到台账保留时长（7 天） */
const SIGN_RECORD_TTL = 7 * 24 * 60 * 60 * 1000;
/** 单个账号最多保留的已签到记录数 */
const MAX_SIGN_RECORDS = 100;
/** 多账号签到的间隔（毫秒） */
const MULTI_ACCOUNT_INTERVAL = 200;
/** 单个账号最多保存的人脸照片数（与 faker 一致） */
const MAX_FACE_IMAGES = 5;

const courseCache = new Map<string, { courses: Course[]; time: number }>();
/** 同一账号的检测请求合并，避免轮询与手动检测并发打爆接口 */
const checkingPromises = new Map<string, Promise<CheckResult>>();

export type CheckResult =
	| { code: 'activity'; activity: SigninActivity; typeName: string; coursesCount: number }
	| { code: 'no-activity'; message: string; coursesCount: number }
	| { code: 'too-frequent'; message: string }
	| { code: 'auth-failed'; message: string }
	| { code: 'no-course'; message: string }
	| { code: 'error'; message: string };

/** 课程 + 该课程当前有效的签到活动 */
export interface CourseActivityGroup {
	course: Course;
	activities: SigninActivity[];
	/** 单课请求失败时的原因（不影响其它课程） */
	error?: string;
}

/** 课程列表页的一次性总览 */
export interface SigninOverviewResult {
	ok: boolean;
	code?: 'auth-failed' | 'no-course' | 'too-frequent' | 'error';
	message?: string;
	courses?: Course[];
	groups?: CourseActivityGroup[];
	/** 获取失败的课程数 */
	partialFailures?: number;
}

/** 人脸照片设置视图 */
export interface SigninFaceView {
	/** 已保存到本账号的人脸照片 objectId（最多 5 张） */
	objectIds: string[];
	/** 学习通服务端已存人脸（没有时为空） */
	storedObjectId: string;
	/** 读取服务端人脸失败的原因（没有失败时为空） */
	storedError?: string;
	max: number;
	useStoredFace: boolean;
}

/** 设备指纹视图 */
export interface SigninDeviceView {
	deviceCode: string;
	uniqueId: string;
	deviceModel: string;
	packageName: string;
	ua: string;
}

/** 登录态检测结果 */
export interface SigninSessionResult {
	ok: boolean;
	message: string;
	account?: SigninAccountView;
}

export function defaultConfig(): SigninAccountConfig {
	return {
		interval: 30,
		duration: 240,
		delay: 5,
		address: { lon: '', lat: '', address: '', altitude: '0' },
		presetAddress: [],
		photoPath: '',
		photoMode: 'click',
		qrcodeEnc: '',
		signCode: '',
		gestureCode: '',
		im: true,
		// 自动签到默认关闭，避免用户误触发；手动签到始终可用
		autoSign: false,
		captchaAuto: false,
		useStoredFace: true,
		multiSign: false
	};
}

/** 客户端伪装开关的读取缓存（避免每次签到都解密整份 render 存档） */
let spoofCache = { value: false, time: 0 };

export function syncSpoofSetting(): void {
	const now = Date.now();
	if (now - spoofCache.time < 3000) {
		setSpoofClient(spoofCache.value);
		return;
	}
	try {
		const render = getDecryptedRenderData(store);
		spoofCache = { value: !!render?.setting?.signin?.spoofClient, time: now };
	} catch (e) {
		logger.warn('读取客户端伪装设置失败，沿用上次的值', e);
	}
	setSpoofClient(spoofCache.value);
}

export function getState(): SigninStoreState {
	const state = store.store.signin as SigninStoreState | undefined;
	if (!state) {
		const empty: SigninStoreState = { accounts: [], logs: [] };
		store.set('signin', empty);
		return empty;
	}
	if (!Array.isArray(state.accounts)) state.accounts = [];
	if (!Array.isArray(state.logs)) state.logs = [];
	return state;
}

function persist(state: SigninStoreState): void {
	store.set('signin', state);
}

export function getAccount(id: string): StoredSigninAccount | undefined {
	return getState().accounts.find((item) => item.id === id);
}

export function toView(account: StoredSigninAccount): SigninAccountView {
	const snapshot = getRuntimeSnapshot(account.id);
	return {
		id: account.id,
		phone: account.phone,
		name: account.name,
		cookies: account.cookies,
		createTime: account.createTime,
		lastCheckTime: account.lastCheckTime || 0,
		lastSignTime: account.lastSignTime || 0,
		lastResult: account.lastResult || '',
		config: account.config,
		monitoring: snapshot.monitoring,
		checking: snapshot.checking,
		imStatus: snapshot.imStatus
	};
}

export function listViews(): SigninAccountView[] {
	return getState().accounts.map(toView);
}

/** 账号的学校列表 */
export function listFids(id: string): FidItem[] {
	const account = getAccount(id);
	return account?.cookies.fidList || [];
}

/** 切换学校：同步 configuredFid 与 Cookie 中的 fid */
export function changeFid(id: string, fid: string): SigninAccountView | null {
	const state = getState();
	const account = state.accounts.find((item) => item.id === id);
	if (!account) return null;
	setConfiguredFid(account.cookies, fid);
	courseCache.delete(id);
	persist(state);
	addLog(id, 'info', `已切换学校单位：${fid}`);
	return toView(account);
}

export function addLog(accountId: string, level: SigninLog['level'], message: string): void {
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
	logger.info(`[${level}] ${message}`);
}

export function getLogs(accountId?: string, limit = 100): SigninLog[] {
	const logs = getState().logs;
	const filtered = accountId ? logs.filter((item) => item.accountId === accountId) : logs.slice();
	return filtered.slice(Math.max(0, filtered.length - limit));
}

export function clearLogs(accountId?: string): void {
	const state = getState();
	state.logs = accountId ? state.logs.filter((item) => item.accountId !== accountId) : [];
	persist(state);
}

/** 时分秒文案（日志与界面共用） */
export function formatSignTime(time: number): string {
	const date = new Date(time);
	const pad = (value: number) => (value < 10 ? `0${value}` : `${value}`);
	return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

function mergeSignRecords(
	existing: Record<string, SigninRecord> | undefined,
	record: SigninRecord
): Record<string, SigninRecord> {
	const source = existing && typeof existing === 'object' ? existing : {};
	const list = Object.values(source)
		.filter((item) => item && item.activeId && Date.now() - Number(item.time || 0) <= SIGN_RECORD_TTL)
		.concat(record)
		.sort((a, b) => Number(b.time || 0) - Number(a.time || 0))
		.slice(0, MAX_SIGN_RECORDS);

	const next: Record<string, SigninRecord> = {};
	for (const item of list) {
		if (!next[item.activeId]) next[item.activeId] = item;
	}
	return next;
}

/** 查询某个活动是否已经签过（过期记录视为未签到） */
export function findSignRecord(accountId: string, activeId: string): SigninRecord | null {
	if (!accountId || !activeId) return null;
	const record = getAccount(accountId)?.signRecords?.[activeId];
	if (!record) return null;
	if (Date.now() - Number(record.time || 0) > SIGN_RECORD_TTL) return null;
	return record;
}

function notify(title: string, body: string): void {
	try {
		if (!Notification.isSupported()) return;
		new Notification({ title, body }).show();
	} catch {
		/* empty */
	}
}

/**
 * 重登后沿用旧账号的设备指纹与学校选择
 *
 * 新登录的 Cookie 会带一套新生成的设备信息，直接替换会让服务端认为换了设备，
 * 也可能把用户切换过的学校重置回第一个。
 */
function inheritSigninProfile(target: ChaoxingCookies, source?: ChaoxingCookies): void {
	if (!source) return;
	const fields: Array<keyof ChaoxingCookies> = ['uniqueId', 'deviceModel', 'deviceCode', 'packageName', 'ua'];
	for (const key of fields) {
		const value = source[key];
		if (value) (target as any)[key] = value;
	}
	if (source.configuredFid) target.configuredFid = source.configuredFid;
	if (source.uaCustom) target.uaCustom = true;
}

/**
 * 手机号密码登录并保存账号
 *
 * 登录成功后补一次 userLogin4Uname.do，拿到 puid、学校列表、clientId、IM 密码；
 * 获取失败不阻断登录，只标记为「信息不完整」。
 */
export async function loginAccount(
	phone: string,
	password: string
): Promise<{ ok: boolean; message: string; account?: SigninAccountView }> {
	phone = String(phone || '').trim();
	password = String(password || '');
	if (!phone || !password) return { ok: false, message: '手机号和密码不能为空' };

	const loginResult = await loginWithResult(phone, password);
	if (!loginResult.ok || !loginResult.cookies) {
		return { ok: false, message: loginResult.message };
	}
	const cookies = loginResult.cookies;

	// 补齐身份信息；失败时只记录「信息不完整」，不影响登录
	let infoMessage = '';
	try {
		const complete = await ensureIdentity(cookies);
		if (!complete) infoMessage = '（账号信息不完整，部分人脸能力不可用）';
	} catch (e: any) {
		logger.warn('获取用户信息失败', e);
		infoMessage = '（账号信息不完整，部分人脸能力不可用）';
	}

	const name = cookies.name || cookies.uf || phone;
	cookies.name = name;

	let encryptedPassword = '';
	try {
		encryptedPassword = encryptRenderString(password);
	} catch (e) {
		logger.warn('密码加密失败，将无法自动重新登录', e);
	}

	const state = getState();
	let account = state.accounts.find((item) => item.phone === phone);
	if (account) {
		inheritSigninProfile(cookies, account.cookies);
		account.cookies = cookies;
		account.name = name;
		if (encryptedPassword) account.password = encryptedPassword;
	} else {
		account = {
			id: crypto.randomBytes(12).toString('hex'),
			phone,
			name,
			password: encryptedPassword,
			cookies,
			config: defaultConfig(),
			createTime: Date.now(),
			lastCheckTime: 0,
			lastSignTime: 0,
			lastResult: ''
		};
		state.accounts.push(account);
	}
	courseCache.delete(account.id);
	state.lastAccountId = account.id;
	persist(state);
	addLog(account.id, 'success', `登录成功：${name}${infoMessage}`);
	if (cookies.puid && cookies._uid && cookies.puid !== cookies._uid) {
		addLog(account.id, 'warn', `puid（${cookies.puid}）与 Cookie _uid（${cookies._uid}）不一致，已以 puid 为准`);
	}

	return { ok: true, message: `登录成功：${name}${infoMessage}`, account: toView(account) };
}

export function removeAccount(id: string): boolean {
	const state = getState();
	const index = state.accounts.findIndex((item) => item.id === id);
	if (index === -1) return false;
	state.accounts.splice(index, 1);
	state.logs = state.logs.filter((item) => item.accountId !== id);
	if (state.lastAccountId === id) {
		state.lastAccountId = state.accounts[0]?.id;
	}
	courseCache.delete(id);
	persist(state);
	return true;
}

/** 记录上次使用的账号，下次进入签到工作台时优先恢复 */
export function setLastAccount(id: string): void {
	const state = getState();
	if (!state.accounts.some((item) => item.id === id)) return;
	state.lastAccountId = id;
	persist(state);
}

/** 读取上次使用的账号 id；没有记录时返回空串 */
export function getLastAccount(): string {
	return getState().lastAccountId || '';
}

/**
 * 检测账号当前登录态
 *
 * 进入签到工作台时调用：先用现有 Cookie 拉用户信息；失效时尝试用加密保存的
 * 密码自动重登。只有两步都失败才返回失败，由界面切到登录页。
 */
export async function ensureSession(id: string): Promise<SigninSessionResult> {
	const state = getState();
	const account = state.accounts.find((item) => item.id === id);
	if (!account) return { ok: false, message: '账号不存在' };

	let info: Awaited<ReturnType<typeof fetchUserInfo>>;
	try {
		info = await fetchUserInfo(account.cookies);
	} catch (e: any) {
		return { ok: false, message: `网络异常：${(e && e.message) || e}` };
	}

	if (info === AUTH_FAILED) {
		const relogged = await tryRelogin(account);
		if (!relogged) {
			account.cookies.identityComplete = false;
			persist(getState());
			return { ok: false, message: '登录状态已失效，请重新登录' };
		}
		try {
			info = await fetchUserInfo(account.cookies);
		} catch (e: any) {
			return { ok: false, message: `网络异常：${(e && e.message) || e}` };
		}
		if (info === AUTH_FAILED) {
			return { ok: false, message: '自动登录失败，请重新登录' };
		}
	}

	applyUserInfo(account.cookies, info);
	account.name = info.name || account.name;
	state.lastAccountId = account.id;
	persist(state);
	return { ok: true, message: '已登录', account: toView(account) };
}

export function updateConfig(id: string, patch: Partial<SigninAccountConfig>): SigninAccountView | null {
	const state = getState();
	const account = state.accounts.find((item) => item.id === id);
	if (!account) return null;

	const next: SigninAccountConfig = {
		...account.config,
		...patch
	};
	if (patch.address) next.address = { ...account.config.address, ...patch.address };
	if (patch.presetAddress) next.presetAddress = patch.presetAddress.map((item) => ({ ...item }));

	next.interval = Math.min(600, Math.max(10, Number(next.interval) || 30));
	next.duration = Math.min(1440, Math.max(0, Number(next.duration) || 0));
	next.delay = Math.min(60, Math.max(0, Number(next.delay) || 0));
	next.qrcodeEnc = String(next.qrcodeEnc || '').trim();
	next.photoPath = String(next.photoPath || '').trim();
	next.photoMode = next.photoMode === 'image' ? 'image' : 'click';
	next.signCode = String(next.signCode || '').trim();
	next.gestureCode = String(next.gestureCode || '').trim();
	next.im = !!next.im;
	next.autoSign = !!next.autoSign;
	next.captchaAuto = !!next.captchaAuto;
	next.useStoredFace = next.useStoredFace !== false;
	next.multiSign = !!next.multiSign;
	next.faceObjectIds = Array.from(
		new Set(
			(Array.isArray(next.faceObjectIds) ? next.faceObjectIds : [])
				.map((item) => String(item || '').trim())
				.filter(Boolean)
		)
	).slice(0, MAX_FACE_IMAGES);

	account.config = next;
	persist(state);
	return toView(account);
}

async function tryRelogin(account: StoredSigninAccount): Promise<boolean> {
	if (!account.password) return false;
	let password: string;
	try {
		password = decryptRenderString(account.password);
	} catch {
		return false;
	}
	const result = await loginWithResult(account.phone, password);
	if (!result.ok || !result.cookies) return false;
	const cookies = result.cookies;
	cookies.name = account.name;
	try {
		await ensureIdentity(cookies);
	} catch {
		/* 信息不完整不阻断重登 */
	}
	const state = getState();
	const stored = state.accounts.find((item) => item.id === account.id);
	if (!stored) return false;
	// 就地更新：performSign/preSign 已持有旧对象引用，换引用会导致重试用旧 Cookie
	inheritSigninProfile(cookies, account.cookies);
	const current = account.cookies;
	for (const key of Object.keys(current)) delete (current as any)[key];
	Object.assign(current, cookies);
	stored.cookies = current;
	persist(state);
	courseCache.delete(account.id);
	addLog(account.id, 'info', '登录凭证过期，已自动重新登录');
	return true;
}

async function fetchCourses(account: StoredSigninAccount, force = false): Promise<Course[] | string> {
	const cached = courseCache.get(account.id);
	if (!force && cached && Date.now() - cached.time < COURSE_CACHE_TTL) return cached.courses;

	// 旧账号没有 puid 时，检测前补一次用户信息接口
	if (!account.cookies.puid) {
		await ensureIdentity(account.cookies).catch(() => false);
	}

	let result = await getCourses(account.cookies);
	if (result === AUTH_FAILED) {
		const relogged = await tryRelogin(account);
		if (!relogged) return AUTH_FAILED;
		result = await getCourses(account.cookies);
	}
	if (result === AUTH_FAILED) return AUTH_FAILED;
	if (result === NO_COURSE) return NO_COURSE;

	courseCache.set(account.id, { courses: result, time: Date.now() });
	return result;
}

/**
 * 检测账号当前是否有有效签到
 *
 * 只读取活动，不产生 preSign 请求；预签在真正签到时执行并按活动缓存。
 */
export async function checkAccount(id: string, forceCourses = false): Promise<CheckResult> {
	const existing = checkingPromises.get(id);
	if (existing) return existing;

	const task = (async (): Promise<CheckResult> => {
		syncSpoofSetting();

		const snapshot = getState();
		const account = snapshot.accounts.find((item) => item.id === id);
		if (!account) return { code: 'error', message: '账号不存在' };

		const runtime = getRuntime(id);
		if (runtime) runtime.checking = true;

		try {
			const courses = await fetchCourses(account, forceCourses);
			if (typeof courses === 'string') {
				if (courses === AUTH_FAILED) {
					return { code: 'auth-failed', message: '登录凭证已失效，请重新登录' };
				}
				return { code: 'no-course', message: '当前账号没有可查询的课程' };
			}

			const activity = await traverseCourseActivity(account.cookies, courses);
			const latest = getState();
			const latestAccount = latest.accounts.find((item) => item.id === id);
			if (latestAccount) {
				latestAccount.lastCheckTime = Date.now();
				persist(latest);
			}

			if (activity === TOO_FREQUENT) {
				return { code: 'too-frequent', message: '请求过于频繁，请稍后再试' };
			}
			if (!activity) {
				return { code: 'no-activity', message: '未检测到有效签到活动', coursesCount: courses.length };
			}

			const info = await getPPTActiveInfo(account.cookies, activity.activeId);
			activity.info = info || undefined;
			activity.ifphoto = Number(info?.ifphoto) || 0;
			activity.typeName = getSignTypeName(info || activity);

			const record = findSignRecord(id, activity.activeId);
			if (record) {
				activity.signed = true;
				activity.signedTime = Number(record.time) || 0;
				activity.signedMessage = record.message || '';
			}

			return { code: 'activity', activity, typeName: activity.typeName, coursesCount: courses.length };
		} catch (e: any) {
			logger.error('检测签到失败', e);
			return { code: 'error', message: `检测失败：${(e && e.message) || e}` };
		} finally {
			if (runtime) runtime.checking = false;
			checkingPromises.delete(id);
		}
	})();

	checkingPromises.set(id, task);
	return task;
}

/** 获取账号课程列表（带 3 分钟缓存，失效时自动重登） */
export async function listCourses(
	id: string,
	force = false
): Promise<{ ok: boolean; code?: 'auth-failed' | 'no-course' | 'error'; message?: string; courses?: Course[] }> {
	const account = getAccount(id);
	if (!account) return { ok: false, code: 'error', message: '账号不存在' };
	const result = await fetchCourses(account, force);
	if (typeof result === 'string') {
		if (result === AUTH_FAILED) return { ok: false, code: 'auth-failed', message: '登录凭证已失效，请重新登录' };
		return { ok: false, code: 'no-course', message: '当前账号没有可查询的课程' };
	}
	return { ok: true, courses: result };
}

/**
 * 课程列表页总览：课程 + 每门课当前有效的签到活动
 *
 * 一次请求把课程卡片需要的活动都取回来。课程按 5 个并发分批，
 * 批次间加随机抖动；单课失败只记在该课上，不拖垮整页。
 */
const overviewPromises = new Map<string, Promise<SigninOverviewResult>>();

/**
 * 课程总览（同一账号复用进行中的请求）
 *
 * UI 自动刷新、手动刷新与监听检测可能同时触发，合并后避免对每门课重复发请求。
 */
export function overview(id: string, force = false): Promise<SigninOverviewResult> {
	const existing = overviewPromises.get(id);
	if (existing) return existing;
	const task = overviewInner(id, force).finally(() => overviewPromises.delete(id));
	overviewPromises.set(id, task);
	return task;
}

async function overviewInner(id: string, force = false): Promise<SigninOverviewResult> {
	syncSpoofSetting();
	const account = getAccount(id);
	if (!account) return { ok: false, code: 'error', message: '账号不存在' };

	let courses: Course[] | string;
	try {
		courses = await fetchCourses(account, force);
	} catch (e: any) {
		return { ok: false, code: 'error', message: `获取课程失败：${(e && e.message) || e}` };
	}
	if (typeof courses === 'string') {
		if (courses === AUTH_FAILED) return { ok: false, code: 'auth-failed', message: '登录凭证已失效，请重新登录' };
		return { ok: false, code: 'no-course', message: '当前账号没有可查询的课程' };
	}

	const groups: CourseActivityGroup[] = courses.map((course) => ({ course, activities: [] }));
	const groupIndex = new Map<string, number>();
	groups.forEach((group, index) => groupIndex.set(`${group.course.courseId}:${group.course.classId}`, index));

	let tooFrequent = false;
	let partialFailures = 0;
	const CONCURRENCY = 5;

	for (let offset = 0; offset < courses.length; offset += CONCURRENCY) {
		const batch = courses.slice(offset, offset + CONCURRENCY);
		const results = await Promise.all(
			batch.map(async (course): Promise<CourseActivityGroup> => {
				try {
					const activities = await getActivities(account.cookies, course);
					if (activities === TOO_FREQUENT) {
						tooFrequent = true;
						return { course, activities: [], error: '请求过于频繁' };
					}
					for (const activity of activities) {
						const record = findSignRecord(id, activity.activeId);
						if (record) {
							activity.signed = true;
							activity.signedTime = Number(record.time) || 0;
							activity.signedMessage = record.message || '';
						}
					}
					return { course, activities };
				} catch (e: any) {
					partialFailures += 1;
					return { course, activities: [], error: (e && e.message) || '获取签到活动失败' };
				}
			})
		);
		for (const group of results) {
			const index = groupIndex.get(`${group.course.courseId}:${group.course.classId}`);
			if (index !== undefined) groups[index] = group;
		}
		if (offset + CONCURRENCY < courses.length) {
			await sleep(50 + Math.floor(Math.random() * 150));
		}
	}

	account.lastCheckTime = Date.now();
	persist(getState());

	return {
		ok: true,
		courses,
		groups,
		partialFailures: partialFailures || undefined,
		message: tooFrequent ? '部分课程请求过于频繁，结果可能不完整' : undefined
	};
}

/** 持久化签到后的账号状态（签到期间账号可能被重登/删除） */
function persistSignResult(id: string, activity: SigninActivity, result: SigninResult): void {
	const signTime = Date.now();
	const latest = getState();
	const latestAccount = latest.accounts.find((item) => item.id === id);
	if (latestAccount) {
		latestAccount.lastResult = result.message;
		if (result.ok) {
			latestAccount.lastSignTime = signTime;
			latestAccount.signRecords = mergeSignRecords(latestAccount.signRecords, {
				activeId: activity.activeId,
				name: activity.name || '签到活动',
				time: signTime,
				message: result.message
			});
		}
		persist(latest);
	}
	if (result.ok) {
		activity.signed = true;
		activity.signedTime = signTime;
		activity.signedMessage = result.message;
	}
}

/**
 * 执行签到
 *
 * 预签在这里按需执行（同一活动只登记一次），签到失败重试不会重复 preSign。
 */
export async function signActivity(
	id: string,
	activity: SigninActivity,
	options: PerformSignOptions = {}
): Promise<SigninResult> {
	const account = getAccount(id);
	if (!account) return { ok: false, message: '账号不存在' };
	if (!activity || !activity.activeId) return { ok: false, message: '无效的签到活动' };

	syncSpoofSetting();

	try {
		// 旧账号没有 puid 时先补身份，签到请求必须使用 puid
		if (!account.cookies.puid) await ensureIdentity(account.cookies).catch(() => false);

		const info =
			activity.info || (activity.courseId ? await getPPTActiveInfo(account.cookies, activity.activeId) : null);
		if (info) {
			activity.info = info;
			activity.ifphoto = Number(info.ifphoto) || activity.ifphoto || 0;
		}

		const name = account.name || account.cookies.name || account.cookies._uid;
		const result = await performSign(account.cookies, activity, {
			...options,
			type: options.type || 'auto',
			name: options.name || name,
			config: account.config,
			auto: options.auto !== undefined ? options.auto : !!account.config.autoSign,
			relogin: () => tryRelogin(account),
			log: (level, message) => addLog(account.id, level, message)
		});

		// 设备码可能被重置，签到后统一落盘
		const latest = getState();
		const stored = latest.accounts.find((item) => item.id === id);
		if (stored) {
			stored.cookies = account.cookies;
			persist(latest);
		}

		persistSignResult(id, activity, result);
		addLog(account.id, result.ok ? 'success' : result.needCaptcha || result.needFace ? 'info' : 'warn', result.message);
		notify(`超星签到 - ${account.name}`, result.message);

		return result;
	} catch (e: any) {
		const message = `签到异常：${(e && e.message) || e}`;
		logger.error(message, e);
		addLog(account.id, 'error', message);
		return { ok: false, message };
	}
}

/** 读取活动详情（PPT info）：打开签到弹窗时用于展示签退入口与人脸要求 */
export async function getActivityInfo(id: string, activity: SigninActivity): Promise<any | null> {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	if (!activity?.activeId) return null;
	if (activity.info) return activity.info;
	const info = await getPPTActiveInfo(account.cookies, activity.activeId);
	return info || null;
}

/** 签退 */
export async function signOutActivity(
	id: string,
	activity: SigninActivity,
	options: PerformSignOptions = {}
): Promise<SigninResult> {
	const account = getAccount(id);
	if (!account) return { ok: false, message: '账号不存在' };
	syncSpoofSetting();
	try {
		const info = activity.info || (await getPPTActiveInfo(account.cookies, activity.activeId));
		activity.info = info || activity.info;
		const result = await performSignOut(account.cookies, activity, {
			...options,
			type: options.type || 'auto',
			name: options.name || account.name,
			config: account.config,
			relogin: () => tryRelogin(account),
			log: (level, message) => addLog(account.id, level, message)
		});
		const latest = getState();
		const stored = latest.accounts.find((item) => item.id === id);
		if (stored) {
			stored.cookies = account.cookies;
			persist(latest);
		}
		addLog(account.id, result.ok ? 'success' : 'warn', result.message);
		return result;
	} catch (e: any) {
		const message = `签退异常：${(e && e.message) || e}`;
		addLog(account.id, 'error', message);
		return { ok: false, message };
	}
}

export interface MultiSignResultItem {
	accountId: string;
	name: string;
	result: SigninResult;
}

/**
 * 多账号顺序签到（代签）
 *
 * 严格串行，账号之间间隔 200ms；每个账号独立 deviceCode/UA/fid。
 * 已签到/无权限/会话失效跳过，位置超范围/二维码过期中止后续。
 */
export async function signForAccounts(
	mainId: string,
	accountIds: string[],
	activity: SigninActivity,
	options: PerformSignOptions = {}
): Promise<MultiSignResultItem[]> {
	const queue = [mainId, ...accountIds.filter((id) => id && id !== mainId)];
	const results: MultiSignResultItem[] = [];
	// 活动级参数可以共享；验证码/人脸/姓名属于单账号状态，必须剥离
	const shared: PerformSignOptions = sharedSignOptions(options);
	const mainAccount = getAccount(mainId);
	// 自动验证码模式把账号间隔缩到 50ms，否则保持 200ms
	const gapMs = mainAccount?.config.captchaAuto ? 50 : MULTI_ACCOUNT_INTERVAL;
	await runAccountsSerially(
		queue,
		async (id) => {
			const account = getAccount(id);
			if (!account) {
				const item: MultiSignResultItem = {
					accountId: id,
					name: '未知账号',
					result: { ok: false, message: '账号不存在' }
				};
				results.push(item);
				return item;
			}
			// 每个账号用自己的活动对象，避免 info/signed 字段串号
			const ownActivity: SigninActivity = { ...activity, info: undefined };
			const result = await signActivity(id, ownActivity, { ...shared, auto: false });
			const item: MultiSignResultItem = { accountId: id, name: account.name, result };
			results.push(item);
			return item;
		},
		{
			gapMs,
			shouldAbort: (item) => {
				const outcome = item.result.outcome;
				const abort = outcome === 'location-out-of-range' || outcome === 'need-qrcode' || outcome === 'need-captcha';
				if (abort) addLog(mainId, 'warn', `账号「${item.name}」签到需要人工处理，已中止后续代签`);
				return abort;
			}
		}
	);
	return results;
}

/** 选择拍照签到图片 */
async function pickImage(title: string): Promise<string> {
	const result = await dialog.showOpenDialog({
		title,
		properties: ['openFile'],
		filters: [{ name: '图片', extensions: ['jpg', 'jpeg', 'png', 'webp'] }]
	});
	if (result.canceled || !result.filePaths.length) return '';
	return result.filePaths[0];
}

export async function choosePhoto(): Promise<string> {
	return pickImage('选择签到图片');
}

// ============================================================ 人脸照片

function faceView(account: StoredSigninAccount, storedObjectId: string): SigninFaceView {
	return {
		objectIds: (account.config.faceObjectIds || []).slice(0, MAX_FACE_IMAGES),
		storedObjectId,
		max: MAX_FACE_IMAGES,
		useStoredFace: account.config.useStoredFace !== false
	};
}

/** 读取本账号已保存的人脸照片与服务端已存人脸 */
export async function listFaces(id: string): Promise<SigninFaceView> {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	let storedObjectId = '';
	let storedError = '';
	try {
		storedObjectId = await fetchStoredFaceObjectId(account.cookies);
	} catch (e: any) {
		storedError = String((e && e.message) || e || '读取服务端人脸失败');
	}
	return { ...faceView(account, storedObjectId), storedError: storedError || undefined };
}

/** 选择一张本地照片，上传到学习通云盘并加入人脸库 */
export async function addFace(id: string): Promise<SigninFaceView | null> {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	const existing = account.config.faceObjectIds || [];
	if (existing.length >= MAX_FACE_IMAGES) {
		throw new Error(`最多保存 ${MAX_FACE_IMAGES} 张人脸照片`);
	}
	const filePath = await pickImage('选择人脸照片');
	if (!filePath) return null;
	const objectId = await uploadFaceImage(account.cookies, filePath);
	const next = Array.from(new Set([...existing, objectId])).slice(0, MAX_FACE_IMAGES);
	account.config = { ...account.config, faceObjectIds: next };
	persist(getState());
	addLog(id, 'success', '已添加人脸照片');
	// 上传已成功并落盘；读取服务端人脸失败不能把「添加失败」误报给用户
	return listFaces(id).catch(() => faceView(account, ''));
}

/** 从本地人脸库移除（不会删除学习通云盘上的原图） */
export async function removeFace(id: string, objectId: string): Promise<SigninFaceView> {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	const next = (account.config.faceObjectIds || []).filter((item) => item !== objectId);
	account.config = { ...account.config, faceObjectIds: next };
	persist(getState());
	addLog(id, 'info', '已移除人脸照片');
	return listFaces(id);
}

/** 下载云盘人脸照片，返回 data URL 供界面缩略图使用 */
export async function getFaceImage(objectId: string): Promise<string> {
	if (!objectId) throw new Error('缺少人脸照片 ID');
	const buffer = await downloadFaceImage(objectId);
	const mime = buffer[0] === 0x89 ? 'image/png' : 'image/jpeg';
	return `data:${mime};base64,${buffer.toString('base64')}`;
}

// ============================================================ 设备指纹

function deviceView(account: StoredSigninAccount): SigninDeviceView {
	const cookies = account.cookies;
	return {
		deviceCode: cookies.deviceCode || '',
		uniqueId: cookies.uniqueId || '',
		deviceModel: cookies.deviceModel || '',
		packageName: cookies.packageName || '',
		ua: cookies.ua || ''
	};
}

/** 读取设备指纹；旧账号缺失时先补齐 */
export function getDevice(id: string): SigninDeviceView {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	ensureDeviceProfile(account.cookies);
	persist(getState());
	return deviceView(account);
}

/**
 * 更新设备指纹
 *
 * 只传机型/包名/uniqueId 时自动重建 UA；显式传 `ua` 则按用户输入保存
 * （传空字符串表示恢复自动生成的 UA）。
 */
export function updateDevice(id: string, patch: Partial<SigninDeviceView>): SigninDeviceView {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	const cookies = account.cookies;
	ensureDeviceProfile(cookies);

	const nextUniqueId = patch.uniqueId !== undefined ? String(patch.uniqueId).trim() : cookies.uniqueId || '';
	const nextModel = patch.deviceModel !== undefined ? String(patch.deviceModel).trim() : cookies.deviceModel || '';
	const nextPackage =
		patch.packageName !== undefined ? String(patch.packageName).trim() : cookies.packageName || '';
	const nextCode = patch.deviceCode !== undefined ? String(patch.deviceCode).trim() : cookies.deviceCode || '';
	if (!nextUniqueId || !nextModel || !nextPackage || !nextCode) {
		throw new Error('设备码、uniqueId、机型和包名都不能为空');
	}

	const customUa = patch.ua !== undefined ? String(patch.ua).trim() : '';
	const deviceChanged =
		nextUniqueId !== cookies.uniqueId || nextModel !== cookies.deviceModel || nextPackage !== cookies.packageName;

	cookies.uniqueId = nextUniqueId;
	cookies.deviceModel = nextModel;
	cookies.packageName = nextPackage;
	cookies.deviceCode = nextCode;

	if (patch.ua !== undefined) {
		// 显式提交 UA：空串表示恢复自动生成
		cookies.ua =
			customUa ||
			buildUserAgent({ uniqueId: nextUniqueId, deviceModel: nextModel, packageName: nextPackage });
		cookies.uaCustom = !!customUa;
	} else if (deviceChanged && !cookies.uaCustom) {
		// 只改机型/包名/uniqueId 时自动重建 UA；用户自定义过的 UA 不覆盖
		cookies.ua = buildUserAgent({ uniqueId: nextUniqueId, deviceModel: nextModel, packageName: nextPackage });
	}

	persist(getState());
	addLog(id, 'info', '设备信息已更新');
	return deviceView(account);
}

/** 只重置设备码，保留机型和 UA */
export function resetDeviceCode(id: string): SigninDeviceView {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	ensureDeviceProfile(account.cookies);
	account.cookies.deviceCode = randomizedDeviceCode();
	persist(getState());
	addLog(id, 'info', '设备码已重置');
	return deviceView(account);
}

/** 恢复随机设备：重新生成 uniqueId、机型和设备码，并按新机型重建 UA */
export function resetDeviceProfile(id: string): SigninDeviceView {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	const cookies = account.cookies;
	ensureDeviceProfile(cookies);
	cookies.uniqueId = generateUniqueId();
	cookies.deviceModel = randomDeviceModel();
	cookies.deviceCode = randomizedDeviceCode();
	cookies.ua = buildUserAgent({
		uniqueId: cookies.uniqueId,
		deviceModel: cookies.deviceModel,
		packageName: cookies.packageName
	});
	cookies.uaCustom = false;
	persist(getState());
	addLog(id, 'info', '已恢复随机设备信息');
	return deviceView(account);
}

/** 补全账号身份（界面「刷新信息」按钮） */
export async function refreshIdentity(id: string): Promise<{ ok: boolean; message: string }> {
	const state = getState();
	const account = state.accounts.find((item) => item.id === id);
	if (!account) return { ok: false, message: '账号不存在' };
	const info = await fetchUserInfo(account.cookies);
	if (info === AUTH_FAILED) {
		account.cookies.identityComplete = false;
		persist(state);
		return { ok: false, message: '获取用户信息失败，登录状态可能已失效' };
	}
	applyUserInfo(account.cookies, info);
	account.name = info.name || account.name;
	persist(state);
	addLog(id, 'success', `账号信息已更新：${info.name || account.name}`);
	return { ok: true, message: '账号信息已更新' };
}

/** 获取滑块验证码图片（桌面端人工拖动 / 远程端同样交互） */
export async function getCaptcha(id: string, activity?: SigninActivity): Promise<CaptchaData> {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	if (!account.cookies.puid) await ensureIdentity(account.cookies).catch(() => false);
	return getCaptchaImage(account.cookies, captchaReferer(account.cookies, activity));
}

/** 提交滑块横坐标，成功返回 validate（放入签到表单） */
export async function checkCaptcha(
	id: string,
	data: CaptchaData,
	x: number,
	activity?: SigninActivity
): Promise<string | null> {
	const account = getAccount(id);
	if (!account) throw new Error('账号不存在');
	return checkCaptchaResult(account.cookies, data, x, captchaReferer(account.cookies, activity));
}

function captchaReferer(cookies: ChaoxingCookies, activity?: SigninActivity): string {
	if (activity) {
		return originPreSignUrl(
			activity.courseId || '',
			activity.classId || '',
			activity.activeId || '',
			cookies.puid || cookies._uid
		);
	}
	return 'https://mobilelearn.chaoxing.com/newsign/preSign';
}

export { log };
