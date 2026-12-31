/**
 * 能力优化验收：逐项模拟用户使用，并对照 faker 文档检查接口与参数。
 *
 * 运行：npx tsx tests/signin/acceptance.ts
 */
import crypto from 'crypto';
import fs from 'fs';
import os from 'os';
import path from 'path';
import { Acceptance, MockChaoxing } from './harness';
import { buildRoamingMessage, jsonField, makeAccount, makeActivity } from './fixtures';
import {
	buildUserAgent,
	cookieSerialize,
	generateUniqueId,
	randomizedDeviceCode,
	uaForUrl
} from '../../honghueasystudy_desktop/packages/app/src/signin/core/http';
import {
	AUTH_FAILED,
	applyUserInfo,
	atypeNameToSignType,
	decryptImPassword,
	ensureIdentity,
	fetchUserInfo,
	getCourses,
	getEasemobConfig,
	getEasemobGroups,
	getRoamingSignActivities,
	loginWithResult,
	parseImRoamingMessage,
	setConfiguredFid
} from '../../honghueasystudy_desktop/packages/app/src/signin/core/user';
import {
	clearPreSignCache,
	getActivity,
	getGestureSignCode,
	isQRCodeExpired,
	parseQRCode,
	postAnalysis,
	preSign,
	preSign2,
	traverseCourseActivity
} from '../../honghueasystudy_desktop/packages/app/src/signin/core/activity';
import {
	classifyResponse,
	performSign,
	performSignOut
} from '../../honghueasystudy_desktop/packages/app/src/signin/core/sign';
import { solveCaptcha } from '../../honghueasystudy_desktop/packages/app/src/signin/core/captcha';
import {
	buildFaceResult,
	checkFaceResult,
	getStoredFaceObjectId
} from '../../honghueasystudy_desktop/packages/app/src/signin/core/face';
import {
	runAccountsSerially,
	sharedSignOptions
} from '../../honghueasystudy_desktop/packages/app/src/signin/core/multi';

const mock = new MockChaoxing();
const acc = new Acceptance();

function reset(): void {
	mock.reset();
	clearPreSignCache();
}

function json(data: any, status = 200): { status: number; data: string } {
	return { status, data: JSON.stringify(data) };
}

/** 登录传输密钥：与 faker 的 TRANSFER_KEY 同一占位值，运行前会替换为真实密钥 */
const TRANSFER_KEY = 'u2oh6Vu^HWe4_AES';

function decryptLoginField(value: string): string {
	const key = Buffer.from(TRANSFER_KEY, 'utf8');
	const encrypted = Buffer.from(String(value || '').replace(/%2B/g, '+'), 'base64');
	const decipher = crypto.createDecipheriv('aes-128-cbc', key, key);
	return Buffer.concat([decipher.update(encrypted), decipher.final()]).toString('utf8');
}

/** 注册签到成功响应 */
function signSuccess(): void {
	mock.onPost('/pptSign/stuSignajax', () => ({ data: 'success' }));
}

/** 注册分析链 */
function analysisOk(code = 'a1b2c3'): void {
	mock.onGet('/pptSign/analysis2', () => ({ data: 'ok' }));
	mock.onGet('/pptSign/analysis', () => ({ data: `var x = code='+'${code}';` }));
}

async function run(name: string, fn: () => Promise<void>): Promise<void> {
	acc.start(name);
	reset();
	try {
		await fn();
		console.log(`✓ ${name}`);
	} catch (e: any) {
		acc.ok(false, `测试异常：${(e && e.stack) || e}`);
	}
}

// ============================================================ 1. 登录
async function test1(): Promise<void> {
	mock.onPost('/fanyalogin', () => ({
		data: JSON.stringify({ status: true }),
		headers: {
			'set-cookie': '_uid=10001; Path=/, _d=dev-value; Path=/, vc3=vc3-value; Path=/, uf=%E5%BC%A0%E4%B8%89; Path=/'
		}
	}));
	mock.onGet('/apis/login/userLogin4Uname.do', () =>
		json({
			msg: {
				uid: 9001,
				puid: 20002,
				name: '张三',
				fid: 100,
				schoolname: 'A大学',
				uname: 'zhangsan',
				pic: 'http://pic',
				clientId: 'client-abc',
				accountInfo: { imAccount: { password: '0011' } },
				unitConfigInfos: [
					{ fid: 100, schoolname: 'A大学' },
					{ fid: 200, schoolname: 'B大学' }
				]
			}
		})
	);

	const login = await loginWithResult('13800000000', 'password');
	acc.ok(login.ok, '登录成功');
	const loginReq = mock.last('/fanyalogin', 'POST')!;
	acc.eq(loginReq.form.fid, '-1', '登录 fid=-1');
	acc.contains(loginReq.body, 'refer=https%3A%2F%2Fi.chaoxing.com', '登录 refer 单次编码');
	acc.eq(loginReq.form.t, 'true', '登录 t=true');
	acc.eq(loginReq.form.forbidotherlogin, '0', '允许其他端同时登录');
	acc.eq(loginReq.form.validate, '', '登录 validate 为空');
	acc.ok(loginReq.form.uname !== '13800000000', 'uname 不是明文手机号');
	acc.eq(decryptLoginField(loginReq.form.uname), '13800000000', 'uname 为 AES/CBC 加密');
	acc.eq(decryptLoginField(loginReq.form.password), 'password', 'password 为 AES/CBC 加密');
	acc.ok(!String(loginReq.form.uname).includes('+'), 'uname 的 + 已替换为 %2B');
	acc.ok(!String(loginReq.form.password).includes('%20'), 'password 不含 %20');
	acc.contains(loginReq.headers['content-type'] || '', 'application/x-www-form-urlencoded', '登录表单类型');
	acc.eq(login.cookies?._uid, '10001', 'Cookie _uid 保存');
	acc.ok(!!login.cookies?.jar?.vc3, '完整 Cookie jar 保存');
	const cookies = login.cookies!;
	const complete = await ensureIdentity(cookies);
	acc.ok(complete, '用户信息补全成功');
	acc.eq(cookies.puid, '20002', 'puid');
	acc.eq(cookies.uid, '9001', 'uid');
	acc.eq(cookies.name, '张三', '真实姓名');
	acc.eq(cookies.fidList?.length, 2, '学校列表');
	acc.eq(cookies.configuredFid, '100', '默认学校取第一项');
	acc.eq(cookies.clientId, 'client-abc', 'clientId');
	acc.ok(!!cookies.deviceCode, 'deviceCode 已生成');
	acc.eq(cookies.uniqueId?.length, 32, 'uniqueId 32 位');
	acc.contains(cookies.ua || '', 'ChaoXingStudy_3_6.7.5_android_phone_10941_314', 'UA 完整 App 特征');
	const userReq = mock.last('/apis/login/userLogin4Uname.do');
	acc.eq(userReq?.method, 'GET', '用户信息走 GET 降级路径');
	// 重启后设备身份不变（同一账号对象重复补全）
	const deviceCode = cookies.deviceCode;
	const ua = cookies.ua;
	await ensureIdentity(cookies);
	acc.eq(cookies.deviceCode, deviceCode, '重启后 deviceCode 不变');
	acc.eq(cookies.ua, ua, '重启后 UA 不变');
}

// ============================================================ 2. uid 来源
async function test2(): Promise<void> {
	mock.onGet('/apis/login/userLogin4Uname.do', () =>
		json({ msg: { uid: 9001, puid: 22222, name: '张三', fid: 100, unitConfigInfos: [{ fid: 100, schoolname: 'A' }] } })
	);
	signSuccess();
	const cookies = makeAccount({ _uid: '11111', puid: undefined, fidList: undefined });
	await ensureIdentity(cookies);
	acc.eq(cookies.puid, '22222', 'puid 以用户信息接口为准');
	const result = await performSign(cookies, makeActivity(), { type: 'general', skipPreSign: true });
	acc.ok(result.ok, '普通签到成功');
	const req = mock.last('/pptSign/stuSignajax')!;
	acc.eq(req.form.uid, '22222', '签到请求 uid 使用 puid，而不是 Cookie _uid');
	acc.ok(req.form.uid !== '11111', '不再使用 _uid');
}

// ============================================================ 3. 学校 fid
async function test3(): Promise<void> {
	signSuccess();
	const cookies = makeAccount();
	setConfiguredFid(cookies, '200');
	acc.eq(cookies.configuredFid, '200', 'configuredFid 已切换');
	acc.eq(cookies.jar?.fid, '200', 'Cookie 中 fid 已改写');
	await performSign(cookies, makeActivity(), { type: 'general', skipPreSign: true });
	const req = mock.last('/pptSign/stuSignajax')!;
	acc.eq(req.form.fid, '200', '签到请求 fid 与 configuredFid 一致');
	acc.eq(req.cookies.fid, '200', '请求 Cookie 中 fid 一致');
	let threw = false;
	try {
		setConfiguredFid(cookies, '999');
	} catch {
		threw = true;
	}
	acc.ok(threw, '选择不在学校列表中的 fid 会被拒绝');
}

// ============================================================ 4. deviceCode
async function test4(): Promise<void> {
	const a = randomizedDeviceCode();
	const b = randomizedDeviceCode();
	acc.ok(a !== b, '随机 deviceCode 每次不同');
	acc.eq(Buffer.from(a, 'base64').length, 64, 'deviceCode 为 64 字节 Base64');
	const cookies = makeAccount();
	const original = cookies.deviceCode;
	let calls = 0;
	mock.onPost('/pptSign/stuSignajax', () => {
		calls += 1;
		return { data: calls === 1 ? '同一设备不允许重复签到' : 'success' };
	});
	const result = await performSign(cookies, makeActivity(), { type: 'general', skipPreSign: true });
	acc.ok(result.ok, '同设备限制后自动换码并成功');
	acc.ok(cookies.deviceCode !== original, 'deviceCode 已重置');
	acc.eq(mock.count('/pptSign/stuSignajax'), 2, '只重试一次');
	const second = mock.last('/pptSign/stuSignajax')!;
	acc.eq(second.form.deviceCode, cookies.deviceCode, '重试请求使用新 deviceCode');
}

// ============================================================ 5. UA
async function test5(): Promise<void> {
	const ua = buildUserAgent({ uniqueId: 'b'.repeat(32), deviceModel: 'SM-S9010' });
	acc.ok(
		/\(schild:[a-f0-9]{32}\) \(device:SM-S9010\) Language\/zh_CN com\.chaoxing\.mobile\/ChaoXingStudy_3_6\.7\.5_android_phone_10941_314 \(@Kalimdor\)_b{32}$/.test(
			ua
		),
		'UA 结构与 faker 一致'
	);
	const cookies = makeAccount();
	acc.eq(uaForUrl('https://mobilelearn.chaoxing.com/x', cookies), cookies.ua, '手机端域名使用 App UA');
	acc.contains(uaForUrl('https://passport2.chaoxing.com/fanyalogin', cookies), 'Mozilla', '登录域名保持网页 UA');
	const other = makeAccount({ uniqueId: generateUniqueId(), deviceCode: randomizedDeviceCode() });
	acc.ok(other.uniqueId !== cookies.uniqueId, '不同账号 uniqueId 不同');
	signSuccess();
	await performSign(cookies, makeActivity(), { type: 'general', skipPreSign: true });
	const req = mock.last('/pptSign/stuSignajax')!;
	acc.eq(req.headers['user-agent'], cookies.ua, '签到请求头 UA 为账号稳定 App UA');
	acc.contains(req.headers['user-agent'], '(schild:', '请求头 UA 含 schild');
}

// ============================================================ 6. Cookie
async function test6(): Promise<void> {
	const cookies = makeAccount({
		jar: { fid: '100', uf: '张三', _d: 'dev-value', UID: '10001', vc3: 'vc3-value', custom: 'keep-me' }
	});
	mock.onGet('/v2/apis/active/student/activelist', () => json({ data: { activeList: [], ext: {} } }));
	const { cxGet } = await import('../../honghueasystudy_desktop/packages/app/src/signin/core/http');
	await cxGet('https://mobilelearn.chaoxing.com/test', cookies);
	const mobile = mock.last('/test')!;
	acc.eq(mobile.cookies.custom, 'keep-me', '完整 Cookie 集合发送到 mobilelearn');
	acc.eq(mobile.cookies.vc3, 'vc3-value', '登录态 Cookie 保留');
	await cxGet('https://data-xxt.aichaoxing.com/test', cookies);
	const xxt = mock.last('/test')!;
	acc.eq(xxt.cookies.custom, 'keep-me', 'data-xxt 同样携带登录态');
	await cxGet('https://a1-vip6.easemob.com/cx-dev/cxstudy/token', cookies);
	const im = mock.last('/cx-dev/cxstudy/token')!;
	acc.eq(im.headers.cookie, undefined, '环信域名不携带超星登录态');
	setConfiguredFid(cookies, '200');
	const serialized = cookieSerialize(cookies, 'https://mobilelearn.chaoxing.com');
	acc.contains(serialized, 'fid=200', '切学校后 Cookie fid 一致');
	acc.contains(serialized, 'vc3=vc3-value', 'Cookie 包含登录态 vc3');
	acc.contains(serialized, 'custom=keep-me', 'Cookie 保留自定义字段');
	acc.ok(!serialized.includes('undefined'), 'Cookie 不输出 undefined');
}

// ============================================================ 7. 课程列表
async function test7(): Promise<void> {
	mock.onGet('/mycourse/backclazzdata', () =>
		json({
			result: 1,
			channelList: [
				{
					content: {
						id: 111,
						name: '数学班',
						course: { data: [{ id: 222, name: '高等数学', teacherfactor: '李老师', schools: 'A大学' }] }
					}
				}
			]
		})
	);
	const cookies = makeAccount();
	const courses = await getCourses(cookies);
	acc.ok(Array.isArray(courses), 'JSON 课程列表可用');
	const list = courses as any[];
	acc.eq(list[0]?.courseId, '222', 'courseId');
	acc.eq(list[0]?.classId, '111', 'classId');
	acc.eq(list[0]?.courseName, '高等数学', '课程名');
	acc.eq(list[0]?.className, '数学班', '班级名');

	// result=0 视为会话失效
	reset();
	mock.onGet('/mycourse/backclazzdata', () => json({ result: 0 }));
	const expired = await getCourses(cookies);
	acc.eq(expired, AUTH_FAILED, '课程接口 result=0 触发重新登录');

	// 旧接口降级：Cookie 必须真正带上
	reset();
	mock.onGet('/mycourse/backclazzdata', () => ({ data: '<html>login</html>' }));
	mock.onPost('/visit/courselistdata', () => ({ data: '<a href="/x?course_333_444">课程</a>' }));
	const legacy = await getCourses(cookies);
	acc.ok(Array.isArray(legacy), '旧接口降级可用');
	acc.eq((legacy as any[])[0]?.courseId, '333', '旧接口 courseId');
	acc.eq((legacy as any[])[0]?.classId, '444', '旧接口 classId');
	const legacyReq = mock.last('/visit/courselistdata', 'POST')!;
	acc.contains(legacyReq.headers.cookie || '', 'vc3=vc3-value', '旧接口降级携带登录 Cookie');
	acc.contains(legacyReq.headers.cookie || '', '_uid=10001', '旧接口降级携带 _uid');
}

// ============================================================ 8. 活动发现
async function test8(): Promise<void> {
	const now = Date.now();
	mock.onGet('/v2/apis/active/student/activelist', () =>
		json({
			data: {
				activeList: [
					{ id: 1, type: 2, status: 1, startTime: now - 30 * 60 * 1000, otherId: 3 },
					{ id: 2, type: 3, status: 1, startTime: now, otherId: 0 },
					{ id: 3, type: 2, status: 1, startTime: now - 60 * 1000, otherId: 5 },
					{ id: 4, type: 74, status: 1, startTime: now, otherId: 2 }
				],
				ext: { foo: 'bar' }
			}
		})
	);
	const activity = await getActivity(makeAccount(), { courseId: '222', classId: '111' });
	acc.ok(activity !== 'TooFrequent', '活动查询成功');
	const item = activity as any;
	acc.eq(item.activeId, '4', '只返回最新可签活动');
	acc.eq(item.otherId, 2, '保留签到类型');
	acc.eq(JSON.parse(item.ext).foo, 'bar', '保存活动列表顶层 ext');
	acc.ok(item.startTime + 20 * 60 * 1000 > Date.now(), '已结束超过 20 分钟的活动被过滤');
	const req = mock.last('/v2/apis/active/student/activelist')!;
	acc.eq(req.query.fid, '0', '活动列表 fid=0');
	acc.eq(req.query.showNotStartedActive, '0', 'showNotStartedActive=0');
}

// ============================================================ 9. 活动 ext
async function test9(): Promise<void> {
	mock.onPost('/newsign/preSign', () => ({ data: '{"status":true}' }));
	analysisOk();
	const activity = makeActivity({ ext: '{"raw":"ext-content"}' });
	const status = await preSign(makeAccount(), activity);
	acc.eq(status, 'ready', 'preSign 成功');
	const req = mock.last('/newsign/preSign', 'POST')!;
	acc.eq(req.form.ext, '{"raw":"ext-content"}', '新版 preSign 表单体携带 ext');
}

// ============================================================ 10. 新版 preSign
async function test10(): Promise<void> {
	mock.onPost('/newsign/preSign', () => ({ data: '{"status":true}' }));
	analysisOk();
	const cookies = makeAccount();
	const activity = makeActivity();
	const status = await preSign(cookies, activity);
	acc.eq(status, 'ready', 'preSign 返回可签到');
	const req = mock.last('/newsign/preSign', 'POST')!;
	acc.eq(req.host, 'data-xxt.aichaoxing.com', '优先 data-xxt 域名');
	acc.eq(req.query.courseId, '30001', 'query courseId');
	acc.eq(req.query.classId, '40001', 'query classId');
	acc.eq(req.query.activePrimaryId, '50001', 'query activePrimaryId');
	acc.eq(req.query.general, '1', 'query general=1');
	acc.eq(req.query.sys, '1', 'query sys=1');
	acc.eq(req.query.ls, '1', 'query ls=1');
	acc.eq(req.query.appType, '15', 'query appType=15');
	acc.eq(req.query.uid, '20002', 'query uid=puid');
	acc.eq(req.query.isTeacherViewOpen, '0', 'query isTeacherViewOpen=0');
	acc.eq(req.headers['x-requested-with'], 'XMLHttpRequest', 'X-Requested-With');
	acc.contains(req.headers.referer || '', 'mobilelearn.chaoxing.com/newsign/preSign', 'Referer 指向 mobilelearn');

	// 404 回退
	reset();
	mock.onPost('/newsign/preSign', (req) =>
		req.host === 'data-xxt.aichaoxing.com' ? { status: 404, data: '' } : { data: '{"status":true}' }
	);
	analysisOk();
	const fallbackStatus = await preSign(makeAccount(), makeActivity({ activeId: '50002' }));
	acc.eq(fallbackStatus, 'ready', '404 时回退 mobilelearn 成功');
	acc.eq(mock.count('/newsign/preSign'), 2, 'data-xxt 与 mobilelearn 各一次');

	// 403 重登
	reset();
	let count = 0;
	mock.onPost('/newsign/preSign', () => {
		count += 1;
		return count === 1 ? { status: 403, data: '' } : { data: '{"status":true}' };
	});
	analysisOk();
	let relogged = 0;
	const reloginCookies = makeAccount();
	const status403 = await preSign(reloginCookies, makeActivity({ activeId: '50003' }), {
		relogin: async () => {
			relogged += 1;
			// 模拟重登：就地更新同一个 Cookie 对象
			reloginCookies.vc3 = 'fresh-vc3';
			reloginCookies.jar = { ...(reloginCookies.jar || {}), vc3: 'fresh-vc3' };
			return true;
		}
	});
	acc.eq(status403, 'ready', '403 重登后重试成功');
	acc.eq(relogged, 1, '403 触发一次重新登录');
	const retryReq = mock.find('/newsign/preSign', 'POST')[1]!;
	acc.contains(retryReq.cookies.vc3 || '', 'fresh-vc3', '403 重试携带重登后的 Cookie');

	// data-xxt 按 faker 追加 Host 头
	const xxtReq = mock.find('/newsign/preSign', 'POST')[0]!;
	acc.eq(xxtReq.headers.host, 'mobilelearn.chaoxing.com', 'data-xxt preSign 追加 Host');
	acc.eq(xxtReq.maxRedirects, 0, 'preSign 不跟随重定向');
}

// ============================================================ 11. preSign 时机
async function test11(): Promise<void> {
	const now = Date.now();
	mock.onGet('/v2/apis/active/student/activelist', () =>
		json({ data: { activeList: [{ id: 9, type: 2, status: 1, startTime: now, otherId: 2 }], ext: {} } })
	);
	// 检测阶段只读活动
	await getActivity(makeAccount(), { courseId: '222', classId: '111' });
	acc.eq(mock.count('/newsign/preSign'), 0, '检测阶段不产生 preSign 请求');
	mock.onPost('/newsign/preSign', () => ({ data: '{"status":true}' }));
	analysisOk();
	const cookies = makeAccount();
	const activity = makeActivity({ activeId: '777', ext: '{"a":1}' });
	await preSign(cookies, activity);
	await preSign(cookies, activity);
	acc.eq(mock.count('/newsign/preSign'), 1, '同一活动多次签到只登记一次');
	await preSign(cookies, activity, { force: true });
	acc.eq(mock.count('/newsign/preSign'), 2, 'force 时强制重新登记');
	// 另一个账号签同一活动：缓存不能串号
	const other = makeAccount({ puid: '30003', _uid: '10002', uid: '9002' });
	await preSign(other, activity);
	acc.eq(mock.count('/newsign/preSign'), 3, '不同账号各自登记 preSign');
}

// ============================================================ 12. preSign 响应
async function test12(): Promise<void> {
	const cases: Array<{ body: string; status?: number; expect: string }> = [
		{ body: '下次早点哦', expect: 'expired' },
		{ body: '{"primaryAttend":{"status":1}}', expect: 'already' },
		{ body: '{"signstatus=3}', expect: 'already' },
		{ body: '校验失败，未查询到活动数据', expect: 'no-permission' },
		{ body: '', status: 302, expect: 'no-permission' },
		{ body: '', status: 403, expect: 'session-expired' },
		{ body: '{"primaryAttend":{"status":0}}', expect: 'ready' }
	];
	for (const item of cases) {
		reset();
		mock.onPost('/newsign/preSign', () => ({ status: item.status || 200, data: item.body }));
		analysisOk();
		const status = await preSign(makeAccount(), makeActivity({ activeId: `resp-${item.expect}-${item.status || 0}` }));
		acc.eq(status, item.expect, `preSign 响应「${item.body || item.status}」分类`);
	}
}

// ============================================================ 13. analysis
async function test13(): Promise<void> {
	mock.onGet('/pptSign/analysis2', () => ({ data: 'ok' }));
	mock.onGet('/pptSign/analysis', () => ({ data: `x code='+'deadbeef'; y` }));
	await postAnalysis(makeAccount(), '123');
	const first = mock.last('/pptSign/analysis')!;
	acc.eq(first.query.vs, '1', 'analysis vs=1');
	acc.eq(first.query.DB_STRATEGY, 'RANDOM', 'analysis DB_STRATEGY=RANDOM');
	acc.eq(first.query.aid, '123', 'analysis aid=activeId');
	const second = mock.last('/pptSign/analysis2')!;
	acc.eq(second.query.DB_STRATEGY, 'RANDOM', 'analysis2 DB_STRATEGY=RANDOM');
	acc.eq(second.query.code, 'deadbeef', 'analysis2 使用解析出的 code');
	// 解析失败
	reset();
	mock.onGet('/pptSign/analysis', () => ({ data: 'no code here' }));
	let threw = false;
	try {
		await postAnalysis(makeAccount(), '124');
	} catch (e: any) {
		threw = String(e.message).includes('no code here');
	}
	acc.ok(threw, '解析失败时错误信息包含响应原文');
}

// ============================================================ 14. 普通/点击签到
async function test14(): Promise<void> {
	signSuccess();
	const cookies = makeAccount();
	const activity = makeActivity({ otherId: 0, ifphoto: 0 });
	const result = await performSign(cookies, activity, { type: 'general', skipPreSign: true });
	acc.ok(result.ok, '普通签到成功');
	const req = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(req.query && Object.keys(req.query).length, 0, 'URL 不带 query');
	acc.eq(req.form.activeId, '50001', 'activeId');
	acc.eq(req.form.courseId, '30001', 'courseId');
	acc.eq(req.form.uid, '20002', 'uid=puid');
	acc.eq(req.form.name, '张三', 'name');
	acc.eq(req.form.clientip, '', 'clientip 空串');
	acc.eq(req.form.appType, '15', 'appType=15');
	acc.eq(req.form.fid, '100', 'fid=configuredFid');
	acc.eq(req.form.deviceCode, cookies.deviceCode, 'deviceCode');
	acc.contains(req.headers['content-type'] || '', 'application/x-www-form-urlencoded', '表单 Content-Type');
	acc.eq(req.headers['x-requested-with'], 'XMLHttpRequest', 'X-Requested-With');
	acc.contains(req.headers.referer || '', '/newsign/preSign', 'Referer');
}

// ============================================================ 15. 手势
async function test15(): Promise<void> {
	mock.onGet('/widget/weixin/sign/stuSignController/preSign', () => ({
		data: '<input id="signCode" value="0,1,2,5" />'
	}));
	signSuccess();
	const cookies = makeAccount();
	const activity = makeActivity({ otherId: 3 });
	const result = await performSign(cookies, activity, { type: 'gesture', skipPreSign: true });
	acc.ok(result.ok, '手势签到成功');
	const weixin = mock.last('/widget/weixin/sign/stuSignController/preSign')!;
	acc.eq(weixin.query.activeId, '50001', '微信手势页 activeId');
	acc.eq(weixin.query.puid, '20002', '微信手势页参数名是 puid');
	const req = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(req.form.signCode, '0,1,2,5', '提交 signCode');
	acc.eq(req.form.deviceCode, cookies.deviceCode, '手势签到带 deviceCode');
}

// ============================================================ 16. 密码/签到码
async function test16(): Promise<void> {
	mock.onGet('/widget/sign/pcStuSignController/checkSignCode', () => json({ result: 1 }));
	signSuccess();
	const cookies = makeAccount();
	const activity = makeActivity({ otherId: 5 });
	const result = await performSign(cookies, activity, { type: 'code', skipPreSign: true, signCode: '1234' });
	acc.ok(result.ok, '手动输入签到码成功');
	const req = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(req.form.signCode, '1234', '提交 signCode');
	acc.eq(mock.count('/pptSign/stuSignajax'), 1, '自动模式外只提交一次');

	// 自动签到未预存签到码：不猜码
	reset();
	signSuccess();
	const autoResult = await performSign(cookies, activity, { type: 'code', skipPreSign: true, auto: true });
	acc.ok(!autoResult.ok, '自动签到未预存签到码时失败');
	acc.eq(mock.count('/pptSign/stuSignajax'), 0, '不会用错误码反复撞接口');

	// 预存签到码时允许自动提交
	reset();
	signSuccess();
	const autoResult2 = await performSign(cookies, activity, {
		type: 'code',
		skipPreSign: true,
		auto: true,
		config: { signCode: '8888' } as any
	});
	acc.ok(autoResult2.ok, '预存签到码后自动签到成功');
	acc.eq(mock.last('/pptSign/stuSignajax', 'POST')?.form.signCode, '8888', '使用预存签到码');
}

// ============================================================ 17. 位置
async function test17(): Promise<void> {
	signSuccess();
	const cookies = makeAccount();
	const address = { lon: '120.123456', lat: '30.654321', address: '教学楼A' };
	const result = await performSign(cookies, makeActivity({ otherId: 4 }), {
		type: 'location',
		skipPreSign: true,
		address
	});
	acc.ok(result.ok, '位置签到成功');
	const req = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(req.form.address, '教学楼A', 'address');
	acc.eq(req.form.ifTiJiao, '1', 'ifTiJiao=1');
	acc.eq(req.form.vpProbability, '-1', 'vpProbability=-1');
	acc.eq(req.form.vpStrategy, '', 'vpStrategy 空串');
	acc.eq(req.form.location, undefined, '位置签不发送 location');
	const location = jsonField(req.form, 'locationResult');
	acc.ok(!!location, 'locationResult 为 JSON');
	acc.eq(location.result, 1, 'locationResult.result=1');
	acc.eq(location.address, '教学楼A', 'locationResult.address');
	acc.eq(location.mockData, JSON.stringify({ strategy: 0, probability: -1 }), 'mockData 与 faker 一致');
	acc.eq(Number(req.form.latitude), location.latitude, '顶层 latitude 与 locationResult 一致');
	acc.eq(Number(req.form.longitude), location.longitude, '顶层 longitude 与 locationResult 一致');
	acc.ok(Math.abs(location.latitude - 30.654321) <= 0.00005, '正常抖动 ±0.00005');
	acc.ok(Math.abs(location.longitude - 120.123456) <= 0.00005, '正常抖动 ±0.00005');

	// 超范围收紧
	reset();
	let calls = 0;
	mock.onPost('/pptSign/stuSignajax', () => {
		calls += 1;
		return { data: calls === 1 ? 'errorLocation_50' : 'success' };
	});
	const tighten = await performSign(cookies, makeActivity({ otherId: 4 }), {
		type: 'location',
		skipPreSign: true,
		address
	});
	acc.ok(tighten.ok, '超范围后收紧坐标重试成功');
	acc.eq(mock.count('/pptSign/stuSignajax'), 2, '只收紧重试一次');
	const tightLocation = jsonField(mock.last('/pptSign/stuSignajax')!.form, 'locationResult');
	acc.ok(Math.abs(tightLocation.latitude - 30.654321) <= 0.00001, '收紧到 ±0.00001');
	acc.ok(Math.abs(tightLocation.longitude - 120.123456) <= 0.00001, '收紧到 ±0.00001');

	// 多地址
	reset();
	let addrCalls = 0;
	mock.onPost('/pptSign/stuSignajax', (req) => {
		addrCalls += 1;
		return { data: req.form.address === '地址一' ? 'errorLocation_30' : 'success' };
	});
	const multi = await performSign(cookies, makeActivity({ otherId: 4 }), {
		type: 'location',
		skipPreSign: true,
		presetAddress: [
			{ lon: '120.1', lat: '30.1', address: '地址一' },
			{ lon: '120.2', lat: '30.2', address: '地址二' }
		]
	});
	acc.ok(multi.ok, '多地址依次尝试后成功');
	const addresses = mock.find('/pptSign/stuSignajax').map((req) => req.form.address);
	acc.ok(addresses.includes('地址一') && addresses.includes('地址二'), '两个地址都尝试过');
}

// ============================================================ 18. 拍照
async function test18(): Promise<void> {
	signSuccess();
	const cookies = makeAccount();
	const click = await performSign(cookies, makeActivity({ otherId: 0, ifphoto: 1 }), {
		type: 'photo',
		skipPreSign: true,
		photoMode: 'click'
	});
	acc.ok(click.ok, '不配图片也能点击签到');
	const clickReq = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(clickReq.form.objectId, undefined, '点击签到不带 objectId');
	acc.eq(clickReq.form.useragent, '', '表单 useragent 空串');
	acc.eq(clickReq.headers['user-agent'], cookies.ua, '真实 UA 在请求头');

	// 图片签到
	reset();
	mock.onGet('/api/token/uservalid', () => ({ data: '{"_token":"pan-token"}' }));
	mock.onPost('/upload', () => ({ data: '{"objectId":"obj-123"}' }));
	signSuccess();
	const photoPath = path.join(os.tmpdir(), `signin-photo-${Date.now()}.jpg`);
	fs.writeFileSync(photoPath, Buffer.from([0xff, 0xd8, 0xff, 0xd9]));
	const image = await performSign(cookies, makeActivity({ otherId: 0, ifphoto: 1 }), {
		type: 'photo',
		skipPreSign: true,
		photoMode: 'image',
		photoPath
	});
	fs.unlinkSync(photoPath);
	acc.ok(image.ok, '图片签到成功');
	const imageReq = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(imageReq.form.objectId, 'obj-123', '图片签到带 objectId');
	acc.contains(mock.last('/upload')?.body || '', 'puid', '上传表单包含 puid');
	acc.contains(mock.last('/upload')?.url || '', '_from=mobilelearn', '上传 query _from=mobilelearn');
}

// ============================================================ 19. 二维码
async function test19(): Promise<void> {
	mock.onGet('/newsign/signDetail', () => json({ isOver: 0, signCode: 'c1' }));
	signSuccess();
	const cookies = makeAccount();
	const parsed = parseQRCode('SIGNIN:enc=abc&code=c1&aid=555');
	acc.eq(parsed.enc, 'abc', 'SIGNIN: 前缀解析 enc');
	acc.eq(parsed.code, 'c1', 'SIGNIN: 前缀解析 code');
	acc.eq(parsed.aid, '555', 'SIGNIN: 前缀解析 aid');
	const urlParsed = parseQRCode('https://example.com/s?enc=e2&c=c2&id=556');
	acc.eq(urlParsed.enc, 'e2', 'URL 解析 enc');
	acc.eq(urlParsed.code, 'c2', 'URL 解析 code');
	acc.eq(urlParsed.aid, '556', 'URL 解析 aid');

	const result = await performSign(cookies, makeActivity({ otherId: 2 }), {
		type: 'qr',
		skipPreSign: true,
		enc: 'SIGNIN:enc=abc&code=c1&aid=555'
	});
	acc.ok(result.ok, '二维码签到成功');
	const req = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(req.form.enc, 'abc', '提交 enc');
	acc.eq(req.form.activeId, '555', 'activeId 使用二维码 aid');
	acc.eq(req.form.deviceCode, cookies.deviceCode, '二维码签到带 deviceCode');
	acc.eq(req.form.vpProbability, '-1', 'vpProbability=-1');
	acc.eq(req.form.vpStrategy, '', 'vpStrategy 空串');
	acc.eq(req.form.locationResult, undefined, '无地址时不发位置字段');
	const detail = mock.last('/newsign/signDetail')!;
	acc.eq(detail.query.activePrimaryId, '555', 'signDetail activePrimaryId');
	acc.eq(detail.query.type, '1', 'signDetail type=1');
	acc.eq(detail.query.msg, 'c1', 'signDetail msg=code');

	// 过期
	reset();
	mock.onGet('/newsign/signDetail', () => json({ isOver: 1 }));
	const expired = await performSign(cookies, makeActivity({ otherId: 2 }), {
		type: 'qr',
		skipPreSign: true,
		enc: 'SIGNIN:enc=abc&code=c1&aid=555'
	});
	acc.ok(!expired.ok, '过期二维码不提交');
	acc.eq(mock.count('/pptSign/stuSignajax'), 0, '过期时没有签到请求');

	// 返回“请重新扫描”后重试
	reset();
	mock.onGet('/newsign/signDetail', () => json({ isOver: 0, signCode: 'c1' }));
	let qrCalls = 0;
	mock.onPost('/pptSign/stuSignajax', () => {
		qrCalls += 1;
		return { data: qrCalls === 1 ? '签到失败，请重新扫描。' : 'success' };
	});
	const retried = await performSign(cookies, makeActivity({ otherId: 2 }), {
		type: 'qr',
		skipPreSign: true,
		enc: 'SIGNIN:enc=abc&code=c1&aid=555'
	});
	acc.ok(retried.ok, '二维码过期文案后重试成功');
	acc.eq(mock.count('/pptSign/stuSignajax'), 2, '等待后重试一次');
}

// ============================================================ 20. 验证码
async function test20(): Promise<void> {
	mock.onGet('/captcha/get/conf', () => ({ data: 'cx_captcha_function({"t":1000000})' }));
	mock.onGet('/captcha/get/verification/image', () => ({
		data: 'cx_captcha_function({"token":"server-token","imageVerificationVo":{"shadeImage":"shade","cutoutImage":"cutout"}})'
	}));
	mock.onGet('/captcha/check/verification/result', () => ({
		data: 'cx_captcha_function({"result":true,"extraData":"{\\"validate\\":\\"v1\\"}"})'
	}));
	const solution = await solveCaptcha(makeAccount(), 'https://mobilelearn.chaoxing.com/newsign/preSign?x=1', () => 120);
	acc.eq(solution.validate, 'v1', '验证码返回 validate');
	const imageReq = mock.last('/captcha/get/verification/image')!;
	acc.eq(imageReq.query.captchaId, 'Qt9FIw9o4pwRjOyqM6yizZBh682qN2TU', 'captchaId');
	acc.eq(imageReq.query.type, 'slide', 'type=slide');
	acc.eq(imageReq.query.version, '1.1.20', 'version=1.1.20');
	acc.ok(/^[a-f0-9]{32}$/.test(imageReq.query.captchaKey || ''), 'captchaKey 为 MD5');
	acc.ok(/^[a-f0-9]{32}:1300000$/.test(imageReq.query.token || ''), 'token 为 MD5:时间');
	acc.ok(/^[a-f0-9]{32}$/.test(imageReq.query.iv || ''), 'iv 为 MD5');
	const resultReq = mock.last('/captcha/check/verification/result')!;
	acc.eq(resultReq.query.textClickArr, '[{"x":120}]', 'textClickArr');
	acc.eq(resultReq.query.coordinate, '[]', 'coordinate=[]');
	acc.eq(resultReq.query.runEnv, '10', 'runEnv=10');
	acc.eq(resultReq.query.t, 'a', 't=a');
	acc.eq(resultReq.query.token, 'server-token', '提交服务端返回的 token');
	acc.eq(resultReq.query.callback, 'cx_captcha_function', 'result 带 JSONP callback');
	acc.contains(resultReq.headers.referer || '', 'newsign/preSign', 'result 带 Referer');

	// 带 validate 签到
	reset();
	signSuccess();
	const result = await performSign(makeAccount(), makeActivity({ otherId: 0, info: { ifNeedVCode: 1 } }), {
		type: 'general',
		skipPreSign: true,
		captchaValidate: 'v1'
	});
	acc.ok(result.ok, '验证码通过后签到成功');
	acc.eq(mock.last('/pptSign/stuSignajax', 'POST')?.form.validate, 'v1', '签到表单带 validate');

	// 未提供 validate 时明确要求验证码
	reset();
	const need = await performSign(makeAccount(), makeActivity({ otherId: 0, info: { ifNeedVCode: 1 } }), {
		type: 'general',
		skipPreSign: true
	});
	acc.ok(need.needCaptcha, '需要验证码时返回 needCaptcha');
	acc.eq(mock.count('/pptSign/stuSignajax'), 0, '未完成验证码不提交');

	// captchaAuto + 本地求解器：自动取图并提交
	reset();
	mock.onGet('/captcha/get/conf', () => ({ data: 'cx_captcha_function({"t":1000000})' }));
	mock.onGet('/captcha/get/verification/image', () => ({
		data: 'cx_captcha_function({"token":"server-token","imageVerificationVo":{"shadeImage":"shade","cutoutImage":"cutout"}})'
	}));
	mock.onGet('/captcha/check/verification/result', () => ({
		data: 'cx_captcha_function({"result":true,"extraData":"{\\"validate\\":\\"auto-v\\"}"})'
	}));
	signSuccess();
	let solvedX = -1;
	const auto = await performSign(makeAccount(), makeActivity({ otherId: 0, info: { ifNeedVCode: 1 } }), {
		type: 'general',
		skipPreSign: true,
		config: { captchaAuto: true } as any,
		captchaSolver: () => {
			solvedX = 88;
			return 88;
		}
	});
	acc.ok(auto.ok, '自动验证码后签到成功');
	acc.eq(solvedX, 88, '自动模式调用本地求解器');
	acc.eq(mock.last('/pptSign/stuSignajax', 'POST')?.form.validate, 'auto-v', '自动验证码 validate 回填');
}

// ============================================================ 21. 人脸
async function test21(): Promise<void> {
	mock.onGet('/v2/apis/sign/collectionfilephotoEnc', () => json({ data: { oldObjectId: 'face-1' } }));
	const cookies = makeAccount();
	acc.eq(await getStoredFaceObjectId(cookies), 'face-1', '获取已存人脸 objectId');
	const faceResult = JSON.parse(buildFaceResult(cookies, 'face-1'));
	acc.eq(faceResult.currentFaceId, 'face-1', 'faceResult.currentFaceId');
	acc.eq(faceResult.LiveDetectionStatus, 1, 'LiveDetectionStatus 为数字 1');
	acc.eq(faceResult.collectStatus, 1, 'collectStatus 为数字 1');
	acc.ok(typeof faceResult.cxtime === 'string' && !!faceResult.cxtime, 'cxtime 为字符串');

	mock.onGet('/pptSign/check-face-result', () => json({ enc: 'face-enc', code: 'face-code' }));
	const face = await checkFaceResult(cookies, '50001', 'face-1', 'https://mobilelearn.chaoxing.com/x');
	acc.eq(face.faceEnc, 'face-enc', 'faceEnc');
	acc.eq(face.faceCode, 'face-code', 'faceCode');
	const faceReq = mock.last('/pptSign/check-face-result')!;
	acc.eq(faceReq.query.DB_STRATEGY, 'PRIMARY_KEY', 'DB_STRATEGY=PRIMARY_KEY');
	acc.eq(faceReq.query.STRATEGY_PARA, 'activeId', 'STRATEGY_PARA=activeId');
	acc.eq(faceReq.query.activeId, '50001', 'activeId');
	acc.ok(!!jsonField(faceReq.query, 'faceResult'), 'faceResult 为 JSON 字符串');

	// 带人脸签到
	reset();
	mock.onGet('/pptSign/check-face-result', () => json({ enc: 'face-enc', code: 'face-code' }));
	signSuccess();
	const result = await performSign(makeAccount(), makeActivity({ otherId: 0, info: { openCheckFaceFlag: 1 } }), {
		type: 'general',
		skipPreSign: true,
		faceObjectId: 'face-1'
	});
	acc.ok(result.ok, '人脸签到成功');
	const req = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(req.form.currentFaceId, 'face-1', 'currentFaceId');
	acc.eq(req.form.ifCFP, '0', 'ifCFP=0');
	acc.eq(req.form.faceEnc, 'face-enc', 'faceEnc');
	acc.eq(req.form.faceCode, 'face-code', 'faceCode');
	acc.eq(req.form.faceFailConfirmed, '0', 'faceFailConfirmed=0');

	// 现场上传人脸照片
	reset();
	mock.onGet('/api/token/uservalid', () => ({ data: '{"_token":"pan-token"}' }));
	mock.onPost('/upload', () => ({ data: '{"objectId":"face-uploaded"}' }));
	mock.onGet('/pptSign/check-face-result', () => json({ enc: 'face-enc', code: 'face-code' }));
	signSuccess();
	const facePath = path.join(os.tmpdir(), `signin-face-${Date.now()}.jpg`);
	fs.writeFileSync(facePath, Buffer.from([0xff, 0xd8, 0xff, 0xd9]));
	const uploaded = await performSign(makeAccount(), makeActivity({ otherId: 0, info: { openCheckFaceFlag: 1 } }), {
		type: 'general',
		skipPreSign: true,
		facePath
	});
	fs.unlinkSync(facePath);
	acc.ok(uploaded.ok, '上传人脸照片后签到成功');
	acc.eq(mock.last('/pptSign/stuSignajax', 'POST')?.form.currentFaceId, 'face-uploaded', '使用上传得到的人脸 objectId');

	// faceFail 重发一次
	reset();
	mock.onGet('/pptSign/check-face-result', () => json({ enc: 'face-enc', code: 'face-code' }));
	let faceCalls = 0;
	mock.onPost('/pptSign/stuSignajax', () => {
		faceCalls += 1;
		return { data: faceCalls === 1 ? 'faceFail_2' : 'success' };
	});
	const retried = await performSign(makeAccount(), makeActivity({ otherId: 0, info: { openCheckFaceFlag: 1 } }), {
		type: 'general',
		skipPreSign: true,
		faceObjectId: 'face-1'
	});
	acc.ok(retried.ok, '人脸失败后自动重试成功');
	const second = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(second.form.faceFailConfirmed, '1', '重试 faceFailConfirmed=1');
	acc.eq(second.form.faceFailCode, '2', '重试带 faceFailCode');
}

// ============================================================ 22. 响应处理
async function test22(): Promise<void> {
	const cases: Array<{ text: string; outcome: string }> = [
		{ text: 'success', outcome: 'success' },
		{ text: 'success2', outcome: 'late' },
		{ text: 'fail-need-qrcode', outcome: 'need-qrcode' },
		{ text: '签到失败，请重新扫描。', outcome: 'failed' },
		{ text: 'checkFace_abc', outcome: 'need-face' },
		{ text: 'errorLocation_12', outcome: 'location-out-of-range' },
		{ text: '您已签到过了', outcome: 'already' },
		{ text: '同一设备不允许重复签到', outcome: 'device-duplicated' },
		{ text: 'validate', outcome: 'success' },
		{ text: 'validate_enc2', outcome: 'success' },
		{ text: 'faceFail_2', outcome: 'face-failed' },
		{ text: '[face]异常', outcome: 'face-failed' },
		{ text: '其他错误', outcome: 'failed' }
	];
	for (const item of cases) {
		const classified = classifyResponse(item.text);
		acc.eq(classified.outcome, item.outcome, `响应「${item.text}」分类`);
	}
	acc.eq(classifyResponse('checkFace_abc').enc2, 'abc', 'checkFace_ 保存 enc2');
	acc.eq(classifyResponse('validate_enc2').enc2, 'enc2', 'validate_ 保存 enc2');
	acc.eq(classifyResponse('errorLocation_12').distance, 12, 'errorLocation_ 提取距离');
}

// ============================================================ 23. 同设备重复签到
async function test23(): Promise<void> {
	const cookies = makeAccount();
	const original = cookies.deviceCode;
	mock.onPost('/pptSign/stuSignajax', () => ({ data: '同一设备不允许重复签到' }));
	const result = await performSign(cookies, makeActivity(), { type: 'general', skipPreSign: true });
	acc.ok(!result.ok, '换码后仍失败时返回失败');
	acc.ok(cookies.deviceCode !== original, '失败后 deviceCode 也已更换并保留');
	acc.eq(mock.count('/pptSign/stuSignajax'), 2, '最多只重试一次，不进入死循环');
}

// ============================================================ 24. IM
async function test24(): Promise<void> {
	// 固定密文：明文 im-password，DES-ECB，密钥 SL2(M/eD（免去测试对 node-forge 的依赖）
	const encrypted = '9523f40340818f5797372f9b4c66d7fc';
	acc.eq(decryptImPassword(encrypted), 'im-password', 'IM 密码 DES 解密');

	mock.onPost('/cx-dev/cxstudy/token', () =>
		json({ access_token: 'im-token', user: { uuid: 'uuid-1', username: '9001' } })
	);
	const cookies = makeAccount({ imEncryptedPassword: encrypted });
	const config = await getEasemobConfig(cookies);
	acc.eq(config.accessToken, 'im-token', '获取 IM Token');
	const tokenReq = mock.last('/cx-dev/cxstudy/token')!;
	const tokenBody = JSON.parse(tokenReq.body);
	acc.eq(tokenBody.grant_type, 'password', 'IM grant_type=password');
	acc.eq(tokenBody.username, '9001', 'IM username=uid');
	acc.eq(tokenBody.password, 'im-password', 'IM password 已解密');
	acc.eq(tokenReq.headers['user-agent'], 'Easemob-SDK(Android) 4.9.0.1', 'IM UA');

	mock.onGet('/joined_chatgroups', () =>
		json({
			data: [
				{
					id: '777',
					name: '数学班',
					description: JSON.stringify({ courseInfo: { coursename: '高等数学', imageUrl: 'img' } })
				}
			]
		})
	);
	const groups = await getEasemobGroups(config);
	acc.eq(groups[0]?.id, '777', 'IM 群组 id');
	acc.eq(groups[0]?.name, '数学班', 'IM 群组名称');
	const groupReq = mock.last('/joined_chatgroups')!;
	acc.eq(groupReq.query.detail, 'true', '群组 detail=true');
	acc.eq(groupReq.query.version, 'v3', '群组 version=v3');
	acc.eq(groupReq.query.pagenum, '1', '群组 pagenum=1');
	acc.eq(groupReq.query.pagesize, '200', '群组 pagesize=200');
	acc.contains(groupReq.headers.authorization || '', 'Bearer im-token', '群组 Authorization');

	const attachment = {
		attachmentType: 15,
		att_chat_course: {
			aid: 88001,
			atype: 2,
			atypeName: '位置签到',
			title: '签到',
			subTitle: '今天 10:00',
			courseInfo: { classid: 40001, courseid: 30001, coursename: '高等数学' }
		}
	};
	const msg = buildRoamingMessage({ to: '777@conference.easemob.com', attachment, timestamp: Date.now() });
	const parsed = parseImRoamingMessage(msg);
	acc.eq(parsed?.activeId, '88001', '漫游消息解析 activeId');
	acc.eq(parsed?.classId, '40001', '漫游消息解析 classId');
	acc.eq(parsed?.courseId, '30001', '漫游消息解析 courseId');
	acc.eq(parsed?.atypeName, '位置签到', '漫游消息解析 atypeName');
	acc.eq(parsed?.chatId, '777', '漫游消息解析 chatId');

	mock.onPost('/messageroaming', () => json({ data: { msgs: [{ msg }] } }));
	const activities = await getRoamingSignActivities(config, '777');
	acc.eq(activities.length, 1, '拉取漫游签到消息');
	const roamingReq = mock.last('/messageroaming')!;
	const roamingBody = JSON.parse(roamingReq.body);
	acc.eq(roamingBody.start, '-1', '漫游 start=-1');
	acc.eq(roamingBody.end, '-1', '漫游 end=-1');
	acc.eq(roamingBody.queue, '777@conference.easemob.com', '漫游 queue');
	acc.contains(roamingReq.headers.authorization || '', 'Bearer im-token', '漫游 Authorization');
}

// ============================================================ 25. 群聊签到
async function test25(): Promise<void> {
	mock.onGet('/sign/preStuSign', () => ({ data: 'ok' }));
	await preSign2(makeAccount(), { activeId: '90001', chatId: '777', tuid: '9001' });
	const req = mock.last('/sign/preStuSign')!;
	acc.eq(req.query.activeId, '90001', '旧版 preSign activeId');
	acc.eq(req.query.code, '', '旧版 preSign code 空串');
	acc.eq(req.query.uid, '20002', '旧版 preSign uid=puid');
	acc.eq(req.query.courseId, '0', '旧版 preSign courseId=0');
	acc.eq(req.query.classId, '0', '旧版 preSign classId=0');
	acc.eq(req.query.general, '0', '旧版 preSign general=0');
	acc.eq(req.query.chatId, '777', '旧版 preSign chatId');
	acc.eq(req.query.appType, '0', '旧版 preSign appType=0');
	acc.eq(req.query.tid, 'null', '旧版 preSign tid=null');
	acc.eq(req.query.atype, 'null', '旧版 preSign atype=null');
	acc.eq(req.query.sys, '0', '旧版 preSign sys=0');

	acc.eq(atypeNameToSignType('手势签到'), 'gesture', 'atypeName 手势');
	acc.eq(atypeNameToSignType('位置签到'), 'location', 'atypeName 位置');
	acc.eq(atypeNameToSignType('密码签到'), 'code', 'atypeName 密码');
	acc.eq(atypeNameToSignType('拍照签到'), 'photo', 'atypeName 拍照');
	acc.eq(atypeNameToSignType('二维码签到'), 'qr', 'atypeName 二维码');

	// 无课程群聊走旧版提交
	reset();
	mock.onGet('/sign/stuSignajax', () => ({ data: 'success' }));
	const groupActivity = makeActivity({ courseId: '', classId: '', chatId: '777', atypeName: '手势签到', otherId: 3 });
	const result = await performSign(makeAccount(), groupActivity, { type: 'gesture', skipPreSign: true });
	acc.ok(result.ok, '群聊签到成功');
	const groupReq = mock.last('/sign/stuSignajax', 'GET')!;
	acc.eq(groupReq.query.activeId, '50001', '群聊旧版 activeId');
	acc.eq(groupReq.query.uid, '20002', '群聊旧版 uid=puid');
	acc.eq(groupReq.query.clientip, '', '群聊旧版 clientip');
}

// ============================================================ 26. 多账号/代签
async function test26(): Promise<void> {
	const order: number[] = [];
	const times: number[] = [];
	await runAccountsSerially(
		[1, 2, 3],
		async (item) => {
			order.push(item);
			times.push(Date.now());
			return item;
		},
		{ gapMs: 60 }
	);
	acc.eq(order.join(','), '1,2,3', '多账号严格按顺序执行');
	acc.ok(times[1] - times[0] >= 55, '账号之间有间隔');
	acc.ok(times[2] - times[1] >= 55, '账号之间有间隔');
	const aborted: number[] = [];
	await runAccountsSerially(
		[1, 2, 3],
		async (item) => {
			aborted.push(item);
			return item;
		},
		{ gapMs: 0, shouldAbort: (item) => item === 2 }
	);
	acc.eq(aborted.join(','), '1,2', '需要人工处理时中止后续账号');
	const a = makeAccount();
	const b = makeAccount({ deviceCode: randomizedDeviceCode(), uniqueId: generateUniqueId(), configuredFid: '200' });
	acc.ok(a.deviceCode !== b.deviceCode, '账号之间 deviceCode 独立');
	acc.ok(a.uniqueId !== b.uniqueId, '账号之间 uniqueId 独立');
	acc.ok(a.configuredFid !== b.configuredFid, '账号之间 fid 独立');
	const shared = sharedSignOptions({
		type: 'location',
		address: { lon: '1', lat: '2', address: 'x' },
		captchaValidate: 'v1',
		faceObjectId: 'face-1',
		facePath: '/tmp/face.jpg',
		name: '张三'
	});
	acc.eq(shared.captchaValidate, undefined, '代签剥离验证码 validate');
	acc.eq(shared.faceObjectId, undefined, '代签剥离人脸 objectId');
	acc.eq(shared.facePath, undefined, '代签剥离人脸照片');
	acc.eq(shared.name, undefined, '代签剥离账号姓名');
	acc.ok(!!shared.address, '代签保留活动级位置参数');
}

// ============================================================ 27. 签退
async function test27(): Promise<void> {
	const unpublished = await performSignOut(makeAccount(), makeActivity({ info: { signOutPublishTimeStamp: 0 } }));
	acc.ok(!unpublished.ok, '签退未发布时失败');
	acc.contains(unpublished.message, '尚未发布', '签退未发布有明确提示');
	acc.eq(mock.count('/pptSign/stuSignajax'), 0, '签退未发布不发请求');

	reset();
	signSuccess();
	const result = await performSignOut(
		makeAccount(),
		makeActivity({ info: { signOutId: 99999, signOutPublishTimeStamp: Date.now() } })
	);
	acc.ok(result.ok, '已发布签退成功');
	const req = mock.last('/pptSign/stuSignajax', 'POST')!;
	acc.eq(req.form.activeId, '99999', '签退使用 signOutId');
	acc.eq(mock.count('/newsign/preSign'), 0, '签退复用提交链路，不重复 preSign');
}

// ============================================================ 28. 并发与频率
async function test28(): Promise<void> {
	// 课程检测并发有上限
	reset();
	let active = 0;
	let maxActive = 0;
	mock.onGet('/v2/apis/active/student/activelist', async () => {
		active += 1;
		maxActive = Math.max(maxActive, active);
		await new Promise((resolve) => setTimeout(resolve, 5));
		active -= 1;
		return json({ data: { activeList: [], ext: {} } });
	});
	const courses = Array.from({ length: 12 }, (_, i) => ({ courseId: String(1000 + i), classId: String(2000 + i) }));
	const started = Date.now();
	const found = await traverseCourseActivity(makeAccount(), courses);
	const elapsed = Date.now() - started;
	acc.eq(found, null, '无活动时返回 null');
	acc.eq(mock.count('/v2/apis/active/student/activelist'), 12, '每个课程只检测一次');
	acc.ok(elapsed >= 50, '批次之间有随机抖动');
	acc.ok(maxActive <= 5, `课程检测并发不超过 5（实际 ${maxActive}）`);
	acc.ok(maxActive > 1, `课程检测确实并发执行（实际 ${maxActive}）`);

	// 重试有上限：一直返回同设备限制时只重试一次
	reset();
	mock.onPost('/pptSign/stuSignajax', () => ({ data: '同一设备不允许重复签到' }));
	await performSign(makeAccount(), makeActivity(), { type: 'general', skipPreSign: true });
	acc.ok(mock.count('/pptSign/stuSignajax') <= 2, '异常情况下重试有上限');
}

async function main(): Promise<void> {
	mock.install();
	console.log('开始签到能力验收（模拟用户使用 + 对照 faker 参数）\n');
	await run('1. 登录', test1);
	await run('2. uid 来源', test2);
	await run('3. 学校 fid', test3);
	await run('4. 设备码 deviceCode', test4);
	await run('5. User-Agent', test5);
	await run('6. Cookie', test6);
	await run('7. 课程列表', test7);
	await run('8. 活动发现', test8);
	await run('9. 活动 ext', test9);
	await run('10. 新版 preSign', test10);
	await run('11. preSign 时机', test11);
	await run('12. preSign 响应', test12);
	await run('13. analysis / analysis2', test13);
	await run('14. 普通/点击签到', test14);
	await run('15. 手势签到', test15);
	await run('16. 密码/签到码', test16);
	await run('17. 位置签到', test17);
	await run('18. 拍照签到', test18);
	await run('19. 二维码签到', test19);
	await run('20. 验证码', test20);
	await run('21. 人脸', test21);
	await run('22. 响应处理', test22);
	await run('23. 同设备重复签到', test23);
	await run('24. IM 实时监听', test24);
	await run('25. 群聊签到', test25);
	await run('26. 多账号/代签', test26);
	await run('27. 签退', test27);
	await run('28. 并发与频率', test28);
	const ok = acc.summary();
	process.exit(ok ? 0 : 1);
}

void main();
