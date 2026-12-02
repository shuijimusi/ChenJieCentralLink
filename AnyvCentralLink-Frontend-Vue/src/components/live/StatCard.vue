<template>
  <div class="aw-stat-card">
    <div class="aw-stat-label">
      <span v-if="$slots.icon" :class="`aw-stat-icon ${tone}`"><slot name="icon" /></span>
      {{ label }}
    </div>
    <div class="aw-stat-value">{{ value }}</div>
    <div v-if="detail" class="aw-stat-detail">{{ detail }}</div>
  </div>
</template>

<script setup lang="ts">
/** 统计卡片（对应 React 版 StatCard）。 */
withDefaults(
  defineProps<{ label: string; value: string | number; detail?: string; tone?: 'blue' | 'purple' | 'green' | 'orange' }>(),
  { tone: 'blue' },
);
</script>
