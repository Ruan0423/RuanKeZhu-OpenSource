import axios from 'axios';
import type { WzjsignActiveSign, WzjsignSignResult, WzjsignStudentInfo } from './types';

const BASE_URL = 'https://v18.teachermate.cn';
const REFERRER_PREFIX = 'https://v18.teachermate.cn/wechat-pro/student/edit?openid=';
const USER_AGENT =
	'Mozilla/5.0 (Linux; Android 5.0; SM-N9100 Build/LRX21V) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/37.0.0.0 Mobile Safari/537.36 > MicroMessenger/6.0.2.56_r958800.520 NetType/WIFI';

const LOGIN_PATTERN = /登录已失效|未登录|请重新登录|请先登录/;

export class WzjsignLoginExpiredError extends Error {
	readonly code = 'login_expired';

	constructor(message = '微助教主页链接已失效，请重新粘贴主页链接') {
		super(message);
		this.name = 'WzjsignLoginExpiredError';
		Object.setPrototypeOf(this, WzjsignLoginExpiredError.prototype);
	}
}

export function isWzjsignLoginExpiredError(error: unknown): error is WzjsignLoginExpiredError {
	return (
		!!error &&
		typeof error === 'object' &&
		(error as { code?: unknown }).code === 'login_expired'
	);
}

export function parseOpenid(link: string): string {
	const trimmed = String(link ?? '')
		.trim()
		.replace(/^["' ]+/, '')
		.replace(/["' ]+$/, '');
	if (!trimmed) throw new Error('请输入微助教主页链接');
	const index = trimmed.toLowerCase().indexOf('openid');
	if (index < 0) return trimmed;
	let rest = trimmed.slice(index + 'openid'.length).replace(/^[=: \t]+/, '');
	const endMatch = rest.match(/[&# \t\r\n"]/);
	if (endMatch && endMatch.index !== undefined) rest = rest.slice(0, endMatch.index);
	const openid = rest.trim();
	if (!openid) throw new Error('主页链接中未找到 openid');
	return openid;
}

interface RequestOptions {
	method?: 'GET' | 'POST';
	data?: unknown;
}

async function requestText(path: string, openid: string, options: RequestOptions = {}): Promise<string> {
	const headers: Record<string, string> = {
		Openid: openid,
		referrer: REFERRER_PREFIX + encodeURIComponent(openid),
		'User-Agent': USER_AGENT,
		Accept: '*/*'
	};
	if (options.data !== undefined) {
		headers['Content-Type'] = 'application/json; charset=utf-8';
	}
	const response = await axios.request({
		url: `${BASE_URL}${path}`,
		method: options.method || 'GET',
		headers,
		data: options.data,
		timeout: 20000,
		transformResponse: [(value: unknown) => value],
		validateStatus: () => true
	});
	const status = response.status;
	if (status === 401 || status === 403) {
		throw new WzjsignLoginExpiredError();
	}
	if (status < 200 || status >= 300) {
		throw new Error(`微助教请求失败（HTTP ${status}）`);
	}
	const raw = response.data;
	const body = typeof raw === 'string' ? raw : raw == null ? '' : JSON.stringify(raw);
	if (LOGIN_PATTERN.test(body.slice(0, 20000))) {
		throw new WzjsignLoginExpiredError();
	}
	return body;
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

function textValue(value: unknown): string | null {
	if (value === null || value === undefined) return null;
	if (typeof value === 'object') return null;
	const text = String(value).trim();
	if (!text || text === 'null') return null;
	return text;
}

function longValue(value: unknown): number | null {
	if (value === null || value === undefined) return null;
	if (typeof value === 'object') return null;
	const text = String(value).trim();
	if (!/^-?\d+$/.test(text)) return null;
	const parsed = Number(text);
	return Number.isFinite(parsed) ? parsed : null;
}

function intValue(value: unknown): number | null {
	if (value === null || value === undefined) return null;
	if (typeof value === 'boolean') return value ? 1 : 0;
	if (typeof value === 'object') return null;
	const text = String(value).trim().toLowerCase();
	if (text === 'true') return 1;
	if (text === 'false') return 0;
	if (!/^-?\d+$/.test(text)) return null;
	const parsed = Number(text);
	return Number.isFinite(parsed) ? parsed : null;
}

function booleanValue(value: unknown): boolean | null {
	if (typeof value === 'boolean') return value;
	if (value === null || value === undefined || typeof value === 'object') return null;
	const text = String(value).trim().toLowerCase();
	if (text === 'true') return true;
	if (text === 'false') return false;
	return null;
}

function stringOf(obj: Record<string, any> | null | undefined, ...names: string[]): string {
	if (!obj) return '';
	for (const name of names) {
		const value = textValue(obj[name]);
		if (value !== null) return value;
	}
	return '';
}

function intValueOf(obj: Record<string, any> | null | undefined, name: string): number | null {
	if (!obj) return null;
	return intValue(obj[name]);
}

function parseStudentName(body: string): string {
	const root = parseJson(body);
	if (!Array.isArray(root)) return '';
	const firstRow = root[0];
	if (!Array.isArray(firstRow)) return '';
	const matched = firstRow.find((element) => isObject(element) && stringOf(element, 'item_name') === '姓名');
	const matchedName = isObject(matched) ? stringOf(matched, 'item_value') : '';
	if (matchedName) return matchedName;
	const fallback = firstRow[2];
	return isObject(fallback) ? stringOf(fallback, 'item_value') : '';
}

function extractSignArray(root: unknown): any[] {
	if (Array.isArray(root)) return root;
	if (!isObject(root)) return [];
	for (const key of ['data', 'activeSigns', 'active_signs', 'result', 'list']) {
		const value = root[key];
		if (Array.isArray(value)) return value;
		if (isObject(value)) {
			for (const innerKey of ['list', 'signs', 'records', 'items', 'activeSigns', 'active_signs']) {
				if (Array.isArray(value[innerKey])) return value[innerKey];
			}
		}
	}
	return [];
}

export async function getStudentInfo(openid: string): Promise<WzjsignStudentInfo> {
	if (!String(openid ?? '').trim()) throw new Error('请先粘贴微助教主页链接');
	const studentBody = await requestText('/wechat-api/v2/students', openid);
	const roleBody = await requestText('/wechat-api/v2/students/role', openid);
	const name = parseStudentName(studentBody);
	let role: Record<string, any> | null = null;
	const parsedRole = parseJson(roleBody);
	if (Array.isArray(parsedRole) && parsedRole.length > 0 && isObject(parsedRole[0])) {
		role = parsedRole[0];
	}
	if (!name && !role) {
		throw new Error('微助教账号信息解析失败，请检查主页链接');
	}
	return {
		openid,
		name: name || stringOf(role, 'item_name', 'name'),
		studentNumber: stringOf(role, 'student_number', 'studentNumber', 'item_student_number'),
		className: stringOf(role, 'class_name', 'className', 'item_class_name'),
		collegeName: stringOf(role, 'college_name', 'collegeName', 'item_college_name'),
		departmentName: stringOf(role, 'department_name', 'departmentName', 'item_department_name')
	};
}

export async function getActiveSigns(openid: string): Promise<WzjsignActiveSign[]> {
	if (!String(openid ?? '').trim()) throw new Error('请先粘贴微助教主页链接');
	const body = await requestText('/wechat-api/v1/class-attendance/student/active_signs', openid);
	const root = parseJson(body);
	if (root === null) throw new Error('微助教签到列表解析失败');
	const signs: WzjsignActiveSign[] = [];
	for (const element of extractSignArray(root)) {
		if (!isObject(element)) continue;
		const courseObj = isObject(element.course) ? element.course : null;
		const signId = longValue(element.signId ?? element.sign_id ?? element.id);
		if (signId === null) continue;
		let courseId = longValue(element.courseId ?? element.course_id);
		if (courseId === null && courseObj) {
			courseId = longValue(courseObj.id ?? courseObj.courseId ?? courseObj.course_id);
		}
		if (courseId === null) continue;
		if (signId <= 0 || courseId <= 0) continue;
		const isQrType = (textValue(element.type) || '').toLowerCase() === 'qr';
		const qrValue = intValue(element.isQR ?? element.isQr ?? element.is_qr ?? element.qr) ?? 0;
		const gpsValue = intValue(element.isGPS ?? element.isGps ?? element.is_gps) ?? 0;
		signs.push({
			courseId,
			signId,
			isGpsSign: gpsValue !== 0,
			isQrSign: isQrType || qrValue !== 0,
			name: stringOf(element, 'name', 'courseName', 'course_name'),
			courseName: stringOf(courseObj, 'name', 'courseName', 'course_name')
		});
	}
	return signs;
}

export async function signIn(
	openid: string,
	courseId: number,
	signId: number,
	latitude: number,
	longitude: number
): Promise<WzjsignSignResult> {
	if (!String(openid ?? '').trim()) throw new Error('请先粘贴微助教主页链接');
	const body = await requestText('/wechat-api/v1/class-attendance/student-sign-in', openid, {
		method: 'POST',
		data: {
			courseId,
			signId,
			lat: latitude,
			lon: longitude
		}
	});
	const parsed = parseJson(body);
	const root = isObject(parsed) ? parsed : null;
	const data = root && isObject(root.data) ? root.data : null;
	const signRank = intValueOf(root, 'signRank') ?? intValueOf(data, 'signRank') ?? 0;
	const message = stringOf(root, 'msgClient', 'msg', 'message');
	if (signRank > 0) {
		return { isSuccess: true, signRank, message: `签到成功，排名第 ${signRank}` };
	}
	if (message.includes('已签到') || message.includes('签到成功')) {
		return { isSuccess: true, signRank: 0, message };
	}
	if (message) {
		return { isSuccess: false, signRank: 0, message };
	}
	if (root && booleanValue(root.success) === true) {
		return { isSuccess: true, signRank: 0, message: '签到成功' };
	}
	if (intValueOf(root, 'code') === 0) {
		return { isSuccess: true, signRank: 0, message: '签到成功' };
	}
	return { isSuccess: false, signRank: 0, message: '微助教签到失败' };
}
