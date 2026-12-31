<template>
	<div
		class="page-back-bar"
		:class="{ 'is-compact': compact }"
	>
		<a-button
			type="text"
			size="small"
			class="page-back-bar__btn"
			@click="goBack"
		>
			<Icon type="arrow_back" />
			<span>{{ label }}</span>
		</a-button>
		<h1
			v-if="title"
			class="page-back-bar__title"
		>
			{{ title }}
		</h1>
	</div>
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router';
import Icon from './Icon.vue';

const props = withDefaults(
	defineProps<{
		label?: string;
		title?: string;
		fallback?: string;
		compact?: boolean;
	}>(),
	{
		label: '返回',
		title: '',
		fallback: '/study',
		compact: false
	}
);

const router = useRouter();

function goBack() {
	if (window.history.length > 1) {
		router.back();
	} else {
		router.push(props.fallback);
	}
}
</script>

<style scoped lang="less">
.page-back-bar {
	display: flex;
	align-items: center;
	gap: 10px;
	margin-bottom: 14px;
}

.page-back-bar.is-compact {
	margin-bottom: 0;
}

.page-back-bar__btn {
	padding-left: 4px;
	padding-right: 8px;
	color: var(--text-secondary);
}

.page-back-bar__btn:hover {
	color: var(--text-primary);
}

.page-back-bar__title {
	margin: 0;
	font-size: 22px;
	font-weight: 700;
	line-height: 1.2;
	color: var(--text-primary);
}
</style>
