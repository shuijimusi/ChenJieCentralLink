<template>
  <div class="csharp-ai-placeholder">
    <div class="csharp-ai-placeholder__title">{{ title }}</div>
    <div class="csharp-ai-placeholder__desc">AI 助手尚未接入当前平台后端，页面其余功能可正常使用。</div>
    <el-button size="small" @click="close">关闭</el-button>
  </div>
</template>

<script setup name="AiChatFloat">
import { computed } from 'vue';

const props = defineProps({
  visible: { type: Boolean, default: false },
  embedded: { type: Boolean, default: false },
  showClose: { type: Boolean, default: false },
  showSkillPicker: { type: Boolean, default: false },
  title: { type: String, default: 'AI 助手' },
  welcome: { type: String, default: '' },
  contextPrompt: { type: String, default: '' },
  contextPromptFirstOnly: { type: Boolean, default: false },
  suggestions: { type: Array, default: () => [] },
  skillType: { type: String, default: '' },
  persistKey: { type: String, default: '' },
  scope: { type: String, default: '' },
});

const emit = defineEmits(['update:visible', 'answered', 'turn-done', 'skill-change']);

const panelVisible = computed({
  get: () => props.visible,
  set: (value) => emit('update:visible', value),
});

function close() {
  panelVisible.value = false;
}
</script>

<style scoped>
.csharp-ai-placeholder {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 12px;
  height: 100%;
  min-height: 180px;
  padding: 24px;
  color: var(--el-text-color-secondary);
}
.csharp-ai-placeholder__title {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.csharp-ai-placeholder__desc {
  font-size: 13px;
  text-align: center;
  line-height: 1.6;
}
</style>
