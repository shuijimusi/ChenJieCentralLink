<template>
  <button
    ref="root"
    type="button"
    class="lp-leftCollapse"
    :title="collapsed ? '展开左栏' : '收起左栏'"
    :aria-label="collapsed ? '展开左栏' : '收起左栏'"
    :aria-expanded="!collapsed"
    @click="toggle"
  >
    <LeftOutlined v-if="!collapsed" />
    <RightOutlined v-else />
  </button>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';
import { LeftOutlined, RightOutlined } from '@ant-design/icons-vue';

/**
 * spec156：有文件左栏的页面统一加「收起/展开左栏」按钮。
 * 默认展开；收起后左栏隐藏，按钮停在左边缘同一高度，点击重新展开。
 */
const collapsed = ref(false);
const root = ref<HTMLElement | null>(null);
let layout: HTMLElement | null = null;

onMounted(() => {
  layout = (root.value?.closest('.lp-resource') as HTMLElement | null) ?? null;
});

onBeforeUnmount(() => {
  layout?.classList.remove('is-left-collapsed');
});

const toggle = () => {
  collapsed.value = !collapsed.value;
  layout?.classList.toggle('is-left-collapsed', collapsed.value);
};
</script>
