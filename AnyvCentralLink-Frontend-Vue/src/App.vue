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
import { onMounted, ref } from 'vue';
import zhCN from 'ant-design-vue/es/locale/zh_CN';
import { themeConfig } from './theme';
import { systemApi } from './api';
import { clearToken } from './utils/tokenStorage';
import InitPage from './pages/Init/InitPage.vue';

/** 未初始化时先进入企业初始化页，完成后进入登录页（对应 React 版 InitGate）。 */
const state = ref<'loading' | 'init' | 'ready'>('loading');

const onInitDone = () => {
  clearToken();
  localStorage.removeItem('anyvcentrallink-userName');
  localStorage.removeItem('ZR-Token');
  window.location.replace('/login');
};

onMounted(() => {
  systemApi
    .initStatus()
    .then((status) => (state.value = status.initialized ? 'ready' : 'init'))
    .catch(() => (state.value = 'ready'));
});
</script>
