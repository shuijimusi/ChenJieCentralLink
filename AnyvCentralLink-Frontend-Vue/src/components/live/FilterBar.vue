<template>
  <div :class="noPad ? 'lp-filterBar lp-filterBarNoPad' : 'lp-filterBar'">
    <slot />
  </div>
</template>

<script setup lang="ts">
/** 筛选栏容器（对应 React 版 FilterBar）。 */
defineProps<{ noPad?: boolean }>();
</script>
