<template>
  <div class="aw-page-head">
    <div>
      <h2 class="aw-page-title">{{ title }}</h2>
      <div v-if="description" class="aw-page-desc">{{ description }}</div>
    </div>
    <div v-if="$slots.extra" class="aw-page-actions">
      <slot name="extra" />
    </div>
  </div>
</template>

<script setup lang="ts">
/** 页面标题（对应 React 版 PageHeader）。 */
defineProps<{ title: string; description?: string }>();
</script>
