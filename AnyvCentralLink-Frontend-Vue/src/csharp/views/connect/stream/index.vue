<template>
  <div class="app-container">
    <!-- 头部：标题 + 搜索 + 新建 -->
    <div class="cl-head">
      <div>
        <h2 class="cl-title">连接流</h2>
        <p class="cl-sub">把多个连接器按画布编排成一条执行链路，上线后可供定时任务与技能调用</p>
      </div>
      <div class="cl-head-right">
        <el-input
          v-model="queryParams.Keyword"
          class="cl-search"
          placeholder="搜索名称 / 类型 / 协议 / 描述"
          clearable
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        >
          <template #suffix>
            <el-icon class="cl-search-icon" @click="handleQuery"><Search /></el-icon>
          </template>
        </el-input>
        <el-button circle icon="refresh" @click="resetQuery" />
        <el-button type="primary" icon="plus" @click="handleAdd">新建连接流</el-button>
      </div>
    </div>

    <!-- 筛选行：状态（前端过滤当前页）+ 右侧批量管理入口 -->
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
      <div class="cl-filter-right">
        <!-- 视图切换：卡片 / 横向。选择写进「操作习惯」，刷新和下次进来都保持 -->
        <el-radio-group v-model="viewMode" size="small" class="cl-view-switch">
          <el-radio-button value="card">卡片</el-radio-button>
          <el-radio-button value="list">横向</el-radio-button>
        </el-radio-group>
        <el-button type="info" plain icon="document" @click="streamLogOpen = true">连接流日志</el-button>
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

    <!-- 批量操作条 -->
    <div v-if="batchMode" class="cl-batchbar">
      <span class="cl-batchbar-info">
        <el-checkbox :model-value="allChecked" :indeterminate="someChecked" @change="toggleAll">
          {{ viewMode === 'list' ? '全选全部' : '全选当前页' }}
        </el-checkbox>
        已选 <strong>{{ selectedIds.length }}</strong> 项
      </span>
      <span class="cl-batchbar-actions">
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
    <div v-if="viewMode === 'card'" v-loading="loading" class="cl-grid">
      <div
        v-for="item in filteredList"
        :key="item.id"
        class="cl-card cl-card-clickable"
        :class="{ 'cl-card-active': isSelected(item), 'cl-card-has-check': batchMode }"
        @click="onCardClick(item)"
      >
        <span v-if="batchMode" class="cl-check" @click.stop>
          <el-checkbox :model-value="isSelected(item)" @change="() => toggleSelect(item)" />
        </span>

        <div class="cl-card-top">
          <div class="cl-avatar" :style="{ background: avatarBg(item.name) }">{{ avatarText(item.name) }}</div>
          <div class="cl-card-title">
            <div class="cl-name" :title="item.name">{{ item.name }}</div>
            <div class="cl-tags">
              <span class="cl-tag cl-tag-info" :title="'类型：' + (item.type || '未设置')">
                {{ item.type || '未设置类型' }}
              </span>
              <span class="cl-tag" :class="item.isOnline === 1 ? 'cl-tag-on' : 'cl-tag-off'">
                {{ item.isOnline === 1 ? '已上线' : '未上线' }}
              </span>
            </div>
          </div>
        </div>

        <p class="cl-desc">{{ item.describe || '（暂无描述）' }}</p>

        <div class="cl-card-foot">
          <span class="cl-meta" :title="item.protocol ? '协议：' + item.protocol : '未配置协议'">
            {{ item.protocol ? '协议：' + item.protocol : '未配置协议' }}
          </span>
          <span v-if="!batchMode" class="cl-actions">
            <el-tooltip content="执行连接流（按开始节点入参填写后运行）" placement="top">
              <el-button size="small" text type="primary" icon="video-play" @click.stop="handleRun(item)" />
            </el-tooltip>
            <el-tooltip content="编辑基本信息（名称 / 类型 / 协议 / 描述）" placement="top">
              <el-button size="small" text icon="edit-pen" @click.stop="handleUpdate(item)" />
            </el-tooltip>
            <el-tooltip content="编排画布" placement="top">
              <el-button size="small" text icon="set-up" @click.stop="handleConfig(item)" />
            </el-tooltip>
            <el-tooltip :content="item.isOnline === 1 ? '下线' : '上线'" placement="top">
              <el-button
                size="small"
                text
                :icon="item.isOnline === 1 ? 'circle-close' : 'circle-check'"
                @click.stop="handleOnline(item)"
              />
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
        description="暂无连接流，点右上角「新建连接流」"
      />
    </div>

    <!-- 横向列表：按「类型 → 连接流」两级树展开。
         连接流没有平台/子产品字段，所以比连接器少一层，分组用 type（未填归入「未分类」）。
         树是前端按当前平铺列表临时拼的，搜索与状态筛选仍复用同一份数据，不用另开接口。
         与连接器横向视图一样**不分页**：分页会把同一分组切碎，分组数量随翻页乱跳。 -->
    <div v-else v-loading="loading" class="cl-list">
      <el-table
        ref="listTableRef"
        :data="treeRows"
        row-key="rowKey"
        :tree-props="{ children: 'children' }"
        :row-class-name="listRowClass"
        :default-expand-all="treeExpanded"
        border
        @selection-change="onListSelectionChange"
      >
        <el-table-column
          v-if="batchMode"
          type="selection"
          width="46"
          :selectable="isSelectableRow"
        />
        <el-table-column label="名称" min-width="320">
          <template #default="{ row }">
            <div v-if="row.nodeType === 'group'" class="cl-tree-group">
              <span class="cl-tree-dot cl-tree-dot-platform"></span>
              <strong>{{ row.name }}</strong>
              <span class="cl-tree-count">{{ row.children.length }} 条连接流</span>
            </div>
            <div v-else class="cl-tree-bridge">
              <div class="cl-avatar cl-avatar-sm" :style="{ background: avatarBg(row.name) }">
                {{ avatarText(row.name) }}
              </div>
              <div class="cl-tree-bridge-text">
                <div class="cl-name" :title="row.name">{{ row.name }}</div>
                <div class="cl-tree-desc">{{ row.describe || '（暂无描述）' }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="120" align="center">
          <template #default="{ row }">
            <span v-if="row.nodeType === 'stream'" class="cl-tag cl-tag-info">{{ row.type || '未设置' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="协议" width="110" align="center">
          <template #default="{ row }">
            <span v-if="row.nodeType === 'stream'" class="cl-tree-url">{{ row.protocol || '未配置' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <span
              v-if="row.nodeType === 'stream'"
              class="cl-tag"
              :class="row.isOnline === 1 ? 'cl-tag-on' : 'cl-tag-off'"
            >
              {{ row.isOnline === 1 ? '已上线' : '未上线' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="300" fixed="right" align="center">
          <template #default="{ row }">
            <div v-if="row.nodeType === 'stream'" class="cl-tree-actions">
              <el-button link type="success" size="small" @click="handleRun(row)">执行</el-button>
              <el-button link type="primary" size="small" @click="handleConfig(row)">编排</el-button>
              <el-button link type="primary" size="small" @click="handleUpdate(row)">编辑</el-button>
              <el-button link size="small" @click="handleOnline(row)">
                {{ row.isOnline === 1 ? '下线' : '上线' }}
              </el-button>
              <el-button link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <el-empty
        v-if="!loading && !filteredList.length"
        class="cl-empty"
        description="暂无连接流，点右上角「新建连接流」"
      />
    </div>

    <!-- 分页只在卡片视图出现：横向列表要全量才能正确统计每个类型下的连接流数量 -->
    <pagination v-if="viewMode === 'card'" v-model:total="total" v-model:page="queryParams.pageNum"
      v-model:limit="queryParams.pageSize" @pagination="getList" />

    <!-- 添加或修改stream对话框 -->
    <el-dialog :title="title" v-model="open" width="500px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入名称" />
        </el-form-item>
        <el-form-item label="类型" prop="type">
          <el-input v-model="form.type" placeholder="请输入类型" />
        </el-form-item>
        <el-form-item label="协议" prop="protocol">
          <el-select v-model="form.protocol" placeholder="请选择协议" style="width: 100%">
            <el-option label="HTTP" value="HTTP" />
            <el-option label="gRPC" value="gRPC" />
            <el-option label="WebSocket" value="WebSocket" />
            <el-option label="TCP" value="TCP" />
            <el-option label="UDP" value="UDP" />
          </el-select>
        </el-form-item>
        <el-form-item label="描述" prop="describe">
          <el-input v-model="form.describe" type="textarea" placeholder="请输入描述" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="cancel">{{ $t('btn.cancel') }}</el-button>
        <el-button type="primary" @click="submitForm">{{ $t('btn.submit') }}</el-button>
      </template>
    </el-dialog>

    <!-- 执行连接流：入参弹窗 -->
    <el-dialog v-model="runDialogVisible" title="执行连接流" width="640px" append-to-body>
      <template v-if="runInputFields.length">
        <el-alert title="按开始节点的入参定义填写参数值，供连接器手动映射引用" type="info" :closable="false" show-icon style="margin-bottom:12px" />
        <el-form label-width="120px">
          <el-form-item v-for="f in runInputFields" :key="f.name" :label="f.name">
            <el-input v-model="f.value" :placeholder="f.description || '参数值'" />
          </el-form-item>
        </el-form>
      </template>
      <template v-else>
        <el-alert title="开始节点未定义入参，可直接填写起始变量 JSON 并入变量池" type="info" :closable="false" show-icon style="margin-bottom:12px" />
        <el-input v-model="runInput" type="textarea" :rows="6"
          placeholder='起始变量 JSON，例如：{"amount": 150, "name": "张三"}' />
      </template>
      <template #footer>
        <el-button text @click="runDialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="runLoading" @click="doRun">开始执行</el-button>
      </template>
    </el-dialog>

    <!-- 执行结果弹窗：轨迹（含每个节点的实际入参/出参）、业务数据、最终输出的统一展示。
         与定时任务页共用同一组件，避免一处能看到错误、另一处只弹一句「成功」。 -->
    <run-result-dialog v-model:visible="runResultVisible" :result="runResult" />

    <!-- 连接流完整日志：与连接器/定时任务日志同一套 biz_log，按 logId 串联节点日志 -->
    <stream-log-dialog v-model="streamLogOpen" />
  </div>
</template>

<script setup name="Stream">
import { Search } from '@element-plus/icons-vue'
import { listStream, addStream, updateStream, delStream, setOnline, runStream, getStreamChart } from '@csharp/api/connect/stream'
import { menuPath } from '@csharp/utils/menuRoute'
import { getHabits, saveHabits } from '@csharp/utils/userHabits'
import { avatarBg, avatarText } from '../components/cardHelper'
import RunResultDialog from '../components/RunResultDialog.vue'
import StreamLogDialog from './logDialog.vue'

const { proxy } = getCurrentInstance()
const streamLogOpen = ref(false)
const router = useRouter()
// 遮罩层
const loading = ref(false)
// 总条数
const total = ref(0)
// stream表格数据
const streamList = ref([])
// 弹出层标题
const title = ref('')
// 是否显示弹出层
const open = ref(false)
const queryParams = reactive({
  pageNum: 1,
  pageSize: 20,
  // 关键词检索：后端 ConnectStreamQueryInfo.Keyword 同时匹配 名称/类型/协议/描述
  Keyword: undefined,
  // 上线状态：1 已上线 / 0 未上线 / undefined 全部（后端分页前过滤，跨页准确）
  IsOnline: undefined
})

// 横向视图一次取全量的条数上限。取 9999 而不是真「不分页」：
// 后端 listStream 走分页接口，仍需要一个 pageSize；给个足够大的值即可。
const LIST_PAGE_SIZE = 9999

// ============ 视图切换：卡片 / 横向列表 ============
// 默认值来自「右上角头像 → 操作习惯」里的 streamViewMode；
// 页面内切换后写回同一份偏好，下次进来就跟着走。
const viewMode = ref(getHabits().streamViewMode === 'list' ? 'list' : 'card')

// 横向树（类型 → 连接流）默认展开/收起来自「操作习惯」，页面打开时读一次即可；
// default-expand-all 是初始化属性，运行中热切不生效，改完偏好要重新进入页面。
const treeExpanded = getHabits().streamTreeExpanded !== false

watch(viewMode, (val) => {
  saveHabits({ streamViewMode: val })
  // 两种视图取数的分页口径不同（横向取全量），切换后必须重取一次，
  // 否则从卡片（20 条）切到横向，树只会显示这 20 条，看起来像数据丢了。
  getList()
})

// ============ 卡片视图：状态筛选 + 批量管理 ============
// 状态筛选走**后端**（ConnectStreamQueryInfo.IsOnline），分页前先筛，跨页准确。
const statusFilter = ref('all')
const statusFilters = [
  { label: '全部', value: 'all' },
  { label: '已上线', value: 'online' },
  { label: '未上线', value: 'offline' }
]

function handleStatusFilter(value) {
  statusFilter.value = value || 'all'
  queryParams.IsOnline = value === 'online' ? 1 : value === 'offline' ? 0 : undefined
  handleQuery()
}

// 服务端已按状态筛过，这里只是模板/全选逻辑的数据源别名
const filteredList = computed(() => streamList.value || [])

// 批量管理：表格勾选列没了，改由「批量管理」开关 + 卡片右上角勾选框承担；
// selectedIds 就是原表格的 ids，删除逻辑照旧吃它。
const batchMode = ref(false)
const selectedIds = ref([])

const allChecked = computed(() =>
  filteredList.value.length > 0 && filteredList.value.every(r => selectedIds.value.includes(r.id))
)
const someChecked = computed(() => selectedIds.value.length > 0 && !allChecked.value)

// 发送到打包中心用：把选中的 id 还原成完整对象（暂存区要展示名称与类型）
const selectedRows = computed(() =>
  (filteredList.value || [])
    .filter(r => selectedIds.value.includes(r.id))
    .map(r => ({ id: r.id, name: r.name, subType: r.type || '' }))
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

/** 全选 / 取消全选：作用于当前可见（已过状态筛选）的数据；
 *  横向视图不分页，所以那里勾的是全量，卡片视图仍只勾当前页。 */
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

/** 卡片点击：批量管理时 = 勾选；普通态 = 进画布编排（等价于点「配置」按钮） */
function onCardClick(item) {
  if (batchMode.value) toggleSelect(item)
  else handleConfig(item)
}

// ============ 横向列表：类型 → 连接流 两级树 ============
// 连接流没有 platform / subProduct 字段，所以只按 type 分一层（未填归入「未分类」）。
// 树是前端按当前平铺列表临时拼的，关键词搜索、状态筛选仍复用同一份数据，不用另开接口。
// 该视图不分页，streamList 是全量（见 getList 的 LIST_PAGE_SIZE）。
const UNCLASSIFIED = '未分类'

const treeRows = computed(() => {
  const groups = new Map()
  ;(filteredList.value || []).forEach((item) => {
    const gName = (item.type || '').trim() || UNCLASSIFIED
    let g = groups.get(gName)
    if (!g) {
      g = { rowKey: `g:${gName}`, nodeType: 'group', name: gName, children: [] }
      groups.set(gName, g)
    }
    g.children.push({ ...item, nodeType: 'stream', rowKey: `s:${item.id}` })
  })
  // 分组顺序跟随列表顺序（后端按最后操作时间倒序），不额外按拼音排
  return [...groups.values()].map((g) => ({
    rowKey: g.rowKey, nodeType: g.nodeType, name: g.name, children: g.children
  }))
})

function listRowClass({ row }) {
  return row.nodeType === 'group' ? 'cl-list-row-group' : ''
}

/** 分组标题行只是分组，不能勾选 */
function isSelectableRow(row) {
  return row.nodeType === 'stream'
}

/** 列表视图的勾选回写到 selectedIds，删除 / 打包中心的逻辑不用改 */
function onListSelectionChange(rows) {
  // 回填勾选状态时表格会连续触发本事件，若照单全收会把 selectedIds 越刷越少
  if (_syncingSelection) return
  selectedIds.value = (rows || [])
    .filter((r) => r.nodeType === 'stream')
    .map((r) => r.id)
}

// 批量条上的「全选当前页」直接改 selectedIds，el-table 不会自己打勾，
// 所以视图/数据变化后按 id 回填一次，避免「条上说已选 N 项、表格里一个勾都没有」。
const listTableRef = ref()
let _syncingSelection = false

function syncListSelection() {
  if (viewMode.value !== 'list' || !batchMode.value) return
  nextTick(() => {
    const table = listTableRef.value
    if (!table) return
    _syncingSelection = true
    const walk = (rows) => {
      ;(rows || []).forEach((r) => {
        if (r.nodeType === 'stream') {
          table.toggleRowSelection(r, selectedIds.value.includes(r.id))
        } else if (r.children) {
          walk(r.children)
        }
      })
    }
    walk(treeRows.value)
    nextTick(() => {
      _syncingSelection = false
    })
  })
}

// 放在 batchMode / selectedIds 声明之后注册：watch 的依赖数组是当场求值的，
// 提前引用会撞上 TDZ（ReferenceError: Cannot access 'batchMode' before initialization）。
watch([viewMode, treeRows, batchMode], syncListSelection, { flush: 'post' })

const state = reactive({
  form: {},
  rules: {
    name: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
    type: [{ required: true, message: '类型不能为空', trigger: 'blur' }],
    protocol: [{ required: true, message: '协议不能为空', trigger: 'change' }]
  }
})
const formRef = ref()
const { form, rules } = toRefs(state)
// 执行连接流相关状态
const runDialogVisible = ref(false)
const runResultVisible = ref(false)
const runLoading = ref(false)
const runRow = ref(null)
const runInput = ref('{}')
const runInputFields = ref([]) // 按开始节点入参定义生成的表单字段 [{name, description, value}]
const runResult = ref({})
// 结果弹窗（轨迹 + 业务数据 + 最终输出）已抽到 ../components/RunResultDialog.vue 与定时任务页共用

// （执行轨迹的入参/出参展示逻辑已随弹窗一并移入 ../components/RunResultDialog.vue）

/** 查询stream列表 */
function getList() {
  loading.value = true
  // 横向视图不分页：分组数要按全量统计，否则「N 条连接流」会随翻页乱跳。
  // 只改本次请求的分页参数，不动 queryParams —— 切回卡片时仍是用户原来的页码/每页条数。
  const params = viewMode.value === 'list'
    ? { ...queryParams, pageNum: 1, pageSize: LIST_PAGE_SIZE }
    : queryParams
  listStream(params).then((response) => {
    streamList.value = response.data.result
    total.value = response.data.totalNum
  }).finally(() => {
    // .finally 关 loading：请求失败时列表不再永久卡在遮罩里
    loading.value = false
  })
}
// 取消按钮
function cancel() {
  open.value = false
  reset()
}
// 表单重置
function reset() {
  form.value = {
    id: undefined,
    name: undefined,
    type: undefined,
    protocol: undefined,
    describe: undefined
  }
  proxy.resetForm('formRef')
}
/** 搜索按钮操作 */
function handleQuery() {
  queryParams.pageNum = 1
  getList()
}
/** 重置：搜索词和状态筛选一起清掉。
 *  卡片版没有 el-form 了，不能再靠 proxy.resetForm('queryForm')（会找不到表单而失效）。 */
function resetQuery() {
  queryParams.Keyword = undefined
  queryParams.IsOnline = undefined
  statusFilter.value = 'all'
  handleQuery()
}
/** 新增按钮操作 */
function handleAdd() {
  reset()
  open.value = true
  title.value = '添加Stream'
}
/** 修改按钮操作（卡片版总是带着整行数据进来，不再依赖表格选中项） */
function handleUpdate(row) {
  if (!row || !row.id) {
    proxy.$modal.msgWarning('请先选择一条数据')
    return
  }
  reset()
  form.value = { ...row }
  open.value = true
  title.value = '修改Stream'
}
/** 配置按钮操作 */
function handleConfig(row) {
  const streamRow = row && row.id ? row : streamList.value.find((item) => item.id === selectedIds.value[0])
  if (!streamRow) {
    proxy.$modal.msgWarning('请先选择一条数据')
    return
  }
  router.push({
    // 按路由末段反查真实路径：配置页菜单挪到任何区块下都能命中，不再依赖「与列表页同级」
    path: menuPath('streamConfig'),
    query: {
      id: streamRow.id,
      name: streamRow.name,
      type: streamRow.type || '',
      protocol: streamRow.protocol || '',
      describe: streamRow.describe || ''
    }
  })
}
/** 执行按钮操作 */
function handleRun(row) {
  runRow.value = row
  runInput.value = '{}'
  runInputFields.value = []
  runResult.value = {}
  runDialogVisible.value = true
  loadRunInputFields(row.id)
}

// 读取流程图，按开始节点的入参定义生成执行表单（多个开始节点按参数名合并去重；无定义回退 JSON 输入）
async function loadRunInputFields(streamId) {
  try {
    const res = await getStreamChart(streamId)
    // 竞态守卫：快速切换两个流的执行弹窗时先发请求可能后返回，过期响应不得覆盖当前流的入参定义
    if (runRow.value?.id !== streamId) return
    const chartData = res.data?.chartData ?? (res.data?.data?.chartData)
    if (!chartData) return
    const cells = (JSON.parse(chartData).cells || [])
    const seen = new Set()
    const fields = []
    for (const c of cells) {
      if (c.shape !== 'start-node') continue
      const inputs = Array.isArray(c.data?.inputs)
        ? c.data.inputs.map(x => (typeof x === 'string' ? { name: x, description: '' } : x))
        : []
      for (const p of inputs) {
        const name = (p?.name || '').trim()
        if (!name || seen.has(name.toLowerCase())) continue
        seen.add(name.toLowerCase())
        fields.push({ name, description: p?.description || '', value: '' })
      }
    }
    runInputFields.value = fields
  } catch (e) {
    console.warn('读取开始节点入参定义失败，回退 JSON 输入:', e)
  }
}

// 表单字段值 → input 对象：数值/布尔/对象数组按 JSON 解析，其余按字符串（保证条件表达式比较类型正确）
function parseFieldValue(raw) {
  const t = String(raw ?? '').trim()
  if (t === '') return ''
  try {
    const v = JSON.parse(t)
    if (v === null || ['number', 'boolean'].includes(typeof v) || typeof v === 'object') return v
  } catch { /* 非合法 JSON 字面量，按字符串 */ }
  return t
}

/** 开始执行连接流 */
function doRun() {
  let input = {}
  if (runInputFields.value.length) {
    input = {}
    runInputFields.value.forEach(f => {
      input[f.name] = parseFieldValue(f.value)
    })
  } else {
    try {
      input = JSON.parse(runInput.value || '{}')
    } catch {
      proxy.$modal.msgError('起始变量不是合法 JSON')
      return
    }
  }
  runLoading.value = true
  runStream({ id: runRow.value.id, input })
    .then((response) => {
      if (response.code !== 200) {
        proxy.$modal.msgError(response.msg)
        return
      }
      runResult.value = response.data
      runDialogVisible.value = false
      runResultVisible.value = true
    })
    .catch(() => { })
    .finally(() => {
      runLoading.value = false
    })
}
/** 上线/下线按钮操作 */
function handleOnline(row) {
  const newStatus = row.isOnline === 1 ? 0 : 1
  const actionText = newStatus === 1 ? '上线' : '下线'
  proxy
    .$confirm('是否确认将"' + row.name + '"' + actionText + '？')
    .then(function () {
      return setOnline({ id: row.id, isOnline: newStatus })
    })
    .then(function () {
      proxy.$modal.msgSuccess(actionText + '成功')
      getList()
    })
    .catch(() => { })
}
/** 提交按钮 */
function submitForm() {
  proxy.$refs['formRef'].validate((valid) => {
    if (valid) {
      if (form.value.id != undefined) {
        updateStream(form.value).then(() => {
          proxy.$modal.msgSuccess('修改成功')
          open.value = false
          getList()
        })
      } else {
        addStream(form.value).then(() => {
          proxy.$modal.msgSuccess('新增成功')
          open.value = false
          getList()
        })
      }
    }
  })
}
/** 删除按钮操作：带 row = 删这一张卡片；不带 row = 删批量管理里勾选的全部 */
function handleDelete(row) {
  const hasRow = !!(row && row.id)
  const selectedStreams = hasRow
    ? [{ id: row.id, type: row.type }]
    : streamList.value
        .filter((item) => selectedIds.value.includes(item.id))
        .map((item) => ({ id: item.id, type: item.type }))

  if (selectedStreams.length === 0) {
    proxy.$modal.msgWarning('请先选择要删除的数据')
    return
  }

  // 用名称提示更直观（原来是拼接 id，用户看不懂）
  const names = hasRow
    ? `「${row.name}」`
    : streamList.value
        .filter((item) => selectedIds.value.includes(item.id))
        .map((item) => item.name)
        .join('、')
  proxy
    .$confirm('是否确认删除连接流' + names + '？')
    .then(function () {
      return delStream(selectedStreams)
    })
    .then(function () {
      clearSelection()
      getList()
      proxy.$modal.msgSuccess('删除成功')
    })
    .catch(() => { })
}

getList()
</script>

<style lang="scss" scoped>
/* 卡片列表通用样式（头部 / 筛选行 / 批量条 / 网格 / 卡片）
   ⚠️ 必须 @use，不能 @import；样式块也必须带 lang="scss" */
@use '../components/cardList' as *;
</style>
