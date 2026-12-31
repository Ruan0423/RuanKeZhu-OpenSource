import crypto from 'crypto';
import { API } from './api';
import { cookieSerialize, cxRequest } from './http';
import { getPanToken } from './user';
import type { ChaoxingCookies } from './types';

/** 读取云盘 token（形如 {"_token":"xxx"}） */
export async function fetchPanToken(cookies: ChaoxingCookies): Promise<string> {
	const raw = await getPanToken(cookies);
	const parsed = JSON.parse(raw);
	if (!parsed._token) throw new Error('获取云盘 token 失败');
	return String(parsed._token);
}

/**
 * 上传图片到超星云盘，返回 objectId
 *
 * 手工拼 multipart，避免额外引入 form-data 依赖。
 */
export async function uploadImage(
	cookies: ChaoxingCookies,
	buffer: Buffer,
	filename: string,
	mime = 'image/jpeg'
): Promise<string> {
	const token = await fetchPanToken(cookies);
	const boundary = `----HonghuSignin${crypto.randomBytes(8).toString('hex')}`;
	const safeName = String(filename || crypto.randomUUID()).replace(/[\r\n"]/g, '_');

	const chunks: Buffer[] = [];
	chunks.push(Buffer.from(`--${boundary}\r\n`));
	chunks.push(
		Buffer.from(
			`Content-Disposition: form-data; name="file"; filename="${safeName}"\r\n` + `Content-Type: ${mime}\r\n\r\n`
		)
	);
	chunks.push(buffer);
	chunks.push(Buffer.from(`\r\n--${boundary}\r\n`));
	chunks.push(Buffer.from(`Content-Disposition: form-data; name="puid"\r\n\r\n${cookies.puid || cookies._uid || ''}`));
	chunks.push(Buffer.from(`\r\n--${boundary}--\r\n`));

	const result = await cxRequest(`${API.PAN_UPLOAD}?_from=mobilelearn&_token=${encodeURIComponent(token)}`, {
		method: 'POST',
		data: Buffer.concat(chunks),
		headers: {
			'Content-Type': `multipart/form-data; boundary=${boundary}`,
			Cookie: cookieSerialize(cookies, API.PAN_UPLOAD)
		}
	});

	const parsed = JSON.parse(result.data);
	if (!parsed.objectId) throw new Error(parsed.message || '图片上传失败');
	return String(parsed.objectId);
}
