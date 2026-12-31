<template>
	<StudyWorkspace
		v-if="platform"
		:platform-id="platformId"
		@back="back"
	/>
	<a-empty
		v-else
		class="invalid-platform"
		description="没有找到这个刷课平台"
	>
		<a-button
			type="primary"
			@click="back"
		>
			返回平台列表
		</a-button>
	</a-empty>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { useRoute, useRouter } from 'vue-router';
import StudyWorkspace from '../../components/study/StudyWorkspace.vue';
import { findStudyPlatform } from '../../config/platforms';

const route = useRoute();
const router = useRouter();

const platformId = computed(() => String(route.params.platform || ''));
const platform = computed(() => findStudyPlatform(platformId.value));

function back() {
	router.push('/study');
}
</script>

<style scoped lang="less">
.invalid-platform {
	padding: 64px 24px;
}
</style>
