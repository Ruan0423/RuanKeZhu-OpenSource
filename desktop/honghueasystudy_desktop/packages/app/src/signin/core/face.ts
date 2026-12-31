import crypto from 'crypto';
import fs from 'fs';
import { API } from './api';
import { cxGet, md5 } from './http';
import { uploadImage } from './pan';
import type { ChaoxingCookies } from './types';

/** 设备信息公钥（与客户端一致，用于解出 clientId 中的 cid/sc） */
const DEVICE_INFO_PUBLIC_KEY =
	'MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQC79d8Ot0hCbxxSISC6x8SCwTBspFSzlLKHJUYqoFNu1TSRaw4hEYkOnvEaL1VyoxV6HXcDrzwYvaFZaZaPQPFnfCHZy5dQwxcmifgSHqS+oKXw40Ys4cVIqnU5d90S7EWSRdBglX489jlqVaNcQSkDx2TYmC+DbAq9FV/BU09ISQIDAQAB';

export interface FaceEncResult {
	faceEnc: string;
	faceCode: string;
}

/**
 * 解密 clientId，得到设备 cid 与签名盐 sc
 *
 * 与服务端约定一致：Base64 后按 RSA 模长分块，用公钥指数做模幂，
 * 再去掉 PKCS#1 type 1 填充，最后拼接成 JSON。
 */
export function decryptClientId(clientId: string): { cid?: string; sc?: string } | null {
	try {
		const key = crypto.createPublicKey({
			key: Buffer.from(DEVICE_INFO_PUBLIC_KEY, 'base64'),
			format: 'der',
			type: 'spki'
		});
		const blockSize = Math.ceil((key.asymmetricKeyDetails?.modulusLength || 1024) / 8);
		const encrypted = Buffer.from(clientId, 'base64');
		const chunks: Buffer[] = [];
		for (let offset = 0; offset < encrypted.length; offset += blockSize) {
			const block = encrypted.subarray(offset, Math.min(encrypted.length, offset + blockSize));
			chunks.push(crypto.publicDecrypt({ key, padding: crypto.constants.RSA_PKCS1_PADDING }, block));
		}
		const parsed = JSON.parse(Buffer.concat(chunks).toString('utf8'));
		return { cid: parsed?.cid ? String(parsed.cid) : undefined, sc: parsed?.sc ? String(parsed.sc) : undefined };
	} catch {
		return null;
	}
}

/** 获取用户已存人脸 objectId；为空表示未设置（失败时抛错，便于设置页展示原因） */
export async function fetchStoredFaceObjectId(cookies: ChaoxingCookies): Promise<string> {
	const result = await cxGet(API.FACE_STORED, cookies, { DB_STRATEGY: 'DEFAULT' });
	if (result.status !== 200) throw new Error(`读取服务端人脸失败（HTTP ${result.status}）`);
	const text = result.data.trim();
	if (!text.startsWith('{')) throw new Error('读取服务端人脸失败，登录状态可能已失效');
	const parsed = JSON.parse(text);
	const objectId = parsed?.data?.oldObjectId || parsed?.oldObjectId;
	return objectId ? String(objectId) : '';
}

/** 获取用户已存人脸 objectId；为空表示未设置或读取失败（签到流程使用） */
export async function getStoredFaceObjectId(cookies: ChaoxingCookies): Promise<string> {
	try {
		return await fetchStoredFaceObjectId(cookies);
	} catch {
		return '';
	}
}

/** 下载人脸原图（p.cldisk.com 是第三方 CDN，不需要登录 Cookie） */
export async function downloadFaceImage(objectId: string): Promise<Buffer> {
	const url = `${API.FACE_IMAGE}/${encodeURIComponent(objectId)}/origin.jpg`;
	const result = await cxGet(url, {});
	if (result.status !== 200 || result.raw.length === 0) {
		throw new Error(`人脸图片下载失败（HTTP ${result.status}）`);
	}
	// 无权限/过期时 CDN 可能返回 HTML 或登录页，必须校验魔数，避免伪装成图片
	const isJpeg = result.raw[0] === 0xff && result.raw[1] === 0xd8;
	const isPng = result.raw[0] === 0x89 && result.raw[1] === 0x50;
	if (!isJpeg && !isPng) throw new Error('人脸图片下载失败：返回内容不是图片');
	return result.raw;
}

/** 上传本地人脸照片到云盘，返回 objectId */
export async function uploadFaceImage(cookies: ChaoxingCookies, filePath: string): Promise<string> {
	const buffer = fs.readFileSync(filePath);
	// 与 faker 一致用随机英文文件名，避免中文文件名在 multipart 头里出问题
	return uploadImage(cookies, buffer, `${crypto.randomUUID()}.jpg`, 'image/jpeg');
}

/** 构造 faceResult（含活体/采集状态与 signToken） */
export function buildFaceResult(cookies: ChaoxingCookies, objectId: string): string {
	const cxtime = String(Date.now());
	// signToken 使用字符串拼接；最终 JSON 中两个状态字段是数字（与 faker 一致）
	const signedFields: Record<string, string> = {
		currentFaceId: objectId,
		LiveDetectionStatus: '1',
		collectStatus: '1',
		cxtime
	};
	const result: Record<string, any> = {
		currentFaceId: objectId,
		LiveDetectionStatus: 1,
		collectStatus: 1,
		cxtime
	};
	if (cookies.clientId) {
		const info = decryptClientId(cookies.clientId);
		if (info?.cid && info?.sc) {
			signedFields.cxcid = info.cid;
			const raw = Object.keys(signedFields)
				.sort()
				.map((key) => `${key}${signedFields[key]}`)
				.join('');
			result.cxcid = info.cid;
			result.signToken = md5(raw + info.sc);
		}
	}
	return JSON.stringify(result);
}

/** 换取 faceEnc/faceCode */
export async function checkFaceResult(
	cookies: ChaoxingCookies,
	activeId: string,
	objectId: string,
	referer: string
): Promise<FaceEncResult> {
	const faceResult = buildFaceResult(cookies, objectId);
	const result = await cxGet(
		API.FACE_RESULT,
		cookies,
		{
			DB_STRATEGY: 'PRIMARY_KEY',
			STRATEGY_PARA: 'activeId',
			activeId,
			faceResult
		},
		{ Referer: referer }
	);
	const parsed = JSON.parse(result.data);
	if (!parsed?.enc) throw new Error(parsed?.msg || '人脸结果换取失败');
	return { faceEnc: String(parsed.enc), faceCode: String(parsed.code || '') };
}

/** 人脸失败原因 */
export function faceFailReason(code: number | null): string {
	return code === 2 ? '活体检测失败' : '未通过人脸校验';
}
