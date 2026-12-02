<template>
  <div class="page-shell" style="height: 100%; display: grid; place-items: center; background: var(--tz-color-bg-layout)">
    <div style="text-align: center; color: var(--tz-color-text-secondary)">
      <div style="font-size: 16px; font-weight: 600; margin-bottom: 8px">
        {{ title || '页面迁移中' }}
      </div>
      <div style="font-size: 13px">
        该页面正在从 React 迁移到 Vue3，接口与样式保持一致，迁移完成后自动替换。
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed } from 'vue';
import { useRoute } from 'vue-router';

const route = useRoute();
const title = computed(() => String(route.meta.title || '页面迁移中'));
</script>
