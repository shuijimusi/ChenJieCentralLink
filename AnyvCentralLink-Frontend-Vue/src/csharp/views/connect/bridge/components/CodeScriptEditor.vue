<template>
  <div class="code-script-editor" :class="{ 'is-disabled': !model.enabled }">
    <!-- 标题栏：标题 + 启用开关 -->
    <div class="cse-header">
      <div class="cse-title">
        <span class="cse-title-text">{{ title }}</span>
        <el-tag v-if="badge" size="small" :type="badgeType" effect="plain">{{ badge }}</el-tag>
      </div>
      <div v-if="showEnabled" class="cse-header-right">
        <span class="cse-switch-label">{{ model.enabled ? '已启用' : '未启用' }}</span>
        <el-switch v-model="model.enabled" :disabled="disabled" @change="onEnabledChange" />
      </div>
    </div>

    <!-- 说明 -->
    <div v-if="description" class="cse-desc">{{ description }}</div>

    <!-- 代码编辑器：未启用时收起，避免占版面 -->
    <div v-show="model.enabled" class="cse-body">
      <!-- focus/blur 暴露给父组件：父组件据此决定"编辑中不跑、失焦才跑"（如脚本预览） -->
      <div
        ref="editorHost"
        class="cse-editor"
        :class="{ 'is-error': !!error }"
        @focusin="emit('focus')"
        @focusout="emit('blur')"
      ></div>

      <div class="cse-toolbar">
        <el-button size="small" text type="primary" icon="MagicStick" :disabled="disabled" @click="applyTemplate">
          插入示例模板
        </el-button>
        <el-button size="small" text icon="RefreshLeft" :disabled="disabled || !model.code" @click="clearCode">
          清空
        </el-button>
        <div class="cse-timeout">
          <span class="cse-timeout-label">超时</span>
          <el-input-number
            v-model="model.timeoutMs"
            size="small"
            :min="100"
            :max="30000"
            :step="500"
            controls-position="right"
            style="width: 120px"
            :disabled="disabled"
            @change="onTimeoutChange"
          />
          <span class="cse-timeout-unit">毫秒</span>
        </div>
      </div>

      <!-- 执行错误（来自测试请求） -->
      <el-alert
        v-if="error"
        class="cse-error"
        type="error"
        :closable="false"
        show-icon
        :title="error"
      />

      <!-- 可用变量 / 内置函数速查 -->
      <el-collapse v-if="variables.length || helpers.length" class="cse-help">
        <el-collapse-item name="help">
          <template #title>
            <el-icon><InfoFilled /></el-icon>
            <span style="margin-left: 6px">可用变量与内置函数</span>
          </template>
          <div v-if="variables.length" class="cse-help-group">
            <div class="cse-help-label">可用变量</div>
            <div v-for="v in variables" :key="v.name" class="cse-help-row">
              <code class="cse-code">{{ v.name }}</code>
              <span class="cse-help-desc">{{ v.desc }}</span>
            </div>
          </div>
          <div v-if="helpers.length" class="cse-help-group">
            <div class="cse-help-label">内置函数</div>
            <div v-for="h in helpers" :key="h.name" class="cse-help-row">
              <code class="cse-code">{{ h.name }}</code>
              <span class="cse-help-desc">{{ h.desc }}</span>
            </div>
          </div>
        </el-collapse-item>
      </el-collapse>
    </div>
  </div>
</template>

<script setup>
import { onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue'
import { InfoFilled } from '@element-plus/icons-vue'
import { basicSetup } from 'codemirror'
import { EditorView } from '@codemirror/view'
import { EditorState } from '@codemirror/state'
import { javascript } from '@codemirror/lang-javascript'

const props = defineProps({
  // 绑定值：{ enabled, code, timeoutMs }
  modelValue: {
    type: Object,
    default: () => ({ enabled: false, code: '', timeoutMs: 3000 })
  },
  title: { type: String, default: '代码操作' },
  badge: { type: String, default: '' },
  badgeType: { type: String, default: 'info' },
  description: { type: String, default: '' },
  template: { type: String, default: '' },
  variables: { type: Array, default: () => [] },
  helpers: { type: Array, default: () => [] },
  error: { type: String, default: '' },
  disabled: { type: Boolean, default: false },
  // 是否显示右上角“启用”开关。连接流脚本节点本身存在即启用，可设为 false。
  showEnabled: { type: Boolean, default: true },
  // 编辑器高度
  height: { type: String, default: '240px' }
})

// focus / blur：编辑器区域的焦点变化（供父组件做"失焦才执行"的预览）
const emit = defineEmits(['update:modelValue', 'focus', 'blur'])

// 用 reactive 包裹，便于 el-switch / el-input-number 直接双向绑定
const model = reactive({
  enabled: false,
  code: '',
  timeoutMs: 3000
})

const editorHost = ref(null)
let view = null
// 标记「变更来自编辑器内部」，避免 watch 回写造成光标跳动
let syncingFromEditor = false

/** 把 props 同步到内部 model */
function syncFromProps() {
  const src = props.modelValue || {}
  model.enabled = !!src.enabled
  model.code = src.code || ''
  model.timeoutMs = Number(src.timeoutMs) > 0 ? Number(src.timeoutMs) : 3000
}

/** 把内部 model 回写给父组件 */
function emitChange() {
  emit('update:modelValue', {
    enabled: model.enabled,
    code: model.code,
    timeoutMs: model.timeoutMs
  })
}

function onEnabledChange() {
  // 首次启用且没有代码时，自动填充示例模板，降低上手成本
  if (model.enabled && !model.code && props.template) {
    model.code = props.template
    applyCodeToEditor(model.code)
  }
  emitChange()
}

function onTimeoutChange() {
  emitChange()
}

function applyTemplate() {
  model.code = props.template || ''
  applyCodeToEditor(model.code)
  emitChange()
}

function clearCode() {
  model.code = ''
  applyCodeToEditor('')
  emitChange()
}

/** 用外部值覆盖编辑器内容（不触发回写循环） */
function applyCodeToEditor(code) {
  if (!view) return
  syncingFromEditor = true
  view.dispatch({
    changes: { from: 0, to: view.state.doc.length, insert: code || '' }
  })
  syncingFromEditor = false
}

/** 创建 CodeMirror 实例 */
function createEditor() {
  if (!editorHost.value) return
  view = new EditorView({
    state: EditorState.create({
      doc: model.code || '',
      extensions: [
        basicSetup,
        javascript(),
        EditorView.lineWrapping,
        EditorView.theme({
          '&': { height: props.height, fontSize: '13px' },
          '.cm-scroller': {
            fontFamily: 'Consolas, Monaco, "Courier New", monospace',
            lineHeight: '1.6'
          },
          '.cm-content': { padding: '8px 0' },
          '.cm-gutters': { background: '#fafafa', borderRight: '1px solid #ebeef5' }
        }),
        EditorView.updateListener.of((update) => {
          if (!update.docChanged || syncingFromEditor) return
          model.code = update.state.doc.toString()
          emitChange()
        })
      ]
    }),
    parent: editorHost.value
  })
}

onMounted(() => {
  syncFromProps()
  createEditor()
})

onBeforeUnmount(() => {
  if (view) {
    view.destroy()
    view = null
  }
})

// 父组件回填数据（如打开配置页、导入配置）时同步进编辑器
watch(
  () => props.modelValue,
  () => {
    const before = { ...model }
    syncFromProps()
    if (model.code !== before.code) {
      applyCodeToEditor(model.code)
    }
  },
  { deep: true }
)

// 启用状态变化时，编辑器容器从 v-show 显示出来需要重新测量尺寸
watch(
  () => model.enabled,
  async (val) => {
    if (val && view) {
      await Promise.resolve()
      view.requestMeasure()
    }
  }
)
</script>

<style scoped>
.code-script-editor {
  border: 1px solid #ebeef5;
  border-radius: 6px;
  background: #fff;
  padding: 12px 14px;
  margin-bottom: 16px;
}

.code-script-editor.is-disabled {
  background: #fafcff;
}

.cse-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.cse-title {
  display: flex;
  align-items: center;
  gap: 8px;
}

.cse-title-text {
  font-weight: 600;
  font-size: 14px;
  color: #303133;
}

.cse-header-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.cse-switch-label {
  font-size: 12px;
  color: #909399;
}

.cse-desc {
  margin-top: 6px;
  font-size: 12px;
  color: #909399;
  line-height: 1.7;
}

.cse-body {
  margin-top: 12px;
}

.cse-editor {
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  overflow: hidden;
}

.cse-editor.is-error {
  border-color: #f56c6c;
}

.cse-editor :deep(.cm-editor) {
  outline: none;
}

.cse-editor :deep(.cm-editor.cm-focused) {
  outline: none;
}

.cse-toolbar {
  display: flex;
  align-items: center;
  margin-top: 8px;
  gap: 4px;
}

.cse-timeout {
  margin-left: auto;
  display: flex;
  align-items: center;
  gap: 6px;
}

.cse-timeout-label,
.cse-timeout-unit {
  font-size: 12px;
  color: #909399;
}

.cse-error {
  margin-top: 10px;
}

.cse-help {
  margin-top: 10px;
  border-top: none;
}

.cse-help-group {
  margin-bottom: 10px;
}

.cse-help-label {
  font-size: 12px;
  font-weight: 600;
  color: #606266;
  margin-bottom: 6px;
}

.cse-help-row {
  display: flex;
  align-items: baseline;
  gap: 10px;
  padding: 2px 0;
}

.cse-code {
  flex-shrink: 0;
  min-width: 190px;
  font-family: Consolas, Monaco, monospace;
  font-size: 12px;
  color: #409eff;
  background: #f4f8ff;
  padding: 1px 6px;
  border-radius: 3px;
}

.cse-help-desc {
  font-size: 12px;
  color: #909399;
  line-height: 1.6;
}
</style>
