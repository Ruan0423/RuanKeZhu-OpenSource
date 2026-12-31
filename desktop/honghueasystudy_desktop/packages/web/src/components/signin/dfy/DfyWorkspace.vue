<template>
	<div class="dfy-workspace">
		<div
			v-if="phase === 'loading'"
			class="dfy-workspace__loading"
		>
			<a-spin />
			<span>正在读取对分易账号…</span>
		</div>

		<div
			v-else-if="phase === 'login'"
			class="dfy-login"
		>
			<div class="dfy-login__card">
				<div class="dfy-login__brand">
					<span class="dfy-login__mark">
						<Icon type="school" />
					</span>
					<div>
						<h2 class="dfy-login__title">登录对分易</h2>
						<p class="dfy-login__desc">登录后读取课程、班级与签到状态，未登录时会一直停在这里。</p>
					</div>
				</div>

				<a-alert
					v-if="loginError"
					type="error"
				>
					{{ loginError }}
				</a-alert>

				<div class="dfy-login__field">
					<label>账号</label>
					<a-input
						v-model="loginUsername"
						size="large"
						placeholder="对分易账号 / 手机号"
						allow-clear
						:disabled="loginBusy"
						@press-enter="handleLogin"
					/>
				</div>
				<div class="dfy-login__field">
					<label>密码</label>
					<a-input-password
						v-model="loginPassword"
						size="large"
						placeholder="对分易登录密码"
						:disabled="loginBusy"
						@press-enter="handleLogin"
					/>
				</div>

				<a-button
					type="primary"
					long
					size="large"
					:loading="loginBusy"
					:disabled="loginBusy || !loginUsername.trim() || !loginPassword"
					@click="handleLogin"
				>
					登录
				</a-button>
				<p class="dfy-login__hint">密码仅用于当前登录，不会保存到本地。</p>
			</div>
		</div>

		<template v-else-if="currentAccount">
			<div class="dfy-account-card">
				<div class="dfy-account__main">
					<span class="dfy-account__avatar">
						<Icon type="person" />
					</span>
					<div class="dfy-account__info">
						<div class="dfy-account__name-row">
							<span class="dfy-account__name">
								{{ currentAccount.name || currentAccount.loginName || '未命名账号' }}
							</span>
							<a-tag
								size="small"
								:color="monitorStatusColor"
							>
								{{ monitorStatusText }}
							</a-tag>
						</div>
						<div class="dfy-account__meta">
							<span>学号：{{ currentAccount.studentNumber || '-' }}</span>
							<span>学院：{{ currentAccount.collegeName || '-' }}</span>
							<span>登录名：{{ currentAccount.loginName || '-' }}</span>
						</div>
					</div>
				</div>

				<div class="dfy-account__actions">
					<a-select
						v-if="loggedInAccounts.length > 1"
						:model-value="currentUid"
						size="small"
						class="dfy-account__select"
						@change="(value) => selectAccount(String(value))"
					>
						<a-option
							v-for="item in loggedInAccounts"
							:key="item.uid"
							:value="item.uid"
						>
							{{ item.name || item.loginName }}（{{ item.studentNumber || item.loginName }}）
						</a-option>
					</a-select>
					<a-button
						size="small"
						:loading="logoutBusy"
						:disabled="logoutBusy"
						@click="handleLogout"
					>
						退出
					</a-button>
				</div>
			</div>

			<div class="dfy-course-bar">
				<div class="dfy-course__field">
					<label>课程 / 班级</label>
					<a-select
						:model-value="selectedCourseKey"
						placeholder="请选择课程 / 班级"
						size="small"
						class="dfy-course__select"
						:loading="courseBusy"
						:disabled="courseBusy || coursesRefreshing"
						@change="handleCourseChange"
					>
						<a-option
							v-for="course in currentAccount.courses"
							:key="courseKey(course)"
							:value="courseKey(course)"
						>
							{{ course.courseName }} / {{ course.className }}{{ course.termName ? `（${course.termName}）` : '' }}
						</a-option>
					</a-select>
				</div>
				<a-tag
					v-if="selectedCourse"
					size="small"
					color="arcoblue"
				>
					班级：{{ selectedCourse.className }}
				</a-tag>
				<a-tag
					v-else
					size="small"
					color="gray"
				>
					未选择课程班级
				</a-tag>
				<span class="dfy-course__grow" />
				<a-button
					size="small"
					:loading="coursesRefreshing"
					:disabled="courseBusy || coursesRefreshing"
					@click="handleRefreshCourses"
				>
					<template #icon><Icon type="refresh" /></template>
					刷新课程
				</a-button>
				<a-button
					size="small"
					@click="openLogs"
				>
					<template #icon><Icon type="receipt_long" /></template>
					日志
				</a-button>
			</div>

			<a-alert
				v-if="isMonitoring"
				type="warning"
			>
				监听中，请先停止监听再手动签到（与 App 端互斥，监听期间手动签到与查询已禁用）
			</a-alert>

			<a-alert
				v-if="currentAccount.lastResult"
				type="info"
			>
				上次签到结果：{{ currentAccount.lastResult }}{{ currentAccount.lastSignTime ? `（${dateTimeText(currentAccount.lastSignTime)}）` : '' }}
			</a-alert>

			<DfySignCard
				:account="currentAccount"
				:is-disabled="isMonitoring"
				@updated="refreshAfterAction"
				@login-expired="handleLoginExpired"
			/>

			<DfyMonitorCard
				:account="currentAccount"
				@updated="refreshAfterAction"
				@status="onMonitorStatus"
				@account="onAccountUpdated"
				@login-expired="handleLoginExpired"
			/>

			<CloudMountCard
				platform="dfy"
				:account-id="currentAccount.uid"
				:can-start="canCloudStart"
				:config-summary="configSummary"
				:default-delay="currentAccount.delaySeconds || 0"
				:is-show-email="false"
				:is-show-delay="true"
				title="云端挂载"
			/>

			<a-drawer
				v-model:visible="logsVisible"
				title="签到日志"
				:width="440"
			>
				<div class="dfy-logs__head">
					<span class="dfy-logs__hint">最近 {{ logs.length }} 条</span>
					<a-button
						size="mini"
						@click="clearLogs"
					>
						清空
					</a-button>
				</div>
				<div class="dfy-logs">
					<div
						v-for="item in logs"
						:key="item.id"
						:class="['dfy-logs__item', item.level]"
					>
						<span class="dfy-logs__time">{{ clockText(item.time) }}</span>
						<span class="dfy-logs__message">{{ item.message }}</span>
					</div>
					<div
						v-if="!logs.length"
						class="dfy-logs__hint"
					>
						暂无日志
					</div>
				</div>
			</a-drawer>
		</template>
	</div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, ref } from 'vue';
import { Message } from '@arco-design/web-vue';
import type { SigninLog } from '@honghu-desktop/app';
import Icon from '../../Icon.vue';
import CloudMountCard from '../CloudMountCard.vue';
import DfyMonitorCard from './DfyMonitorCard.vue';
import DfySignCard from './DfySignCard.vue';
import type { DuifenyiAccountView, DuifenyiCourse, DuifenyiMonitorStatus } from './types';
import {
	clockText,
	dateTimeText,
	dfyCall,
	emptyMonitor,
	errorMessage,
	isLoginExpiredText,
	isMonitorActive,
	monitorStateColor,
	monitorStateText,
	normalizeAccount,
	normalizeAccounts
} from './shared';
import { electron } from '../../../utils/node';

const { ipcRenderer } = electron;

const phase = ref<'loading' | 'login' | 'ready'>('loading');
const accounts = ref<DuifenyiAccountView[]>([]);
const currentUid = ref('');
const loginUsername = ref('');
const loginPassword = ref('');
const loginError = ref('');
const loginBusy = ref(false);
const logoutBusy = ref(false);
const courseBusy = ref(false);
const coursesRefreshing = ref(false);
const logsVisible = ref(false);
const logs = ref<SigninLog[]>([]);

const currentAccount = computed(
	() => accounts.value.find((item) => item.uid === currentUid.value) || null
);
const loggedInAccounts = computed(() => accounts.value.filter((item) => item.isLoggedIn));
const isMonitoring = computed(() => isMonitorActive(currentAccount.value?.monitor));
const monitorStatusText = computed(() =>
	monitorStateText(currentAccount.value?.monitor?.state || '', isMonitoring.value)
);
const monitorStatusColor = computed(() =>
	monitorStateColor(currentAccount.value?.monitor?.state || '', isMonitoring.value)
);

const selectedCourse = computed<DuifenyiCourse | null>(() => {
	const account = currentAccount.value;
	if (!account) return null;
	return (
		(account.courses || []).find(
			(course) =>
				course.courseId === account.selectedCourseId && course.classId === account.selectedClassId
		) || null
	);
});

const selectedCourseKey = computed(() => {
	const course = selectedCourse.value;
	return course ? courseKey(course) : '';
});

const canCloudStart = computed(() =>
	Boolean(currentAccount.value?.selectedCourseId && currentAccount.value?.selectedClassId)
);

const configSummary = computed(() => {
	const course = selectedCourse.value;
	if (!course) return '';
	return `${course.courseName} / ${course.className}`;
});

function courseKey(course: DuifenyiCourse) {
	return `${course.courseId}::${course.classId}`;
}

function applyAccount(view: DuifenyiAccountView) {
	if (!view) return;
	const account = normalizeAccount(view);
	const index = accounts.value.findIndex((item) => item.uid === account.uid);
	if (index >= 0) accounts.value[index] = account;
	else accounts.value.push(account);
}

async function fetchAccountList() {
	const list = await dfyCall<DuifenyiAccountView[]>('signinDfyList');
	return normalizeAccounts(list);
}

function handleLoginExpired(message: string) {
	const text = message || '登录状态已失效，请重新登录';
	const account = currentAccount.value;
	if (account) {
		if (account.loginName && !loginUsername.value) loginUsername.value = account.loginName;
		account.isLoggedIn = false;
	}
	const alreadyLogin = phase.value === 'login';
	currentUid.value = '';
	logsVisible.value = false;
	logs.value = [];
	phase.value = 'login';
	loginError.value = text;
	if (!alreadyLogin) Message.warning(text);
}

function handleActionError(error: unknown) {
	const message = errorMessage(error);
	if (isLoginExpiredText(message)) {
		handleLoginExpired(message);
		return;
	}
	Message.error(message || '操作失败');
}

async function syncMonitor(uid: string) {
	if (!uid) return;
	try {
		const status = await dfyCall<DuifenyiMonitorStatus>('signinDfyMonitorStatus', uid);
		if (!status) return;
		const account = accounts.value.find((item) => item.uid === uid);
		if (account) account.monitor = { ...emptyMonitor(), ...status };
		if (status.state === 'login_expired' && uid === currentUid.value) {
			handleLoginExpired(status.message || '登录状态已失效，请重新登录');
		}
	} catch (error) {
		const message = errorMessage(error);
		if (isLoginExpiredText(message)) handleLoginExpired(message);
	}
}

async function boot() {
	try {
		const list = await fetchAccountList();
		accounts.value = list;
		const logged = list.filter((item) => item.isLoggedIn);
		if (!logged.length) {
			phase.value = 'login';
			return;
		}
		const target = logged[0];
		currentUid.value = target.uid;
		phase.value = 'ready';
		await syncMonitor(target.uid);
	} catch (error) {
		loginError.value = errorMessage(error);
		phase.value = 'login';
	}
}

async function handleLogin() {
	if (loginBusy.value) return;
	const username = loginUsername.value.trim();
	const password = loginPassword.value;
	if (!username || !password) {
		Message.warning('请填写账号和密码');
		return;
	}
	loginBusy.value = true;
	loginError.value = '';
	try {
		const view = await dfyCall<DuifenyiAccountView>('signinDfyLogin', username, password);
		if (!view || !view.uid) {
			loginError.value = '登录成功但没有返回账号信息，请重试';
			return;
		}
		const account = normalizeAccount(view);
		if (!account.isLoggedIn) {
			loginError.value = '登录失败，请检查账号和密码';
			return;
		}
		applyAccount(account);
		loginPassword.value = '';
		currentUid.value = account.uid;
		phase.value = 'ready';
		Message.success('登录成功');
		await syncMonitor(account.uid);
	} catch (error) {
		loginError.value = errorMessage(error) || '登录失败';
	} finally {
		loginBusy.value = false;
	}
}

async function handleLogout() {
	const account = currentAccount.value;
	if (!account || logoutBusy.value) return;
	logoutBusy.value = true;
	try {
		const list = normalizeAccounts(
			await dfyCall<DuifenyiAccountView[]>('signinDfyLogout', account.uid)
		);
		accounts.value = list;
		logsVisible.value = false;
		logs.value = [];
		loginError.value = '';
		const remaining = list.filter((item) => item.isLoggedIn);
		if (remaining.length) {
			currentUid.value = remaining[0].uid;
			phase.value = 'ready';
			await syncMonitor(remaining[0].uid);
		} else {
			currentUid.value = '';
			phase.value = 'login';
		}
		Message.success('已退出账号');
	} catch (error) {
		handleActionError(error);
	} finally {
		logoutBusy.value = false;
	}
}

async function selectAccount(uid: string) {
	const account = accounts.value.find((item) => item.uid === uid && item.isLoggedIn);
	if (!account || uid === currentUid.value) return;
	currentUid.value = uid;
	loginError.value = '';
	logs.value = [];
	if (logsVisible.value) await fetchLogs(uid);
	await syncMonitor(uid);
}

async function handleCourseChange(value: string | number) {
	if (courseBusy.value) return;
	const account = currentAccount.value;
	if (!account) return;
	const course = (account.courses || []).find((item) => courseKey(item) === String(value));
	if (!course) return;
	courseBusy.value = true;
	try {
		const view = await dfyCall<DuifenyiAccountView>(
			'signinDfySelectCourse',
			account.uid,
			course.courseId,
			course.classId
		);
		if (!view) return;
		const next = normalizeAccount(view);
		if (!next.isLoggedIn) {
			handleLoginExpired('登录状态已失效，请重新登录');
			return;
		}
		applyAccount(next);
		Message.success('已选择课程班级');
		if (logsVisible.value) await fetchLogs(next.uid);
	} catch (error) {
		handleActionError(error);
	} finally {
		courseBusy.value = false;
	}
}

async function handleRefreshCourses() {
	if (coursesRefreshing.value) return;
	const account = currentAccount.value;
	if (!account) return;
	coursesRefreshing.value = true;
	try {
		const view = await dfyCall<DuifenyiAccountView>('signinDfyRefreshCourses', account.uid);
		if (!view) return;
		const next = normalizeAccount(view);
		if (!next.isLoggedIn) {
			handleLoginExpired('登录状态已失效，请重新登录');
			return;
		}
		applyAccount(next);
		Message.success('课程已刷新');
	} catch (error) {
		handleActionError(error);
	} finally {
		coursesRefreshing.value = false;
	}
}

async function refreshAfterAction() {
	const uid = currentUid.value;
	if (!uid || phase.value !== 'ready') return;
	try {
		const list = await fetchAccountList();
		accounts.value = list;
		if (uid !== currentUid.value) return;
		const account = list.find((item) => item.uid === uid);
		if (!account || !account.isLoggedIn) {
			handleLoginExpired('登录状态已失效，请重新登录');
			return;
		}
		if (logsVisible.value) await fetchLogs(uid);
		await syncMonitor(uid);
	} catch (error) {
		const message = errorMessage(error);
		if (isLoginExpiredText(message)) handleLoginExpired(message);
		else Message.error(message);
	}
}

async function handleAccountsChanged() {
	if (phase.value === 'loading') return;
	const previousUid = currentUid.value;
	const wasReady = phase.value === 'ready';
	try {
		const list = await fetchAccountList();
		accounts.value = list;
		if (!wasReady) return;
		const previous = list.find((item) => item.uid === previousUid);
		if (previous && !previous.isLoggedIn) {
			handleLoginExpired('登录状态已失效，请重新登录');
			return;
		}
		if (previous) {
			currentUid.value = previous.uid;
			if (logsVisible.value) await fetchLogs(previous.uid);
			await syncMonitor(previous.uid);
			return;
		}
		const logged = list.filter((item) => item.isLoggedIn);
		if (logged.length) {
			currentUid.value = logged[0].uid;
			if (logsVisible.value) await fetchLogs(logged[0].uid);
			await syncMonitor(logged[0].uid);
			return;
		}
		handleLoginExpired('登录状态已失效，请重新登录');
	} catch (error) {
		const message = errorMessage(error);
		if (isLoginExpiredText(message)) handleLoginExpired(message);
	}
}

function onMonitorStatus(status: DuifenyiMonitorStatus) {
	const account = currentAccount.value;
	if (!account || !status) return;
	account.monitor = { ...emptyMonitor(), ...status };
	if (status.state === 'login_expired') {
		handleLoginExpired(status.message || '登录状态已失效，请重新登录');
	}
}

function onAccountUpdated(view: DuifenyiAccountView) {
	if (!view) return;
	const account = normalizeAccount(view);
	if (!account.isLoggedIn) {
		applyAccount(account);
		if (account.uid === currentUid.value) {
			handleLoginExpired('登录状态已失效，请重新登录');
		}
		return;
	}
	applyAccount(account);
	if (account.uid === currentUid.value) syncMonitor(account.uid);
}

async function fetchLogs(uid = currentUid.value) {
	if (!uid) return;
	try {
		const result = await dfyCall<SigninLog[]>('signinDfyLogs', uid, 100);
		if (uid !== currentUid.value) return;
		logs.value = Array.isArray(result) ? result.slice().reverse() : [];
	} catch (error) {
		handleActionError(error);
	}
}

async function openLogs() {
	logsVisible.value = true;
	await fetchLogs();
}

async function clearLogs() {
	const uid = currentUid.value;
	if (!uid) return;
	try {
		await dfyCall<void>('signinDfyClearLogs', uid);
		await fetchLogs(uid);
	} catch (error) {
		handleActionError(error);
	}
}

function onDfyStatusEvent(
	_event: any,
	payload: { uid: string; status: DuifenyiMonitorStatus }
) {
	if (!payload || payload.uid !== currentUid.value) return;
	const account = currentAccount.value;
	if (!account || !payload.status) return;
	account.monitor = { ...emptyMonitor(), ...payload.status };
	if (payload.status.state === 'login_expired') {
		handleLoginExpired(payload.status.message || '登录状态已失效，请重新登录');
	}
}

function onDfyChangedEvent() {
	handleAccountsChanged();
}

onMounted(() => {
	ipcRenderer.on('signin:dfy-status', onDfyStatusEvent);
	ipcRenderer.on('signin:dfy-changed', onDfyChangedEvent);
	boot();
});

onUnmounted(() => {
	ipcRenderer.removeListener('signin:dfy-status', onDfyStatusEvent);
	ipcRenderer.removeListener('signin:dfy-changed', onDfyChangedEvent);
});
</script>

<style scoped lang="less">
.dfy-workspace {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

.dfy-workspace__loading {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 10px;
	padding: 80px 20px;
	color: var(--text-tertiary);
	font-size: var(--fs-12);
}

.dfy-login {
	display: flex;
	justify-content: center;
	padding: 40px 20px 56px;
}

.dfy-login__card {
	width: 100%;
	max-width: 440px;
	display: flex;
	flex-direction: column;
	gap: 14px;
	padding: 26px;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-panel);
	box-shadow: var(--shadow-sm);
}

.dfy-login__brand {
	display: flex;
	align-items: flex-start;
	gap: 12px;
	margin-bottom: 4px;
}

.dfy-login__mark {
	display: inline-flex;
	align-items: center;
	justify-content: center;
	flex: 0 0 auto;
	width: 38px;
	height: 38px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
	color: var(--accent);

	.material-icons {
		font-size: 22px;
	}
}

.dfy-login__title {
	margin: 0 0 4px;
	font-size: var(--fs-16);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.dfy-login__desc {
	margin: 0;
	font-size: var(--fs-12);
	line-height: 1.6;
	color: var(--text-tertiary);
}

.dfy-login__field {
	display: flex;
	flex-direction: column;
	gap: 6px;

	label {
		font-size: var(--fs-12);
		color: var(--text-secondary);
	}
}

.dfy-login__hint {
	margin: 0;
	font-size: var(--fs-11);
	line-height: 1.6;
	color: var(--text-tertiary);
}

.dfy-account-card {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 12px;
	flex-wrap: wrap;
	padding: 16px 18px;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-panel);
	box-shadow: var(--shadow-sm);
}

.dfy-account__main {
	display: flex;
	align-items: center;
	gap: 12px;
	min-width: 0;
}

.dfy-account__avatar {
	display: inline-flex;
	align-items: center;
	justify-content: center;
	flex: 0 0 auto;
	width: 38px;
	height: 38px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
	color: var(--accent);

	.material-icons {
		font-size: 22px;
	}
}

.dfy-account__info {
	display: flex;
	flex-direction: column;
	gap: 4px;
	min-width: 0;
}

.dfy-account__name-row {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.dfy-account__name {
	font-size: var(--fs-15);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.dfy-account__meta {
	display: flex;
	align-items: center;
	gap: 12px;
	flex-wrap: wrap;
	font-size: var(--fs-12);
	color: var(--text-tertiary);
}

.dfy-account__actions {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.dfy-account__select {
	width: 200px;
}

.dfy-course-bar {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
	padding: 12px 14px;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-panel);
}

.dfy-course__field {
	display: flex;
	align-items: center;
	gap: 8px;

	label {
		font-size: var(--fs-12);
		color: var(--text-secondary);
		white-space: nowrap;
	}
}

.dfy-course__select {
	width: 300px;
}

.dfy-course__grow {
	flex: 1;
}

.dfy-logs__head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	margin-bottom: 10px;
}

.dfy-logs__hint {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.dfy-logs {
	display: flex;
	flex-direction: column;
	gap: 6px;
	max-height: calc(100vh - 140px);
	overflow: auto;
}

.dfy-logs__item {
	display: flex;
	gap: 8px;
	font-size: var(--fs-12);
	line-height: 1.5;
	color: var(--text-secondary);
}

.dfy-logs__time {
	color: var(--text-tertiary);
	font-variant-numeric: tabular-nums;
	white-space: nowrap;
}

.dfy-logs__item.success .dfy-logs__message {
	color: rgb(var(--green-6));
}

.dfy-logs__item.warn .dfy-logs__message {
	color: rgb(var(--orange-6));
}

.dfy-logs__item.error .dfy-logs__message {
	color: rgb(var(--red-6));
}
</style>
