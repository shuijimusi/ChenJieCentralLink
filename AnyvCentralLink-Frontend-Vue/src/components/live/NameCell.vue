<template>
  <span style="display: inline-flex; align-items: center; gap: 8px; min-width: 0">
    <span v-if="$slots.icon" style="display: inline-flex; flex-shrink: 0">
      <slot name="icon" />
    </span>
    <span class="lp-tableName" :title="typeof label === 'string' ? label : undefined" @click="emit('click')">
      {{ label }}
    </span>
  </span>
</template>

<script setup lang="ts">
/** 表格名称列（蓝色链接 + 可选图标），对应 React 版 NameCell。 */
defineProps<{ label: string }>();
const emit = defineEmits<{ click: [] }>();
</script>
