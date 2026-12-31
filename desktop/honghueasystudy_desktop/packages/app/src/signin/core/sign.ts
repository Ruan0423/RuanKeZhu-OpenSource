import crypto from 'crypto';
import fs from 'fs';

import { API, originPreSignUrl } from './api';
import {
	activityToSignType,
	checkSignCode,
	getGestureSignCode,
	isQRCodeExpired,
	parseQRCode,
	preSign,
	preSign2,
	PreSignStatus
} from './activity';
import { checkFaceResult, faceFailReason, getStoredFaceObjectId, uploadFaceImage } from './face';
import { solveCaptcha } from './captcha';
import {
	clientUserAgent,
	cxGet,
	cxPost,
	encodeForm,
	isSpoofClient,
	postSignForm,
	randomizedDeviceCode,
	sleep
} from './http';
import { uploadImage } from './pan';
import type {
	AddressItem,
	ChaoxingCookies,
	SigninAccountConfig,
	SigninActivity,
	SigninOutcome,
	SigninResult,
	SigninType
} from './types';

/** 服务端「已经签过」类文案 */
const ALREADY_SIGNED_HINTS = ['已签到', '已经签到', '已签过', '重复签到', '请勿重复', '您已签到过了'];

/** 单次签到最多提交次数（含各种一次性的自动重试） */
const MAX_ATTEMPTS = 6;

/** 经纬度保留 6 位小数，和手机定位上报的精度一致 */
function round6(value: number): number {
	return Number(value.toFixed(6));
}

function toResult(tag: string, text: string, outcome: SigninOutcome, extra: Partial<SigninResult> = {}): SigninResult {
	return {
		ok: outcome === 'success' || outcome === 'already' || outcome === 'late',
		message: text,
		outcome,
		raw: text,
		...extra
	};
}

/** 签到提交的通用参数（普通/手势/密码/位置/拍照/二维码共用） */
function commonParams(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	name: string,
	extra: Record<string, any> = {}
): Record<string, any> {
	const params: Record<string, any> = {
		activeId: activity.activeId,
		courseId: activity.courseId || 0,
		uid: cookies.puid || cookies._uid,
		name,
		clientip: '',
		appType: 15,
		fid: cookies.configuredFid || cookies.fid || '',
		deviceCode: cookies.deviceCode || '',
		...extra
	};
	// 客户端伪装：让提交里的 useragent 与 appType=15 的 App UA 保持一致；关闭时保持空串（与 faker 一致）
	if (isSpoofClient()) params.useragent = clientUserAgent(cookies);
	else if (params.useragent === undefined) params.useragent = '';
	return params;
}

/** 位置数据（同一请求内只生成一次坐标） */
interface LocationPayload {
	lat: number;
	lon: number;
	address: string;
	location?: string;
	locationResult: string;
}

function buildLocation(item: AddressItem, tighten: boolean, withLocation: boolean): LocationPayload | null {
	const lon = Number(item.lon);
	const lat = Number(item.lat);
	if (!Number.isFinite(lon) || !Number.isFinite(lat)) return null;
	if (Math.abs(lon) > 180 || Math.abs(lat) > 90) return null;
	if (lon === 0 && lat === 0) return null;
	const range = tighten ? 0.00001 : 0.00005;
	const finalLon = round6(lon + (Math.random() * 2 - 1) * range);
	const finalLat = round6(lat + (Math.random() * 2 - 1) * range);
	const address = String(item.address || '').trim();
	const base = {
		result: 1,
		latitude: finalLat,
		longitude: finalLon,
		address
	};
	// faker 的 mockData 是字符串值，保持完全一致
	const locationResult = JSON.stringify({
		...base,
		mockData: JSON.stringify({ strategy: 0, probability: -1 })
	});
	return {
		lat: finalLat,
		lon: finalLon,
		address,
		location: withLocation ? JSON.stringify(base) : undefined,
		locationResult
	};
}

function validCandidates(address?: AddressItem, presetAddress?: AddressItem[]): AddressItem[] {
	const usable = (item?: AddressItem): boolean => {
		if (!item) return false;
		const lon = Number(item.lon);
		const lat = Number(item.lat);
		if (!Number.isFinite(lon) || !Number.isFinite(lat)) return false;
		if (Math.abs(lon) > 180 || Math.abs(lat) > 90) return false;
		return !(lon === 0 && lat === 0);
	};
	// 地址文本只用于展示；只有经纬度也能签到。主地址优先，备用位置作为超范围兜底
	const seen = new Set<string>();
	const list: AddressItem[] = [];
	for (const item of [address, ...(presetAddress || [])]) {
		if (!usable(item)) continue;
		const key = `${Number(item!.lon)}:${Number(item!.lat)}`;
		if (seen.has(key)) continue;
		seen.add(key);
		list.push(item!);
	}
	return list;
}

/** 响应分类结果 */
interface SignResponseState {
	outcome: SigninOutcome;
	text: string;
	enc2?: string;
	distance?: number;
	faceFailCode?: number;
	qrExpired?: boolean;
}

export function classifyResponse(text: string): SignResponseState {
	const body = String(text || '').trim();
	if (body.startsWith('[face]')) return { outcome: 'face-failed', text: body.slice(6) || '人脸签到异常' };
	if (body === 'success') return { outcome: 'success', text: '签到成功' };
	if (body === 'success2') return { outcome: 'late', text: '签到成功（迟到/活动已结束）' };
	if (body === 'fail-need-qrcode') return { outcome: 'need-qrcode', text: '需要二维码' };
	if (body === '签到失败，请重新扫描。') return { outcome: 'failed', text: '二维码已过期', qrExpired: true };
	if (body.startsWith('checkFace_')) {
		const enc2 = body.slice('checkFace_'.length);
		return { outcome: 'need-face', text: '需要人脸校验', enc2: enc2 || undefined };
	}
	if (body.startsWith('errorLocation')) {
		const distance = body.split('_')[1];
		return {
			outcome: 'location-out-of-range',
			text: `位置不在签到范围内${distance ? `，距离签到点约 ${distance} 米` : ''}`,
			distance: distance ? Number(distance) : undefined
		};
	}
	if (body.includes('同一设备不允许重复签到')) {
		return { outcome: 'device-duplicated', text: '同一设备不允许重复签到' };
	}
	if (body === 'validate' || body.startsWith('validate_')) {
		const enc2 = body.startsWith('validate_') ? body.slice('validate_'.length) : '';
		return { outcome: 'success', text: '签到成功', enc2: enc2 || undefined };
	}
	if (body.startsWith('faceFail_')) {
		const code = Number(body.slice('faceFail_'.length));
		return {
			outcome: 'face-failed',
			text: faceFailReason(Number.isFinite(code) ? code : null),
			faceFailCode: Number.isFinite(code) ? code : undefined
		};
	}
	if (ALREADY_SIGNED_HINTS.some((hint) => body.includes(hint))) {
		return { outcome: 'already', text: body || '已经签到过了' };
	}
	if (body.includes('下次早点哦')) return { outcome: 'expired', text: '签到已过期' };
	return { outcome: 'failed', text: body || '签到失败' };
}

export interface PerformSignOptions {
	/** 指定签到方式，auto 时按活动类型自动判断 */
	type?: SigninType | 'auto';
	enc?: string;
	name?: string;
	address?: AddressItem;
	presetAddress?: AddressItem[];
	photoPath?: string;
	/** 拍照签到模式：click=直接点击，image=上传图片 */
	photoMode?: 'click' | 'image';
	/** 密码/手势签到码 */
	signCode?: string;
	/** 签到码（签到弹窗手动输入；与密码签到场等价） */
	code?: string;
	/** 手势轨迹（签到弹窗手动输入；自动获取失败时兜底） */
	gestureCode?: string;
	/** 验证码 validate */
	captchaValidate?: string;
	/** 自动验证码求解器：返回滑块横坐标；配置 captchaAuto 时使用 */
	captchaSolver?: (image: { shadeImage: string; cutoutImage: string }) => Promise<number> | number;
	/** 人脸照片 objectId */
	faceObjectId?: string;
	/** 本地人脸照片路径：未提供 objectId 时先上传再签到 */
	facePath?: string;
	config?: SigninAccountConfig;
	/** 调用方已完成 preSign 时跳过 */
	skipPreSign?: boolean;
	/** 强制旧版签到链路 */
	oldVersion?: boolean;
	/** 自动签到：未预存签到码时不猜码 */
	auto?: boolean;
	/** 会话失效时重新登录 */
	relogin?: () => Promise<boolean>;
	/** 日志回调 */
	log?: (level: 'info' | 'warn' | 'error', message: string) => void;
}

/** 签到提交上下文（重试时共享可变状态） */
interface SubmitState {
	enc2?: string;
	validate?: string;
	faceFailCode?: number;
	faceFailConfirmed: boolean;
	deviceReset: boolean;
	qrRetried: boolean;
	tightenLocation: boolean;
}

/** 单次表单提交 + 响应分类 */
async function submitOnce(
	cookies: ChaoxingCookies,
	url: string,
	params: Record<string, any>,
	referer: string,
	state: SubmitState
): Promise<SignResponseState> {
	const body = { ...params, ...((state as any).faceParams || {}) };
	if (state.enc2) body.enc2 = state.enc2;
	if (state.validate) body.validate = state.validate;
	if (state.faceFailConfirmed && state.faceFailCode !== undefined) {
		body.faceFailCode = state.faceFailCode;
		body.faceFailConfirmed = 1;
	}
	const result = await postSignForm(url, cookies, body, referer);
	return classifyResponse(result.data);
}

/**
 * 统一重试循环
 *
 * 可恢复响应：checkFace_（带 enc2 重发）、errorLocation_（收紧坐标）、
 * 同一设备限制（换 deviceCode）、faceFail_（带确认参数重发一次）、二维码过期（等待后重发）。
 */
async function submitWithRetry(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	referer: string,
	buildParams: (state: SubmitState) => Record<string, any> | null,
	options: PerformSignOptions,
	state: SubmitState
): Promise<SigninResult> {
	let last: SigninResult = { ok: false, message: '[签到]签到失败', outcome: 'failed' };
	for (let attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
		const params = buildParams(state);
		if (!params) {
			return { ok: false, message: '[签到]签到参数不完整', outcome: 'failed' };
		}
		// deviceCode 可能在重试中被重置，提交前统一以当前账号状态为准
		if (params.deviceCode !== undefined) params.deviceCode = cookies.deviceCode || '';
		const response = await submitOnce(cookies, API.PPT_SIGN, params, referer, state);

		if (response.outcome === 'success') {
			return { ok: true, message: '[签到]签到成功', outcome: 'success', enc2: response.enc2, raw: response.text };
		}
		if (response.outcome === 'already') {
			return { ok: true, already: true, message: `[签到]${response.text}`, outcome: 'already', raw: response.text };
		}
		if (response.outcome === 'late') {
			return { ok: true, message: `[签到]${response.text}`, outcome: 'late', raw: response.text };
		}
		if (response.outcome === 'need-qrcode') {
			return {
				ok: false,
				message: '[签到]需要提交二维码参数（enc），请重新扫码',
				outcome: 'need-qrcode',
				needQrcode: true,
				raw: response.text
			};
		}
		if (response.outcome === 'need-face') {
			// 同一 enc2 或空 enc2 不再重发，直接把控制权交回调用方
			if (response.enc2 && state.enc2 !== response.enc2) {
				state.enc2 = response.enc2;
				options.log?.('info', '服务端要求人脸校验，已保存 enc2 并重试');
				continue;
			}
			return {
				ok: false,
				message: '[签到]需要人脸校验',
				outcome: 'need-face',
				needFace: true,
				enc2: response.enc2,
				raw: response.text
			};
		}
		if (response.outcome === 'device-duplicated' && !state.deviceReset) {
			const oldCode = cookies.deviceCode || '';
			cookies.deviceCode = randomizedDeviceCode();
			state.deviceReset = true;
			options.log?.(
				'warn',
				`触发同设备重复签到限制，已重置 deviceCode（${oldCode.slice(0, 8)}… -> ${cookies.deviceCode.slice(0, 8)}…）`
			);
			continue;
		}
		if (response.outcome === 'location-out-of-range' && !state.tightenLocation) {
			state.tightenLocation = true;
			options.log?.('warn', `${response.text}，已收紧坐标抖动范围后重试`);
			continue;
		}
		if (response.outcome === 'face-failed' && response.faceFailCode !== undefined && !state.faceFailConfirmed) {
			state.faceFailCode = response.faceFailCode;
			state.faceFailConfirmed = true;
			options.log?.('warn', `人脸校验失败（${response.text}），带确认参数重试一次`);
			continue;
		}
		if (response.qrExpired && !state.qrRetried) {
			state.qrRetried = true;
			options.log?.('warn', '二维码已过期，等待 500ms 后重试');
			await sleep(500);
			continue;
		}

		last = {
			ok: false,
			message: `[签到]${response.text}`,
			outcome: response.outcome,
			raw: response.text,
			needFace: response.outcome === 'face-failed',
			enc2: response.enc2
		};
		// 已签到/过期/无权限等不可恢复错误直接返回
		if (
			response.outcome === 'expired' ||
			response.outcome === 'no-permission' ||
			response.outcome === 'session-expired' ||
			response.outcome === 'face-failed' ||
			response.outcome === 'device-duplicated' ||
			response.outcome === 'location-out-of-range' ||
			response.outcome === 'failed'
		) {
			return last;
		}
	}
	return last;
}

/** 普通 / 点击签到 */
async function generalSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions,
	referer: string,
	state: SubmitState
): Promise<SigninResult> {
	const name = options.name || cookies.name || '';
	const isGroup = !activity.courseId;
	if (isGroup) {
		const result = await cxGet(API.CHAT_SIGN, cookies, {
			activeId: activity.activeId,
			uid: cookies.puid || cookies._uid,
			clientip: ''
		});
		const classified = classifyResponse(result.data);
		return {
			ok: classified.outcome === 'success' || classified.outcome === 'already',
			already: classified.outcome === 'already',
			message: `[群聊]${classified.text}`,
			outcome: classified.outcome,
			raw: result.data
		};
	}
	const params = commonParams(cookies, activity, name, {
		useragent: '',
		latitude: -1,
		longitude: -1
	});
	return submitWithRetry(cookies, activity, referer, () => params, options, state);
}

/** 手势签到 */
async function gestureSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions,
	referer: string,
	state: SubmitState,
	location: LocationPayload | null
): Promise<SigninResult> {
	let signCode = options.gestureCode || options.signCode || options.config?.gestureCode || '';
	if (!signCode) {
		signCode = await getGestureSignCode(cookies, activity.activeId);
	}
	if (!signCode) return { ok: false, message: '[手势]未能获取手势图案', outcome: 'failed' };
	const name = options.name || cookies.name || '';
	const params = commonParams(cookies, activity, name, {
		latitude: location ? location.lat.toFixed(6) : -1,
		longitude: location ? location.lon.toFixed(6) : -1,
		signCode,
		...(location ? { location: location.location, locationResult: location.locationResult } : {})
	});
	return submitWithRetry(cookies, activity, referer, () => params, options, state);
}

/** 密码 / 签到码签到 */
async function codeSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions,
	referer: string,
	state: SubmitState,
	location: LocationPayload | null
): Promise<SigninResult> {
	const signCode = String(options.code || options.signCode || options.config?.signCode || '').trim();
	if (!signCode) {
		return { ok: false, message: '[签到码]需要输入签到码', outcome: 'failed' };
	}
	if (options.auto && !options.code && !options.config?.signCode && !options.signCode) {
		return { ok: false, message: '[签到码]自动签到未预存签到码，已跳过', outcome: 'failed' };
	}
	// 可选预校验：失败只提示，不阻断提交
	try {
		const valid = await checkSignCode(cookies, activity.activeId, signCode);
		if (!valid) options.log?.('warn', '签到码预校验未通过，仍尝试提交');
	} catch {
		/* empty */
	}
	const name = options.name || cookies.name || '';
	const params = commonParams(cookies, activity, name, {
		latitude: location ? location.lat.toFixed(6) : -1,
		longitude: location ? location.lon.toFixed(6) : -1,
		signCode,
		...(location ? { location: location.location, locationResult: location.locationResult } : {})
	});
	return submitWithRetry(cookies, activity, referer, () => params, options, state);
}

/** 位置签到（多地址依次尝试，超范围收紧一次） */
async function locationSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions,
	referer: string,
	state: SubmitState
): Promise<SigninResult> {
	const candidates = validCandidates(
		options.address || options.config?.address,
		options.presetAddress || options.config?.presetAddress
	);
	if (candidates.length === 0) {
		return { ok: false, message: '[位置]未配置签到位置，请先在签到助手中填写坐标', outcome: 'failed' };
	}
	let last: SigninResult = { ok: false, message: '[位置]签到失败', outcome: 'failed' };
	const name = options.name || cookies.name || '';
	for (const item of candidates) {
		const payload = buildLocation(item, state.tightenLocation, false);
		if (!payload) {
			last = { ok: false, message: '[位置]经纬度无效，请用「地图选点」重新选择位置', outcome: 'failed' };
			continue;
		}
		const build = (): Record<string, any> => {
			const current = buildLocation(item, state.tightenLocation, false);
			const point = current || payload;
			return commonParams(cookies, activity, name, {
				address: point.address,
				latitude: point.lat,
				longitude: point.lon,
				ifTiJiao: 1,
				vpProbability: -1,
				vpStrategy: '',
				locationResult: point.locationResult
			});
		};
		last = await submitWithRetry(cookies, activity, referer, build, options, state);
		if (last.ok) return last;
		if (last.outcome !== 'location-out-of-range') return last;
		// 收紧后同一地址再试一次
		if (!state.tightenLocation) {
			state.tightenLocation = true;
			last = await submitWithRetry(cookies, activity, referer, build, options, state);
			if (last.ok) return last;
		}
		await sleep(300);
	}
	return last;
}

/** 拍照签到：click 模式不带 objectId；image 模式上传图片 */
async function photoSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions,
	referer: string,
	state: SubmitState
): Promise<SigninResult> {
	const mode = options.photoMode || options.config?.photoMode || 'click';
	const photoPath = options.photoPath || options.config?.photoPath || '';
	let objectId = '';
	if (mode === 'image') {
		if (!photoPath) return { ok: false, message: '[拍照]未配置签到图片', outcome: 'failed' };
		const buffer = fs.readFileSync(photoPath);
		objectId = await uploadImage(cookies, buffer, `${crypto.randomUUID()}.jpg`);
	}
	const name = options.name || cookies.name || '';
	const params = commonParams(cookies, activity, name, {
		useragent: '',
		latitude: -1,
		longitude: -1,
		...(objectId ? { objectId } : {})
	});
	return submitWithRetry(cookies, activity, referer, () => params, options, state);
}

/** 二维码签到 */
async function qrcodeSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions,
	referer: string,
	state: SubmitState
): Promise<SigninResult> {
	const raw = String(options.enc || options.config?.qrcodeEnc || '').trim();
	if (!raw) return { ok: false, message: '[二维码]需要 enc：请扫码或粘贴二维码链接', outcome: 'failed' };
	const parsed = parseQRCode(raw);
	if (!parsed.enc) return { ok: false, message: '[二维码]无法解析 enc 参数', outcome: 'failed' };
	if (parsed.code) {
		const expired = await isQRCodeExpired(cookies, activity.activeId, parsed);
		if (expired) return { ok: false, message: '[二维码]二维码已过期，请重新扫描', outcome: 'expired' };
	}
	const candidates = validCandidates(
		options.address || options.config?.address,
		options.presetAddress || options.config?.presetAddress
	);
	// 二维码签到地址可选：没有地址时不发位置字段
	const payload = candidates.length > 0 ? buildLocation(candidates[0], state.tightenLocation, true) : null;
	const name = options.name || cookies.name || '';
	const params = commonParams(cookies, activity, name, {
		enc: parsed.enc,
		latitude: -1,
		longitude: -1,
		vpProbability: -1,
		vpStrategy: '',
		...(payload ? { location: payload.location, locationResult: payload.locationResult } : {})
	});
	if (parsed.aid) params.activeId = parsed.aid;
	return submitWithRetry(cookies, activity, referer, () => params, options, state);
}

/** 构造位置（手势/密码可选带位置） */
function optionalLocation(options: PerformSignOptions): LocationPayload | null {
	const candidates = validCandidates(
		options.address || options.config?.address,
		options.presetAddress || options.config?.presetAddress
	);
	if (candidates.length === 0) return null;
	return buildLocation(candidates[0], false, true);
}

/** 旧版降级提交 */
async function oldVersionSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	type: SigninType,
	options: PerformSignOptions
): Promise<SigninResult> {
	const name = options.name || cookies.name || '';
	const base: Record<string, any> = {
		activeId: activity.activeId,
		uid: cookies.puid || cookies._uid,
		clientip: ''
	};
	if (activity.courseId) base.courseId = activity.courseId;
	if (activity.classId) base.classId = activity.classId;
	if (type === 'location') {
		const candidates = validCandidates(
			options.address || options.config?.address,
			options.presetAddress || options.config?.presetAddress
		);
		const payload = candidates.length > 0 ? buildLocation(candidates[0], false, false) : null;
		if (!payload) return { ok: false, message: '[位置]未配置签到位置', outcome: 'failed' };
		const form = {
			address: payload.address,
			activeId: activity.activeId,
			uid: cookies.puid || cookies._uid,
			clientip: '',
			useragent: '',
			latitude: payload.lat,
			longitude: payload.lon,
			fid: '',
			ifTiJiao: 1
		};
		// 旧版位置签是 POST 表单
		const result = await cxPost(API.CHAT_SIGN, cookies, encodeForm(form));
		return oldResult(result.data);
	}
	if (type === 'photo') {
		let objectId = '';
		const mode = options.photoMode || options.config?.photoMode || 'click';
		const photoPath = options.photoPath || options.config?.photoPath || '';
		if (mode === 'image' && photoPath) {
			const buffer = fs.readFileSync(photoPath);
			objectId = await uploadImage(cookies, buffer, `${crypto.randomUUID()}.jpg`);
		}
		return oldResult(
			(
				await cxGet(API.CHAT_SIGN, cookies, {
					...base,
					useragent: '',
					latitude: -1,
					longitude: -1,
					fid: 0,
					...(objectId ? { objectId } : {})
				})
			).data
		);
	}
	if (type === 'qr') {
		const parsed = parseQRCode(options.enc || options.config?.qrcodeEnc || '');
		return oldResult(
			(
				await cxGet(API.CHAT_SIGN, cookies, {
					...base,
					...(parsed.enc ? { enc: parsed.enc } : {}),
					useragent: '',
					latitude: -1,
					longitude: -1,
					fid: 0
				})
			).data
		);
	}
	// 旧版手势/密码不发送 signCode
	return oldResult((await cxGet(API.CHAT_SIGN, cookies, { ...base, name })).data);
}

function oldResult(data: string): SigninResult {
	const classified = classifyResponse(data);
	return {
		ok: classified.outcome === 'success' || classified.outcome === 'already' || classified.outcome === 'late',
		already: classified.outcome === 'already',
		message: `[旧版]${classified.text}`,
		outcome: classified.outcome,
		raw: data
	};
}

/**
 * 按活动类型执行签到（课程签到 / 群聊签到自动区分）
 *
 * 新版链路会先 preSign（按活动缓存，重试不重复登记），再按类型提交；
 * 新版连续失败时才降级旧版。
 */
export async function performSign(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions = {}
): Promise<SigninResult> {
	const config = options.config;
	const info = activity.info;
	const type: SigninType = options.type && options.type !== 'auto' ? options.type : activityToSignType(activity, info);
	const name = options.name || cookies.name || '';

	// 1. 预签（只在真正准备签到时执行）
	if (!options.skipPreSign && !options.oldVersion) {
		let status: PreSignStatus = 'ready';
		if (activity.courseId) {
			status = await preSign(cookies, activity, { relogin: options.relogin });
		} else {
			try {
				await preSign2(cookies, {
					activeId: activity.activeId,
					chatId: activity.chatId || '',
					tuid: cookies.uid || ''
				});
			} catch {
				status = 'failed';
			}
		}
		if (status === 'already') {
			return { ok: true, already: true, message: '[预签]您已签到过了', outcome: 'already' };
		}
		if (status === 'expired') return { ok: false, message: '[预签]签到已过期', outcome: 'expired' };
		if (status === 'no-permission')
			return { ok: false, message: '[预签]当前账号不在该班级或无权限', outcome: 'no-permission' };
		if (status === 'session-expired')
			return { ok: false, message: '[预签]登录状态已失效，请重新登录', outcome: 'session-expired' };
		if (status === 'failed') return { ok: false, message: '[预签]签到登记失败', outcome: 'failed' };
	}

	// 无课程的群聊签到走旧版链路（旧版 preSign 参数与提交参数）
	if (!activity.courseId) {
		return oldVersionSign(cookies, activity, type, options);
	}

	const referer = originPreSignUrl(
		activity.courseId,
		activity.classId,
		activity.activeId,
		cookies.puid || cookies._uid
	);

	// 2. 验证码：自动模式先本地求解，失败或未配置求解器时交回 UI 人工拖动
	let captchaValidate = options.captchaValidate || '';
	if (Number(info?.ifNeedVCode) === 1 && !captchaValidate) {
		if (config?.captchaAuto && options.captchaSolver) {
			try {
				captchaValidate = (await solveCaptcha(cookies, referer, options.captchaSolver)).validate;
			} catch (e: any) {
				options.log?.('warn', `自动验证码失败，转为人工：${(e && e.message) || e}`);
			}
		}
		if (!captchaValidate) {
			return {
				ok: false,
				message: '[验证码]该活动需要验证码，请完成滑块后重试',
				outcome: 'need-captcha',
				needCaptcha: true
			};
		}
	}

	// 3. 人脸：临时照片 > 已保存的人脸库（随机一张）> 学习通服务端已存人脸
	let faceObjectId = options.faceObjectId || '';
	if (!faceObjectId && options.facePath) {
		try {
			faceObjectId = await uploadFaceImage(cookies, options.facePath);
		} catch (e: any) {
			options.log?.('warn', `人脸照片上传失败：${(e && e.message) || e}`);
		}
	}
	if (Number(info?.openCheckFaceFlag) === 1 && !faceObjectId) {
		// 与 faker 一致：多张照片随机选一张，避免同一张图被反复使用
		const savedFaces = (config?.faceObjectIds || []).filter(Boolean);
		if (savedFaces.length > 0) {
			faceObjectId = savedFaces[Math.floor(Math.random() * savedFaces.length)];
		}
	}
	if (Number(info?.openCheckFaceFlag) === 1 && !faceObjectId && config?.useStoredFace !== false) {
		faceObjectId = await getStoredFaceObjectId(cookies);
	}
	if (Number(info?.openCheckFaceFlag) === 1 && !faceObjectId) {
		return {
			ok: false,
			message: '[人脸]该活动需要人脸校验，请选择照片或先在学习通设置人脸',
			outcome: 'need-face',
			needFace: true
		};
	}

	// 4. 人脸结果换 faceEnc/faceCode，追加到通用参数
	let faceParams: Record<string, any> = {};
	if (faceObjectId) {
		const face = await checkFaceResult(cookies, activity.activeId, faceObjectId, referer);
		faceParams = {
			currentFaceId: faceObjectId,
			ifCFP: 0,
			faceEnc: face.faceEnc,
			faceCode: face.faceCode,
			faceFailConfirmed: 0
		};
	}

	const state: SubmitState = {
		validate: captchaValidate,
		faceFailConfirmed: false,
		deviceReset: false,
		qrRetried: false,
		tightenLocation: false
	};

	const run = async (): Promise<SigninResult> => {
		switch (type) {
			case 'location':
				return locationSign(cookies, activity, options, referer, state);
			case 'photo':
				return photoSign(cookies, activity, options, referer, state);
			case 'qr':
				return qrcodeSign(cookies, activity, options, referer, state);
			case 'gesture':
				return gestureSign(cookies, activity, options, referer, state, optionalLocation(options));
			case 'code':
				return codeSign(cookies, activity, options, referer, state, optionalLocation(options));
			case 'general':
			default:
				return generalSign(cookies, activity, options, referer, state);
		}
	};

	// 人脸参数需要合并进所有类型的提交：通过 state 传递（enc2/validate 同理）
	const originalBuild = run;
	let result: SigninResult;
	if (Object.keys(faceParams).length > 0) {
		result = await withFaceParams(cookies, activity, options, referer, state, faceParams, originalBuild);
	} else {
		result = await originalBuild();
	}

	// 5. 新版失败且不是可恢复状态时降级旧版一次
	if (
		!result.ok &&
		result.outcome !== 'already' &&
		result.outcome !== 'expired' &&
		result.outcome !== 'no-permission'
	) {
		options.log?.('warn', `新版签到失败（${result.message}），尝试旧版降级`);
		const legacy = await oldVersionSign(cookies, activity, type, options);
		if (legacy.ok || legacy.already) return legacy;
	}
	return result;
}

/**
 * 带人脸参数执行签到
 *
 * 各签到类型在构造参数时统一追加 currentFaceId/ifCFP/faceEnc/faceCode/faceFailConfirmed。
 */
async function withFaceParams(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions,
	referer: string,
	state: SubmitState,
	faceParams: Record<string, any>,
	run: () => Promise<SigninResult>
): Promise<SigninResult> {
	// 通过临时修改 options.config 之外的方式注入：在提交前由 patchParams 合并
	// 这里采用更直接的做法：包装 postSignForm 的入参在 submitOnce 中已固定，
	// 因此把人脸参数放入 state 的扩展字段，由 submitOnce 合并。
	(state as any).faceParams = faceParams;
	return run();
}

/**
 * 签退
 *
 * 复用签到提交链路，activeId 换成 signOutId；未发布签退时给出明确提示。
 */
export async function performSignOut(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	options: PerformSignOptions = {}
): Promise<SigninResult> {
	const info = activity.info;
	const signOutId = info?.signOutId;
	const publish = Number(info?.signOutPublishTimeStamp);
	if (!signOutId || !Number.isFinite(publish) || publish <= 0 || publish === 4999) {
		return { ok: false, message: '[签退]签退尚未发布，请等待老师开启', outcome: 'expired' };
	}
	const signOutActivity: SigninActivity = {
		...activity,
		activeId: String(signOutId),
		name: `${activity.name}（签退）`
	};
	return performSign(cookies, signOutActivity, { ...options, skipPreSign: true });
}

/** 重新导出旧 API，保持调用方兼容 */
export async function generalSignLegacy(
	cookies: ChaoxingCookies,
	activity: SigninActivity,
	name: string
): Promise<SigninResult> {
	return generalSign(
		cookies,
		activity,
		{ name },
		originPreSignUrl(activity.courseId, activity.classId, activity.activeId, cookies.puid || cookies._uid),
		{
			faceFailConfirmed: false,
			deviceReset: false,
			qrRetried: false,
			tightenLocation: false
		}
	);
}

export { clientUserAgent, isSpoofClient };
