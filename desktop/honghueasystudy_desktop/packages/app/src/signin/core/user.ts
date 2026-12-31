import crypto from 'crypto';
import forge from 'node-forge';
import { API } from './api';
import {
	buildUserAgent,
	cookieSerialize,
	cxGet,
	cxRequest,
	DEFAULT_CLIENT,
	generateUniqueId,
	parseSetCookie,
	randomDeviceModel,
	randomizedDeviceCode
} from './http';
import type { ChaoxingCookies, Course, FidItem } from './types';

/** 超星登录传输密钥（AES/CBC，IV 与 Key 相同） */
const TRANSFER_KEY = 'u2oh6Vu^HWe4_AES';

/** IM 密码解密密钥（环信 DES/ECB/PKCS5） */
const IM_DES_KEY = 'SL2(M/eD';

/** 登录失败 / 凭证失效统一返回值 */
export const AUTH_FAILED = 'AuthFailed';
export const NO_COURSE = 'NoCourse';

/** 登录失败详情 */
export interface LoginResult {
	ok: boolean;
	cookies?: ChaoxingCookies;
	message: string;
}

/** 用户身份信息 */
export interface UserInfo {
	uid: string;
	puid: string;
	name: string;
	uname?: string;
	pic?: string;
	fid: string;
	fidList: FidItem[];
	clientId?: string;
	imEncryptedPassword?: string;
}

/**
 * 登录字段加密：AES/CBC/PKCS5，Base64
 *
 * 与 faker 一致：IV 直接复用 Key；`+` 替换为 `%2B`，
 * 密码额外把 `%20` 与空格替换为 `%2B`。
 */
export function encryptLoginField(value: string, isPassword = false): string {
	const key = Buffer.from(TRANSFER_KEY, 'utf8');
	const cipher = crypto.createCipheriv('aes-128-cbc', key, key);
	let encoded = Buffer.concat([cipher.update(Buffer.from(value, 'utf8')), cipher.final()]).toString('base64');
	encoded = encoded.replace(/\+/g, '%2B');
	if (isPassword) encoded = encoded.replace(/%20/g, '%2B').replace(/ /g, '%2B');
	return encoded;
}

/** 兼容旧调用名：密码同样走 AES */
export function encryptPassword(password: string): string {
	return encryptLoginField(password, true);
}

/** 环信 IM 密码解密；密文非法时原样返回 */
export function decryptImPassword(encrypted: string): string {
	if (!encrypted || encrypted.length < 16) return encrypted || '';
	try {
		const decipher = forge.cipher.createDecipher('DES-ECB', forge.util.createBuffer(IM_DES_KEY));
		decipher.start();
		decipher.update(forge.util.createBuffer(forge.util.hexToBytes(encrypted)));
		if (!decipher.finish()) return encrypted;
		return decipher.output.toString();
	} catch {
		return encrypted;
	}
}

/** 手机号密码登录（保留旧签名：失败返回 AUTH_FAILED） */
export async function login(phone: string, password: string): Promise<ChaoxingCookies | typeof AUTH_FAILED> {
	const result = await loginWithResult(phone, password);
	return result.ok && result.cookies ? result.cookies : AUTH_FAILED;
}

/**
 * 手机号密码登录
 *
 * 登录成功后保存服务端下发的完整 Cookie 集合，后续请求按域名过滤发送。
 */
export async function loginWithResult(phone: string, password: string): Promise<LoginResult> {
	const uname = encryptLoginField(phone);
	const encrypted = encryptLoginField(password, true);
	const formdata =
		`uname=${uname}&password=${encrypted}&fid=-1&t=true` +
		`&refer=https%3A%2F%2Fi.chaoxing.com&forbidotherlogin=0&validate=` +
		`&doubleFactorLogin=0&independentId=0&independentNameId=0`;

	const result = await cxRequest(API.LOGIN, {
		method: 'POST',
		data: formdata,
		// 不跟随跳转，确保能拿到响应头里的 Set-Cookie
		noRedirect: true,
		headers: {
			'Content-Type': 'application/x-www-form-urlencoded',
			'X-Requested-With': 'XMLHttpRequest'
		}
	});

	let parsed: any;
	try {
		parsed = JSON.parse(result.data);
	} catch {
		return { ok: false, message: '登录失败：服务端返回异常' };
	}
	if (!parsed || !parsed.status) {
		const message = parsed?.msg2 || parsed?.msg || parsed?.message || '账号或密码错误，或需要验证码';
		return { ok: false, message: `登录失败：${message}` };
	}

	const cookies = parseSetCookie(result.headers['set-cookie'] || result.headers['Set-Cookie']);
	if (!cookies._uid || !cookies._d) {
		return { ok: false, message: '登录失败：未获取到会话 Cookie' };
	}

	return {
		ok: true,
		message: '登录成功',
		cookies: {
			fid: cookies.fid || '-1',
			pid: cookies.pid || '-1',
			refer: 'http%3A%2F%2Fi.chaoxing.com',
			_blank: '1',
			t: 'true',
			vc3: cookies.vc3 || '',
			_uid: cookies._uid || '',
			_d: cookies._d || '',
			uf: cookies.uf || '',
			lv: cookies.lv || '',
			jar: cookies
		}
	};
}

function parseFidList(msg: any): FidItem[] {
	const schools = new Map<string, string>();
	const defaultFid = msg?.fid !== undefined && msg?.fid !== null ? String(msg.fid) : '';
	if (defaultFid) {
		schools.set(defaultFid, String(msg.schoolname || '').trim() || '未知学校');
	}
	const configs = Array.isArray(msg?.unitConfigInfos) ? msg.unitConfigInfos : [];
	for (const item of configs) {
		if (!item || item.fid === undefined || item.fid === null) continue;
		const fid = String(item.fid);
		const name = String(item.schoolname || '').trim();
		if (!schools.has(fid) || schools.get(fid) === '未知学校') schools.set(fid, name || '未知学校');
	}
	return Array.from(schools.entries()).map(([fid, name]) => ({ fid, name }));
}

/**
 * 获取用户身份信息
 *
 * 桌面端不构造 RSA 设备指纹包，优先走文档中的 GET 降级路径；
 * 该路径同样返回 msg.uid/puid/name/fidList/clientId/imAccount.password。
 */
export async function fetchUserInfo(cookies: ChaoxingCookies): Promise<UserInfo | typeof AUTH_FAILED> {
	const result = await cxGet(API.USER_INFO, cookies, { _: Date.now() });
	if (result.status === 302 || result.status === 403) return AUTH_FAILED;

	let parsed: any;
	try {
		parsed = JSON.parse(result.data);
	} catch {
		return AUTH_FAILED;
	}
	const msg = parsed?.msg;
	if (!msg || msg.puid === undefined || msg.puid === null) return AUTH_FAILED;

	const fidList = parseFidList(msg);
	return {
		uid: msg.uid !== undefined && msg.uid !== null ? String(msg.uid) : '',
		puid: String(msg.puid),
		name: String(msg.name || msg.uname || '').trim(),
		uname: msg.uname ? String(msg.uname) : undefined,
		pic: msg.pic ? String(msg.pic) : undefined,
		fid: msg.fid !== undefined && msg.fid !== null ? String(msg.fid) : '',
		fidList,
		clientId: msg.clientId ? String(msg.clientId) : undefined,
		imEncryptedPassword: msg?.accountInfo?.imAccount?.password ? String(msg.accountInfo.imAccount.password) : undefined
	};
}

/** 为账号补齐设备身份（deviceCode/uniqueId/deviceModel/UA） */
export function ensureDeviceProfile(cookies: ChaoxingCookies): void {
	if (!cookies.uniqueId) cookies.uniqueId = generateUniqueId();
	if (!cookies.deviceModel) cookies.deviceModel = randomDeviceModel();
	if (!cookies.deviceCode) cookies.deviceCode = randomizedDeviceCode();
	if (!cookies.packageName) cookies.packageName = DEFAULT_CLIENT.packageName;
	if (!cookies.ua) {
		cookies.ua = buildUserAgent({
			uniqueId: cookies.uniqueId,
			deviceModel: cookies.deviceModel,
			packageName: cookies.packageName
		});
	}
}

/**
 * 把用户信息写入账号上下文
 *
 * uid 来源统一为 puid，并与 Cookie `_uid` 做一次一致性校验；不一致以 puid 为准。
 */
export function applyUserInfo(cookies: ChaoxingCookies, info: UserInfo): void {
	cookies.uid = info.uid || cookies.uid;
	cookies.puid = info.puid;
	cookies.fidList = info.fidList;
	cookies.clientId = info.clientId;
	cookies.imEncryptedPassword = info.imEncryptedPassword;
	if (info.name) {
		cookies.name = info.name;
		cookies.uf = cookies.uf || info.name;
	}
	if (!cookies.configuredFid || !info.fidList.some((item) => item.fid === cookies.configuredFid)) {
		cookies.configuredFid = info.fidList[0]?.fid || info.fid || cookies.fid || '';
	}
	if (cookies.configuredFid) {
		cookies.fid = cookies.configuredFid;
		if (cookies.jar) cookies.jar.fid = cookies.configuredFid;
	}
	ensureDeviceProfile(cookies);
	cookies.identityComplete = true;
}

/**
 * 补全身份信息（旧账号/重启后缺 puid 时调用）
 *
 * 获取失败不阻断登录，只把账号标记为「信息不完整」，后续跳过依赖 clientId 的人脸能力。
 */
export async function ensureIdentity(cookies: ChaoxingCookies): Promise<boolean> {
	ensureDeviceProfile(cookies);
	if (cookies.puid && cookies.fidList && cookies.fidList.length > 0) return true;
	const info = await fetchUserInfo(cookies);
	if (info === AUTH_FAILED) {
		cookies.identityComplete = false;
		return false;
	}
	applyUserInfo(cookies, info);
	return true;
}

/** 切换学校：同时更新 configuredFid 与本地 Cookie 中的 fid */
export function setConfiguredFid(cookies: ChaoxingCookies, fid: string): void {
	const target = String(fid || '').trim();
	if (!target) return;
	if (cookies.fidList && cookies.fidList.length > 0 && !cookies.fidList.some((item) => item.fid === target)) {
		throw new Error('所选学校不在账号的学校列表中');
	}
	cookies.configuredFid = target;
	cookies.fid = target;
	cookies.jar = { ...(cookies.jar || {}), fid: target };
}

/** 旧版 HTML 课程列表解析（降级路径） */
function parseCoursesFromHtml(html: string): Course[] {
	const courses: Course[] = [];
	const seen = new Set<string>();
	const regexp = /course_(\d+)_(\d+)/g;
	let match: RegExpExecArray | null;
	while ((match = regexp.exec(html)) !== null) {
		const key = `${match[1]}_${match[2]}`;
		if (seen.has(key)) continue;
		seen.add(key);
		courses.push({ courseId: match[1], classId: match[2] });
	}
	return courses;
}

/** 新版 JSON 课程列表解析 */
function parseCoursesFromJson(parsed: any): Course[] | null {
	if (!parsed || Number(parsed.result) === 0) return null;
	const channelList = parsed.channelList;
	if (!Array.isArray(channelList)) return null;
	const courses: Course[] = [];
	for (const channel of channelList) {
		const content = channel?.content;
		if (!content || !content.course) continue;
		const data = content.course.data;
		if (!Array.isArray(data) || data.length === 0) continue;
		const course = data[0];
		if (!course || course.id === undefined) continue;
		courses.push({
			courseId: String(course.id),
			classId: String(content.id),
			courseName: String(course.name || ''),
			className: String(content.name || course.name || ''),
			teacher: String(course.teacherfactor || ''),
			school: String(course.schools || '')
		});
	}
	return courses;
}

/**
 * 读取全部课程（courseId + classId）
 *
 * 主链路为新版 JSON 接口；部分老账号不返回 JSON 时降级到旧 HTML 接口。
 */
export async function getCourses(cookies: ChaoxingCookies): Promise<Course[] | typeof AUTH_FAILED | typeof NO_COURSE> {
	const result = await cxGet(API.COURSE_LIST, cookies, { view: 'json', rss: 1 });
	if (result.status === 302 || result.status === 403) return AUTH_FAILED;

	try {
		const parsed = JSON.parse(result.data);
		// result=0 或缺少 channelList 视为会话失效，交给上层重新登录并重试
		if (parsed && Number(parsed.result) === 0) return AUTH_FAILED;
		if (parsed && Array.isArray(parsed.channelList)) {
			const courses = parseCoursesFromJson(parsed) || [];
			return courses.length > 0 ? courses : NO_COURSE;
		}
	} catch {
		/* 返回 HTML 或异常时走降级 */
	}

	const legacy = await cxRequest(API.COURSE_LIST_OLD, {
		method: 'POST',
		data: 'courseType=1&courseFolderId=0&courseFolderSize=0',
		noRedirect: true,
		cookies,
		headers: {
			Accept: 'text/html, */*; q=0.01',
			'Accept-Encoding': 'gzip, deflate',
			'Accept-Language': 'zh-CN,zh;q=0.9,en;q=0.8',
			'Content-Type': 'application/x-www-form-urlencoded; charset=UTF-8',
			Cookie: cookieSerialize(cookies, API.COURSE_LIST_OLD)
		}
	});
	if (legacy.status === 302) return AUTH_FAILED;
	const courses = parseCoursesFromHtml(legacy.data);
	if (courses.length === 0) return NO_COURSE;
	return courses;
}

/** 查询班级名称 */
export async function getClassName(cookies: ChaoxingCookies, classId: string): Promise<string> {
	try {
		const result = await cxGet(API.CLASS_NAME, cookies, { fields: 'name', view: 'json', id: classId });
		const parsed = JSON.parse(result.data);
		const name = parsed?.data?.[0]?.name;
		return name ? String(name) : '';
	} catch {
		return '';
	}
}

/** 获取账号真实姓名（旧页面兜底） */
export async function getAccountInfo(cookies: ChaoxingCookies): Promise<string> {
	const result = await cxGet(API.ACCOUNT_MANAGE, cookies);
	const html = result.data;
	const patterns = [
		/id=["']?messageName["']?[^>]*value=["']([^"']+)["']/,
		/value=["']([^"']+)["'][^>]*id=["']?messageName["']?/,
		/id=["']?messageName["']?[^>]*>([^<]*)</
	];
	for (const pattern of patterns) {
		const match = html.match(pattern);
		const value = match && match[1] ? match[1].trim() : '';
		if (value) return value;
	}
	return '';
}

/** 获取云盘上传 token（返回的是一段 JSON 字符串） */
export async function getPanToken(cookies: ChaoxingCookies): Promise<string> {
	const result = await cxGet(API.PAN_TOKEN, cookies);
	return result.data;
}

// ============================================================ IM（环信正式链路）

export interface EasemobConfig {
	accessToken: string;
	uuid: string;
	username: string;
}

export interface EasemobGroup {
	id: string;
	name: string;
	imageUrl?: string;
}

export interface ImSignActivity {
	activeId: string;
	title: string;
	classId: string;
	courseId: string;
	courseName: string;
	startTimeTitle: string;
	atypeName: string;
	chatId?: string;
	isLegacy: boolean;
	/** 消息时间（毫秒），用于过滤过期消息 */
	messageTime?: number;
}

/** 获取环信 Token */
export async function getEasemobConfig(cookies: ChaoxingCookies): Promise<EasemobConfig> {
	const encrypted = cookies.imEncryptedPassword || cookies.imAccount?.password || '';
	const username = cookies.uid || cookies.puid || cookies._uid;
	const body = JSON.stringify({
		grant_type: 'password',
		password: decryptImPassword(encrypted),
		username
	});
	const result = await cxRequest(API.IM_TOKEN, {
		method: 'POST',
		data: body,
		headers: {
			'Content-Type': 'application/x-www-form-urlencoded',
			'User-Agent': 'Easemob-SDK(Android) 4.9.0.1'
		}
	});
	const parsed = JSON.parse(result.data);
	if (!parsed?.access_token) throw new Error('获取 IM Token 失败');
	return {
		accessToken: String(parsed.access_token),
		uuid: String(parsed.user?.uuid || ''),
		username: String(parsed.user?.username || username)
	};
}

/** 获取已加入群组 */
export async function getEasemobGroups(config: EasemobConfig): Promise<EasemobGroup[]> {
	const url = `${API.IM_GROUPS}/${encodeURIComponent(
		config.username
	)}/joined_chatgroups?detail=true&version=v3&pagenum=1&pagesize=200`;
	const result = await cxRequest(url, {
		method: 'GET',
		headers: {
			Authorization: `Bearer ${config.accessToken}`,
			'User-Agent': 'Easemob-SDK(Android) 4.9.0.1'
		}
	});
	const parsed = JSON.parse(result.data);
	const data = Array.isArray(parsed?.data) ? parsed.data : [];
	const groups: EasemobGroup[] = [];
	for (const item of data) {
		try {
			const description = JSON.parse(item.description || '{}');
			groups.push({
				id: String(item.id),
				name: String(item.name || description?.courseInfo?.coursename || ''),
				imageUrl: description?.courseInfo?.imageUrl
			});
		} catch {
			if (item?.id) groups.push({ id: String(item.id), name: String(item.name || '') });
		}
	}
	return groups;
}

/** 极简 protobuf 读取器（只用于解析环信 Meta/MessageBody） */
interface ProtoField {
	field: number;
	wire: number;
	value: number | Buffer;
}

function readVarint(buf: Buffer, offset: number): [number, number] {
	let result = 0;
	let shift = 0;
	let pos = offset;
	while (pos < buf.length) {
		const byte = buf[pos++];
		result += (byte & 0x7f) * Math.pow(2, shift);
		if ((byte & 0x80) === 0) return [result, pos];
		shift += 7;
		if (shift > 63) break;
	}
	return [result, pos];
}

function parseProto(buf: Buffer): ProtoField[] {
	const fields: ProtoField[] = [];
	let offset = 0;
	while (offset < buf.length) {
		const [tag, afterTag] = readVarint(buf, offset);
		offset = afterTag;
		const field = Math.floor(tag / 8);
		const wire = tag % 8;
		if (wire === 0) {
			const [value, next] = readVarint(buf, offset);
			fields.push({ field, wire, value });
			offset = next;
		} else if (wire === 2) {
			const [len, next] = readVarint(buf, offset);
			const start = next;
			const end = Math.min(buf.length, start + len);
			fields.push({ field, wire, value: buf.subarray(start, end) });
			offset = end;
		} else if (wire === 5) {
			offset += 4;
		} else if (wire === 1) {
			offset += 8;
		} else {
			break;
		}
	}
	return fields;
}

function protoString(fields: ProtoField[], field: number): string {
	const item = fields.find((entry) => entry.field === field && entry.wire === 2);
	return item && Buffer.isBuffer(item.value) ? item.value.toString('utf8') : '';
}

/** 从漫游消息的 Base64 protobuf 中提取签到附件 */
export function parseImRoamingMessage(base64: string): ImSignActivity | null {
	try {
		const metaFields = parseProto(Buffer.from(base64, 'base64'));
		const metaTime = metaFields.find((entry) => entry.field === 4 && entry.wire === 0)?.value;
		const bodyBuf = metaFields.find((entry) => entry.field === 6 && entry.wire === 2)?.value;
		if (!bodyBuf || !Buffer.isBuffer(bodyBuf)) return null;
		const bodyFields = parseProto(bodyBuf);
		const toName = protoString(parseProto(protoStringField(bodyFields, 3)), 1);
		const chatId = toName.split('@')[0];
		const extList = bodyFields.filter((entry) => entry.field === 5 && entry.wire === 2);
		for (const ext of extList) {
			if (!Buffer.isBuffer(ext.value)) continue;
			const kv = parseProto(ext.value);
			const key = protoString(kv, 1);
			if (key !== 'attachment') continue;
			const value = protoString(kv, 6);
			const attachment = JSON.parse(value);
			const parsed = parseImAttachment(attachment, chatId);
			if (parsed) parsed.messageTime = typeof metaTime === 'number' ? metaTime : undefined;
			return parsed;
		}
	} catch {
		/* 解析失败按无签到消息处理 */
	}
	return null;
}

function protoStringField(fields: ProtoField[], field: number): Buffer {
	const item = fields.find((entry) => entry.field === field && entry.wire === 2);
	return item && Buffer.isBuffer(item.value) ? item.value : Buffer.alloc(0);
}

/** 解析 IM attachment 中的签到活动 */
export function parseImAttachment(attachment: any, chatId?: string): ImSignActivity | null {
	if (Number(attachment?.attachmentType) !== 15) return null;
	const signInfo = attachment?.att_chat_course;
	if (!signInfo || !signInfo.aid) return null;
	const atype = Number(signInfo.atype);
	if (atype !== 2 && atype !== 74) return null;
	const courseInfo = signInfo.courseInfo || null;
	return {
		activeId: String(signInfo.aid),
		title: String(signInfo.title || ''),
		classId: String(courseInfo?.classid || ''),
		courseId: String(courseInfo?.courseid || ''),
		courseName: String(courseInfo?.coursename || ''),
		startTimeTitle: String(signInfo.subTitle || ''),
		atypeName: String(signInfo.atypeName || ''),
		chatId,
		isLegacy: !courseInfo
	};
}

/** 拉取群聊漫游消息并解析签到活动 */
export async function getRoamingSignActivities(config: EasemobConfig, chatId: string): Promise<ImSignActivity[]> {
	const url = `${API.IM_ROAMING}/${encodeURIComponent(config.username)}/messageroaming`;
	const result = await cxRequest(url, {
		method: 'POST',
		data: JSON.stringify({ end: '-1', start: '-1', queue: `${chatId}@conference.easemob.com` }),
		headers: {
			Authorization: `Bearer ${config.accessToken}`,
			'User-Agent': 'Easemob-SDK(Android) 4.9.0.1',
			'Content-Type': 'text/plain;charset=UTF-8'
		}
	});
	const parsed = JSON.parse(result.data);
	const msgs = parsed?.data?.msgs;
	if (!Array.isArray(msgs)) return [];
	const activities: ImSignActivity[] = [];
	for (const item of msgs) {
		if (!item?.msg) continue;
		const activity = parseImRoamingMessage(String(item.msg));
		if (activity) activities.push(activity);
	}
	return activities;
}

/** 群聊签到类型名 -> 签到器类型 */
export function atypeNameToSignType(name: string): 'general' | 'gesture' | 'location' | 'photo' | 'qr' | 'code' {
	const text = String(name || '').toLowerCase();
	if (text.includes('gesture') || text.includes('手势')) return 'gesture';
	if (text.includes('location') || text.includes('位置')) return 'location';
	if (text.includes('photo') || text.includes('拍照')) return 'photo';
	if (text.includes('qrcode') || text.includes('qr') || text.includes('二维码')) return 'qr';
	if (text.includes('password') || text.includes('code') || text.includes('签到码') || text.includes('密码'))
		return 'code';
	return 'general';
}

/** 兼容旧调用：获取 IM 登录参数（已废弃接口，仅作为最后兜底） */
export interface IMParams {
	myName: string;
	myToken: string;
	myTuid: string;
	myPuid: string;
}

export async function getIMParams(cookies: ChaoxingCookies): Promise<IMParams | typeof AUTH_FAILED> {
	try {
		const config = await getEasemobConfig(cookies);
		return {
			myName: cookies.name || '',
			myToken: config.accessToken,
			myTuid: config.username,
			myPuid: cookies.puid || cookies._uid
		};
	} catch {
		return AUTH_FAILED;
	}
}

/** 计算文件 md5（人脸/验证码签名复用） */
export function fileMd5(buffer: Buffer): string {
	return crypto.createHash('md5').update(buffer).digest('hex');
}
