import { BrowserWindow } from 'electron';
import { Logger } from '../logger';
import axios from 'axios';
export type CloudMountPlatform = 'wzj' | 'dfy';

export interface CloudMountStatus {
	running: boolean;
	state: string;
	message: string;
	signCount: number;
	lastSignAt: string;
	lastActiveAt: string;
	latitude?: number;
	longitude?: number;
	dfyAccessToken?: string;
	dfyRefreshToken?: string;
	dfyAccessExpiresAt?: number;
	dfyRefreshExpiresAt?: number;
}


import * as wzj from './wzj/service';
import * as dfy from './dfy/service';

const logger = Logger('signin-cloud-mount');

export interface PublicCloudMountStatus {
	running: boolean;
	state: string;
	message: string;
	signCount: number;
	lastSignAt: string;
	lastActiveAt: string;
	latitude?: number;
	longitude?: number;
}

export interface CloudMountStartOptions {
	delaySeconds?: number;
}

interface MountEntry {
	status: PublicCloudMountStatus;
	timer?: ReturnType<typeof setInterval>;
	isPolling: boolean;
}

const entries = new Map<string, MountEntry>();

function entryKey(platform: CloudMountPlatform, accountId: string): string {
	return `${platform}:${accountId}`;
}

function publicStatus(status: CloudMountStatus | null | undefined): PublicCloudMountStatus {
	return {
		running: !!status?.running,
		state: String(status?.state || 'stopped'),
		message: String(status?.message || ''),
		signCount: Number(status?.signCount) || 0,
		lastSignAt: String(status?.lastSignAt || ''),
		lastActiveAt: String(status?.lastActiveAt || ''),
		latitude: status?.latitude,
		longitude: status?.longitude
	};
}

function emit(platform: CloudMountPlatform, accountId: string, status: PublicCloudMountStatus): void {
	for (const win of BrowserWindow.getAllWindows()) {
		if (win.isDestroyed() || win.webContents.isDestroyed()) continue;
		try {
			win.webContents.send('signin:cloud-mount', { platform, accountId, status });
		} catch (e) {
			logger.warn('发送云端挂载状态失败', e);
		}
	}
}

function setEntryStatus(
	platform: CloudMountPlatform,
	accountId: string,
	status: PublicCloudMountStatus
): PublicCloudMountStatus {
	const key = entryKey(platform, accountId);
	const entry = entries.get(key) || { status, isPolling: false };
	entry.status = status;
	entries.set(key, entry);
	if (status.running) startPolling(platform, accountId);
	else stopPolling(platform, accountId);
	emit(platform, accountId, status);
	return status;
}

function startPolling(platform: CloudMountPlatform, accountId: string): void {
	const key = entryKey(platform, accountId);
	const entry = entries.get(key);
	if (!entry || entry.timer) return;
	entry.timer = setInterval(() => {
		void refreshStatus(platform, accountId).catch((e) => {
			logger.warn('轮询云端挂载状态失败', e);
		});
	}, 10000);
	const timer = entry.timer as any;
	if (timer && typeof timer.unref === 'function') timer.unref();
}

function stopPolling(platform: CloudMountPlatform, accountId: string): void {
	const entry = entries.get(entryKey(platform, accountId));
	if (!entry) return;
	if (entry.timer) {
		clearInterval(entry.timer);
		entry.timer = undefined;
	}
}

async function refreshStatus(platform: CloudMountPlatform, accountId: string): Promise<PublicCloudMountStatus> {
	const key = entryKey(platform, accountId);
	const entry = entries.get(key);
	if (!entry) {
		const status = await fetchStatus(platform, accountId);
		return setEntryStatus(platform, accountId, status);
	}
	if (entry.isPolling) return entry.status;
	entry.isPolling = true;
	try {
		const raw = await fetchRawStatus(platform, accountId);
		if (platform === 'dfy') syncDfySession(accountId, raw);
		return setEntryStatus(platform, accountId, publicStatus(raw));
	} finally {
		entry.isPolling = false;
	}
}

const mountUrl = process.env.RKZ_MOUNT_URL?.trim().replace(/\/+$/, '');
const mountToken = process.env.RKZ_MOUNT_TOKEN?.trim();
delete process.env.RKZ_MOUNT_TOKEN;

async function mountRequest(path: string, body?: unknown): Promise<CloudMountStatus> {
 if (!mountUrl || !mountToken || mountToken.length < 32) throw new Error('请设置 RKZ_MOUNT_URL 和 RKZ_MOUNT_TOKEN 后重新启动桌面端');
 const url = new URL(mountUrl);
 if (url.protocol !== 'https:' || url.username || url.password || url.search || url.hash) throw new Error('挂载服务需要有效的 HTTPS 地址');
 const response = await axios.request({
  url: mountUrl + '/v1/mount' + path,
  method: body ? 'POST' : 'GET',
  data: body, timeout: 15000, maxRedirects: 0,
  headers: { Authorization: 'Bearer ' + mountToken },
  validateStatus: () => true
 }).catch(() => { throw new Error('无法连接挂载服务器'); });
 if (!response.data?.ok) throw new Error(response.data?.error?.message || '挂载请求失败');
 return response.data.data;
}

async function fetchRawStatus(platform: CloudMountPlatform, accountId: string): Promise<CloudMountStatus> {
	return mountRequest('/status?' + new URLSearchParams({ platform, accountId }).toString());
}

async function fetchStatus(platform: CloudMountPlatform, accountId: string): Promise<PublicCloudMountStatus> {
	const raw = await fetchRawStatus(platform, accountId);
	if (platform === 'dfy') syncDfySession(accountId, raw);
	return publicStatus(raw);
}

function syncDfySession(accountId: string, status: CloudMountStatus): void {
	if (!status.dfyAccessToken && !status.dfyRefreshToken) return;
	try {
		dfy.syncCloudSession(accountId, status);
	} catch (e) {
		logger.warn('同步对分易云端会话失败', e);
	}
}

function clampDelay(value: unknown, fallback: number): number {
	const num = Number(value);
	const base = Number.isFinite(num) ? num : fallback;
	return Math.max(0, Math.min(120, Math.round(base)));
}

async function buildStartInput(
	platform: CloudMountPlatform,
	accountId: string,
	options: CloudMountStartOptions = {}
): Promise<{ platform: CloudMountPlatform; accountId: string; config: Record<string, any> }> {
	if (platform === 'wzj') {
		const config = wzj.getMountConfig(accountId);
		if (!config) throw new Error('微助教账号不存在');
		if (!config.latitude && !config.longitude) {
			throw new Error('开启云端挂载需要有效的 GPS 坐标');
		}
		return {
			platform,
			accountId,
			config: {
				openid: config.openid,
				latitude: config.latitude,
				longitude: config.longitude,
				delaySeconds: clampDelay(options.delaySeconds, config.delaySeconds || 10)
			}
		};
	}
	const config = dfy.getMountConfig(accountId);
	if (!config) throw new Error('对分易账号不存在');
	if (!config.classId) throw new Error('请先选择课程');
	if (!config.accessToken && (!config.cookies || !config.cookies.length)) {
		throw new Error('缺少登录凭证，请重新登录');
	}
	return {
		platform,
		accountId,
		config: {
			uid: config.uid,
			cookies: config.cookies || [],
			courseId: config.courseId,
			courseName: config.courseName,
			classId: config.classId,
			delaySeconds: clampDelay(options.delaySeconds, config.delaySeconds || 0),
			accessToken: config.accessToken || '',
			refreshToken: config.refreshToken || '',
			accessExpiresAt: Number(config.accessExpiresAt) || 0,
			refreshExpiresAt: Number(config.refreshExpiresAt) || 0,
			userTypeId: config.userTypeId || ''
		}
	};
}

export async function startCloudMount(
	platform: CloudMountPlatform,
	accountId: string,
	options: CloudMountStartOptions = {}
): Promise<PublicCloudMountStatus> {
	const input = await buildStartInput(platform, accountId, options);
	const raw = await mountRequest('/start', input);
	if (platform === 'dfy') syncDfySession(accountId, raw);
	return setEntryStatus(platform, accountId, publicStatus(raw));
}

export async function stopCloudMount(
	platform: CloudMountPlatform,
	accountId: string
): Promise<PublicCloudMountStatus> {
	const raw = await mountRequest('/stop', { platform, accountId });
	if (platform === 'dfy') syncDfySession(accountId, raw);
	return setEntryStatus(platform, accountId, publicStatus(raw));
}

export async function getCloudMountStatus(
	platform: CloudMountPlatform,
	accountId: string
): Promise<PublicCloudMountStatus> {
	const key = entryKey(platform, accountId);
	const entry = entries.get(key);
	if (entry) {
		try {
			return await refreshStatus(platform, accountId);
		} catch (e) {
			logger.warn('查询云端挂载状态失败', e);
			return entry.status;
		}
	}
	const status = await fetchStatus(platform, accountId);
	return setEntryStatus(platform, accountId, status);
}

export function resetCloudMount(): void {
	for (const entry of entries.values()) {
		if (entry.timer) clearInterval(entry.timer);
	}
	entries.clear();
}

export function disposeCloudMount(): void {
	resetCloudMount();
}
