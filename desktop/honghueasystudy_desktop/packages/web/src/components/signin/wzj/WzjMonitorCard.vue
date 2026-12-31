<template>
	<div class="wzj-card">
		<div class="wzj-card__head">
			<span class="wzj-card__title">实时监听</span>
			<a-tag
				size="small"
				:color="monitorStateColor(status)"
			>
				{{ monitorStateText(status) }}
			</a-tag>
			<a-spin
				v-if="loading"
				:size="14"
			/>
			<span class="wzj-card__grow" />
			<span class="wzj-monitor__account">{{ accountLabel }}</span>
		</div>

		<div
			class="wzj-monitor__message"
			:class="messageClass"
		>
			{{ messageText }}
		</div>

		<div class="wzj-monitor__grid">
			<div class="wzj-monitor__item">
				<span class="wzj-monitor__label">轮询次数</span>
				<span class="wzj-monitor__value">{{ status.pollCount }} 次</span>
			</div>
			<div class="wzj-monitor__item">
				<span class="wzj-monitor__label">倒计时</span>
				<span class="wzj-monitor__value">{{ countdownText }}</span>
			</div>
			<div class="wzj-monitor__item">
				<span class="wzj-monitor__label">上次检查</span>
				<span class="wzj-monitor__value">{{ status.lastCheckAt || '—' }}</span>
			</div>
			<div class="wzj-monitor__item">
				<span class="wzj-monitor__label">本次签到 GPS</span>
				<span class="wzj-monitor__value">{{ gpsText }}</span>
			</div>
			<div class="wzj-monitor__item">
				<span class="wzj-monitor__label">签到次数</span>
				<span class="wzj-monitor__value">{{ status.signCount }} 次</span>
			</div>
		</div>

		<div class="wzj-monitor__actions">
			<a-button
				type="primary"
				size="small"
				:loading="loading && !status.isListening"
				:disabled="loading || status.isListening"
				@click="emits('start')"
			>
				开始监听
			</a-button>
			<a-button
				size="small"
				:loading="loading && status.isListening"
				:disabled="loading || !status.isListening"
				@click="emits('stop')"
			>
				停止监听
			</a-button>
			<span class="wzj-monitor__hint">每 10 秒检查一次签到，发现普通 / GPS 签到会自动提交，二维码签到会弹出二维码。</span>
		</div>
	</div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import type { WzjAccountView, WzjMonitorStatus } from './types';
import { coordinateSummary, monitorStateColor, monitorStateText } from './utils';

const props = defineProps<{
	account: WzjAccountView;
	status: WzjMonitorStatus;
	loading: boolean;
}>();

const emits = defineEmits<{
	(e: 'start'): void;
	(e: 'stop'): void;
}>();

const accountLabel = computed(() => {
	const account = props.account;
	return account.name || account.studentNumber || '微助教账号';
});

const messageText = computed(() => {
	const status = props.status;
	if (status.message) return status.message;
	if (status.lastMessage) return status.lastMessage;
	if (status.state === 'login_expired') return '主页链接已失效，请重新识别账号';
	if (status.isListening) return '正在监听签到';
	return '监听未开启';
});

const messageClass = computed(() => {
	const state = props.status.state;
	if (state === 'error' || state === 'login_expired') return 'is-error';
	if (state === 'success') return 'is-success';
	if (state === 'signing' || state === 'qr' || state === 'qrcode') return 'is-active';
	return '';
});

const countdownText = computed(() => {
	if (!props.status.isListening) return '—';
	return `${Math.max(0, Number(props.status.countdown) || 0)} 秒`;
});

const gpsText = computed(() => {
	const coords = coordinateSummary(props.status.latitude, props.status.longitude);
	return coords || '未设置';
});
</script>

<style scoped lang="less">
.wzj-card {
	display: flex;
	flex-direction: column;
	gap: 12px;
	padding: 14px;
	background: var(--surface-panel);
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
}

.wzj-card__head {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.wzj-card__title {
	font-size: var(--fs-14);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.wzj-card__grow {
	flex: 1;
}

.wzj-monitor__account {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.wzj-monitor__message {
	font-size: var(--fs-12);
	line-height: 1.5;
	color: var(--text-secondary);
	min-height: 18px;

	&.is-active {
		color: rgb(var(--arcoblue-6));
	}

	&.is-success {
		color: rgb(var(--green-6));
	}

	&.is-error {
		color: rgb(var(--red-6));
	}
}

.wzj-monitor__grid {
	display: grid;
	grid-template-columns: repeat(auto-fit, minmax(160px, 1fr));
	gap: 8px 14px;
	padding: 10px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
}

.wzj-monitor__item {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 8px;
	min-width: 0;
	font-size: var(--fs-11);
}

.wzj-monitor__label {
	flex: 0 0 auto;
	color: var(--text-tertiary);
}

.wzj-monitor__value {
	min-width: 0;
	color: var(--text-secondary);
	font-variant-numeric: tabular-nums;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.wzj-monitor__actions {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.wzj-monitor__hint {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
	line-height: 1.5;
}
</style>
