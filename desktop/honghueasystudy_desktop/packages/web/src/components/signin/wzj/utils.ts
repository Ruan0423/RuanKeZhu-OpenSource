import type { WzjActiveSign, WzjMonitorStatus } from './types';

export function errorText(error: any): string {
	if (!error) return '操作失败';
	if (typeof error === 'string') return error;
	if (error instanceof Error) return error.message || String(error);
	if (typeof error.message === 'string') return error.message;
	return String(error);
}

export function isValidCoordinate(latitude: unknown, longitude: unknown): boolean {
	const lat = Number(latitude);
	const lon = Number(longitude);
	if (!Number.isFinite(lat) || !Number.isFinite(lon)) return false;
	if (lat < -90 || lat > 90 || lon < -180 || lon > 180) return false;
	if (lat === 0 && lon === 0) return false;
	return true;
}

export function formatCoordValue(value: unknown): string {
	const num = Number(value);
	return Number.isFinite(num) ? num.toFixed(6) : '';
}

export function coordinateSummary(latitude: unknown, longitude: unknown): string {
	if (!isValidCoordinate(latitude, longitude)) return '';
	return `${formatCoordValue(latitude)}, ${formatCoordValue(longitude)}`;
}

export function signKey(sign: WzjActiveSign): string {
	return `${sign.courseId}:${sign.signId}`;
}

export function signCourseName(sign: WzjActiveSign): string {
	return (sign.courseName || sign.name || '未命名课程').trim() || '未命名课程';
}

export function signTypeName(sign: WzjActiveSign): string {
	if (sign.isQrSign) return '二维码签到';
	if (sign.isGpsSign) return 'GPS签到';
	return '普通签到';
}

export function emptyMonitorStatus(): WzjMonitorStatus {
	return {
		isListening: false,
		state: 'stopped',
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

export function monitorStateText(status?: WzjMonitorStatus | null): string {
	if (!status) return '未监听';
	switch (status.state) {
		case 'listening':
			return '监听中';
		case 'signing':
			return '正在签到';
		case 'success':
			return '签到成功';
		case 'qr':
		case 'qrcode':
			return '二维码签到';
		case 'error':
			return '监听异常';
		case 'login_expired':
			return '链接失效';
		case 'stopped':
			return '已停止';
		default:
			return status.isListening ? '监听中' : '已停止';
	}
}

export function monitorStateColor(status?: WzjMonitorStatus | null): string {
	if (!status) return 'gray';
	switch (status.state) {
		case 'listening':
			return 'green';
		case 'signing':
			return 'arcoblue';
		case 'success':
			return 'green';
		case 'qr':
		case 'qrcode':
			return 'arcoblue';
		case 'error':
		case 'login_expired':
			return 'red';
		default:
			return status.isListening ? 'green' : 'gray';
	}
}

function pad(value: number): string {
	return value < 10 ? `0${value}` : `${value}`;
}

export function formatLogTime(time: unknown): string {
	if (typeof time === 'number' || /^\d+$/.test(String(time))) {
		const date = new Date(Number(time));
		if (!Number.isNaN(date.getTime())) {
			return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
		}
	}
	if (typeof time === 'string' && time.trim()) {
		const date = new Date(time);
		return Number.isNaN(date.getTime()) ? time : `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
	}
	return '';
}

export function formatDateTimeText(value: unknown): string {
	if (value === undefined || value === null || value === '') return '';
	if (typeof value === 'number' || /^\d+$/.test(String(value))) {
		const date = new Date(Number(value));
		if (!Number.isNaN(date.getTime())) {
			return `${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
		}
	}
	const text = String(value);
	const date = new Date(text);
	if (!Number.isNaN(date.getTime())) {
		return `${pad(date.getMonth() + 1)}-${pad(date.getDate())} ${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
	}
	return text;
}
