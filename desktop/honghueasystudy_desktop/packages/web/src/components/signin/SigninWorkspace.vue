<template>
	<div
		v-if="platform"
		class="signin-workspace"
	>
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

			<a-tag
				v-if="!platform.available"
				class="ms-auto"
				size="small"
				color="gray"
			>
				即将支持
			</a-tag>
		</div>

		<ChaoxingWorkspace v-if="platform.id === 'chaoxing'" />
		<WzjWorkspace v-else-if="platform.id === 'weizhujiao'" />
		<DfyWorkspace v-else-if="platform.id === 'duifene'" />
	</div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import Icon from '../Icon.vue';
import ChaoxingWorkspace from './chaoxing/ChaoxingWorkspace.vue';
import WzjWorkspace from './wzj/WzjWorkspace.vue';
import DfyWorkspace from './dfy/DfyWorkspace.vue';
import { findSigninPlatform } from '../../config/platforms';

const props = defineProps<{
	platformId: string;
}>();

const emits = defineEmits<{
	(e: 'back'): void;
}>();

const platform = computed(() => findSigninPlatform(props.platformId));
const iconFailed = ref(false);

function isImageIcon(icon: string) {
	return /^https?:/i.test(icon);
}
</script>

<style scoped lang="less">
.signin-workspace {
	width: 100%;
	max-width: 880px;
	margin: 0 auto;
	padding: 20px 24px 48px;
}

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

/* ============================================================ 占位页 */

.coming-soon {
	display: flex;
	flex-direction: column;
	align-items: center;
	text-align: center;
	padding: 56px 24px;
	background: var(--surface-panel);
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
}

.coming-soon__mark {
	display: inline-flex;
	align-items: center;
	justify-content: center;
	width: 48px;
	height: 48px;
	margin-bottom: 14px;
	border-radius: var(--r-lg);
	background: var(--surface-sunken);
	color: var(--text-secondary);

	.material-icons {
		font-size: 24px;
	}
}

.coming-soon__title {
	margin: 0 0 8px;
	font-size: var(--fs-15);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
}

.coming-soon__desc {
	max-width: 440px;
	margin: 0 0 18px;
	font-size: var(--fs-12);
	line-height: 1.7;
	color: var(--text-tertiary);
}

.coming-soon__actions {
	display: flex;
	align-items: center;
	gap: 8px;
}
</style>
