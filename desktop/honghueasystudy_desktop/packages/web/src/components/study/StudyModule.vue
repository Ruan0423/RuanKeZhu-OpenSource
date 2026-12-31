<template>
	<!-- 简洁模式：先选平台，再进入平台工作页；返回按钮由工作页提供 -->
	<StudyWorkspace
		v-if="activePlatform"
		:platform-id="activePlatform"
		@back="activePlatform = ''"
	/>
	<StudyHub
		v-else
		@open="activePlatform = $event"
	/>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import StudyHub from './StudyHub.vue';
import StudyWorkspace from './StudyWorkspace.vue';

const activePlatform = ref('');
</script>
