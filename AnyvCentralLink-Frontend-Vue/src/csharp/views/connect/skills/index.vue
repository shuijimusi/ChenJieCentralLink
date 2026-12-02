<template>
  <div class="app-container skill-page">
    <!-- 左右分栏：左侧技能管理主体始终完整可见、可交互；右侧为内联 AI 侧栏（不遮挡、不锁滚动） -->
    <div class="sk-layout">
      <!-- ============ 左：技能管理 ============ -->
      <div class="sk-main">
        <!-- 头部：标题 + 搜索 + 新建 -->
        <div class="cl-head">
          <div class="cl-head-left">
            <h2 class="cl-title">技能</h2>
            <p class="cl-sub">按需求用 AI 生成技能与步骤编排，也可直接运行已有技能</p>
          </div>
          <div class="cl-head-right">
            <el-input
              v-model="queryParams.Keyword"
              class="cl-search"
              placeholder="搜索名称 / 描述 / 分类（如「金蝶」）"
              clearable
              @keyup.enter="handleQuery"
              @clear="handleQuery"
            >
              <template #suffix>
                <el-icon class="cl-search-icon" @click="handleQuery"><Search /></el-icon>
              </template>
            </el-input>
            <el-button circle icon="refresh" @click="resetQuery" />
            <el-button type="primary" icon="plus" @click="handleAdd">新建技能</el-button>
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
          <!-- 分类筛选：取值来自字典管理「技能类型」大类（connect_skill）的子项（后端过滤，跨页也准） -->
          <div v-if="categoryList.length" class="cl-filter-group">
            <span class="cl-filter-label">分类</span>
            <button
              class="cl-chip"
              :class="{ 'cl-chip-active': !categoryFilter }"
              @click="handleCategoryFilter('')"
            >
              全部
            </button>
            <button
              v-for="c in categoryList"
              :key="c.value"
              class="cl-chip"
              :class="{ 'cl-chip-active': categoryFilter === c.value }"
              @click="handleCategoryFilter(c.value)"
            >
              {{ c.label }}
            </button>
          </div>
          <div class="cl-filter-right">
            <el-button
              :type="aiVisible ? 'primary' : 'default'"
              plain
              icon="magic-stick"
              @click="aiVisible = !aiVisible"
            >
              {{ aiVisible ? '收起 AI' : 'AI 生成技能' }}
            </el-button>
            <el-button
              :type="batchMode ? 'primary' : 'default'"
              plain
              icon="operation"
              @click="toggleBatchMode"
            >
              {{ batchMode ? '退出批量' : '批量管理' }}
            </el-button>
          </div>
        </div>

        <!-- 批量操作条：仅批量管理模式下出现。技能页原本是单选（点卡片=选中送 AI），
             批量模式开启后点卡片改为勾选，用于批量发送到打包中心。 -->
        <div v-if="batchMode" class="cl-batchbar">
          <span class="cl-batchbar-info">
            <el-checkbox :model-value="allChecked" :indeterminate="someChecked" @change="toggleAll">
              全选当前页
            </el-checkbox>
            已选 <strong>{{ selectedIds.length }}</strong> 项
          </span>
          <span class="cl-batchbar-actions">
            <send-to-bundle-button
              resource-type="skill"
              from-label="技能"
              :rows="selectedRows"
              :disabled="!selectedIds.length"
            />
            <el-button size="small" plain :disabled="!selectedIds.length" @click="clearSelection">清空选择</el-button>
          </span>
        </div>

        <!-- 卡片网格 -->
        <div v-loading="loading" class="cl-grid">
          <div
            v-for="item in filteredList"
            :key="item.id"
            class="cl-card cl-card-clickable"
            :class="{
              'cl-card-active': batchMode ? isBatchSelected(item) : selectedId === item.id,
              'cl-card-has-check': batchMode
            }"
            @click="onCardClick(item)"
          >
            <span v-if="batchMode" class="cl-check" @click.stop>
              <el-checkbox :model-value="isBatchSelected(item)" @change="() => toggleBatchSelect(item)" />
            </span>
            <div class="cl-card-top">
              <div class="cl-avatar" :style="{ background: avatarBg(item.name) }">{{ avatarText(item.name) }}</div>
              <div class="cl-card-title">
                <div class="cl-name" :title="item.name">{{ item.name }}</div>
                <div class="cl-tags">
                  <span class="cl-tag" :class="item.isOnline === 1 ? 'cl-tag-on' : 'cl-tag-off'">
                    {{ item.isOnline === 1 ? '已上线' : '未上线' }}
                  </span>
                  <span class="cl-tag cl-tag-info" :title="'分类：' + categoryLabel(item)">{{ categoryLabel(item) }}</span>
                </div>
              </div>
            </div>

            <p class="cl-desc">{{ item.describe || '（暂无描述）' }}</p>

            <div class="cl-card-foot">
              <span class="cl-meta">
                <span class="cl-meta-strong">{{ stepCount(item) }}</span> 步
                <span class="cl-dot">·</span>
                {{ formatDate(item) || '—' }}
              </span>
              <span class="cl-actions">
                <el-tooltip content="运行技能（在右侧 AI 小窗执行）" placement="top">
                  <el-button size="small" text type="primary" icon="video-play" @click.stop="handleRun(item)" />
                </el-tooltip>
                <el-tooltip content="编辑基本信息（名称 / 描述 / 分类）" placement="top">
                  <el-button size="small" text icon="edit-pen" @click.stop="handleEdit(item)" />
                </el-tooltip>
                <el-tooltip content="编排步骤" placement="top">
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

          <el-empty v-if="!loading && !filteredList.length" class="cl-empty" description="暂无技能，点右上角「新建技能」或用 AI 生成" />
        </div>

        <pagination
          v-model:total="total"
          v-model:page="queryParams.pageNum"
          v-model:limit="queryParams.pageSize"
          @pagination="getList"
        />
      </div>

      <!-- ============ 右：AI 侧栏 ============
           注意：用 v-show 而非 v-if，收起时组件仍驻留，对话记录不丢；
           会话再通过 persist-key 落到 sessionStorage，刷新页面也能恢复。 -->
      <transition name="sk-ai">
        <aside v-show="aiVisible" class="sk-ai-side">
          <AiChatFloat
            ref="aiRef"
            v-model:visible="aiVisible"
            embedded
            show-close
            show-skill-picker
            title="技能 AI 助手"
            welcome="描述你想要的技能，我来生成名称、描述与步骤编排，也可以直接运行已有技能"
            :skill-ids="skillIdsForAi"
            :suggestions="aiSuggestions"
            scope="skill"
            persist-key="connect-skill-ai"
            @answered="handleAiAnswered"
          />
        </aside>
      </transition>
    </div>

    <!-- 添加/编辑技能基本信息对话框 -->
    <el-dialog :title="title" v-model="open" width="500px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入技能名称" />
        </el-form-item>
        <el-form-item label="描述" prop="describe">
          <el-input v-model="form.describe" type="textarea" placeholder="请输入技能描述" />
        </el-form-item>
        <el-form-item label="分类" prop="category">
          <el-select v-model="form.category" placeholder="不选则归入「待完善」" clearable style="width: 100%">
            <el-option v-for="c in categoryList" :key="c.value" :label="c.label" :value="c.value" />
          </el-select>
          <div class="sk-form-tip">
            分类说明「这个技能是干什么的 / 用在哪个系统」（如金蝶）。取值 = 字典管理中<strong>「技能类型」大类</strong>
            （字典类型 <code>connect_skill</code>）下的子项；留空或选了已不存在的分类，都会归入「待完善」
          </div>
          <!-- 字典大类下一条业务分类都没有时，下拉里只剩兜底的「待完善」，
               看起来就像"没有选项" —— 这里直接给出原因和入口 -->
          <div v-if="!hasBusinessCategory" class="sk-form-tip sk-form-tip-warn">
            字典「技能类型」下还没有业务分类，下拉里只有兜底的「待完善」。
            <el-link type="primary" :underline="false" @click="goDictManage">去字典管理新增</el-link>
            （找到字典类型 <code>connect_skill</code>，在它下面「新增数据」：「字典标签」填中文如金蝶，「字典键值」填英文如 kingdee）
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="cancel">{{ $t('btn.cancel') }}</el-button>
        <el-button type="primary" @click="submitForm">{{ editId ? '保存' : $t('btn.submit') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="Skill">
import { listSkill, querySkill, addSkill, updateSkill, delSkill, setSkillOnline, getSkillCategories } from '@csharp/api/connect/skills'
import { syncSkillDoc } from './skillDoc'
import { menuPath } from '@csharp/utils/menuRoute'
import { Search } from '@element-plus/icons-vue'
import AiChatFloat from '@csharp/views/components/AiChat/AiChatFloat.vue'
import { avatarBg, avatarText, formatDate, countJsonArray } from '../components/cardHelper'
import SendToBundleButton from '../components/SendToBundleButton.vue'

const { proxy } = getCurrentInstance()
const router = useRouter()

const loading = ref(false)
const skillList = ref([])
const total = ref(0)
// 弹窗
const open = ref(false)
const title = ref('')
// 编辑态：非空表示在改这个技能的基本信息（名称 / 描述 / 分类），为空表示新增
const editId = ref(null)

/**
 * 兜底分类：与后端 ConnectSkillService.PendingCategory 保持一致（「待完善」）。
 * ⚠️ 它必须等于字典 sys_dict_data 里（DictType='connect_skill' 且 DictLabel='待完善'）的 DictValue ——
 * 在字典管理里改了这个键值，这里和后端常量要一起改。
 */
const PENDING_CATEGORY = 'try'

// Keyword：关键词检索，后端 ConnectSkillQueryInfo.Keyword 同时匹配 名称/描述/分类。
// ⚠️ 分类按**字典标签**匹配（后端查字典把「标签含关键词」的分类 key 一并纳入），
// 所以输入「金蝶」能搜出分类为金蝶的全部技能 —— 即使库里 category 存的是 kingdee。
const queryParams = ref({ pageNum: 1, pageSize: 20, Keyword: '', Category: '', IsOnline: undefined })
// 分类默认落「待完善」：不选也会归入它（后端同样会兜底，这里让界面所见即所得）
const form = ref({ name: '', describe: '', category: PENDING_CATEGORY })
const rules = {
  name: [{ required: true, message: '技能名称不能为空', trigger: 'blur' }]
}

// ============ 技能分类（取值 = 字典管理「技能类型」大类 connect_skill 下的子项） ============
const categoryList = ref([])
const categoryFilter = ref('')

const categoryLabelMap = computed(() => {
  const map = {}
  categoryList.value.forEach((c) => {
    if (c && c.value) map[c.value] = c.label || c.value
  })
  map[PENDING_CATEGORY] = map[PENDING_CATEGORY] || '待完善'
  return map
})

/** 卡片上的分类标签：字典里查不到（含空值、已删除的分类）统一显示「待完善」 */
function categoryLabel(item) {
  const raw = item && item.category ? String(item.category).trim() : ''
  return (raw && categoryLabelMap.value[raw]) || '待完善'
}

/**
 * 字典大类下是否存在「业务分类」（即除兜底「待完善」之外的子项）。
 * 为 false 时下拉里只剩「待完善」，用户会误以为选择器没给选项 —— 此时界面上给提示和入口。
 * ⚠️ 判据用后端返回的 isDefault（queryCategories 已把兜底那条标出来），
 *    不要拿本地常量 PENDING_CATEGORY 去比 —— 否则字典里一改兜底键值，这里就会误报。
 */
const hasBusinessCategory = computed(() =>
  categoryList.value.some((c) => c && c.value && !c.isDefault)
)

/** 跳到字典管理新增分类（按路由末段反查真实路径，菜单挪位置也不会 404） */
function goDictManage() {
  router.push({ path: menuPath('dict') })
}

async function loadCategories() {
  try {
    const res = await getSkillCategories()
    categoryList.value = res.data || []
  } catch (e) {
    // 拦截器已提示；分类下拉为空时不影响技能列表使用
  }
}

function handleCategoryFilter(value) {
  categoryFilter.value = value || ''
  queryParams.value.Category = categoryFilter.value
  handleQuery()
}

// ============ 状态筛选 ============
// 走**后端**（ConnectSkillQueryInfo.IsOnline），分页前先筛，跨页准确。
const statusFilter = ref('all')
const statusFilters = [
  { label: '全部', value: 'all' },
  { label: '已上线', value: 'online' },
  { label: '未上线', value: 'offline' }
]

function handleStatusFilter(value) {
  statusFilter.value = value || 'all'
  queryParams.value.IsOnline = value === 'online' ? 1 : value === 'offline' ? 0 : undefined
  handleQuery()
}

// 服务端已按状态筛过，这里只是模板/全选逻辑的数据源别名
const filteredList = computed(() => skillList.value || [])

// ============ 卡片展示辅助 ============
// avatarBg / avatarText / formatDate 已抽到 ../components/cardHelper（与连接器/连接流/定时任务页共用）

/** 解析步骤编排 JSON 得到步骤数 */
function stepCount(item) {
  return countJsonArray(item && item.steps)
}

// ============ AI 生成技能（右侧内联侧栏） ============
// 侧栏展开状态也落到 sessionStorage：刷新后自动恢复到收起前的样子
const AI_PANEL_KEY = 'connect-skill-ai-panel'
const aiVisible = ref(sessionStorage.getItem(AI_PANEL_KEY) === '1')

watch(aiVisible, val => {
  try {
    if (val) sessionStorage.setItem(AI_PANEL_KEY, '1')
    else sessionStorage.removeItem(AI_PANEL_KEY)
  } catch (e) { /* ignore */ }
})

const aiSuggestions = [
  '帮我做一个查询订单的技能',
  '查一下某张表的某些数据，给我 SQL 并做成技能',
  '列表里的技能分别是做什么的？',
  '帮我运行一个技能'
]

// 卡片选中态：点击卡片「停留选择」高亮，再点一次取消
const selectedId = ref(null)

// ============ 批量管理（仅用于发送到打包中心，不做批量删除） ============
// 技能页原本是「点卡片 = 选中送给右侧 AI」，因此批量模式是一个显式的开关：
// 开关关闭时点卡片行为完全不变；开关打开时点卡片改为勾选。
const batchMode = ref(false)
const selectedIds = ref([])

const allChecked = computed(() =>
  filteredList.value.length > 0 && filteredList.value.every(r => selectedIds.value.includes(r.id))
)
const someChecked = computed(() => selectedIds.value.length > 0 && !allChecked.value)

// 发送到打包中心用：把选中的 id 还原成完整对象（暂存区要展示名称与分类）
const selectedRows = computed(() =>
  (filteredList.value || [])
    .filter(r => selectedIds.value.includes(r.id))
    .map(r => ({ id: r.id, name: r.name, subType: categoryLabel(r) }))
)

function toggleBatchMode() {
  batchMode.value = !batchMode.value
  if (!batchMode.value) selectedIds.value = []
}

function isBatchSelected(item) {
  return !!item && selectedIds.value.includes(item.id)
}

function toggleBatchSelect(item) {
  if (!item || item.id == null) return
  const i = selectedIds.value.indexOf(item.id)
  if (i >= 0) selectedIds.value.splice(i, 1)
  else selectedIds.value.push(item.id)
}

function toggleAll(checked) {
  selectedIds.value = checked ? filteredList.value.map(r => r.id) : []
}

function clearSelection() {
  selectedIds.value = []
}

/** 卡片点击：批量模式下 = 勾选，否则维持原有的「选中送 AI」行为 */
function onCardClick(item) {
  if (batchMode.value) toggleBatchSelect(item)
  else handleSelectCard(item)
}

// 只把「当前正在使用的那一个技能」交给 AI —— 后端据此把上线技能工具（skill_{id}）收窄到它。
// selectedId 由「点卡片」与「点 ▶ 运行」共同设置，因此它天然就是"实时在用的那个技能"。
// 没选中时传**空数组** = 一个技能工具都不注册（AI 仍可用 query_skills / get_skill_doc 发现并执行技能）。
// ⚠️ 必须传空数组而不是 undefined —— undefined 会被请求体过滤器丢掉，后端会按「不限制」注册全部技能。
const skillIdsForAi = computed(() => (selectedId.value != null ? [selectedId.value] : []))

const aiRef = ref(null)

/** AI 每完成一轮回答就刷新列表 —— AI 生成/修改/删除技能后无需手动刷新 */
function handleAiAnswered() {
  getList()
}

function handleSelectCard(item) {
  if (!item || !item.id) return
  selectedId.value = selectedId.value === item.id ? null : item.id
}

/**
 * 运行技能：打开右侧 AI 小窗，并自动发起一轮「按文档执行该技能」的提问，结果直接显示在小窗里。
 * 侧栏是常驻挂载（v-show），所以 nextTick 后 ref 一定可用。
 */
function handleRun(item) {
  if (!item || !item.id) return
  selectedId.value = item.id
  aiVisible.value = true
  nextTick(() => {
    const ok = aiRef.value && aiRef.value.ask(
      `请运行技能「${item.name}」（ID=${item.id}）。` +
      '先用 get_skill_doc 读取该技能的 AI 文档，再严格按文档中的步骤清单逐步执行；' +
      '每一步的结果都要如实汇报，失败要说清是哪一步失败、错误信息是什么，不要编造执行结果。'
    )
    if (!ok) proxy.$modal.msgWarning('AI 正在处理上一条消息，请稍候再试')
  })
}

function getList() {
  loading.value = true
  listSkill(queryParams.value).then(res => {
    skillList.value = res.data.result || []
    total.value = res.data.totalNum || 0
  }).finally(() => { loading.value = false })
}

function handleQuery() {
  queryParams.value.pageNum = 1
  getList()
}

function resetQuery() {
  queryParams.value.Keyword = ''
  queryParams.value.Category = ''
  queryParams.value.IsOnline = undefined
  categoryFilter.value = ''
  statusFilter.value = 'all'
  handleQuery()
}

function reset() {
  editId.value = null
  form.value = { name: '', describe: '', category: PENDING_CATEGORY }
  proxy.resetForm('formRef')
}

function handleAdd() {
  reset()
  open.value = true
  title.value = '新增技能'
}

/**
 * 编辑基本信息：只改名称 / 描述 / 分类，**不动 steps 与 ai_doc**。
 * 直接复用列表行数据（列表接口已返回 category），避免为了回填再打一次详情接口。
 * 后端 edit 走的是「按传入字段更新」，所以这里带 id 提交即可。
 */
function handleEdit(row) {
  if (!row || !row.id) return
  reset()
  editId.value = row.id
  form.value = {
    id: row.id,
    name: row.name || '',
    describe: row.describe || '',
    category: row.category || PENDING_CATEGORY
  }
  open.value = true
  title.value = '编辑技能'
}

/** 提交：editId 非空 = 改基本信息；为空 = 新增（新增后提示去编排步骤） */
function submitForm() {
  proxy.$refs['formRef'].validate(valid => {
    if (!valid) return
    const isEdit = editId.value != null
    // 分类显式兜底成 PENDING_CATEGORY：清空下拉时若发空串，后端 update 会走「取回原值」分支，
    // 反而改不掉分类；这里发具体值才能真的落到「待完善」。
    const payload = {
      ...form.value,
      category: form.value.category || PENDING_CATEGORY,
      ...(isEdit ? { id: editId.value } : {})
    }
    const req = isEdit ? updateSkill(payload) : addSkill(payload)
    // 名称/描述会写进 AI 文档正文，保存后要刷新文档；reset() 会清空表单，先留一份快照
    const savedBasic = { name: payload.name, describe: payload.describe }
    const savedId = isEdit ? editId.value : 0
    req.then(res => {
      if (res.code === 200) {
        proxy.$modal.msgSuccess(isEdit ? '保存成功' : '新增成功，请编排步骤')
        open.value = false
        reset()
        getList()
        // 改基本信息也要同步 AI 文档，否则文档里的技能名/描述仍是旧的
        if (isEdit) refreshAiDoc(savedId, savedBasic)
      } else {
        proxy.$modal.msgError(res.msg)
      }
    })
  })
}

/**
 * 基本信息保存后刷新 AI 文档（connect_skill.ai_doc）。
 *
 * 文档正文由「名称 / 描述 / 步骤」推导，本弹窗只改了前两项，步骤要回详情接口取。
 * 静默失败：文档同步是附带动作，不该把已经成功的保存报成失败。
 * 生成逻辑与编排页共用 ./skillDoc.js，保证两个入口产出的文档一致。
 */
function refreshAiDoc(id, basic) {
  if (!id) return
  querySkill(id).then(detail => {
    const info = (detail && detail.data) || {}
    let steps = []
    try {
      steps = info.steps ? JSON.parse(info.steps) : []
    } catch (e) {
      steps = []
    }
    // 没有步骤就没有文档可生成（技能还没编排），此时不要覆盖后端已有内容
    if (!steps.length) return null
    return syncSkillDoc(id, { name: basic.name, describe: basic.describe, steps })
  }).then(result => {
    if (result && result.ok === false) {
      proxy.$modal.msgWarning('AI 文档同步失败，可在「编排步骤」页点「AI文档」重试')
    }
  }).catch(() => {
    proxy.$modal.msgWarning('AI 文档同步失败，可在「编排步骤」页点「AI文档」重试')
  })
}

function cancel() {
  open.value = false
  reset()
}

/** 进入编排页（按路由末段反查真实路径，菜单挪到任何区块下都能命中） */
function handleConfig(row) {
  const target = row && row.id ? row : (skillList.value[0] || {})
  if (!target.id) {
    proxy.$modal.msgWarning('请先保存技能')
    return
  }
  router.push({ path: menuPath('skillConfig'), query: { id: target.id, name: target.name } })
}

/** 上线/下线 */
function handleOnline(row) {
  const text = row.isOnline === 1 ? '下线' : '上线'
  proxy.$modal.confirm(`确认要${text}技能「${row.name}」吗？`).then(() => {
    return setSkillOnline({ id: row.id, isOnline: row.isOnline === 1 ? 0 : 1 })
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess(`${text}成功`)
      getList()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

/** 删除 */
function handleDelete(row) {
  const deleteIds = row && row.id ? [row.id] : []
  if (!deleteIds.length) {
    proxy.$modal.msgWarning('请选择要删除的技能')
    return
  }
  const label = row && row.name ? `技能「${row.name}」` : '该技能'
  proxy.$modal.confirm(`是否确认删除${label}？`).then(() => {
    return delSkill(deleteIds.map(id => ({ id })))
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('删除成功')
      getList()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

getList()
// 分类下拉与分类筛选的数据源（一次拉取，之后本地复用）
loadCategories()
</script>

<style lang="scss" scoped>
/* 卡片列表通用样式（头部 / 筛选行 / 网格 / 卡片）—— 与连接器、连接流、定时任务页共用同一份，
   ⚠️ 必须 @use，不能 @import；样式块也必须带 lang="scss"。
   本页只保留「左右分栏 + AI 侧栏」和分类说明文字这些技能页独有的样式。 */
@use '../components/cardList' as *;

.skill-page {
  padding-bottom: 0;
}

/* ============ 左右分栏 ============
   左侧主体在自己的滚动容器里滚动，右侧 AI 侧栏始终整屏可见，
   两者互不遮挡 —— 打开 AI 时左侧技能页依然完整、可交互。 */
.sk-layout {
  display: flex;
  align-items: stretch;
  gap: 16px;
  height: calc(100vh - 120px);
  min-height: 520px;
}

.sk-main {
  flex: 1 1 auto;
  min-width: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding-right: 6px;
  box-sizing: border-box;
}

.sk-main::-webkit-scrollbar {
  width: 7px;
}

.sk-main::-webkit-scrollbar-thumb {
  background: #d8d8d8;
  border-radius: 4px;
}

/* 右侧 AI 侧栏 */
.sk-ai-side {
  flex: 0 0 620px;
  width: 620px;
  min-width: 0;
  display: flex;
  flex-direction: column;
  overflow: hidden;
  background: #f7f7f8;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, .04);
}

/* 展开 / 收起过渡 */
.sk-ai-enter-active,
.sk-ai-leave-active {
  transition: opacity .2s ease, transform .2s ease;
}

.sk-ai-enter-from,
.sk-ai-leave-to {
  opacity: 0;
  transform: translateX(20px);
}

@media (max-width: 1440px) {
  .sk-ai-side {
    flex-basis: 500px;
    width: 500px;
  }
}

/* 表单里的说明文字（分类来源） */
.sk-form-tip {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.5;
  color: var(--el-text-color-secondary);
}
.sk-form-tip code {
  padding: 0 3px;
  border-radius: 3px;
  background: var(--el-fill-color-light);
  font-size: 12px;
}
/* 没有业务分类时的提醒（比普通说明更醒目一点） */
.sk-form-tip-warn {
  margin-top: 6px;
  padding: 6px 9px;
  border-radius: 6px;
  background: var(--el-color-warning-light-9);
  border: 1px solid var(--el-color-warning-light-5);
  color: var(--el-color-warning-dark-2);
}
.sk-form-tip-warn code {
  background: var(--el-color-warning-light-8);
}
</style>
