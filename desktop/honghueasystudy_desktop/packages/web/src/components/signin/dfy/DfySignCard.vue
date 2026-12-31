<template>
	<div class="dfy-card">
		<div class="dfy-card__head">
			<div class="dfy-card__heading">
				<h3 class="dfy-card__title">手动签到</h3>
				<p class="dfy-card__desc">输入签到码或二维码内容，手动查询并提交当前签到。</p>
			</div>
		</div>

		<a-alert
			v-if="isDisabled"
			type="warning"
			class="dfy-sign__alert"
		>
			监听中，请先停止监听再手动签到
		</a-alert>

		<div class="dfy-sign__row">
			<a-input
				v-model="input"
				placeholder="签到码 / 二维码内容"
				allow-clear
				:disabled="isDisabled"
				@press-enter="handleSign"
			/>
			<a-button
				type="primary"
				:loading="signing"
				:disabled="isDisabled || signing || !input.trim()"
				@click="handleSign"
			>
				签到
			</a-button>
			<a-button
				:loading="checking"
				:disabled="isDisabled || checking || signing"
				@click="handleCheck"
			>
				查询当前签到
			</a-button>
		</div>
		<p class="dfy-sign__hint">4 位内容按签到码处理，其他内容按二维码参数处理</p>

		<div
			v-if="status"
			class="dfy-status"
		>
			<div class="dfy-status__row">
				<a-tag
					size="small"
					color="arcoblue"
				>
					{{ statusTypeText }}
				</a-tag>
				<a-tag
					v-if="status.isActive"
					size="small"
					color="green"
				>
					进行中
				</a-tag>
				<a-tag
					v-else
					size="small"
					color="gray"
				>
					未检测到活动
				</a-tag>
				<a-tag
					v-if="status.isAttended"
					size="small"
					color="green"
				>
					已出勤
				</a-tag>
				<a-tag
					v-if="isExpired"
					size="small"
					color="orange"
				>
					已过期
				</a-tag>
				<span class="dfy-status__item">剩余 {{ remainingText }} 秒</span>
			</div>
			<div class="dfy-status__row">
				<span class="dfy-status__item">教室坐标：{{ locationText }}</span>
			</div>
			<div
				v-if="isLocationType"
				class="dfy-status__row"
			>
				<a-button
					v-if="hasLocation"
					type="primary"
					size="small"
					:loading="signingLocation"
					:disabled="isDisabled || signingLocation || signing"
					@click="handleSignLocation"
				>
					使用教室坐标签到
				</a-button>
				<span
					v-else
					class="dfy-status__warn"
				>
					未获取到教室坐标，无法定位签到
				</span>
			</div>
		</div>

		<div
			v-if="result"
			:class="['dfy-result', resultClass]"
		>
			<a-tag
				size="small"
				:color="resultColor"
			>
				{{ resultLabel }}
			</a-tag>
			<span class="dfy-result__message">{{ result.message || resultLabel }}</span>
		</div>

		<div
			v-if="account.lastResult && !result"
			class="dfy-sign__last"
		>
			上次结果：{{ account.lastResult }}
		</div>
	</div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import type {
	DuifenyiAccountView,
	DuifenyiSignResult,
	DuifenyiSignStatus
} from './types';
import { dfyCall, errorMessage, isLoginExpiredText } from './shared';

const props = defineProps<{
	account: DuifenyiAccountView;
	isDisabled: boolean;
}>();

const emits = defineEmits<{
	(e: 'updated'): void;
	(e: 'login-expired', message: string): void;
}>();

const input = ref('');
const signing = ref(false);
const checking = ref(false);
const signingLocation = ref(false);
const status = ref<DuifenyiSignStatus | null>(null);
const result = ref<DuifenyiSignResult | null>(null);

const statusTypeText = computed(() => {
	const current = status.value;
	if (!current) return '';
	if (current.typeText) return current.typeText;
	if (String(current.checkType) === '3') return '定位签到';
	return current.checkType ? `签到类型 ${current.checkType}` : '签到';
});

const isLocationType = computed(() => String(status.value?.checkType ?? '') === '3');

const hasLocation = computed(() => {
	const current = status.value;
	if (!current) return false;
	return (
		typeof current.longitude === 'number' &&
		Number.isFinite(current.longitude) &&
		typeof current.latitude === 'number' &&
		Number.isFinite(current.latitude)
	);
});

const locationText = computed(() => {
	if (!hasLocation.value || !status.value) return '未获取到';
	return `${status.value.longitude}, ${status.value.latitude}`;
});

const remainingText = computed(() => {
	const value = status.value?.remainingSeconds;
	return typeof value === 'number' && Number.isFinite(value) ? String(value) : '0';
});

const isExpired = computed(() => {
	const current = status.value;
	if (!current) return false;
	if (current.qrState && /expir|过期/i.test(current.qrState)) return true;
	return (
		current.isActive &&
		typeof current.remainingSeconds === 'number' &&
		Number.isFinite(current.remainingSeconds) &&
		current.remainingSeconds <= 0
	);
});

const resultLabel = computed(() => {
	if (!result.value) return '';
	const message = result.value.message || '';
	if (message.includes('过期')) return '已过期';
	if (message.includes('已出勤') || message.includes('已签到')) return '已出勤';
	return result.value.isSuccess ? '成功' : '失败';
});

const resultColor = computed(() => {
	if (!result.value) return 'gray';
	if (resultLabel.value === '已过期') return 'orange';
	if (resultLabel.value === '已出勤') return 'green';
	return result.value.isSuccess ? 'green' : 'red';
});

const resultClass = computed(() => {
	if (!result.value) return '';
	if (resultLabel.value === '已过期') return 'is-warn';
	if (result.value.isSuccess) return 'is-success';
	return 'is-error';
});

watch(
	() => props.account.uid,
	() => {
		input.value = '';
		status.value = null;
		result.value = null;
	}
);

function notifyError(error: unknown): boolean {
	const message = errorMessage(error);
	if (isLoginExpiredText(message)) {
		emits('login-expired', message);
		return true;
	}
	Message.error(message);
	return false;
}

async function handleSign() {
	if (props.isDisabled) {
		Message.warning('监听中，请先停止监听再手动签到');
		return;
	}
	if (signing.value) return;
	const value = input.value.trim();
	if (!value) {
		Message.warning('请输入签到码或二维码内容');
		return;
	}
	signing.value = true;
	result.value = null;
	try {
		const response =
			value.length === 4
				? await dfyCall<DuifenyiSignResult>('signinDfySignCode', props.account.uid, value)
				: await dfyCall<DuifenyiSignResult>('signinDfySignQr', props.account.uid, value);
		result.value = response;
		if (response?.isSuccess) {
			Message.success(response.message || '签到成功');
		} else {
			Message.warning(response?.message || '签到失败');
		}
		emits('updated');
	} catch (error) {
		const message = errorMessage(error);
		result.value = { isSuccess: false, message };
		if (!notifyError(error)) emits('updated');
	} finally {
		signing.value = false;
	}
}

async function handleCheck() {
	if (props.isDisabled) {
		Message.warning('监听中，请先停止监听再查询签到');
		return;
	}
	if (checking.value) return;
	checking.value = true;
	try {
		const response = await dfyCall<DuifenyiSignStatus>('signinDfyCheck', props.account.uid);
		status.value = response;
		if (!response?.isActive) {
			result.value = { isSuccess: false, message: '当前没有进行中的签到活动' };
		} else if (response.isAttended) {
			result.value = { isSuccess: true, message: '当前签到已出勤' };
		} else if (
			typeof response.remainingSeconds === 'number' &&
			Number.isFinite(response.remainingSeconds) &&
			response.remainingSeconds <= 0
		) {
			result.value = { isSuccess: false, message: '当前签到已过期' };
		} else {
			result.value = null;
		}
		emits('updated');
	} catch (error) {
		const message = errorMessage(error);
		result.value = { isSuccess: false, message };
		if (!notifyError(error)) emits('updated');
	} finally {
		checking.value = false;
	}
}

async function handleSignLocation() {
	if (props.isDisabled) {
		Message.warning('监听中，请先停止监听再手动签到');
		return;
	}
	const current = status.value;
	if (!current || !hasLocation.value) return;
	if (signingLocation.value) return;
	signingLocation.value = true;
	result.value = null;
	try {
		const response = await dfyCall<DuifenyiSignResult>(
			'signinDfySignLocation',
			props.account.uid,
			current.longitude as number,
			current.latitude as number
		);
		result.value = response;
		if (response?.isSuccess) {
			Message.success(response.message || '签到成功');
		} else {
			Message.warning(response?.message || '签到失败');
		}
		emits('updated');
	} catch (error) {
		const message = errorMessage(error);
		result.value = { isSuccess: false, message };
		if (!notifyError(error)) emits('updated');
	} finally {
		signingLocation.value = false;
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

.dfy-sign__row {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;

	:deep(.arco-input-wrapper) {
		flex: 1;
		min-width: 220px;
	}
}

.dfy-sign__hint {
	margin: 0;
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.dfy-status {
	display: flex;
	flex-direction: column;
	gap: 8px;
	padding: 10px 12px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
}

.dfy-status__row {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.dfy-status__item {
	font-size: var(--fs-12);
	color: var(--text-secondary);
	font-variant-numeric: tabular-nums;
}

.dfy-status__warn {
	font-size: var(--fs-12);
	color: rgb(var(--orange-6));
}

.dfy-result {
	display: flex;
	align-items: center;
	gap: 8px;
	padding: 8px 10px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
	font-size: var(--fs-12);
	line-height: 1.5;
}

.dfy-result__message {
	color: var(--text-secondary);
}

.dfy-result.is-success .dfy-result__message {
	color: rgb(var(--green-6));
}

.dfy-result.is-warn .dfy-result__message {
	color: rgb(var(--orange-6));
}

.dfy-result.is-error .dfy-result__message {
	color: rgb(var(--red-6));
}

.dfy-sign__last {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}
</style>
