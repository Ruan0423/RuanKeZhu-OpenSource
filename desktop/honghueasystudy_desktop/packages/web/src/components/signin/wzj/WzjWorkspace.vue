<template>
	<div class="wzj-workspace">
		<div class="wzj-workspace__head">
			<div class="wzj-workspace__title">微助教签到</div>
			<a-tag
				v-if="currentAccount"
				:color="monitorStateColor(currentMonitorStatus)"
				size="small"
			>
				{{ monitorStateText(currentMonitorStatus) }}
			</a-tag>
			<span class="wzj-workspace__grow" />
			<template v-if="accounts.length && currentAccount">
				<a-select
					:model-value="currentOpenid"
					size="small"
					class="wzj-workspace__account"
					@change="selectAccount"
				>
					<a-option
						v-for="item in accounts"
						:key="item.openid"
						:value="item.openid"
					>
						{{ accountOptionLabel(item) }}
					</a-option>
				</a-select>
				<a-button
					size="small"
					:loading="loading"
					@click="reloadAccounts"
				>
					<template #icon><Icon type="refresh" /></template>
					刷新
				</a-button>
				<a-button
					size="small"
					@click="openLogs"
				>
					<template #icon><Icon type="receipt_long" /></template>
					日志
				</a-button>
				<a-button
					size="small"
					@click="openBind"
				>
					<template #icon><Icon type="person_add" /></template>
					绑定账号
				</a-button>
			</template>
			<a-button
				size="small"
				@click="tutorialVisible = true"
			>
				<template #icon><Icon type="help_outline" /></template>
				使用教程
			</a-button>
		</div>

		<div
			v-if="loading && !accounts.length"
			class="wzj-workspace__loading"
		>
			<a-spin />
			<span>正在读取微助教账号…</span>
		</div>

		<div
			v-else-if="!currentAccount || isBinding"
			class="wzj-card wzj-bind"
		>
			<div class="wzj-card__head">
				<span class="wzj-card__title">{{ accounts.length ? '更换微助教账号' : '绑定微助教' }}</span>
				<span class="wzj-card__grow" />
				<a-button
					type="text"
					size="small"
					@click="tutorialVisible = true"
				>
					获取方法
				</a-button>
			</div>
			<p class="wzj-bind__desc">
				粘贴微助教主页链接，识别账号后即可签到{{ accounts.length ? '；识别新账号后会切换为当前账号' : '' }}。
			</p>
			<a-textarea
				v-model="linkInput"
				:auto-size="{ minRows: 2, maxRows: 4 }"
				placeholder="粘贴微助教主页链接，通常以 https://v18.teachermate.cn/ 开头"
				:disabled="bindBusy"
			/>
			<a-alert
				v-if="bindError"
				type="error"
				class="wzj-bind__alert"
			>
				{{ bindError }}
			</a-alert>
			<div class="wzj-bind__actions">
				<a-button
					type="primary"
					:loading="bindBusy"
					:disabled="!linkInput.trim()"
					@click="bindAccount"
				>
					识别账号
				</a-button>
				<a-button @click="tutorialVisible = true">使用教程</a-button>
				<a-button
					v-if="accounts.length"
					@click="cancelBind"
				>
					取消
				</a-button>
			</div>
			<div class="wzj-bind__hint">
				主页链接有效期至少 4 小时；链接失效时请重新复制。首次使用建议先在测试课堂完整测试一遍。
			</div>
		</div>

		<template v-else>
			<div class="wzj-card wzj-account">
				<div class="wzj-account__head">
					<div class="wzj-account__main">
						<div class="wzj-account__title">{{ accountTitle }}</div>
						<div class="wzj-account__sub">{{ accountSubtitle }}</div>
						<div
							v-if="currentAccount.lastResult || currentAccount.lastSignTime"
							class="wzj-account__meta"
						>
							<span v-if="currentAccount.lastSignTime">
								最近签到：{{ formatDateTimeText(currentAccount.lastSignTime) }}
							</span>
							<span v-if="currentAccount.lastResult">{{ currentAccount.lastResult }}</span>
						</div>
					</div>
					<div class="wzj-account__actions">
						<a-button
							size="small"
							:disabled="bindBusy"
							@click="openBind"
						>
							更换账号
						</a-button>
						<a-button
							size="small"
							status="danger"
							@click="removeAccount(currentAccount)"
						>
							删除账号
						</a-button>
					</div>
				</div>
				<a-alert
					v-if="currentMonitorStatus.state === 'login_expired'"
					type="warning"
					class="wzj-account__alert"
				>
					主页链接已失效，请更换账号后重新识别。
				</a-alert>
			</div>

			<WzjLocationCard
				:account="currentAccount"
				@update:account="replaceAccount"
			/>

			<WzjMonitorCard
				:account="currentAccount"
				:status="currentMonitorStatus"
				:loading="monitorBusy"
				@start="startMonitor"
				@stop="stopMonitor"
			/>

			<WzjSignList
				:signs="signs"
				:loading="signsLoading"
				:account="currentAccount"
				@refresh="refreshSigns"
				@qr="onQrRequested"
				@result="onSignResult"
			/>

			<CloudMountCard
				platform="wzj"
				:account-id="currentAccount.openid"
				:can-start="hasValidCoord"
				:config-summary="cloudConfigSummary"
				:default-delay="currentAccount.delaySeconds || 10"
				:is-show-delay="true"
				title="云端挂载"
			/>
		</template>

		<a-modal
			v-model:visible="tutorialVisible"
			title="使用教程"
			:width="640"
			:footer="false"
			unmount-on-close
		>
			<div class="wzj-tutorial">
				<div class="wzj-tutorial__block">
					<h4>首次使用必看</h4>
					<p>
						第一次使用请先用自己的账号创建一个测试课堂，在测试课堂里发起签到并完整测试一遍，确认能够正常签到后，再用于正式课堂。
					</p>
				</div>
				<div class="wzj-tutorial__block">
					<h4>绑定与签到步骤</h4>
					<ol>
						<li>复制微助教主页链接，粘贴到输入框，点击「识别账号」。</li>
						<li>可直接输入教室经纬度，也可以点击「地图选点」搜索或点选位置，自动获取 GCJ-02 坐标。</li>
						<li>需要 GPS 签到时确认经纬度；普通签到可不填写。</li>
						<li>点击「开始监听」，显示「正在监听签到」后等待即可。</li>
					</ol>
				</div>
				<div class="wzj-tutorial__block">
					<h4>获取「微助教主页链接」</h4>
					<p><strong>电脑端（推荐）</strong></p>
					<ol>
						<li>打开电脑微信，进入「微助教」服务号，点击菜单里的「全部」。</li>
						<li>在打开的页面右上角点击「…」，选择「从浏览器打开」。</li>
						<li>在浏览器里点击地址栏，复制整条链接（通常以 https://v18.teachermate.cn/ 开头）。</li>
						<li>回到本页，把链接粘贴到「微助教主页链接」输入框，点击「识别账号」。</li>
					</ol>
					<p><strong>手机端</strong></p>
					<ol>
						<li>打开微信「微助教」服务号，点击「全部」。</li>
						<li>页面开始加载时，在加载完成前快速点击右上角「…」再点「复制链接」。加载完成后该按钮会消失，手速要快。</li>
						<li>回到本页，把链接粘贴到输入框并识别账号。</li>
					</ol>
					<div class="wzj-tutorial__warn">
						<strong>注意事项</strong>
						<p>
							1. 复制后不要再进入微助教的任何页面，否则链接会失效、需要重新复制；链接有效期至少 4 小时。
						</p>
						<p>2. 签到成功前不要关闭页面。</p>
						<p>3. GPS 或普通签到在任意浏览器打开均可；二维码签到建议在微信内打开。</p>
						<p>4. 本方法仅供便利使用，存在一定失效概率，请勿过度依赖。</p>
					</div>
				</div>
				<div class="wzj-tutorial__block">
					<h4>创建自己的测试课堂</h4>
					<ol>
						<li>
							电脑浏览器打开 https://www.teachermate.com.cn/user-login ，微信扫码登录。默认是教师端，不会继承学生端的数据。
						</li>
						<li>在课堂列表点击「添加课堂」。</li>
						<li>随便填写课堂名称和时间，点击「保存」。</li>
						<li>进入刚创建的课堂，点击「签到」发起一次签到，然后回到本页输入链接进行测试。</li>
					</ol>
					<div class="wzj-tutorial__warn">
						<strong>注意</strong>
						<p>测试完成后请及时停止监听或挂载，避免占用；确认测试课堂签到成功后再用于正式课堂。</p>
					</div>
				</div>
				<div class="wzj-tutorial__block">
					<h4>实时监听与云端自动监听</h4>
					<p>
						监听在本页面内每 10 秒检查一次签到，发现签到会自动提交；二维码签到会直接弹出二维码，请用微信扫码完成，或复制弹窗中的链接到微信打开。
					</p>
					<p>
						云端自动监听由服务器后台轮询，开启前需要填写有效的 GPS 坐标并由服务端保存；开启后可以直接关闭软件；重新打开软件即可查看状态。二维码签到请回到本页使用实时监听查看二维码。
					</p>
					<div class="wzj-tutorial__warn">
						<strong>注意</strong>
						<p>二维码签到不建议使用云端自动监听；二维码需要在现场用微信扫描，或复制弹窗中的链接到微信打开。</p>
					</div>
				</div>
				<div class="wzj-tutorial__actions">
					<a-button
						type="primary"
						size="small"
						@click="tutorialVisible = false"
					>
						我知道了
					</a-button>
				</div>
			</div>
		</a-modal>

		<a-drawer
			v-model:visible="logsVisible"
			title="签到日志"
			:width="440"
		>
			<div class="wzj-logs__head">
				<span class="wzj-logs__hint">最近 {{ logs.length }} 条</span>
				<a-button
					size="mini"
					:loading="logsLoading"
					@click="clearLogs"
				>
					清空
				</a-button>
			</div>
			<div class="wzj-logs">
				<div
					v-for="item in logs"
					:key="item.id"
					:class="['wzj-logs__item', item.level]"
				>
					<span class="wzj-logs__time">{{ formatLogTime(item.time) }}</span>
					<span class="wzj-logs__message">{{ item.message }}</span>
				</div>
				<div
					v-if="!logs.length"
					class="wzj-logs__hint"
				>
					暂无日志
				</div>
			</div>
		</a-drawer>

		<WzjQrDialog
			v-model:visible="qrVisible"
			:qr-url="qrUrl"
			:sign="qrSign"
			:error="qrError"
			:is-ended="qrIsEnded"
			@close="onQrClosed"
		/>
	</div>
</template>

<script setup lang="ts">
import { computed, onActivated, onMounted, onUnmounted, ref } from 'vue';
import { Message, Modal } from '@arco-design/web-vue';
import Icon from '../../Icon.vue';
import WzjLocationCard from './WzjLocationCard.vue';
import WzjMonitorCard from './WzjMonitorCard.vue';
import WzjSignList from './WzjSignList.vue';
import WzjQrDialog from './WzjQrDialog.vue';
import CloudMountCard from '../CloudMountCard.vue';
import { remote } from '../../../utils/remote';
import { electron } from '../../../utils/node';
import type {
	WzjAccountView,
	WzjActiveSign,
	WzjMonitorStatus,
	WzjQrEventPayload,
	WzjSignResult,
	WzjSigninLog,
	WzjStatusEventPayload
} from './types';
import {
	emptyMonitorStatus,
	errorText,
	formatCoordValue,
	formatDateTimeText,
	formatLogTime,
	isValidCoordinate,
	monitorStateColor,
	monitorStateText,
	signKey
} from './utils';

const { ipcRenderer } = electron;

const accounts = ref<WzjAccountView[]>([]);
const currentOpenid = ref('');
const loading = ref(false);
const bindBusy = ref(false);
const linkInput = ref('');
const bindError = ref('');
const isBinding = ref(false);
const signs = ref<WzjActiveSign[]>([]);
const signsLoading = ref(false);
const monitorBusy = ref(false);
const logsVisible = ref(false);
const logs = ref<WzjSigninLog[]>([]);
const logsLoading = ref(false);
const tutorialVisible = ref(false);
const qrVisible = ref(false);
const qrUrl = ref('');
const qrSign = ref<WzjActiveSign | null>(null);
const qrError = ref('');
const qrIsEnded = ref(false);
let signsSeq = 0;
let activatedOnce = false;
const notifiedExpired = new Set<string>();

const currentAccount = computed(() => accounts.value.find((item) => item.openid === currentOpenid.value) || null);
const currentMonitorStatus = computed<WzjMonitorStatus>(() => currentAccount.value?.monitor || emptyMonitorStatus());

const accountTitle = computed(() => {
	const account = currentAccount.value;
	if (!account) return '微助教账号';
	return [account.name, account.studentNumber, account.className].filter(Boolean).join(' · ') || '微助教账号';
});

const accountSubtitle = computed(() => {
	const account = currentAccount.value;
	if (!account) return '';
	return [account.collegeName, account.departmentName].filter(Boolean).join(' / ') || '未获取到学校信息';
});

const hasValidCoord = computed(() => {
	const account = currentAccount.value;
	if (!account) return false;
	return isValidCoordinate(account.latitude, account.longitude);
});

const cloudConfigSummary = computed(() => {
	const account = currentAccount.value;
	if (!account) return '';
	if (hasValidCoord.value) {
		return `GPS坐标：${formatCoordValue(account.latitude)}, ${formatCoordValue(account.longitude)}`;
	}
	return '未设置有效的 GPS 坐标，开启挂载前请先保存签到的 GPS 坐标';
});

function accountOptionLabel(account: WzjAccountView) {
	const name = account.name || '未命名';
	const extra = account.studentNumber || (account.openid ? account.openid.slice(0, 8) : '');
	return extra ? `${name}（${extra}）` : name;
}

function replaceAccount(view: WzjAccountView) {
	if (!view?.openid) return;
	const index = accounts.value.findIndex((item) => item.openid === view.openid);
	if (index >= 0) accounts.value[index] = view;
	else accounts.value.push(view);
}

function updateAccountMonitor(openid: string, status: WzjMonitorStatus) {
	const index = accounts.value.findIndex((item) => item.openid === openid);
	if (index >= 0) {
		accounts.value[index] = { ...accounts.value[index], monitor: status };
	}
}

async function fetchAccounts(isInitial = false) {
	if (isInitial) loading.value = true;
	try {
		const list = await remote.methods.call('signinWzjList');
		accounts.value = Array.isArray(list) ? list : [];
		if (!accounts.value.length) {
			currentOpenid.value = '';
			signs.value = [];
			signsSeq += 1;
			signsLoading.value = false;
			return;
		}
		if (!accounts.value.some((item) => item.openid === currentOpenid.value)) {
			currentOpenid.value = accounts.value[0].openid;
			await onAccountSwitched();
		}
	} catch (e: any) {
		if (isInitial) Message.error(errorText(e) || '读取微助教账号失败');
	} finally {
		if (isInitial) loading.value = false;
	}
}

async function reloadAccounts() {
	loading.value = true;
	try {
		await fetchAccounts(false);
		if (currentAccount.value) {
			await refreshCurrentMonitorStatus();
			await refreshSigns();
		}
	} finally {
		loading.value = false;
	}
}

async function refreshCurrentMonitorStatus() {
	const openid = currentOpenid.value;
	if (!openid) return;
	try {
		const status: WzjMonitorStatus = await remote.methods.call('signinWzjMonitorStatus', openid);
		if (status && openid === currentOpenid.value) updateAccountMonitor(openid, status);
	} catch (e: any) {
		void e;
	}
}

async function refreshSigns() {
	const openid = currentOpenid.value;
	if (!openid) {
		signs.value = [];
		return;
	}
	const seq = ++signsSeq;
	signsLoading.value = true;
	try {
		const list = await remote.methods.call('signinWzjActiveSigns', openid);
		if (seq !== signsSeq || openid !== currentOpenid.value) return;
		signs.value = Array.isArray(list) ? list : [];
	} catch (e: any) {
		if (seq !== signsSeq || openid !== currentOpenid.value) return;
		Message.error(errorText(e) || '刷新当前签到失败');
	} finally {
		if (seq === signsSeq) signsLoading.value = false;
	}
}

async function onAccountSwitched() {
	signsSeq += 1;
	signs.value = [];
	signsLoading.value = false;
	isBinding.value = false;
	bindError.value = '';
	if (qrVisible.value) onQrClosed();
	await refreshCurrentMonitorStatus();
	await refreshSigns();
}

function selectAccount(value: any) {
	const openid = value === undefined || value === null ? '' : String(value);
	if (!openid || openid === currentOpenid.value) return;
	currentOpenid.value = openid;
	void onAccountSwitched();
}

function openBind() {
	linkInput.value = '';
	bindError.value = '';
	isBinding.value = true;
}

function cancelBind() {
	isBinding.value = false;
	bindError.value = '';
}

async function bindAccount() {
	if (bindBusy.value) return;
	const link = linkInput.value.trim();
	if (!link) {
		Message.warning('请粘贴微助教主页链接');
		return;
	}
	bindBusy.value = true;
	bindError.value = '';
	try {
		const view: WzjAccountView = await remote.methods.call('signinWzjBind', link);
		if (!view || !view.openid) throw new Error('识别成功但没有返回账号信息');
		replaceAccount(view);
		currentOpenid.value = view.openid;
		linkInput.value = '';
		isBinding.value = false;
		notifiedExpired.delete(view.openid);
		Message.success('账号识别成功');
		await onAccountSwitched();
		await fetchAccounts(false);
	} catch (e: any) {
		const message = errorText(e) || '识别账号失败';
		bindError.value = message;
		Message.error(message);
	} finally {
		bindBusy.value = false;
	}
}

function removeAccount(account: WzjAccountView) {
	if (!account) return;
	Modal.confirm({
		title: '删除微助教账号',
		content: `确定删除「${account.name || '微助教账号'}」吗？会同时删除该账号的签到设置、常用坐标与日志。`,
		okText: '删除',
		cancelText: '取消',
		onOk: async () => {
			try {
				const list = await remote.methods.call('signinWzjRemove', account.openid);
				accounts.value = Array.isArray(list) ? list : [];
				notifiedExpired.delete(account.openid);
				if (account.openid === currentOpenid.value && qrVisible.value) onQrClosed();
				if (!accounts.value.length) {
					currentOpenid.value = '';
					signsSeq += 1;
					signs.value = [];
					signsLoading.value = false;
					Message.success('账号已删除');
					return;
				}
				if (!accounts.value.some((item) => item.openid === currentOpenid.value)) {
					currentOpenid.value = accounts.value[0].openid;
					await onAccountSwitched();
				} else {
					await refreshCurrentMonitorStatus();
					await refreshSigns();
				}
				Message.success('账号已删除');
			} catch (e: any) {
				Message.error(errorText(e) || '删除账号失败');
			}
		}
	});
}

async function startMonitor() {
	const account = currentAccount.value;
	if (!account || monitorBusy.value) return;
	monitorBusy.value = true;
	try {
		notifiedExpired.delete(account.openid);
		const status: WzjMonitorStatus = await remote.methods.call('signinWzjStartMonitor', account.openid);
		if (status) updateAccountMonitor(account.openid, status);
		if (status && (status.state === 'login_expired' || status.state === 'error')) {
			Message.warning(status.message || '启动监听失败');
		} else {
			Message.success(status?.message || '已开始监听');
		}
		await fetchAccounts(false);
		await refreshCurrentMonitorStatus();
		await refreshSigns();
	} catch (e: any) {
		Message.error(errorText(e) || '启动监听失败');
	} finally {
		monitorBusy.value = false;
	}
}

async function stopMonitor() {
	const account = currentAccount.value;
	if (!account || monitorBusy.value) return;
	monitorBusy.value = true;
	try {
		const status: WzjMonitorStatus = await remote.methods.call('signinWzjStopMonitor', account.openid);
		if (status) updateAccountMonitor(account.openid, status);
		Message.info('已停止监听');
		await fetchAccounts(false);
		await refreshCurrentMonitorStatus();
	} catch (e: any) {
		Message.error(errorText(e) || '停止监听失败');
	} finally {
		monitorBusy.value = false;
	}
}

function onSignResult(payload: { sign: WzjActiveSign; result: WzjSignResult }) {
	if (!payload?.result) return;
	if (payload.result.isSuccess && currentAccount.value) {
		replaceAccount({
			...currentAccount.value,
			lastSignTime: Date.now(),
			lastResult: payload.result.message
		});
	}
	void fetchAccounts(false);
	void refreshSigns();
}

function onQrRequested(sign: WzjActiveSign) {
	const isSameSign = Boolean(qrSign.value && signKey(qrSign.value) === signKey(sign));
	if (!isSameSign) {
		qrUrl.value = '';
		qrError.value = '';
		qrIsEnded.value = false;
	}
	qrSign.value = sign;
	qrVisible.value = true;
}

async function stopQrSubscription() {
	try {
		await remote.methods.call('signinWzjStopQr');
	} catch (e: any) {
		void e;
	}
}

function onQrClosed() {
	qrVisible.value = false;
	qrUrl.value = '';
	qrError.value = '';
	qrIsEnded.value = false;
	qrSign.value = null;
	void stopQrSubscription();
}

async function loadLogs() {
	logsLoading.value = true;
	try {
		const result = await remote.methods.call('signinWzjLogs', currentOpenid.value || undefined, 100);
		logs.value = Array.isArray(result) ? result.slice().reverse() : [];
	} catch (e: any) {
		Message.error(errorText(e) || '读取日志失败');
	} finally {
		logsLoading.value = false;
	}
}

async function openLogs() {
	logsVisible.value = true;
	await loadLogs();
}

async function clearLogs() {
	if (logsLoading.value) return;
	logsLoading.value = true;
	try {
		await remote.methods.call('signinWzjClearLogs', currentOpenid.value || undefined);
		Message.success('日志已清空');
	} catch (e: any) {
		Message.error(errorText(e) || '清空日志失败');
	} finally {
		logsLoading.value = false;
	}
	await loadLogs();
}

function handleStatusEvent(_event: any, payload: WzjStatusEventPayload) {
	if (!payload?.openid || !payload?.status) return;
	const index = accounts.value.findIndex((item) => item.openid === payload.openid);
	const previous = index >= 0 ? accounts.value[index] : null;
	if (index >= 0 && previous) {
		accounts.value[index] = { ...previous, monitor: payload.status };
	}
	if (payload.openid !== currentOpenid.value) return;
	if (payload.status.state === 'login_expired') {
		if (!notifiedExpired.has(payload.openid)) {
			notifiedExpired.add(payload.openid);
			Message.warning(payload.status.message || '主页链接已失效，请重新识别账号');
		}
	} else if (payload.status.state === 'listening') {
		notifiedExpired.delete(payload.openid);
	}
	if (previous && payload.status.signCount > (previous.monitor?.signCount || 0)) {
		void refreshSigns();
		void fetchAccounts(false);
	}
}

function handleQrEvent(_event: any, payload: WzjQrEventPayload) {
	if (!payload) return;
	if (payload.openid && currentOpenid.value && payload.openid !== currentOpenid.value) return;
	if (payload.sign) qrSign.value = payload.sign;
	if (payload.qrUrl !== undefined) {
		qrUrl.value = payload.qrUrl || '';
		if (payload.qrUrl) {
			qrError.value = '';
			if (payload.isEnded === undefined) qrIsEnded.value = false;
			qrVisible.value = true;
		}
	}
	if (payload.error !== undefined) {
		qrError.value = payload.error || '';
		if (payload.error) {
			qrVisible.value = true;
			Message.error(payload.error);
		}
	}
	if (payload.isEnded !== undefined) qrIsEnded.value = !!payload.isEnded;
	if (payload.isEnded && !qrUrl.value) Message.info('二维码订阅已结束，请重新获取');
}

function handleChangedEvent() {
	void fetchAccounts(false);
}

function offIpc(channel: string, handler: (...args: any[]) => void) {
	const renderer: any = ipcRenderer;
	if (typeof renderer?.removeListener === 'function') renderer.removeListener(channel, handler);
}

onMounted(() => {
	ipcRenderer.on('signin:wzj-status', handleStatusEvent);
	ipcRenderer.on('signin:wzj-qr', handleQrEvent);
	ipcRenderer.on('signin:wzj-changed', handleChangedEvent);
	void fetchAccounts(true);
});

onActivated(() => {
	if (activatedOnce) void fetchAccounts(false);
	else activatedOnce = true;
});

onUnmounted(() => {
	offIpc('signin:wzj-status', handleStatusEvent);
	offIpc('signin:wzj-qr', handleQrEvent);
	offIpc('signin:wzj-changed', handleChangedEvent);
	if (qrVisible.value) void stopQrSubscription();
});
</script>

<style scoped lang="less">
.wzj-workspace {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

.wzj-workspace__head {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.wzj-workspace__title {
	font-size: var(--fs-15);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.wzj-workspace__grow {
	flex: 1;
}

.wzj-workspace__account {
	width: 230px;
}

.wzj-workspace__loading {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 10px;
	padding: 80px 20px;
	color: var(--text-tertiary);
	font-size: var(--fs-12);
}

.wzj-card {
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
	margin-bottom: 10px;
}

.wzj-card__title {
	font-size: var(--fs-14);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.wzj-card__grow {
	flex: 1;
}

.wzj-bind {
	display: flex;
	flex-direction: column;
	gap: 10px;
}

.wzj-bind .wzj-card__head {
	margin-bottom: 0;
}

.wzj-bind__desc {
	margin: 0;
	font-size: var(--fs-12);
	color: var(--text-secondary);
	line-height: 1.6;
}

.wzj-bind__alert {
	margin: 0;
}

.wzj-bind__actions {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.wzj-bind__hint {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
	line-height: 1.5;
}

.wzj-account {
	display: flex;
	flex-direction: column;
	gap: 10px;
}

.wzj-account__head {
	display: flex;
	align-items: center;
	gap: 12px;
	flex-wrap: wrap;
}

.wzj-account__main {
	display: flex;
	flex-direction: column;
	gap: 3px;
	flex: 1;
	min-width: 0;
}

.wzj-account__title {
	font-size: var(--fs-14);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
	word-break: break-all;
}

.wzj-account__sub {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
	line-height: 1.5;
}

.wzj-account__meta {
	display: flex;
	align-items: center;
	gap: 10px;
	flex-wrap: wrap;
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.wzj-account__actions {
	display: flex;
	align-items: center;
	gap: 8px;
	flex: 0 0 auto;
}

.wzj-account__alert {
	margin: 0;
}

.wzj-tutorial {
	display: flex;
	flex-direction: column;
	gap: 14px;
	max-height: 60vh;
	overflow-y: auto;
	padding-right: 4px;
}

.wzj-tutorial__block {
	display: flex;
	flex-direction: column;
	gap: 6px;

	h4 {
		margin: 0;
		font-size: var(--fs-13);
		font-weight: var(--fw-semibold);
		color: var(--text-primary);
	}

	p {
		margin: 0;
		font-size: var(--fs-12);
		line-height: 1.7;
		color: var(--text-secondary);
	}

	ol {
		margin: 0;
		padding-left: 20px;
		font-size: var(--fs-12);
		line-height: 1.7;
		color: var(--text-secondary);
	}
}

.wzj-tutorial__warn {
	padding: 10px 12px;
	border-radius: var(--r-sm);
	background: rgba(var(--orange-6), 0.1);
	border: 1px solid rgba(var(--orange-6), 0.25);

	strong {
		display: block;
		margin-bottom: 4px;
		font-size: var(--fs-12);
		color: rgb(var(--orange-6));
	}

	p {
		margin: 0;
		font-size: var(--fs-12);
		line-height: 1.7;
		color: var(--text-secondary);
	}
}

.wzj-tutorial__actions {
	display: flex;
	justify-content: flex-end;
}

.wzj-logs__head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	margin-bottom: 10px;
}

.wzj-logs__hint {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.wzj-logs {
	display: flex;
	flex-direction: column;
	gap: 6px;
	max-height: calc(100vh - 140px);
	overflow: auto;
}

.wzj-logs__item {
	display: flex;
	gap: 8px;
	font-size: var(--fs-12);
	line-height: 1.5;
	color: var(--text-secondary);
}

.wzj-logs__time {
	color: var(--text-tertiary);
	font-variant-numeric: tabular-nums;
	white-space: nowrap;
}

.wzj-logs__item.success .wzj-logs__message {
	color: rgb(var(--green-6));
}

.wzj-logs__item.warn .wzj-logs__message {
	color: rgb(var(--orange-6));
}

.wzj-logs__item.error .wzj-logs__message {
	color: rgb(var(--red-6));
}
</style>
