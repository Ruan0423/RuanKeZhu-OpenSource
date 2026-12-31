<template>
	<div class="cx-login">
		<div class="cx-login__card">
			<div class="cx-login__brand">
				<span class="cx-login__mark">
					<Icon type="school" />
				</span>
				<div>
					<h2 class="cx-login__title">登录学习通</h2>
					<p class="cx-login__desc">登录后自动读取课程和签到活动，未登录时会一直停在这里。</p>
				</div>
			</div>

			<a-alert
				v-if="error"
				type="error"
				class="cx-login__alert"
			>
				<div class="cx-login__alert-row">
					<span>{{ error }}</span>
					<a-button
						v-if="accounts.length"
						size="mini"
						:loading="busy"
						@click="emits('retry')"
					>
						尝试重新自动登录
					</a-button>
				</div>
			</a-alert>

			<div class="cx-login__field">
				<label>手机号</label>
				<a-input
					v-model="phone"
					size="large"
					placeholder="学习通绑定的手机号"
					allow-clear
				/>
			</div>
			<div class="cx-login__field">
				<label>密码</label>
				<a-input-password
					v-model="password"
					size="large"
					placeholder="学习通登录密码"
					@press-enter="submit"
				/>
			</div>

			<a-button
				type="primary"
				long
				size="large"
				:loading="busy"
				@click="submit"
			>
				登录
			</a-button>
			<p class="cx-login__hint">
				密码会使用本机密钥加密保存，仅用于登录凭证过期后自动重新登录；不会上传到第三方。
			</p>

			<div
				v-if="accounts.length"
				class="cx-login__accounts"
			>
				<span class="cx-login__hint">已有账号：</span>
				<div class="cx-login__account-list">
					<a-button
						v-for="item in accounts"
						:key="item.id"
						size="mini"
						@click="emits('select', item.id)"
					>
						{{ item.name || item.phone }}（{{ item.phone }}）
					</a-button>
				</div>
			</div>
		</div>
	</div>
</template>

<script setup lang="ts">
import { ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import type { SigninAccountView } from '@honghu-desktop/app';
import Icon from '../../Icon.vue';

const props = defineProps<{
	accounts: SigninAccountView[];
	phone: string;
	error: string;
	busy: boolean;
}>();

const emits = defineEmits<{
	(e: 'login', payload: { phone: string; password: string }): void;
	(e: 'retry'): void;
	(e: 'select', id: string): void;
}>();

const phone = ref(props.phone);
const password = ref('');

watch(
	() => props.phone,
	(value) => {
		phone.value = value;
	}
);

function submit() {
	if (!phone.value.trim() || !password.value) {
		Message.warning('请填写手机号和密码');
		return;
	}
	emits('login', { phone: phone.value.trim(), password: password.value });
}
</script>

<style scoped lang="less">
.cx-login {
	display: flex;
	justify-content: center;
	padding: 40px 20px 56px;
}

.cx-login__card {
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

.cx-login__brand {
	display: flex;
	align-items: flex-start;
	gap: 12px;
	margin-bottom: 4px;
}

.cx-login__mark {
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

.cx-login__title {
	margin: 0 0 4px;
	font-size: var(--fs-16);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.cx-login__desc {
	margin: 0;
	font-size: var(--fs-12);
	line-height: 1.6;
	color: var(--text-tertiary);
}

.cx-login__alert-row {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 12px;
	flex-wrap: wrap;
}

.cx-login__field {
	display: flex;
	flex-direction: column;
	gap: 6px;

	label {
		font-size: var(--fs-12);
		color: var(--text-secondary);
	}
}

.cx-login__hint {
	margin: 0;
	font-size: var(--fs-11);
	line-height: 1.6;
	color: var(--text-tertiary);
}

.cx-login__accounts {
	display: flex;
	align-items: flex-start;
	gap: 8px;
	flex-wrap: wrap;
	padding-top: 6px;
	border-top: 1px dashed var(--border-subtle);
}

.cx-login__account-list {
	display: flex;
	flex-wrap: wrap;
	gap: 6px;
}
</style>
