import axios from 'axios';
import type {
	DuifenyiCookie,
	DuifenyiCourse,
	DuifenyiProfile,
	DuifenyiSignResult,
	DuifenyiSignStatus
} from './types';
import { emptyDfySignStatus } from './types';
import { dfyTypeText, DuifenyiLoginExpiredError } from './app-api';

const HOST = 'https://www.duifene.com';
const USER_AGENT =
	'Mozilla/5.0 (iPhone; CPU iPhone OS 16_6 like Mac OS X) AppleWebKit/605.1.15 (KHTML, like Gecko) Mobile/15E148 MicroMessenger/8.0.40(0x1800282a) NetType/WIFI Language/zh_CN';
const SIGN_REFERER = 'https://www.duifene.com/_CheckIn/MB/CheckInStudent.aspx?moduleid=16&pasd=';
const LOGIN_PATTERN =
	/登录已失效|请重新登录|请先登录|LoginInfo\.ashx|P\.aspx\?authtype|login\.aspx/i;
const VOID_TAGS = new Set([
	'area',
	'base',
	'br',
	'col',
	'embed',
	'hr',
	'img',
	'input',
	'link',
	'meta',
	'param',
	'source',
	'track',
	'wbr'
]);

export interface DuifenyiWebLoginResult {
	profile: DuifenyiProfile;
	courses: DuifenyiCourse[];
	cookies: DuifenyiCookie[];
}

function originOf(url: string): string {
	try {
		return new URL(url).origin;
	} catch {
		return HOST;
	}
}

function hostMatches(cookieHost: string, urlHost: string): boolean {
	if (!cookieHost) return true;
	if (cookieHost === urlHost) return true;
	try {
		const cookieOrigin = originOf(cookieHost);
		return cookieOrigin === urlHost || urlHost.endsWith(cookieOrigin.replace(/^https?:\/\//, ''));
	} catch {
		return false;
	}
}

export class DuifenyiCookieJar {
	private cookies: DuifenyiCookie[];

	constructor(cookies: DuifenyiCookie[] = []) {
		this.cookies = Array.isArray(cookies)
			? cookies
					.filter((item) => item && item.name && item.value !== undefined)
					.map((item) => ({
						host: String(item.host || HOST),
						name: String(item.name),
						value: String(item.value)
					}))
			: [];
	}

	cookieHeader(url: string): string {
		const host = originOf(url);
		return this.cookies
			.filter((item) => hostMatches(item.host, host))
			.map((item) => `${item.name}=${item.value}`)
			.join('; ');
	}

	capture(url: string, setCookie: unknown): void {
		if (!setCookie) return;
		const list = Array.isArray(setCookie) ? setCookie : [setCookie];
		const host = originOf(url);
		for (const raw of list) {
			const text = String(raw || '');
			if (!text) continue;
			const parts = text.split(';');
			const pair = parts[0];
			const index = pair.indexOf('=');
			if (index <= 0) continue;
			const name = pair.slice(0, index).trim();
			const value = pair.slice(index + 1).trim();
			if (!name) continue;
			const isDeleted = parts.some((part) => /^\s*max-age\s*=\s*0\s*$/i.test(part));
			const existing = this.cookies.find((item) => item.name === name && item.host === host);
			if (isDeleted || value === '') {
				this.cookies = this.cookies.filter((item) => !(item.name === name && item.host === host));
				continue;
			}
			if (existing) existing.value = value;
			else this.cookies.push({ host, name, value });
		}
	}

	snapshot(): DuifenyiCookie[] {
		return this.cookies.map((item) => ({ ...item }));
	}
}

function errorText(error: unknown): string {
	if (!error) return '未知错误';
	if (error instanceof Error) return error.message || error.name;
	return String(error);
}

interface RawResponse {
	status: number;
	text: string;
}

async function requestRaw(
	jar: DuifenyiCookieJar,
	method: string,
	url: string,
	options: {
		headers?: Record<string, string>;
		data?: string;
		isForm?: boolean;
	} = {}
): Promise<RawResponse> {
	let currentUrl = url;
	let currentMethod = method.toUpperCase();
	let currentData = options.data;
	const headers: Record<string, string> = {
		'User-Agent': USER_AGENT,
		...(options.headers || {})
	};
	if (options.isForm) headers['Content-Type'] = 'application/x-www-form-urlencoded';
	for (let hop = 0; hop < 6; hop++) {
		const cookie = jar.cookieHeader(currentUrl);
		if (cookie) headers.Cookie = cookie;
		else delete headers.Cookie;
		let response: any;
		try {
			response = await axios.request({
				url: currentUrl,
				method: currentMethod as any,
				headers,
				data: currentData,
				timeout: 20000,
				maxRedirects: 0,
				transformResponse: [(value: unknown) => value],
				validateStatus: () => true
			});
		} catch (error) {
			throw new Error(`对分易网络请求失败：${errorText(error)}`);
		}
		const responseHeaders = (response && response.headers) || {};
		const setCookie =
			responseHeaders['set-cookie'] ||
			responseHeaders['Set-Cookie'] ||
			responseHeaders['SET-COOKIE'];
		jar.capture(currentUrl, setCookie);
		const status = Number(response && response.status) || 0;
		const location = responseHeaders.location || responseHeaders.Location;
		if ([301, 302, 303, 307, 308].includes(status) && location) {
			let nextUrl = String(location);
			try {
				nextUrl = new URL(nextUrl, currentUrl).toString();
			} catch {}
			if (
				status === 303 ||
				((status === 301 || status === 302) && currentMethod === 'POST')
			) {
				currentMethod = 'GET';
				currentData = undefined;
				delete headers['Content-Type'];
			}
			currentUrl = nextUrl;
			continue;
		}
		const raw = response && response.data;
		return {
			status,
			text: typeof raw === 'string' ? raw : raw == null ? '' : JSON.stringify(raw)
		};
	}
	throw new Error('对分易请求重定向次数过多');
}

async function executeRaw(
	jar: DuifenyiCookieJar,
	method: string,
	url: string,
	options: {
		headers?: Record<string, string>;
		data?: string;
		isForm?: boolean;
	} = {}
): Promise<string> {
	const result = await requestRaw(jar, method, url, options);
	if (result.status === 401 || result.status === 403) throw new DuifenyiLoginExpiredError();
	if (result.status < 200 || result.status >= 300) {
		throw new Error(`对分易请求失败（HTTP ${result.status}）`);
	}
	return result.text;
}

async function executePage(
	jar: DuifenyiCookieJar,
	method: string,
	url: string,
	options: {
		headers?: Record<string, string>;
		data?: string;
		isForm?: boolean;
	} = {}
): Promise<string> {
	const body = await executeRaw(jar, method, url, options);
	if (LOGIN_PATTERN.test(body.slice(0, 20000))) throw new DuifenyiLoginExpiredError();
	return body;
}

function encodeForm(fields: Record<string, string>): string {
	return Object.entries(fields)
		.map(([key, value]) => `${encodeURIComponent(key)}=${encodeURIComponent(value)}`)
		.join('&');
}

function parseJson(text: string): unknown {
	try {
		return JSON.parse(text);
	} catch {
		return null;
	}
}

function isObject(value: unknown): value is Record<string, any> {
	return !!value && typeof value === 'object' && !Array.isArray(value);
}

function stringOf(obj: Record<string, any> | null | undefined, ...names: string[]): string {
	if (!obj) return '';
	for (const name of names) {
		const value = obj[name];
		if (value === null || value === undefined || typeof value === 'object') continue;
		const text = String(value).trim();
		if (text) return text;
	}
	return '';
}

function escapeRegex(value: string): string {
	return value.replace(/[.*+?^${}()|[\]\\]/g, '\\$&');
}

function inputValueById(html: string, id: string): string | null {
	const escaped = escapeRegex(id);
	const patterns = [
		new RegExp(`(?:id|name)\\s*=\\s*["']${escaped}["'][^>]*?\\bvalue\\s*=\\s*["']([^"']*)["']`, 'i'),
		new RegExp(`\\bvalue\\s*=\\s*["']([^"']*)["'][^>]*?(?:id|name)\\s*=\\s*["']${escaped}["']`, 'i')
	];
	for (const pattern of patterns) {
		const match = pattern.exec(html);
		const value = match && match[1] ? match[1].trim() : '';
		if (value) return value;
	}
	return null;
}

function assignedValue(html: string, name: string): string | null {
	const escaped = escapeRegex(name);
	const patterns = [
		new RegExp(`(?:var|let|const)\\s+${escaped}\\s*=\\s*(?:"([^"]*)"|'([^']*)'|([^;\\r\\n]*))`, 'i'),
		new RegExp(`["']${escaped}["']\\s*:\\s*(?:"([^"]*)"|'([^']*)'|([^,}\\r\\n]*))`, 'i'),
		new RegExp(`\\b${escaped}\\s*:\\s*(?:"([^"]*)"|'([^']*)'|([^,}\\r\\n]*))`, 'i')
	];
	for (const pattern of patterns) {
		const match = pattern.exec(html);
		if (!match) continue;
		for (let index = 1; index < match.length; index++) {
			const value = String(match[index] || '').trim();
			if (value) return value;
		}
	}
	return null;
}

function firstValue(html: string, names: string[]): string | null {
	for (const name of names) {
		const byId = inputValueById(html, name);
		if (byId) return byId;
		const assigned = assignedValue(html, name);
		if (assigned) return assigned;
	}
	return null;
}

function decodeHtmlEntities(text: string): string {
	return text
		.replace(/&nbsp;/gi, ' ')
		.replace(/&amp;/gi, '&')
		.replace(/&lt;/gi, '<')
		.replace(/&gt;/gi, '>')
		.replace(/&quot;/gi, '"')
		.replace(/&#39;/g, "'")
		.replace(/&#(\d+);/g, (_match, code) => {
			const num = Number(code);
			return Number.isFinite(num) ? String.fromCharCode(num) : '';
		});
}

function cleanHtmlText(raw: string): string {
	const withoutTags = raw.replace(/<[^>]*>/g, ' ');
	const decoded = decodeHtmlEntities(withoutTags);
	return decoded
		.replace(/ /g, ' ')
		.replace(/　/g, ' ')
		.replace(/\s+/g, ' ')
		.trim();
}

function htmlTextById(html: string, id: string): string {
	const escaped = escapeRegex(id);
	const openPattern = new RegExp(
		`<([a-zA-Z][\\w:-]*)\\b[^>]*\\bid\\s*=\\s*["']${escaped}["'][^>]*>`,
		'i'
	);
	const open = openPattern.exec(html);
	if (!open) return '';
	const tagName = open[1];
	const startIndex = open.index + open[0].length;
	const tagPattern = new RegExp(`<\\s*(/?)\\s*${escapeRegex(tagName)}\\b[^>]*>`, 'gi');
	tagPattern.lastIndex = startIndex;
	let depth = 1;
	let cursor = startIndex;
	while (depth > 0) {
		const tag = tagPattern.exec(html);
		if (!tag) break;
		const isClosing = tag[1] === '/';
		const isSelfClosing = tag[0].trimEnd().endsWith('/>');
		if (isClosing) {
			depth--;
			if (depth === 0) {
				return cleanHtmlText(html.slice(startIndex, tag.index));
			}
		} else if (!isSelfClosing && !VOID_TAGS.has(tagName.toLowerCase())) {
			depth++;
		}
		cursor = tag.index + tag[0].length;
		tagPattern.lastIndex = cursor;
	}
	return cleanHtmlText(html.slice(startIndex));
}

function parseSignJson(body: string): DuifenyiSignResult {
	const root = isObject(parseJson(body)) ? (parseJson(body) as Record<string, any>) : null;
	let message = stringOf(root, 'msgbox', 'msg', 'message', 'errMsg', 'Msg');
	if (!message) message = cleanHtmlText(body).slice(0, 100);
	const isSuccess =
		message.includes('签到成功') || message.includes('已签到') || message === '1';
	return {
		isSuccess,
		message: message || (isSuccess ? '签到成功' : '对分易签到失败')
	};
}

function parseSignStatus(body: string): DuifenyiSignStatus {
	if (!/HFChecktype/i.test(body)) return emptyDfySignStatus();
	const checkType = firstValue(body, ['HFChecktype', 'HFCheckType', 'checkType', 'checktype']) || '';
	const normalizedType = checkType.trim().toLowerCase();
	const isActive =
		normalizedType.length > 0 &&
		!['0', 'false', 'null', 'undefined', '-1'].includes(normalizedType);
	if (!isActive) return emptyDfySignStatus();
	let qrState = firstValue(body, [
		'HFQrCodeState',
		'HFQRCodeState',
		'HFCheckQrState',
		'HFCheckQRState',
		'QRCodeState',
		'QrCodeState',
		'qrState'
	]);
	if (!qrState) {
		const match = body.match(/QrCodeCheckOK\.aspx\?state=([^"'&\s<>]+)/);
		qrState = match ? match[1] : '';
	}
	const status = emptyDfySignStatus();
	status.isActive = true;
	status.classId =
		firstValue(body, ['HFClassID', 'HFClassId', 'HFClassid', 'classid']) || '';
	status.checkType = normalizedType;
	status.typeText = dfyTypeText(normalizedType);
	status.remainingSeconds =
		Number.parseInt(firstValue(body, ['HFSeconds', 'seconds']) || '0', 10) || 0;
	status.checkId =
		firstValue(body, [
			'HFCheckId',
			'HFCheckID',
			'HFCheckinId',
			'HFCheckInID',
			'CheckId',
			'checkId'
		]) || '';
	status.activityId = status.checkId;
	status.checkCode =
		firstValue(body, [
			'HFCheckCodeKey',
			'HFCheckCode',
			'HFCheckNumber',
			'CheckCode',
			'checkincode'
		]) || '';
	status.qrState = qrState || '';
	status.qrToken = status.qrState;
	const latitude = Number(
		firstValue(body, [
			'HFRoomLatitude',
			'HFClassRoomLatitude',
			'ClassRoomLatitude',
			'HFCheckLatitude',
			'CheckLatitude',
			'latitude'
		]) || 'NaN'
	);
	const longitude = Number(
		firstValue(body, [
			'HFRoomLongitude',
			'HFClassRoomLongitude',
			'ClassRoomLongitude',
			'HFCheckLongitude',
			'CheckLongitude',
			'longitude'
		]) || 'NaN'
	);
	if (Number.isFinite(latitude)) status.latitude = latitude;
	if (Number.isFinite(longitude)) status.longitude = longitude;
	return status;
}

export async function webLogin(
	username: string,
	password: string
): Promise<DuifenyiWebLoginResult> {
	const loginName = String(username || '').trim();
	if (!loginName) throw new Error('请输入对分易账号');
	if (!password) throw new Error('请输入对分易密码');
	const jar = new DuifenyiCookieJar();
	try {
		await requestRaw(jar, 'GET', `${HOST}/`);
	} catch {}
	const body = await executeRaw(jar, 'POST', `${HOST}/AppCode/LoginInfo.ashx`, {
		headers: { Referer: `${HOST}/AppGate.aspx` },
		data: encodeForm({ action: 'loginmb', loginname: loginName, password }),
		isForm: true
	});
	const root = isObject(parseJson(body)) ? (parseJson(body) as Record<string, any>) : null;
	const msgbox = stringOf(root, 'msgbox');
	if (msgbox !== '登录成功') {
		throw new Error(msgbox || '账号或密码错误');
	}
	const profile = await webGetProfile(jar);
	const courses = await webGetCourses(jar);
	return { profile, courses, cookies: jar.snapshot() };
}

async function fetchUserId(jar: DuifenyiCookieJar): Promise<string> {
	const body = await executeRaw(jar, 'GET', `${HOST}/_UserCenter/MB/index.aspx`);
	const uid = inputValueById(body, 'hidUID');
	if (!uid) throw new DuifenyiLoginExpiredError();
	return uid;
}

export async function webGetProfile(jar: DuifenyiCookieJar): Promise<DuifenyiProfile> {
	const body = await executeRaw(jar, 'GET', `${HOST}/_UserCenter/PC/PersonalDetials.aspx`);
	const name = htmlTextById(body, 'aUserName');
	if (!name) throw new DuifenyiLoginExpiredError();
	const profileUid = inputValueById(body, 'HFUserID') || inputValueById(body, 'hidUID');
	let uid = '';
	try {
		uid = await fetchUserId(jar);
	} catch {}
	if (!uid) uid = profileUid || '';
	if (!uid) throw new DuifenyiLoginExpiredError();
	return {
		uid,
		name,
		studentNumber: htmlTextById(body, 'aUserNO'),
		collegeName: htmlTextById(body, 'aSchool'),
		loginName: htmlTextById(body, 'aLoginName')
	};
}

export async function webGetCourses(jar: DuifenyiCookieJar): Promise<DuifenyiCourse[]> {
	const body = await executeRaw(jar, 'POST', `${HOST}/_UserCenter/CourseInfo.ashx`, {
		headers: { Referer: `${HOST}/_UserCenter/PC/CenterStudent.aspx` },
		data: encodeForm({ action: 'getstudentcourse', classtypeid: '2' }),
		isForm: true
	});
	const root = parseJson(body);
	if (Array.isArray(root)) {
		const courses = root
			.filter((item): item is Record<string, any> => isObject(item))
			.map((item) => ({
				termId: stringOf(item, 'TermID'),
				termName: stringOf(item, 'TermName'),
				courseId: stringOf(item, 'CourseID'),
				courseName: stringOf(item, 'CourseName'),
				classId: stringOf(item, 'TClassID'),
				className: stringOf(item, 'ClassName')
			}))
			.filter((item) => item.courseId);
		return courses;
	}
	const message = stringOf(isObject(root) ? root : null, 'msgbox', 'msg', 'error');
	if (message || LOGIN_PATTERN.test(body.slice(0, 20000))) {
		throw new DuifenyiLoginExpiredError();
	}
	throw new Error('对分易课程列表解析失败');
}

export async function webCheckSignStatus(
	jar: DuifenyiCookieJar,
	classId: string
): Promise<DuifenyiSignStatus> {
	const url =
		`${HOST}/_CheckIn/MB/TeachCheckIn.aspx?classid=${encodeURIComponent(classId)}` +
		`&temps=0&checktype=1&isrefresh=0&timeinterval=0&roomid=0&match=`;
	const body = await executePage(jar, 'GET', url, {
		headers: { Referer: url }
	});
	return parseSignStatus(body);
}

export async function webSignWithCode(
	jar: DuifenyiCookieJar,
	uid: string,
	code: string
): Promise<DuifenyiSignResult> {
	const body = await executePage(jar, 'POST', `${HOST}/_CheckIn/CheckIn.ashx`, {
		headers: { Referer: SIGN_REFERER },
		data: encodeForm({ action: 'studentcheckin', studentid: uid, checkincode: code }),
		isForm: true
	});
	return parseSignJson(body);
}

export async function webSignWithQr(
	jar: DuifenyiCookieJar,
	state: string
): Promise<DuifenyiSignResult> {
	const body = await executePage(
		jar,
		'GET',
		`${HOST}/_CheckIn/MB/QrCodeCheckOK.aspx?state=${encodeURIComponent(state)}`,
		{ headers: { Referer: SIGN_REFERER } }
	);
	const message = htmlTextById(body, 'DivOK');
	if (!message) {
		throw new Error('当前登录方式无法完成二维码签到，请重新登录后重试');
	}
	return {
		isSuccess: message.includes('签到成功') || message.includes('已签到'),
		message
	};
}

export async function webSignWithLocation(
	jar: DuifenyiCookieJar,
	uid: string,
	longitude: number,
	latitude: number
): Promise<DuifenyiSignResult> {
	const randomizedLongitude = longitude + (Math.random() * 2 - 1) * 0.000089;
	const randomizedLatitude = latitude + (Math.random() * 2 - 1) * 0.000089;
	const body = await executePage(jar, 'POST', `${HOST}/_CheckIn/CheckInRoomHandler.ashx`, {
		headers: { Referer: SIGN_REFERER },
		data: encodeForm({
			action: 'signin',
			sid: uid,
			longitude: randomizedLongitude.toFixed(8),
			latitude: randomizedLatitude.toFixed(8)
		}),
		isForm: true
	});
	return parseSignJson(body);
}
