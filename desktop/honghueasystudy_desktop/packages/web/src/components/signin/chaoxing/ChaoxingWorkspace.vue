<template>
	<div class="cx-workspace">
		<div
			v-if="phase === 'loading'"
			class="cx-workspace__loading"
		>
			<a-spin />
			<span>正在检查登录状态…</span>
		</div>

		<ChaoxingLogin
			v-else-if="phase === 'login'"
			:accounts="accounts"
			:phone="loginPhone"
			:error="authError"
			:busy="busy"
			@login="handleLogin"
			@retry="retrySession"
			@select="selectAccount"
		/>

		<template v-else>
			<div class="cx-workspace__head">
				<a-select
					:model-value="currentId"
					size="small"
					class="cx-workspace__account"
					@change="(value) => selectAccount(String(value))"
				>
					<a-option
						v-for="item in accounts"
						:key="item.id"
						:value="item.id"
					>
						{{ item.name || item.phone }}（{{ item.phone }}）
					</a-option>
				</a-select>
				<a-tag
					v-if="currentAccount"
					:color="currentAccount.monitoring ? 'green' : 'gray'"
					size="small"
				>
					{{ currentAccount.monitoring ? '监听中' : '未监听' }}
				</a-tag>
				<a-tag
					v-if="currentAccount && currentAccount.monitoring && currentAccount.imStatus !== 'off'"
					:color="currentAccount.imStatus === 'failed' ? 'red' : 'arcoblue'"
					size="small"
				>
					IM {{ imText(currentAccount.imStatus) }}
				</a-tag>
				<a-button
					v-if="currentAccount"
					size="small"
					:loading="monitorBusy"
					@click="toggleMonitor"
				>
					{{ currentAccount.monitoring ? '停止监听' : '开始监听' }}
				</a-button>
				<a-button
					size="small"
					@click="addAccount"
				>
					添加账号
				</a-button>
				<a-button
					size="small"
					status="danger"
					@click="removeCurrent"
				>
					删除账号
				</a-button>
				<span class="cx-workspace__grow" />
				<a-button
					size="small"
					:loading="loading"
					@click="refresh"
				>
					<template #icon><Icon type="refresh" /></template>
					刷新
				</a-button>
				<a-button
					size="small"
					@click="settingsVisible = true"
				>
					<template #icon><Icon type="settings" /></template>
					签到设置
				</a-button>
				<a-button
					size="small"
					@click="openLogs"
				>
					<template #icon><Icon type="receipt_long" /></template>
					日志
				</a-button>
			</div>

			<CourseDetailView
				v-if="activeCourse && currentAccount"
				:group="activeCourse"
				:account="currentAccount"
				:accounts="accounts"
				:loading="loading"
				@back="activeCourseKey = ''"
				@refresh="refresh"
				@signed="onSigned"
			/>
			<CourseListView
				v-else
				:groups="groups"
				:loading="loading"
				:message="overviewMessage"
				@refresh="refresh"
				@open="openCourse"
			/>
		</template>

		<SigninSettingsDrawer
			v-if="currentAccount"
			v-model:visible="settingsVisible"
			:account="currentAccount"
			@updated="onAccountUpdated"
			@removed="onAccountRemoved"
		/>

		<a-drawer
			v-model:visible="logsVisible"
			title="签到日志"
			:width="440"
		>
			<div class="cx-logs__head">
				<span class="cx-logs__hint">最近 {{ logs.length }} 条</span>
				<a-button
					size="mini"
					@click="clearLogs"
				>
					清空
				</a-button>
			</div>
			<div class="cx-logs">
				<div
					v-for="item in logs"
					:key="item.id"
					:class="['cx-logs__item', item.level]"
				>
					<span class="cx-logs__time">{{ timeText(item.time) }}</span>
					<span class="cx-logs__message">{{ item.message }}</span>
				</div>
				<div
					v-if="!logs.length"
					class="cx-logs__hint"
				>
					暂无日志
				</div>
			</div>
		</a-drawer>
	</div>
</template>

<script setup lang="ts">
import { computed, onActivated, onDeactivated, onMounted, onUnmounted, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { Message, Modal } from '@arco-design/web-vue';
import type { CourseActivityGroup, SigninAccountView, SigninActivity, SigninLog } from '@honghu-desktop/app';
import Icon from '../../Icon.vue';
import ChaoxingLogin from './ChaoxingLogin.vue';
import CourseListView from './CourseListView.vue';
import CourseDetailView from './CourseDetailView.vue';
import SigninSettingsDrawer from './SigninSettingsDrawer.vue';
import { remote } from '../../../utils/remote';
import { simpleActiveTab } from '../../../store';

const phase = ref<'loading' | 'login' | 'ready'>('loading');
const accounts = ref<SigninAccountView[]>([]);
const currentId = ref('');
const loginPhone = ref('');
const authError = ref('');
const busy = ref(false);
const loading = ref(false);
const groups = ref<CourseActivityGroup[]>([]);
const overviewMessage = ref('');
const activeCourseKey = ref('');
const settingsVisible = ref(false);
const monitorBusy = ref(false);
const logsVisible = ref(false);
const logs = ref<SigninLog[]>([]);

let refreshTimer: ReturnType<typeof setInterval> | null = null;
/** 总览请求序号：切账号后旧响应直接丢弃，避免覆盖新账号课程 */
let overviewSeq = 0;

const currentAccount = computed(() => accounts.value.find((item) => item.id === currentId.value) || null);
const activeCourse = computed(
	() => groups.value.find((group) => groupKey(group) === activeCourseKey.value) || null
);

function groupKey(group: CourseActivityGroup) {
	return `${group.course.courseId}::${group.course.classId}`;
}

function imText(status: string) {
	if (status === 'opened') return '已连接';
	if (status === 'connecting') return '连接中';
	if (status === 'failed') return '连接失败';
	return '未启用';
}

function timeText(time: number) {
	const date = new Date(time);
	const pad = (value: number) => (value < 10 ? `0${value}` : `${value}`);
	return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

async function loadAccounts() {
	accounts.value = await remote.methods.call('signinList');
}

async function boot() {
	try {
		await loadAccounts();
		if (!accounts.value.length) {
			phase.value = 'login';
			return;
		}
		const lastId = await remote.methods.call('signinGetLastAccount');
		const target = accounts.value.find((item) => item.id === lastId) || accounts.value[0];
		await selectAccount(target.id);
	} catch (e: any) {
		authError.value = String(e || '读取签到账号失败');
		phase.value = 'login';
	}
}

function resetCourseView() {
	overviewSeq += 1;
	activeCourseKey.value = '';
	groups.value = [];
	overviewMessage.value = '';
	loading.value = false;
}

async function selectAccount(id: string) {
	const account = accounts.value.find((item) => item.id === id);
	if (!account) return;
	busy.value = true;
	authError.value = '';
	resetCourseView();
	currentId.value = id;
	phase.value = 'loading';
	try {
		const session = await remote.methods.call('signinEnsureSession', id);
		if (!session.ok) {
			loginPhone.value = account.phone;
			authError.value = session.message;
			phase.value = 'login';
			return;
		}
		if (session.account) replaceAccount(session.account);
		await remote.methods.call('signinSetLastAccount', id);
		phase.value = 'ready';
		await loadOverview(false);
	} catch (e: any) {
		loginPhone.value = account.phone;
		authError.value = String(e || '登录状态检查失败');
		phase.value = 'login';
	} finally {
		busy.value = false;
	}
}

async function handleLogin(payload: { phone: string; password: string }) {
	busy.value = true;
	authError.value = '';
	resetCourseView();
	try {
		const result = await remote.methods.call('signinLogin', payload.phone, payload.password);
		if (!result.ok) {
			authError.value = result.message;
			return;
		}
		Message.success(result.message);
		await loadAccounts();
		const id = result.account?.id;
		if (!id) {
			phase.value = 'login';
			authError.value = '登录成功但没有返回账号信息，请重试';
			return;
		}
		if (result.account) replaceAccount(result.account);
		currentId.value = id;
		await remote.methods.call('signinSetLastAccount', id);
		phase.value = 'ready';
		await loadOverview(true);
	} catch (e: any) {
		authError.value = String(e || '登录失败');
	} finally {
		busy.value = false;
	}
}

async function retrySession() {
	const target =
		accounts.value.find((item) => item.id === currentId.value) ||
		accounts.value.find((item) => item.phone === loginPhone.value) ||
		accounts.value[0];
	if (target) await selectAccount(target.id);
}

async function loadOverview(force: boolean) {
	const id = currentId.value;
	if (!id) return;
	const seq = ++overviewSeq;
	loading.value = true;
	overviewMessage.value = '';
	const stale = () => seq !== overviewSeq || id !== currentId.value;
	try {
		const result = await remote.methods.call('signinOverview', id, force);
		if (stale()) return;
		if (!result.ok) {
			groups.value = [];
			if (result.code === 'auth-failed') {
				activeCourseKey.value = '';
				const account = currentAccount.value;
				loginPhone.value = account?.phone || '';
				authError.value = result.message || '登录状态已失效，请重新登录';
				phase.value = 'login';
				return;
			}
			overviewMessage.value = result.message || '读取课程失败';
			return;
		}
		groups.value = result.groups || [];
		overviewMessage.value = [
			result.message,
			result.partialFailures ? `${result.partialFailures} 门课程读取失败` : ''
		]
			.filter(Boolean)
			.join('；');
	} catch (e: any) {
		if (stale()) return;
		overviewMessage.value = String(e || '读取课程失败');
	} finally {
		if (!stale()) loading.value = false;
	}
}

async function refresh() {
	await loadOverview(true);
}

async function toggleMonitor() {
	const account = currentAccount.value;
	if (!account) return;
	monitorBusy.value = true;
	try {
		if (account.monitoring) {
			await remote.methods.call('signinStopMonitor', account.id);
			Message.info('已停止监听');
		} else {
			const result = await remote.methods.call('signinStartMonitor', account.id);
			if (result?.ok === false) {
				Message.warning(result.message || '启动监听失败');
			} else {
				Message.success(result?.message || '已开始监听');
			}
		}
		await loadAccounts();
	} catch (e: any) {
		Message.error(String(e || '切换监听失败'));
	} finally {
		monitorBusy.value = false;
	}
}

function addAccount() {
	loginPhone.value = '';
	authError.value = '';
	phase.value = 'login';
}

function removeCurrent() {
	if (!currentAccount.value) return;
	const target = currentAccount.value;
	Modal.confirm({
		title: '删除签到账号',
		content: `确定删除「${target.name || target.phone}」吗？会同时删除该账号的签到设置与日志，并停止监听。`,
		onOk: async () => {
			try {
				await remote.methods.call('signinRemove', target.id);
				await onAccountRemoved();
			} catch (e: any) {
				Message.error(String(e || '删除账号失败'));
			}
		}
	});
}

async function onAccountRemoved() {
	settingsVisible.value = false;
	resetCourseView();
	await loadAccounts();
	if (!accounts.value.length) {
		currentId.value = '';
		phase.value = 'login';
		return;
	}
	await selectAccount(accounts.value[0].id);
}

function replaceAccount(view: SigninAccountView) {
	const index = accounts.value.findIndex((item) => item.id === view.id);
	if (index >= 0) accounts.value[index] = view;
	else accounts.value.push(view);
}

// 账号从其他入口被删除时，工作台不能停在已失效的 ready 状态
watch(accounts, (list) => {
	if (phase.value !== 'ready') return;
	if (list.some((item) => item.id === currentId.value)) return;
	resetCourseView();
	if (!list.length) {
		currentId.value = '';
		phase.value = 'login';
		return;
	}
	selectAccount(list[0].id);
});

function onAccountUpdated(view: SigninAccountView) {
	const index = accounts.value.findIndex((item) => item.id === view.id);
	const fidChanged =
		index >= 0 && accounts.value[index].cookies.configuredFid !== view.cookies.configuredFid;
	replaceAccount(view);
	if (fidChanged) {
		activeCourseKey.value = '';
		loadOverview(true);
	}
}

function openCourse(group: CourseActivityGroup) {
	activeCourseKey.value = groupKey(group);
}

function onSigned(activity: SigninActivity) {
	const group = groups.value.find((item) =>
		item.activities.some((activityItem) => activityItem.activeId === activity.activeId)
	);
	if (!group) return;
	const index = group.activities.findIndex((item) => item.activeId === activity.activeId);
	if (index >= 0) group.activities[index] = activity;
}

async function openLogs() {
	logsVisible.value = true;
	if (!currentId.value) return;
	try {
		const result = await remote.methods.call('signinGetLogs', currentId.value, 100);
		logs.value = result.slice().reverse();
	} catch (e: any) {
		Message.error(String(e || '读取日志失败'));
	}
}

async function clearLogs() {
	if (!currentId.value) return;
	try {
		await remote.methods.call('signinClearLogs', currentId.value);
		await openLogs();
	} catch (e: any) {
		Message.error(String(e || '清空日志失败'));
	}
}

function stopRefreshTimer() {
	if (refreshTimer) {
		clearInterval(refreshTimer);
		refreshTimer = null;
	}
}

function startRefreshTimer() {
	stopRefreshTimer();
	refreshTimer = setInterval(() => {
		if (
			document.visibilityState === 'visible' &&
			phase.value === 'ready' &&
			!activeCourse.value &&
			!settingsVisible.value &&
			!logsVisible.value &&
			!loading.value &&
			currentId.value
		) {
			loadOverview(false);
		}
	}, 60000);
}

let deactivated = false;

const route = useRoute();

/**
 * 简洁模式下刷课与自动签到用 v-show 共存，组件在刷课页签下仍可能被 keep-alive 激活。
 * 只有当前确实停在签到页签/签到页面时才提示手机端风险。
 */
function isSigninPageActive() {
	if (route.path === '/simple') return simpleActiveTab.value === 'signin';
	return route.name === 'signin-platform' && route.params.platform === 'chaoxing';
}

function showPhoneRiskReminder() {
	if (!isSigninPageActive()) return;
	Modal.warning({
		title: '温馨提示',
		content: '学习通签到建议用户使用手机端来进行签到，电脑端风险高',
		okText: '我知道了'
	});
}

onMounted(() => {
	boot();
	startRefreshTimer();
	showPhoneRiskReminder();
});

onActivated(() => {
	startRefreshTimer();
	// keep-alive 返回时账号监听状态可能已经变化，补一次列表；首次挂载由 boot 负责
	if (deactivated) {
		deactivated = false;
		showPhoneRiskReminder();
		if (phase.value === 'ready') loadAccounts();
	}
});

/** 简洁模式下从刷课切回签到页签时，如果仍停在已打开的学习通签到页，补一次提示 */
watch(simpleActiveTab, (tab) => {
	if (tab === 'signin' && route.path === '/simple') showPhoneRiskReminder();
});

onDeactivated(() => {
	deactivated = true;
	stopRefreshTimer();
});

onUnmounted(stopRefreshTimer);
</script>

<style scoped lang="less">
.cx-workspace {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

.cx-workspace__loading {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 10px;
	padding: 80px 20px;
	color: var(--text-tertiary);
	font-size: var(--fs-12);
}

.cx-workspace__head {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.cx-workspace__account {
	width: 230px;
}

.cx-workspace__grow {
	flex: 1;
}

.cx-logs__head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	margin-bottom: 10px;
}

.cx-logs__hint {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.cx-logs {
	display: flex;
	flex-direction: column;
	gap: 6px;
	max-height: calc(100vh - 140px);
	overflow: auto;
}

.cx-logs__item {
	display: flex;
	gap: 8px;
	font-size: var(--fs-12);
	line-height: 1.5;
	color: var(--text-secondary);
}

.cx-logs__time {
	color: var(--text-tertiary);
	font-variant-numeric: tabular-nums;
	white-space: nowrap;
}

.cx-logs__item.success .cx-logs__message {
	color: rgb(var(--green-6));
}

.cx-logs__item.warn .cx-logs__message {
	color: rgb(var(--orange-6));
}

.cx-logs__item.error .cx-logs__message {
	color: rgb(var(--red-6));
}
</style>
