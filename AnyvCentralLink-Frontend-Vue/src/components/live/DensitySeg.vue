<template>
  <a-segmented
    class="lp-density"
    size="small"
    :value="value"
    :options="options"
    @change="(v) => emit('update:value', String(v))"
  />
</template>

<script setup lang="ts">
/** 表格密度切换：紧凑 / 标准 / 宽松。 */
defineProps<{ value: string }>();
const emit = defineEmits<{ 'update:value': [string] }>();

const options = [
  { label: '紧凑', value: 'compact' },
  { label: '标准', value: 'standard' },
  { label: '宽松', value: 'loose' },
];
</script>
