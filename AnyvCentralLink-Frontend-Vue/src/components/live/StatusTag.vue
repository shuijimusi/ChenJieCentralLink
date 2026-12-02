<template>
  <a-tag
    :style="{
      color: cfg.color,
      background: cfg.bg,
      borderColor: cfg.border,
      borderRadius: 4,
      marginInlineEnd: 0,
      fontSize: 12,
      lineHeight: '18px',
    }"
  >
    {{ label ?? cfg.label }}
  </a-tag>
</template>

<script setup lang="ts">
import { computed } from 'vue';

/** 状态标签：配色与文案与 React 版 StatusTag 一致。 */
const props = defineProps<{ status: string; label?: string }>();

const MAP: Record<string, { color: string; label: string; bg: string; border: string }> = {
  active: { color: '#10b981', bg: '#ecfdf5', border: '#a7f3d0', label: '已启用' },
  disabled: { color: '#9ca3af', bg: '#f5f6fa', border: '#e8ecf4', label: '已停用' },
  pending: { color: '#f59e0b', bg: '#fffbeb', border: '#fde68a', label: '待审批' },
  ok: { color: '#10b981', bg: '#ecfdf5', border: '#a7f3d0', label: '连接正常' },
  error: { color: '#ef4444', bg: '#fef2f2', border: '#fecaca', label: '连接异常' },
  testing: { color: '#667eea', bg: '#eef1ff', border: '#d5dcff', label: '测试中' },
  published: { color: '#10b981', bg: '#ecfdf5', border: '#a7f3d0', label: '已发布' },
  draft: { color: '#6b7280', bg: '#f5f6fa', border: '#e8ecf4', label: '草稿' },
  processing: { color: '#667eea', bg: '#eef1ff', border: '#d5dcff', label: '处理中' },
  rejected: { color: '#ef4444', bg: '#fef2f2', border: '#fecaca', label: '已驳回' },
  offline: { color: '#9ca3af', bg: '#f5f6fa', border: '#e8ecf4', label: '已下线' },
  success: { color: '#10b981', bg: '#ecfdf5', border: '#a7f3d0', label: '成功' },
  failed: { color: '#ef4444', bg: '#fef2f2', border: '#fecaca', label: '失败' },
  online: { color: '#10b981', bg: '#ecfdf5', border: '#a7f3d0', label: '在线' },
  revoked: { color: '#ef4444', bg: '#fef2f2', border: '#fecaca', label: '已撤销' },
};

const cfg = computed(
  () => MAP[props.status] ?? { color: '#6b7280', bg: '#f5f6fa', border: '#e8ecf4', label: props.status },
);
</script>
