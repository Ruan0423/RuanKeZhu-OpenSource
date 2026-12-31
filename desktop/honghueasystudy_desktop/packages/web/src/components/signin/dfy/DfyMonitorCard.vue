<template>
	<div class="dfy-card">
		<div class="dfy-card__head">
			<div class="dfy-card__heading">
				<h3 class="dfy-card__title">实时监听</h3>
				<p class="dfy-card__desc">监听当前课程班级的签到活动，检测到签到后自动提交。</p>
			</div>
			<a-tag
				size="small"
				:color="stateColor"
			>
				{{ stateText }}
			</a-tag>
		</div>

		<div class="dfy-monitor__controls">
			<a-button
				:type="isListening ? 'outline' : 'primary'"
				:status="isListening ? 'danger' : undefined"
				:loading="busy"
				@click="toggleMonitor"
			>
				{{ isListening ? '停止监听' : '开始监听' }}
			</a-button>
			<div class="dfy-monitor__delay">
				<span class="dfy-monitor__label">签到延迟</span>
				<a-input-number
					v-model="delaySeconds"
					:min="0"
					:max="120"
					:precision="0"
					size="small"
					class="dfy-monitor__number"
				/>
				<span class="dfy-monitor__unit">秒</span>
				<a-button
					size="small"
					:loading="savingDelay"
					:disabled="busy || savingDelay"
					@click="saveDelay"
				>
					保存
				</a-button>
			</div>
		</div>

		<div class="dfy-monitor__grid">
			<div class="dfy-metric">
				<span class="dfy-metric__label">状态</span>
				<span class="dfy-metric__value">{{ stateText }}</span>
			</div>
			<div class="dfy-metric dfy-metric--wide">
				<span class="dfy-metric__label">消息</span>
				<span class="dfy-metric__value">{{ messageText }}</span>
			</div>
			<div class="dfy-metric">
				<span class="dfy-metric__label">轮询次数</span>
				<span class="dfy-metric__value">{{ monitor.pollCount ?? 0 }}</span>
			</div>
			<div class="dfy-metric">
				<span class="dfy-metric__label">倒计时</span>
				<span class="dfy-metric__value">{{ countdownText }}</span>
			</div>
			<div class="dfy-metric">
				<span class="dfy-metric__label">剩余秒数</span>
				<span class="dfy-metric__value">{{ remainingText }}</span>
			</div>
			<div class="dfy-metric">
				<span class="dfy-metric__label">上次检查</span>
				<span class="dfy-metric__value">{{ lastCheckText }}</span>
			</div>
			<div class="dfy-metric">
				<span class="dfy-metric__label">签到次数</span>
				<span class="dfy-metric__value">{{ monitor.signCount ?? 0 }}</span>
			</div>
		</div>
	</div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import type { DuifenyiAccountView, DuifenyiMonitorStatus } from './types';
import {
	dateTimeText,
	dfyCall,
	emptyMonitor,
	errorMessage,
	isLoginExpiredText,
	isMonitorActive,
	monitorStateColor,
	monitorStateText
} from './shared';

const props = defineProps<{
	account: DuifenyiAccountView;
}>();

const emits = defineEmits<{
	(e: 'updated'): void;
	(e: 'status', status: DuifenyiMonitorStatus): void;
	(e: 'account', account: DuifenyiAccountView): void;
	(e: 'login-expired', message: string): void;
}>();

const busy = ref(false);
const savingDelay = ref(false);
const delaySeconds = ref<number>(Number(props.account.delaySeconds) || 0);

const monitor = computed<DuifenyiMonitorStatus>(() => props.account.monitor || emptyMonitor());
const isListening = computed(() => isMonitorActive(monitor.value));
const stateText = computed(() => monitorStateText(monitor.value.state, isListening.value));
const stateColor = computed(() => monitorStateColor(monitor.value.state, isListening.value));
const messageText = computed(() => monitor.value.message || monitor.value.lastMessage || '-');
const countdownText = computed(() => secondsText(monitor.value.countdown));
const remainingText = computed(() => secondsText(monitor.value.remainingSeconds));
const lastCheckText = computed(() => dateTimeText(monitor.value.lastCheckAt));

watch(
	() => props.account.delaySeconds,
	(value) => {
		delaySeconds.value = Number(value) || 0;
	}
);

watch(
	() => props.account.uid,
	() => {
		delaySeconds.value = Number(props.account.delaySeconds) || 0;
	}
);

function secondsText(value?: number) {
	if (typeof value !== 'number' || !Number.isFinite(value)) return '-';
	return `${value} 秒`;
}

function normalizedDelay() {
	const value = Number(delaySeconds.value);
	if (!Number.isFinite(value)) return 0;
	return Math.min(120, Math.max(0, Math.round(value)));
}

function notifyError(error: unknown) {
	const message = errorMessage(error);
	if (isLoginExpiredText(message)) {
		emits('login-expired', message);
		return true;
	}
	Message.error(message);
	return false;
}

async function toggleMonitor() {
	if (busy.value) return;
	busy.value = true;
	try {
		if (isListening.value) {
			const response = await dfyCall<DuifenyiMonitorStatus>('signinDfyStopMonitor', props.account.uid);
			if (response) emits('status', response);
			Message.info(response?.message || '已停止监听');
			emits('updated');
		} else {
			const response = await dfyCall<DuifenyiMonitorStatus>(
				'signinDfyStartMonitor',
				props.account.uid,
				normalizedDelay()
			);
			if (response) emits('status', response);
			if (response?.state === 'login_expired') {
				const message = response.message || '登录状态已失效，请重新登录';
				emits('login-expired', message);
			} else if (response?.state === 'error') {
				Message.error(response.message || '启动监听失败');
				emits('updated');
			} else {
				Message.success(response?.message || '已开始监听');
				emits('updated');
			}
		}
	} catch (error) {
		notifyError(error);
	} finally {
		busy.value = false;
	}
}

async function saveDelay() {
	if (savingDelay.value) return;
	savingDelay.value = true;
	try {
		const response = await dfyCall<DuifenyiAccountView>(
			'signinDfyUpdateDelay',
			props.account.uid,
			normalizedDelay()
		);
		if (response && !response.isLoggedIn) {
			emits('login-expired', '登录状态已失效，请重新登录');
			return;
		}
		if (response) emits('account', response);
		Message.success('已保存签到延迟');
	} catch (error) {
		notifyError(error);
	} finally {
		savingDelay.value = false;
	}
}
</script>

<style scoped lang="less">
.dfy-card {
	display: flex;
	flex-direction: column;
	gap: 12px;
	padding: 18px;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-panel);
	box-shadow: var(--shadow-sm);
}

.dfy-card__head {
	display: flex;
	align-items: flex-start;
	justify-content: space-between;
	gap: 12px;
}

.dfy-card__heading {
	display: flex;
	flex-direction: column;
	gap: 4px;
}

.dfy-card__title {
	margin: 0;
	font-size: var(--fs-15);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.dfy-card__desc {
	margin: 0;
	font-size: var(--fs-12);
	color: var(--text-tertiary);
}

.dfy-monitor__controls {
	display: flex;
	align-items: center;
	gap: 10px;
	flex-wrap: wrap;
}

.dfy-monitor__delay {
	display: flex;
	align-items: center;
	gap: 6px;
}

.dfy-monitor__label,
.dfy-monitor__unit {
	font-size: var(--fs-12);
	color: var(--text-secondary);
}

.dfy-monitor__number {
	width: 100px;
}

.dfy-monitor__grid {
	display: grid;
	grid-template-columns: repeat(auto-fit, minmax(130px, 1fr));
	gap: 8px;
}

.dfy-metric {
	display: flex;
	flex-direction: column;
	gap: 3px;
	padding: 8px 10px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
	min-width: 0;
}

.dfy-metric--wide {
	grid-column: span 2;
}

.dfy-metric__label {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.dfy-metric__value {
	font-size: var(--fs-12);
	color: var(--text-primary);
	font-variant-numeric: tabular-nums;
	overflow-wrap: anywhere;
}
</style>
