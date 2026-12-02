<template>
  <div class="app-container">
    <!-- 顶部信息栏 -->
    <el-card shadow="never" style="margin-bottom: 16px">
      <div style="display: flex; align-items: center; justify-content: space-between; gap: 24px">
        <!-- 左侧信息组：从「返回」到「描述」，独立成组，避免被右侧按钮的布局影响 -->
        <div style="display: flex; align-items: center; gap: 24px; min-width: 0">
          <el-button text icon="arrow-left" @click="goBack">返回</el-button>
          <el-divider direction="vertical" />
          <span><strong>Bridge 名称：</strong>{{ bridgeName }}</span>
          <span><strong>类型：</strong><el-tag>MCP</el-tag></span>
          <span><strong>描述：</strong>{{ bridgeDesc || '-' }}</span>
          <span><strong>BridgeId：</strong>{{ bridgeId || '-' }}</span>
        </div>
        <!-- AI 助手：普通按钮，靠外层 space-between 固定在信息栏**本行最右端**（不用绝对定位/不跟随描述），弹窗由右上角 × 关闭 -->
        <el-button
          style="flex-shrink: 0"
          type="info"
          plain
          icon="magic-stick"
          @click="aiVisible = true"
        >
          AI 助手
        </el-button>
      </div>
    </el-card>

    <!-- 页面 + AI 助手：左箱子（配置区） + 右箱子（AI 助手） -->
    <div class="page-with-ai">
      <div class="config-layout">
        <el-card shadow="never" style="margin-bottom: 16px">
          <template #header>
            <div style="display: flex; align-items: center; gap: 12px">
              <span>MCP 端点配置（Streamable HTTP）</span>
              <el-tooltip content="MCP Server 的 HTTP 端点地址，如钉钉 MCP 网关：https://mcp-gw.dingtalk.com/server/xxx?key=yyy" placement="top">
                <el-icon><QuestionFilled /></el-icon>
              </el-tooltip>
            </div>
          </template>

          <el-form label-width="110px" class="config-form">
            <el-form-item label="端点地址" required>
              <el-input
                v-model="form.endpointUrl"
                placeholder="https://mcp-gw.dingtalk.com/server/xxx?key=yyy"
                clearable
                :class="{ 'input-error': !form.endpointUrl.trim() }"
              />
              <div v-if="!form.endpointUrl.trim()" class="form-tip warn">端点地址不能为空</div>
              <div v-else class="form-tip">外部 MCP Server 的 Streamable HTTP 端点，鉴权 key 可直接放在地址里，也可拆到下方 Query 参数</div>
            </el-form-item>

            <el-form-item label="请求超时(秒)">
              <el-input-number v-model="form.timeoutSeconds" :min="5" :max="120" style="width: 200px" />
            </el-form-item>
          </el-form>

          <!-- 静态请求头 -->
          <div class="kv-block">
            <div class="kv-title">
              静态请求头（可选，如 Authorization）
              <el-button text type="primary" size="small" icon="plus" @click="addRow(headerRows)">添加</el-button>
            </div>
            <el-table :data="headerRows" border size="small">
              <el-table-column label="Header 名" width="240">
                <template #default="scope">
                  <el-input v-model="scope.row.key" placeholder="如：Authorization" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="值" min-width="280">
                <template #default="scope">
                  <el-input v-model="scope.row.value" placeholder="如：Bearer xxx" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="70" align="center">
                <template #default="scope">
                  <el-button text type="danger" size="small" @click="removeRow(headerRows, scope.$index)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>

          <!-- Query 参数 -->
          <div class="kv-block">
            <div class="kv-title">
              Query 参数（可选，钉钉等用 key 鉴权的网关填这里）
              <el-button text type="primary" size="small" icon="plus" @click="addRow(queryRows)">添加</el-button>
            </div>
            <el-table :data="queryRows" border size="small">
              <el-table-column label="参数名" width="240">
                <template #default="scope">
                  <el-input v-model="scope.row.key" placeholder="如：key" size="small" />
                </template>
              </el-table-column>
              <el-table-column label="值" min-width="280">
                <template #default="scope">
                  <el-input v-model="scope.row.value" placeholder="如：761dxxxx..." size="small" />
                </template>
              </el-table-column>
              <el-table-column label="操作" width="70" align="center">
                <template #default="scope">
                  <el-button text type="danger" size="small" @click="removeRow(queryRows, scope.$index)">删除</el-button>
                </template>
              </el-table-column>
            </el-table>
          </div>

          <div style="display: flex; gap: 12px; margin-top: 16px">
            <el-button type="primary" :loading="testing" @click="handleTest">测试连通</el-button>
            <el-button type="success" :loading="saving" :disabled="!form.endpointUrl.trim()" @click="handleSave">保存配置</el-button>
          </div>
        </el-card>

        <!-- 工具列表 -->
        <el-card shadow="never" style="margin-bottom: 16px">
          <template #header>
            <div style="display: flex; align-items: center; gap: 12px">
              <span>远端工具列表</span>
              <el-tag v-if="tools.length" type="success" size="small">{{ tools.length }} 个工具</el-tag>
            </div>
          </template>
          <el-alert
            v-if="!tools.length"
            title="尚未获取到工具列表：请先填写端点并点击「测试连通」"
            type="info" :closable="false" show-icon />
          <template v-else>
            <el-form label-width="110px">
              <el-form-item label="默认工具">
                <el-select v-model="form.defaultTool" placeholder="技能步骤未指定工具时使用" clearable filterable style="width: 320px">
                  <el-option v-for="t in tools" :key="t.name" :label="t.name" :value="t.name" />
                </el-select>
              </el-form-item>
              <el-form-item label="工具白名单">
                <el-select v-model="enabledTools" placeholder="不选 = 全部允许" multiple filterable clearable style="width: 100%">
                  <el-option v-for="t in tools" :key="t.name" :label="t.name" :value="t.name" />
                </el-select>
              </el-form-item>
            </el-form>
            <el-table :data="tools" border size="small" max-height="360">
              <el-table-column label="工具名" prop="name" width="220" :show-overflow-tooltip="true" />
              <el-table-column label="描述" prop="description" min-width="240" :show-overflow-tooltip="true" />
              <el-table-column label="入参 Schema" min-width="260">
                <template #default="scope">
                  <code class="schema-code">{{ schemaPreview(scope.row.inputSchema) }}</code>
                </template>
              </el-table-column>
              <el-table-column label="操作" width="90" align="center">
                <template #default="scope">
                  <el-button text type="primary" size="small" @click="openCallTest(scope.row)">试调用</el-button>
                </template>
              </el-table-column>
            </el-table>
          </template>
        </el-card>

        <!-- 工具试调用 -->
        <el-card shadow="never" v-if="callTool.name">
          <template #header>
            <span>工具试调用：<strong>{{ callTool.name }}</strong></span>
          </template>
          <el-form label-width="110px">
            <el-form-item label="入参 JSON">
              <el-input v-model="callTool.arguments" type="textarea" :rows="5"
                :placeholder="argsPlaceholder(callTool.inputSchema)" />
              <div class="form-tip">JSON 对象，键名对应该工具入参 Schema 的属性名</div>
            </el-form-item>
            <el-form-item>
              <el-button type="primary" :loading="calling" @click="handleCall">执行</el-button>
            </el-form-item>
          </el-form>
          <el-alert v-if="callResult" :type="callResult.success ? 'success' : 'error'"
            :title="callResult.message" :closable="false" show-icon style="margin-bottom: 12px" />
          <el-input v-if="callResult && callResult.callResult" :model-value="formatJson(callResult.callResult)"
            type="textarea" :rows="8" readonly />
        </el-card>
      </div>

      <!-- 右侧：AI 助手弹窗（默认收起，由右上角「AI 助手」按钮打开、弹窗内 × 关闭） -->
      <AiDock
        v-model:visible="aiVisible"
        title="MCP 配置 AI 助手"
        :context-prompt="aiContextPrompt"
        context-prompt-first-only
        skill-type="MCP"
        scope="bridge"
        persist-key="bridge-mcp-config-ai"
        @turn-done="onAiTurnDone"
      />
    </div>
  </div>
</template>

<script setup name="BridgeMcpConfig">
import { QuestionFilled } from '@element-plus/icons-vue'
import { listMcpConfig, addMcpConfig, testMcpConfig } from '@csharp/api/connect/mcpConfig'
import AiDock from '../components/AiDock.vue'
import { useAiConnectorDraft } from './components/useAiConnectorDraft'
import { normalizeMcpDraft } from './components/aiDraftNormalize'

const { proxy } = getCurrentInstance()
const router = useRouter()
const route = useRoute()

// ============ Bridge 信息 ============
const bridgeId = ref(route.query.id || '')
const bridgeName = ref(route.query.name || '')
// 本页必定是 MCP 连接器：query 没带 type 时按 MCP 兜底（AI 上下文里要回传 type）
const bridgeType = ref(route.query.type || 'MCP')
const bridgeDesc = ref(route.query.describe || '')
const existingConfigId = ref(null)

// ============ 右侧 AI 助手（默认收起，由顶部「AI 助手」按钮打开、弹窗内 × 关闭） ============
const aiVisible = ref(false)

// AI 上下文：只保留一行「我要配置的连接器id=…，type=…」。
// 它**并入新对话的第一条用户消息**（不再走 systemPrompt，见 AiChatFloat.doAsk），
// 且只带首句（contextPromptFirstOnly）——写成用户原话才会被模型当成本轮指令。
const aiContextPrompt = computed(() =>
  `我要配置的连接器id=${bridgeId.value}，type=${bridgeType.value}。` +
  '请严格按本类型对应的配置技能走「分段询问」：先读技能文档，然后一次只问页面上当前这一段需要的字段，' +
  '写入后等我确认再问下一段；严禁把多段要素（请求地址、请求方法、请求头、请求入参、响应字段等）列成一张清单一次问完。'
)

// ============ AI 草稿：每轮对话后把 AI 写进会话工作区的配置应用到页面（边聊边填） ============
// MCP 页没有分步骤表单，约定 step1=端点与鉴权 / step2=工具与超时；应用后不跳转，只刷新表单。
const aiDraft = useAiConnectorDraft({
  getBridgeId: () => bridgeId.value,
  onStep: applyAiDraftStep,
  onError: (msg) => proxy.$modal.msgWarning(msg)
})

/** 一轮对话结束：记住会话ID（首轮才有），然后把 AI 刚写的草稿应用进来 */
function onAiTurnDone(payload) {
  aiDraft.setConversation(payload && payload.conversationId)
  aiDraft.sync()
}

/** 统一成对象（AI 可能给对象，也可能给 JSON 字符串） */
function asObject(v) {
  if (v && typeof v === 'object' && !Array.isArray(v)) return v
  if (typeof v === 'string' && v.trim()) return parseJsonSafe(v) || {}
  return {}
}

/** 统一成数组 */
function asArray(v) {
  if (Array.isArray(v)) return v
  if (typeof v === 'string' && v.trim()) {
    const parsed = parseJsonSafe(v)
    return Array.isArray(parsed) ? parsed : []
  }
  return []
}

/** 应用 AI 草稿（本页无分步，step1/step2 都直接写进同一个表单） */
function applyAiDraftStep(stepIndex, payload) {
  try {
    // AI 常写成 endpoint / headers / tools 这类别名，先归一化；只应用显式给出的键
    const p = normalizeMcpDraft(stepIndex, payload)

    if (stepIndex === 0) {
      // 端点与鉴权
      if (p.endpointUrl !== undefined) form.endpointUrl = p.endpointUrl
      if (p.staticHeaders) headerRows.value = objToRows(p.staticHeaders)
      if (p.queryParams) queryRows.value = objToRows(p.queryParams)
    } else if (stepIndex === 1) {
      // 工具与超时
      if (p.defaultTool !== undefined) form.defaultTool = p.defaultTool
      if (Array.isArray(p.enabledTools)) enabledTools.value = p.enabledTools
      if (p.timeoutSeconds !== undefined) form.timeoutSeconds = p.timeoutSeconds
    } else {
      return
    }

    proxy.$modal.msgSuccess(stepIndex === 0
      ? 'AI 已把「端点与鉴权」填到页面，请核对后继续'
      : 'AI 已把「工具与超时」填到页面，请核对后继续')
  } catch (e) {
    proxy.$modal.msgWarning('应用 AI 配置失败：' + ((e && e.message) || e))
  }
}

function goBack() {
  router.back()
}

// ============ 表单 ============
const form = reactive({
  endpointUrl: '',
  timeoutSeconds: 30,
  defaultTool: ''
})
const headerRows = ref([{ key: '', value: '' }])
const queryRows = ref([{ key: '', value: '' }])
const enabledTools = ref([])
const tools = ref([])

function addRow(rows) {
  rows.value.push({ key: '', value: '' })
}
function removeRow(rows, index) {
  rows.value.splice(index, 1)
}

// KV 行 → 对象（过滤空键）
function rowsToObj(rows) {
  const obj = {}
  rows.value.forEach(r => {
    if (r.key && r.key.trim()) obj[r.key.trim()] = r.value ?? ''
  })
  return obj
}
// 对象 → KV 行
function objToRows(obj) {
  const entries = Object.entries(obj || {})
  return entries.length ? entries.map(([key, value]) => ({ key, value })) : [{ key: '', value: '' }]
}

function schemaPreview(schema) {
  if (!schema) return '-'
  const props = schema.properties || {}
  const keys = Object.keys(props)
  if (!keys.length) return '无入参'
  return keys.map(k => {
    const p = props[k] || {}
    return `${k}:${p.type || 'any'}${schema.required?.includes(k) ? '*' : ''}`
  }).join(', ')
}
function argsPlaceholder(schema) {
  if (!schema?.properties) return '{}'
  const sample = {}
  Object.entries(schema.properties).forEach(([k, p]) => {
    sample[k] = p.type === 'number' || p.type === 'integer' ? 0 : p.type === 'boolean' ? false : ''
  })
  return JSON.stringify(sample)
}
function formatJson(v) {
  try { return JSON.stringify(typeof v === 'string' ? JSON.parse(v) : v, null, 2) } catch { return String(v) }
}

// ============ 测试连通（用表单当前值直连，不依赖已保存配置） ============
const testing = ref(false)
async function handleTest() {
  if (!form.endpointUrl.trim()) {
    proxy.$modal.msgWarning('请先填写端点地址')
    return
  }
  testing.value = true
  try {
    const resp = await testMcpConfig({
      bridgeId: 0,
      endpointUrl: form.endpointUrl.trim(),
      staticHeaders: JSON.stringify(rowsToObj(headerRows)),
      queryParams: JSON.stringify(rowsToObj(queryRows)),
      timeoutSeconds: form.timeoutSeconds
    })
    const data = resp.data || {}
    if (data.success) {
      tools.value = data.tools || []
      // 把连通测试结果交给 AI（写进会话工作区）—— AI 复述连通情况/挑工具时会读它
      aiDraft.uploadTestResult({ success: true, message: data.message || '', tools: data.tools || [] })
      proxy.$modal.msgSuccess(data.message || '连通成功')
    } else {
      tools.value = []
      proxy.$modal.msgError(data.message || '连通失败')
    }
  } catch (e) {
    proxy.$modal.msgError('连通失败：' + (e.message || '网络错误'))
  }
  testing.value = false
}

// ============ 工具试调用 ============
const callTool = reactive({ name: '', inputSchema: null, arguments: '{}' })
const calling = ref(false)
const callResult = ref(null)

function openCallTest(tool) {
  callTool.name = tool.name
  callTool.inputSchema = tool.inputSchema
  callTool.arguments = '{}'
  callResult.value = null
  window.scrollTo({ top: document.body.scrollHeight, behavior: 'smooth' })
}

async function handleCall() {
  if (!callTool.name) return
  let args = {}
  try {
    args = callTool.arguments.trim() ? JSON.parse(callTool.arguments) : {}
  } catch {
    proxy.$modal.msgError('入参不是合法 JSON')
    return
  }
  calling.value = true
  try {
    const resp = await testMcpConfig({
      bridgeId: 0,
      endpointUrl: form.endpointUrl.trim(),
      staticHeaders: JSON.stringify(rowsToObj(headerRows)),
      queryParams: JSON.stringify(rowsToObj(queryRows)),
      timeoutSeconds: form.timeoutSeconds,
      toolName: callTool.name,
      arguments: args
    })
    callResult.value = resp.data || {}
    if (callResult.value.success) {
      proxy.$modal.msgSuccess('调用成功')
    } else {
      proxy.$modal.msgError(callResult.value.message || '调用失败')
    }
  } catch (e) {
    callResult.value = null
    proxy.$modal.msgError('调用失败：' + (e.message || '网络错误'))
  }
  calling.value = false
}

// ============ 保存 ============
const saving = ref(false)
async function handleSave() {
  if (!form.endpointUrl.trim()) {
    proxy.$modal.msgError('端点地址不能为空')
    return
  }
  saving.value = true
  const data = {
    bridgeId: Number(bridgeId.value),
    endpointUrl: form.endpointUrl.trim(),
    staticHeaders: JSON.stringify(rowsToObj(headerRows)),
    queryParams: JSON.stringify(rowsToObj(queryRows)),
    defaultTool: form.defaultTool || '',
    enabledTools: JSON.stringify(enabledTools.value || []),
    timeoutSeconds: form.timeoutSeconds,
    // 端点同步写连接器主表 url（仅列表展示用）
    enterPath: form.endpointUrl.trim()
  }
  if (existingConfigId.value) data.id = Number(existingConfigId.value)
  try {
    await addMcpConfig(data)
    proxy.$modal.msgSuccess('保存成功')
    router.back()
  } catch (e) {
    proxy.$modal.msgError('保存失败：' + (e.message || ''))
  }
  saving.value = false
}

// ============ 加载已有配置 ============
async function loadExistingConfig() {
  if (!bridgeId.value) return
  try {
    const resp = await listMcpConfig({ bridgeId: bridgeId.value, pageNum: 1, pageSize: 1 })
    const rows = resp.data?.result ?? resp.data?.rows ?? []
    if (!rows.length) return // 没有配置，新建模式
    const config = rows[0]
    existingConfigId.value = config.id
    form.endpointUrl = config.endpointUrl || ''
    form.timeoutSeconds = config.timeoutSeconds || 30
    form.defaultTool = config.defaultTool || ''
    headerRows.value = objToRows(parseJsonSafe(config.staticHeaders))
    queryRows.value = objToRows(parseJsonSafe(config.queryParams))
    enabledTools.value = parseJsonSafe(config.enabledTools) || []
  } catch (e) {
    // 加载失败按新建模式处理
  }
}
function parseJsonSafe(text) {
  if (!text) return null
  try { return JSON.parse(text) } catch { return null }
}

;(async () => {
  await loadExistingConfig()
})()
</script>

<style scoped>
.page-with-ai {
  display: flex;
  gap: 16px;
  align-items: stretch;
}
.config-layout {
  flex: 1;
  min-width: 0;
}
.kv-block {
  margin: 8px 0 16px 110px;
}
.kv-title {
  font-weight: 600;
  margin-bottom: 8px;
  display: flex;
  align-items: center;
  gap: 8px;
}
.form-tip {
  font-size: 12px;
  color: var(--el-text-color-secondary);
  line-height: 1.6;
}
.form-tip.warn {
  color: var(--el-color-danger);
}
.input-error :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}
.schema-code {
  font-size: 12px;
  word-break: break-all;
  color: var(--el-text-color-regular);
}
</style>
