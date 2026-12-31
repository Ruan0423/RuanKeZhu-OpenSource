<template>
	<a-modal
		:visible="visible"
		title="二维码签到"
		:width="480"
		:footer="false"
		unmount-on-close
		@cancel="handleClose"
	>
		<div class="wzj-qr">
			<div
				v-if="sign"
				class="wzj-qr__meta"
			>
				<span class="wzj-qr__course">{{ signCourseName(sign) }}</span>
				<span
					v-if="sign.name && sign.name !== signCourseName(sign)"
					class="wzj-qr__sign-name"
				>
					{{ sign.name }}
				</span>
				<a-tag
					size="small"
					color="purple"
				>
					二维码签到
				</a-tag>
			</div>

			<template v-if="qrUrl">
				<div class="wzj-qr__code">
					<img
						v-if="dataUrl"
						:src="dataUrl"
						alt="签到二维码"
					/>
					<div
						v-else-if="dataUrlError"
						class="wzj-qr__state is-error"
					>
						<Icon type="error_outline" />
						<span>{{ dataUrlError }}</span>
					</div>
					<div
						v-else
						class="wzj-qr__state"
					>
						<a-spin />
						<span>正在生成二维码…</span>
					</div>
				</div>
				<div class="wzj-qr__hint">用微信扫码，或复制下方链接到微信中打开</div>
				<div class="wzj-qr__link">{{ qrUrl }}</div>
				<a-alert
					v-if="error"
					type="error"
					class="wzj-qr__alert"
				>
					{{ error }}
				</a-alert>
				<a-alert
					v-else-if="isEnded"
					type="warning"
					class="wzj-qr__alert"
				>
					二维码订阅已结束，请关闭后重新获取
				</a-alert>
				<div class="wzj-qr__actions">
					<a-button
						type="primary"
						size="small"
						@click="copyLink"
					>
						复制链接
					</a-button>
				</div>
			</template>

			<div
				v-else
				class="wzj-qr__code wzj-qr__code--empty"
			>
				<div
					v-if="error"
					class="wzj-qr__state is-error"
				>
					<Icon type="error_outline" />
					<span>{{ error }}</span>
				</div>
				<div
					v-else-if="isEnded"
					class="wzj-qr__state"
				>
					<Icon type="event_busy" />
					<span>二维码订阅已结束，请重新获取</span>
				</div>
				<div
					v-else
					class="wzj-qr__state"
				>
					<a-spin />
					<span>正在获取二维码…</span>
				</div>
			</div>

			<div class="wzj-qr__footer">
				<span class="wzj-qr__footer-tip">关闭弹窗会停止二维码订阅</span>
				<a-button
					size="small"
					@click="handleClose"
				>
					关闭
				</a-button>
			</div>
		</div>
	</a-modal>
</template>

<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import QRCode from 'qrcode';
import Icon from '../../Icon.vue';
import { electron } from '../../../utils/node';
import type { WzjActiveSign } from './types';
import { signCourseName } from './utils';

const props = defineProps<{
	visible: boolean;
	qrUrl: string;
	sign: WzjActiveSign | null;
	error?: string;
	isEnded?: boolean;
}>();

const emits = defineEmits<{
	(e: 'update:visible', value: boolean): void;
	(e: 'close'): void;
}>();

const dataUrl = ref('');
const dataUrlError = ref('');
let generateSeq = 0;

watch(
	() => [props.qrUrl, props.visible] as const,
	async ([url, visible]) => {
		const seq = ++generateSeq;
		if (!visible || !url) {
			dataUrl.value = '';
			dataUrlError.value = '';
			return;
		}
		dataUrlError.value = '';
		dataUrl.value = '';
		try {
			const generator: any = QRCode;
			if (!generator || typeof generator.toDataURL !== 'function') {
				throw new Error('二维码组件不可用');
			}
			const result = await generator.toDataURL(url, {
				width: 240,
				margin: 1,
				errorCorrectionLevel: 'M'
			});
			if (seq !== generateSeq) return;
			dataUrl.value = String(result || '');
			if (!dataUrl.value) dataUrlError.value = '二维码生成失败，请复制链接后打开';
		} catch (e: any) {
			if (seq !== generateSeq) return;
			dataUrl.value = '';
			dataUrlError.value = '二维码生成失败，请复制链接后打开';
		}
	},
	{ immediate: true }
);

async function copyLink() {
	const link = props.qrUrl;
	if (!link) return;
	try {
		await navigator.clipboard.writeText(link);
		Message.success('链接已复制');
	} catch (e: any) {
		const clipboard = (electron as any)?.clipboard;
		if (clipboard && typeof clipboard.writeText === 'function') {
			try {
				clipboard.writeText(link);
				Message.success('链接已复制');
				return;
			} catch (clipboardError: any) {
				Message.error('复制失败，请手动选择链接复制');
				return;
			}
		}
		Message.error('复制失败，请手动选择链接复制');
	}
}

function handleClose() {
	emits('update:visible', false);
	emits('close');
}

onBeforeUnmount(() => {
	if (props.visible) emits('close');
});
</script>

<style scoped lang="less">
.wzj-qr {
	display: flex;
	flex-direction: column;
	align-items: center;
	gap: 10px;
}

.wzj-qr__meta {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
	width: 100%;
	justify-content: center;
}

.wzj-qr__course {
	font-size: var(--fs-14);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.wzj-qr__sign-name {
	font-size: var(--fs-12);
	color: var(--text-tertiary);
}

.wzj-qr__code {
	display: flex;
	align-items: center;
	justify-content: center;
	width: 260px;
	height: 260px;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-sunken);
	overflow: hidden;

	img {
		display: block;
		width: 240px;
		height: 240px;
		object-fit: contain;
	}
}

.wzj-qr__code--empty {
	width: 100%;
	height: 180px;
}

.wzj-qr__state {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 8px;
	padding: 16px;
	font-size: var(--fs-12);
	color: var(--text-tertiary);
	text-align: center;
	line-height: 1.6;

	&.is-error {
		color: rgb(var(--red-6));
	}
}

.wzj-qr__hint {
	font-size: var(--fs-12);
	color: var(--text-secondary);
	text-align: center;
}

.wzj-qr__link {
	width: 100%;
	padding: 8px 10px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
	font-size: var(--fs-11);
	color: var(--text-secondary);
	word-break: break-all;
	user-select: all;
}

.wzj-qr__alert {
	margin: 0;
	width: 100%;
}

.wzj-qr__actions {
	display: flex;
	align-items: center;
	justify-content: center;
	gap: 8px;
}

.wzj-qr__footer {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 12px;
	width: 100%;
	padding-top: 10px;
	border-top: 1px solid var(--border-subtle);
}

.wzj-qr__footer-tip {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}
</style>
