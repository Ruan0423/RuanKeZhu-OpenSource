<template>
	<SigninHub @open="openPlatform" />
</template>

<script setup lang="ts">
import { useRouter } from 'vue-router';
import SigninHub from '../../components/signin/SigninHub.vue';

const router = useRouter();

function openPlatform(platformId: string) {
	router.push(`/signin/${platformId}`);
}
</script>
