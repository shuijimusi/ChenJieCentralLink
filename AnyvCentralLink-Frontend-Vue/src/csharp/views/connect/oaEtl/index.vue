<template>
  <div class="app-container">
    <div class="pc-head">
      <div>
        <h2 class="pc-title">OA审批同步</h2>
        <p class="pc-sub">
          把钉钉 OA 审批数据（请假、加班、补卡、报销等）同步到 SQL Server。所有配置在页面完成，保存后即可执行全量/增量同步。
        </p>
      </div>
    </div>

    <el-card class="etl-card" header="① 钉钉凭证">
      <el-form label-width="150px">
        <el-row :gutter="16">
          <el-col :span="10">
            <el-form-item label="AppKey">
              <el-input v-model="cfg.appKey" placeholder="ding 开头的字符串" />
            </el-form-item>
          </el-col>
          <el-col :span="10">
            <el-form-item label="AppSecret">
              <el-input v-model="cfg.appSecret" type="password" show-password placeholder="已保存的保持 **** 不修改" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="10">
            <el-form-item label="AgentID">
              <el-input v-model="cfg.agentId" placeholder="钉钉应用 AgentID，用于查询模板 processCode" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item>
          <el-button @click="testDingtalk">测试钉钉连接</el-button>
          <el-button @click="verifyTemplates">验证模板</el-button>
          <el-button @click="loadTemplates">查询可用模板</el-button>
          <el-button @click="showServerIp">查看出口IP</el-button>
          <span class="etl-tip">模板框填名称，点「验证模板」自动替换成 processCode；也可直接填 processCode</span>
        </el-form-item>
        <el-form-item v-if="templateList.length" label="可用模板">
          <div class="etl-tpl-list">
            <el-tag v-for="t in templateList" :key="t.code" class="etl-tpl-tag" @click="addTpl(t.name)">
              {{ t.name }}
            </el-tag>
            <span class="etl-tip">点名称加入下方模板列表</span>
          </div>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="etl-card" header="② 审批模板">
      <el-input
        v-model="templatesText"
        type="textarea"
        :rows="4"
        placeholder="每行一个，可填模板名称（如：请假）或直接填 processCode，用逗号/换行分隔"
      />
      <span class="etl-tip">从「查询可用模板」点名称可自动加入</span>
    </el-card>

    <el-card class="etl-card" header="③ 目标数据库">
      <el-form label-width="150px">
        <el-form-item label="连接串（留空用系统库）">
          <el-input v-model="cfg.targetConn" placeholder="Data Source=xxx;User ID=xx;Password=xx;Initial Catalog=xx;Encrypt=True;TrustServerCertificate=True;" />
          <span class="etl-tip">留空 = 写入系统自身数据库（ZrAdmin，表自动创建）；填连接串则写入指定 SQL Server</span>
        </el-form-item>
        <el-form-item>
          <el-button @click="testDb">测试数据库连接</el-button>
        </el-form-item>
      </el-form>
    </el-card>

    <el-card class="etl-card" header="④ 同步设置">
      <el-form label-width="150px">
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="数据源">
              <el-select v-model="cfg.dataSource">
                <el-option value="api" label="钉钉 OpenAPI（字段完整，需 IP 白名单）" />
                <el-option value="mcp" label="钉钉 MCP 网关（免白名单，仅考勤摘要）" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="16">
            <el-form-item v-if="cfg.dataSource === 'mcp'" label="审批业务类型">
              <el-select v-model="cfg.mcpBizTypes" multiple collapse-tags style="width: 100%">
                <el-option v-for="b in bizTypeOptions" :key="b.value" :value="b.value" :label="b.label" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>

        <template v-if="cfg.dataSource === 'mcp'">
          <el-row :gutter="16">
            <el-col :span="12">
              <el-form-item label="MCP 考勤网关">
                <el-input v-model="cfg.mcpAttendanceUrl" placeholder="https://mcp-gw.dingtalk.com/server/...?key=..." />
              </el-form-item>
            </el-col>
            <el-col :span="12">
              <el-form-item label="MCP 通讯录网关">
                <el-input v-model="cfg.mcpContactUrl" placeholder="用于递归枚举全量员工，同样带 key" />
              </el-form-item>
            </el-col>
          </el-row>
          <el-alert
            type="warning"
            :closable="false"
            show-icon
            title="MCP 通道只取考勤类审批摘要：无表单明细、无流转节点、无同意/拒绝结果，三张子表为空。需要完整单据请切回 OpenAPI 数据源。"
          />
        </template>

        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="同步模式">
              <el-select v-model="cfg.mode">
                <el-option value="incremental" label="增量（推荐，按游标持续更新）" />
                <el-option value="full" label="全量（回溯历史数据）" />
              </el-select>
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="全量/首次回溯天数">
              <el-input-number v-model="cfg.fullDays" :min="1" :max="3650" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="增量重叠天数">
              <el-input-number v-model="cfg.overlapDays" :min="0" :max="30" />
            </el-form-item>
          </el-col>
        </el-row>
        <el-row :gutter="16">
          <el-col :span="8">
            <el-form-item label="每页条数">
              <el-input-number v-model="cfg.pageSize" :min="1" :max="100" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="时区偏移（小时）">
              <el-input-number v-model="cfg.tzOffsetHours" :min="-12" :max="14" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="批次间隔（秒）">
              <el-input-number v-model="cfg.batchSleepSeconds" :min="0" :max="10" :step="0.1" />
            </el-form-item>
          </el-col>
        </el-row>
      </el-form>
    </el-card>

    <el-card class="etl-card" header="⑤ 执行">
      <el-button type="primary" @click="saveConfig">保存配置</el-button>
      <el-button type="warning" :disabled="running" @click="startRun('full')">执行全量同步</el-button>
      <el-button type="success" :disabled="running" @click="startRun('incremental')">执行增量同步</el-button>
      <el-button type="info" @click="openPreview">数据预览</el-button>
      <span v-if="running" class="etl-state"><span class="etl-spinner" /> 任务运行中，开始于 {{ startedAt }}</span>
      <span v-else-if="finishedAt" class="etl-state">
        {{ runError ? '任务结束（出错）：' + runError : '任务完成，结束于 ' + finishedAt }}
      </span>
    </el-card>

    <el-card class="etl-card" header="运行日志">
      <div ref="logBox" class="etl-log">{{ logText || '（暂无日志，点击执行后自动刷新）' }}</div>
    </el-card>

    <el-dialog v-model="previewVisible" title="数据预览（最近 120 天）" width="85vw" top="5vh">
      <el-descriptions border :column="4" v-if="previewData.total !== undefined">
        <el-descriptions-item label="窗口">{{ previewData.windowStart }} ~ {{ previewData.windowEnd }}（最多 {{ previewData.windowDays }} 天）</el-descriptions-item>
        <el-descriptions-item label="实例总数">{{ previewData.total }}</el-descriptions-item>
        <el-descriptions-item label="表单字段">{{ previewData.formTotal || previewData.rows.length }}</el-descriptions-item>
        <el-descriptions-item label="流转记录">{{ previewData.opTotal || 0 }}</el-descriptions-item>
        <el-descriptions-item label="任务节点">{{ previewData.taskTotal || 0 }}</el-descriptions-item>
        <el-descriptions-item label="模板数">{{ previewData.templateCount || 0 }}</el-descriptions-item>
      </el-descriptions>
      <el-table :data="previewData.rows" v-loading="previewLoading" border style="margin-top: 12px" height="55vh">
        <el-table-column prop="createTime" label="发起时间" width="160" />
        <el-table-column prop="processName" label="模板名称" width="150" />
        <el-table-column prop="processCode" label="模板编码" width="180" show-overflow-tooltip />
        <el-table-column prop="originatorName" label="发起人" width="100" />
        <el-table-column prop="title" label="标题" min-width="200" show-overflow-tooltip />
        <el-table-column prop="statusName" label="状态" width="100" />
        <el-table-column prop="resultName" label="结果" width="100" />
        <el-table-column prop="finishTime" label="完成时间" width="160" />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup>
import { onMounted, onUnmounted, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  getOaEtlConfig,
  saveOaEtlConfig,
  testOaEtlDingtalk,
  getOaEtlServerIp,
  testOaEtlDb,
  listOaEtlTemplates,
  verifyOaEtlTemplates,
  runOaEtl,
  getOaEtlStatus,
  previewOaEtl
} from '@csharp/api/connect/oaEtl'

const cfg = ref({
  appKey: '',
  appSecret: '',
  agentId: '',
  targetConn: '',
  dataSource: 'api',
  mcpAttendanceUrl: '',
  mcpContactUrl: '',
  mcpBizTypes: [1, 2, 3, 4, 5, 6, 7, 8],
  mode: 'incremental',
  fullDays: 90,
  overlapDays: 3,
  pageSize: 50,
  tzOffsetHours: 8,
  batchSleepSeconds: 0.2
})

// MCP 通道的审批业务类型（钉钉考勤口径，1-8）
const bizTypeOptions = [
  { value: 1, label: '加班' },
  { value: 2, label: '普通审批' },
  { value: 3, label: '请假' },
  { value: 4, label: '补卡' },
  { value: 5, label: '外出' },
  { value: 6, label: '换班' },
  { value: 7, label: '考勤证明' },
  { value: 8, label: '单次外出' }
]
const templatesText = ref('')
const templateList = ref([])
const running = ref(false)
const startedAt = ref('')
const finishedAt = ref('')
const runError = ref('')
const logText = ref('')
const logBox = ref(null)

const previewVisible = ref(false)
const previewLoading = ref(false)
const previewData = ref({ total: 0, windowDays: 0, windowStart: '', windowEnd: '', rows: [] })

let pollTimer = null

function collect() {
  const list = templatesText.value
    .split(/[,，\n]/)
    .map((s) => s.trim())
    .filter(Boolean)
  return { ...cfg.value, templates: list }
}

function showMsg(res, ok) {
  if (ok) {
    ElMessage.success(res.msg || '操作成功')
  } else {
    ElMessage.error(res.msg || '操作失败')
  }
}

async function loadConfig() {
  const res = await getOaEtlConfig()
  cfg.value = Object.assign(cfg.value, res.data || {})
  templatesText.value = (res.data?.templates || []).join('\n')
}

async function saveConfig() {
  const res = await saveOaEtlConfig(collect())
  showMsg(res, res.code === 200)
}

async function testDingtalk() {
  await saveConfig()
  const res = await testOaEtlDingtalk()
  if (res.code === 200) {
    ElMessage(res.data.includes('失败') ? { message: res.data, type: 'error' } : { message: res.data, type: 'success' })
  } else {
    ElMessage.error(res.msg || '操作失败')
  }
}

async function showServerIp() {
  const res = await getOaEtlServerIp()
  if (res.code !== 200) {
    ElMessage.error(res.msg || '获取失败')
    return
  }
  const ip = res.data
  if (!ip) {
    ElMessage.warning('未能探测到出口 IP，请在后端机器执行 curl https://api.ipify.org 获取')
    return
  }
  ElMessageBox.alert(
    `后端出口 IP：<b>${ip}</b><br/>把它加到「钉钉开放平台 → 应用开发 → 企业内部应用 → 该应用 → 服务器出口IP」，保存后重启后端再试。`,
    '服务器出口 IP',
    { dangerouslyUseHTMLString: true, confirmButtonText: '知道了' }
  )
}

async function testDb() {
  await saveConfig()
  const res = await testOaEtlDb()
  if (res.code === 200) {
    ElMessage(res.data.includes('失败') ? { message: res.data, type: 'error' } : { message: res.data, type: 'success' })
  } else {
    ElMessage.error(res.msg || '操作失败')
  }
}

async function loadTemplates() {
  await saveConfig()
  const res = await listOaEtlTemplates()
  if (res.code !== 200) {
    ElMessage.error(res.msg || '查询失败')
    return
  }
  templateList.value = res.data || []
  if (!templateList.value.length) {
    ElMessage.warning('该员工名下暂无可见模板')
  }
}

async function verifyTemplates() {
  await saveConfig()
  const res = await verifyOaEtlTemplates()
  if (res.code !== 200) {
    ElMessage.error(res.msg || '验证失败')
    return
  }
  const msg = res.data || ''
  if (msg.includes('成功')) {
    ElMessage.success(msg)
    await loadConfig()  // 验证成功后重新加载配置（模板已替换成 processCode）
  } else if (msg.includes('失败')) {
    ElMessage.error(msg)
  } else {
    ElMessage.warning(msg)
  }
}

function addTpl(name) {
  const list = templatesText.value
    .split(/[,，\n]/)
    .map((s) => s.trim())
    .filter(Boolean)
  if (!list.includes(name)) {
    list.push(name)
  }
  templatesText.value = list.join('\n')
}

async function startRun(mode) {
  const res = await runOaEtl(mode)
  showMsg(res, res.code === 200)
  if (res.code === 200) {
    pollStatus()
  }
}

async function openPreview() {
  previewVisible.value = true
  previewLoading.value = true
  try {
    const res = await previewOaEtl()
    if (res.code === 200) {
      const d = res.data || {}
      previewData.value = {
        total: d.instanceTotal,
        windowDays: d.windowDays,
        windowStart: d.windowStart,
        windowEnd: d.windowEnd,
        rows: d.rows || [],
      }
    } else {
      ElMessage.error(res.msg || '预览失败')
    }
  } catch (e) {
    ElMessage.error('预览失败')
  } finally {
    previewLoading.value = false
  }
}

async function pollStatus() {
  running.value = true
  clearInterval(pollTimer)
  pollTimer = setInterval(async () => {
    const res = await getOaEtlStatus()
    const st = res.data || {}
    if (st.running) {
      running.value = true
      startedAt.value = st.startedAt
    } else {
      running.value = false
      finishedAt.value = st.finishedAt
      runError.value = st.error
      clearInterval(pollTimer)
    }
    logText.value = st.log || ''
    if (logBox.value) {
      logBox.value.scrollTop = logBox.value.scrollHeight
    }
  }, 2000)
}

onMounted(() => {
  loadConfig()
  pollStatus()
})
onUnmounted(() => clearInterval(pollTimer))
</script>

<style scoped>
.etl-card {
  margin-bottom: 16px;
}
.etl-tip {
  font-size: 12px;
  color: #999;
  margin-left: 10px;
}
.etl-tpl-list {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  align-items: center;
}
.etl-tpl-tag {
  cursor: pointer;
}
.etl-state {
  margin-left: 12px;
  color: #606266;
}
.etl-spinner {
  display: inline-block;
  width: 12px;
  height: 12px;
  border: 2px solid #c0c4cc;
  border-top-color: #1677ff;
  border-radius: 50%;
  animation: etlSpin 0.8s linear infinite;
  margin-right: 6px;
  vertical-align: -1px;
}
@keyframes etlSpin {
  to {
    transform: rotate(360deg);
  }
}
.etl-log {
  background: #1e1e1e;
  color: #d4d4d4;
  font-family: Consolas, monospace;
  font-size: 12px;
  padding: 12px;
  border-radius: 6px;
  height: 260px;
  overflow-y: auto;
  white-space: pre-wrap;
}
</style>
