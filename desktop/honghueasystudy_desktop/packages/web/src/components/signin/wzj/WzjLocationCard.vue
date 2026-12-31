<template>
	<div class="wzj-card">
		<div class="wzj-card__head">
			<span class="wzj-card__title">签到位置</span>
			<a-tag
				size="small"
				color="arcoblue"
			>
				GCJ-02
			</a-tag>
			<span class="wzj-card__grow" />
			<span class="wzj-location__current">当前坐标：{{ currentText }}</span>
		</div>

		<div class="wzj-location__row">
			<a-input
				v-model="address"
				size="small"
				class="wzj-location__label"
				placeholder="地点标签（可选），例如：教学楼 A101"
				allow-clear
			/>
			<a-button
				size="small"
				@click="openPicker"
			>
				<template #icon><Icon type="map" /></template>
				地图选点
			</a-button>
		</div>

		<div class="wzj-location__coords">
			<div class="wzj-location__field">
				<span class="wzj-location__field-label">纬度</span>
				<a-input
					v-model="latitudeText"
					size="small"
					placeholder="例如：30.520517"
					allow-clear
				/>
			</div>
			<div class="wzj-location__field">
				<span class="wzj-location__field-label">经度</span>
				<a-input
					v-model="longitudeText"
					size="small"
					placeholder="例如：114.423792"
					allow-clear
				/>
			</div>
			<a-button
				type="primary"
				size="small"
				:loading="saving"
				@click="saveAccountCoord"
			>
				保存经纬度
			</a-button>
		</div>

		<div class="wzj-location__saved">
			<a-select
				:model-value="selectedCoordId"
				size="small"
				class="wzj-location__select"
				:placeholder="`常用坐标（${savedCoords.length}/${MAX_SAVED_COORDS}）`"
				allow-clear
				@change="onSelectSaved"
				@clear="selectedCoordId = ''"
			>
				<a-option
					v-for="coord in savedCoords"
					:key="coord.id"
					:value="coord.id"
				>
					{{ savedCoordLabel(coord) }}
				</a-option>
			</a-select>
			<a-button
				size="small"
				:loading="savingFavorite"
				@click="saveFavorite"
			>
				保存为常用
			</a-button>
			<a-button
				size="small"
				status="danger"
				:loading="removingFavorite"
				:disabled="!selectedCoordId"
				@click="removeFavorite"
			>
				删除
			</a-button>
		</div>

		<div class="wzj-location__hint">
			经纬度使用 GCJ-02（高德 / 腾讯坐标）。普通签到可不填写，GPS 签到与云端挂载需要有效坐标，不能保存 0,0；常用坐标最多保存 20 个。
		</div>

		<LocationPicker
			v-model:visible="pickerVisible"
			:lon="pickerLon"
			:lat="pickerLat"
			:address="pickerAddress"
			@confirm="onPickerConfirm"
		/>
	</div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import Icon from '../../Icon.vue';
import LocationPicker from '../LocationPicker.vue';
import { remote } from '../../../utils/remote';
import { fromWgs84, formatCoord, toWgs84 } from '../../../utils/coord';
import type { CoordSystem } from '../../../utils/coord';
import type { WzjAccountView, WzjSavedCoord } from './types';
import { coordinateSummary, errorText, formatCoordValue, isValidCoordinate } from './utils';

const MAX_SAVED_COORDS = 20;
const PICKER_SYSTEM_KEY = 'signin-location-picker-system';

const props = defineProps<{
	account: WzjAccountView;
}>();

const emits = defineEmits<{
	(e: 'update:account', value: WzjAccountView): void;
}>();

const address = ref('');
const latitudeText = ref('');
const longitudeText = ref('');
const selectedCoordId = ref('');
const pickerVisible = ref(false);
const pickerLon = ref('');
const pickerLat = ref('');
const pickerAddress = ref('');
const saving = ref(false);
const savingFavorite = ref(false);
const removingFavorite = ref(false);

let lastOpenid = '';
let lastLatitude = Number.NaN;
let lastLongitude = Number.NaN;

const savedCoords = computed<WzjSavedCoord[]>(() =>
	Array.isArray(props.account.savedCoords) ? props.account.savedCoords : []
);

const currentText = computed(() => {
	const account = props.account;
	if (!isValidCoordinate(account.latitude, account.longitude)) return '未设置';
	return `${formatCoordValue(account.latitude)}, ${formatCoordValue(account.longitude)}`;
});

function savedCoordLabel(coord: WzjSavedCoord) {
	const coords = coordinateSummary(coord.latitude, coord.longitude);
	return coord.label ? `${coord.label}（${coords}）` : coords;
}

function sameCoord(coord: WzjSavedCoord, latitude: number, longitude: number) {
	return Math.abs(Number(coord.latitude) - latitude) < 0.000001 && Math.abs(Number(coord.longitude) - longitude) < 0.000001;
}

watch(
	() => [props.account.openid, props.account.latitude, props.account.longitude] as const,
	([openid, latitude, longitude]) => {
		const isAccountChanged = openid !== lastOpenid;
		const isCoordChanged = latitude !== lastLatitude || longitude !== lastLongitude;
		if (!isAccountChanged && !isCoordChanged) return;
		lastOpenid = openid;
		lastLatitude = latitude;
		lastLongitude = longitude;
		if (isAccountChanged) {
			address.value = '';
			selectedCoordId.value = '';
		}
		if (isValidCoordinate(latitude, longitude)) {
			latitudeText.value = formatCoordValue(latitude);
			longitudeText.value = formatCoordValue(longitude);
		} else if (isCoordChanged || isAccountChanged) {
			latitudeText.value = '';
			longitudeText.value = '';
		}
	},
	{ immediate: true }
);

watch(
	() => savedCoords.value.map((item) => item.id).join(','),
	() => {
		if (selectedCoordId.value && !savedCoords.value.some((item) => item.id === selectedCoordId.value)) {
			selectedCoordId.value = '';
		}
	}
);

function validateInputs(): { isValid: boolean; message: string; latitude: number; longitude: number } {
	const latRaw = latitudeText.value.trim();
	const lonRaw = longitudeText.value.trim();
	if (!latRaw || !lonRaw) {
		return { isValid: false, message: '请输入纬度和经度', latitude: 0, longitude: 0 };
	}
	const latitude = Number(latRaw);
	const longitude = Number(lonRaw);
	if (!Number.isFinite(latitude) || !Number.isFinite(longitude)) {
		return { isValid: false, message: '经纬度格式错误（例如：30.59, 114.37）', latitude: 0, longitude: 0 };
	}
	if (latitude < -90 || latitude > 90 || longitude < -180 || longitude > 180) {
		return { isValid: false, message: '经纬度超出范围（纬度 -90~90，经度 -180~180）', latitude: 0, longitude: 0 };
	}
	if (latitude === 0 && longitude === 0) {
		return { isValid: false, message: '坐标不能是 0,0，请填写有效经纬度', latitude: 0, longitude: 0 };
	}
	return { isValid: true, message: '', latitude, longitude };
}

async function persistCoord(latitude: number, longitude: number, successMessage: string) {
	if (saving.value) return;
	saving.value = true;
	try {
		const view: WzjAccountView = await remote.methods.call('signinWzjUpdate', props.account.openid, {
			latitude,
			longitude
		});
		if (view) emits('update:account', view);
		Message.success(successMessage);
	} catch (e: any) {
		Message.error(errorText(e) || '保存坐标失败');
	} finally {
		saving.value = false;
	}
}

async function saveAccountCoord() {
	const result = validateInputs();
	if (!result.isValid) {
		Message.warning(result.message);
		return;
	}
	address.value = address.value.trim();
	selectedCoordId.value = '';
	await persistCoord(result.latitude, result.longitude, '坐标已保存到账号');
}

function readPickerSystem(): CoordSystem {
	const value = localStorage.getItem(PICKER_SYSTEM_KEY);
	if (value === 'wgs84' || value === 'gcj02' || value === 'bd09') return value;
	return 'bd09';
}

function fromGcjToSystem(latitude: number, longitude: number, system: CoordSystem): [number, number] {
	const [wgsLon, wgsLat] = toWgs84(longitude, latitude, 'gcj02');
	return fromWgs84(wgsLon, wgsLat, system);
}

function fromSystemToGcj(latitude: number, longitude: number, system: CoordSystem): [number, number] {
	const [wgsLon, wgsLat] = toWgs84(longitude, latitude, system);
	return fromWgs84(wgsLon, wgsLat, 'gcj02');
}

function openPicker() {
	if (isValidCoordinate(props.account.latitude, props.account.longitude)) {
		const [lon, lat] = fromGcjToSystem(
			Number(props.account.latitude),
			Number(props.account.longitude),
			readPickerSystem()
		);
		pickerLon.value = formatCoord(lon);
		pickerLat.value = formatCoord(lat);
	} else {
		pickerLon.value = '';
		pickerLat.value = '';
	}
	pickerAddress.value = address.value || '';
	pickerVisible.value = true;
}

async function onPickerConfirm(payload: { lon: string; lat: string; system: CoordSystem; address?: string }) {
	const lon = Number(payload.lon);
	const lat = Number(payload.lat);
	if (!Number.isFinite(lat) || !Number.isFinite(lon)) {
		Message.warning('坐标无效，请重新选点');
		return;
	}
	const [gcjLon, gcjLat] = fromSystemToGcj(lat, lon, payload.system);
	const nextLatitude = Number(gcjLat.toFixed(6));
	const nextLongitude = Number(gcjLon.toFixed(6));
	if (!isValidCoordinate(nextLatitude, nextLongitude)) {
		Message.warning('坐标不能是 0,0，请重新选点');
		return;
	}
	latitudeText.value = formatCoord(nextLatitude);
	longitudeText.value = formatCoord(nextLongitude);
	if (payload.address) address.value = payload.address;
	selectedCoordId.value = '';
	await persistCoord(nextLatitude, nextLongitude, '位置已回填并保存到账号');
}

async function onSelectSaved(value: any) {
	const id = value === undefined || value === null ? '' : String(value);
	selectedCoordId.value = id;
	if (!id) return;
	const coord = savedCoords.value.find((item) => item.id === id);
	if (!coord) return;
	const latitude = Number(coord.latitude);
	const longitude = Number(coord.longitude);
	latitudeText.value = formatCoordValue(latitude);
	longitudeText.value = formatCoordValue(longitude);
	if (coord.label) address.value = coord.label;
	const label = coord.label || coordinateSummary(latitude, longitude);
	await persistCoord(latitude, longitude, `已填入坐标：${label}`);
}

async function saveFavorite() {
	const result = validateInputs();
	if (!result.isValid) {
		Message.warning(result.message);
		return;
	}
	if (savingFavorite.value) return;
	const isExists = savedCoords.value.some((item) => sameCoord(item, result.latitude, result.longitude));
	if (!isExists && savedCoords.value.length >= MAX_SAVED_COORDS) {
		Message.warning(`最多保存 ${MAX_SAVED_COORDS} 个常用坐标，请先删除不用的坐标`);
		return;
	}
	savingFavorite.value = true;
	try {
		const label = address.value.trim();
		const view: WzjAccountView = await remote.methods.call('signinWzjSaveCoord', props.account.openid, {
			label,
			latitude: result.latitude,
			longitude: result.longitude
		});
		if (view) emits('update:account', view);
		const nextCoords = Array.isArray(view?.savedCoords) ? view.savedCoords : savedCoords.value;
		const matched = nextCoords.find((item) => sameCoord(item, result.latitude, result.longitude));
		if (matched) selectedCoordId.value = matched.id;
		Message.success('已保存到常用坐标');
	} catch (e: any) {
		Message.error(errorText(e) || '保存常用坐标失败');
	} finally {
		savingFavorite.value = false;
	}
}

async function removeFavorite() {
	if (!selectedCoordId.value) {
		Message.info('请先选择要删除的常用坐标');
		return;
	}
	if (removingFavorite.value) return;
	removingFavorite.value = true;
	const coordId = selectedCoordId.value;
	try {
		const view: WzjAccountView = await remote.methods.call('signinWzjRemoveCoord', props.account.openid, coordId);
		if (view) emits('update:account', view);
		selectedCoordId.value = '';
		Message.success('坐标已删除');
	} catch (e: any) {
		Message.error(errorText(e) || '删除坐标失败');
	} finally {
		removingFavorite.value = false;
	}
}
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

.wzj-location__current {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
	font-variant-numeric: tabular-nums;
}

.wzj-location__row {
	display: flex;
	align-items: center;
	gap: 8px;
}

.wzj-location__label {
	flex: 1;
	min-width: 0;
}

.wzj-location__coords {
	display: flex;
	align-items: center;
	gap: 10px;
	flex-wrap: wrap;
}

.wzj-location__field {
	display: flex;
	align-items: center;
	gap: 6px;
	flex: 1 1 180px;
	min-width: 0;
}

.wzj-location__field-label {
	flex: 0 0 auto;
	font-size: var(--fs-12);
	color: var(--text-secondary);
}

.wzj-location__saved {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.wzj-location__select {
	width: 260px;
}

.wzj-location__hint {
	font-size: var(--fs-11);
	line-height: 1.6;
	color: var(--text-tertiary);
}
</style>
