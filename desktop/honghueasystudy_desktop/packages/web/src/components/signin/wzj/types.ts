export interface WzjSavedCoord {
	id: string;
	label: string;
	latitude: number;
	longitude: number;
}

export interface WzjMonitorStatus {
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

export interface WzjAccountView {
	openid: string;
	name: string;
	studentNumber: string;
	className: string;
	collegeName: string;
	departmentName: string;
	latitude: number;
	longitude: number;
	savedCoords: WzjSavedCoord[];
	delaySeconds: number;
	monitor: WzjMonitorStatus;
	createTime: number;
	lastSignTime: number;
	lastResult: string;
}

export interface WzjActiveSign {
	courseId: number;
	signId: number;
	isGpsSign: boolean;
	isQrSign: boolean;
	name: string;
	courseName: string;
}

export interface WzjSignResult {
	isSuccess: boolean;
	signRank: number;
	message: string;
}

export interface WzjSigninLog {
	id: string;
	accountId?: string;
	time: number;
	level: 'info' | 'success' | 'warn' | 'error' | string;
	message: string;
}

export interface WzjStatusEventPayload {
	openid: string;
	status: WzjMonitorStatus;
}

export interface WzjQrEventPayload {
	openid: string;
	sign: WzjActiveSign;
	qrUrl?: string;
	error?: string;
	isEnded?: boolean;
}
