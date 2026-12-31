import {
	isDfyLoginExpiredError,
	isDfyRateLimitedError
} from './app-api';
import {
	DFY_STATE_ERROR,
	DFY_STATE_LISTENING,
	DFY_STATE_LOGIN_EXPIRED,
	DFY_STATE_SIGNING,
	DFY_STATE_STOPPED,
	DFY_STATE_SUCCESS,
	DFY_STATE_WAITING,
	emptyDfyMonitorStatus,
	type DuifenyiMonitorStatus,
	type DuifenyiProfile,
	type DuifenyiSignResult,
	type DuifenyiSignStatus
} from './types';

const POLL_MIN_SECONDS = 3;
const POLL_MAX_SECONDS = 5;
const LOGIN_CHECK_EVERY = 15;
const SIGN_RETRY_COOLDOWN_MILLIS = 10_000;
const RATE_LIMIT_SILENCE_SECONDS = 15;
const RATE_LIMIT_SILENCE_MILLIS = RATE_LIMIT_SILENCE_SECONDS * 1000;
const RATE_LIMIT_DELAY_SECONDS = RATE_LIMIT_SILENCE_SECONDS;
const STALE_ACTIVITY_MINUTES = 30;

export interface DuifenyiMonitorHandlers {
	getProfile: () => Promise<DuifenyiProfile>;
	checkSignStatus: (courseId: string, classId: string) => Promise<DuifenyiSignStatus>;
	signWithCode: (code: string) => Promise<DuifenyiSignResult>;
	signWithQr: (token: string) => Promise<DuifenyiSignResult>;
	signWithLocation: (longitude: number, latitude: number) => Promise<DuifenyiSignResult>;
	onStatus?: (status: DuifenyiMonitorStatus) => void;
}

function errorMessage(error: unknown): string {
	if (error instanceof Error) return error.message || error.name;
	if (typeof error === 'string') return error;
	if (error && typeof (error as { message?: unknown }).message === 'string') {
		return (error as { message: string }).message;
	}
	return '';
}

function currentTimeText(): string {
	const now = new Date();
	const pad = (value: number) => (value < 10 ? `0${value}` : `${value}`);
	return `${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`;
}

function parseTime(value: string): Date | null {
	const text = String(value || '').trim();
	if (!text) return null;
	const normalized = text.replace('T', ' ');
	const patterns = [
		/^(\d{4})-(\d{1,2})-(\d{1,2}) (\d{1,2}):(\d{2}):(\d{2})$/,
		/^(\d{4})\/(\d{1,2})\/(\d{1,2}) (\d{1,2}):(\d{2}):(\d{2})$/,
		/^(\d{4})-(\d{1,2})-(\d{1,2}) (\d{1,2}):(\d{2})$/,
		/^(\d{4})\/(\d{1,2})\/(\d{1,2}) (\d{1,2}):(\d{2})$/
	];
	for (const pattern of patterns) {
		const match = normalized.match(pattern);
		if (!match) continue;
		const date = new Date(
			Number(match[1]),
			Number(match[2]) - 1,
			Number(match[3]),
			Number(match[4]),
			Number(match[5]),
			Number(match[6] || 0)
		);
		if (!Number.isNaN(date.getTime())) return date;
	}
	const dateMatch = normalized.match(/\/Date\((-?\d+)/);
	if (dateMatch) {
		const date = new Date(Number(dateMatch[1]));
		return Number.isNaN(date.getTime()) ? null : date;
	}
	const fallback = new Date(normalized.replace(/\//g, '-').replace(' ', 'T'));
	return Number.isNaN(fallback.getTime()) ? null : fallback;
}

function nextPollSeconds(): number {
	const min = POLL_MIN_SECONDS;
	const max = POLL_MAX_SECONDS;
	return Math.floor(Math.random() * (max - min + 1)) + min;
}

export class DuifenyiMonitor {
	private signed = new Set<string>();
	private firstSeenAt = new Map<string, number>();
	private lastAttemptId = '';
	private lastAttemptAt = 0;
	private rateLimitedUntil = 0;
	private consecutiveErrors = 0;
	private isSigning = false;
	private isRunning = false;
	private runToken = 0;
	private status: DuifenyiMonitorStatus = emptyDfyMonitorStatus();
	private sleepers = new Map<() => void, ReturnType<typeof setTimeout>>();

	constructor(private handlers: DuifenyiMonitorHandlers) {}

	start(courseId: string, classId: string, delaySeconds: number): void {
		this.stopInternal(false);
		this.signed.clear();
		this.firstSeenAt.clear();
		this.lastAttemptId = '';
		this.lastAttemptAt = 0;
		this.rateLimitedUntil = 0;
		this.consecutiveErrors = 0;
		this.isSigning = false;
		this.isRunning = true;
		this.status = {
			...emptyDfyMonitorStatus(),
			isListening: true,
			state: DFY_STATE_LISTENING,
			message: '正在监听签到',
			countdown: POLL_MIN_SECONDS
		};
		this.emit();
		const delay = Math.max(0, Math.min(120, Math.trunc(Number(delaySeconds) || 0)));
		const token = ++this.runToken;
		void this.runLoop(courseId, classId, delay, token);
	}

	stop(): void {
		this.stopInternal(true);
	}

	close(): void {
		this.stopInternal(false);
	}

	getStatus(): DuifenyiMonitorStatus {
		return { ...this.status };
	}

	private isActive(token: number): boolean {
		return this.isRunning && this.runToken === token;
	}

	private async runLoop(
		courseId: string,
		classId: string,
		delaySeconds: number,
		token: number
	): Promise<void> {
		while (this.isActive(token)) {
			const waitSeconds = await this.poll(courseId, classId, delaySeconds, token);
			if (!this.isActive(token)) break;
			let remaining = waitSeconds;
			while (remaining > 0 && this.isActive(token)) {
				this.status = { ...this.status, countdown: remaining };
				this.emit();
				await this.sleep(1000);
				if (!this.isActive(token)) return;
				remaining--;
			}
			if (this.isActive(token)) {
				this.status = { ...this.status, countdown: 0 };
				this.emit();
			}
		}
	}

	private async poll(
		courseId: string,
		classId: string,
		delaySeconds: number,
		token: number
	): Promise<number> {
		const now = Date.now();
		if (now < this.rateLimitedUntil) {
			const remaining = Math.max(1, Math.floor((this.rateLimitedUntil - now) / 1000));
			this.status = {
				...this.status,
				state: DFY_STATE_LISTENING,
				message: `请求过于频繁，静默 ${remaining} 秒`,
				remainingSeconds: 0
			};
			this.emit();
			return Math.min(remaining, POLL_MAX_SECONDS);
		}
		this.status = {
			...this.status,
			state: DFY_STATE_LISTENING,
			message: '正在检查签到',
			pollCount: this.status.pollCount + 1,
			lastCheckAt: currentTimeText(),
			countdown: 0
		};
		this.emit();
		if (this.status.pollCount === 1 || this.status.pollCount % LOGIN_CHECK_EVERY === 0) {
			const isLoginValid = await this.checkLogin(token);
			if (!this.isActive(token)) return POLL_MAX_SECONDS;
			if (!isLoginValid) return POLL_MAX_SECONDS;
		}
		let signStatus: DuifenyiSignStatus;
		try {
			signStatus = await this.handlers.checkSignStatus(courseId, classId);
		} catch (error) {
			if (!this.isActive(token)) return POLL_MAX_SECONDS;
			if (isDfyLoginExpiredError(error)) {
				this.stopWithLoginExpired();
				return POLL_MAX_SECONDS;
			}
			if (isDfyRateLimitedError(error)) {
				this.rateLimitedUntil = Date.now() + RATE_LIMIT_SILENCE_MILLIS;
				this.status = {
					...this.status,
					state: DFY_STATE_LISTENING,
					message: `请求过于频繁，静默 ${RATE_LIMIT_SILENCE_SECONDS} 秒`,
					remainingSeconds: 0
				};
				this.emit();
				return RATE_LIMIT_DELAY_SECONDS;
			}
			this.consecutiveErrors++;
			const message = errorMessage(error);
			const isNoActivity = message.includes('没有签到活动');
			this.status = {
				...this.status,
				state: isNoActivity ? DFY_STATE_LISTENING : DFY_STATE_ERROR,
				message: isNoActivity
					? '正在监听…（当前没有签到活动）'
					: `轮询失败：${message}`,
				remainingSeconds: 0
			};
			this.emit();
			if (isNoActivity) {
				this.consecutiveErrors = 0;
				return nextPollSeconds();
			}
			return this.backoffSeconds();
		}
		if (!this.isActive(token)) return POLL_MAX_SECONDS;
		this.consecutiveErrors = 0;
		this.status = { ...this.status, remainingSeconds: signStatus.remainingSeconds };
		if (!signStatus.isActive) {
			this.firstSeenAt.clear();
			this.status = {
				...this.status,
				state: DFY_STATE_LISTENING,
				message: '正在监听…（当前没有签到活动）',
				remainingSeconds: 0
			};
			this.emit();
			return nextPollSeconds();
		}
		const activityId = signStatus.activityId || signStatus.checkId;
		if (!activityId) {
			this.status = {
				...this.status,
				state: DFY_STATE_LISTENING,
				message: '正在监听…（签到数据不完整）'
			};
			this.emit();
			return nextPollSeconds();
		}
		if (this.signed.has(activityId)) {
			this.status = {
				...this.status,
				state: DFY_STATE_SUCCESS,
				message: '本次签到已完成，继续监听下一次'
			};
			this.emit();
			return nextPollSeconds();
		}
		if (signStatus.isAttended) {
			this.signed.add(activityId);
			this.status = {
				...this.status,
				state: DFY_STATE_SUCCESS,
				message: '该签到已完成，继续监听下一次'
			};
			this.emit();
			return nextPollSeconds();
		}
		if (signStatus.classId && !signStatus.classId.includes(classId)) {
			this.status = {
				...this.status,
				state: DFY_STATE_LISTENING,
				message: '检测到非本班签到，已忽略'
			};
			this.emit();
			return nextPollSeconds();
		}
		const createAt = parseTime(signStatus.createAt);
		if (createAt && Math.floor((Date.now() - createAt.getTime()) / 60000) > STALE_ACTIVITY_MINUTES) {
			this.signed.add(activityId);
			this.status = {
				...this.status,
				state: DFY_STATE_LISTENING,
				message: '签到活动已过期，已忽略'
			};
			this.emit();
			return nextPollSeconds();
		}
		const firstSeen = this.firstSeenAt.get(activityId) ?? Date.now();
		if (!this.firstSeenAt.has(activityId)) this.firstSeenAt.set(activityId, firstSeen);
		const elapsedSeconds = Math.floor((Date.now() - firstSeen) / 1000);
		if (elapsedSeconds < delaySeconds) {
			const remainingDelay = delaySeconds - elapsedSeconds;
			this.status = {
				...this.status,
				state: DFY_STATE_WAITING,
				message: `检测到${signStatus.typeText}，${remainingDelay} 秒后自动签到`
			};
			this.emit();
			return nextPollSeconds();
		}
		const nowMillis = Date.now();
		if (
			this.lastAttemptId === activityId &&
			nowMillis - this.lastAttemptAt < SIGN_RETRY_COOLDOWN_MILLIS
		) {
			this.status = {
				...this.status,
				state: DFY_STATE_LISTENING,
				message: '签到未成功，稍后将重试'
			};
			this.emit();
			return nextPollSeconds();
		}
		const type = String(signStatus.checkType || '').trim();
		if (type === '1' || type === '4') {
			if (!signStatus.checkCode) {
				this.status = {
					...this.status,
					state: DFY_STATE_LISTENING,
					message: '签到数据不完整（缺少签到码），等待下一轮'
				};
				this.emit();
				return nextPollSeconds();
			}
		} else if (type === '2') {
			if (!signStatus.qrToken && !signStatus.qrState) {
				this.status = {
					...this.status,
					state: DFY_STATE_LISTENING,
					message: '签到数据不完整（缺少二维码参数），等待下一轮'
				};
				this.emit();
				return nextPollSeconds();
			}
		} else if (type === '3') {
			if (signStatus.longitude === undefined || signStatus.latitude === undefined) {
				this.status = {
					...this.status,
					state: DFY_STATE_ERROR,
					message: '定位签到缺少教室坐标'
				};
				this.emit();
				return nextPollSeconds();
			}
		} else {
			this.status = {
				...this.status,
				state: DFY_STATE_LISTENING,
				message: `未知签到类型：${type}，继续监听`
			};
			this.emit();
			return nextPollSeconds();
		}
		if (this.isSigning) return nextPollSeconds();
		this.lastAttemptId = activityId;
		this.lastAttemptAt = nowMillis;
		this.isSigning = true;
		this.status = {
			...this.status,
			state: DFY_STATE_SIGNING,
			message: `开始签到（${signStatus.typeText}，剩余 ${signStatus.remainingSeconds} 秒）`
		};
		this.emit();
		let value: DuifenyiSignResult;
		try {
			value = await this.performSign(signStatus);
		} catch (error) {
			this.isSigning = false;
			if (!this.isActive(token)) return POLL_MAX_SECONDS;
			if (isDfyLoginExpiredError(error)) {
				this.stopWithLoginExpired();
				return POLL_MAX_SECONDS;
			}
			if (isDfyRateLimitedError(error)) {
				this.rateLimitedUntil = Date.now() + RATE_LIMIT_SILENCE_MILLIS;
				this.status = {
					...this.status,
					state: DFY_STATE_LISTENING,
					message: `请求过于频繁，静默 ${RATE_LIMIT_SILENCE_SECONDS} 秒`,
					lastMessage: errorMessage(error)
				};
				this.emit();
				return RATE_LIMIT_DELAY_SECONDS;
			}
			const message = errorMessage(error) || '签到失败';
			this.status = {
				...this.status,
				state: DFY_STATE_ERROR,
				message: `签到请求失败：${message}`,
				lastMessage: message
			};
			this.emit();
			return nextPollSeconds();
		}
		this.isSigning = false;
		if (!this.isActive(token)) return POLL_MAX_SECONDS;
		if (value.isSuccess) {
			this.signed.add(activityId);
			this.firstSeenAt.delete(activityId);
			this.status = {
				...this.status,
				state: DFY_STATE_SUCCESS,
				signCount: this.status.signCount + 1,
				message: `签到成功：${value.message}`,
				lastMessage: value.message
			};
		} else {
			this.status = {
				...this.status,
				state: DFY_STATE_LISTENING,
				message: `签到未成功：${value.message}`,
				lastMessage: value.message
			};
		}
		this.emit();
		return nextPollSeconds();
	}

	private async checkLogin(token: number): Promise<boolean> {
		try {
			await this.handlers.getProfile();
			return true;
		} catch (error) {
			if (!this.isActive(token)) return false;
			if (isDfyLoginExpiredError(error)) {
				this.stopWithLoginExpired();
				return false;
			}
			this.status = {
				...this.status,
				state: DFY_STATE_ERROR,
				message: `登录状态检查失败：${errorMessage(error) || '未知错误'}`
			};
			this.emit();
			return true;
		}
	}

	private async performSign(signStatus: DuifenyiSignStatus): Promise<DuifenyiSignResult> {
		const type = String(signStatus.checkType || '').trim();
		if (type === '1' || type === '4') {
			return this.handlers.signWithCode(signStatus.checkCode);
		}
		if (type === '2') {
			return this.handlers.signWithQr(signStatus.qrToken || signStatus.qrState);
		}
		if (type === '3') {
			if (signStatus.longitude === undefined || signStatus.latitude === undefined) {
				return { isSuccess: false, message: '定位签到缺少教室坐标' };
			}
			return this.handlers.signWithLocation(signStatus.longitude, signStatus.latitude);
		}
		return { isSuccess: false, message: `未知签到类型：${signStatus.checkType}` };
	}

	private backoffSeconds(): number {
		const seconds = Math.min(POLL_MIN_SECONDS + this.consecutiveErrors * 3, POLL_MAX_SECONDS);
		return Math.max(seconds, POLL_MIN_SECONDS);
	}

	private stopInternal(isNotify: boolean): void {
		this.isRunning = false;
		this.runToken++;
		this.isSigning = false;
		this.rateLimitedUntil = 0;
		this.consecutiveErrors = 0;
		this.wakeSleepers();
		if (isNotify) {
			this.status = {
				...this.status,
				isListening: false,
				state: DFY_STATE_STOPPED,
				message: '监听已停止',
				countdown: 0,
				remainingSeconds: 0
			};
			this.emit();
		}
	}

	private stopWithLoginExpired(): void {
		this.isRunning = false;
		this.runToken++;
		this.isSigning = false;
		this.wakeSleepers();
		this.status = {
			...this.status,
			isListening: false,
			state: DFY_STATE_LOGIN_EXPIRED,
			message: '对分易登录已失效，请重新登录',
			countdown: 0,
			remainingSeconds: 0
		};
		this.emit();
	}

	private sleep(ms: number): Promise<void> {
		return new Promise((resolve) => {
			const timer = setTimeout(() => {
				this.sleepers.delete(resolve);
				resolve();
			}, ms);
			this.sleepers.set(resolve, timer);
		});
	}

	private wakeSleepers(): void {
		const pending = Array.from(this.sleepers.entries());
		this.sleepers.clear();
		for (const [resolve, timer] of pending) {
			clearTimeout(timer);
			resolve();
		}
	}

	private emit(): void {
		this.handlers.onStatus?.({ ...this.status });
	}
}
