import crypto from 'crypto';
import { BrowserWindow, Notification } from 'electron';
import { store } from '../../store';
import { Logger } from '../../logger';
import type { SigninLog } from '../core/types';
import {
	getActiveSigns as fetchActiveSigns,
	getStudentInfo,
	parseOpenid,
	signIn as submitSignIn
} from './api';
import { WzjsignMonitor } from './monitor';
import { WzjsignQrSubscriber } from './qr';
import {
	WZJ_STATE_LOGIN_EXPIRED,
	WZJ_STATE_STOPPED,
	type StoredWzjAccount,
	type WzjsignAccountView,
	type WzjsignActiveSign,
	type WzjsignMonitorStatus,
	type WzjsignSavedCoord,
	type WzjsignSignResult,
	type WzjsignStudentInfo
} from './types';

const logger = Logger('signin-wzj');

const MAX_LOGS = 500;
const MAX_SAVED_COORDS = 20;
const DEFAULT_DELAY_SECONDS = 10;
const MAX_DELAY_SECONDS = 600;

interface WzjStoreState {
	accounts: StoredWzjAccount[];
	logs: SigninLog[];
}

const monitors = new Map<string, WzjsignMonitor>();
const monitorStatuses = new Map<string, WzjsignMonitorStatus>();
let qrSubscriber: WzjsignQrSubscriber | null = null;
let qrOpenid: string | null = null;

function toFiniteNumber(value: unknown, fallback: number): number {
	const num = typeof value === 'number' ? value : Number(value);
	return Number.isFinite(num) ? num : fallback;
}

function normalizeDelay(value: unknown): number {
	const num = toFiniteNumber(value, DEFAULT_DELAY_SECONDS);
	return Math.max(0, Math.min(MAX_DELAY_SECONDS, Math.trunc(num)));
}

function errorMessage(error: unknown): string {
	if (error instanceof Error) return error.message || error.name;
	if (typeof error === 'string') return error;
	if (error && typeof (error as { message?: unknown }).message === 'string') {
		return (error as { message: string }).message;
	}
	return '';
}

function displayCourseName(sign: WzjsignActiveSign): string {
	const courseName = String(sign.courseName ?? '').trim();
	if (courseName) return courseName;
	const name = String(sign.name ?? '').trim();
	if (name) return name;
	return '未命名课程';
}

function getState(): WzjStoreState {
	const stored = (store.store as unknown as Record<string, unknown>).signinWzj;
	if (!stored || typeof stored !== 'object') {
		const empty: WzjStoreState = { accounts: [], logs: [] };
		persist(empty);
		return empty;
	}
	const state = stored as Partial<WzjStoreState>;
	if (!Array.isArray(state.accounts)) state.accounts = [];
	if (!Array.isArray(state.logs)) state.logs = [];
	return state as WzjStoreState;
}

function persist(state: WzjStoreState): void {
	(store as unknown as { set: (key: string, value: unknown) => void }).set('signinWzj', state);
}

function notifyRenderers(channel: string, payload?: unknown): void {
	for (const win of BrowserWindow.getAllWindows()) {
		if (!win || win.isDestroyed()) continue;
		if (win.webContents.isDestroyed()) continue;
		win.webContents.send(channel, payload);
	}
}

function notify(title: string, body: string): void {
	try {
		if (!Notification.isSupported()) return;
		new Notification({ title, body }).show();
	} catch {
		/* empty */
	}
}

function addLog(accountId: string, level: SigninLog['level'], message: string): void {
	const state = getState();
	state.logs.push({
		id: crypto.randomBytes(8).toString('hex'),
		accountId,
		time: Date.now(),
		level,
		message
	});
	if (state.logs.length > MAX_LOGS) {
		state.logs = state.logs.slice(state.logs.length - MAX_LOGS);
	}
	persist(state);
	logger.info(`[${accountId}] [${level}] ${message}`);
	notifyRenderers('signin:wzj-changed');
}

function findAccount(openid: string): StoredWzjAccount | undefined {
	return getState().accounts.find((item) => item.openid === openid);
}

function requireAccount(openid: string): StoredWzjAccount {
	const account = findAccount(openid);
	if (!account) throw new Error('账号不存在');
	return account;
}

function normalizeSavedCoords(value: unknown): WzjsignSavedCoord[] {
	if (!Array.isArray(value)) return [];
	return value
		.filter((item) => item && typeof item === 'object')
		.map((item) => ({
			id: String((item as WzjsignSavedCoord).id ?? ''),
			label: String((item as WzjsignSavedCoord).label ?? ''),
			latitude: toFiniteNumber((item as WzjsignSavedCoord).latitude, 0),
			longitude: toFiniteNumber((item as WzjsignSavedCoord).longitude, 0)
		}));
}

function defaultMonitorStatus(openid: string): WzjsignMonitorStatus {
	const account = findAccount(openid);
	return {
		isListening: false,
		state: WZJ_STATE_STOPPED,
		message: '',
		lastMessage: '',
		pollCount: 0,
		countdown: 0,
		signCount: 0,
		lastCheckAt: '',
		latitude: account ? toFiniteNumber(account.latitude, 0) : 0,
		longitude: account ? toFiniteNumber(account.longitude, 0) : 0
	};
}

export function getMonitorStatus(openid: string): WzjsignMonitorStatus {
	const active = monitors.get(openid);
	if (active) {
		const status = active.getStatus();
		monitorStatuses.set(openid, { ...status });
		return status;
	}
	const cached = monitorStatuses.get(openid);
	if (cached) return { ...cached };
	return defaultMonitorStatus(openid);
}

function toView(account: StoredWzjAccount): WzjsignAccountView {
	return {
		openid: account.openid,
		name: account.name || '',
		studentNumber: account.studentNumber || '',
		className: account.className || '',
		collegeName: account.collegeName || '',
		departmentName: account.departmentName || '',
		latitude: toFiniteNumber(account.latitude, 0),
		longitude: toFiniteNumber(account.longitude, 0),
		savedCoords: normalizeSavedCoords(account.savedCoords),
		delaySeconds: normalizeDelay(account.delaySeconds),
		monitor: getMonitorStatus(account.openid),
		createTime: toFiniteNumber(account.createTime, 0),
		lastSignTime: toFiniteNumber(account.lastSignTime, 0),
		lastResult: account.lastResult || ''
	};
}

function applyStudentInfo(account: StoredWzjAccount, info: WzjsignStudentInfo): void {
	account.name = info.name;
	account.studentNumber = info.studentNumber;
	account.className = info.className;
	account.collegeName = info.collegeName;
	account.departmentName = info.departmentName;
}

export function listAccounts(): WzjsignAccountView[] {
	return getState().accounts.map(toView);
}

export async function bindAccount(link: string): Promise<WzjsignAccountView> {
	const openid = parseOpenid(link);
	const info = await getStudentInfo(openid);
	const state = getState();
	let account = state.accounts.find((item) => item.openid === openid);
	if (account) {
		applyStudentInfo(account, info);
		account.latitude = toFiniteNumber(account.latitude, 0);
		account.longitude = toFiniteNumber(account.longitude, 0);
		account.savedCoords = normalizeSavedCoords(account.savedCoords);
		account.delaySeconds = normalizeDelay(account.delaySeconds);
		account.email = account.email || '';
		account.createTime = toFiniteNumber(account.createTime, Date.now()) || Date.now();
		account.lastSignTime = toFiniteNumber(account.lastSignTime, 0);
		account.lastResult = account.lastResult || '';
	} else {
		account = {
			openid,
			name: info.name,
			studentNumber: info.studentNumber,
			className: info.className,
			collegeName: info.collegeName,
			departmentName: info.departmentName,
			latitude: 0,
			longitude: 0,
			savedCoords: [],
			delaySeconds: DEFAULT_DELAY_SECONDS,
			email: '',
			createTime: Date.now(),
			lastSignTime: 0,
			lastResult: ''
		};
		state.accounts.push(account);
	}
	persist(state);
	addLog(openid, 'success', `账号识别成功${info.name ? `：${info.name}` : ''}`);
	return toView(account);
}

function stopMonitorSilently(openid: string): void {
	const monitor = monitors.get(openid);
	if (monitor) {
		monitor.close();
		monitors.delete(openid);
	}
}

export function removeAccount(openid: string): WzjsignAccountView[] {
	stopMonitorSilently(openid);
	monitorStatuses.delete(openid);
	if (qrOpenid === openid) stopQr();
	const state = getState();
	state.accounts = state.accounts.filter((item) => item.openid !== openid);
	state.logs = state.logs.filter((item) => item.accountId !== openid);
	persist(state);
	notifyRenderers('signin:wzj-changed');
	return listAccounts();
}

export function updateAccount(
	openid: string,
	patch: { latitude?: number; longitude?: number; delaySeconds?: number; email?: string }
): WzjsignAccountView {
	const state = getState();
	const account = state.accounts.find((item) => item.openid === openid);
	if (!account) throw new Error('账号不存在');
	if (patch.latitude !== undefined) {
		const latitude = Number(patch.latitude);
		if (!Number.isFinite(latitude) || latitude < -90 || latitude > 90) {
			throw new Error('纬度格式错误');
		}
		account.latitude = latitude;
	}
	if (patch.longitude !== undefined) {
		const longitude = Number(patch.longitude);
		if (!Number.isFinite(longitude) || longitude < -180 || longitude > 180) {
			throw new Error('经度格式错误');
		}
		account.longitude = longitude;
	}
	if (patch.delaySeconds !== undefined) {
		const delaySeconds = Number(patch.delaySeconds);
		if (!Number.isFinite(delaySeconds)) throw new Error('延迟时间格式错误');
		account.delaySeconds = normalizeDelay(delaySeconds);
	}
	if (patch.email !== undefined) {
		account.email = String(patch.email ?? '').trim();
	}
	persist(state);
	notifyRenderers('signin:wzj-changed');
	return toView(account);
}

export function saveCoord(
	openid: string,
	coord: { label: string; latitude: number; longitude: number }
): WzjsignAccountView {
	const state = getState();
	const account = state.accounts.find((item) => item.openid === openid);
	if (!account) throw new Error('账号不存在');
	const latitude = Number(coord.latitude);
	const longitude = Number(coord.longitude);
	if (
		!Number.isFinite(latitude) ||
		!Number.isFinite(longitude) ||
		latitude < -90 ||
		latitude > 90 ||
		longitude < -180 ||
		longitude > 180
	) {
		throw new Error('经纬度格式错误 (例如: 30.59,114.37)');
	}
	if (latitude === 0 && longitude === 0) {
		throw new Error('坐标不能是 0,0，请填写有效经纬度');
	}
	const savedCoords = normalizeSavedCoords(account.savedCoords);
	const label = String(coord.label ?? '').trim();
	const existing = savedCoords.find(
		(item) =>
			Math.abs(item.latitude - latitude) < 0.000001 &&
			Math.abs(item.longitude - longitude) < 0.000001
	);
	if (existing) {
		if (label) existing.label = label;
		account.savedCoords = savedCoords;
	} else {
		if (savedCoords.length >= MAX_SAVED_COORDS) {
			throw new Error(`最多保存 ${MAX_SAVED_COORDS} 个坐标，请先删除不用的坐标`);
		}
		let maxId = savedCoords.reduce((max, item) => {
			const num = Number(item.id);
			return Number.isFinite(num) ? Math.max(max, num) : max;
		}, 0);
		let nextId = String(maxId + 1);
		while (savedCoords.some((item) => item.id === nextId)) {
			maxId++;
			nextId = String(maxId + 1);
		}
		account.savedCoords = [
			...savedCoords,
			{ id: nextId, label, latitude, longitude }
		];
	}
	persist(state);
	notifyRenderers('signin:wzj-changed');
	return toView(account);
}

export function removeCoord(openid: string, coordId: string): WzjsignAccountView {
	const state = getState();
	const account = state.accounts.find((item) => item.openid === openid);
	if (!account) throw new Error('账号不存在');
	account.savedCoords = normalizeSavedCoords(account.savedCoords).filter((item) => item.id !== coordId);
	persist(state);
	notifyRenderers('signin:wzj-changed');
	return toView(account);
}

export async function getActiveSigns(openid: string): Promise<WzjsignActiveSign[]> {
	return fetchActiveSigns(openid);
}

export async function signIn(openid: string, sign: WzjsignActiveSign): Promise<WzjsignSignResult> {
	const account = requireAccount(openid);
	const latitude = toFiniteNumber(account.latitude, 0);
	const longitude = toFiniteNumber(account.longitude, 0);
	const courseName = displayCourseName(sign);
	try {
		const result = await submitSignIn(openid, sign.courseId, sign.signId, latitude, longitude);
		const state = getState();
		const stored = state.accounts.find((item) => item.openid === openid);
		if (stored) {
			stored.lastResult = result.message;
			if (result.isSuccess) stored.lastSignTime = Date.now();
			persist(state);
		}
		addLog(openid, result.isSuccess ? 'success' : 'warn', `${courseName}：${result.message}`);
		notify(`微助教签到 - ${courseName}`, result.message);
		return result;
	} catch (error) {
		const message = errorMessage(error) || '签到失败';
		const state = getState();
		const stored = state.accounts.find((item) => item.openid === openid);
		if (stored) {
			stored.lastResult = message;
			persist(state);
		}
		addLog(openid, 'error', `${courseName}：${message}`);
		throw error;
	}
}

export function startQr(openid: string, sign: WzjsignActiveSign): void {
	requireAccount(openid);
	stopQr();
	const subscriber = new WzjsignQrSubscriber({
		onQrUrl: (url) => {
			if (qrSubscriber !== subscriber) return;
			notifyRenderers('signin:wzj-qr', { openid, sign, qrUrl: url });
		},
		onError: (err) => {
			if (qrSubscriber !== subscriber) return;
			const message = err.message || '二维码获取失败';
			addLog(openid, 'warn', `获取二维码失败：${message}`);
			notifyRenderers('signin:wzj-qr', { openid, sign, error: message });
		},
		onEnded: () => {
			if (qrSubscriber !== subscriber) return;
			notifyRenderers('signin:wzj-qr', { openid, sign, isEnded: true });
		}
	});
	qrSubscriber = subscriber;
	qrOpenid = openid;
	subscriber.start(sign.courseId, sign.signId);
}

export function stopQr(): void {
	const subscriber = qrSubscriber;
	qrSubscriber = null;
	qrOpenid = null;
	if (subscriber) subscriber.close();
}

function handleMonitorSignResult(
	openid: string,
	sign: WzjsignActiveSign,
	result: WzjsignSignResult
): void {
	const state = getState();
	const account = state.accounts.find((item) => item.openid === openid);
	if (account) {
		account.lastResult = result.message;
		if (result.isSuccess) account.lastSignTime = Date.now();
		persist(state);
	}
	const courseName = displayCourseName(sign);
	addLog(openid, result.isSuccess ? 'success' : 'warn', `${courseName}：${result.message}`);
	if (result.isSuccess) {
		notify(`微助教签到成功 - ${courseName}`, result.message);
	} else {
		notify(`微助教签到失败 - ${courseName}`, result.message);
	}
}

function createMonitor(openid: string): WzjsignMonitor {
	let lastState = '';
	return new WzjsignMonitor({
		onStatus: (status) => {
			monitorStatuses.set(openid, { ...status });
			notifyRenderers('signin:wzj-status', { openid, status });
			if (status.state === WZJ_STATE_LOGIN_EXPIRED && lastState !== WZJ_STATE_LOGIN_EXPIRED) {
				addLog(openid, 'warn', status.message || '主页链接已失效，请重新识别账号');
			}
			lastState = status.state;
		},
		onQr: (sign, url) => {
			notifyRenderers('signin:wzj-qr', { openid, sign, qrUrl: url });
		},
		onQrError: (sign, err) => {
			const message = err.message || '二维码获取失败';
			addLog(openid, 'warn', `获取二维码失败：${message}`);
			notifyRenderers('signin:wzj-qr', { openid, sign, error: message });
		},
		onQrEnded: (sign) => {
			notifyRenderers('signin:wzj-qr', { openid, sign, isEnded: true });
		},
		onSignDetected: (sign) => {
			addLog(openid, 'info', `检测到签到：${displayCourseName(sign)}`);
		},
		onQrDetected: (sign) => {
			addLog(openid, 'info', `检测到二维码签到：${displayCourseName(sign)}`);
		},
		onSignResult: (sign, result) => {
			handleMonitorSignResult(openid, sign, result);
		}
	});
}

export function startMonitor(openid: string): WzjsignMonitorStatus {
	const account = requireAccount(openid);
	let monitor = monitors.get(openid);
	if (!monitor) {
		monitor = createMonitor(openid);
		monitors.set(openid, monitor);
	}
	const latitude = toFiniteNumber(account.latitude, 0);
	const longitude = toFiniteNumber(account.longitude, 0);
	monitor.start(openid, latitude, longitude);
	const status = monitor.getStatus();
	monitorStatuses.set(openid, { ...status });
	return status;
}

export function stopMonitor(openid: string): WzjsignMonitorStatus {
	const monitor = monitors.get(openid);
	if (!monitor) return getMonitorStatus(openid);
	monitor.stop();
	const status = monitor.getStatus();
	monitor.close();
	monitors.delete(openid);
	monitorStatuses.set(openid, { ...status });
	return { ...status };
}

export function getLogs(openid?: string, limit = 100): SigninLog[] {
	const logs = getState().logs;
	const filtered = openid ? logs.filter((item) => item.accountId === openid) : logs.slice();
	const safeLimit = Number.isFinite(limit) ? Math.max(0, Math.trunc(Number(limit))) : 100;
	return filtered.slice(Math.max(0, filtered.length - safeLimit));
}

export function clearLogs(openid?: string): void {
	const state = getState();
	state.logs = openid ? state.logs.filter((item) => item.accountId !== openid) : [];
	persist(state);
	notifyRenderers('signin:wzj-changed');
}

export function getMountConfig(openid: string): {
	openid: string;
	latitude: number;
	longitude: number;
	email: string;
	delaySeconds: number;
} {
	const account = requireAccount(openid);
	return {
		openid: account.openid,
		latitude: toFiniteNumber(account.latitude, 0),
		longitude: toFiniteNumber(account.longitude, 0),
		email: account.email || '',
		delaySeconds: normalizeDelay(account.delaySeconds)
	};
}

export function dispose(): void {
	for (const monitor of monitors.values()) {
		monitor.close();
	}
	monitors.clear();
	stopQr();
	monitorStatuses.clear();
}
