<template>
  <div class="lp-tableFooter">
    <span>{{ totalText ?? `共 ${total} 条` }}</span>
    <div class="lp-pagerRight">
      <a-select
        size="small"
        class="lp-pageSize"
        :value="pageSize"
        :options="pageSizeOptions"
        @change="onSizeChange"
      />
      <a-pagination
        :current="page"
        :page-size="pageSize"
        :total="total"
        size="small"
        :show-size-changer="false"
        :show-quick-jumper="false"
        @change="(p) => emit('update:page', p)"
      />
      <span class="lp-jumpLabel">跳至</span>
      <a-input
        size="small"
        :value="jump"
        style="width: 44px; text-align: center"
        @update:value="(v) => (jump = String(v).replace(/[^\d]/g, ''))"
        @press-enter="doJump"
        @blur="doJump"
      />
      <span class="lp-jumpLabel">页</span>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';

/** 表格底部分页（对应 React 版 TableFooter）。 */
const props = defineProps<{ total: number; totalText?: string; page: number; pageSize: number }>();
const emit = defineEmits<{
  'update:page': [number];
  'update:pageSize': [number];
}>();

const jump = ref('');
const pageSizeOptions = [20, 50, 100].map((v) => ({ label: `${v} 条/页`, value: v }));
const maxPage = computed(() => Math.max(1, Math.ceil(props.total / props.pageSize)));

const onSizeChange = (size: number) => {
  emit('update:pageSize', size);
  emit('update:page', 1);
};

const doJump = () => {
  const n = Number(jump.value);
  if (Number.isFinite(n) && n >= 1) emit('update:page', Math.min(Math.floor(n), maxPage.value));
  jump.value = '';
};
</script>
