<template>
  <iframe
    ref="frameRef"
    :key="src"
    :src="src"
    title="C# 平台页面"
    :style="{ display: 'block', width: '100%', height: '100%', border: 0, background: '#fff' }"
    @load="stripLegacyShell"
  />
</template>

<script setup lang="ts">
import { computed, ref } from 'vue';
import { useRoute } from 'vue-router';

/** C# 平台（ZR._vue）页面内嵌容器：来源与 React 版 LegacyEmbedPage 一致。 */
const route = useRoute();
const frameRef = ref<HTMLIFrameElement | null>(null);
const src = computed(() => String(route.meta.legacy || '/legacy/'));

const EMBED_STYLE = `
  .sidebar, .navbar, .tags-view, .el-header, .el-footer, .settings-container { display: none !important; }
  .main-container { margin-left: 0 !important; }
  .app-main { padding: 0 !important; min-height: 100vh !important; }
  .route-switch-shell { padding: 0 !important; }
  .app-layout { height: 100vh !important; }
`;

function stripLegacyShell() {
  const doc = frameRef.value?.contentDocument;
  if (!doc || doc.getElementById('anyv-embed-style')) return;
  const style = doc.createElement('style');
  style.id = 'anyv-embed-style';
  style.textContent = EMBED_STYLE;
  doc.head.appendChild(style);
  doc.addEventListener('click', () => {
    setTimeout(() => {
      if (!doc.getElementById('anyv-embed-style')) doc.head.appendChild(style);
    }, 300);
  });
}
</script>
