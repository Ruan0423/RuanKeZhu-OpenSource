<template>
	<div class="study-hub">
		<EnvironmentAlert class="mb-3" />

		<div class="hub-intro">
			<h2 class="hub-intro__title">刷课</h2>
			<p class="hub-intro__desc">
				选择一个平台开始。每个平台首次进入会自动创建独立浏览器，登录账号、课程与定时互不影响。
			</p>
		</div>

		<div class="platform-grid">
			<button
				v-for="(platform, index) in platforms"
				:key="platform.id"
				class="platform-card"
				:style="{ '--i': index }"
				type="button"
				@click="emits('open', platform.id)"
			>
				<span class="platform-card__icon">
					<img
						v-if="isImageIcon(platform.icon) && !failedIcons.has(platform.icon)"
						:src="platform.icon"
						alt=""
						@error="failedIcons.add(platform.icon)"
					/>
					<Icon
						v-else
						:type="isImageIcon(platform.icon) ? 'public' : platform.icon"
					/>
				</span>

				<span class="platform-card__body">
					<span class="platform-card__head">
						<span class="platform-card__name">{{ platform.label }}</span>
						<a-tag
							v-if="configured.has(platform.id)"
							size="small"
							color="green"
						>
							已创建
						</a-tag>
					</span>
					<span class="platform-card__desc">{{ platform.description }}</span>
				</span>

				<Icon
					class="platform-card__arrow"
					type="chevron_right"
				/>
			</button>
		</div>
	</div>
</template>

<script setup lang="ts">
import { computed, reactive } from 'vue';
import EnvironmentAlert from '../EnvironmentAlert.vue';
import Icon from '../Icon.vue';
import { STUDY_PLATFORMS } from '../../config/platforms';
import { allBrowsers } from '../../utils/platformBrowser';
import { readPlan } from '../../utils/automationPlan';

const emits = defineEmits<{
	(e: 'open', platformId: string): void;
}>();

const platforms = STUDY_PLATFORMS;
/** 图标加载失败后改用 material icon，避免卡片里出现破图 */
const failedIcons = reactive(new Set<string>());

/**
 * 已配置的平台
 *
 * 只读判断，不走 `findPlatformBrowser`——那个函数会顺手补写 platformId，
 * 放在渲染期的 computed 里等于在渲染过程中改存档。
 */
const configured = computed(() => {
	const ids = new Set<string>();
	for (const browser of allBrowsers()) {
		if (browser.platformId) ids.add(browser.platformId);
		const platform = readPlan(browser).study.course?.platform;
		if (platform) ids.add(platform);
	}
	return ids;
});

function isImageIcon(icon: string) {
	return /^https?:/i.test(icon);
}
</script>

<style scoped lang="less">
.study-hub {
	width: 100%;
	max-width: 880px;
	margin: 0 auto;
	padding: 24px 24px 48px;
}

.hub-intro {
	margin-bottom: 18px;
}

.hub-intro__title {
	margin: 0 0 6px;
	font-size: var(--fs-18);
	font-weight: var(--fw-semibold);
	letter-spacing: -0.01em;
	color: var(--text-primary);
}

.hub-intro__desc {
	margin: 0;
	font-size: var(--fs-12);
	line-height: 1.65;
	color: var(--text-tertiary);
}

.platform-grid {
	display: grid;
	grid-template-columns: repeat(2, minmax(0, 1fr));
	gap: 14px;
}

@media (max-width: 720px) {
	.platform-grid {
		grid-template-columns: 1fr;
	}
}

/**
 * 平台卡片：与浏览器卡片同一套「白底 + 微边框 + hover 加深」，
 * 用户从旧界面迁过来时不会觉得换了一个产品。
 */
.platform-card {
	display: flex;
	align-items: center;
	gap: 12px;
	min-height: 84px;
	padding: 14px 16px;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-panel);
	text-align: left;
	font-family: inherit;
	cursor: pointer;
	transition: border-color var(--dur-2) var(--ease-std), box-shadow var(--dur-2) var(--ease-std),
		transform var(--dur-2) var(--ease-dec);
	animation: card-in var(--dur-3) var(--ease-dec) backwards;
	animation-delay: calc(min(var(--i, 0), 6) * 36ms);

	&:hover {
		border-color: var(--border-default);
		box-shadow: var(--shadow-md);
		transform: translateY(-1px);

		.platform-card__arrow {
			color: var(--accent);
			transform: translateX(2px);
		}
	}

	&:active {
		background: var(--surface-page);
		transform: translateY(0);
	}
}

@keyframes card-in {
	from {
		opacity: 0;
		transform: translateY(4px);
	}
	to {
		opacity: 1;
		transform: translateY(0);
	}
}

.platform-card__icon {
	display: inline-flex;
	align-items: center;
	justify-content: center;
	flex: 0 0 auto;
	width: 38px;
	height: 38px;
	border-radius: var(--r-sm);
	background: var(--surface-sunken);
	overflow: hidden;

	img {
		width: 22px;
		height: 22px;
		object-fit: contain;
	}

	.material-icons {
		font-size: 21px;
		color: var(--text-secondary);
	}
}

.platform-card__body {
	display: flex;
	flex-direction: column;
	gap: 4px;
	flex: 1 1 auto;
	min-width: 0;
}

.platform-card__head {
	display: flex;
	align-items: center;
	gap: 8px;
	min-width: 0;
}

.platform-card__name {
	font-size: var(--fs-13);
	font-weight: var(--fw-medium);
	color: var(--text-primary);
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.platform-card__desc {
	font-size: var(--fs-12);
	line-height: 1.5;
	color: var(--text-tertiary);
	display: -webkit-box;
	-webkit-line-clamp: 2;
	-webkit-box-orient: vertical;
	overflow: hidden;
}

.platform-card__arrow {
	flex: 0 0 auto;
	color: var(--text-disabled);
	transition: color var(--dur-2) var(--ease-std), transform var(--dur-2) var(--ease-dec);
}
</style>
