<template>
	<CommonEditActionDropdown
		trigger="contextMenu"
		align-point
		position="bl"
		:style="{ display: 'block' }"
	>
		<!-- .app-page 提供 flex:1 与纵向滚动；页签贴顶靠 sticky -->
		<div
			ref="scroller"
			class="app-page simple-page"
		>
			<!--
				页签：自己实现的胶囊分段，不用 a-tabs type="rounded"。
				原因是要精确控制「容器凹陷 + 选中浮起」的两层关系，
				Arco 的 rounded 变体在暗色下的底色与边框会各剩一半，很难覆写干净。
			-->
			<div class="simple-tabbar">
				<div class="tab-group">
					<button
						v-for="tab in tabs"
						:key="tab.key"
						class="tab-pill"
						:class="{ 'is-active': state.activeTab === tab.key }"
						type="button"
						@click="state.activeTab = tab.key"
					>
						<Icon
							class="tab-pill__icon"
							:type="tab.icon"
						/>
						<span>{{ tab.label }}</span>
					</button>
				</div>
			</div>

			<div class="simple-body">
				<!-- 刷课：先选平台，再进入平台工作页 -->
				<div
					v-show="state.activeTab === 'study'"
					class="panel-in"
				>
					<StudyModule />
				</div>

				<!-- 自动签到：先选平台，学习通进入现有签到面板 -->
				<div
					v-show="state.activeTab === 'signin'"
					class="panel-in"
				>
					<SigninModule />
				</div>

				<!-- 软件设置面板 -->
				<div
					v-show="state.activeTab === 'setting'"
					class="panel-in"
				>
					<SettingPanel simple />
				</div>

				<!-- 题库与 AI 配置（与扩展面板共用的统一配置） -->
				<div
					v-show="state.activeTab === 'answer'"
					class="panel-in"
				>
					<AnswerConfigPanel />
				</div>
			</div>
		</div>
	</CommonEditActionDropdown>
</template>

<script setup lang="ts">
import { reactive, ref, watch, onMounted } from 'vue';
import Icon from '../../components/Icon.vue';
import CommonEditActionDropdown from '../../components/CommonEditActionDropdown.vue';
import { store, simpleActiveTab } from '../../store';
import SettingPanel from '../../components/SettingPanel.vue';
import AnswerConfigPanel from '../../components/AnswerConfigPanel.vue';
import StudyModule from '../../components/study/StudyModule.vue';
import SigninModule from '../../components/signin/SigninModule.vue';

/**
 * 页面局部状态
 *
 * `activeTab` 代理到模块级的 `simpleActiveTab`：扩展面板的跳转按钮要用 IPC 切页签，
 * 局部 `reactive` 外部拿不到。
 */
const state = reactive({
	get activeTab() {
		return simpleActiveTab.value;
	},
	set activeTab(v: string) {
		simpleActiveTab.value = v;
	}
});

/** 四个主入口：刷课 / 自动签到 / 软件设置 / 题库与 AI */
const tabs = [
	{ key: 'study', label: '刷课', icon: 'smart_toy' },
	{ key: 'signin', label: '自动签到', icon: 'fact_check' },
	{ key: 'setting', label: '软件设置', icon: 'settings' },
	{ key: 'answer', label: '题库与 AI', icon: 'quiz' }
];

/** 滚动容器（.simple-page 自己滚，不是里面那个 div） */
const scroller = ref<HTMLElement>();

/** 切换页签后回到顶部：四个面板共用一个滚动位置 */
watch(
	() => state.activeTab,
	() => {
		scroller.value?.scrollTo({ top: 0 });
	}
);

onMounted(() => {
	// 确保专业模式的面板已关闭
	store.render.browser.currentBrowserUid = '';
});
</script>

<style lang="less" scoped>
/**
 * 简洁模式
 *
 * 结构：滚动容器 = .simple-page 自己（sticky 页签要靠它作为滚动上下文），
 * 内容居中在 .simple-body 里。父级 #app 已经是 flex 列，flex:1 + min-height:0
 * 就能正确分配剩余高度。
 */

.simple-page {
	display: flex;
	flex-direction: column;
	/**
	 * 顶部一层极淡的品牌色环境光。
	 * 纯色底在 1120×720 的窗口里会显得很平，加一层 4% 的径向渐变就有了「空气感」。
	 */
	background: radial-gradient(ellipse 90% 32% at 50% 0%, var(--surface-glow), transparent 70%), var(--surface-page);
}

/* ============================================================== 页签 */

.simple-tabbar {
	position: sticky;
	top: 0;
	z-index: 20;
	display: flex;
	justify-content: center;
	padding: 18px 24px 14px;
	/**
	 * 粘顶页签用「玻璃」而不是纯色底：滚动时内容会从下方经过并被模糊掉，
	 * 既有层次又不会在页签处形成一条生硬的白带。
	 */
	background: color-mix(in srgb, var(--surface-page) 80%, transparent);
	backdrop-filter: blur(14px) saturate(160%);
	-webkit-backdrop-filter: blur(14px) saturate(160%);
	border-bottom: 1px solid transparent;
	/**
	 * 只动 opacity：页签是 position: sticky，
	 * 任何带 transform 的 animation 在播放期间都会让它退出 sticky 行为。
	 */
	animation: tabbar-in var(--dur-3) var(--ease-dec) backwards;
}

@keyframes tabbar-in {
	from {
		opacity: 0;
	}
	to {
		opacity: 1;
	}
}

.tab-group {
	display: inline-flex;
	align-items: center;
	gap: 2px;
	padding: 3px;
	/* 外容器与内选中项都走胶囊，避免选中项的四角从容器弧线里探出来 */
	border-radius: var(--r-pill);
	background: var(--surface-sunken);
}

.tab-pill {
	display: inline-flex;
	align-items: center;
	gap: 6px;
	height: 28px;
	padding: 0 14px;
	border: none;
	border-radius: var(--r-pill);
	background: transparent;
	color: var(--text-tertiary);
	font-family: inherit;
	font-size: var(--fs-12);
	font-weight: var(--fw-medium);
	cursor: pointer;
	white-space: nowrap;
	transition: background-color var(--dur-2) var(--ease-std), color var(--dur-2) var(--ease-std),
		box-shadow var(--dur-2) var(--ease-std);

	&:hover {
		color: var(--text-primary);
	}

	&.is-active {
		background: var(--surface-panel);
		color: var(--text-primary);
		box-shadow: var(--shadow-sm);
	}
}

.tab-pill__icon {
	font-size: 16px;
	line-height: 1;
}

/* ============================================================== 内容 */

.simple-body {
	width: 100%;
	max-width: 880px;
	margin: 0 auto;
	padding: 4px 24px 48px;
}

/**
 * 平台模块自己已经带了最大宽度与内边距（专业模式路由下直接使用），
 * 嵌进简洁模式的 .simple-body 时去掉外层重复的一份，避免左右双倍留白。
 */
.simple-body :deep(.study-hub),
.simple-body :deep(.signin-hub),
.simple-body :deep(.study-workspace),
.simple-body :deep(.signin-workspace) {
	max-width: none;
	padding: 0;
}
</style>
