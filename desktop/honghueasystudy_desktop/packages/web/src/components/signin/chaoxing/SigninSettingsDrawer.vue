<template>
	<a-drawer
		:visible="open"
		:width="560"
		title="签到设置"
		unmount-on-close
		@cancel="open = false"
	>
		<a-tabs
			v-model:active-key="activeTab"
			class="settings-tabs"
		>
			<a-tab-pane
				key="auto"
				title="自动签到"
			>
				<div class="form-grid">
					<div class="form-item span-2">
						<label>自动签到</label>
						<div class="row-inline">
							<a-switch
								:model-value="config.autoSign"
								size="small"
								@change="(value) => toggleSetting('autoSign', value)"
							/>
							<span class="hint">
								{{ config.autoSign ? '监听期间检测到签到会自动提交' : '关闭：只检测提醒，手动签到不受影响' }}
							</span>
						</div>
					</div>
					<div class="form-item">
						<label>轮询间隔（秒）</label>
						<a-input-number
							v-model="config.interval"
							:min="10"
							:max="600"
							size="small"
						/>
					</div>
					<div class="form-item">
						<label>监听时长（分钟，0 不限）</label>
						<a-input-number
							v-model="config.duration"
							:min="0"
							:max="1440"
							size="small"
						/>
					</div>
					<div class="form-item">
						<label>检测后延迟（秒）</label>
						<a-input-number
							v-model="config.delay"
							:min="0"
							:max="60"
							size="small"
						/>
					</div>
					<div class="form-item">
						<label>IM 实时监听</label>
						<a-switch
							:model-value="config.im"
							size="small"
							@change="(value) => toggleSetting('im', value)"
						/>
					</div>
				</div>
				<div class="actions">
					<a-button
						type="primary"
						size="small"
						:loading="saving"
						@click="saveConfig"
					>
						保存
					</a-button>
					<span class="hint">监听开关在顶部账号旁；这里保存的是监听行为。</span>
				</div>
			</a-tab-pane>

			<a-tab-pane
				key="location"
				title="定位与地图"
			>
				<div class="form-grid">
					<div class="form-item span-2">
						<label>位置地址（位置 / 二维码签到使用）</label>
						<div class="row-inline">
							<a-input
								v-model="config.address"
								size="small"
								placeholder="例如：北京市朝阳区xx路xx号"
								class="grow"
							/>
							<a-button
								size="small"
								type="primary"
								@click="openPicker('main')"
							>
								地图选点
							</a-button>
						</div>
					</div>
					<div class="form-item">
						<label>经度</label>
						<a-input
							v-model="config.lon"
							size="small"
							placeholder="116.397428"
						/>
					</div>
					<div class="form-item">
						<label>纬度</label>
						<a-input
							v-model="config.lat"
							size="small"
							placeholder="39.90923"
						/>
					</div>
					<div class="form-item span-2">
						<div class="hint">
							超星按经纬度与老师设置的签到点算距离，坐标必须落在允许范围内。地图选点支持
							BD-09 / GCJ-02 / WGS-84 三种坐标系，默认 BD-09；提示超出范围时会自动收紧偏移并尝试备用位置。提交前会在选中点位附近加入米级随机偏移，避免固定坐标被识别。
						</div>
					</div>
					<div class="form-item span-2">
						<label>备用位置（主地址留空或超范围时依次尝试）</label>
						<div
							v-for="(item, index) in config.presetAddress"
							:key="index"
							class="preset-row"
						>
							<a-input
								v-model="item.lon"
								size="small"
								placeholder="经度"
								class="coord"
							/>
							<a-input
								v-model="item.lat"
								size="small"
								placeholder="纬度"
								class="coord"
							/>
							<a-input
								v-model="item.address"
								size="small"
								placeholder="详细地址"
								class="grow"
							/>
							<a-button
								size="mini"
								type="primary"
								@click="openPicker(index)"
							>
								选点
							</a-button>
							<a-button
								size="mini"
								status="danger"
								@click="config.presetAddress.splice(index, 1)"
							>
								删除
							</a-button>
						</div>
						<a-button
							size="mini"
							@click="config.presetAddress.push({ lon: '', lat: '', address: '', altitude: '0' })"
						>
							添加位置
						</a-button>
					</div>
				</div>
				<div class="actions">
					<a-button
						type="primary"
						size="small"
						:loading="saving"
						@click="saveConfig"
					>
						保存
					</a-button>
				</div>
			</a-tab-pane>

			<a-tab-pane
				key="face"
				title="人脸识别"
			>
				<div class="face-section">
					<div class="face-section__head">
						<span>我的人脸照片</span>
						<span class="hint">最多 {{ faces?.max || 5 }} 张，签到时随机选用</span>
					</div>
					<div
						v-if="faceLoadError"
						class="hint"
					>
						人脸列表读取失败：{{ faceLoadError }}
					</div>
					<div class="face-grid">
						<div
							v-for="objectId in faces?.objectIds || []"
							:key="objectId"
							class="face-item"
						>
							<img
								v-if="faceImages[objectId]"
								:src="faceImages[objectId]"
								alt="人脸照片"
							/>
							<div
								v-else
								class="face-item__placeholder"
							>
								<Icon type="face" />
							</div>
							<span
								v-if="faceErrors[objectId]"
								class="face-item__error"
								:title="faceErrors[objectId]"
							>
								预览加载失败
							</span>
							<a-button
								class="face-item__remove"
								size="mini"
								status="danger"
								@click="removeFace(objectId)"
							>
								删除
							</a-button>
						</div>
						<button
							v-if="(faces?.objectIds.length || 0) < (faces?.max || 5)"
							class="face-add"
							type="button"
							:disabled="faceBusy"
							@click="addFace"
						>
							<Icon :type="faceBusy ? 'sync' : 'add_a_photo'" />
							<span>{{ faceBusy ? '上传中…' : '添加照片' }}</span>
						</button>
					</div>
					<div class="hint">
						照片会先上传到学习通云盘再参与签到；建议多传几张，避免同一张图长期复用被判定异常。
					</div>
				</div>

				<div class="face-section">
					<div class="face-section__head">
						<span>学习通服务端已存人脸</span>
					</div>
					<div
						v-if="faceLoadError"
						class="hint"
					>
						人脸列表读取失败：{{ faceLoadError }}
					</div>
					<div
						v-else-if="faces?.storedObjectId"
						class="face-stored"
					>
						<img
							v-if="faceImages[faces.storedObjectId]"
							:src="faceImages[faces.storedObjectId]"
							alt="服务端人脸"
						/>
						<div
							v-else
							class="face-item__placeholder"
						>
							<Icon type="face" />
						</div>
						<span class="hint">
							{{ faceErrors[faces.storedObjectId] ? '预览加载失败，但签到仍可使用这张人脸。' : '没有本地照片时，可以回退使用这张人脸。' }}
						</span>
					</div>
					<div
						v-else-if="faces?.storedError"
						class="hint"
					>
						读取服务端人脸失败：{{ faces.storedError }}
					</div>
					<div
						v-else
						class="hint"
					>
						服务端没有检测到已存人脸。
					</div>
					<div class="row-inline">
						<a-switch
							:model-value="config.useStoredFace"
							size="small"
							@change="toggleStoredFace"
						/>
						<span class="hint">本地照片用完后允许使用服务端已存人脸</span>
					</div>
				</div>
			</a-tab-pane>

			<a-tab-pane
				key="photo"
				title="拍照与二维码"
			>
				<div class="form-grid">
					<div class="form-item span-2">
						<label>拍照签到图片</label>
						<div class="row-inline">
							<a-input
								v-model="config.photoPath"
								size="small"
								placeholder="本地图片绝对路径"
								class="grow"
							/>
							<a-button
								size="small"
								@click="choosePhoto"
							>
								选择图片
							</a-button>
						</div>
					</div>
					<div class="form-item">
						<label>默认拍照方式</label>
						<a-radio-group
							v-model="config.photoMode"
							size="small"
							type="button"
						>
							<a-radio value="click">直接点击</a-radio>
							<a-radio value="image">上传图片</a-radio>
						</a-radio-group>
					</div>
					<div class="form-item span-2">
						<label>二维码 enc（二维码签到兜底）</label>
						<a-input
							v-model="config.qrcodeEnc"
							size="small"
							placeholder="从二维码链接中提取 enc 参数"
						/>
					</div>
				</div>
				<div class="actions">
					<a-button
						type="primary"
						size="small"
						:loading="saving"
						@click="saveConfig"
					>
						保存
					</a-button>
				</div>
			</a-tab-pane>

			<a-tab-pane
				key="device"
				title="设备与伪装"
			>
				<a-alert
					type="warning"
					class="device-alert"
				>
					修改机型、包名或 UA 会改变学习通看到的上报设备；教师端可能提示「更换了签到设备」。不确定时点「恢复随机设备」。
				</a-alert>
				<div class="form-grid">
					<div class="form-item span-2">
						<label>设备码（deviceCode）</label>
						<div class="row-inline">
							<a-input
								v-model="deviceForm.deviceCode"
								size="small"
								class="grow"
							/>
							<a-button
								size="small"
								:loading="deviceBusy"
								@click="resetDeviceCode"
							>
								随机重置
							</a-button>
						</div>
					</div>
					<div class="form-item">
						<label>uniqueId</label>
						<a-input
							v-model="deviceForm.uniqueId"
							size="small"
						/>
					</div>
					<div class="form-item">
						<label>机型</label>
						<a-input
							v-model="deviceForm.deviceModel"
							size="small"
						/>
					</div>
					<div class="form-item span-2">
						<label>客户端包名</label>
						<a-input
							v-model="deviceForm.packageName"
							size="small"
						/>
					</div>
					<div class="form-item span-2">
						<label>User-Agent</label>
						<a-textarea
							v-model="deviceForm.ua"
							:auto-size="{ minRows: 3, maxRows: 5 }"
							@input="uaDirty = true"
						/>
						<div class="hint">
							手动修改后会保留自定义 UA；清空后保存会按当前机型重新生成。
						</div>
					</div>
					<div class="form-item span-2">
						<div class="row-inline">
							<a-switch
								v-model="spoofClient"
								size="small"
							/>
							<span class="hint">
								客户端特征伪装：签到请求使用手机端 UA，并让 useragent 与 appType=15 保持一致。登录与课程查询仍用桌面 UA。
							</span>
						</div>
					</div>
				</div>
				<div class="actions">
					<a-button
						type="primary"
						size="small"
						:loading="deviceBusy"
						@click="saveDevice"
					>
						保存设备信息
					</a-button>
					<a-button
						size="small"
						:loading="deviceBusy"
						@click="resetDeviceProfile"
					>
						恢复随机设备
					</a-button>
				</div>
			</a-tab-pane>

			<a-tab-pane
				key="account"
				title="账号与学校"
			>
				<div class="form-grid">
					<div class="form-item span-2">
						<label>学校 / 单位</label>
						<a-select
							v-if="fidList.length > 1"
							:model-value="currentFid"
							size="small"
							@change="changeFid"
						>
							<a-option
								v-for="item in fidList"
								:key="item.fid"
								:value="item.fid"
							>
								{{ item.name }}
							</a-option>
						</a-select>
						<span
							v-else
							class="hint"
						>
							{{ fidList[0]?.name || '未读取到学校信息' }}
						</span>
					</div>
					<div class="form-item span-2">
						<label>账号</label>
						<span class="hint">{{ account.name || '未命名' }}（{{ account.phone }}）</span>
					</div>
				</div>
				<div class="actions">
					<a-button
						size="small"
						:loading="accountBusy"
						@click="refreshIdentity"
					>
						刷新账号信息
					</a-button>
					<a-button
						size="small"
						status="danger"
						@click="removeAccount"
					>
						删除账号
					</a-button>
				</div>
			</a-tab-pane>
		</a-tabs>

		<LocationPicker
			:visible="showPicker"
			:lon="pickerLon"
			:lat="pickerLat"
			:address="pickerAddress"
			@update:visible="showPicker = $event"
			@confirm="onPickLocation"
		/>
	</a-drawer>
</template>

<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { Message, Modal } from '@arco-design/web-vue';
import type { SigninAccountView, SigninDeviceView, SigninFaceView } from '@honghu-desktop/app';
import Icon from '../../Icon.vue';
import LocationPicker from '../LocationPicker.vue';
import { remote } from '../../../utils/remote';
import { store } from '../../../store';
import type { CoordSystem } from '../../../utils/coord';

const props = defineProps<{
	visible: boolean;
	account: SigninAccountView;
}>();

const emits = defineEmits<{
	(e: 'update:visible', value: boolean): void;
	(e: 'updated', account: SigninAccountView): void;
	(e: 'removed'): void;
}>();

const open = computed({
	get: () => props.visible,
	set: (value) => emits('update:visible', value)
});

const activeTab = ref('auto');
const saving = ref(false);
const faceBusy = ref(false);
const deviceBusy = ref(false);
const accountBusy = ref(false);
const showPicker = ref(false);
const pickerTarget = ref<'main' | number>('main');

const config = reactive({
	interval: 30,
	duration: 240,
	delay: 5,
	im: true,
	autoSign: false,
	captchaAuto: false,
	useStoredFace: true,
	lon: '',
	lat: '',
	address: '',
	presetAddress: [] as Array<{ lon: string; lat: string; address: string; altitude?: string }>,
	photoPath: '',
	photoMode: 'click' as 'click' | 'image',
	qrcodeEnc: ''
});

const faces = ref<SigninFaceView | null>(null);
const faceImages = reactive<Record<string, string>>({});
const faceErrors = reactive<Record<string, string>>({});
const faceLoadError = ref('');
const device = ref<SigninDeviceView | null>(null);
const deviceForm = reactive({ deviceCode: '', uniqueId: '', deviceModel: '', packageName: '', ua: '' });
const uaDirty = ref(false);
const spoofClient = computed({
	get: () => store.render.setting.signin.spoofClient,
	set: (value: boolean) => {
		store.render.setting.signin.spoofClient = value;
	}
});

const fidList = computed(() => props.account.cookies.fidList || []);
const currentFid = computed(() => props.account.cookies.configuredFid || props.account.cookies.fid || '');

const pickerLon = computed(() => {
	if (pickerTarget.value === 'main') return config.lon;
	return config.presetAddress[pickerTarget.value]?.lon || '';
});
const pickerLat = computed(() => {
	if (pickerTarget.value === 'main') return config.lat;
	return config.presetAddress[pickerTarget.value]?.lat || '';
});
const pickerAddress = computed(() => {
	if (pickerTarget.value === 'main') return config.address;
	return config.presetAddress[pickerTarget.value]?.address || '';
});

function syncConfig(account: SigninAccountView) {
	const source = account.config;
	config.interval = source.interval;
	config.duration = source.duration;
	config.delay = source.delay;
	config.im = !!source.im;
	config.autoSign = !!source.autoSign;
	config.captchaAuto = !!source.captchaAuto;
	config.useStoredFace = source.useStoredFace !== false;
	config.lon = source.address?.lon || '';
	config.lat = source.address?.lat || '';
	config.address = source.address?.address || '';
	config.presetAddress = (source.presetAddress || []).map((item) => ({
		lon: item.lon || '',
		lat: item.lat || '',
		address: item.address || '',
		altitude: item.altitude || '0'
	}));
	config.photoPath = source.photoPath || '';
	config.photoMode = source.photoMode === 'image' ? 'image' : 'click';
	config.qrcodeEnc = source.qrcodeEnc || '';
}

function syncDeviceForm(value: SigninDeviceView) {
	deviceForm.deviceCode = value.deviceCode;
	deviceForm.uniqueId = value.uniqueId;
	deviceForm.deviceModel = value.deviceModel;
	deviceForm.packageName = value.packageName;
	deviceForm.ua = value.ua;
	uaDirty.value = false;
}

async function load() {
	syncConfig(props.account);
	await Promise.all([loadFaces(), loadDevice()]);
}

async function loadFaces() {
	faceBusy.value = true;
	faceLoadError.value = '';
	try {
		faces.value = await remote.methods.call('signinListFaces', props.account.id);
		const ids = [...faces.value.objectIds, faces.value.storedObjectId].filter(Boolean);
		await Promise.all(
			ids.map(async (objectId) => {
				if (faceImages[objectId]) return;
				try {
					faceImages[objectId] = await remote.methods.call('signinGetFaceImage', objectId);
					delete faceErrors[objectId];
				} catch (e: any) {
					// 单张缩略图失败不影响签到，但要告诉用户预览为什么是空的
					faceErrors[objectId] = String(e?.message || e || '预览加载失败');
				}
			})
		);
	} catch (e: any) {
		faceLoadError.value = String(e?.message || e || '读取人脸照片失败');
		Message.error(faceLoadError.value);
	} finally {
		faceBusy.value = false;
	}
}

async function loadDevice() {
	try {
		device.value = await remote.methods.call('signinGetDevice', props.account.id);
		syncDeviceForm(device.value);
	} catch (e: any) {
		Message.error(String(e || '读取设备信息失败'));
	}
}

/**
 * 把主进程的最新账号视图同步给工作台
 *
 * 这里刻意不再 syncConfig：人脸/设备类操作成功后刷新账号，不能把其他页签
 * 尚未保存的输入（定位、轮询间隔等）静默重置。
 */
async function refreshAccount() {
	try {
		const list = await remote.methods.call('signinList');
		const view = list.find((item) => item.id === props.account.id);
		if (view) emits('updated', view);
	} catch {
		/* 操作本身已成功，刷新失败不改变结果提示 */
	}
}

async function saveConfig() {
	saving.value = true;
	try {
		const view = await remote.methods.call('signinUpdateConfig', props.account.id, {
			interval: config.interval,
			duration: config.duration,
			delay: config.delay,
			im: config.im,
			autoSign: config.autoSign,
			captchaAuto: config.captchaAuto,
			useStoredFace: config.useStoredFace,
			photoPath: config.photoPath,
			photoMode: config.photoMode,
			qrcodeEnc: config.qrcodeEnc,
			address: {
				lon: config.lon,
				lat: config.lat,
				address: config.address,
				altitude: '0'
			},
			presetAddress: config.presetAddress.map((item) => ({
				lon: String(item.lon || ''),
				lat: String(item.lat || ''),
				address: String(item.address || ''),
				altitude: '0'
			}))
		});
		if (view) {
			emits('updated', view);
			syncConfig(view);
		}
		Message.success('设置已保存');
	} catch (e: any) {
		Message.error(String(e || '保存失败'));
	} finally {
		saving.value = false;
	}
}

/** 开关类设置即时保存，避免用户以为已生效但关闭抽屉后丢失 */
async function toggleSetting(key: 'autoSign' | 'im', value: any) {
	const next = !!value;
	(config as any)[key] = next;
	try {
		const view = await remote.methods.call('signinUpdateConfig', props.account.id, { [key]: next });
		if (view) emits('updated', view);
	} catch (e: any) {
		(config as any)[key] = !next;
		Message.error(String(e || '保存失败'));
	}
}

async function toggleStoredFace(value: any) {
	config.useStoredFace = !!value;
	try {
		const view = await remote.methods.call('signinUpdateConfig', props.account.id, {
			useStoredFace: config.useStoredFace
		});
		if (view) emits('updated', view);
	} catch (e: any) {
		config.useStoredFace = !config.useStoredFace;
		Message.error(String(e || '保存失败'));
	}
}

async function addFace() {
	faceBusy.value = true;
	try {
		const view = await remote.methods.call('signinAddFace', props.account.id);
		if (!view) return;
		faces.value = view;
		await loadFaces();
		await refreshAccount();
		Message.success('已添加人脸照片');
	} catch (e: any) {
		Message.error(String(e || '添加人脸照片失败'));
	} finally {
		faceBusy.value = false;
	}
}

async function removeFace(objectId: string) {
	faceBusy.value = true;
	try {
		faces.value = await remote.methods.call('signinRemoveFace', props.account.id, objectId);
		await refreshAccount();
	} catch (e: any) {
		Message.error(String(e || '删除人脸照片失败'));
	} finally {
		faceBusy.value = false;
	}
}

async function choosePhoto() {
	try {
		const filePath = await remote.methods.call('signinChoosePhoto');
		if (filePath) {
			config.photoPath = filePath;
			await saveConfig();
		}
	} catch (e: any) {
		Message.error(String(e || '选择图片失败'));
	}
}

function openPicker(target: 'main' | number) {
	pickerTarget.value = target;
	showPicker.value = true;
}

function onPickLocation(value: { lon: string; lat: string; system: CoordSystem; address?: string }) {
	if (pickerTarget.value === 'main') {
		config.lon = value.lon;
		config.lat = value.lat;
		if (value.address) config.address = value.address;
		return;
	}
	const item = config.presetAddress[pickerTarget.value];
	if (item) {
		item.lon = value.lon;
		item.lat = value.lat;
		if (value.address) item.address = value.address;
	}
}

async function saveDevice() {
	deviceBusy.value = true;
	try {
		const patch: Partial<SigninDeviceView> = {
			deviceCode: deviceForm.deviceCode,
			uniqueId: deviceForm.uniqueId,
			deviceModel: deviceForm.deviceModel,
			packageName: deviceForm.packageName
		};
		if (uaDirty.value) patch.ua = deviceForm.ua;
		device.value = await remote.methods.call('signinUpdateDevice', props.account.id, patch);
		syncDeviceForm(device.value);
		await refreshAccount();
		Message.success('设备信息已保存');
	} catch (e: any) {
		Message.error(String(e || '保存设备信息失败'));
	} finally {
		deviceBusy.value = false;
	}
}

async function resetDeviceCode() {
	deviceBusy.value = true;
	try {
		device.value = await remote.methods.call('signinResetDeviceCode', props.account.id);
		syncDeviceForm(device.value);
		await refreshAccount();
		Message.success('设备码已重置');
	} catch (e: any) {
		Message.error(String(e || '重置设备码失败'));
	} finally {
		deviceBusy.value = false;
	}
}

async function resetDeviceProfile() {
	deviceBusy.value = true;
	try {
		device.value = await remote.methods.call('signinResetDeviceProfile', props.account.id);
		syncDeviceForm(device.value);
		await refreshAccount();
		Message.success('已恢复随机设备');
	} catch (e: any) {
		Message.error(String(e || '恢复随机设备失败'));
	} finally {
		deviceBusy.value = false;
	}
}

async function changeFid(value: any) {
	const fid = String(value || '');
	if (!fid) return;
	accountBusy.value = true;
	try {
		const view = await remote.methods.call('signinChangeFid', props.account.id, fid);
		if (view) emits('updated', view);
		Message.success('已切换学校');
	} catch (e: any) {
		Message.error(String(e || '切换学校失败'));
	} finally {
		accountBusy.value = false;
	}
}

async function refreshIdentity() {
	accountBusy.value = true;
	try {
		const result = await remote.methods.call('signinRefreshIdentity', props.account.id);
		if (result.ok) Message.success(result.message);
		else Message.warning(result.message);
		await refreshAccount();
	} catch (e: any) {
		Message.error(String(e || '刷新账号信息失败'));
	} finally {
		accountBusy.value = false;
	}
}

function removeAccount() {
	Modal.confirm({
		title: '删除签到账号',
		content: `确定删除「${props.account.name || props.account.phone}」吗？会同时删除签到设置与日志，并停止监听。`,
		onOk: async () => {
			try {
				await remote.methods.call('signinRemove', props.account.id);
				emits('removed');
				open.value = false;
			} catch (e: any) {
				Message.error(String(e || '删除账号失败'));
			}
		}
	});
}

watch(
	() => props.visible,
	(value) => {
		if (value) load();
	},
	{ immediate: true }
);

watch(
	() => props.account.id,
	() => {
		if (props.visible) load();
	}
);
</script>

<style scoped lang="less">
.settings-tabs {
	:deep(.arco-tabs-content) {
		padding-top: 8px;
	}
}

.form-grid {
	display: grid;
	grid-template-columns: repeat(2, minmax(0, 1fr));
	gap: 12px;
}

.form-item {
	display: flex;
	flex-direction: column;
	gap: 6px;
	font-size: 12px;
	color: var(--text-secondary);
}

.form-item.span-2 {
	grid-column: span 2;
}

.row-inline {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.grow {
	flex: 1;
}

.coord {
	width: 116px;
	flex: none;
}

.preset-row {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
	margin-bottom: 6px;
}

.hint {
	font-size: var(--fs-11);
	line-height: 1.6;
	color: var(--text-tertiary);
}

.actions {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
	margin-top: 16px;
	padding-top: 12px;
	border-top: 1px dashed var(--border-subtle);
}

.face-section {
	display: flex;
	flex-direction: column;
	gap: 10px;
	margin-bottom: 20px;
}

.face-section__head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 8px;
	font-size: var(--fs-13);
	font-weight: var(--fw-medium);
	color: var(--text-primary);
}

.face-grid {
	display: grid;
	grid-template-columns: repeat(auto-fill, minmax(88px, 1fr));
	gap: 10px;
}

.face-item {
	position: relative;
	display: flex;
	align-items: center;
	justify-content: center;
	aspect-ratio: 3 / 4;
	border-radius: var(--r-sm);
	overflow: hidden;
	background: var(--surface-sunken);
	border: 1px solid var(--border-subtle);

	img {
		width: 100%;
		height: 100%;
		object-fit: cover;
	}
}

.face-item__placeholder {
	display: flex;
	align-items: center;
	justify-content: center;
	width: 100%;
	height: 100%;
	color: var(--text-tertiary);

	.material-icons {
		font-size: 26px;
	}
}

.face-item__error {
	position: absolute;
	left: 4px;
	right: 4px;
	bottom: 28px;
	font-size: 10px;
	line-height: 1.3;
	text-align: center;
	color: rgb(var(--red-6));
}

.face-item__remove {
	position: absolute;
	right: 4px;
	bottom: 4px;
	opacity: 0.9;
}

.face-add {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 6px;
	aspect-ratio: 3 / 4;
	border: 1px dashed var(--border-strong);
	border-radius: var(--r-sm);
	background: transparent;
	color: var(--text-tertiary);
	font-size: var(--fs-11);
	font-family: inherit;
	cursor: pointer;

	&:hover:not(:disabled) {
		border-color: var(--accent-border);
		color: var(--accent);
	}

	&:disabled {
		cursor: wait;
	}

	.material-icons {
		font-size: 22px;
	}
}

.face-stored {
	display: flex;
	align-items: center;
	gap: 10px;

	img {
		width: 56px;
		height: 74px;
		object-fit: cover;
		border-radius: var(--r-sm);
	}
}

.device-alert {
	margin-bottom: 12px;
}
</style>
