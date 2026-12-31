import { remote } from '../../../utils/remote';
import { errorText } from '../../../utils/signin-error';
import type { DuifenyiAccountView, DuifenyiMonitorStatus } from './types';

export async function dfyCall<T>(method: string, ...args: any[]): Promise<T> {
	return (remote.methods.call as (...params: any[]) => Promise<any>)(method, ...args);
}

export function errorMessage(error: unknown): string {
	return errorText(error);
}

export function isLoginExpiredText(message: string): boolean {
	return message.includes('登录失效') || message.includes('登录已失效');
}

export function emptyMonitor(): DuifenyiMonitorStatus {
	return {
		isListening: false,
		state: 'stopped',
		message: '',
		lastMessage: '',
		pollCount: 0,
		remainingSeconds: 0,
		countdown: 0,
		signCount: 0,
		lastCheckAt: ''
	};
}

export function normalizeAccount(view: DuifenyiAccountView): DuifenyiAccountView {
	return {
		...view,
		courses: Array.isArray(view?.courses) ? view.courses : [],
		monitor: view?.monitor ? { ...emptyMonitor(), ...view.monitor } : emptyMonitor()
	};
}

export function normalizeAccounts(list: DuifenyiAccountView[] | null | undefined): DuifenyiAccountView[] {
	return Array.isArray(list) ? list.map((item) => normalizeAccount(item)) : [];
}

export function isMonitorActive(monitor?: DuifenyiMonitorStatus | null): boolean {
	if (!monitor) return false;
	return Boolean(monitor.isListening) || ['listening', 'waiting', 'signing'].includes(monitor.state);
}

export function monitorStateText(state: string, isListening: boolean): string {
	switch (state) {
		case 'listening':
			return '监听中';
		case 'waiting':
			return '等待签到';
		case 'signing':
			return '正在签到';
		case 'success':
			return '签到成功';
		case 'error':
			return '错误';
		case 'login_expired':
			return '登录失效';
		case 'stopped':
			return '已停止';
		default:
			return isListening ? '监听中' : '已停止';
	}
}

export function monitorStateColor(state: string, isListening: boolean): string {
	switch (state) {
		case 'success':
			return 'green';
		case 'error':
		case 'login_expired':
			return 'red';
		case 'waiting':
			return 'orange';
		case 'signing':
			return 'arcoblue';
		case 'stopped':
			return 'gray';
		default:
			return isListening ? 'arcoblue' : 'gray';
	}
}

function pad(value: number): string {
	return value < 10 ? `0${value}` : `${value}`;
}

function parseTimeValue(value?: string | number): Date | null {
	if (value === undefined || value === null || value === '') return null;
	if (typeof value === 'number') {
		if (!Number.isFinite(value) || value <= 0) return null;
		const date = new Date(value);
		return Number.isNaN(date.getTime()) ? null : date;
	}
	const text = String(value).trim();
	if (!text) return null;
	if (/^\d+$/.test(text)) {
		const date = new Date(Number(text));
		return Number.isNaN(date.getTime()) ? null : date;
	}
	const date = new Date(text);
	return Number.isNaN(date.getTime()) ? null : date;
}

export function clockText(time?: string | number): string {
	if (typeof time === 'string' && /^\d{1,2}:\d{2}(:\d{2})?$/.test(time.trim())) {
		return time.trim();
	}
	const date = parseTimeValue(time);
	if (!date) return '-';
	return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

export function dateTimeText(time?: string | number): string {
	if (typeof time === 'string' && /^\d{1,2}:\d{2}(:\d{2})?$/.test(time.trim())) {
		return time.trim();
	}
	const date = parseTimeValue(time);
	if (!date) return '-';
	return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(
		date.getHours()
	)}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}
