<template>
  <div class="app-container">
    <!-- 头部：标题 + 搜索 + 新建 -->
    <div class="cl-head">
      <div class="cl-head-left">
        <h2 class="cl-title">数据库连接</h2>
        <p class="cl-sub">统一管理 MySQL / SQL Server 数据源，测试通过后才能被连接流与技能调用</p>
      </div>
      <div class="cl-head-right">
        <el-input
          v-model="queryParams.name"
          class="cl-search"
          placeholder="搜索连接名称"
          clearable
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        >
          <template #suffix>
            <el-icon class="cl-search-icon" @click="handleQuery"><Search /></el-icon>
          </template>
        </el-input>
        <el-button circle icon="refresh" @click="resetQuery" />
        <el-button type="primary" icon="plus" @click="handleAdd">新建连接</el-button>
      </div>
    </div>

    <!-- 筛选行：类型走后端过滤（跨页准确）；状态只能前端过滤当前页 -->
    <div class="cl-filters">
      <div class="cl-filter-group">
        <span class="cl-filter-label">类型</span>
        <button
          v-for="f in dbTypeFilters"
          :key="f.value"
          class="cl-chip"
          :class="{ 'cl-chip-active': dbTypeFilter === f.value }"
          @click="handleDbTypeFilter(f.value)"
        >
          {{ f.label }}
        </button>
      </div>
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
      <div class="cl-filter-right">
        <el-button type="primary" plain icon="upload" @click="importOpen = true">导入</el-button>
        <el-button
          :type="batchMode ? 'primary' : 'default'"
          plain
          icon="select"
          @click="toggleBatchMode"
        >
          {{ batchMode ? '退出批量' : '批量管理' }}
        </el-button>
      </div>
    </div>

    <!-- 批量操作条：只有进入批量管理才出现，测试 / 导出 / 删除的勾选来源都从这里来 -->
    <div v-if="batchMode" class="cl-batchbar">
      <span class="cl-batchbar-info">
        <el-checkbox
          :model-value="allChecked"
          :indeterminate="someChecked"
          @change="toggleAll"
        >
          全选当前页
        </el-checkbox>
        已选 <strong>{{ selectedIds.length }}</strong> 项
      </span>
      <span class="cl-batchbar-actions">
        <el-button
          size="small"
          type="success"
          plain
          icon="video-play"
          :disabled="selectedIds.length !== 1"
          @click="handleTestConnect()"
        >
          测试连接
        </el-button>
        <el-button
          size="small"
          type="warning"
          plain
          icon="download"
          :disabled="!selectedIds.length"
          @click="handleBatchExport"
        >
          批量导出
        </el-button>
        <el-button
          size="small"
          type="danger"
          plain
          icon="delete"
          :disabled="!selectedIds.length"
          @click="handleDelete()"
        >
          批量删除
        </el-button>
        <el-button size="small" plain :disabled="!selectedIds.length" @click="clearSelection">清空选择</el-button>
      </span>
    </div>

    <!-- 卡片网格 -->
    <div v-loading="loading" class="cl-grid">
      <div
        v-for="item in filteredList"
        :key="item.id"
        class="cl-card cl-card-clickable"
        :class="{ 'cl-card-active': isSelected(item), 'cl-card-has-check': batchMode }"
        @click="onCardClick(item)"
      >
        <span v-if="batchMode" class="cl-check" @click.stop>
          <el-checkbox
            :model-value="isSelected(item)"
            @change="() => toggleSelect(item)"
          />
        </span>

        <div class="cl-card-top">
          <div class="cl-avatar" :style="{ background: avatarBg(item.name) }">{{ avatarText(item.name) }}</div>
          <div class="cl-card-title">
            <div class="cl-name" :title="item.name">{{ item.name }}</div>
            <div class="cl-tags">
              <span class="cl-tag cl-tag-info" :title="'数据库类型：' + dbTypeLabel(item.dbType)">
                {{ dbTypeLabel(item.dbType) }}
              </span>
              <span class="cl-tag" :class="item.status === 1 ? 'cl-tag-on' : 'cl-tag-off'">
                {{ item.status === 1 ? '已连接' : '未连接' }}
              </span>
            </div>
          </div>
        </div>

        <!-- 一句话描述这个数据库（取自新增/修改弹窗里的「描述」字段） -->
        <p class="cl-desc" :title="item.description || ''">
          {{ item.description || '（暂无描述，可在「编辑」里补一句说明这个库放的是什么数据）' }}
        </p>

        <div class="cl-card-foot">
          <span class="cl-meta sq-meta" :title="connTarget(item) + ' · 更新于 ' + (formatDate(item) || '—')">
            <span class="sq-meta-line">
              <span class="cl-meta-strong">{{ connEndpoint(item) }}</span>
              <span class="cl-dot">·</span>{{ item.database || '（未指定库）' }}
            </span>
            <span class="sq-meta-line">{{ formatDate(item) || '—' }} 更新</span>
          </span>
          <span v-if="!batchMode" class="cl-actions">
            <el-tooltip content="编辑连接（名称 / 地址 / 描述）" placement="top">
              <el-button size="small" text icon="edit" @click.stop="handleUpdate(item)" />
            </el-tooltip>
            <el-tooltip content="测试连接" placement="top">
              <el-button size="small" text type="success" icon="video-play" @click.stop="handleTestConnect(item)" />
            </el-tooltip>
            <el-tooltip content="删除" placement="top">
              <el-button size="small" text type="danger" icon="delete" @click.stop="handleDelete(item)" />
            </el-tooltip>
          </span>
        </div>
      </div>

      <el-empty
        v-if="!loading && !filteredList.length"
        class="cl-empty"
        description="暂无数据库连接，点右上角「新建连接」或「导入」"
      />
    </div>

    <pagination v-model:total="total" v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize"
      @pagination="getList" />

    <!-- 添加/修改 SQL 连接对话框 -->
    <el-dialog :title="title" v-model="open" width="600px" append-to-body v-loading="detailLoading" @close="cancel">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="110px">
        <el-form-item label="数据库类型" prop="dbType">
          <el-radio-group v-model="form.dbType" @change="handleDbTypeChange">
            <el-radio-button value="mysql">MySQL</el-radio-button>
            <el-radio-button value="sqlserver">SQL Server</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="连接名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入连接名称" />
        </el-form-item>

        <el-divider content-position="left">连接信息</el-divider>

        <el-form-item label="主机地址" prop="host">
          <el-input v-model="form.host" placeholder="请输入主机地址" />
        </el-form-item>
        <el-form-item label="端口" prop="port">
          <el-input-number v-model="form.port" :min="1" :max="65535" style="width: 200px" />
        </el-form-item>
        <el-form-item label="用户名" prop="username">
          <el-input v-model="form.username" placeholder="请输入用户名" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <!-- 管理员/二级管理员：眼睛可切换明文；其他人固定显示 6 个点，且不提供眼睛 -->
          <el-input v-model="form.password" type="password" :show-password="canViewPassword"
            :placeholder="canViewPassword ? '请输入密码' : '仅管理员可查看，保持不动即保留原密码'"
            @focus="onPasswordFocus" @blur="onPasswordBlur" />
          <div v-if="!canViewPassword" class="pwd-mask-tip">仅管理员和二级管理员可查看密码；不修改时保留原密码</div>
        </el-form-item>
        <el-form-item label="数据库" prop="database">
          <el-input v-model="form.database" placeholder="请输入数据库名称" />
        </el-form-item>

        <!-- MySQL 专属字段 -->
        <template v-if="form.dbType === 'mysql'">
          <el-form-item label="字符集" prop="charset">
            <el-select v-model="form.charset" placeholder="请选择字符集" style="width: 200px">
              <el-option label="utf8mb4（推荐）" value="utf8mb4" />
              <el-option label="utf8" value="utf8" />
              <el-option label="gbk" value="gbk" />
              <el-option label="latin1" value="latin1" />
            </el-select>
          </el-form-item>
        </template>

        <!-- SQL Server 专属字段 -->
        <template v-if="form.dbType === 'sqlserver'">
          <el-form-item label="认证方式" prop="authType">
            <el-radio-group v-model="form.authType">
              <el-radio value="sql">SQL Server 认证</el-radio>
              <el-radio value="windows">Windows 认证</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="实例名" prop="instance">
            <el-input v-model="form.instance" placeholder="默认实例（可选）">
              <template #append>
                <el-tooltip content="SQL Server 实例名称，如 MSSQLSERVER，默认实例可不填" placement="top">
                  <el-icon><QuestionFilled /></el-icon>
                </el-tooltip>
              </template>
            </el-input>
          </el-form-item>
        </template>

        <!-- 测试结果提示 -->
        <el-alert
          v-if="testResultMsg"
          :title="testResultMsg"
          :type="testPassed ? 'success' : 'error'"
          :closable="false"
          show-icon
          style="margin-bottom: 16px"
        />
        <!-- 新建必须测试通过才能保存；编辑不强制，改了连接信息才提示确认 -->
        <el-alert
          v-if="!form.id && !testPassed"
          title="新建连接需先点击下方「测试连接」并通过后才能保存"
          type="info"
          :closable="false"
          show-icon
          style="margin-bottom: 16px"
        />

        <el-divider content-position="left">连接池配置</el-divider>

        <el-row :gutter="20">
          <el-col :span="12">
            <el-form-item label="最大连接数" prop="maxPoolSize" label-width="110px">
              <el-input-number v-model="form.maxPoolSize" :min="1" :max="200" style="width: 140px" />
            </el-form-item>
          </el-col>
          <el-col :span="12">
            <el-form-item label="超时时间(秒)" prop="timeout" label-width="110px">
              <el-input-number v-model="form.timeout" :min="1" :max="300" style="width: 140px" />
            </el-form-item>
          </el-col>
        </el-row>

        <el-form-item label="描述" prop="description">
          <el-input v-model="form.description" type="textarea" :rows="3"
            placeholder="一句话描述这个数据库，例如：MES 生产订单主库，存 2024 年至今的生产工单" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button type="success" :loading="testing" @click="handleFormTest">
          {{ testing ? '测试中...' : '测试连接' }}
        </el-button>
        <el-button text @click="cancel">{{ $t('btn.cancel') }}</el-button>
        <!-- 编辑已有连接不再强制测试，避免只改名称/描述也保存不了；连接信息有改动时会二次确认 -->
        <el-button type="primary" :disabled="detailLoading || (!form.id && !testPassed)" @click="submitForm">
          {{ $t('btn.submit') }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 批量导入数据库配置对话框（密码需手动输入） -->
    <el-dialog title="批量导入数据库配置" v-model="importOpen" width="760px" append-to-body @close="resetImport">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
        title="导入的 JSON 必须为一个数组，每个元素对应一条数据库连接配置（ConnectSqlConnection 完整字段，不含 id）。">
        <template #default>
          必填：name、dbType、host、port、database<br />
          注意：出于安全，密码不会随 JSON 导入，需在下表的"密码"列手动输入；账号(username)若为空/null 也需在下表"用户名"列填写<br />
          示例：<code style="word-break: break-all">[{"name":"连接A","dbType":"mysql","host":"127.0.0.1","port":3306,"username":"root","database":"test"}]</code>
        </template>
      </el-alert>

      <el-input v-model="importText" type="textarea" :rows="8" placeholder="在此粘贴 JSON，或将 .json 文件拖拽到下方区域" />

      <div class="import-drop-zone" :class="{ 'is-dragover': dragOver }"
        @dragover.prevent="dragOver = true" @dragleave.prevent="dragOver = false"
        @drop.prevent="onImportDrop">
        将 .json 文件拖拽到此处，或
        <el-button text type="primary" @click="pickFile">点击选择文件</el-button>
        <input ref="fileInput" type="file" accept=".json,application/json" style="display:none" @change="onFileChange" />
      </div>

      <el-alert v-if="importError" type="error" :closable="false" show-icon style="margin-top: 12px" :title="importError" />

      <el-table v-if="importPreview.length" :data="importPreview" border size="small" style="margin-top: 12px">
        <el-table-column type="index" label="#" width="50" align="center" />
        <el-table-column label="名称" min-width="140">
          <template #default="{ row }">
            <el-input v-model="row.name" placeholder="请输入名称" />
          </template>
        </el-table-column>
        <el-table-column prop="dbType" label="类型" width="100" align="center" />
        <el-table-column label="主机(IP)" min-width="130">
          <template #default="{ row }">
            <el-input v-model="row.host" placeholder="请输入主机/IP" />
          </template>
        </el-table-column>
        <el-table-column label="用户名" min-width="120">
          <template #default="{ row }">
            <el-input v-model="row.username" placeholder="账号为 null，请填写" />
          </template>
        </el-table-column>
        <el-table-column label="密码" width="180">
          <template #default="{ row }">
            <el-input v-model="row._password" type="password" show-password placeholder="请输入密码" />
          </template>
        </el-table-column>
      </el-table>

      <template #footer>
        <el-button text @click="importOpen = false">{{ $t('btn.cancel') }}</el-button>
        <el-button type="primary" :disabled="!canImport" :loading="importing" @click="handleImport">
          确认导入 ({{ importPreview.length }})
        </el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="SqlConnection">
import { QuestionFilled, Search } from '@element-plus/icons-vue'
import { listSqlConnection, getSqlConnection, addSqlConnection, updateSqlConnection, delSqlConnection, testSqlConnection, importBatch } from '@csharp/api/connect/sqlConnection'
import { avatarBg, avatarText, formatDate } from '../components/cardHelper'
import useUserStore from '@csharp/store/modules/user'

const { proxy } = getCurrentInstance()
const userStore = useUserStore()

// 密码掩码：非管理员固定看到 6 个点；提交时后端按“掩码=保持原密码”处理
const PASSWORD_MASK = '••••••'
// 仅管理员（userId=1）与二级管理员（角色标识 admin）可查看/切换明文
const canViewPassword = computed(() => userStore.userId === 1 || (userStore.roles || []).includes('admin'))


// 遮罩层
const loading = ref(false)
// 总条数
const total = ref(0)
// 连接列表数据
const connList = ref([])
// 弹出层标题
const title = ref('')
// 是否显示弹出层
const open = ref(false)
// 编辑弹窗加载详情（密码等）时的遮罩
const detailLoading = ref(false)

const queryParams = reactive({
  pageNum: 1,
  pageSize: 20,
  name: undefined,
  dbType: undefined,
  // 连接状态：1 已连接 / 0 未连接 / undefined 全部（后端分页前过滤，跨页准确）
  status: undefined
})

// ============ 卡片视图：筛选 + 批量管理 ============
// 类型、状态筛选都走**后端**（ConnectSqlConnectionQueryInfo 支持 dbType / status），跨页准确。
const dbTypeFilter = ref('')
const dbTypeFilters = [
  { label: '全部', value: '' },
  { label: 'MySQL', value: 'mysql' },
  { label: 'SQL Server', value: 'sqlserver' }
]

function handleDbTypeFilter(value) {
  dbTypeFilter.value = value || ''
  queryParams.dbType = dbTypeFilter.value || undefined
  handleQuery()
}

const statusFilter = ref('all')
const statusFilters = [
  { label: '全部', value: 'all' },
  { label: '已连接', value: 'connected' },
  { label: '未连接', value: 'disconnected' }
]

function handleStatusFilter(value) {
  statusFilter.value = value || 'all'
  queryParams.status = value === 'connected' ? 1 : value === 'disconnected' ? 0 : undefined
  handleQuery()
}

// 服务端已按状态筛过，这里只是模板/全选逻辑的数据源别名
const filteredList = computed(() => connList.value || [])

// 批量管理：表格的勾选列没有了，改由「批量管理」开关 + 卡片右上角勾选框承担。
// selectedIds 就是原表格的 ids，测试 / 导出 / 删除逻辑照旧吃它。
const batchMode = ref(false)
const selectedIds = ref([])

const allChecked = computed(() =>
  filteredList.value.length > 0 && filteredList.value.every(r => selectedIds.value.includes(r.id))
)
const someChecked = computed(() => selectedIds.value.length > 0 && !allChecked.value)

// 发送到打包中心用：把选中的 id 还原成完整对象（暂存区要展示名称与数据库类型）
const selectedRows = computed(() =>
  (filteredList.value || [])
    .filter(r => selectedIds.value.includes(r.id))
    .map(r => ({ id: r.id, name: r.name, subType: dbTypeLabel(r.dbType) }))
)

function isSelected(item) {
  return !!item && selectedIds.value.includes(item.id)
}

function toggleSelect(item) {
  if (!item || item.id == null) return
  const i = selectedIds.value.indexOf(item.id)
  if (i >= 0) selectedIds.value.splice(i, 1)
  else selectedIds.value.push(item.id)
}

/** 全选 / 取消全选：只作用于当前页可见（已过状态筛选）的卡片 */
function toggleAll(checked) {
  selectedIds.value = checked ? filteredList.value.map(r => r.id) : []
}

function clearSelection() {
  selectedIds.value = []
}

function toggleBatchMode() {
  batchMode.value = !batchMode.value
  if (!batchMode.value) clearSelection()
}

/** 卡片点击：批量管理时 = 勾选；普通态 = 打开编辑弹窗（卡片的主操作） */
function onCardClick(item) {
  if (batchMode.value) toggleSelect(item)
  else handleUpdate(item)
}

// ============ 卡片展示辅助 ============
// avatarBg / avatarText / formatDate 已抽到 ../components/cardHelper（与连接器/连接流/技能页共用）

/** 数据库类型 → 中文标签（库里的值大小写不统一，统一小写比较） */
function dbTypeLabel(type) {
  return String(type || '').toLowerCase() === 'sqlserver' ? 'SQL Server' : 'MySQL'
}

/** 主机:端口 —— 卡片底栏第一行的加粗部分 */
function connEndpoint(item) {
  if (!item) return '—'
  const host = item.host || '—'
  return item.port ? `${host}:${item.port}` : host
}

/** 连接目标全量文本（host:port/库），用于 title 提示 —— 底栏会被 CSS 截断 */
function connTarget(item) {
  if (!item) return ''
  const endpoint = connEndpoint(item)
  return item.database ? `${endpoint}/${item.database}` : endpoint
}

// MySQL 默认表单
function getDefaultForm() {
  return {
    id: undefined,
    dbType: 'mysql',
    name: undefined,
    host: undefined,
    port: 3306,
    username: undefined,
    password: undefined,
    database: undefined,
    charset: 'utf8mb4',
    // SQL Server 专属
    authType: 'sql',
    instance: undefined,
    // 连接池
    maxPoolSize: 20,
    timeout: 30,
    description: undefined,
    status: 0
  }
}

const state = reactive({
  form: getDefaultForm(),
  rules: {
    dbType: [{ required: true, message: '请选择数据库类型', trigger: 'change' }],
    name: [{ required: true, message: '连接名称不能为空', trigger: 'blur' }],
    host: [{ required: true, message: '主机地址不能为空', trigger: 'blur' }],
    port: [{ required: true, message: '端口不能为空', trigger: 'blur' }],
    username: [{ required: true, message: '用户名不能为空', trigger: 'blur' }],
    password: [{  message: '密码不能为空', trigger: 'blur' }],
    database: [{ required: true, message: '数据库名称不能为空', trigger: 'blur' }]
  }
})
const formRef = ref()
const { form, rules } = toRefs(state)

// 表单内测试连接状态
const testPassed = ref(false)
const testing = ref(false)
const testResultMsg = ref('')

/** 监听连接关键字段变更，重置测试状态 */
watch(
  () => [form.value.dbType, form.value.host, form.value.port, form.value.username, form.value.password, form.value.database],
  () => {
    testPassed.value = false
    testResultMsg.value = ''
  }
)

/** 数据库类型切换 */
function handleDbTypeChange(newType) {
  // 切换类型时重置连接相关字段，保留共用字段
  if (newType === 'mysql') {
    form.value.port = 3306
    form.value.charset = 'utf8mb4'
    form.value.authType = undefined
    form.value.instance = undefined
  } else if (newType === 'sqlserver') {
    form.value.port = 1433
    form.value.authType = 'sql'
    form.value.charset = undefined
  }
  // 数据库类型变了，必须重新测试
  testPassed.value = false
  testResultMsg.value = ''
}

async function getList() {
  // 列表一变，之前勾选的 id 可能已不在当前页 —— 清掉，避免"看不见的批量删除"
  clearSelection()
  loading.value = true
  try {
    const resp = await listSqlConnection(queryParams)
    connList.value = resp.data.result ?? resp.data.rows ?? []
    total.value = resp.data.totalNum ?? resp.data.total ?? 0
  } catch (e) { proxy.$modal.msgError('查询失败') }
  loading.value = false
}


/** 取消按钮 */
function cancel() {
  open.value = false
  reset()
}

/** 表单重置 */
function reset() {
  form.value = getDefaultForm()
  testPassed.value = false
  testing.value = false
  testResultMsg.value = ''
  proxy.resetForm('formRef')
}

/** 搜索按钮操作 */
function handleQuery() {
  queryParams.pageNum = 1
  getList()
}

/** 重置：搜索词、类型、状态一起清掉。
 *  卡片版没有 el-form 了，不能再靠 proxy.resetForm('queryForm')（会找不到表单而静默失效）。 */
function resetQuery() {
  queryParams.name = undefined
  queryParams.dbType = undefined
  queryParams.status = undefined
  dbTypeFilter.value = ''
  statusFilter.value = 'all'
  handleQuery()
}

/** 新增按钮操作 */
function handleAdd() {
  reset()
  open.value = true
  title.value = '新增 SQL 连接'
}

// 打开编辑时的连接关键字段快照：用于判断“改了连接信息但没测试”
const connFieldKeys = ['dbType', 'host', 'port', 'username', 'password', 'database', 'charset', 'authType', 'instance']
let originalConn = {}
// 打开编辑时的原始密码（管理员为明文）：未修改时不回传，避免明文进操作日志
let originalPassword = ''

// 掩码与“空”等价：非管理员聚焦清空掩码后，不应误判成“改了密码”
function connValue(key) {
  const v = form.value[key]
  return v === PASSWORD_MASK ? '' : (v ?? '')
}

function snapshotConn() {
  return connFieldKeys.reduce((acc, k) => {
    acc[k] = connValue(k)
    return acc
  }, {})
}

function connInfoChanged() {
  return connFieldKeys.some(k => String(connValue(k)) !== String(originalConn[k] ?? ''))
}

/** 非管理员聚焦密码框时清掉掩码：不输入=保持原密码，输入=设置新密码 */
function onPasswordFocus() {
  if (!canViewPassword.value && form.value.password === PASSWORD_MASK) {
    form.value.password = ''
  }
}

/** 非管理员离开密码框且没输入时恢复 6 个点，避免看起来像“密码被清空” */
function onPasswordBlur() {
  if (!canViewPassword.value && !form.value.password) {
    form.value.password = PASSWORD_MASK
  }
}

/** 提交/测试时实际的密码：未修改（掩码/空/与打开时一致）返回 undefined，后端保留原密码 */
function passwordForRequest() {
  const pwd = form.value.password === PASSWORD_MASK ? '' : (form.value.password || '')
  if (form.value.id && (!pwd || pwd === originalPassword)) return undefined
  return pwd || undefined
}

/** 修改按钮操作（卡片点击与「编辑」按钮共用） */
async function handleUpdate(row) {
  reset()
  const id = (row && row.id) || selectedIds.value[0]
  if (!id) return
  const currentRow = (row && row.id) ? row : connList.value.find((item) => item.id === id)
  title.value = '修改 SQL 连接'
  open.value = true
  detailLoading.value = true
  try {
    // 详情接口按角色返回密码：管理员/二级管理员为明文，其他人为 6 个点
    const resp = await getSqlConnection(id)
    // 拦截器已剥掉 axios 外壳：resp.data 就是 DTO（兼容个别包一层 result 的写法）
    const detail = resp.data?.result || resp.data || {}
    form.value = {
      ...(currentRow || {}),
      ...detail,
      password: detail.password || (canViewPassword.value ? undefined : PASSWORD_MASK),
      charset: detail.charset || 'utf8mb4',
      authType: detail.authType || 'sql',
      instance: detail.instance || undefined,
      maxPoolSize: detail.maxPoolSize || 20,
      timeout: detail.timeout || 30
    }
  } catch (e) {
    // 详情读取失败不影响保存：密码留空/掩码，后端会保留原密码
    form.value = {
      ...(currentRow || {}),
      password: canViewPassword.value ? undefined : PASSWORD_MASK,
      charset: currentRow?.charset || 'utf8mb4',
      authType: currentRow?.authType || 'sql',
      instance: currentRow?.instance || undefined,
      maxPoolSize: currentRow?.maxPoolSize || 20,
      timeout: currentRow?.timeout || 30
    }
    proxy.$modal.msgWarning('未能读取连接详情，密码将保持原值')
  } finally {
    detailLoading.value = false
    originalConn = snapshotConn()
    originalPassword = form.value.password === PASSWORD_MASK ? '' : (form.value.password || '')
  }
}

async function handleTestConnect(row) {
  const connRow = row && row.id ? row : connList.value.find(item => item.id === selectedIds.value[0])
  if (!connRow) { proxy.$modal.msgWarning('请先选择一条数据'); return }
  proxy.$modal.loading(`正在测试连接 [${connRow.name}]，请稍候...`)
  try {
    const resp = await testSqlConnection({ id: connRow.id, ...connRow })
    proxy.$modal.closeLoading()
    if (resp.data?.result?.success || resp.data?.success) {
      connRow.status = 1
      proxy.$modal.msgSuccess(`连接 [${connRow.name}] 测试成功！`)
    } else {
      connRow.status = 0
      proxy.$modal.msgError(`连接 [${connRow.name}] 测试失败：${resp.data?.result?.message || resp.data?.message || '未知错误'}`)
    }
  } catch (e) { proxy.$modal.closeLoading(); proxy.$modal.msgError('测试请求失败') }
}


async function handleFormTest() {
  const fieldsToCheck = ['host', 'port', 'username', 'database']
  if (!form.value.id) {
    fieldsToCheck.push('password')
  }
  for (const field of fieldsToCheck) {
    if (!form.value[field]) { proxy.$modal.msgWarning('请先填写完整的连接信息后再测试'); return }
  }
  testing.value = true; testPassed.value = false; testResultMsg.value = ''
  try {
    // 只提取连接测试需要的字段，与卡片上测试保持一致
    const testData = {
      id: form.value.id,
      name: form.value.name,
      dbType: form.value.dbType,
      host: form.value.host,
      port: form.value.port,
      username: form.value.username,
      password: passwordForRequest(),
      database: form.value.database,
      charset: form.value.charset,
      authType: form.value.authType,
      instance: form.value.instance
    }
    const resp = await testSqlConnection(testData)
    if (resp.data?.result?.success || resp.data?.success) {
      testPassed.value = true
      form.value.status = 1
      testResultMsg.value = `连接测试成功！${form.value.dbType === 'mysql' ? 'MySQL' : 'SQL Server'} ${form.value.host}:${form.value.port}/${form.value.database} 连接正常`
      proxy.$modal.msgSuccess('连接测试成功')
    } else {
      form.value.status = 0
      testResultMsg.value = '连接测试失败：' + (resp.data?.result?.message || resp.data?.message || '未知错误')
      proxy.$modal.msgError('连接测试失败')
    }
  } catch (e) { testResultMsg.value = '测试请求失败'; proxy.$modal.msgError('测试请求失败') }
  testing.value = false
}

async function submitForm() {
  // 新建：仍要求先测试通过（状态准确，避免连接器和技能拿到坏配置）
  if (!form.value.id && !testPassed.value) {
    proxy.$modal.msgWarning('新建连接请先测试通过后再保存')
    return
  }
  // 编辑：只改名称/描述/连接池可直接保存；动了连接信息又没测试则二次确认
  if (form.value.id && !testPassed.value && connInfoChanged()) {
    try {
      await proxy.$modal.confirm('连接信息已修改但尚未测试通过，仍要保存吗？')
    } catch {
      return
    }
  }
  proxy.$refs.formRef.validate(async (valid) => {
    if (valid) {
      // 未修改密码（掩码/空/与打开时一致）不回传，后端保留原密码
      const payload = { ...form.value, password: passwordForRequest() }
      try {
        if (payload.id != undefined) {
          await updateSqlConnection(payload)
            .then(resp => {
              if (resp.code === 200) {
                proxy.$modal.msgSuccess('修改成功')
                open.value = false
                getList()
              } else {
                proxy.$modal.msgError(resp.msg || '修改失败')
              }
            })
        } else {
          await addSqlConnection(payload)
            .then(resp => {
              if (resp.code === 200) {
                proxy.$modal.msgSuccess('新增成功')
                open.value = false
                getList()
              } else {
                proxy.$modal.msgError(resp.msg || '新增失败')
              }
            })
        }
      } catch (e) { proxy.$modal.msgError('操作失败') }
    }
  })
}


/** 删除：传 row = 删这一条（卡片按钮）；不传 = 删批量勾选的（批量条）。
 *  ⚠️ 原表格版靠「工具栏按钮把点击事件当 row 传进来」才没炸，卡片版必须显式判空。 */
function handleDelete(row) {
  const deleteIds = row && row.id ? [row.id] : selectedIds.value
  if (!deleteIds.length) { proxy.$modal.msgWarning('请先选择要删除的连接'); return }
  const names = row && row.id
    ? row.name
    : connList.value.filter(item => deleteIds.includes(item.id)).map(item => item.name).join('、')
  proxy.$confirm('是否确认删除 SQL 连接 "' + names + '"？删除后不可恢复。')
    .then(() => {
      delSqlConnection(deleteIds)
        .then(resp => {
          if (resp.code === 200) { proxy.$modal.msgSuccess('删除成功'); getList() }
          else { proxy.$modal.msgError(resp.msg || '删除失败') }
        })
    })
    .catch(() => { })
}

/** 批量导出：勾选配置 → 剔 id 的 JSON 下载 */
function handleBatchExport() {
  if (!selectedIds.value.length) { proxy.$modal.msgWarning('请先勾选要导出的配置'); return }
  const selected = connList.value.filter(item => selectedIds.value.includes(item.id))
  const payload = selected.map(({ id, ...rest }) => rest)
  const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' })
  const url = window.URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `sqlConnection_export_${Date.now()}.json`
  a.click()
  window.URL.revokeObjectURL(url)
  proxy.$modal.msgSuccess(`导出成功，共 ${payload.length} 条`)
}

// 导入相关
const importOpen = ref(false)
const importText = ref('')
const dragOver = ref(false)
const importPreview = ref([])
const importError = ref('')
const importing = ref(false)
const fileInput = ref()

function pickFile() { fileInput.value?.click() }

function onFileChange(e) {
  const file = e.target.files[0]
  if (!file) return
  readImportFile(file)
  e.target.value = ''
}

function onImportDrop(e) {
  dragOver.value = false
  const file = e.dataTransfer.files && e.dataTransfer.files[0]
  if (!file) return
  readImportFile(file)
}

function readImportFile(file) {
  if (!file.name.endsWith('.json')) { proxy.$modal.msgWarning('请选择 .json 格式文件'); return }
  const reader = new FileReader()
  reader.readAsText(file)
  reader.onload = (e) => { importText.value = e.target.result; parseImport() }
  reader.onerror = () => { proxy.$modal.msgError('文件读取失败') }
}

function parseImport() {
  importError.value = ''
  importPreview.value = []
  const text = (importText.value || '').trim()
  if (!text) return
  let parsed
  try { parsed = JSON.parse(text) } catch (err) { importError.value = 'JSON 解析失败：' + err.message; return }
  let items = []
  if (Array.isArray(parsed)) items = parsed
  else if (parsed.items && Array.isArray(parsed.items)) items = parsed.items
  else if (parsed.name && parsed.dbType) items = [parsed]
  else { importError.value = 'JSON 格式不正确，请使用导出的配置文件'; return }
  if (!items.length) { importError.value = '文件内容无效或为空'; return }
  const first = items[0]
  if (!first.name || !first.dbType || !first.host || !first.port || !first.database) {
    importError.value = 'JSON 缺少必填字段（name、dbType、host、port、database）'
    return
  }
  // 不允许携带 id，密码需手动填写；账号(username)允许为空，导入前再填
  items.forEach((it) => { delete it.id; it._password = '' })
  importPreview.value = items
}

function resetImport() {
  importText.value = ''
  importPreview.value = []
  importError.value = ''
  dragOver.value = false
  importing.value = false
}

const canImport = computed(() => importPreview.value.length > 0 && !importing.value && importPreview.value.every(i => i.username && i._password))

watch(importText, () => { parseImport() })

async function handleImport() {
  if (!canImport.value) {
    if (importError.value) proxy.$modal.msgError(importError.value)
    else if (!importPreview.value.length) proxy.$modal.msgError('没有可导入的配置')
    else proxy.$modal.msgWarning('请为每条配置手动输入密码')
    return
  }
  importing.value = true
  try {
    const payload = importPreview.value.map(({ _password, ...rest }) => ({ ...rest, password: _password }))
    const resp = await importBatch({ connections: payload })
    if (resp.code === 200) {
      proxy.$modal.msgSuccess('导入成功')
      importOpen.value = false
      resetImport()
      getList()
    } else { proxy.$modal.msgError(resp.msg || '导入失败') }
  } catch (e) { proxy.$modal.msgError('导入失败：' + (e.message || e)) }
  finally { importing.value = false }
}


getList()
</script>

<style lang="scss" scoped>
/* 卡片列表通用样式（头部 / 筛选行 / 批量条 / 网格 / 卡片）—— 与连接器、连接流、定时任务、技能页共用同一份，
   ⚠️ 必须 @use，不能 @import；样式块也必须带 lang="scss"。 */
@use '../components/cardList' as *;

/* 底栏信息分两行：第一行「主机:端口 · 库名」，第二行更新时间。
   共享层的 .cl-meta 是单行截断（nowrap + ellipsis），本页按需覆盖成两行 ——
   否则「更新时间」在原表格里是一列，卡片版会被挤掉、只能 hover 才看得到。 */
.cl-card-foot .cl-meta.sq-meta {
  white-space: normal;
  line-height: 1.5;
}
.sq-meta-line {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

/* 弹窗内分组标题（连接信息 / 连接池配置）稍微放大，便于快速定位 */
:deep(.el-divider__text) {
  font-size: 15px;
  font-weight: 600;
}

/* 非管理员密码框下方的说明 */
.pwd-mask-tip {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.4;
}

/* 批量导入弹窗的拖拽区（本页独有） */
.import-drop-zone {
  margin-top: 12px;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
  padding: 18px;
  text-align: center;
  background: #fafafa;
  transition: all 0.2s;
  cursor: pointer;
}
.import-drop-zone.is-dragover {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}
</style>
