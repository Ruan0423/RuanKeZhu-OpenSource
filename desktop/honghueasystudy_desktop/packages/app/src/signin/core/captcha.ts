import crypto from 'crypto';
import { API } from './api';
import { cxGet, md5 } from './http';
import type { ChaoxingCookies } from './types';

/** 验证码应用 ID（与官方客户端一致） */
export const CAPTCHA_ID = 'Qt9FIw9o4pwRjOyqM6yizZBh682qN2TU';
/** 验证码版本 */
export const CAPTCHA_VERSION = '1.1.20';
/** JSONP 回调名 */
const CAPTCHA_CALLBACK = 'cx_captcha_function';

export interface CaptchaData {
	captchaId: string;
	type: string;
	version: string;
	token: string;
	captchaKey: string;
	iv: string;
	shadeImage: string;
	cutoutImage: string;
}

export interface CaptchaSolution {
	/** 服务端签发的 validate，放进签到表单 */
	validate: string;
	/** 本次验证码数据，失败重试时复用 */
	data: CaptchaData;
}

/** 去掉 JSONP 包装 */
function unwrapJsonp(text: string): any {
	const trimmed = String(text || '').trim();
	const start = trimmed.indexOf('(');
	const end = trimmed.lastIndexOf(')');
	const jsonText = start >= 0 && end > start ? trimmed.slice(start + 1, end) : trimmed;
	return JSON.parse(jsonText);
}

/** 获取验证码配置，返回时间基准 t */
export async function getCaptchaConf(cookies: ChaoxingCookies): Promise<number> {
	const result = await cxGet(API.CAPTCHA_CONF, cookies, {
		callback: CAPTCHA_CALLBACK,
		captchaId: CAPTCHA_ID,
		_: Date.now()
	});
	const parsed = unwrapJsonp(result.data);
	return Number(parsed.t);
}

/** 获取滑块底图/缺口图与 token */
export async function getCaptchaImage(cookies: ChaoxingCookies, referer: string): Promise<CaptchaData> {
	const t = await getCaptchaConf(cookies);
	const type = 'slide';
	const captchaKey = md5(`${t}${crypto.randomUUID()}`);
	const iv = md5(`${CAPTCHA_ID}${type}${Date.now()}${crypto.randomUUID()}`);
	const token = `${md5(`${t}${CAPTCHA_ID}${type}${captchaKey}`)}:${t + 300000}`;
	const result = await cxGet(API.CAPTCHA_IMAGE, cookies, {
		callback: CAPTCHA_CALLBACK,
		captchaId: CAPTCHA_ID,
		type,
		version: CAPTCHA_VERSION,
		captchaKey,
		token,
		referer,
		iv,
		_: Date.now()
	});
	const parsed = unwrapJsonp(result.data);
	const image = parsed.imageVerificationVo || {};
	if (!image.shadeImage || !image.cutoutImage) throw new Error('验证码图片获取失败');
	return {
		captchaId: CAPTCHA_ID,
		type,
		version: CAPTCHA_VERSION,
		// 最终提交使用服务端返回的 token
		token: String(parsed.token || token),
		captchaKey,
		iv,
		shadeImage: String(image.shadeImage),
		cutoutImage: String(image.cutoutImage)
	};
}

/** 提交滑块横坐标，成功返回 validate */
export async function checkCaptchaResult(
	cookies: ChaoxingCookies,
	data: CaptchaData,
	x: number,
	referer: string
): Promise<string | null> {
	const result = await cxGet(
		API.CAPTCHA_RESULT,
		cookies,
		{
			callback: CAPTCHA_CALLBACK,
			captchaId: data.captchaId,
			type: data.type,
			token: data.token,
			textClickArr: JSON.stringify([{ x: Math.round(x) }]),
			coordinate: '[]',
			runEnv: 10,
			version: data.version,
			t: 'a',
			iv: data.iv,
			_: Date.now()
		},
		{ Referer: referer }
	);
	const parsed = unwrapJsonp(result.data);
	if (Number(parsed.error) === 1) throw new Error(String(parsed.msg || '验证码校验失败'));
	if (!parsed.result) return null;
	const extra =
		typeof parsed.extraData === 'string' ? JSON.parse(parsed.extraData.replace(/\\"/g, '"')) : parsed.extraData;
	return extra?.validate ? String(extra.validate) : null;
}

/**
 * 完整验证码链：取图 -> 求解横坐标 -> 提交 -> validate
 *
 * solver 由调用方提供：桌面端弹滑块人工拖动，自动模式用本地模型/算法求 x。
 * 验证失败时刷新图片重试，最多 attempts 次。
 */
export async function solveCaptcha(
	cookies: ChaoxingCookies,
	referer: string,
	solver: (image: { shadeImage: string; cutoutImage: string }) => Promise<number> | number,
	attempts = 3
): Promise<CaptchaSolution> {
	let lastError: Error | null = null;
	for (let i = 0; i < attempts; i++) {
		const data = await getCaptchaImage(cookies, referer);
		try {
			const x = await solver({ shadeImage: data.shadeImage, cutoutImage: data.cutoutImage });
			const validate = await checkCaptchaResult(cookies, data, x, referer);
			if (validate) return { validate, data };
			lastError = new Error('验证码校验未通过');
		} catch (e: any) {
			lastError = e instanceof Error ? e : new Error(String(e));
		}
	}
	throw lastError || new Error('验证码校验失败');
}
