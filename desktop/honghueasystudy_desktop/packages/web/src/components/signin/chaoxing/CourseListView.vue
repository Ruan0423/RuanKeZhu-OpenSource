<template>
	<div class="cx-courses">
		<div class="cx-courses__toolbar">
			<a-input
				v-model="search"
				size="small"
				placeholder="搜索课程 / 教师"
				allow-clear
				class="cx-courses__search"
			>
				<template #prefix><Icon type="search" /></template>
			</a-input>
			<div class="cx-courses__stats">
				<a-tag color="arcoblue">课程 {{ groups.length }}</a-tag>
				<a-tag
					v-if="pendingTotal"
					color="red"
				>
					待签到 {{ pendingTotal }}
				</a-tag>
				<a-tag
					v-else
					color="green"
				>
					暂无待签到
				</a-tag>
			</div>
			<span class="cx-courses__grow" />
			<a-button
				size="small"
				:loading="loading"
				@click="emits('refresh')"
			>
				<template #icon><Icon type="refresh" /></template>
				刷新课程
			</a-button>
		</div>

		<a-alert
			v-if="message"
			type="warning"
			class="cx-courses__message"
		>
			{{ message }}
		</a-alert>

		<div
			v-if="loading && !groups.length"
			class="cx-courses__loading"
		>
			<a-spin />
			<span>正在读取课程和签到活动…</span>
		</div>

		<div
			v-else-if="!filtered.length"
			class="cx-courses__empty"
		>
			<Icon
				type="inbox"
				class="cx-courses__empty-icon"
			/>
			<p>{{ search ? '没有匹配的课程' : '当前账号没有可显示的课程' }}</p>
			<span v-if="!search">请确认账号已加入课程，或稍后刷新重试。</span>
		</div>

		<div
			v-else
			class="cx-courses__grid"
		>
			<button
				v-for="group in filtered"
				:key="`${group.course.courseId}::${group.course.classId}`"
				class="course-card"
				type="button"
				@click="emits('open', group)"
			>
				<div class="course-card__head">
					<span class="course-card__title">{{ courseTitle(group.course) }}</span>
					<a-tag
						v-if="pendingCount(group)"
						color="red"
						size="small"
					>
						待签到 {{ pendingCount(group) }}
					</a-tag>
					<a-tag
						v-else-if="group.error"
						color="orange"
						size="small"
					>
						读取失败
					</a-tag>
					<a-tag
						v-else-if="group.activities.length"
						color="green"
						size="small"
					>
						已签到
					</a-tag>
					<a-tag
						v-else
						color="gray"
						size="small"
					>
						暂无签到
					</a-tag>
				</div>
				<div class="course-card__sub">
					{{ courseSubtitle(group.course) || '未提供教师 / 班级信息' }}
				</div>

				<div
					v-if="group.activities.length"
					class="course-card__activities"
				>
					<div
						v-for="activity in group.activities.slice(0, 2)"
						:key="activity.activeId"
						class="course-card__activity"
					>
						<span class="course-card__type">{{ activityTypeName(activity) }}</span>
						<span class="course-card__name">{{ activity.name }}</span>
						<span class="course-card__time">{{ activityTimeText(activity.startTime) }}</span>
					</div>
					<div
						v-if="group.activities.length > 2"
						class="course-card__more"
					>
						还有 {{ group.activities.length - 2 }} 个活动
					</div>
				</div>
				<div
					v-else-if="group.error"
					class="course-card__error"
				>
					{{ group.error }}
				</div>
				<div
					v-else
					class="course-card__quiet"
				>
					当前没有进行中的签到
				</div>
			</button>
		</div>
	</div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import type { CourseActivityGroup, SigninActivity } from '@honghu-desktop/app';
import Icon from '../../Icon.vue';
import { activityTimeText, activityTypeName, courseSubtitle, courseTitle } from '../../../utils/signin';

const props = defineProps<{
	groups: CourseActivityGroup[];
	loading: boolean;
	message: string;
}>();

const emits = defineEmits<{
	(e: 'refresh'): void;
	(e: 'open', group: CourseActivityGroup): void;
}>();

const search = ref('');

const filtered = computed(() => {
	const keyword = search.value.trim().toLowerCase();
	if (!keyword) return props.groups;
	return props.groups.filter((group) => {
		const text = `${courseTitle(group.course)} ${courseSubtitle(group.course)}`.toLowerCase();
		return text.includes(keyword);
	});
});

const pendingTotal = computed(() =>
	props.groups.reduce((total, group) => total + pendingCount(group), 0)
);

function pendingCount(group: CourseActivityGroup) {
	return group.activities.filter((activity: SigninActivity) => !activity.signed).length;
}
</script>

<style scoped lang="less">
.cx-courses {
	display: flex;
	flex-direction: column;
	gap: 14px;
}

.cx-courses__toolbar {
	display: flex;
	align-items: center;
	gap: 10px;
	flex-wrap: wrap;
}

.cx-courses__search {
	width: 220px;
}

.cx-courses__stats {
	display: flex;
	align-items: center;
	gap: 6px;
}

.cx-courses__grow {
	flex: 1;
}

.cx-courses__message {
	margin: 0;
}

.cx-courses__loading,
.cx-courses__empty {
	display: flex;
	flex-direction: column;
	align-items: center;
	justify-content: center;
	gap: 10px;
	padding: 64px 20px;
	color: var(--text-tertiary);
	font-size: var(--fs-12);
	border: 1px dashed var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-sunken);
}

.cx-courses__empty p {
	margin: 0;
	font-size: var(--fs-13);
	color: var(--text-secondary);
}

.cx-courses__empty-icon {
	font-size: 30px;
	color: var(--text-tertiary);
}

.cx-courses__grid {
	display: grid;
	grid-template-columns: repeat(auto-fill, minmax(260px, 1fr));
	gap: 12px;
}

.course-card {
	display: flex;
	flex-direction: column;
	gap: 8px;
	padding: 14px;
	text-align: left;
	border: 1px solid var(--border-subtle);
	border-radius: var(--r-md);
	background: var(--surface-panel);
	color: inherit;
	font-family: inherit;
	cursor: pointer;
	transition:
		border-color var(--dur-2) var(--ease-std),
		box-shadow var(--dur-2) var(--ease-std),
		transform var(--dur-2) var(--ease-std);

	&:hover {
		border-color: var(--accent-border);
		box-shadow: var(--shadow-sm);
		transform: translateY(-1px);
	}
}

.course-card__head {
	display: flex;
	align-items: flex-start;
	justify-content: space-between;
	gap: 8px;
}

.course-card__title {
	font-size: var(--fs-14);
	font-weight: var(--fw-semibold);
	color: var(--text-primary);
	line-height: 1.4;
	word-break: break-all;
}

.course-card__sub {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
	line-height: 1.5;
}

.course-card__activities {
	display: flex;
	flex-direction: column;
	gap: 5px;
	padding-top: 8px;
	border-top: 1px dashed var(--border-subtle);
}

.course-card__activity {
	display: flex;
	align-items: center;
	gap: 6px;
	font-size: var(--fs-11);
	color: var(--text-secondary);
}

.course-card__type {
	flex: 0 0 auto;
	padding: 1px 6px;
	border-radius: var(--r-xs);
	background: var(--surface-sunken);
	color: var(--text-tertiary);
}

.course-card__name {
	flex: 1;
	overflow: hidden;
	text-overflow: ellipsis;
	white-space: nowrap;
}

.course-card__time {
	font-variant-numeric: tabular-nums;
	color: var(--text-tertiary);
}

.course-card__more,
.course-card__quiet,
.course-card__error {
	font-size: var(--fs-11);
	color: var(--text-tertiary);
}

.course-card__error {
	color: rgb(var(--orange-6));
}
</style>
