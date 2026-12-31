<template>
	<!-- 简洁模式：先选平台，再进入该平台的签到页 -->
	<SigninWorkspace
		v-if="activePlatform"
		:platform-id="activePlatform"
		@back="activePlatform = ''"
	/>
	<SigninHub
		v-else
		@open="activePlatform = $event"
	/>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import SigninHub from './SigninHub.vue';
import SigninWorkspace from './SigninWorkspace.vue';

const activePlatform = ref('');
</script>
