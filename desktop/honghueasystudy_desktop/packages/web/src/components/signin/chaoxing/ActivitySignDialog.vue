<template>
	<a-modal
		:visible="open"
		:title="activity ? activity.name : '签到'"
		:footer="false"
		:width="520"
		@cancel="open = false"
	>
		<div
			v-if="activity"
			class="sign-dialog"
		>
			<div class="sign-dialog__meta">
				<a-tag color="arcoblue">{{ typeName }}</a-tag>
				<span class="sign-dialog__time">{{ activityTimeText(activity.startTime) }}</span>
				<a-tag
					v-if="activity.signed"
					color="green"
				>
					已签到{{ activity.signedTime ? ` ${activityTimeText(activity.signedTime)}` : '' }}
				</a-tag>
			</div>

			<div
				v-if="needCodeInput"
				class="sign-dialog__field"
			>
				<label>{{ isGesture ? '手势轨迹' : '签到码' }}</label>
				<a-input
					v-model="code"
					size="small"
					:placeholder="isGesture ? '例如 0,1,2,5（留空自动获取）' : '请输入老师给出的签到码'"
				/>
			</div>

			<div
				v-if="isPhoto"
				class="sign-dialog__field"
			>
				<label>拍照方式</label>
				<div class="sign-dialog__row">
					<a-radio-group
						v-model="photoMode"
						size="small"
						type="button"
					>
						<a-radio value="click">直接点击</a-radio>
						<a-radio value="image">上传图片</a-radio>
					</a-radio-group>
					<span
						v-if="photoMode === 'image' && !account.config.photoPath"
						class="sign-dialog__hint"
					>
						请先在「签到设置 → 拍照与二维码」里选择拍照图片
					</span>
				</div>
			</div>

			<div
				v-if="isQr"
				class="sign-dialog__field"
			>
				<label>二维码 enc</label>
				<a-input
					v-model="qrEnc"
					size="small"
					placeholder="粘贴二维码链接或 enc 参数；留空使用签到设置里保存的值"
				/>
			</div>

			<div
				v-if="isLocation"
				class="sign-dialog__hint"
			>
				位置签到会使用「签到设置 → 定位与地图」里保存的坐标；没有配置时会签到失败。
			</div>

			<div
				v-if="isFaceRequired"
				class="sign-dialog__hint"
			>
				该活动需要人脸校验：会优先从已保存的人脸照片中随机选一张；没有照片时会提示选择本地图片。
			</div>

			<div class="sign-dialog__actions">
				<a-button
					type="primary"
					size="small"
					:loading="signing"
					@click="signNow"
				>
					{{ activity.signed ? '重新签到' : '立即签到' }}
				</a-button>
				<a-button
					v-if="canSignOut"
					size="small"
					:loading="signing"
					@click="signOutNow"
				>
					签退
				</a-button>
				<a-button
					v-if="otherAccounts.length"
					size="small"
					@click="showMulti = true"
				>
					代签
				</a-button>
				<a-button
					size="small"
					@click="open = false"
				>
					关闭
				</a-button>
			</div>

			<div
				v-if="activity.signedMessage"
				class="sign-dialog__result"
			>
				{{ activity.signedMessage }}
			</div>
		</div>

		<a-modal
			v-model:visible="showCaptcha"
			title="滑块验证码"
			:ok-loading="captchaLoading"
			ok-text="提交验证"
			@ok="submitCaptcha"
		>
			<div
				v-if="captchaData"
				class="captcha-box"
			>
				<div class="captcha-images">
					<img
						class="captcha-image"
						:src="imageSrc(captchaData.shadeImage)"
						alt="背景图"
					/>
					<img
						class="captcha-cutout"
						:src="imageSrc(captchaData.cutoutImage)"
						:style="{ left: `${captchaX}px` }"
						alt="缺口图"
					/>
				</div>
				<div class="sign-dialog__hint">拖动滑块，使缺口图与背景图重合后提交</div>
				<a-slider
					v-model="captchaX"
					:min="0"
					:max="300"
					:step="1"
				/>
				<div class="sign-dialog__hint">当前横坐标：{{ captchaX }} px</div>
			</div>
		</a-modal>

		<a-modal
			v-model:visible="showMulti"
			title="多账号代签"
			:ok-loading="multiLoading"
			ok-text="开始代签"
			@ok="doMultiSign"
		>
			<div class="sign-dialog__hint">当前账号会一起签到，再按顺序为勾选的账号签到；账号之间会自动间隔，避免触发风控。</div>
			<div class="multi-list">
				<a-checkbox-group v-model="multiIds">
					<a-checkbox
						v-for="item in otherAccounts"
						:key="item.id"
						:value="item.id"
					>
						{{ item.name || item.phone }}（{{ item.phone }}）
					</a-checkbox>
				</a-checkbox-group>
			</div>
		</a-modal>
	</a-modal>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import type { CaptchaData, SigninAccountView, SigninActivity } from '@honghu-desktop/app';
import { remote } from '../../../utils/remote';
import { activityTimeText, activityTypeName } from '../../../utils/signin';

const props = defineProps<{
	visible: boolean;
	account: SigninAccountView;
	activity: SigninActivity | null;
	accounts: SigninAccountView[];
}>();

const emits = defineEmits<{
	(e: 'update:visible', value: boolean): void;
	(e: 'signed', activity: SigninActivity): void;
}>();

const open = computed({
	get: () => props.visible,
	set: (value) => emits('update:visible', value)
});

const code = ref('');
const qrEnc = ref('');
const photoMode = ref<'click' | 'image'>('click');
const signing = ref(false);
const showCaptcha = ref(false);
const captchaLoading = ref(false);
const captchaData = ref<CaptchaData | null>(null);
const captchaX = ref(0);
let pendingOptions: Record<string, any> | null = null;
/** 验证码流程对应的活动：弹窗切换活动时不能把 validate 提交到新活动 */
let pendingActivity: SigninActivity | null = null;
const showMulti = ref(false);
const multiLoading = ref(false);
const multiIds = ref<string[]>([]);

const typeName = computed(() => activityTypeName(props.activity));
const isGesture = computed(() => typeName.value.includes('手势'));
const needCodeInput = computed(() => isGesture.value || typeName.value.includes('签到码'));
const isPhoto = computed(() => typeName.value.includes('拍照') || Number(props.activity?.ifphoto) === 1);
const isQr = computed(() => typeName.value.includes('二维码'));
const isLocation = computed(() => typeName.value.includes('位置'));
const activityInfo = ref<any>(null);
const isFaceRequired = computed(() => Number(activityInfo.value?.openCheckFaceFlag) === 1);
const canSignOut = computed(() => !!props.activity?.signed || Number(activityInfo.value?.signOutId) > 0);
const otherAccounts = computed(() => props.accounts.filter((item) => item.id !== props.account.id));

watch(
	() => [props.visible, props.activity?.activeId],
	() => {
		// 关闭或切换活动时清理上一个活动遗留的验证码/代签状态
		code.value = '';
		qrEnc.value = props.visible ? props.account.config.qrcodeEnc || '' : '';
		photoMode.value = props.account.config.photoMode === 'image' ? 'image' : 'click';
		multiIds.value = [];
		showCaptcha.value = false;
		showMulti.value = false;
		captchaData.value = null;
		pendingOptions = null;
		pendingActivity = null;
		if (props.visible) loadActivityInfo();
	}
);

/** 打开弹窗时补活动详情，用于显示签退入口/人脸要求（失败不影响签到） */
async function loadActivityInfo() {
	const activity = props.activity;
	activityInfo.value = activity?.info || null;
	if (!activity || activity.info) return;
	try {
		const info = await remote.methods.call('signinGetActivityInfo', props.account.id, activity);
		if (props.activity && props.activity.activeId === activity.activeId) {
			activityInfo.value = info || null;
		}
	} catch {
		/* 详情只用于提示，失败时静默 */
	}
}

function imageSrc(value: string): string {
	if (!value) return '';
	if (value.startsWith('data:') || value.startsWith('http')) return value;
	return `data:image/png;base64,${value}`;
}

function buildOptions(): Record<string, any> {
	const options: Record<string, any> = { type: 'auto' };
	if (isGesture.value) {
		options.type = 'gesture';
		if (code.value.trim()) options.gestureCode = code.value.trim();
	} else if (typeName.value.includes('签到码')) {
		options.type = 'code';
		if (code.value.trim()) options.code = code.value.trim();
	} else if (isLocation.value) {
		options.type = 'location';
	} else if (isPhoto.value) {
		options.type = 'photo';
		options.photoMode = photoMode.value;
	} else if (isQr.value) {
		options.type = 'qr';
	}
	if (qrEnc.value.trim()) options.enc = qrEnc.value.trim();
	return options;
}

async function signNow() {
	await runSign(buildOptions());
}

async function runSign(options: Record<string, any>, target?: SigninActivity | null) {
	// 固定本次请求的活动与账号：请求期间用户可能关闭弹窗或点开另一个活动
	const activity = target || props.activity;
	const accountId = props.account.id;
	if (!activity) return;
	signing.value = true;
	try {
		const result = await remote.methods.call('signinSign', accountId, activity, options);
		if (result.ok) {
			Message.success(result.message);
			emits('signed', {
				...activity,
				signed: true,
				signedTime: Date.now(),
				signedMessage: result.message
			});
			return;
		}
		if (result.needCaptcha) {
			pendingOptions = options;
			pendingActivity = activity;
			Message.info('该活动需要验证码，请完成滑块');
			await openCaptcha(activity);
			return;
		}
		if (result.needFace) {
			Message.info('该活动需要人脸校验，请选择一张人脸照片');
			const filePath = await remote.methods.call('signinChoosePhoto');
			if (filePath) {
				await runSign({ ...options, facePath: filePath }, activity);
				return;
			}
		}
		Message.warning(result.message);
	} catch (e: any) {
		Message.error(String(e || '签到失败'));
	} finally {
		signing.value = false;
	}
}

async function openCaptcha(target?: SigninActivity | null) {
	const activity = target || pendingActivity || props.activity;
	if (!activity) return;
	captchaX.value = 0;
	captchaLoading.value = true;
	showCaptcha.value = true;
	try {
		captchaData.value = await remote.methods.call('signinGetCaptcha', props.account.id, activity);
	} catch (e: any) {
		showCaptcha.value = false;
		Message.error(String(e || '获取验证码失败'));
	} finally {
		captchaLoading.value = false;
	}
}

async function submitCaptcha() {
	const activity = pendingActivity || props.activity;
	if (!activity || !captchaData.value) return;
	captchaLoading.value = true;
	try {
		const validate = await remote.methods.call(
			'signinCheckCaptcha',
			props.account.id,
			captchaData.value,
			captchaX.value,
			activity
		);
		if (!validate) {
			Message.warning('验证码未通过，请重新拖动后提交');
			await openCaptcha(activity);
			return;
		}
		showCaptcha.value = false;
		const options = { ...(pendingOptions || buildOptions()), captchaValidate: validate };
		pendingOptions = null;
		pendingActivity = null;
		await runSign(options, activity);
	} catch (e: any) {
		Message.error(String(e || '验证码校验失败'));
	} finally {
		captchaLoading.value = false;
	}
}

async function signOutNow() {
	if (!props.activity) return;
	signing.value = true;
	try {
		const result = await remote.methods.call('signinSignOut', props.account.id, props.activity, { type: 'auto' });
		if (result.ok) Message.success(result.message);
		else Message.warning(result.message);
	} catch (e: any) {
		Message.error(String(e || '签退失败'));
	} finally {
		signing.value = false;
	}
}

async function doMultiSign() {
	if (!props.activity) return;
	if (!multiIds.value.length) {
		Message.warning('请选择需要代签的账号');
		return;
	}
	multiLoading.value = true;
	try {
		const results = await remote.methods.call(
			'signinMultiSign',
			props.account.id,
			multiIds.value,
			props.activity,
			buildOptions()
		);
		const okCount = results.filter((item: any) => item.result && item.result.ok).length;
		const failed = results.filter((item: any) => !item.result || !item.result.ok);
		if (failed.length) {
			Message.warning(
				`${okCount} 个账号签到成功，${failed.length} 个失败：${failed.map((item: any) => item.name).join('、')}`
			);
		} else {
			Message.success(`已为 ${okCount} 个账号完成签到`);
		}
		// 队列包含当前账号；它签成功时同步更新当前活动状态
		const current = results.find((item: any) => item.accountId === props.account.id);
		if (current?.result?.ok && props.activity) {
			emits('signed', {
				...props.activity,
				signed: true,
				signedTime: Date.now(),
				signedMessage: current.result.message
			});
		}
		showMulti.value = false;
	} catch (e: any) {
		Message.error(String(e || '代签失败'));
	} finally {
		multiLoading.value = false;
	}
}
</script>

<style scoped lang="less">
.sign-dialog {
	display: flex;
	flex-direction: column;
	gap: 12px;
}

.sign-dialog__meta {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.sign-dialog__time {
	font-size: var(--fs-12);
	color: var(--text-tertiary);
	font-variant-numeric: tabular-nums;
}

.sign-dialog__field {
	display: flex;
	flex-direction: column;
	gap: 6px;

	label {
		font-size: var(--fs-12);
		color: var(--text-secondary);
	}
}

.sign-dialog__row {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.sign-dialog__hint {
	font-size: var(--fs-11);
	line-height: 1.6;
	color: var(--text-tertiary);
}

.sign-dialog__actions {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
	padding-top: 4px;
}

.sign-dialog__result {
	padding: 8px 10px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
	font-size: var(--fs-12);
	color: var(--text-secondary);
}

.captcha-box {
	display: flex;
	flex-direction: column;
	gap: 10px;
}

.captcha-images {
	position: relative;
	width: 300px;
	height: 150px;
	overflow: hidden;
	border-radius: 6px;
	background: var(--color-fill-2);
}

.captcha-image {
	width: 300px;
	height: 150px;
	object-fit: cover;
	display: block;
}

.captcha-cutout {
	position: absolute;
	top: 0;
	left: 0;
	height: 150px;
	pointer-events: none;
}

.multi-list {
	display: flex;
	flex-direction: column;
	gap: 8px;
	max-height: 260px;
	overflow: auto;
	margin-top: 10px;
}
</style>
