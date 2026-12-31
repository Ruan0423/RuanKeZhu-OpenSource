import { getActiveSigns, isWzjsignLoginExpiredError, signIn } from './api';
import { WzjsignQrSubscriber } from './qr';
import {
	WZJ_STATE_ERROR,
	WZJ_STATE_LISTENING,
	WZJ_STATE_LOGIN_EXPIRED,
	WZJ_STATE_QR,
	WZJ_STATE_SIGNING,
	WZJ_STATE_STOPPED,
	WZJ_STATE_SUCCESS,
	type WzjsignActiveSign,
	type WzjsignMonitorStatus,
	type WzjsignSignResult
} from './types';

export {
	WZJ_STATE_ERROR,
	WZJ_STATE_LISTENING,
	WZJ_STATE_LOGIN_EXPIRED,
	WZJ_STATE_QR,
	WZJ_STATE_SIGNING,
	WZJ_STATE_STOPPED,
	WZJ_STATE_SUCCESS
} from './types';

const POLL_SECONDS = 10;
const SIGN_DELAY_SECONDS = 10;
const RETRY_COOLDOWN_MILLIS = 30_000;
const QR_RESUBSCRIBE_DELAY_MILLIS = 3_000;
const QR_MISSING_POLL_LIMIT = 2;

export interface WzjsignMonitorHandlers {
	onStatus?: (status: WzjsignMonitorStatus) => void;
	onQr?: (sign: WzjsignActiveSign, url: string) => void;
	onQrError?: (sign: WzjsignActiveSign, err: Error) => void;
	onQrEnded?: (sign: WzjsignActiveSign) => void;
	onSignResult?: (sign: WzjsignActiveSign, result: WzjsignSignResult) => void;
	onSignDetected?: (sign: WzjsignActiveSign) => void;
	onQrDetected?: (sign: WzjsignActiveSign) => void;
}

interface MonitorTimer {
	timer: ReturnType<typeof setTimeout> | null;
	resolve: () => void;
}

function createStoppedStatus(): WzjsignMonitorStatus {
	return {
		isListening: false,
		state: WZJ_STATE_STOPPED,
		message: '',
		lastMessage: '',
		pollCount: 0,
		countdown: 0,
		signCount: 0,
		lastCheckAt: '',
		latitude: 0,
		longitude: 0
	};
}

function displayCourseName(sign: WzjsignActiveSign): string {
	const courseName = String(sign.courseName ?? '').trim();
	if (courseName) return courseName;
	const name = String(sign.name ?? '').trim();
	if (name) return name;
	return '未命名课程';
}

function isValidCoordinate(latitude: number, longitude: number): boolean {
	return (
		!Number.isNaN(latitude) &&
		!Number.isNaN(longitude) &&
		latitude >= -90 &&
		latitude <= 90 &&
		longitude >= -180 &&
		longitude <= 180 &&
		!(latitude === 0 && longitude === 0)
	);
}

function signKey(sign: WzjsignActiveSign): string {
	return `${sign.courseId}:${sign.signId}`;
}

function errorMessage(error: unknown): string {
	if (error instanceof Error) return error.message || error.name;
	if (typeof error === 'string') return error;
	if (error && typeof (error as { message?: unknown }).message === 'string') {
		return (error as { message: string }).message;
	}
	return '';
}

export class WzjsignMonitor {
	private seen = new Set<string>();
	private detected = new Set<string>();
	private attemptAt = new Map<string, number>();
	private qrSubscriber: WzjsignQrSubscriber | null = null;
	private qrSignKey: string | null = null;
	private qrSign: WzjsignActiveSign | null = null;
	private qrRetryId = 0;
	private qrMissingPollCount = 0;
	private status: WzjsignMonitorStatus = createStoppedStatus();
	private isRunning = false;
	private runId = 0;
	private timers = new Set<MonitorTimer>();

	constructor(private handlers: WzjsignMonitorHandlers = {}) {}

	start(openid: string, latitude: number, longitude: number): void {
		this.stopInternal(false);
		this.isRunning = true;
		this.seen.clear();
		this.detected.clear();
		this.attemptAt.clear();
		this.qrSignKey = null;
		this.qrSign = null;
		this.qrMissingPollCount = 0;
		this.status = {
			isListening: true,
			state: WZJ_STATE_LISTENING,
			message: '正在监听签到',
			lastMessage: '',
			pollCount: 0,
			countdown: POLL_SECONDS,
			signCount: 0,
			lastCheckAt: '',
			latitude,
			longitude
		};
		this.emit();
		const token = ++this.runId;
		void this.runLoop(openid, latitude, longitude, token);
	}

	stop(): void {
		this.stopInternal(true);
	}

	close(): void {
		this.stopInternal(false);
	}

	getStatus(): WzjsignMonitorStatus {
		return { ...this.status };
	}

	private async runLoop(openid: string, latitude: number, longitude: number, token: number): Promise<void> {
		while (this.isActive(token)) {
			await this.poll(openid, latitude, longitude, token);
			let remaining = POLL_SECONDS;
			while (remaining > 0 && this.isActive(token)) {
				this.status = { ...this.status, countdown: remaining };
				this.emit();
				await this.sleep(1000);
				remaining--;
			}
		}
	}

	private async poll(openid: string, latitude: number, longitude: number, token: number): Promise<void> {
		this.status = { ...this.status, state: WZJ_STATE_LISTENING, message: '正在检查签到', countdown: 0 };
		this.emit();
		let signs: WzjsignActiveSign[];
		try {
			signs = await getActiveSigns(openid);
		} catch (error) {
			if (!this.isActive(token)) return;
			if (isWzjsignLoginExpiredError(error)) {
				this.stopWithLoginExpired();
				return;
			}
			this.status = {
				...this.status,
				state: WZJ_STATE_ERROR,
				message: errorMessage(error) || '检查签到失败',
				pollCount: this.status.pollCount + 1,
				lastCheckAt: this.currentTimeText()
			};
			this.emit();
			return;
		}
		if (!this.isActive(token)) return;
		this.status = {
			...this.status,
			pollCount: this.status.pollCount + 1,
			lastCheckAt: this.currentTimeText()
		};
		this.emit();

		const activeKeys = new Set(signs.map((sign) => signKey(sign)));
		const currentQrKey = this.qrSignKey;
		if (currentQrKey !== null) {
			if (activeKeys.has(currentQrKey)) {
				this.qrMissingPollCount = 0;
			} else {
				this.qrMissingPollCount++;
				if (this.qrMissingPollCount >= QR_MISSING_POLL_LIMIT) {
					const endedSign = this.qrSign;
					this.seen.add(currentQrKey);
					this.closeQrSubscriber();
					this.status = { ...this.status, state: WZJ_STATE_LISTENING, message: '二维码签到已结束' };
					this.emit();
					if (endedSign) this.handlers.onQrEnded?.(endedSign);
				}
			}
		}

		let isGpsSkipped = false;
		for (const sign of signs) {
			if (!this.isActive(token)) return;
			const key = signKey(sign);
			if (this.seen.has(key)) continue;
			if (sign.isQrSign) {
				if (this.qrSignKey === key && this.qrSubscriber) continue;
				this.subscribeQr(sign, key, token);
				continue;
			}
			const now = Date.now();
			if (now - (this.attemptAt.get(key) ?? 0) < RETRY_COOLDOWN_MILLIS) continue;
			if (!this.detected.has(key)) {
				this.detected.add(key);
				this.handlers.onSignDetected?.(sign);
			}
			const courseName = displayCourseName(sign);
			if (sign.isGpsSign && !isValidCoordinate(latitude, longitude)) {
				this.attemptAt.set(key, now);
				isGpsSkipped = true;
				this.status = {
					...this.status,
					state: WZJ_STATE_ERROR,
					message: `GPS签到需要有效坐标，已跳过：${courseName}`,
					countdown: 0
				};
				this.emit();
				continue;
			}
			this.attemptAt.set(key, now);
			const isReady = await this.waitBeforeSign(courseName, token);
			if (!isReady) return;
			this.status = {
				...this.status,
				state: WZJ_STATE_SIGNING,
				message: `正在签到：${courseName}`,
				countdown: 0
			};
			this.emit();
			let result: WzjsignSignResult;
			try {
				result = await signIn(openid, sign.courseId, sign.signId, latitude, longitude);
			} catch (error) {
				if (!this.isActive(token)) return;
				if (isWzjsignLoginExpiredError(error)) {
					this.stopWithLoginExpired();
					return;
				}
				const failureMessage = errorMessage(error) || '签到失败';
				this.status = {
					...this.status,
					state: WZJ_STATE_ERROR,
					message: failureMessage,
					lastMessage: failureMessage
				};
				this.emit();
				this.handlers.onSignResult?.(sign, { isSuccess: false, signRank: 0, message: failureMessage });
				if (!this.isActive(token)) return;
				continue;
			}
			if (!this.isActive(token)) return;
			if (result.isSuccess) {
				this.seen.add(key);
				this.status = {
					...this.status,
					state: WZJ_STATE_SUCCESS,
					signCount: this.status.signCount + 1,
					message: result.message,
					lastMessage: result.message
				};
			} else {
				this.status = {
					...this.status,
					state: WZJ_STATE_ERROR,
					message: result.message,
					lastMessage: result.message
				};
			}
			this.emit();
			this.handlers.onSignResult?.(sign, result);
			if (!this.isActive(token)) return;
		}

		if (
			this.isActive(token) &&
			!isGpsSkipped &&
			this.status.state !== WZJ_STATE_SUCCESS &&
			this.status.state !== WZJ_STATE_QR
		) {
			this.status = { ...this.status, state: WZJ_STATE_LISTENING, message: '正在监听签到' };
			this.emit();
		}
	}

	private async waitBeforeSign(courseName: string, token: number): Promise<boolean> {
		let remaining = SIGN_DELAY_SECONDS;
		this.status = {
			...this.status,
			state: WZJ_STATE_SIGNING,
			message: `检测到签到，${SIGN_DELAY_SECONDS} 秒后自动签到：${courseName}`,
			countdown: remaining
		};
		this.emit();
		while (remaining > 0 && this.isActive(token)) {
			await this.sleep(1000);
			remaining--;
			if (!this.isActive(token)) return false;
			this.status = {
				...this.status,
				state: WZJ_STATE_SIGNING,
				message: `等待 ${remaining} 秒后自动签到：${courseName}`,
				countdown: remaining
			};
			this.emit();
		}
		return this.isActive(token);
	}

	private subscribeQr(sign: WzjsignActiveSign, key: string, token: number): void {
		this.stopQrSocket();
		this.qrRetryId++;
		this.qrMissingPollCount = 0;
		this.qrSignKey = key;
		this.qrSign = sign;
		if (!this.detected.has(key)) {
			this.detected.add(key);
			this.handlers.onQrDetected?.(sign);
		}
		this.status = {
			...this.status,
			state: WZJ_STATE_QR,
			message: `检测到二维码签到：${displayCourseName(sign)}`
		};
		this.emit();
		this.startQrSubscription(sign, key, token);
	}

	private startQrSubscription(sign: WzjsignActiveSign, key: string, token: number): void {
		this.qrSubscriber?.close();
		const subscriber = new WzjsignQrSubscriber({
			onQrUrl: (url) => {
				if (!this.isActive(token) || this.qrSignKey !== key || this.seen.has(key)) return;
				this.handlers.onQr?.(sign, url);
				this.status = {
					...this.status,
					state: WZJ_STATE_QR,
					message: '二维码已更新，请扫码签到'
				};
				this.emit();
			},
			onError: (err) => {
				if (!this.isActive(token) || this.qrSignKey !== key) return;
				const message = err.message || '二维码获取失败';
				this.status = {
					...this.status,
					state: WZJ_STATE_ERROR,
					message,
					lastMessage: message
				};
				this.emit();
				this.handlers.onQrError?.(sign, err);
			},
			onEnded: () => {
				if (!this.isActive(token) || this.qrSignKey !== key || this.seen.has(key)) return;
				this.status = {
					...this.status,
					state: WZJ_STATE_QR,
					message: '二维码连接已断开，正在重新获取'
				};
				this.emit();
				this.handlers.onQrEnded?.(sign);
				this.scheduleQrResubscribe(sign, key, token);
			}
		});
		this.qrSubscriber = subscriber;
		subscriber.start(sign.courseId, sign.signId);
	}

	private scheduleQrResubscribe(sign: WzjsignActiveSign, key: string, token: number): void {
		if (!this.isActive(token) || this.qrSignKey !== key || this.seen.has(key)) return;
		const retryId = ++this.qrRetryId;
		void (async () => {
			await this.sleep(QR_RESUBSCRIBE_DELAY_MILLIS);
			if (retryId !== this.qrRetryId) return;
			if (!this.isActive(token) || this.qrSignKey !== key || this.seen.has(key)) return;
			this.startQrSubscription(sign, key, token);
		})();
	}

	private stopInternal(isNotify: boolean): void {
		this.isRunning = false;
		this.runId++;
		this.cancelSleeps();
		this.closeQrSubscriber();
		if (isNotify) {
			this.status = {
				...this.status,
				isListening: false,
				state: WZJ_STATE_STOPPED,
				message: '监听已停止',
				countdown: 0
			};
			this.emit();
		}
	}

	private stopWithLoginExpired(): void {
		this.isRunning = false;
		this.runId++;
		this.cancelSleeps();
		this.closeQrSubscriber();
		this.status = {
			...this.status,
			isListening: false,
			state: WZJ_STATE_LOGIN_EXPIRED,
			message: '主页链接已失效，请重新识别账号',
			countdown: 0
		};
		this.emit();
	}

	private closeQrSubscriber(): void {
		this.qrRetryId++;
		this.stopQrSocket();
		this.qrSignKey = null;
		this.qrSign = null;
		this.qrMissingPollCount = 0;
	}

	private stopQrSocket(): void {
		this.qrSubscriber?.close();
		this.qrSubscriber = null;
	}

	private emit(): void {
		this.handlers.onStatus?.({ ...this.status });
	}

	private isActive(token: number): boolean {
		return this.isRunning && this.runId === token;
	}

	private sleep(ms: number): Promise<void> {
		return new Promise<void>((resolve) => {
			const entry: MonitorTimer = { timer: null, resolve: () => undefined };
			entry.resolve = () => {
				if (entry.timer !== null) clearTimeout(entry.timer);
				this.timers.delete(entry);
				resolve();
			};
			entry.timer = setTimeout(() => {
				this.timers.delete(entry);
				resolve();
			}, ms);
			this.timers.add(entry);
		});
	}

	private cancelSleeps(): void {
		const entries = Array.from(this.timers);
		this.timers.clear();
		for (const entry of entries) {
			entry.resolve();
		}
	}

	private currentTimeText(): string {
		const now = new Date();
		const pad = (value: number) => (value < 10 ? `0${value}` : `${value}`);
		return `${pad(now.getHours())}:${pad(now.getMinutes())}:${pad(now.getSeconds())}`;
	}
}
