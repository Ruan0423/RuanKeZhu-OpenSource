<template>
	<StudyHub @open="openPlatform" />
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router';
import StudyHub from '../../components/study/StudyHub.vue';

const router = useRouter();

function openPlatform(platformId: string) {
	router.push(`/study/${platformId}`);
}
</script>
