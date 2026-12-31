/**
 * 超星签到助手主进程入口
 *
 * 渲染进程通过 remote.methods.signin* 调用，方法名需保持扁平结构。
 */
export {
	addFace,
	changeFid,
	checkCaptcha,
	choosePhoto,
	checkAccount,
	clearLogs,
	defaultConfig,
	ensureSession,
	findSignRecord,
	formatSignTime,
	getAccount,
	getActivityInfo,
	getCaptcha,
	getDevice,
	getFaceImage,
	getLastAccount,
	getLogs,
	listCourses,
	listFaces,
	listFids,
	listViews,
	loginAccount,
	overview,
	refreshIdentity,
	removeAccount,
	removeFace,
	resetDeviceCode,
	resetDeviceProfile,
	setLastAccount,
	signActivity,
	signForAccounts,
	signOutActivity,
	updateConfig,
	updateDevice
} from './manager';
export type { CaptchaData } from './core/captcha';
export { isMonitoring, startMonitor, stopMonitor } from './monitor';
export type {
	CheckResult,
	CourseActivityGroup,
	MultiSignResultItem,
	SigninDeviceView,
	SigninFaceView,
	SigninOverviewResult,
	SigninSessionResult
} from './manager';
export type { PerformSignOptions } from './core/sign';

import { listViews as listChaoxingViews } from './manager';
import * as wzj from './wzj/service';
import * as dfy from './dfy/service';
import * as cloudMount from './cloud-mount';

export { wzj, dfy, cloudMount };
export type { PublicCloudMountStatus, CloudMountStartOptions } from './cloud-mount';

export interface SigninPlatformSummaryItem {
	count: number;
	monitoring: number;
}

export interface SigninPlatformSummary {
	chaoxing: SigninPlatformSummaryItem;
	wzj: SigninPlatformSummaryItem;
	dfy: SigninPlatformSummaryItem;
}

export function platformSummary(): SigninPlatformSummary {
	const chaoxingViews = listChaoxingViews();
	const wzjViews = wzj.listAccounts();
	const dfyViews = dfy.listAccounts();
	return {
		chaoxing: {
			count: chaoxingViews.length,
			monitoring: chaoxingViews.filter((item) => item.monitoring).length
		},
		wzj: {
			count: wzjViews.length,
			monitoring: wzjViews.filter((item) => item.monitor && item.monitor.isListening).length
		},
		dfy: {
			count: dfyViews.filter((item) => item.isLoggedIn).length,
			monitoring: dfyViews.filter((item) => item.monitor && item.monitor.isListening).length
		}
	};
}


export function disposePlatformSignin(): void {
	try {
		wzj.dispose();
	} catch {}
	try {
		dfy.dispose();
	} catch {}
	try {
		cloudMount.disposeCloudMount();
	} catch {}
}
