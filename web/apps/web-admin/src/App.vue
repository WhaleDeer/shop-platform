<template>
  <router-view />
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { loadSiteName, siteName } from '@/utils/brand'

onMounted(async () => {
  await loadSiteName()
  if (siteName.value !== '鲸鹿商城') {
    document.title = document.title.replace('鲸鹿商城', siteName.value)
  }
})
</script>
