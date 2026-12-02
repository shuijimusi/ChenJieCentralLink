<template>
  <div class="app-container apikey-page">
    <!-- 头部：标题 + 搜索 + 新建 -->
    <div class="cl-head">
      <div class="cl-head-left">
        <h2 class="cl-title">API 密钥</h2>
        <p class="cl-sub">给外部系统签发调用凭证，每一次调用都会记录时间与内容</p>
      </div>
      <div class="cl-head-right">
        <el-input
          v-model="queryParams.keyword"
          class="cl-search"
          placeholder="搜索名称 / 密钥前缀 / 分组 / IP"
          clearable
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        >
          <template #suffix>
            <el-icon class="cl-search-icon" @click="handleQuery"><Search /></el-icon>
          </template>
        </el-input>
        <el-button circle icon="refresh" @click="resetQuery" />
        <el-button type="primary" icon="plus" @click="handleAdd">新建密钥</el-button>
      </div>
    </div>

    <!-- 统计卡片 -->
    <div class="ak-stats">
      <div class="ak-stat">
        <div class="ak-stat-icon ak-stat-icon-total"><el-icon><Key /></el-icon></div>
        <div class="ak-stat-body">
          <div class="ak-stat-value">{{ summary.totalCount || 0 }}</div>
          <div class="ak-stat-label">密钥总数</div>
        </div>
      </div>
      <div class="ak-stat">
        <div class="ak-stat-icon ak-stat-icon-on"><el-icon><CircleCheck /></el-icon></div>
        <div class="ak-stat-body">
          <div class="ak-stat-value">{{ summary.enabledCount || 0 }}</div>
          <div class="ak-stat-label">启用中</div>
        </div>
      </div>
      <div class="ak-stat">
        <div class="ak-stat-icon ak-stat-icon-call"><el-icon><DataLine /></el-icon></div>
        <div class="ak-stat-body">
          <div class="ak-stat-value">{{ summary.todayCallCount || 0 }}</div>
          <div class="ak-stat-label">今日调用</div>
        </div>
      </div>
      <div class="ak-stat">
        <div class="ak-stat-icon ak-stat-icon-fail"><el-icon><WarningFilled /></el-icon></div>
        <div class="ak-stat-body">
          <div class="ak-stat-value">{{ summary.todayFailCount || 0 }}</div>
          <div class="ak-stat-label">今日失败</div>
        </div>
      </div>
    </div>

    <!-- 筛选行 -->
    <div class="cl-filters">
      <div class="cl-filter-group">
        <span class="cl-filter-label">状态</span>
        <button
          v-for="f in statusFilters"
          :key="f.value"
          class="cl-chip"
          :class="{ 'cl-chip-active': statusFilter === f.value }"
          @click="handleStatusFilter(f.value)"
        >
          {{ f.label }}
        </button>
      </div>
      <div v-if="groupOptions.length" class="cl-filter-group">
        <span class="cl-filter-label">分组</span>
        <button class="cl-chip" :class="{ 'cl-chip-active': !queryParams.groupName }" @click="handleGroupFilter('')">
          全部
        </button>
        <button
          v-for="g in groupOptions"
          :key="g.value"
          class="cl-chip"
          :class="{ 'cl-chip-active': queryParams.groupName === g.value }"
          @click="handleGroupFilter(g.value)"
        >
          {{ g.label }}
        </button>
      </div>
    </div>

    <!-- 卡片网格 -->
    <div v-loading="loading" class="cl-grid">
      <div v-for="item in keyList" :key="item.id" class="cl-card">
        <div class="cl-card-top">
          <div class="cl-avatar" :style="{ background: avatarBg(item.name) }">{{ avatarText(item.name) }}</div>
          <div class="cl-card-title">
            <div class="cl-name" :title="item.name">{{ item.name }}</div>
            <div class="cl-tags">
              <span class="cl-tag" :class="item.status === 1 ? 'cl-tag-on' : 'cl-tag-off'">
                {{ item.status === 1 ? '启用' : '停用' }}
              </span>
              <span class="cl-tag cl-tag-info" :title="'分组：' + (item.groupName || '默认')">
                {{ groupLabel(item.groupName) }}
              </span>
              <!-- 过期态单独标红：这是最容易被忽略的失效原因 -->
              <span v-if="item.expired" class="cl-tag ak-tag-expired">已过期</span>
              <span v-else-if="item.isExpireLimit === 1 && item.expireDaysLeft != null" class="cl-tag ak-tag-warn">
                {{ item.expireDaysLeft }} 天后到期
              </span>
            </div>
          </div>
        </div>

        <!-- 密钥本体（脱敏，点击可复制前缀） -->
        <div class="ak-keybar" @click.stop="copyText(item.keyMasked)">
          <el-icon><Key /></el-icon>
          <span class="ak-keybar-text">{{ item.keyMasked }}</span>
          <el-icon class="ak-keybar-copy"><CopyDocument /></el-icon>
        </div>

        <!-- 能力标记：让用户一眼看出这条密钥开了哪些限制 -->
        <div class="ak-flags">
          <span class="ak-flag" :class="item.isIpLimit === 1 ? 'ak-flag-on' : 'ak-flag-off'">
            <el-icon><Location /></el-icon>IP限制
          </span>
          <span class="ak-flag" :class="item.quotaLimit > 0 ? 'ak-flag-on' : 'ak-flag-off'">
            <el-icon><Money /></el-icon>{{ item.quotaLimit > 0 ? `额度 ${formatAmount(item.quotaLimit)} 元` : '额度不限' }}
          </span>
          <span class="ak-flag" :class="item.isRateLimit === 1 ? 'ak-flag-on' : 'ak-flag-off'">
            <el-icon><Odometer /></el-icon>{{ item.isRateLimit === 1 ? `${item.rateLimitQpm} 次/分` : '速率不限' }}
          </span>
        </div>

        <!-- 额度进度条：只有设了额度才显示，避免视觉噪音 -->
        <div v-if="item.quotaLimit > 0" class="ak-progress">
          <div class="ak-progress-head">
            <span>额度消耗</span>
            <span class="ak-progress-num">
              {{ formatAmount(item.quotaUsed) }} / {{ formatAmount(item.quotaLimit) }} 元
            </span>
          </div>
          <el-progress
            :percentage="Math.min(100, Number(item.quotaUsedRate || 0))"
            :stroke-width="6"
            :show-text="false"
            :color="quotaColor(item.quotaUsedRate)"
          />
        </div>

        <div class="cl-card-foot">
          <span class="cl-meta">
            调用 <span class="cl-meta-strong">{{ item.callCount || 0 }}</span> 次
            <span class="cl-dot">·</span>
            {{ item.lastUsedTime ? lastUsedText(item.lastUsedTime) : '从未调用' }}
          </span>
          <span class="cl-actions">
            <el-tooltip content="查看调用日志" placement="top">
              <el-button size="small" text type="primary" icon="document" @click.stop="handleViewLog(item)" />
            </el-tooltip>
            <el-tooltip content="编辑配置" placement="top">
              <el-button size="small" text icon="edit-pen" @click.stop="handleEdit(item)" />
            </el-tooltip>
            <el-tooltip content="重置密钥（旧密钥立即失效）" placement="top">
              <el-button size="small" text icon="refresh" @click.stop="handleRegenerate(item)" />
            </el-tooltip>
            <el-tooltip :content="item.status === 1 ? '停用' : '启用'" placement="top">
              <el-button
                size="small"
                text
                :icon="item.status === 1 ? 'circle-close' : 'circle-check'"
                @click.stop="handleToggleStatus(item)"
              />
            </el-tooltip>
            <el-tooltip content="删除" placement="top">
              <el-button size="small" text type="danger" icon="delete" @click.stop="handleDelete(item)" />
            </el-tooltip>
          </span>
        </div>
      </div>

      <el-empty v-if="!loading && !keyList.length" class="cl-empty" description="暂无密钥，点右上角「新建密钥」签发一个" />
    </div>

    <!-- ───────────── 创建/编辑弹窗 ───────────── -->
    <ApiKeyConfig ref="configRef" @success="handleCreated" />

    <!-- ───────────── 一次性明文密钥弹窗 ─────────────
         明文只在这一刻存在，必须让用户看清楚并复制走。 -->
    <el-dialog v-model="plainVisible" title="密钥创建成功" width="560px" append-to-body :close-on-click-modal="false">
      <el-alert type="warning" :closable="false" show-icon class="ak-plain-alert">
        <template #title>请立即复制并妥善保存</template>
        <div class="ak-plain-alert-body">
          密钥只在本次显示，关闭后无法再次查看。平台只保存它的哈希值，<strong>忘记后只能重置</strong>。
        </div>
      </el-alert>

      <div class="ak-plain-box">
        <div class="ak-plain-label">密钥（{{ plainName }}）</div>
        <div class="ak-plain-value">
          <code>{{ plainKey }}</code>
          <el-button type="primary" plain icon="copy-document" @click="copyText(plainKey)">复制</el-button>
        </div>
      </div>

      <div class="ak-plain-usage">
        <div class="ak-plain-label">调用方式</div>
        <pre class="ak-plain-code">curl -X POST '{{ apiBase }}/ai/chat' \
  -H 'Authorization: Bearer {{ plainKey }}' \
  -H 'Content-Type: application/json' \
  -d '{"message":"你好"}'</pre>
        <div class="ak-tip">也支持 <code>X-Api-Key: {{ plainKey }}</code> 的写法；<br />浏览器里直接打开下载地址（写不了请求头）时，把密钥放进查询参数即可：<code>?X-Api-Key={{ plainKey }}</code></div>
      </div>

      <template #footer>
        <el-button type="primary" @click="plainVisible = false">我已保存</el-button>
      </template>
    </el-dialog>

    <!-- ───────────── 调用日志抽屉 ───────────── -->
    <el-drawer v-model="logVisible" :title="logTitle" size="72%" append-to-body destroy-on-close>
      <!-- 日志统计 -->
      <div class="ak-log-stats">
        <div class="ak-log-stat">
          <span class="ak-log-stat-value">{{ logSummary.totalCount || 0 }}</span>
          <span class="ak-log-stat-label">总调用</span>
        </div>
        <div class="ak-log-stat">
          <span class="ak-log-stat-value ak-text-success">{{ logSummary.successCount || 0 }}</span>
          <span class="ak-log-stat-label">成功</span>
        </div>
        <div class="ak-log-stat">
          <span class="ak-log-stat-value ak-text-danger">{{ logSummary.failCount || 0 }}</span>
          <span class="ak-log-stat-label">失败</span>
        </div>
        <div class="ak-log-stat">
          <span class="ak-log-stat-value">{{ logSummary.avgDurationMs || 0 }} ms</span>
          <span class="ak-log-stat-label">平均耗时</span>
        </div>
        <div class="ak-log-stat">
          <span class="ak-log-stat-value">{{ formatAmount(logSummary.totalCost) }}</span>
          <span class="ak-log-stat-label">累计成本(元)</span>
        </div>
        <div class="ak-log-stat">
          <span class="ak-log-stat-value">{{ (logSummary.inputTokens || 0) + (logSummary.outputTokens || 0) }}</span>
          <span class="ak-log-stat-label">总 token</span>
        </div>
      </div>

      <!-- 日志筛选 -->
      <div class="ak-log-filters">
        <el-date-picker
          v-model="logQuery.dateRange"
          type="daterange"
          range-separator="至"
          start-placeholder="开始日期"
          end-placeholder="结束日期"
          value-format="YYYY-MM-DD"
          @change="handleLogQuery"
        />
        <el-input v-model="logQuery.path" placeholder="按接口路径搜索" clearable style="width: 220px" @keyup.enter="handleLogQuery" @clear="handleLogQuery" />
        <el-select v-model="logQuery.success" placeholder="全部结果" clearable style="width: 130px" @change="handleLogQuery">
          <el-option label="全部结果" :value="null" />
          <el-option label="仅成功" :value="1" />
          <el-option label="仅失败" :value="0" />
        </el-select>
        <el-button icon="refresh" @click="handleLogQuery" />
      </div>

      <!-- 日志表格 -->
      <el-table v-loading="logLoading" :data="logRows" size="small" border class="ak-log-table">
        <el-table-column label="请求时间" width="165">
          <template #default="{ row }">
            <span class="ak-mono">{{ row.requestTime }}</span>
          </template>
        </el-table-column>
        <el-table-column label="接口" min-width="220" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="ak-method" :class="'ak-method-' + String(row.method || 'GET').toLowerCase()">{{ row.method }}</span>
            <span class="ak-mono">{{ row.path }}</span>
          </template>
        </el-table-column>
        <el-table-column label="结果" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.success === 1 ? 'success' : 'danger'" size="small" effect="plain">
              {{ row.success === 1 ? '成功' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="耗时" width="90" align="right">
          <template #default="{ row }">
            <span class="ak-mono">{{ row.durationMs }} ms</span>
          </template>
        </el-table-column>
        <el-table-column label="来源 IP" width="140" show-overflow-tooltip>
          <template #default="{ row }">
            <span class="ak-mono">{{ row.clientIp || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="modelName" label="模型" width="140" show-overflow-tooltip>
          <template #default="{ row }">{{ row.modelName || '—' }}</template>
        </el-table-column>
        <el-table-column label="token" width="110" align="right">
          <template #default="{ row }">
            <span v-if="row.inputTokens || row.outputTokens" class="ak-mono">
              {{ row.inputTokens }}/{{ row.outputTokens }}
            </span>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="80" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="handleLogDetail(row)">详情</el-button>
          </template>
        </el-table-column>
      </el-table>

      <pagination
        v-model:total="logTotal"
        v-model:page="logQuery.pageNum"
        v-model:limit="logQuery.pageSize"
        @pagination="loadLogs"
      />
    </el-drawer>

    <!-- ───────────── 单条日志详情（时间 + 内容，这是需求的核心） ───────────── -->
    <el-dialog v-model="logDetailVisible" title="调用详情" width="760px" append-to-body>
      <template v-if="logDetail">
        <el-descriptions :column="2" border size="small">
          <el-descriptions-item label="请求时间">{{ logDetail.requestTime }}</el-descriptions-item>
          <el-descriptions-item label="耗时">{{ logDetail.durationMs }} ms</el-descriptions-item>
          <el-descriptions-item label="密钥">{{ logDetail.keyName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="来源 IP">{{ logDetail.clientIp || '—' }}</el-descriptions-item>
          <el-descriptions-item label="接口" :span="2">
            <span class="ak-mono">{{ logDetail.method }} {{ logDetail.path }}</span>
          </el-descriptions-item>
          <el-descriptions-item label="HTTP 状态">{{ logDetail.statusCode }}</el-descriptions-item>
          <el-descriptions-item label="模型">{{ logDetail.modelName || '—' }}</el-descriptions-item>
          <el-descriptions-item label="输入/输出 token" :span="2">
            {{ logDetail.inputTokens }} / {{ logDetail.outputTokens }}
          </el-descriptions-item>
          <el-descriptions-item label="User-Agent" :span="2">
            <span class="ak-mono ak-break">{{ logDetail.userAgent || '—' }}</span>
          </el-descriptions-item>
          <el-descriptions-item v-if="logDetail.errorMsg" label="失败原因" :span="2">
            <span class="ak-text-danger">{{ logDetail.errorMsg }}</span>
          </el-descriptions-item>
        </el-descriptions>

        <div class="ak-detail-block">
          <div class="ak-detail-label">请求内容</div>
          <pre class="ak-plain-code">{{ prettyJson(logDetail.requestBody) || '（无请求体）' }}</pre>
        </div>

        <div class="ak-detail-block">
          <div class="ak-detail-label">
            返回内容
            <!-- 流式接口不存全文，这里说明清楚，否则用户会以为是丢数据 -->
            <span v-if="!logDetail.responseBody" class="ak-detail-note">
              （流式接口不记录全文，本次共 {{ logDetail.responseBytes || 0 }} 字节）
            </span>
          </div>
          <pre class="ak-plain-code">{{ prettyJson(logDetail.responseBody) || `（流式响应，未记录全文；共 ${logDetail.responseBytes || 0} 字节）` }}</pre>
        </div>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="ApiKey">
import { Search, Key, CopyDocument, Location, Money, Odometer, CircleCheck, DataLine, WarningFilled } from '@element-plus/icons-vue'
import {
  listApiKey, getApiKeySummary, delApiKey, setApiKeyStatus, regenerateApiKey,
  listApiKeyLog, getApiKeyLogSummary
} from '@csharp/api/ai/apiKey'
import ApiKeyConfig from './config.vue'
import { avatarBg, avatarText } from '../components/cardHelper'

const { proxy } = getCurrentInstance()

const loading = ref(false)
const keyList = ref([])
const summary = ref({})

// 分组下拉：字典 ai_api_key_group 的子项
const groupOptions = ref([])

const queryParams = ref({ keyword: '', groupName: '', status: null })
const statusFilter = ref('all')
const statusFilters = [
  { label: '全部', value: 'all' },
  { label: '启用', value: 'on' },
  { label: '停用', value: 'off' }
]

// 已有密钥的脱敏串 —— 传给 config 弹窗做「自定义密钥」本地查重
const existingKeyMasks = computed(() => keyList.value.map((k) => ({ keyMasked: k.keyMasked })))

// ───────────── 列表 ─────────────

function getList() {
  loading.value = true
  // 状态筛选在本地做（密钥数量少），但后端也支持 status 过滤，这里传下去更准
  const params = { ...queryParams.value }
  if (statusFilter.value === 'on') params.status = 1
  else if (statusFilter.value === 'off') params.status = 0
  else params.status = null

  listApiKey(params).then((res) => {
    keyList.value = res.data || []
  }).finally(() => {
    loading.value = false
  })
}

function loadSummary() {
  getApiKeySummary().then((res) => {
    summary.value = res.data || {}
  }).catch(() => {})
}

async function loadGroups() {
  try {
    const res = await proxy.getDicts(['ai_api_key_group'])
    // ⚠️ 传数组时后端走的是「批量」接口 /system/dict/data/dicts，返回的是**按大类分组的嵌套结构**：
    //     [{ dictType: 'ai_api_key_group', list: [ {dictLabel, dictValue, ...}, ... ] }]
    //     不是扁平数组！直接 map(res.data) 会拿到包装对象，dictLabel/dictValue 全是 undefined
    //     → 下拉看起来是空的。必须先把 list 取出来。（单个字符串形式才是返回扁平的。）
    const groups = (res && res.data) || []
    const flat = groups.flatMap((g) => g.list || [])
    groupOptions.value = flat.map((d) => ({ label: d.dictLabel, value: d.dictValue }))
  } catch (e) {
    // 拦截器已提示；分组下拉为空不影响主流程
  }
}

function handleQuery() {
  getList()
}

function resetQuery() {
  queryParams.value = { keyword: '', groupName: '', status: null }
  statusFilter.value = 'all'
  getList()
}

function handleStatusFilter(val) {
  statusFilter.value = val
  getList()
}

function handleGroupFilter(val) {
  queryParams.value.groupName = val || ''
  getList()
}

function groupLabel(v) {
  if (!v) return '默认'
  const hit = groupOptions.value.find((g) => g.value === v)
  return hit ? hit.label : v
}

// ───────────── 展示辅助 ─────────────

function formatAmount(v) {
  return Number(v || 0).toFixed(2)
}

function quotaColor(rate) {
  const r = Number(rate || 0)
  if (r >= 90) return '#f56c6c'
  if (r >= 70) return '#e6a23c'
  return '#409EFF'
}

/** 相对时间：昨天 / 3 天前 / 具体日期，比干巴巴的时间戳好读 */
function lastUsedText(t) {
  if (!t) return '从未调用'
  const d = new Date(String(t).replace(/-/g, '/'))
  if (isNaN(d.getTime())) return String(t).slice(0, 16)
  const diff = Date.now() - d.getTime()
  const min = Math.floor(diff / 60000)
  if (min < 1) return '刚刚'
  if (min < 60) return `${min} 分钟前`
  const hour = Math.floor(min / 60)
  if (hour < 24) return `${hour} 小时前`
  const day = Math.floor(hour / 24)
  if (day < 30) return `${day} 天前`
  return String(t).slice(0, 10)
}

/**
 * 复制到剪贴板。
 * ⚠️ navigator.clipboard 只在 HTTPS / localhost 可用，内网 http 部署下是 undefined，
 *    所以必须兜一层 textarea + execCommand，否则用户点「复制」毫无反应。
 */
function copyText(text) {
  const value = String(text || '')
  if (!value) return

  const done = () => proxy.$modal.msgSuccess('已复制到剪贴板')
  const fallback = () => {
    try {
      const ta = document.createElement('textarea')
      ta.value = value
      ta.setAttribute('readonly', '')
      ta.style.position = 'fixed'
      ta.style.top = '-9999px'
      document.body.appendChild(ta)
      ta.select()
      document.execCommand('copy')
      document.body.removeChild(ta)
      done()
    } catch (e) {
      proxy.$modal.msgError('复制失败，请手动选中后复制')
    }
  }

  if (navigator.clipboard && window.isSecureContext) {
    navigator.clipboard.writeText(value).then(done).catch(fallback)
  } else {
    fallback()
  }
}

function prettyJson(str) {
  if (!str) return ''
  try {
    return JSON.stringify(JSON.parse(str), null, 2)
  } catch (e) {
    return str
  }
}

// ───────────── 新增 / 编辑 ─────────────

const configRef = ref(null)

function handleAdd() {
  configRef.value.open(null, keyList.value, groupOptions.value)
}

function handleEdit(row) {
  // 把已有密钥的脱敏串与分组一起带进去
  configRef.value.open(row, keyList.value, groupOptions.value)
}

/** 创建成功后：刷新列表，并弹出一次性明文 */
function handleCreated(payload) {
  getList()
  loadSummary()
  if (payload && payload.plainKey) {
    plainKey.value = payload.plainKey
    plainName.value = payload.name || '未命名'
    plainVisible.value = true
  }
}

// ───────────── 一次性明文弹窗 ─────────────

const plainVisible = ref(false)
const plainKey = ref('')
const plainName = ref('')

/** 给用户抄的调用地址：取当前站点 origin，换端口/域名也不用改代码 */
const apiBase = computed(() => {
  try {
    return `${window.location.origin}`
  } catch (e) {
    return ''
  }
})

// ───────────── 状态 / 重置 / 删除 ─────────────

function handleToggleStatus(row) {
  const text = row.status === 1 ? '停用' : '启用'
  proxy.$modal.confirm(`确认要${text}密钥「${row.name}」吗？`).then(() => {
    return setApiKeyStatus(row.id, row.status === 1 ? 0 : 1)
  }).then((res) => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess(`${text}成功`)
      getList()
      loadSummary()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

function handleRegenerate(row) {
  proxy.$modal.confirm(
    `确认要重置密钥「${row.name}」吗？重置后旧密钥立即失效，正在使用它的外部系统会立刻无法调用。`
  ).then(() => {
    return regenerateApiKey(row.id)
  }).then((res) => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('重置成功')
      getList()
      const data = res.data || {}
      if (data.plainKey) {
        plainKey.value = data.plainKey
        plainName.value = data.name || row.name
        plainVisible.value = true
      }
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

function handleDelete(row) {
  proxy.$modal.confirm(
    `是否确认删除密钥「${row.name}」？删除后该密钥立即失效，历史调用日志会保留。`
  ).then(() => {
    return delApiKey([row.id])
  }).then((res) => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('删除成功')
      getList()
      loadSummary()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

// ───────────── 调用日志 ─────────────

const logVisible = ref(false)
const logLoading = ref(false)
const logRows = ref([])
const logTotal = ref(0)
const logSummary = ref({})
const logTitle = ref('调用日志')
const currentKeyId = ref(null)

const logQuery = ref({
  pageNum: 1,
  pageSize: 20,
  dateRange: null,
  path: '',
  success: null
})

function buildLogParams() {
  const q = logQuery.value
  const params = {
    apiKeyId: currentKeyId.value || 0,
    pageNum: q.pageNum,
    pageSize: q.pageSize,
    path: q.path || '',
    success: q.success
  }
  if (q.dateRange && q.dateRange.length === 2) {
    params.beginTime = `${q.dateRange[0]} 00:00:00`
    params.endTime = `${q.dateRange[1]} 00:00:00`
  }
  return params
}

function loadLogs() {
  logLoading.value = true
  const params = buildLogParams()
  Promise.all([
    listApiKeyLog(params),
    getApiKeyLogSummary(params)
  ]).then(([pageRes, sumRes]) => {
    const page = pageRes.data || {}
    logRows.value = page.rows || []
    logTotal.value = page.total || 0
    logSummary.value = sumRes.data || {}
  }).finally(() => {
    logLoading.value = false
  })
}

function handleViewLog(row) {
  currentKeyId.value = row.id
  logTitle.value = `调用日志 · ${row.name}`
  logQuery.value = { pageNum: 1, pageSize: 20, dateRange: null, path: '', success: null }
  logVisible.value = true
  nextTick(loadLogs)
}

function handleLogQuery() {
  logQuery.value.pageNum = 1
  loadLogs()
}

// ───────────── 日志详情 ─────────────

const logDetailVisible = ref(false)
const logDetail = ref(null)

function handleLogDetail(row) {
  logDetail.value = row
  logDetailVisible.value = true
}
getList()
loadSummary()
loadGroups()
</script>

<style lang="scss" scoped>
/* 卡片列表通用样式（头部 / 筛选行 / 网格 / 卡片）—— 与连接器、连接流、定时任务、技能页共用。
   ⚠️ 必须 @use，不能 @import；样式块必须带 lang="scss"。 */
@use '../components/cardList' as *;

.apikey-page {
  padding-bottom: 20px;
}

/* ============ 顶部统计卡片 ============ */
.ak-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 12px;
  margin-bottom: 16px;
}

@media (max-width: 1100px) {
  .ak-stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

.ak-stat {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 14px 16px;
  background: #fff;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
}

.ak-stat-icon {
  flex: 0 0 auto;
  width: 40px;
  height: 40px;
  display: flex;
  align-items: center;
  justify-content: center;
  border-radius: 10px;
  font-size: 20px;
  color: #fff;
}

.ak-stat-icon-total { background: #409EFF; }
.ak-stat-icon-on    { background: #67c23a; }
.ak-stat-icon-call  { background: #6366f1; }
.ak-stat-icon-fail  { background: #f56c6c; }

.ak-stat-value {
  font-size: 22px;
  font-weight: 600;
  line-height: 1.2;
  color: var(--el-text-color-primary);
}

.ak-stat-label {
  margin-top: 2px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

/* ============ 卡片内的密钥条 ============ */
.ak-keybar {
  display: flex;
  align-items: center;
  gap: 6px;
  margin: 8px 0;
  padding: 6px 10px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
  border: 1px dashed var(--el-border-color);
  cursor: pointer;
  transition: background .15s, border-color .15s;

  &:hover {
    background: var(--el-color-primary-light-9);
    border-color: var(--el-color-primary-light-5);
  }
}

.ak-keybar-text {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12.5px;
  color: var(--el-text-color-regular);
}

.ak-keybar-copy {
  flex: 0 0 auto;
  color: var(--el-text-color-placeholder);
}

/* ============ 能力标记 ============ */
.ak-flags {
  display: flex;
  flex-wrap: wrap;
  gap: 6px;
  margin-bottom: 8px;
}

.ak-flag {
  display: inline-flex;
  align-items: center;
  gap: 3px;
  padding: 1px 7px;
  border-radius: 4px;
  font-size: 11.5px;
  line-height: 18px;
}

.ak-flag-on {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}

.ak-flag-off {
  background: var(--el-fill-color-light);
  color: var(--el-text-color-placeholder);
}

/* 过期标记（卡片右上角 tag 位） */
.ak-tag-expired {
  background: var(--el-color-danger-light-9);
  color: var(--el-color-danger);
}

.ak-tag-warn {
  background: var(--el-color-warning-light-9);
  color: var(--el-color-warning-dark-2);
}

/* ============ 额度进度 ============ */
.ak-progress {
  margin-bottom: 8px;
}

.ak-progress-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
  margin-bottom: 3px;
  font-size: 11.5px;
  color: var(--el-text-color-secondary);
}

.ak-progress-num {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
}

/* ============ 一次性明文弹窗 ============ */
.ak-plain-alert {
  margin-bottom: 16px;
}

.ak-plain-alert-body {
  font-size: 12.5px;
  line-height: 1.6;
}

.ak-plain-box {
  margin-bottom: 16px;
}

.ak-plain-label {
  margin-bottom: 6px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.ak-plain-value {
  display: flex;
  align-items: center;
  gap: 10px;

  code {
    flex: 1 1 auto;
    min-width: 0;
    padding: 9px 12px;
    border-radius: 6px;
    background: var(--el-fill-color-light);
    border: 1px solid var(--el-border-color-lighter);
    font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
    font-size: 13px;
    word-break: break-all;
    color: var(--el-color-primary);
  }
}

.ak-plain-code {
  margin: 0;
  padding: 10px 12px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12.5px;
  line-height: 1.7;
  white-space: pre-wrap;
  word-break: break-all;
  color: var(--el-text-color-regular);
}

.ak-tip {
  margin-top: 6px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);

  code {
    padding: 0 3px;
    border-radius: 3px;
    background: var(--el-fill-color-light);
  }
}

/* ============ 日志抽屉 ============ */
.ak-log-stats {
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  gap: 10px;
  margin-bottom: 14px;
}

@media (max-width: 1200px) {
  .ak-log-stats {
    grid-template-columns: repeat(3, minmax(0, 1fr));
  }
}

.ak-log-stat {
  display: flex;
  flex-direction: column;
  gap: 2px;
  padding: 10px 12px;
  border-radius: 8px;
  background: var(--el-fill-color-light);
}

.ak-log-stat-value {
  font-size: 18px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.ak-log-stat-label {
  font-size: 11.5px;
  color: var(--el-text-color-secondary);
}

.ak-log-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.ak-mono {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
}

.ak-break {
  word-break: break-all;
}

/* HTTP 方法小徽标 */
.ak-method {
  display: inline-block;
  min-width: 42px;
  margin-right: 6px;
  padding: 0 5px;
  border-radius: 3px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 10.5px;
  font-weight: 600;
  text-align: center;
  line-height: 16px;
  color: #fff;
  background: #909399;
}

.ak-method-get    { background: #409EFF; }
.ak-method-post   { background: #67c23a; }
.ak-method-put    { background: #e6a23c; }
.ak-method-delete { background: #f56c6c; }

.ak-text-success { color: #67c23a; }
.ak-text-danger  { color: #f56c6c; }

/* 详情块 */
.ak-detail-block {
  margin-top: 14px;
}

.ak-detail-label {
  margin-bottom: 6px;
  font-size: 12.5px;
  font-weight: 600;
  color: var(--el-text-color-regular);
}

.ak-detail-note {
  font-weight: 400;
  color: var(--el-text-color-secondary);
}
</style>
