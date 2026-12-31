import { BrowserWindow, app, ipcMain } from 'electron';
import path from 'path';
import { runtimes, type MonitorRuntime } from './runtime';
import {
	addLog,
	checkAccount,
	findSignRecord,
	formatSignTime,
	getAccount,
	signActivity,
	syncSpoofSetting
} from './manager';
import { getPPTActiveInfo, getSignTypeName, speculateType } from './core/activity';
import {
	atypeNameToSignType,
	getEasemobConfig,
	getEasemobGroups,
	getRoamingSignActivities,
	getIMParams
} from './core/user';
import { sleep } from './core/http';
import type { SigninActivity, SigninType } from './core/types';

const imWindows = new Map<string, BrowserWindow>();

/** 群聊消息 -> 活动 */
interface IMGroupActivity {
	activeId: string;
	courseId: string;
	classId: string;
	chatId: string;
	atypeName?: string;
	isLegacy: boolean;
	messageTime?: number;
}

/** 20 分钟内的消息才处理 */
const IM_ACTIVITY_TTL = 20 * 60 * 1000;

/**
 * IM 事件统一入口（只注册一次）
 */
ipcMain.on('signin-im:event', (event, payload: { accountId: string; type: string; data?: any }) => {
	if (!payload || !payload.accountId) return;
	const runtime = runtimes.get(payload.accountId);
	if (!runtime || !runtime.monitoring) return;

	// 只接受来自本账号 IM 窗口的消息，避免被其它渲染进程伪造
	const win = imWindows.get(payload.accountId);
	if (!win || event.sender !== win.webContents) return;

	if (payload.type === 'opened') {
		runtime.imStatus = 'opened';
		addLog(payload.accountId, 'info', 'IM 实时监听已连接');
		// 重连后先补一次漫游消息，避免断线期间漏签到
		void catchUpImHistory(payload.accountId, runtime);
		return;
	}
	if (payload.type === 'closed' || payload.type === 'error') {
		runtime.imStatus = 'failed';
		addLog(
			payload.accountId,
			'warn',
			`IM 实时监听已断开${payload.data && payload.data.message ? `：${payload.data.message}` : ''}，将继续轮询`
		);
		if (win && !win.isDestroyed()) win.destroy();
		imWindows.delete(payload.accountId);
		return;
	}
	if (payload.type === 'message') {
		void handleImMessage(payload.accountId, runtime, payload.data);
	}
});

/** 从群聊消息中提取签到活动 */
function parseImSignActivity(message: any): IMGroupActivity | null {
	if (!message) return null;
	let attachment = message.ext?.attachment ?? message.attachment;
	if (!attachment) return null;
	if (typeof attachment === 'string') {
		try {
			attachment = JSON.parse(attachment);
		} catch {
			return null;
		}
	}
	if (Number(attachment.attachmentType) !== 15) return null;
	const signInfo = attachment.att_chat_course;
	if (!signInfo || !signInfo.aid) return null;
	const atype = Number(signInfo.atype);
	if (atype !== 2 && atype !== 74) return null;
	const courseInfo = signInfo.courseInfo || null;
	const to = String(message.to || '');
	return {
		activeId: String(signInfo.aid),
		courseId: String(courseInfo?.courseid || ''),
		classId: String(courseInfo?.classid || ''),
		chatId: to.split('@')[0],
		atypeName: signInfo.atypeName ? String(signInfo.atypeName) : undefined,
		isLegacy: !courseInfo,
		messageTime: Number(message.timestamp || Date.now())
	};
}

/** 把群聊消息活动转成签到活动模型 */
async function buildImActivity(
	accountId: string,
	parsed: IMGroupActivity
): Promise<{ activity: SigninActivity; type?: SigninType }> {
	const account = getAccount(accountId);
	if (!account) throw new Error('账号不存在');
	let info: any = null;
	if (parsed.courseId) {
		info = await getPPTActiveInfo(account.cookies, parsed.activeId);
	}
	const guessedType = parsed.atypeName ? atypeNameToSignType(parsed.atypeName) : undefined;
	const otherMap: Record<string, number> = { general: 0, photo: 0, location: 4, qr: 2, gesture: 3, code: 5 };
	const type = guessedType || (info ? undefined : 'general');
	return {
		type,
		activity: {
			activeId: parsed.activeId,
			name: info ? getSignTypeName(info) : parsed.atypeName || '群聊签到',
			courseId: parsed.courseId,
			classId: parsed.classId,
			chatId: parsed.chatId,
			atypeName: parsed.atypeName,
			otherId: info ? Number(info.otherId) : otherMap[type || 'general'] ?? 0,
			ifphoto: info ? Number(info.ifphoto) || 0 : type === 'photo' ? 1 : 0,
			info: info || undefined
		}
	};
}

async function handleImMessage(accountId: string, runtime: MonitorRuntime, message: any): Promise<void> {
	const parsed = parseImSignActivity(message);
	if (!parsed) return;
	if (parsed.messageTime && Date.now() - parsed.messageTime > IM_ACTIVITY_TTL) return;
	// 同一活动只处理一次（add 是同步的，不存在并发重复）
	if (runtime.signedActivities.has(parsed.activeId)) return;

	const account = getAccount(accountId);
	if (!account) return;

	const record = findSignRecord(accountId, parsed.activeId);
	if (record) {
		if (!runtime.reportedActivities.has(parsed.activeId)) {
			runtime.reportedActivities.add(parsed.activeId);
			addLog(accountId, 'info', `IM 检测到签到消息，该活动已签到（${formatSignTime(record.time)}），跳过重复签到`);
		}
		return;
	}

	if (!account.config.autoSign) {
		if (!runtime.reportedActivities.has(parsed.activeId)) {
			runtime.reportedActivities.add(parsed.activeId);
			addLog(accountId, 'info', `IM 检测到签到消息，但自动签到已关闭，请手动签到（${parsed.activeId}）`);
		}
		return;
	}

	const delayMs = Math.max(0, Number(account.config.delay) || 0) * 1000;
	runtime.signedActivities.add(parsed.activeId);
	addLog(accountId, 'info', `IM 检测到签到消息：${parsed.activeId}`);
	if (delayMs > 0) await sleep(delayMs);
	if (!runtime.monitoring) return;

	try {
		const { activity, type } = await buildImActivity(accountId, parsed);
		const result = await signActivity(accountId, activity, { type: type || 'auto', auto: true });
		if (result.needCaptcha) addLog(accountId, 'info', 'IM 签到需要验证码，请在签到助手中完成滑块');
		if (result.needFace) addLog(accountId, 'info', 'IM 签到需要人脸校验，请在签到助手中选择照片');
	} catch (e: any) {
		addLog(accountId, 'error', `IM 自动签到异常：${(e && e.message) || e}`);
	}
}

/**
 * 断线/启动后补拉漫游消息
 *
 * IM 失败不影响轮询；群组/漫游都走 EaseMob 正式链路。
 */
async function catchUpImHistory(accountId: string, runtime: MonitorRuntime): Promise<void> {
	const account = getAccount(accountId);
	if (!account) return;
	try {
		const config = await getEasemobConfig(account.cookies);
		const groups = await getEasemobGroups(config);
		runtime.imGroups = groups.map((group) => group.id);
		for (const group of groups) {
			if (!runtime.monitoring) return;
			const activities = await getRoamingSignActivities(config, group.id);
			for (const item of activities) {
				if (item.messageTime && Date.now() - item.messageTime > IM_ACTIVITY_TTL) continue;
				await handleImMessage(accountId, runtime, {
					to: `${item.chatId || group.id}@conference.easemob.com`,
					timestamp: item.messageTime,
					ext: {
						attachment: JSON.stringify({
							attachmentType: 15,
							att_chat_course: {
								aid: item.activeId,
								atype: 2,
								atypeName: item.atypeName,
								title: item.title,
								subTitle: item.startTimeTitle,
								courseInfo: item.courseId
									? { classid: item.classId, courseid: item.courseId, coursename: item.courseName }
									: undefined
							}
						})
					}
				});
			}
		}
		addLog(accountId, 'info', `IM 漫游消息已补拉（${groups.length} 个群组）`);
	} catch (e: any) {
		addLog(accountId, 'warn', `IM 漫游消息补拉失败：${(e && e.message) || e}，仅使用实时消息与轮询`);
	}
}

/** 启动隐藏窗口承载 IM SDK（比在主进程里塞 jsdom 更稳定） */
async function startImWindow(accountId: string, runtime: MonitorRuntime): Promise<void> {
	const account = getAccount(accountId);
	if (!account) {
		runtime.imStatus = 'failed';
		return;
	}

	runtime.imStatus = 'connecting';
	syncSpoofSetting();
	const params = await getIMParams(account.cookies);
	if (typeof params === 'string') {
		runtime.imStatus = 'failed';
		addLog(accountId, 'warn', 'IM 参数获取失败（登录状态可能已失效），仅使用轮询监听');
		return;
	}

	runtime.imName = params.myName;
	runtime.imTuid = params.myTuid;

	const win = new BrowserWindow({
		show: false,
		width: 200,
		height: 150,
		webPreferences: {
			nodeIntegration: true,
			contextIsolation: false,
			sandbox: false
		}
	});
	win.on('closed', () => {
		imWindows.delete(accountId);
		if (runtime.imStatus === 'opened') runtime.imStatus = 'off';
	});

	imWindows.set(accountId, win);

	const htmlPath = app.isPackaged
		? path.join(process.resourcesPath, 'signin', 'im.html')
		: path.join(app.getAppPath(), 'resources', 'signin', 'im.html');
	try {
		await win.loadFile(htmlPath);
	} catch (e) {
		if (!win.isDestroyed()) win.destroy();
		imWindows.delete(accountId);
		throw e;
	}
	if (win.isDestroyed()) return;

	win.webContents.send('signin-im:start', {
		accountId,
		user: params.myTuid,
		token: params.myToken,
		name: params.myName,
		appKey: 'cx-dev#cxstudy'
	});

	// 启动时先补一次漫游，覆盖上次退出后到现在的签到消息
	void catchUpImHistory(accountId, runtime);
}

/**
 * 开始监听
 *
 * 轮询为主链路，IM 为兜底实时链路；IM 失败不影响轮询。
 */
export function startMonitor(accountId: string): { ok: boolean; message: string } {
	const account = getAccount(accountId);
	if (!account) return { ok: false, message: '账号不存在' };

	const existing = runtimes.get(accountId);
	if (existing && existing.monitoring) return { ok: true, message: '监听已在运行' };

	const runtime: MonitorRuntime = {
		accountId,
		monitoring: true,
		checking: false,
		imStatus: 'off',
		signedActivities: new Set<string>(),
		reportedActivities: new Set<string>(),
		startedAt: Date.now()
	};
	runtimes.set(accountId, runtime);

	addLog(
		accountId,
		'info',
		`开始监听：每 ${account.config.interval} 秒检测一次，时长 ${
			account.config.duration > 0 ? `${account.config.duration} 分钟` : '不限'
		}`
	);

	if (account.config.im) {
		void (async () => {
			try {
				await checkAccount(accountId);
			} catch {
				/* 异常由轮询链路记录，这里只关心凭证是否已刷新 */
			}
			if (!runtime.monitoring) return;
			try {
				await startImWindow(accountId, runtime);
			} catch (e: any) {
				runtime.imStatus = 'failed';
				addLog(accountId, 'warn', `IM 监听启动失败：${(e && e.message) || e}，仅使用轮询`);
			}
		})();
	}

	void pollLoop(runtime);
	return { ok: true, message: '已开始监听' };
}

async function pollLoop(runtime: MonitorRuntime): Promise<void> {
	const accountId = runtime.accountId;

	while (runtime.monitoring) {
		const account = getAccount(accountId);
		if (!account) {
			stopMonitor(accountId, '账号已删除');
			return;
		}

		const config = account.config;
		if (config.duration > 0 && Date.now() - runtime.startedAt >= config.duration * 60 * 1000) {
			stopMonitor(accountId, `监听时长（${config.duration} 分钟）已到`);
			return;
		}

		try {
			const result = await checkAccount(accountId);
			if (!runtime.monitoring) return;

			if (result.code === 'activity') {
				const activeId = result.activity.activeId;
				const activityName = result.activity.name || activeId;
				runtime.lastCode = 'activity';
				if (result.activity.signed) {
					if (!runtime.reportedActivities.has(activeId)) {
						runtime.reportedActivities.add(activeId);
						const signTime = result.activity.signedTime ? `（${formatSignTime(result.activity.signedTime)}）` : '';
						addLog(accountId, 'info', `签到活动「${activityName}」已签到${signTime}，跳过重复签到`);
					}
				} else if (!config.autoSign) {
					if (!runtime.reportedActivities.has(activeId)) {
						runtime.reportedActivities.add(activeId);
						addLog(accountId, 'info', `检测到签到活动「${activityName}」，自动签到已关闭，请手动签到`);
					}
				} else if (!runtime.signedActivities.has(activeId)) {
					runtime.signedActivities.add(activeId);
					if (config.delay > 0) await sleep(config.delay * 1000);
					if (!runtime.monitoring) return;
					await signActivity(accountId, result.activity, { type: 'auto', auto: true });
				}
			} else if (result.code !== runtime.lastCode) {
				runtime.lastCode = result.code;
				if (result.code === 'too-frequent') {
					addLog(accountId, 'warn', result.message);
				} else if (result.code === 'auth-failed') {
					addLog(accountId, 'error', result.message);
					stopMonitor(accountId, '登录状态失效，监听已停止');
					return;
				} else if (result.code === 'no-course') {
					addLog(accountId, 'warn', result.message);
				} else if (result.code === 'error') {
					addLog(accountId, 'error', result.message);
				}
			}
		} catch (e: any) {
			addLog(accountId, 'error', `监听异常：${(e && e.message) || e}`);
		}

		if (!runtime.monitoring) return;
		const nextAccount = getAccount(accountId);
		const interval = nextAccount?.config.interval || 30;
		// 轮询间隔加入小幅随机抖动，避免整点、固定秒数请求
		await sleep(interval * 1000 + Math.floor(Math.random() * 3000));
	}
}

/** 停止监听 */
export function stopMonitor(accountId: string, reason?: string): boolean {
	const runtime = runtimes.get(accountId);
	if (!runtime) return false;

	runtime.monitoring = false;
	if (runtime.timer) {
		clearTimeout(runtime.timer);
		runtime.timer = undefined;
	}

	const win = imWindows.get(accountId);
	if (win && !win.isDestroyed()) win.destroy();
	imWindows.delete(accountId);
	runtimes.delete(accountId);

	addLog(accountId, 'info', `停止监听${reason ? `：${reason}` : ''}`);
	return true;
}

export function isMonitoring(accountId: string): boolean {
	return !!runtimes.get(accountId)?.monitoring;
}

/** 应用退出时清理所有监听与隐藏窗口 */
app.on('will-quit', () => {
	for (const accountId of Array.from(runtimes.keys())) {
		stopMonitor(accountId, '应用退出');
	}
});
