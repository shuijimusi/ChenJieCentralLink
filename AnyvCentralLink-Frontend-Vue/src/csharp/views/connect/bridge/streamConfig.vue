<template>
  <div class="app-container stream-bridge-page">
    <el-page-header @back="goBack" content="连接流连接器配置" />

    <el-card shadow="never" class="cfg-card">
      <el-form label-width="120px">
        <el-form-item label="连接器">
          <el-tag effect="plain">{{ bridgeName || ('ID=' + bridgeId) }}</el-tag>
          <el-tag type="warning" effect="plain" style="margin-left: 8px">STREAM</el-tag>
        </el-form-item>

        <el-form-item label="目标连接流" required>
          <el-select
            v-model="form.streamId"
            filterable
            placeholder="选择要调用的连接流"
            style="width: 100%"
            @change="onStreamChange"
          >
            <el-option v-for="s in streamList" :key="s.id" :label="s.name" :value="s.id">
              <span>{{ s.name }}</span>
              <el-tag
                size="small"
                :type="s.isOnline === 1 ? 'success' : 'info'"
                style="margin-left: 8px"
              >
                {{ s.isOnline === 1 ? '已上线' : '未上线' }}
              </el-tag>
            </el-option>
          </el-select>
          <div class="hint">
            外部系统调用这个连接器时，请求体 JSON 会整体作为连接流入参；
            连接流结束节点 data 里的 success / message 会作为业务结果返回。
          </div>
        </el-form-item>

        <el-form-item label="入站接口路径" required>
          <el-input v-model="form.enterPath" placeholder="/updateSupplier">
            <template #prepend>/api</template>
          </el-input>
          <div class="hint">保存后外部系统调用：POST /api{{ form.enterPath || '/xxx' }}</div>
        </el-form-item>
      </el-form>

      <el-divider content-position="left">连接流入参（开始节点定义）</el-divider>
      <el-table v-if="inputFields.length" :data="inputFields" border size="small">
        <el-table-column prop="name" label="参数名" width="220" />
        <el-table-column prop="description" label="说明" />
      </el-table>
      <el-empty
        v-else
        description="该连接流没有在开始节点定义入参，可以直接传空 JSON"
        :image-size="60"
      />

      <div class="actions">
        <el-button type="primary" :loading="saving" @click="handleSave">保存配置</el-button>
        <el-button @click="goBack">返回</el-button>
      </div>
    </el-card>

    <el-card shadow="never" class="cfg-card">
      <template #header>
        <span>测试调用</span>
        <span class="hint" style="margin-left: 8px">只用于验证连接流，不会额外包装数据</span>
      </template>

      <el-alert
        title="测试会真实执行连接流；如果连接流包含 UPDATE 等写操作，会真实修改数据库。"
        type="warning"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />

      <el-input
        v-model="testInput"
        type="textarea"
        :rows="7"
        placeholder='测试入参 JSON，例如：{"oldSupplier":"A供应商032","newSupplier":"B供应商001"}'
      />
      <div class="actions">
        <el-button type="primary" plain :loading="testing" @click="handleTest">执行一次</el-button>
        <span class="hint">测试调用使用已保存的绑定；修改目标连接流后请先保存。</span>
      </div>

      <el-alert
        v-if="testResult"
        :title="testResult.message || (testResult.success ? '执行成功' : '执行失败')"
        :type="testResult.success ? 'success' : 'error'"
        :closable="false"
        show-icon
        style="margin-top: 12px"
      />
      <el-collapse v-if="testResult" style="margin-top: 12px">
        <el-collapse-item title="完整返回 JSON" name="json">
          <pre class="json-preview">{{ JSON.stringify(testResult, null, 2) }}</pre>
        </el-collapse-item>
      </el-collapse>
    </el-card>
  </div>
</template>

<script setup name="BridgeStreamConfig">
import { onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { listStream, getStreamChart } from '@csharp/api/connect/stream'
import {
  getBridgeStreamConfig,
  saveBridgeStreamConfig,
  testBridgeStream
} from '@csharp/api/connect/bridgeStreamConfig'

const { proxy } = getCurrentInstance()
const route = useRoute()
const router = useRouter()

const bridgeId = Number(route.query.id || 0)
const bridgeName = ref(route.query.name || '')

const streamList = ref([])
const inputFields = ref([])
const saving = ref(false)
const testing = ref(false)
const testInput = ref('{}')
const testResult = ref(null)

const form = reactive({
  streamId: null,
  enterPath: ''
})

function goBack() {
  router.back()
}

async function loadStreams() {
  try {
    const res = await listStream({ pageNum: 1, pageSize: 500 })
    streamList.value = res.data?.result || res.data?.rows || []
  } catch (e) {
    streamList.value = []
  }
}

async function loadConfig() {
  if (!bridgeId) return
  try {
    const res = await getBridgeStreamConfig(bridgeId)
    const cfg = res.data || {}
    bridgeName.value = cfg.bridgeName || bridgeName.value
    form.streamId = cfg.streamId || null
    form.enterPath = cfg.enterPath || `/${bridgeId}`
    if (form.streamId) await onStreamChange(form.streamId)
  } catch (e) {
    form.enterPath = form.enterPath || `/${bridgeId}`
  }
}

/** 读取目标连接流开始节点的 inputs，展示给配置人/调用方 */
async function onStreamChange(streamId) {
  inputFields.value = []
  if (!streamId) return
  try {
    const res = await getStreamChart(streamId)
    const chartData = res.data?.chartData ?? res.data?.data?.chartData
    if (!chartData) return

    const cells = (JSON.parse(chartData).cells || [])
    const seen = new Set()
    const fields = []
    for (const c of cells) {
      if (c.shape !== 'start-node') continue
      const inputs = Array.isArray(c.data?.inputs) ? c.data.inputs : []
      for (const x of inputs) {
        const name = (typeof x === 'string' ? x : x?.name || '').trim()
        if (!name || seen.has(name.toLowerCase())) continue
        seen.add(name.toLowerCase())
        fields.push({
          name,
          description: typeof x === 'string' ? '' : (x.description || '')
        })
      }
    }
    inputFields.value = fields
  } catch (e) {
    inputFields.value = []
  }
}

function normalizePath() {
  let p = (form.enterPath || '').trim()
  if (!p) return ''
  if (!p.startsWith('/')) p = '/' + p
  return p
}

async function handleSave() {
  if (!form.streamId) {
    proxy.$modal.msgWarning('请选择目标连接流')
    return
  }
  const enterPath = normalizePath()
  if (!enterPath) {
    proxy.$modal.msgWarning('请填写入站接口路径')
    return
  }

  saving.value = true
  try {
    await saveBridgeStreamConfig({
      bridgeId,
      streamId: form.streamId,
      enterPath
    })
    form.enterPath = enterPath
    proxy.$modal.msgSuccess('保存成功')
  } catch (e) {
    proxy.$modal.msgError('保存失败：' + (e.message || ''))
  } finally {
    saving.value = false
  }
}

async function handleTest() {
  if (!form.streamId) {
    proxy.$modal.msgWarning('请先选择目标连接流')
    return
  }
  let inputJson = testInput.value
  if (!inputJson || !inputJson.trim()) inputJson = '{}'
  try {
    JSON.parse(inputJson)
  } catch {
    proxy.$modal.msgError('测试入参不是合法 JSON')
    return
  }

  testing.value = true
  testResult.value = null
  try {
    const res = await testBridgeStream({ bridgeId, inputJson })
    testResult.value = res.data || {}
  } catch (e) {
    testResult.value = { success: false, message: e.message || '请求失败' }
  } finally {
    testing.value = false
  }
}

onMounted(async () => {
  await loadStreams()
  await loadConfig()
})
</script>

<style scoped>
.stream-bridge-page {
  padding-bottom: 24px;
}
.cfg-card {
  margin-top: 16px;
}
.hint {
  color: #909399;
  font-size: 12px;
  line-height: 1.6;
  margin-top: 4px;
}
.actions {
  margin-top: 16px;
  display: flex;
  gap: 12px;
}
.json-preview {
  max-height: 420px;
  overflow: auto;
  background: #f5f7fa;
  padding: 12px;
  border-radius: 4px;
  font-size: 12px;
  line-height: 1.5;
}
</style>
