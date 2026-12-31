import axios from 'axios';
import type {
	DuifenyiAppLoginResult,
	DuifenyiAppSession,
	DuifenyiCourse,
	DuifenyiProfile,
	DuifenyiSignResult,
	DuifenyiSignStatus
} from './types';
import { emptyDfySignStatus } from './types';

const HOST = 'https://dfapp.duifene.com';
const USER_AGENT = 'okhttp/4.12.0';
const ACCESS_TOKEN_LIFETIME_MILLIS = 30 * 60 * 1000;
const REFRESH_TOKEN_LIFETIME_MILLIS = 7 * 24 * 60 * 60 * 1000;
const REFRESH_AHEAD_MILLIS = 5 * 60 * 1000;

const SUCCESS_MARKERS = ['签到成功', '已签到', '已经签到', '请勿重复签到'];
const RATE_LIMIT_MARKERS = ['过于频繁', '请求频繁', '频繁'];
const EMPTY_MESSAGE_MARKERS = ['没有', '暂无', '不存在', '未找到', '无进行中', '未开始'];
const TIME_FORMATS = [
	/^(\d{4})\/(\d{1,2})\/(\d{1,2}) (\d{1,2}):(\d{2}):(\d{2})$/,
	/^(\d{4})-(\d{1,2})-(\d{1,2}) (\d{1,2}):(\d{2}):(\d{2})$/,
	/^(\d{4})\/(\d{1,2})\/(\d{1,2}) (\d{1,2}):(\d{2})$/,
	/^(\d{4})-(\d{1,2})-(\d{1,2}) (\d{1,2}):(\d{2})$/
];

export class DuifenyiLoginExpiredError extends Error {
	readonly code = 'login_expired';

	constructor(message = '对分易登录已失效，请重新登录') {
		super(message);
		this.name = 'DuifenyiLoginExpiredError';
		Object.setPrototypeOf(this, DuifenyiLoginExpiredError.prototype);
	}
}

export class DuifenyiRateLimitedError extends Error {
	readonly code = 'rate_limited';

	constructor(message = '签到过于频繁') {
		super(message);
		this.name = 'DuifenyiRateLimitedError';
		Object.setPrototypeOf(this, DuifenyiRateLimitedError.prototype);
	}
}

export class DuifenyiAppUnavailableError extends Error {
	readonly code = 'app_unavailable';
	readonly cause?: unknown;

	constructor(message: string, cause?: unknown) {
		super(message);
		this.name = 'DuifenyiAppUnavailableError';
		this.cause = cause;
		Object.setPrototypeOf(this, DuifenyiAppUnavailableError.prototype);
	}
}

export function isDfyLoginExpiredError(error: unknown): error is DuifenyiLoginExpiredError {
	return (
		!!error &&
		typeof error === 'object' &&
		(error as { code?: unknown }).code === 'login_expired'
	);
}

export function isDfyRateLimitedError(error: unknown): error is DuifenyiRateLimitedError {
	return (
		!!error &&
		typeof error === 'object' &&
		(error as { code?: unknown }).code === 'rate_limited'
	);
}

export function isDfyAppUnavailableError(error: unknown): error is DuifenyiAppUnavailableError {
	return (
		!!error &&
		typeof error === 'object' &&
		(error as { code?: unknown }).code === 'app_unavailable'
	);
}

function errorText(error: unknown): string {
	if (!error) return '未知错误';
	if (error instanceof Error) return error.message || error.name;
	return String(error);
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

function booleanOf(obj: Record<string, any> | null | undefined, name: string): boolean {
	if (!obj) return false;
	const value = obj[name];
	if (value === true) return true;
	if (value === false) return false;
	if (typeof value === 'string') return value.trim().toLowerCase() === 'true';
	return false;
}

function numberOf(obj: Record<string, any> | null | undefined, name: string): number | undefined {
	if (!obj) return undefined;
	const value = obj[name];
	if (value === null || value === undefined || typeof value === 'object') return undefined;
	const parsed = Number(value);
	return Number.isFinite(parsed) ? parsed : undefined;
}

function isObject(value: unknown): value is Record<string, any> {
	return !!value && typeof value === 'object' && !Array.isArray(value);
}

function parseJson(text: string): unknown {
	try {
		return JSON.parse(text);
	} catch {
		return null;
	}
}

function encodeQuery(value: string): string {
	return encodeURIComponent(value);
}

function encodePath(value: string): string {
	return encodeURIComponent(value);
}

function isEmptyMessage(message: string): boolean {
	return EMPTY_MESSAGE_MARKERS.some((marker) => message.includes(marker));
}

function isRateLimitedMessage(message: string): boolean {
	return RATE_LIMIT_MARKERS.some((marker) => message.includes(marker));
}

export function dfyTypeText(checkType: string): string {
	switch (String(checkType || '').trim()) {
		case '1':
			return '签到码签到';
		case '2':
			return '二维码签到';
		case '3':
			return '定位签到';
		case '4':
			return '汉字签到';
		default:
			return checkType ? `签到类型 ${checkType}` : '签到';
	}
}

function parseTime(value: string): Date | null {
	const text = String(value || '').trim();
	if (!text) return null;
	const dateMatch = text.match(/\/Date\((-?\d+)/);
	if (dateMatch) {
		const date = new Date(Number(dateMatch[1]));
		return Number.isNaN(date.getTime()) ? null : date;
	}
	const normalized = text.replace('Z', '+00:00').replace(' ', 'T');
	const isoDate = new Date(normalized);
	if (!Number.isNaN(isoDate.getTime())) return isoDate;
	for (const pattern of TIME_FORMATS) {
		const match = text.match(pattern);
		if (!match) continue;
		const year = Number(match[1]);
		const month = Number(match[2]);
		const day = Number(match[3]);
		const hour = Number(match[4]);
		const minute = Number(match[5]);
		const second = Number(match[6] || 0);
		const date = new Date(year, month - 1, day, hour, minute, second);
		if (!Number.isNaN(date.getTime())) return date;
	}
	return null;
}

function remainingSeconds(value: string): number {
	const date = parseTime(value);
	if (!date) return 0;
	return Math.max(0, Math.floor((date.getTime() - Date.now()) / 1000));
}

interface HttpTextResult {
	status: number;
	text: string;
}

async function httpText(
	method: string,
	url: string,
	headers: Record<string, string>,
	data?: unknown
): Promise<HttpTextResult> {
	let response: any;
	try {
		response = await axios.request({
			url,
			method: method as any,
			headers,
			data,
			timeout: 20000,
			transformResponse: [(value: unknown) => value],
			validateStatus: () => true
		});
	} catch (error) {
		throw new DuifenyiAppUnavailableError(
			`对分易 App 接口连接失败：${errorText(error)}`,
			error
		);
	}
	const status = Number(response && response.status) || 0;
	const raw = response && response.data;
	const text = typeof raw === 'string' ? raw : raw == null ? '' : JSON.stringify(raw);
	return { status, text };
}

function parseObject(text: string): Record<string, any> {
	const root = parseJson(text);
	if (!isObject(root)) {
		throw new DuifenyiAppUnavailableError('对分易返回了非 JSON 数据');
	}
	return root;
}

function requireSuccess(root: Record<string, any>, fallback: string): void {
	if (booleanOf(root, 'success')) return;
	const message = stringOf(root, 'message', 'msgbox');
	throw new Error(message || fallback);
}

export function parseDfyAppActivity(root: Record<string, any>): DuifenyiSignStatus | null {
	const data = isObject(root.data) ? root.data : null;
	if (!data || Object.keys(data).length === 0) {
		const message = stringOf(root, 'message', 'msgbox');
		if (isRateLimitedMessage(message)) {
			throw new DuifenyiRateLimitedError(message || '签到过于频繁');
		}
		if (!booleanOf(root, 'success') && !isEmptyMessage(message)) {
			throw new Error(message || '读取当前签到失败');
		}
		return null;
	}
	const body = isObject(data.checkIn) ? data.checkIn : data;
	const activityId = stringOf(body, 'id');
	if (!activityId || activityId === '0') return null;
	const qrToken = stringOf(data, 'qrCode') || stringOf(body, 'qrCode');
	const validDate = stringOf(body, 'validDate');
	const checkType = stringOf(body, 'checkInType');
	const isAttended =
		stringOf(body, 'checkInStatus') === '1' ||
		stringOf(body, 'statusID') === '1' ||
		stringOf(body, 'statusName') === '出勤';
	const status: DuifenyiSignStatus = {
		isActive: true,
		classId: stringOf(body, 'tClassID'),
		checkType,
		typeText: dfyTypeText(checkType),
		remainingSeconds: remainingSeconds(validDate),
		checkId: activityId,
		checkCode: stringOf(body, 'checkInCode'),
		qrState: qrToken,
		activityId,
		roomId: stringOf(body, 'roomID'),
		qrToken,
		validAt: validDate,
		createAt: stringOf(body, 'createrDate', 'createDate'),
		isAttended
	};
	const latitude = numberOf(body, 'latitude');
	const longitude = numberOf(body, 'longitude');
	if (latitude !== undefined) status.latitude = latitude;
	if (longitude !== undefined) status.longitude = longitude;
	return status;
}

export function parseDfyAppSignResult(root: Record<string, any>): DuifenyiSignResult {
	const message = stringOf(root, 'message', 'msgbox');
	if (isRateLimitedMessage(message)) {
		throw new DuifenyiRateLimitedError(message || '签到过于频繁');
	}
	const isFailure = message.includes('未成功') || message.includes('失败');
	const isSuccessText = SUCCESS_MARKERS.some((marker) => message.includes(marker));
	const isSuccess = isFailure ? false : isSuccessText ? true : booleanOf(root, 'success');
	return {
		isSuccess,
		message: message || (isSuccess ? '签到成功' : '对分易签到失败')
	};
}

export function extractDfyQrState(content: string): string {
	const trimmed = String(content || '').trim();
	if (!trimmed) return '';
	try {
		const parsed = new URL(trimmed);
		const state = parsed.searchParams.get('state');
		if (state && state.trim()) return state.trim();
	} catch {}
	const match = trimmed.match(/state=([^&\s]+)/);
	if (match) {
		try {
			return decodeURIComponent(match[1]);
		} catch {
			return match[1];
		}
	}
	return trimmed;
}

export class DuifenyiAppApi {
	private refreshPromise: Promise<void> | null = null;

	constructor(
		private session: DuifenyiAppSession,
		private readonly onSessionUpdated: (session: DuifenyiAppSession) => void
	) {}

	currentSession(): DuifenyiAppSession {
		return { ...this.session };
	}

	async validateSession(): Promise<DuifenyiProfile> {
		await this.request('GET', this.courseListPath());
		return {
			uid: this.session.userId,
			name: this.session.userName,
			studentNumber: '',
			collegeName: '',
			loginName: this.session.loginName
		};
	}

	async fetchCourses(): Promise<DuifenyiCourse[]> {
		const root = await this.request('GET', this.courseListPath());
		requireSuccess(root, '未返回课程列表');
		const data = isObject(root.data) ? root.data : null;
		const courses = data && Array.isArray(data.courses) ? data.courses : null;
		if (!courses) throw new Error('对分易课程数据格式异常');
		const result: DuifenyiCourse[] = [];
		for (const item of courses) {
			if (!isObject(item)) continue;
			const courseId = stringOf(item, 'courseID');
			const courseName = stringOf(item, 'courseName');
			if (!courseId || courseId === '0') continue;
			let classes: Array<{ classId: string; className: string }> = [];
			try {
				classes = await this.fetchClasses(courseId);
			} catch {
				classes = [];
			}
			if (!classes.length) {
				result.push({
					termId: '',
					termName: '',
					courseId,
					courseName,
					classId: '0',
					className: ''
				});
			} else {
				for (const itemClass of classes) {
					result.push({
						termId: '',
						termName: '',
						courseId,
						courseName,
						classId: itemClass.classId,
						className: itemClass.className
					});
				}
			}
		}
		return result;
	}

	async fetchActiveCheckIn(courseId: string): Promise<DuifenyiSignStatus | null> {
		const root = await this.request('GET', `/CK/GetModelByInProgress/${encodePath(courseId)}`);
		return parseDfyAppActivity(root);
	}

	async fetchCheckIn(activityId: string): Promise<DuifenyiSignStatus | null> {
		const root = await this.request('GET', `/CK/GetCheckIn/${encodePath(activityId)}`);
		return parseDfyAppActivity(root);
	}

	async fetchRoomCoordinates(roomId: string): Promise<[number, number] | null> {
		if (!roomId || roomId === '0') return null;
		const root = await this.request('GET', `/CK/room/GetCheckInRoomById/${encodePath(roomId)}`);
		requireSuccess(root, '读取教室坐标失败');
		const data = isObject(root.data) ? root.data : null;
		if (!data) return null;
		const longitude = numberOf(data, 'longitude');
		const latitude = numberOf(data, 'latitude');
		if (longitude === undefined || latitude === undefined) return null;
		return [longitude, latitude];
	}

	signWithCode(code: string): Promise<DuifenyiSignResult> {
		return this.sign('/CK/StudentCheckIn', { checkInCode: code });
	}

	signWithQr(token: string): Promise<DuifenyiSignResult> {
		return this.sign('/CK/QrCodeCheckIn', { checkInCode: token });
	}

	signWithLocation(longitude: number, latitude: number): Promise<DuifenyiSignResult> {
		return this.sign('/CK/CheckInSignInLocation', { latitude, longitude });
	}

	private async sign(path: string, body: Record<string, any>): Promise<DuifenyiSignResult> {
		const root = await this.request('POST', path, body);
		return parseDfyAppSignResult(root);
	}

	private courseListPath(): string {
		switch (String(this.session.userTypeId || '').trim()) {
			case '1':
				return '/Course/GetTeacherCourseList';
			case '3':
				return '/Course/GetAssistantCourseList';
			default:
				return '/Course/GetStudentCourseList';
		}
	}

	private async fetchClasses(courseId: string): Promise<Array<{ classId: string; className: string }>> {
		const root = await this.request(
			'GET',
			`/Class/GetClassListByCourseID/${encodePath(courseId)}/${encodePath(
				this.session.userTypeId || '2'
			)}`
		);
		if (!booleanOf(root, 'success')) return [];
		const data = Array.isArray(root.data) ? root.data : [];
		const result: Array<{ classId: string; className: string }> = [];
		for (const item of data) {
			if (!isObject(item)) continue;
			const classId = stringOf(item, 'classId');
			if (!classId || classId === '0') continue;
			result.push({ classId, className: stringOf(item, 'className') });
		}
		return result;
	}

	private async request(
		method: string,
		path: string,
		body?: Record<string, any>,
		allowRefresh = true
	): Promise<Record<string, any>> {
		await this.ensureFresh();
		const headers: Record<string, string> = {
			Authorization: `Bearer ${this.session.accessToken}`,
			'User-Agent': USER_AGENT
		};
		if (body !== undefined) headers['Content-Type'] = 'application/json';
		const result = await httpText(
			method,
			`${HOST}${path}`,
			headers,
			body !== undefined ? JSON.stringify(body) : undefined
		);
		if (result.status === 401 && allowRefresh) {
			await this.refreshSession(true);
			return this.request(method, path, body, false);
		}
		if (result.status === 401) throw new DuifenyiLoginExpiredError();
		this.classifyHttp(result.status);
		return parseObject(result.text);
	}

	private async ensureFresh(): Promise<void> {
		const now = Date.now();
		if (
			this.session.refreshExpiresAt > now &&
			now < this.session.accessExpiresAt - REFRESH_AHEAD_MILLIS
		) {
			return;
		}
		await this.refreshSession();
	}

	private refreshSession(isForced = false): Promise<void> {
		if (this.refreshPromise) return this.refreshPromise;
		const promise = this.doRefresh(isForced).finally(() => {
			if (this.refreshPromise === promise) this.refreshPromise = null;
		});
		this.refreshPromise = promise;
		return promise;
	}

	private async doRefresh(isForced = false): Promise<void> {
		const now = Date.now();
		if (
			!isForced &&
			this.session.refreshExpiresAt > now &&
			now < this.session.accessExpiresAt - REFRESH_AHEAD_MILLIS
		) {
			return;
		}
		if (!this.session.refreshToken || this.session.refreshExpiresAt <= now) {
			throw new DuifenyiLoginExpiredError();
		}
		const url =
			`${HOST}/Auth/RefreshAccessToken?OldToken=${encodeQuery(this.session.accessToken)}` +
			`&RefreshToken=${encodeQuery(this.session.refreshToken)}`;
		const result = await httpText('GET', url, {
			Authorization: `Bearer ${this.session.accessToken}`,
			'User-Agent': USER_AGENT
		});
		if (result.status === 400 || result.status === 401 || result.status === 403) {
			throw new DuifenyiLoginExpiredError();
		}
		if (result.status < 200 || result.status >= 300) {
			throw new Error(`对分易登录续期失败（HTTP ${result.status}）`);
		}
		const root = parseObject(result.text);
		if (!booleanOf(root, 'success')) throw new DuifenyiLoginExpiredError();
		const data = isObject(root.data) ? root.data : null;
		if (!data) throw new DuifenyiLoginExpiredError();
		const accessToken = stringOf(data, 'token', 'accessToken');
		const refreshToken = stringOf(data, 'refreshToken');
		if (!accessToken) throw new DuifenyiLoginExpiredError();
		const userInfo = isObject(data.userInfo) ? data.userInfo : null;
		const updated: DuifenyiAppSession = {
			accessToken,
			refreshToken: refreshToken || this.session.refreshToken,
			accessExpiresAt: now + ACCESS_TOKEN_LIFETIME_MILLIS,
			refreshExpiresAt: refreshToken
				? now + REFRESH_TOKEN_LIFETIME_MILLIS
				: this.session.refreshExpiresAt,
			userId: stringOf(userInfo, 'userId') || this.session.userId,
			loginName: stringOf(userInfo, 'userLogin') || this.session.loginName,
			userName: stringOf(userInfo, 'userName') || this.session.userName,
			userTypeId: stringOf(userInfo, 'userTypeID') || this.session.userTypeId
		};
		this.session = updated;
		this.onSessionUpdated({ ...updated });
	}

	private classifyHttp(status: number): void {
		if (status === 403 || status === 404 || status === 405) {
			throw new DuifenyiAppUnavailableError(`对分易 App 接口不可用（HTTP ${status}）`);
		}
		if (status < 200 || status >= 300) {
			throw new Error(`对分易请求失败（HTTP ${status}）`);
		}
	}

	static async login(username: string, password: string): Promise<DuifenyiAppLoginResult> {
		const loginName = String(username || '').trim();
		if (!loginName) throw new Error('请输入对分易账号');
		if (!password) throw new Error('请输入对分易密码');
		const result = await httpText(
			'POST',
			`${HOST}/Auth/login`,
			{
				'Content-Type': 'application/json',
				'User-Agent': USER_AGENT
			},
			JSON.stringify({ username: loginName, password })
		);
		if (result.status === 403 || result.status === 404 || result.status === 405) {
			throw new DuifenyiAppUnavailableError(`对分易 App 登录接口不可用（HTTP ${result.status}）`);
		}
		if (result.status === 401) throw new Error('对分易账号或密码错误');
		if (result.status < 200 || result.status >= 300) {
			throw new Error(`对分易登录失败（HTTP ${result.status}）`);
		}
		const root = parseObject(result.text);
		if (!booleanOf(root, 'success')) {
			throw new Error(stringOf(root, 'message', 'msgbox') || '对分易登录失败');
		}
		const data = isObject(root.data) ? root.data : null;
		if (!data) throw new Error('对分易登录响应缺少数据');
		const accessToken = stringOf(data, 'token', 'accessToken');
		const refreshToken = stringOf(data, 'refreshToken');
		if (!accessToken || !refreshToken) throw new Error('对分易登录响应缺少令牌');
		const userInfo = isObject(data.userInfo) ? data.userInfo : null;
		const userId = stringOf(userInfo, 'userId');
		const userLogin = stringOf(userInfo, 'userLogin') || loginName;
		const userName = stringOf(userInfo, 'userName');
		const userTypeId = stringOf(userInfo, 'userTypeID') || '2';
		const now = Date.now();
		const session: DuifenyiAppSession = {
			accessToken,
			refreshToken,
			accessExpiresAt: now + ACCESS_TOKEN_LIFETIME_MILLIS,
			refreshExpiresAt: now + REFRESH_TOKEN_LIFETIME_MILLIS,
			userId,
			loginName: userLogin,
			userName,
			userTypeId
		};
		const profile: DuifenyiProfile = {
			uid: userId,
			name: userName,
			studentNumber: '',
			collegeName: '',
			loginName: userLogin
		};
		return { session, profile };
	}
}
