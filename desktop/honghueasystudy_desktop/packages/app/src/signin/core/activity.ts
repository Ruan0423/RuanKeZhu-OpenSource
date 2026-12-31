import { API, originPreSignUrl } from './api';
import { cxGet, cxPost, postSignForm, sleep } from './http';
import type { ChaoxingCookies, Course, SigninActivity, SigninType } from './types';

export const TOO_FREQUENT = 'TooFrequent';

/** 活动有效期：开始后 20 分钟内仍可签到 */
const AVAILABLE_INTERVAL = 20 * 60 * 1000;

/** preSign 成功缓存：同一账号的同一活动只登记一次 */
const preSignCache = new Map<string, { ok: boolean; time: number }>();

function preSignCacheKey(cookies: ChaoxingCookies, activeId: string): string {
	return `${cookies.puid || cookies._uid || 'anon'}:${activeId}`;
}

/** 清理 preSign 缓存（账号切换/活动结束时调用） */
export function clearPreSignCache(activeId?: string): void {
	if (!activeId) {
		preSignCache.clear();
		return;
	}
	const suffix = `:${activeId}`;
	for (const key of preSignCache.keys()) {
		if (key.endsWith(suffix)) preSignCache.delete(key);
	}
}

export function hasPreSignCache(cookies: ChaoxingCookies, activeId: string): boolean {
	const key = preSignCacheKey(cookies, activeId);
	const item = preSignCache.get(key);
	if (!item) return false;
	// 缓存 10 分钟；活动通常 20 分钟内有效，足够覆盖一次签到重试
	if (Date.now() - item.time > 10 * 60 * 1000) {
		preSignCache.delete(key);
		return false;
	}
	return item.ok;
}

/** 活动列表响应里的活动对象 -> 本地活动模型 */
function toActivity(item: any, course: Course, ext?: string): SigninActivity {
	const courseId = String(item?.courseId || course.courseId || '');
	const classId = String(item?.classId || course.classId || '');
	return {
		activeId: String(item?.id || item?.activeId || ''),
		name: String(item?.nameOne || item?.name || '签到活动'),
		courseId,
		classId,
		otherId: Number(item?.otherId),
		ifphoto: Number(item?.otherId) === 0 ? Number(item?.ifphoto) || 0 : 0,
		ext,
		startTime: item?.startTime !== undefined ? Number(item.startTime) : undefined,
		endTime: item?.endTime !== undefined ? Number(item.endTime) : undefined,
		userStatus: item?.userStatus !== undefined ? Number(item.userStatus) : undefined,
		isLook: Number(item?.isLook) === 1,
		activeType: item?.activeType !== undefined ? Number(item.activeType) : undefined
	};
}

/** 是否为真正可签的签到活动 */
function isSignActivity(item: any): boolean {
	const type = Number(item?.type);
	if (type !== 2 && type !== 74) return false;
	if (Number(item?.status) !== 1) return false;
	const startTime = Number(item?.startTime);
	if (!Number.isFinite(startTime)) return false;
	// 开始超过 20 分钟的活动已结束，不再返回
	return startTime + AVAILABLE_INTERVAL > Date.now();
}

/**
 * 查询单个课程的全部有效签到活动
 *
 * 按文档过滤：type in {2,74}、status=1、startTime + 20 分钟 > now。
 * 课程列表页需要一次展示同一门课的多个活动，因此单独暴露数组版本；
 * 请求过于频繁时返回 TOO_FREQUENT，由调用方决定是否提示。
 */
export async function getActivities(
	cookies: ChaoxingCookies,
	course: Course
): Promise<SigninActivity[] | typeof TOO_FREQUENT> {
	const result = await cxGet(API.ACTIVE_LIST, cookies, {
		fid: 0,
		showNotStartedActive: 0,
		courseId: course.courseId,
		classId: course.classId,
		_: Date.now()
	});

	let parsed: any;
	try {
		parsed = JSON.parse(result.data);
	} catch {
		throw new Error('签到活动接口返回异常');
	}

	// 请求过于频繁时服务端返回 data=null
	if (parsed.data === null || parsed.data === undefined) return TOO_FREQUENT;

	const activeList: any[] = Array.isArray(parsed.data.activeList) ? parsed.data.activeList : [];
	// 活动列表响应顶层的 ext，新版 preSign 表单体需要
	const ext = parsed.data.ext !== undefined && parsed.data.ext !== null ? JSON.stringify(parsed.data.ext) : undefined;
	return activeList
		.filter(isSignActivity)
		.sort((a, b) => Number(b.startTime || 0) - Number(a.startTime || 0))
		.map((item) => toActivity(item, course, ext));
}

/**
 * 查询单个课程的最新活动，有效签到则返回活动信息
 *
 * 保持原有语义：无活动时抛错，供 traverseCourseActivity 作为「本课无签到」信号。
 */
export async function getActivity(
	cookies: ChaoxingCookies,
	course: Course
): Promise<SigninActivity | typeof TOO_FREQUENT> {
	const activities = await getActivities(cookies, course);
	if (activities === TOO_FREQUENT) return TOO_FREQUENT;
	if (activities.length === 0) throw new Error('该课程暂无有效签到');
	return activities[0];
}

/** 课程检测并发上限与随机抖动，避免固定节奏 */
const DETECT_CONCURRENCY = 5;

function jitter(maxMs: number): number {
	return Math.floor(Math.random() * maxMs);
}

/**
 * 逐个课程检测签到活动
 *
 * 课程较多时按 5 个一组并发，任意一个命中即返回；全部失败返回 null。
 * 「请求过频」单独标记，不当作无活动，也不立即中断其它课程。
 */
export async function traverseCourseActivity(
	cookies: ChaoxingCookies,
	courses: Course[]
): Promise<SigninActivity | typeof TOO_FREQUENT | null> {
	if (courses.length === 0) return null;

	let tooFrequent = false;
	const tasks: Promise<SigninActivity>[] = [];

	const handleOne = async (course: Course): Promise<SigninActivity> => {
		const result = await getActivity(cookies, course);
		if (result === TOO_FREQUENT) {
			tooFrequent = true;
			throw new Error(TOO_FREQUENT);
		}
		return result;
	};

	const anySuccess = (list: Promise<SigninActivity>[]) =>
		new Promise<SigninActivity>((resolve, reject) => {
			let rejected = 0;
			let settled = false;
			for (const task of list) {
				task.then(
					(value) => {
						if (settled) return;
						settled = true;
						resolve(value);
					},
					(err) => {
						rejected += 1;
						if (!settled && rejected === list.length) {
							settled = true;
							reject(err);
						}
					}
				);
			}
		});

	for (let i = 0; i < courses.length; i++) {
		tasks.push(handleOne(courses[i]));
		if ((i + 1) % DETECT_CONCURRENCY === 0 || i === courses.length - 1) {
			try {
				const result = await anySuccess(tasks.slice());
				return result;
			} catch {
				/* 本轮无活动，继续下一批 */
			}
			tasks.length = 0;
			// 批次之间加少量随机抖动
			if (i < courses.length - 1) await sleep(50 + jitter(150));
		}
	}

	if (tooFrequent) return TOO_FREQUENT;
	return null;
}

/** 获取签到活动的详细信息（类型、是否拍照、验证码/人脸开关等） */
export async function getPPTActiveInfo(cookies: ChaoxingCookies, activeId: string): Promise<any | null> {
	const result = await cxGet(API.PPT_ACTIVE_INFO, cookies, { activeId });
	try {
		const parsed = JSON.parse(result.data);
		return parsed.data || null;
	} catch {
		return null;
	}
}

/** preSign 结果 */
export type PreSignStatus = 'ready' | 'already' | 'expired' | 'no-permission' | 'session-expired' | 'failed';

/** 已签状态集合 */
const SIGNED_STATUSES = new Set([1, 2, 3, 9]);

/** 从响应中判断是否已签到 */
export function isAlreadySigned(body: string): boolean {
	const primary = /"primaryAttend"\s*:\s*\{[^{}]*?"status"\s*:\s*(\d+)/.exec(body);
	const fallback = /signstatus\s*=\s*(\d+)/.exec(body);
	const status = primary ? Number(primary[1]) : fallback ? Number(fallback[1]) : null;
	return status !== null && SIGNED_STATUSES.has(status);
}

/** 新版 preSign 的 URL */
function buildNewPreSignUrl(cookies: ChaoxingCookies, activity: SigninActivity): string {
	const query = new URLSearchParams({
		courseId: String(activity.courseId || 0),
		classId: String(activity.classId || 0),
		activePrimaryId: String(activity.activeId),
		general: '1',
		sys: '1',
		ls: '1',
		appType: '15',
		uid: String(cookies.puid || cookies._uid || ''),
		isTeacherViewOpen: '0'
	});
	return `${API.PRE_SIGN}?${query.toString()}`;
}

/** 旧版 preSign URL */
function buildOldPreSignUrl(cookies: ChaoxingCookies, activity: SigninActivity): string {
	const query = new URLSearchParams({
		activeId: String(activity.activeId),
		code: '',
		uid: String(cookies.puid || cookies._uid || ''),
		courseId: String(activity.courseId || 0),
		classId: String(activity.classId || 0),
		general: '0',
		chatId: String(activity.chatId || 0),
		appType: '0',
		tid: 'null',
		atype: 'null',
		sys: '0'
	});
	return `${API.PRE_SIGN_OLD}?${query.toString()}`;
}

/** analysis 两跳 */
export async function postAnalysis(cookies: ChaoxingCookies, activeId: string): Promise<void> {
	const result = await cxGet(API.ANALYSIS, cookies, { vs: 1, DB_STRATEGY: 'RANDOM', aid: activeId });
	const matched = /code='\+'([a-f0-9]+)'/.exec(result.data);
	if (!matched) {
		throw new Error(`无法解析签到分析数据：${String(result.data || '').slice(0, 200)}`);
	}
	await cxGet(API.ANALYSIS2, cookies, { DB_STRATEGY: 'RANDOM', code: matched[1] });
}

export interface PreSignOptions {
	/** 忽略缓存，强制重新登记 */
	force?: boolean;
	/** 会话失效时重新登录 */
	relogin?: () => Promise<boolean>;
}

/**
 * 预签到：向服务端登记本次签到
 *
 * 新版走 data-xxt POST 表单（ext），网络异常/404 回退 mobilelearn；
 * 旧版/缺少 ext 时走旧版 GET。成功后按 activeId 缓存，失败不缓存。
 */
export async function preSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PreSignOptions = {}
): Promise<PreSignStatus> {
	if (!options.force && hasPreSignCache(cookies, activity.activeId)) return 'ready';

	const ext = activity.ext;
	// 缺少 ext 时新版协议不完整，记录后降级旧版
	const useNew = !!ext;
	const referer = originPreSignUrl(
		activity.courseId,
		activity.classId,
		activity.activeId,
		cookies.puid || cookies._uid
	);

	const request = async (): Promise<{ status: number; body: string }> => {
		if (!useNew) {
			const result = await cxGet(API.PRE_SIGN_OLD, cookies, {
				activeId: activity.activeId,
				code: '',
				uid: cookies.puid || cookies._uid,
				courseId: activity.courseId || 0,
				classId: activity.classId || 0,
				general: 0,
				chatId: activity.chatId || 0,
				appType: 0,
				tid: 'null',
				atype: 'null',
				sys: 0
			});
			return { status: result.status, body: result.data };
		}
		try {
			// data-xxt 保留 URL，但按 faker 追加 mobilelearn 的 Host；不跟随 302
			const result = await postSignForm(buildNewPreSignUrl(cookies, activity), cookies, { ext }, referer, {
				noRedirect: true,
				headers: { Host: 'mobilelearn.chaoxing.com' }
			});
			// 404 回退 mobilelearn
			if (result.status === 404) {
				const fallback = await postSignForm(
					buildNewPreSignUrl(cookies, activity).replace(API.PRE_SIGN, API.PRE_SIGN_MOBILE),
					cookies,
					{ ext },
					referer,
					{ noRedirect: true }
				);
				return { status: fallback.status, body: fallback.data };
			}
			return { status: result.status, body: result.data };
		} catch {
			// 网络异常回退 mobilelearn
			const fallback = await postSignForm(
				buildNewPreSignUrl(cookies, activity).replace(API.PRE_SIGN, API.PRE_SIGN_MOBILE),
				cookies,
				{ ext },
				referer,
				{ noRedirect: true }
			);
			return { status: fallback.status, body: fallback.data };
		}
	};

	let response = await request();
	// 403 视为会话过期：重新登录后重试一次
	if (response.status === 403 && options.relogin) {
		const relogged = await options.relogin();
		if (relogged) response = await request();
	}

	let status: PreSignStatus;
	if (response.status === 403) {
		status = 'session-expired';
	} else if (response.status === 302 || response.body.includes('校验失败，未查询到活动数据')) {
		status = 'no-permission';
	} else if (response.body.includes('下次早点哦')) {
		status = 'expired';
	} else if (isAlreadySigned(response.body)) {
		status = 'already';
	} else {
		status = 'ready';
	}

	if (status === 'ready') {
		// 新版 preSign 之后固定执行 analysis -> analysis2
		if (useNew) {
			try {
				await postAnalysis(cookies, activity.activeId);
			} catch {
				// 分析链失败不阻断签到，但视为协议异常，由调用方记录日志
			}
		}
		preSignCache.set(preSignCacheKey(cookies, activity.activeId), { ok: true, time: Date.now() });
	}
	return status;
}

/** 预签到：无课程的群聊签到（旧版参数，与文档一致） */
export async function preSign2(
	cookies: ChaoxingCookies,
	args: { activeId: string; chatId: string; tuid?: string }
): Promise<string> {
	const result = await cxGet(API.CHAT_PRE_SIGN, cookies, {
		activeId: args.activeId,
		code: '',
		uid: cookies.puid || cookies._uid,
		courseId: 0,
		classId: 0,
		general: 0,
		chatId: args.chatId,
		appType: 0,
		tid: 'null',
		atype: 'null',
		sys: 0
	});
	return result.data;
}

/** 手势/签到码预校验 */
export async function checkSignCode(cookies: ChaoxingCookies, activeId: string, signCode: string): Promise<boolean> {
	try {
		const result = await cxGet(API.CHECK_SIGN_CODE, cookies, { activeId, signCode });
		const parsed = JSON.parse(result.data);
		return Number(parsed.result) === 1;
	} catch {
		return false;
	}
}

/** 从微信签到页抓取手势图案 */
export async function getGestureSignCode(cookies: ChaoxingCookies, activeId: string): Promise<string> {
	const result = await cxGet(API.WEIXIN_PRE_SIGN, cookies, {
		activeId,
		puid: cookies.puid || cookies._uid
	});
	const matched = /id="signCode"\s+value="([^"]+)"/.exec(result.data);
	if (!matched || !matched[1]) throw new Error('未能从微信签到页获取手势图案');
	return matched[1];
}

/** 二维码有效性校验：true 表示已过期 */
export async function isQRCodeExpired(
	cookies: ChaoxingCookies,
	activeId: string,
	parsed: { code?: string; aid?: string }
): Promise<boolean | null> {
	if (!parsed.code) return null;
	try {
		const result = await cxGet(API.SIGN_DETAIL, cookies, {
			activePrimaryId: parsed.aid || activeId,
			type: 1,
			msg: parsed.code
		});
		const json = JSON.parse(result.data);
		return Number(json.isOver) === 1 || (json.signCode !== undefined && String(json.signCode) !== parsed.code);
	} catch {
		return null;
	}
}

/** 解析二维码：支持 SIGNIN: 前缀和 URL 形式 */
export function parseQRCode(raw: string): { enc?: string; code?: string; aid?: string } {
	const text = String(raw || '').trim();
	if (text.startsWith('SIGNIN:')) {
		const map = new Map<string, string>();
		for (const part of text.slice(7).split('-')[0].split('&')) {
			const index = part.indexOf('=');
			if (index <= 0) continue;
			const key = part.slice(0, index).trim().toLowerCase();
			const value = part.slice(index + 1).trim();
			if (key && value) map.set(key, value);
		}
		return {
			enc: map.get('enc'),
			code: map.get('code') || map.get('c'),
			aid: map.get('aid') || map.get('id')
		};
	}
	try {
		const url = new URL(text);
		return {
			enc: url.searchParams.get('enc') || undefined,
			code: url.searchParams.get('c') || undefined,
			aid: url.searchParams.get('id') || url.searchParams.get('aid') || undefined
		};
	} catch {
		// 兼容直接粘贴裸 enc（没有 SIGNIN: 前缀也不是完整链接）
		if (text && !/\s/.test(text)) return { enc: text };
		return {};
	}
}

/** 解析签到类型的中文名称 */
export function getSignTypeName(info: any): string {
	switch (Number(info?.otherId)) {
		case 0:
			return Number(info?.ifphoto) === 1 ? '拍照签到' : '普通签到';
		case 2:
			return '二维码签到';
		case 3:
			return '手势签到';
		case 4:
			return '位置签到';
		case 5:
			return '签到码签到';
		default:
			return '未知签到';
	}
}

/** 由群聊预签页面推测签到类型（旧版兜底） */
export function speculateType(pageHtml: string): SigninType {
	if (pageHtml.indexOf('拍照') >= 0) return 'photo';
	if (pageHtml.indexOf('位置') >= 0) return 'location';
	if (pageHtml.indexOf('二维码') >= 0) return 'qr';
	return 'general';
}

/** 活动类型 -> 签到类型 */
export function activityToSignType(activity: SigninActivity, info?: any): SigninType {
	const otherId = Number(info?.otherId ?? activity.otherId);
	if (otherId === 2) return 'qr';
	if (otherId === 3) return 'gesture';
	if (otherId === 4) return 'location';
	if (otherId === 5) return 'code';
	if (Number(info?.ifphoto ?? activity.ifphoto) === 1) return 'photo';
	return 'general';
}
