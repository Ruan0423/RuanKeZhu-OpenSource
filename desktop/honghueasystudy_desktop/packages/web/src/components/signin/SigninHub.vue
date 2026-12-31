<template>
	<div class="signin-hub">
		<div class="hub-intro">
			<h2 class="hub-intro__title">自动签到</h2>
			<p class="hub-intro__desc">
				选择一个平台进入它的签到助手。学习通、对分易与微助教均已支持账号、活动检测与自动签到。
			</p>
		</div>

		<div class="platform-grid">
			<button
				v-for="(platform, index) in platforms"
				:key="platform.id"
				class="platform-card"
				:class="{ 'is-coming': !platform.available }"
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
							v-if="!platform.available"
							size="small"
							color="gray"
						>
							即将支持
						</a-tag>
						<a-tag
							v-else-if="summaryText(platform.id)"
							size="small"
							color="green"
						>
							{{ summaryText(platform.id) }}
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
import { onActivated, onBeforeUnmount, onMounted, reactive, ref } from 'vue';
import Icon from '../Icon.vue';
import { SIGNIN_PLATFORMS } from '../../config/platforms';
import { remote } from '../../utils/remote';
import { electron } from '../../utils/node';

interface PlatformSummaryItem {
	count: number;
	monitoring: number;
}

type PlatformSummary = Record<string, PlatformSummaryItem>;

const emits = defineEmits<{
	(e: 'open', platformId: string): void;
}>();

const platforms = SIGNIN_PLATFORMS;
const failedIcons = reactive(new Set<string>());
const summary = ref<PlatformSummary | null>(null);

function summaryKey(platformId: string): string {
	if (platformId === 'weizhujiao') return 'wzj';
	if (platformId === 'duifene') return 'dfy';
	return platformId;
}

function summaryText(platformId: string): string {
	const item = summary.value && summary.value[summaryKey(platformId)];
	if (!item || !item.count) return '';
	if (item.monitoring) return `监听中 ${item.monitoring}`;
	return `${item.count} 个账号`;
}

async function loadAccounts() {
	try {
		const result = await remote.methods.call('signinPlatformSummary');
		summary.value = result ? (result as PlatformSummary) : null;
	} catch {
		summary.value = null;
	}
}

let activatedOnce = false;

function handlePlatformChanged() {
	void loadAccounts();
}

onMounted(() => {
	void loadAccounts();
	electron.ipcRenderer.on('signin:wzj-changed', handlePlatformChanged);
	electron.ipcRenderer.on('signin:dfy-changed', handlePlatformChanged);
	electron.ipcRenderer.on('signin:cloud-mount', handlePlatformChanged);
});

onBeforeUnmount(() => {
	electron.ipcRenderer.removeListener('signin:wzj-changed', handlePlatformChanged);
	electron.ipcRenderer.removeListener('signin:dfy-changed', handlePlatformChanged);
	electron.ipcRenderer.removeListener('signin:cloud-mount', handlePlatformChanged);
});

onActivated(() => {
	if (activatedOnce) loadAccounts();
	else activatedOnce = true;
});

function isImageIcon(icon: string) {
	return /^https?:/i.test(icon);
}
</script>

<style scoped lang="less">
.signin-hub {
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

	/** 未接入的平台仍然可点（进入说明页），但视觉上先弱一档 */
	&.is-coming {
		background: var(--surface-page);

		.platform-card__icon {
			opacity: 0.7;
		}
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
