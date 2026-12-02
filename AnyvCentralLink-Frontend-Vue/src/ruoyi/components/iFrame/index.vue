<template>
  <div v-loading="loading" class="ruoyi-iframeWrap" :style="{ height }">
    <iframe :src="url" frameborder="no" style="width: 100%; height: 100%; border: 0" scrolling="auto" />
  </div>
</template>

<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue';

const props = defineProps({
  src: {
    type: String,
    required: true,
  },
});

const wrapHeight = () => `${Math.max(document.documentElement.clientHeight - 94.5, 320)}px`;
const height = ref(wrapHeight());
const loading = ref(true);
const url = computed(() => props.src);
const handleResize = () => {
  height.value = wrapHeight();
};

onMounted(() => {
  setTimeout(() => {
    loading.value = false;
  }, 300);
  window.addEventListener('resize', handleResize);
});

onBeforeUnmount(() => {
  window.removeEventListener('resize', handleResize);
});
</script>

<style scoped>
/* 系统管理内容区是 flex 布局，容器必须占满剩余宽度，否则 iframe 会收缩成 300px */
.ruoyi-iframeWrap {
  width: 100%;
  flex: 1 1 auto;
  min-width: 0;
}
</style>
