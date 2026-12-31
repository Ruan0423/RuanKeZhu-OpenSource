import crypto from 'crypto';
import axios from 'axios';
import zlib from 'zlib';
import type { ChaoxingCookies } from './types';

/** 桌面浏览器 UA（登录、课程列表等网页端接口使用） */
export const DESKTOP_UA =
	'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36';

/** 手机端域名：只有这些域名使用 App UA */
const MOBILE_HOSTS = [
	'mobilelearn.chaoxing.com',
	'data-xxt.aichaoxing.com',
	'mobilewx.chaoxing.com',
	'pan-yz.chaoxing.com',
	'captcha.chaoxing.com',
	'p.cldisk.com',
	'a1-vip6.easemob.com',
	'a1-vip6.easecdn.com'
];

/** UA 中的 schild 盐（与官方客户端一致的固定盐） */
const UA_SCHILD_SALT = 'ipL$TkeiEmfy1gTXb2XHrdLN0a@7c^vu';

/** 默认客户端预设（学习通） */
export const DEFAULT_CLIENT = {
	packageName: 'com.chaoxing.mobile',
	productId: '3',
	versionName: '6.7.5',
	versionCode: '10941',
	apiVersion: '314'
};

/** 客户端特征伪装开关（由设置项同步，默认关闭；关闭时仅在已生成 App UA 的手机域名上使用） */
let spoofClient = false;

export function setSpoofClient(enabled: boolean): void {
	spoofClient = !!enabled;
}

export function isSpoofClient(): boolean {
	return spoofClient;
}

/** md5 小写 hex */
export function md5(value: string): string {
	return crypto.createHash('md5').update(value, 'utf8').digest('hex');
}

/**
 * 按官方 App 结构构造 UA
 *
 * `<httpAgent> (schild:<MD5>) (device:<model>) Language/zh_CN <pkg>/ChaoXingStudy_... (@Kalimdor)_<uniqueId>`
 */
export function buildUserAgent(profile: {
	uniqueId: string;
	deviceModel: string;
	packageName?: string;
	productId?: string;
	versionName?: string;
	versionCode?: string;
	apiVersion?: string;
	httpAgent?: string;
	isAzeroth?: boolean;
}): string {
	const client = { ...DEFAULT_CLIENT, ...profile };
	const channel = profile.isAzeroth ? '@Azeroth' : '@Kalimdor';
	const core =
		`(device:${profile.deviceModel}) Language/zh_CN ${client.packageName}/` +
		`ChaoXingStudy_${client.productId}_${client.versionName}_android_phone_${client.versionCode}_${client.apiVersion} ` +
		`(${channel})_${profile.uniqueId}`;
	const schild = md5(`(schild:${UA_SCHILD_SALT}) ${core}`);
	const httpAgent =
		profile.httpAgent || `Dalvik/2.1.0 (Linux; U; Android 13; ${profile.deviceModel} Build/TP1A.220624.014)`;
	return `${httpAgent} (schild:${schild}) ${core}`;
}

/** 生成 32 位无横线 UUID（按账号持久化） */
export function generateUniqueId(): string {
	return crypto.randomUUID().replace(/-/g, '');
}

/** 从真实机型池里选一个稳定机型（代签账号用） */
const DEVICE_MODELS = [
	'SM-S9010',
	'V2134A',
	'PGT-AN00',
	'PJD110',
	'PJZ110',
	'PGZ110',
	'SM-G9980',
	'M2101K9C',
	'2211133C',
	'LE2100'
];

export function randomDeviceModel(): string {
	return DEVICE_MODELS[Math.floor(Math.random() * DEVICE_MODELS.length)];
}

/**
 * 随机兜底 deviceCode
 *
 * 与 faker 一致：SHA-256(UUID1 + UUID2) 得到 32 字节，重复拼接成 64 字节后 Base64。
 */
export function randomizedDeviceCode(): string {
	const raw = crypto
		.createHash('sha256')
		.update(generateUniqueId() + generateUniqueId())
		.digest();
	return Buffer.concat([raw, raw]).toString('base64');
}

function safeHost(url: string): string {
	try {
		return new URL(url).hostname;
	} catch {
		return '';
	}
}

/** 按请求地址选择 UA：手机端域名使用账号维度稳定的 App UA */
export function uaForUrl(url: string, cookies?: Partial<ChaoxingCookies>): string {
	const host = safeHost(url);
	if (MOBILE_HOSTS.includes(host)) {
		if (cookies && cookies.ua) return cookies.ua;
		if (spoofClient) return cookies?.ua || DESKTOP_UA;
	}
	return DESKTOP_UA;
}

/** 当前账号的 App UA（没有生成时回退桌面 UA） */
export function clientUserAgent(cookies?: Partial<ChaoxingCookies>): string {
	return cookies?.ua || DESKTOP_UA;
}

/** 合并 Cookie：快捷字段 + 完整 jar，configuredFid 覆盖 fid */
export function resolveCookieJar(cookies: Partial<ChaoxingCookies>): Record<string, string> {
	const jar: Record<string, string> = { ...(cookies.jar || {}) };
	// 兼容旧账号：只有快捷字段时补进 jar
	const legacy: Record<string, string | undefined> = {
		fid: cookies.fid,
		uf: cookies.uf,
		_d: cookies._d,
		UID: cookies._uid,
		vc3: cookies.vc3,
		lv: cookies.lv,
		pid: cookies.pid
	};
	for (const [key, value] of Object.entries(legacy)) {
		if (value !== undefined && value !== '' && jar[key] === undefined) jar[key] = String(value);
	}
	// 切学校后 Cookie 中的 fid 必须与 configuredFid 一致
	if (cookies.configuredFid !== undefined && cookies.configuredFid !== '') {
		jar.fid = String(cookies.configuredFid);
	} else if (cookies.fid !== undefined && jar.fid === undefined) {
		jar.fid = String(cookies.fid);
	}
	return jar;
}

/**
 * 序列化 Cookie 串
 *
 * 登录态 Cookie 只附加给超星及其子域；环信等第三方域名不携带超星登录态。
 */
export function cookieSerialize(cookies: Partial<ChaoxingCookies>, url?: string): string {
	const jar = resolveCookieJar(cookies);
	const host = url ? safeHost(url) : '';
	// 第三方域名（环信、云盘图片 CDN）不发送超星登录态
	if (host && /easemob\.com$/.test(host)) return '';
	return Object.entries(jar)
		.filter(([, value]) => value !== undefined && value !== null)
		.map(([key, value]) => `${key}=${value}`)
		.join('; ');
}

/** 解析 Set-Cookie（兼容数组/逗号拼接） */
export function parseSetCookie(setCookie: string | string[] | undefined): Record<string, string> {
	const result: Record<string, string> = {};
	if (!setCookie) return result;
	const list = Array.isArray(setCookie) ? setCookie : setCookie.split(/,(?=\s*[A-Za-z0-9_-]+=)/);
	for (const item of list) {
		const equalIndex = item.indexOf('=');
		const semiIndex = item.indexOf(';');
		if (equalIndex < 0) continue;
		const name = item.substring(0, equalIndex).trim();
		const value = item.substring(equalIndex + 1, semiIndex < 0 ? item.length : semiIndex);
		if (name) result[name] = value;
	}
	return result;
}

/** 把响应 Set-Cookie 合并进账号 Cookie 集合 */
function mergeSetCookie(cookies: Partial<ChaoxingCookies> | undefined, headers: Record<string, any>): void {
	if (!cookies) return;
	const setCookie = headers['set-cookie'] || headers['Set-Cookie'];
	const incoming = parseSetCookie(setCookie);
	if (Object.keys(incoming).length === 0) return;
	const jar = { ...(cookies.jar || {}), ...incoming };
	cookies.jar = jar;
	// 同步快捷字段，旧调用方继续可用
	if (incoming.fid !== undefined) cookies.fid = incoming.fid;
	if (incoming._uid !== undefined) cookies._uid = incoming._uid;
	if (incoming._d !== undefined) cookies._d = incoming._d;
	if (incoming.vc3 !== undefined) cookies.vc3 = incoming.vc3;
	if (incoming.uf !== undefined) cookies.uf = incoming.uf;
}

export interface CxResponse {
	status: number;
	data: string;
	/** 原始响应字节：下载图片等二进制内容时使用（data 是 utf8 文本，会破坏二进制） */
	raw: Buffer;
	headers: Record<string, any>;
}

export interface CxRequestOptions {
	method?: 'GET' | 'POST';
	headers?: Record<string, string>;
	params?: Record<string, any>;
	/** POST 原始 body */
	data?: any;
	/** 禁止跟随跳转（用于识别 302 登录失效） */
	noRedirect?: boolean;
	timeout?: number;
	/** 账号 Cookie：既用于发送，也用于接收响应 Set-Cookie */
	cookies?: Partial<ChaoxingCookies>;
}

/** 原始请求：统一返回字符串，自动处理 gzip 与 302 */
export async function cxRequest(url: string, options: CxRequestOptions = {}): Promise<CxResponse> {
	const baseHeaders: Record<string, string> = {
		'User-Agent': uaForUrl(url, options.cookies)
	};
	// 真实浏览器/App 都会带语言头
	baseHeaders['Accept-Language'] = 'zh-CN,zh;q=0.9,en;q=0.8';

	const mergedHeaders: Record<string, string> = { ...baseHeaders, ...(options.headers || {}) };
	// 空 Cookie（如环信域名）不发送空请求头
	for (const key of Object.keys(mergedHeaders)) {
		if (mergedHeaders[key] === '') delete mergedHeaders[key];
	}

	const response = await axios.request({
		url,
		method: options.method || 'GET',
		headers: mergedHeaders,
		params: options.params,
		data: options.data,
		// 以二进制读取，避免服务端未正确声明编码时出现乱码
		responseType: 'arraybuffer',
		// axios 默认会尝试 JSON.parse，这里统一保留原始文本
		transformResponse: [],
		maxRedirects: options.noRedirect ? 0 : 5,
		validateStatus: () => true,
		decompress: true,
		timeout: options.timeout || 20000
	});

	let buffer = Buffer.from(response.data as any);
	// axios 已解压时 body 不再是 gzip 魔数，这里只做兜底
	if (buffer.length > 2 && buffer[0] === 0x1f && buffer[1] === 0x8b) {
		try {
			buffer = zlib.gunzipSync(buffer);
		} catch {
			/* empty */
		}
	}

	const headers = response.headers as Record<string, any>;
	mergeSetCookie(options.cookies, headers);

	return {
		status: response.status,
		data: buffer.toString('utf8'),
		raw: buffer,
		headers
	};
}

/** 带 Cookie 的 GET */
export function cxGet(
	url: string,
	cookies: Partial<ChaoxingCookies>,
	params?: Record<string, any>,
	extraHeaders?: Record<string, string>
): Promise<CxResponse> {
	return cxRequest(url, {
		method: 'GET',
		params,
		cookies,
		headers: {
			Cookie: cookieSerialize(cookies, url),
			...(extraHeaders || {})
		}
	});
}

/** 带 Cookie 的 POST（表单） */
export function cxPost(
	url: string,
	cookies: Partial<ChaoxingCookies>,
	data: string,
	extraHeaders?: Record<string, string>
): Promise<CxResponse> {
	return cxRequest(url, {
		method: 'POST',
		data,
		cookies,
		headers: {
			'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
			Cookie: cookieSerialize(cookies, url),
			...(extraHeaders || {})
		}
	});
}

/** 把参数对象编码为表单体（空值也保留） */
export function encodeForm(params: Record<string, any>): string {
	const search = new URLSearchParams();
	for (const [key, value] of Object.entries(params)) {
		if (value === undefined || value === null) continue;
		search.append(key, String(value));
	}
	return search.toString();
}

/**
 * 签到提交：POST 表单，参数全部放在请求体
 *
 * 与 App 一致：Content-Type、X-Requested-With、Referer 三个头必须齐全。
 */
export function postSignForm(
	url: string,
	cookies: Partial<ChaoxingCookies>,
	params: Record<string, any>,
	referer?: string,
	extra: { noRedirect?: boolean; headers?: Record<string, string> } = {}
): Promise<CxResponse> {
	return cxRequest(url, {
		method: 'POST',
		data: encodeForm(params),
		cookies,
		noRedirect: extra.noRedirect,
		headers: {
			'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
			'X-Requested-With': 'XMLHttpRequest',
			...(referer ? { Referer: referer } : {}),
			...(extra.headers || {}),
			Cookie: cookieSerialize(cookies, url)
		}
	});
}

export function sleep(ms: number): Promise<void> {
	return new Promise((resolve) => setTimeout(resolve, ms));
}
