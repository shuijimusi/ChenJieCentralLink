<template>
  <a-config-provider :locale="zhCN" :theme="themeConfig">
    <div v-if="state === 'loading'" style="height: 100vh; display: grid; place-items: center">
      <a-spin size="large" />
    </div>
    <InitPage v-else-if="state === 'init'" :on-done="onInitDone" />
    <router-view v-else />
  </a-config-provider>
</template>

<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref } from 'vue';
import zhCN from 'ant-design-vue/es/locale/zh_CN';
import { themeConfig } from './theme';
import { systemApi } from './api';
import InitPage from './pages/Init/InitPage.vue';

/** 未初始化时先进入企业初始化页，完成后进入登录页（对应 React 版 InitGate）。 */
const state = ref<'loading' | 'init' | 'ready'>('loading');

/**
 * 全站下拉候选列表滚轮降速：按 0.28 倍位移并限制单次最大位移，
 * 鼠标滚轮一格约 28px、触控板连续滑动也不会一滑到底。
 */
const WHEEL_FACTOR = 0.28;
const WHEEL_MAX_STEP = 48;

const onGlobalWheel = (event: WheelEvent) => {
  const target = event.target as HTMLElement | null;
  if (!target) return;
  const dropdown = target.closest(
    '.ant-select-dropdown, .ant-picker-dropdown, .database-select-dropdown',
  ) as HTMLElement | null;
  if (!dropdown) return;
  const holder = (target.closest('.rc-virtual-list-holder')
    || dropdown.querySelector('.rc-virtual-list-holder')) as HTMLElement | null;
  if (!holder || holder.scrollHeight <= holder.clientHeight) return;
  event.preventDefault();
  const unit = event.deltaMode === 1 ? 36 : event.deltaMode === 2 ? holder.clientHeight : 1;
  const step = event.deltaY * unit * WHEEL_FACTOR;
  const limited = Math.max(-WHEEL_MAX_STEP, Math.min(WHEEL_MAX_STEP, step));
  holder.scrollTop += limited;
};

const onInitDone = () => {
  localStorage.removeItem('anyvcentrallink-token');
  localStorage.removeItem('anyvcentrallink-userName');
  localStorage.removeItem('ZR-Token');
  window.location.replace('/login');
};

onMounted(() => {
  document.addEventListener('wheel', onGlobalWheel, { capture: true, passive: false });
  systemApi
    .initStatus()
    .then((status) => (state.value = status.initialized ? 'ready' : 'init'))
    .catch(() => (state.value = 'ready'));
});

onBeforeUnmount(() => {
  document.removeEventListener('wheel', onGlobalWheel, { capture: true });
});
</script>
