export interface DuifenyiCourse {
	termId: string;
	termName: string;
	courseId: string;
	courseName: string;
	classId: string;
	className: string;
}

export interface DuifenyiProfile {
	uid: string;
	name: string;
	studentNumber: string;
	collegeName: string;
	loginName: string;
}

export interface DuifenyiCookie {
	host: string;
	name: string;
	value: string;
}

export interface DuifenyiAppSession {
	accessToken: string;
	refreshToken: string;
	accessExpiresAt: number;
	refreshExpiresAt: number;
	userId: string;
	loginName: string;
	userName: string;
	userTypeId: string;
}

export interface DuifenyiAppLoginResult {
	session: DuifenyiAppSession;
	profile: DuifenyiProfile;
}

export interface DuifenyiSignStatus {
	isActive: boolean;
	classId: string;
	checkType: string;
	typeText: string;
	remainingSeconds: number;
	checkId: string;
	checkCode: string;
	qrState: string;
	activityId: string;
	roomId: string;
	qrToken: string;
	validAt: string;
	createAt: string;
	isAttended: boolean;
	longitude?: number;
	latitude?: number;
}

export interface DuifenyiSignResult {
	isSuccess: boolean;
	message: string;
}

export interface DuifenyiMonitorStatus {
	isListening: boolean;
	state: string;
	message: string;
	lastMessage: string;
	pollCount: number;
	remainingSeconds: number;
	countdown: number;
	signCount: number;
	lastCheckAt: string;
}

export interface DuifenyiAccountView {
	uid: string;
	name: string;
	studentNumber: string;
	collegeName: string;
	loginName: string;
	authMode: string;
	userTypeId: string;
	isLoggedIn: boolean;
	courses: DuifenyiCourse[];
	selectedCourseId: string;
	selectedClassId: string;
	delaySeconds: number;
	monitor: DuifenyiMonitorStatus;
	createTime: number;
	lastSignTime: number;
	lastResult: string;
}

export interface StoredDfyAccount {
	uid: string;
	name: string;
	studentNumber: string;
	collegeName: string;
	loginName: string;
	authMode: 'app' | 'web' | '';
	accessToken: string;
	refreshToken: string;
	accessExpiresAt: number;
	refreshExpiresAt: number;
	cookies: DuifenyiCookie[];
	userTypeId: string;
	courses: DuifenyiCourse[];
	selectedCourseId: string;
	selectedClassId: string;
	delaySeconds: number;
	isLoggedIn: boolean;
	createTime: number;
	lastSignTime: number;
	lastResult: string;
}

export const DFY_STATE_LISTENING = 'listening';
export const DFY_STATE_WAITING = 'waiting';
export const DFY_STATE_SIGNING = 'signing';
export const DFY_STATE_SUCCESS = 'success';
export const DFY_STATE_ERROR = 'error';
export const DFY_STATE_LOGIN_EXPIRED = 'login_expired';
export const DFY_STATE_STOPPED = 'stopped';

export function emptyDfyMonitorStatus(): DuifenyiMonitorStatus {
	return {
		isListening: false,
		state: DFY_STATE_STOPPED,
		message: '',
		lastMessage: '',
		pollCount: 0,
		remainingSeconds: 0,
		countdown: 0,
		signCount: 0,
		lastCheckAt: ''
	};
}

export function emptyDfySignStatus(): DuifenyiSignStatus {
	return {
		isActive: false,
		classId: '',
		checkType: '',
		typeText: '',
		remainingSeconds: 0,
		checkId: '',
		checkCode: '',
		qrState: '',
		activityId: '',
		roomId: '',
		qrToken: '',
		validAt: '',
		createAt: '',
		isAttended: false
	};
}
