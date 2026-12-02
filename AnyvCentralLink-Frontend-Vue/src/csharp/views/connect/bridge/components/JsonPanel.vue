<template>
  <!-- JSON 控制面板（纯黑主题，自动格式化）
       独立子组件：jsonText 更新只 re-render 本面板，
       避免拖累外层 el-table 全量重渲染（卡顿优化关键点） -->
  <div class="json-control-panel">
    <div class="json-panel-header">
      <div class="json-panel-title">
        <el-icon><Document /></el-icon>
        <span>JSON</span>
      </div>
      <el-button
        v-if="templateJson"
        type="primary"
        link
        size="small"
        class="template-tab"
        @click="fillTemplate"
      >示例模板</el-button>
    </div>
    <div class="json-panel-body">
      <el-input
        v-model="draft"
        type="textarea"
        :rows="12"
        :placeholder="jsonPlaceholder"
        class="json-textarea"
        @blur="onBlur"
        @paste="onPaste"
        @keydown.tab="onTabKey"
      />
      <div v-if="error" class="json-error">
        <el-icon><WarningFilled /></el-icon>
        <span>{{ error }}</span>
      </div>
    </div>
  </div>
</template>

<script setup>
import { Document, WarningFilled } from '@element-plus/icons-vue'

const props = defineProps({
  // 外部维护的 JSON 文本（表格 → JSON 防抖同步）
  modelValue: {
    type: String,
    default: ''
  },
  // 可选：JSON 模板（空框按 Tab 或点击「示例模板」自动填入）
  templateJson: {
    type: String,
    default: ''
  }
})
const emit = defineEmits(['apply'])

const jsonPlaceholder = computed(() => props.templateJson
  ? '聚焦后按 Tab 或点击右上角「示例模板」自动填入：\n' + props.templateJson
  : `输入 JSON，例如：
{
  "userId": "1001",
  "userInfo": {
    "name": "张三",
    "age": 25
  },
  "tags": ["admin", "user"]
}`)

// 本地草稿：textarea 编辑不打扰父组件；外部同步仅在内容不同才覆盖（避免光标跳动）
const draft = ref(props.modelValue)
const error = ref('')

watch(() => props.modelValue, (val) => {
  if (val !== draft.value) draft.value = val
})

// 填入模板到文本框并应用到参数树
function fillTemplate() {
  if (!props.templateJson) return
  draft.value = props.templateJson
  error.value = ''
  validateAndApply(draft.value)
}

// 空框聚焦时按 Tab：自动填入模板（阻止默认焦点跳转）
function onTabKey(e) {
  if (props.templateJson && draft.value.trim() === '') {
    e.preventDefault()
    fillTemplate()
  }
}

// 校验并通知父组件应用到参数树
function validateAndApply(text) {
  if (!text || !text.trim()) {
    error.value = ''
    emit('apply', '')
    return
  }
  let parsed
  try {
    parsed = JSON.parse(text)
  } catch (e) {
    error.value = 'JSON 格式错误：' + e.message
    return
  }
  if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
    error.value = 'JSON 必须是对象（{...}），不能是数组或基本类型'
    return
  }
  error.value = ''
  emit('apply', text)
}

function onBlur() {
  validateAndApply(draft.value)
}

// 粘贴事件：自动格式化 JSON 并应用
function onPaste(e) {
  e.preventDefault()
  const text = (e.clipboardData || window.clipboardData).getData('text')
  try {
    const parsed = JSON.parse(text)
    draft.value = JSON.stringify(parsed, null, 2)
    error.value = ''
    validateAndApply(draft.value)
  } catch {
    // 不是有效的 JSON，直接插入原文本
    const start = e.target.selectionStart
    const end = e.target.selectionEnd
    const value = draft.value
    draft.value = value.substring(0, start) + text + value.substring(end)
    error.value = '粘贴的内容不是有效 JSON'
  }
}
</script>

<style scoped lang="scss">
.json-control-panel {
  margin-bottom: 16px;
  border: 1px solid #303133;
  border-radius: 6px;
  background: #1e1e1e;
  overflow: hidden;
}

.json-panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 6px 12px;
  background: #252526;
  border-bottom: 1px solid #303133;
}

.json-panel-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  font-size: 13px;
  color: #cccccc;

  :deep(.el-icon) {
    color: #569cd6;
  }
}

.json-panel-body {
  padding: 0;
  background: #1e1e1e;
}

.json-textarea {
  :deep(.el-textarea__inner) {
    background: #1e1e1e !important;
    color: #d4d4d4 !important;
    font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
    font-size: 13px;
    line-height: 1.6;
    border: none !important;
    border-radius: 0 !important;
    padding: 12px;
    box-shadow: none !important;
  }
}

.json-error {
  margin: 0;
  padding: 8px 12px;
  background: #3a1d1d;
  border-top: 1px solid #f56c6c;
  color: #f56c6c;
  font-size: 12px;
  display: flex;
  align-items: center;
  gap: 6px;
}
</style>
