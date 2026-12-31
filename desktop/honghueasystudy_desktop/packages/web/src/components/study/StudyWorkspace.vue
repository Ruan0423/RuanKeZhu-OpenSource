<template>
	<div
		v-if="platform"
		class="study-workspace"
	>
		<!-- 顶部：返回 + 平台身份 + 运行控制 -->
		<div class="workspace-head">
			<a-button
				type="text"
				size="small"
				class="back-btn"
				@click="emits('back')"
			>
				<Icon type="arrow_back" />
				<span>返回平台列表</span>
			</a-button>

			<div class="platform-title">
				<span class="platform-title__icon">
					<img
						v-if="isImageIcon(platform.icon) && !iconFailed"
						:src="platform.icon"
						alt=""
						@error="iconFailed = true"
					/>
					<Icon
						v-else
						:type="isImageIcon(platform.icon) ? 'public' : platform.icon"
					/>
				</span>
				<div class="platform-title__text">
					<span class="platform-title__name">{{ platform.label }}</span>
					<span class="platform-title__desc">{{ platform.description }}</span>
				</div>
			</div>

			<div class="workspace-actions">
				<a-button
					v-if="browser"
					type="primary"
					size="small"
					:loading="starting"
					@click="startStudy"
				>
					<template #icon><icon-play-arrow /></template>
					开始刷课
				</a-button>
				<BrowserOperators
					v-if="browser"
					:browser="browser"
					icon-class="fs-5"
				/>
			</div>
		</div>

		<EnvironmentAlert class="mb-3" />

		<!-- 浏览器路径未配置：先引导去设置，不在这里弹创建失败 -->
		<div
			v-if="missingPath"
			class="panel-card setup-card"
		>
			<div class="setup-card__mark"><Icon type="settings" /></div>
			<h3 class="setup-card__title">先配置浏览器路径</h3>
			<p class="setup-card__desc">
				刷课需要在独立的浏览器里运行。请先到「软件设置」选择本机 Chrome / Edge，或使用软件内置浏览器，然后回到这里。
			</p>
			<a-button
				type="primary"
				@click="gotoSetting"
			>
				去软件设置
			</a-button>
		</div>

		<template v-else-if="browser">
			<!-- 登录账号 -->
			<div class="panel-card">
				<div class="card-head">
					<span class="card-title">登录账号</span>
					<a-select
						v-if="loginOptions.length > 1"
						:model-value="activeLogin"
						size="small"
						style="width: 180px"
						@change="(value) => changeLogin(String(value))"
					>
						<a-option
							v-for="item in loginOptions"
							:key="item.value"
							:value="item.value"
						>
							{{ item.label }}
						</a-option>
					</a-select>
				</div>

				<p class="hint">
					账号密码只保存在本机。启动浏览器时会先自动登录，再进入下方记住的课程。
				</p>

				<AutomationScriptList
					v-model:automation-scripts="activeScripts"
					@add="changeLogin(activeLogin)"
				/>
			</div>

			<!-- 自动刷课 + 每日定时：直接复用现有方案面板 -->
			<div class="mt-3">
				<AutomationPlan
					:key="browser.uid"
					:browser="browser"
				/>
			</div>

			<!-- 运行日志：排查登录 / 进课失败时有用 -->
			<div class="panel-card mt-3">
				<a-collapse :bordered="false">
					<a-collapse-item key="log">
						<template #header>
							<span class="collapse-title">
								<Icon type="terminal" />
								运行日志
							</span>
						</template>
						<XTerm :uid="browser.uid" />
					</a-collapse-item>
				</a-collapse>
			</div>
		</template>

		<a-empty
			v-else
			description="无法创建该平台的浏览器，请稍后重试"
		/>
	</div>
</template>

<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import { Message } from '@arco-design/web-vue';
import { useRouter } from 'vue-router';
import Icon from '../Icon.vue';
import EnvironmentAlert from '../EnvironmentAlert.vue';
import BrowserOperators from '../browsers/BrowserOperators.vue';
import AutomationScriptList from '../automation-scripts/AutomationScriptList.vue';
import AutomationPlan from '../automation-scripts/AutomationPlan.vue';
import XTerm from '../XTerm.vue';
import type { RawAutomationScript } from '../automation-scripts';
import { Browser } from '../../fs/browser';
import { simpleActiveTab } from '../../store';
import { findStudyPlatform, isScriptOfPlatform } from '../../config/platforms';
import { ensurePlatformBrowser, platformScriptsOf } from '../../utils/platformBrowser';
import { writeBrowserScripts } from '../../utils/automationScripts';
import { readPlan, runStudyNow } from '../../utils/automationPlan';

const props = defineProps<{
	platformId: string;
}>();

const emits = defineEmits<{
	(e: 'back'): void;
}>();

const router = useRouter();
const platform = computed(() => findStudyPlatform(props.platformId));

const browser = ref<Browser>();
const missingPath = ref(false);
const iconFailed = ref(false);
const starting = ref(false);
const activeLogin = ref('');

/** 找到或创建该平台的独立浏览器 */
function loadBrowser() {
	missingPath.value = false;
	iconFailed.value = false;
	const instance = ensurePlatformBrowser(props.platformId);
	browser.value = instance;
	missingPath.value = !instance;
	syncActiveLogin();
}

watch(() => props.platformId, loadBrowser, { immediate: true });

/** 该平台可选的登录方式（第一个是推荐） */
const loginOptions = computed(() =>
	(platform.value?.loginScripts || []).map((name) => ({
		value: name,
		label: loginLabel(name)
	}))
);

/** 当前选中的登录脚本：平台只保留一个登录方式，避免启动时两套登录互相打断 */
function syncActiveLogin() {
	const names = platform.value?.loginScripts || [];
	if (!names.length) {
		activeLogin.value = '';
		return;
	}
	const existing = browser.value ? platformScriptsOf(browser.value, props.platformId) : [];
	const current = existing.find((script) => names.includes(String(script.name)))?.name;
	activeLogin.value = String(current || names[0]);
	if (browser.value) browser.value.activeLoginScript = activeLogin.value;
}

/**
 * 只把「当前登录方式」暴露给表单
 *
 * 写回时保留其它平台的脚本（旧存档可能混装），只替换本平台的登录脚本。
 * 这样启动参数里的平台过滤仍然有效，用户也不会因为换界面丢别的平台配置。
 */
const activeScripts = computed<RawAutomationScript[]>({
	get: () => {
		if (!browser.value || !activeLogin.value) return [];
		return platformScriptsOf(browser.value, props.platformId).filter(
			(script) => String(script.name) === activeLogin.value
		);
	},
	set: (next) => {
		const instance = browser.value;
		if (!instance) return;
		const others = (instance.automationScripts || []).filter(
			(script) => !isScriptOfPlatform(String(script?.name || ''), props.platformId)
		);
		/** 平台脚本放最前：平台识别会读第一个自动程序的图标 */
		instance.automationScripts = [...next, ...others];
	}
});

/** 切换登录方式：已有配置就沿用，没有就按声明生成一份默认表单 */
function changeLogin(name: string) {
	const instance = browser.value;
	if (!instance || !name) return;
	activeLogin.value = name;
	instance.activeLoginScript = name;

	const all = instance.automationScripts || [];
	const others = all.filter((script) => !isScriptOfPlatform(String(script?.name || ''), props.platformId));
	const existing = all.find(
		(script) => isScriptOfPlatform(String(script?.name || ''), props.platformId) && String(script.name) === name
	);
	/** 平台脚本放最前：平台识别会读第一个自动程序的图标 */
	instance.automationScripts = existing
		? [existing, ...others]
		: [...writeBrowserScripts([{ name, values: {} }], all), ...others];
}

/** 启动并立即执行一次刷课（选课在下方 AutomationPlan 里完成） */
async function startStudy() {
	const instance = browser.value;
	if (!instance) return;
	const plan = readPlan(instance);
	if (!plan.study.courses.length) {
		Message.warning('请先在下方「自动刷课」里选择要刷的课程');
		return;
	}
	starting.value = true;
	try {
		await runStudyNow(instance.uid);
	} catch (e) {
		Message.error(e instanceof Error ? e.message : String(e));
	} finally {
		starting.value = false;
	}
}

function gotoSetting() {
	/** 简洁模式是页签而不是路由：切页签，别把用户甩到专业模式 */
	if (window.location.hash.includes('/simple')) {
		simpleActiveTab.value = 'setting';
		return;
	}
	router.push('/setting');
}

function isImageIcon(icon: string) {
	return /^https?:/i.test(icon);
}

/** 去掉「超星-」「智慧树-」前缀，只留登录方式本身 */
function loginLabel(name: string) {
	const index = name.indexOf('-');
	return index >= 0 ? name.slice(index + 1) : name;
}
</script>

<style scoped lang="less">
.study-workspace {
	width: 100%;
	max-width: 880px;
	margin: 0 auto;
	padding: 20px 24px 48px;
}

/* ============================================================ 顶部 */

.workspace-head {
	display: flex;
	align-items: center;
	gap: 12px;
	flex-wrap: wrap;
	margin-bottom: 14px;
}

.back-btn {
	padding-left: 0;
	color: var(--text-tertiary);

	&:hover {
		color: var(--text-primary);
	}
}

.platform-title {
	display: flex;
	align-items: center;
	gap: 10px;
	min-width: 0;
}

.platform-title__icon {
	display: inline-flex;
	align-items: center;
	justify-content: center;
	flex: 0 0 auto;
	width: 36px;
	height: 36px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
	overflow: hidden;

	img {
		width: 21px;
		height: 21px;
		object-fit: contain;
	}

	.material-icons {
		font-size: 20px;
		color: var(--text-secondary);
	}
}

.platform-title__text {
	display: flex;
	flex-direction: column;
	gap: 2px;
	min-width: 0;
}

.platform-title__name {
	font-size: var(--fs-15);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.platform-title__desc {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.workspace-actions {
	display: flex;
	align-items: center;
	gap: 8px;
	margin-left: auto;
}

/* ============================================================ 卡片 */

.panel-card {
	padding: 16px;
	background: var(--surface-panel);
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
}

.card-head {
	display: flex;
	align-items: center;
	justify-content: space-between;
	gap: 12px;
	margin-bottom: 8px;
}

.card-title {
	font-size: var(--fs-13);
	font-weight: var(--fw-medium);
	color: var(--text-primary);
}

.hint {
	margin: 0 0 10px;
	font-size: var(--fs-12);
	line-height: 1.6;
	color: var(--text-tertiary);
}

.collapse-title {
	display: inline-flex;
	align-items: center;
	gap: 6px;
	font-size: var(--fs-12);
	color: var(--text-secondary);
}

/* ============================================================ 环境引导 */

.setup-card {
	display: flex;
	flex-direction: column;
	align-items: flex-start;
	gap: 8px;
	padding: 24px;
}

.setup-card__mark {
	display: inline-flex;
	align-items: center;
	justify-content: center;
	width: 40px;
	height: 40px;
	border-radius: var(--r-md);
	background: var(--surface-sunken);
	color: var(--text-secondary);
}

.setup-card__title {
	margin: 0;
	font-size: var(--fs-15);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.setup-card__desc {
	margin: 0 0 6px;
	font-size: var(--fs-12);
	line-height: 1.65;
	color: var(--text-tertiary);
	max-width: 560px;
}
</style>
