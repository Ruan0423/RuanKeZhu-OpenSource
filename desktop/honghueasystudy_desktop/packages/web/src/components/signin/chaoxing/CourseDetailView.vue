<template>
	<div class="cx-detail">
		<div class="cx-detail__head">
			<a-button
				type="text"
				size="small"
				class="cx-detail__back"
				@click="emits('back')"
			>
				<template #icon><Icon type="arrow_back" /></template>
				返回课程
			</a-button>
			<div class="cx-detail__title">
				<h3>{{ courseTitle(group.course) }}</h3>
				<span>{{ courseSubtitle(group.course) || '未提供教师 / 班级信息' }}</span>
			</div>
			<span class="cx-detail__grow" />
			<a-button
				size="small"
				:loading="loading"
				@click="emits('refresh')"
			>
				<template #icon><Icon type="refresh" /></template>
				刷新
			</a-button>
		</div>

		<a-alert
			v-if="group.error"
			type="warning"
			class="cx-detail__alert"
		>
			{{ group.error }}
		</a-alert>

		<div
			v-if="!activities.length"
			class="cx-detail__empty"
		>
			<Icon
				type="event_available"
				class="cx-detail__empty-icon"
			/>
			<p>这门课当前没有进行中的签到</p>
			<span>签到开始后刷新课程即可看到。</span>
		</div>

		<div
			v-else
			class="cx-detail__list"
		>
			<div
				v-for="activity in activities"
				:key="activity.activeId"
				class="activity-card"
			>
				<div class="activity-card__main">
					<div class="activity-card__head">
						<a-tag
							color="arcoblue"
							size="small"
						>
							{{ activityTypeName(activity) }}
						</a-tag>
						<span class="activity-card__name">{{ activity.name }}</span>
						<a-tag
							v-if="activity.signed"
							color="green"
							size="small"
						>
							已签到
						</a-tag>
						<a-tag
							v-else
							color="red"
							size="small"
						>
							待签到
						</a-tag>
					</div>
					<div class="activity-card__meta">
						<span v-if="activity.startTime">开始于 {{ activityTimeText(activity.startTime) }}</span>
						<span v-if="activity.signed && activity.signedTime">签到于 {{ activityTimeText(activity.signedTime) }}</span>
						<span class="activity-card__id">ID {{ activity.activeId }}</span>
					</div>
					<div
						v-if="activity.signedMessage"
						class="activity-card__result"
					>
						{{ activity.signedMessage }}
					</div>
				</div>
				<div class="activity-card__actions">
					<a-button
						type="primary"
						size="small"
						@click="openSign(activity)"
					>
						{{ activity.signed ? '重新签到' : '签到' }}
					</a-button>
				</div>
			</div>
		</div>

		<ActivitySignDialog
			v-model:visible="signVisible"
			:account="account"
			:activity="activeActivity"
			:accounts="accounts"
			@signed="onSigned"
		/>
	</div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import type { CourseActivityGroup, SigninAccountView, SigninActivity } from '@honghu-desktop/app';
import Icon from '../../Icon.vue';
import ActivitySignDialog from './ActivitySignDialog.vue';
import { activityTimeText, activityTypeName, courseSubtitle, courseTitle } from '../../../utils/signin';

const props = defineProps<{
	group: CourseActivityGroup;
	account: SigninAccountView;
	accounts: SigninAccountView[];
	loading: boolean;
}>();

const emits = defineEmits<{
	(e: 'back'): void;
	(e: 'refresh'): void;
	(e: 'signed', activity: SigninActivity): void;
}>();

const activities = computed(() => props.group.activities);
const signVisible = ref(false);
const activeActivity = ref<SigninActivity | null>(null);

function openSign(activity: SigninActivity) {
	activeActivity.value = activity;
	signVisible.value = true;
}

function onSigned(activity: SigninActivity) {
	emits('signed', activity);
	// 签到请求在途时用户可能已打开另一个活动，不能把新弹窗一起关掉
	if (!activeActivity.value || activeActivity.value.activeId === activity.activeId) {
		signVisible.value = false;
	}
}
</script>

<style scoped lang="less">
.cx-detail {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

.cx-detail__head {
	display: flex;
	align-items: center;
	gap: 12px;
	flex-wrap: wrap;
}

.cx-detail__back {
	padding-left: 0;
	color: var(--text-tertiary);

	&:hover {
		color: var(--text-primary);
	}
}

.cx-detail__title {
	display: flex;
	flex-direction: column;
	gap: 2px;
	min-width: 0;

	h3 {
		margin: 0;
		font-size: var(--fs-15);
		font-weight: var(--fw-semibold);
		color: var(--text-primary);
	}

	span {
		font-size: var(--fs-11);
		color: var(--text-tertiary);
	}
}

.cx-detail__grow {
	flex: 1;
}

.cx-detail__alert {
	margin: 0;
}

.cx-detail__empty {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 8px;
	padding: 64px 20px;
	border: 1px dashed var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-sunken);
	color: var(--text-tertiary);
	font-size: var(--fs-12);

	p {
		margin: 0;
		font-size: var(--fs-13);
		color: var(--text-secondary);
	}
}

.cx-detail__empty-icon {
	font-size: 30px;
}

.cx-detail__list {
	display: flex;
	flex-direction: column;
	gap: 10px;
}

.activity-card {
	display: flex;
	align-items: center;
	gap: 12px;
	padding: 14px;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-panel);
}

.activity-card__main {
	display: flex;
	flex-direction: column;
	gap: 6px;
	min-width: 0;
	flex: 1;
}

.activity-card__head {
	display: flex;
	align-items: center;
	gap: 8px;
	flex-wrap: wrap;
}

.activity-card__name {
	font-size: var(--fs-14);
	font-weight: var(--fw-medium);
	color: var(--text-primary);
}

.activity-card__meta {
	display: flex;
	align-items: center;
	gap: 10px;
	flex-wrap: wrap;
	font-size: var(--fs-11);
	color: var(--text-tertiary);
	font-variant-numeric: tabular-nums;
}

.activity-card__id {
	opacity: 0.7;
}

.activity-card__result {
	font-size: var(--fs-11);
	color: rgb(var(--green-6));
}

.activity-card__actions {
	flex: 0 0 auto;
}
</style>
