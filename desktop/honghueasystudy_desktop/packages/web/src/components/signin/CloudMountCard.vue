<template>
	<div class="cloud-mount-card">
		<div class="cloud-mount-card__head">
			<div class="cloud-mount-card__title">
				<span>{{ title || '云端挂载' }}</span>
				<a-tag
					v-if="status"
					size="small"
					:color="statusTagColor"
				>
					{{ statusText }}
				</a-tag>
			</div>
			<a-spin
				v-if="isBusy || isLoading"
				:size="14"
			/>
		</div>

			<div
				v-if="configSummary"
				class="cloud-mount-card__summary"
			>
				{{ configSummary }}
			</div>

			<div
				v-if="isShowDelay"
				class="cloud-mount-card__field"
			>
				<span class="cloud-mount-card__label">签到延迟</span>
				<a-input-number
					v-model="delaySeconds"
					size="small"
					:min="0"
					:max="120"
					:step="1"
					suffix="秒"
				/>
			</div>

			<div class="cloud-mount-card__status">
				<div>状态：{{ statusText }}</div>
				<div v-if="status && status.message">
					{{ status.message }}
				</div>
				<div class="cloud-mount-card__meta">
					最近活跃：{{ formatTime(status?.lastActiveAt) }} · 已签到：{{ status?.signCount || 0 }} 次
				</div>
			</div>

			<div class="cloud-mount-card__actions">
				<a-button
					type="primary"
					size="small"
					long
					:loading="isBusy"
					:disabled="!canStart || isRunning"
					@click="handleStart"
				>
					开启挂载
				</a-button>
				<a-button
					size="small"
					long
					:disabled="!isRunning || isBusy"
					@click="handleStop"
				>
					停止挂载
				</a-button>
			</div>
	</div>
</template>

<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import { remote } from '../../utils/remote';
import { electron } from '../../utils/node';

interface CloudMountStatus {
	running: boolean;
	state: string;
	message: string;
	signCount: number;
	lastSignAt: string;
	lastActiveAt: string;
}

const props = withDefaults(
	defineProps<{
		platform: 'wzj' | 'dfy';
		accountId: string;
		canStart?: boolean;
		configSummary?: string;
		defaultDelay?: number;
		isShowDelay?: boolean;
		title?: string;
	}>(),
	{
		canStart: true,
		configSummary: '',
		defaultDelay: 0,
		isShowDelay: true,
		title: '云端挂载'
	}
);

const status = ref<CloudMountStatus | null>(null);
const isLoading = ref(false);
const isBusy = ref(false);
const delaySeconds = ref(clampDelay(props.defaultDelay));

const isRunning = computed(() => status.value?.running === true);
const isErrorState = computed(
	() => status.value?.state === 'login_expired' || status.value?.state === 'error'
);
const statusText = computed(() => cloudMountStateText(status.value));
const statusTagColor = computed(() => {
	if (!status.value) return 'gray';
	if (isErrorState.value) return 'red';
	if (status.value.running) return 'green';
	return 'gray';
});

function clampDelay(value: unknown): number {
	const num = Number(value);
	const base = Number.isFinite(num) ? num : 0;
	return Math.max(0, Math.min(120, Math.round(base)));
}

function cloudMountStateText(value: CloudMountStatus | null): string {
	if (!value) return '未开启';
	switch (value.state) {
		case 'listening':
			return '监听中';
		case 'waiting':
			return '等待签到';
		case 'signing':
			return '正在签到';
		case 'success':
			return '签到成功，继续监听';
		case 'login_expired':
			return '登录已失效，请重新绑定或登录';
		case 'stopped':
			return '已停止';
		case 'error':
			return '轮询或签到异常';
		default:
			return value.message || value.state || '未开启';
	}
}

function formatTime(value?: string): string {
	if (!value) return '无';
	const date = new Date(value);
	if (Number.isNaN(date.getTime())) return value;
	const pad = (num: number) => (num < 10 ? `0${num}` : `${num}`);
	return `${pad(date.getHours())}:${pad(date.getMinutes())}:${pad(date.getSeconds())}`;
}

function errorText(error: unknown): string {
	if (!error) return '操作失败';
	if (typeof error === 'string') return error;
	if (error instanceof Error) return error.message || '操作失败';
	const anyError = error as any;
	if (typeof anyError.message === 'string') return anyError.message;
	return String(error);
}


async function loadStatus() {
	if (!props.accountId) {
		status.value = null;
		return;
	}
	isLoading.value = true;
	try {
		const result = await remote.methods.call(
			'signinCloudMountStatus',
			props.platform,
			props.accountId
		);
		status.value = (result as CloudMountStatus) || null;
	} catch {
		status.value = null;
	} finally {
		isLoading.value = false;
	}
}

async function handleStart() {
	if (!props.accountId) {
		Message.warning(props.platform === 'wzj' ? '请先绑定微助教账号' : '请先登录对分易账号');
		return;
	}
	if (!props.canStart) {
		Message.warning(props.platform === 'wzj' ? '请先填写有效的 GPS 坐标' : '请先选择课程');
		return;
	}
	isBusy.value = true;
	try {
		const result = await remote.methods.call('signinCloudMountStart', props.platform, props.accountId, {
			delaySeconds: clampDelay(delaySeconds.value)
		});
		status.value = (result as CloudMountStatus) || null;
		Message.success('云端挂载已开启');
	} catch (error) {
		Message.error(errorText(error));
	} finally {
		isBusy.value = false;
	}
}

async function handleStop() {
	if (!props.accountId) return;
	isBusy.value = true;
	try {
		const result = await remote.methods.call('signinCloudMountStop', props.platform, props.accountId);
		status.value = (result as CloudMountStatus) || null;
		Message.success('云端挂载已停止');
	} catch (error) {
		Message.error(errorText(error));
	} finally {
		isBusy.value = false;
	}
}

function handleMountEvent(_event: any, payload: any) {
	if (!payload) return;
	if (payload.platform !== props.platform || payload.accountId !== props.accountId) return;
	status.value = payload.status || null;
}

watch(
	() => [props.platform, props.accountId] as const,
	() => {
		status.value = null;
		void loadStatus();
	},
	{ immediate: true }
);

watch(
	() => props.defaultDelay,
	(value) => {
		delaySeconds.value = clampDelay(value);
	}
);

onMounted(() => {
	electron.ipcRenderer.on('signin:cloud-mount', handleMountEvent);
});

onBeforeUnmount(() => {
	electron.ipcRenderer.removeListener('signin:cloud-mount', handleMountEvent);
});
</script>

<style scoped lang="less">
.cloud-mount-card {
	padding: 16px;
	background: var(--surface-panel);
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
}

.cloud-mount-card__head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	margin-bottom: 10px;
}

.cloud-mount-card__title {
	display: flex;
	align-items: center;
	gap: 8px;
	font-size: var(--fs-14);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}


.cloud-mount-card__summary {
	margin-bottom: 10px;
	font-size: var(--fs-12);
	color: var(--text-tertiary);
}

.cloud-mount-card__field {
	display: flex;
	align-items: center;
	gap: 10px;
	margin-bottom: 8px;
}

.cloud-mount-card__label {
	flex: 0 0 64px;
	font-size: var(--fs-12);
	color: var(--text-secondary);
}

.cloud-mount-card__status {
	display: flex;
	flex-direction: column;
	gap: 4px;
	margin: 10px 0 12px;
	font-size: var(--fs-12);
	color: var(--text-secondary);
}

.cloud-mount-card__meta {
	color: var(--text-tertiary);
}

.cloud-mount-card__actions {
	display: flex;
	gap: 8px;
}
</style>
