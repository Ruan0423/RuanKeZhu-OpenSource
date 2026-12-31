import { buildUserAgent } from '../../honghueasystudy_desktop/packages/app/src/signin/core/http';
import type { ChaoxingCookies, SigninActivity } from '../../honghueasystudy_desktop/packages/app/src/signin/core/types';

/** 构造测试账号上下文 */
export function makeAccount(overrides: Partial<ChaoxingCookies> = {}): ChaoxingCookies {
	const uniqueId = 'a'.repeat(32);
	const deviceModel = 'SM-S9010';
	const base: ChaoxingCookies = {
		vc3: 'vc3-value',
		_uid: '10001',
		_d: 'dev-value',
		uf: '张三',
		fid: '100',
		name: '张三',
		puid: '20002',
		uid: '9001',
		configuredFid: '100',
		fidList: [
			{ fid: '100', name: 'A大学' },
			{ fid: '200', name: 'B大学' }
		],
		deviceCode: 'ZGV2aWNlLWNvZGUtZm9yLXRlc3Q=',
		uniqueId,
		deviceModel,
		ua: buildUserAgent({ uniqueId, deviceModel }),
		packageName: 'com.chaoxing.mobile',
		identityComplete: true,
		jar: {
			fid: '100',
			uf: '张三',
			_d: 'dev-value',
			_uid: '10001',
			UID: '10001',
			vc3: 'vc3-value'
		}
	};
	return { ...base, ...overrides };
}

/** 构造签到活动 */
export function makeActivity(overrides: Partial<SigninActivity> = {}): SigninActivity {
	return {
		activeId: '50001',
		name: '测试签到',
		courseId: '30001',
		classId: '40001',
		otherId: 0,
		ext: JSON.stringify({ key: 'ext-value' }),
		...overrides
	};
}

/** 从表单里读取并解析 JSON 字段 */
export function jsonField(form: Record<string, string>, key: string): any {
	try {
		return JSON.parse(form[key]);
	} catch {
		return null;
	}
}

// ------------------------------------------------------------ protobuf 编码（仅测试用）

function varint(value: number): Buffer {
	const bytes: number[] = [];
	let n = value;
	while (n >= 0x80) {
		bytes.push((n & 0x7f) | 0x80);
		n = Math.floor(n / 128);
	}
	bytes.push(n & 0x7f);
	return Buffer.from(bytes);
}

function fieldVarint(field: number, value: number): Buffer {
	return Buffer.concat([varint(field * 8), varint(value)]);
}

function fieldBytes(field: number, value: Buffer): Buffer {
	return Buffer.concat([varint(field * 8 + 2), varint(value.length), value]);
}

function jid(name: string): Buffer {
	return fieldBytes(1, Buffer.from(name, 'utf8'));
}

function keyValue(key: string, stringValue: string): Buffer {
	return Buffer.concat([fieldBytes(1, Buffer.from(key, 'utf8')), fieldBytes(6, Buffer.from(stringValue, 'utf8'))]);
}

/** 构造 Meta(MessageBody) 的 Base64，用于漫游消息测试 */
export function buildRoamingMessage(options: { to: string; attachment: any; timestamp: number }): string {
	const body = Buffer.concat([
		fieldBytes(3, jid(options.to)),
		fieldBytes(5, keyValue('attachment', JSON.stringify(options.attachment)))
	]);
	const meta = Buffer.concat([fieldVarint(4, options.timestamp), fieldBytes(6, body)]);
	return meta.toString('base64');
}
