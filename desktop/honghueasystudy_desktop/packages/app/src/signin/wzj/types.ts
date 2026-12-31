export interface WzjsignStudentInfo {
	openid: string;
	name: string;
	studentNumber: string;
	className: string;
	collegeName: string;
	departmentName: string;
}

export interface WzjsignSavedCoord {
	id: string;
	label: string;
	latitude: number;
	longitude: number;
}

export interface WzjsignActiveSign {
	courseId: number;
	signId: number;
	isGpsSign: boolean;
	isQrSign: boolean;
	name: string;
	courseName: string;
}

export interface WzjsignSignResult {
	isSuccess: boolean;
	signRank: number;
	message: string;
}

export interface WzjsignMonitorStatus {
	isListening: boolean;
	state: string;
	message: string;
	lastMessage: string;
	pollCount: number;
	countdown: number;
	signCount: number;
	lastCheckAt: string;
	latitude: number;
	longitude: number;
}

export interface WzjsignAccountView {
	openid: string;
	name: string;
	studentNumber: string;
	className: string;
	collegeName: string;
	departmentName: string;
	latitude: number;
	longitude: number;
	savedCoords: WzjsignSavedCoord[];
	delaySeconds: number;
	monitor: WzjsignMonitorStatus;
	createTime: number;
	lastSignTime: number;
	lastResult: string;
}

export interface StoredWzjAccount {
	openid: string;
	name: string;
	studentNumber: string;
	className: string;
	collegeName: string;
	departmentName: string;
	latitude: number;
	longitude: number;
	savedCoords: WzjsignSavedCoord[];
	delaySeconds: number;
	email: string;
	createTime: number;
	lastSignTime: number;
	lastResult: string;
}

export const WZJ_STATE_LISTENING = 'listening';
export const WZJ_STATE_SIGNING = 'signing';
export const WZJ_STATE_SUCCESS = 'success';
export const WZJ_STATE_QR = 'qr';
export const WZJ_STATE_ERROR = 'error';
export const WZJ_STATE_LOGIN_EXPIRED = 'login_expired';
export const WZJ_STATE_STOPPED = 'stopped';
