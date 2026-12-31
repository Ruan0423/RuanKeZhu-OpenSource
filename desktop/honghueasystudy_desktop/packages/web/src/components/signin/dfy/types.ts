export interface DuifenyiCourse {
	termId: string;
	termName: string;
	courseId: string;
	courseName: string;
	classId: string;
	className: string;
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
	lastCheckAt: string | number;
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
	validAt: string | number;
	createAt: string | number;
	isAttended: boolean;
	longitude?: number;
	latitude?: number;
}

export interface DuifenyiSignResult {
	isSuccess: boolean;
	message: string;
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
