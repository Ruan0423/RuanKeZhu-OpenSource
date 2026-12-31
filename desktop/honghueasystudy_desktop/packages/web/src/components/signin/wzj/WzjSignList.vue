<template>
	<div class="wzj-signs">
		<div class="wzj-signs__head">
			<span class="wzj-signs__title">当前签到</span>
			<a-tag
				color="arcoblue"
				size="small"
			>
				进行中 {{ signs.length }}
			</a-tag>
			<span class="wzj-signs__grow" />
			<a-button
				size="small"
				:loading="loading"
				@click="emits('refresh')"
			>
				<template #icon><Icon type="refresh" /></template>
				刷新当前签到
			</a-button>
		</div>

		<div
			v-if="loading && !signs.length"
			class="wzj-signs__empty"
		>
			<a-spin />
			<span>正在读取当前签到…</span>
		</div>

		<div
			v-else-if="!signs.length"
			class="wzj-signs__empty"
		>
			<Icon
				type="event_available"
				class="wzj-signs__empty-icon"
			/>
			<p>暂无进行中的签到</p>
			<span>签到开始后点击「刷新当前签到」即可看到。</span>
		</div>

		<div
			v-else
			class="wzj-signs__list"
		>
			<div
				v-for="sign in signs"
				:key="signKey(sign)"
				class="wzj-sign"
			>
				<div class="wzj-sign__main">
					<div class="wzj-sign__head">
						<span class="wzj-sign__title">{{ signCourseName(sign) }}</span>
						<a-tag
							size="small"
							:color="signTypeColor(sign)"
						>
							{{ signTypeName(sign) }}
						</a-tag>
					</div>
					<div
						v-if="sign.name && sign.name !== signCourseName(sign)"
						class="wzj-sign__name"
					>
						{{ sign.name }}
					</div>
					<div
						v-if="resultOf(sign)"
						class="wzj-sign__result"
						:class="resultOf(sign)?.isSuccess ? 'is-success' : 'is-error'"
					>
						{{ resultText(sign) }}
					</div>
				</div>
				<div class="wzj-sign__actions">
					<a-button
						v-if="sign.isQrSign"
						size="small"
						:loading="qrBusyKey === signKey(sign)"
						:disabled="Boolean(busyKey)"
						@click="handleQr(sign)"
					>
						获取二维码
					</a-button>
					<a-button
						v-else
						type="primary"
						size="small"
						:loading="busyKey === signKey(sign)"
						:disabled="Boolean(qrBusyKey)"
						@click="handleSign(sign)"
					>
						签到
					</a-button>
				</div>
			</div>
		</div>
	</div>
</template>

<script setup lang="ts">
import { reactive, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import Icon from '../../Icon.vue';
import { remote } from '../../../utils/remote';
import type { WzjAccountView, WzjActiveSign, WzjSignResult } from './types';
import {
	errorText,
	isValidCoordinate,
	signCourseName,
	signKey,
	signTypeName
} from './utils';

const props = defineProps<{
	signs: WzjActiveSign[];
	loading: boolean;
	account: WzjAccountView;
}>();

const emits = defineEmits<{
	(e: 'refresh'): void;
	(e: 'sign', sign: WzjActiveSign): void;
	(e: 'qr', sign: WzjActiveSign): void;
	(e: 'result', payload: { sign: WzjActiveSign; result: WzjSignResult }): void;
}>();

const results = reactive<Record<string, WzjSignResult>>({});
const busyKey = ref('');
const qrBusyKey = ref('');

watch(
	() => props.account.openid,
	() => {
		for (const key of Object.keys(results)) delete results[key];
		busyKey.value = '';
		qrBusyKey.value = '';
	}
);

function signTypeColor(sign: WzjActiveSign) {
	if (sign.isQrSign) return 'purple';
	if (sign.isGpsSign) return 'green';
	return 'arcoblue';
}

function resultOf(sign: WzjActiveSign) {
	return results[signKey(sign)] || null;
}

function resultText(sign: WzjActiveSign) {
	const result = resultOf(sign);
	if (!result) return '';
	if (!result.isSuccess) return `签到失败：${result.message || '未知原因'}`;
	const rank = result.signRank > 0 ? `排名第 ${result.signRank} 名` : '';
	const message = result.message && result.message !== '签到成功' ? result.message : '';
	return ['签到成功', rank, message].filter(Boolean).join(' · ');
}

function normalizeResult(raw: any): WzjSignResult {
	return {
		isSuccess: Boolean(raw?.isSuccess),
		signRank: Number(raw?.signRank) || 0,
		message: String(raw?.message || '')
	};
}

function successMessage(result: WzjSignResult) {
	const rank = result.signRank > 0 ? `第 ${result.signRank} 名` : '';
	const message = result.message && result.message !== '签到成功' ? result.message : '';
	return ['签到成功', rank, message].filter(Boolean).join('，');
}

async function handleSign(sign: WzjActiveSign) {
	if (busyKey.value) return;
	const key = signKey(sign);
	if (sign.isGpsSign) {
		if (!isValidCoordinate(props.account.latitude, props.account.longitude)) {
			const message = '请先填写有效的 GPS 坐标（不能为 0,0）';
			Message.warning(message);
			const result: WzjSignResult = { isSuccess: false, signRank: 0, message };
			results[key] = result;
			emits('result', { sign, result });
			return;
		}
	}
	const payload = {
		courseId: sign.courseId,
		signId: sign.signId,
		isGpsSign: sign.isGpsSign,
		isQrSign: sign.isQrSign,
		name: sign.name,
		courseName: sign.courseName
	};
	busyKey.value = key;
	delete results[key];
	emits('sign', sign);
	try {
		const raw: any = await remote.methods.call('signinWzjSign', props.account.openid, payload);
		const result = normalizeResult(raw);
		results[key] = result;
		if (result.isSuccess) {
			Message.success(successMessage(result));
		} else {
			Message.error(result.message || '签到失败');
		}
		emits('result', { sign, result });
	} catch (e: any) {
		const message = errorText(e) || '签到失败';
		Message.error(message);
		const result: WzjSignResult = { isSuccess: false, signRank: 0, message };
		results[key] = result;
		emits('result', { sign, result });
	} finally {
		busyKey.value = '';
	}
}

async function handleQr(sign: WzjActiveSign) {
	if (qrBusyKey.value) return;
	const key = signKey(sign);
	qrBusyKey.value = key;
	try {
		await remote.methods.call('signinWzjStartQr', props.account.openid, sign);
		emits('qr', sign);
	} catch (e: any) {
		Message.error(errorText(e) || '获取二维码失败');
	} finally {
		qrBusyKey.value = '';
	}
}
</script>

<style scoped lang="less">
.wzj-signs {
	display: flex;
	flex-direction: column;
	gap: 12px;
	padding: 14px;
	background: var(--surface-panel);
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
}

.wzj-signs__head {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.wzj-signs__title {
	font-size: var(--fs-14);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.wzj-signs__grow {
	flex: 1;
}

.wzj-signs__empty {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 8px;
	padding: 36px 16px;
	border: 1px dashed var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-sunken);
	color: var(--text-tertiary);
	font-size: var(--fs-12);

	p {
		margin: 0;
		font-size: var(--fs-13);
		color: var(--text-secondary);
	}
}

.wzj-signs__empty-icon {
	font-size: 28px;
}

.wzj-signs__list {
	display: flex;
	flex-direction: column;
	gap: 10px;
}

.wzj-sign {
	display: flex;
	align-items: center;
	gap: 12px;
	padding: 12px;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-sm);
	background: var(--surface-page);
}

.wzj-sign__main {
	display: flex;
	flex-direction: column;
	gap: 5px;
	flex: 1;
	min-width: 0;
}

.wzj-sign__head {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.wzj-sign__title {
	font-size: var(--fs-14);
	font-weight: var(--fw-medium);
	color: var(--text-primary);
	word-break: break-all;
}

.wzj-sign__name {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.wzj-sign__result {
	font-size: var(--fs-11);
	line-height: 1.5;
	color: var(--text-tertiary);
	word-break: break-all;

	&.is-success {
		color: rgb(var(--green-6));
	}

	&.is-error {
		color: rgb(var(--red-6));
	}
}

.wzj-sign__actions {
	flex: 0 0 auto;
}
</style>
