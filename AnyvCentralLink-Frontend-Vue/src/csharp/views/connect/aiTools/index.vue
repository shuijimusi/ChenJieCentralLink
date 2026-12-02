<template>
  <div class="app-container ai-tools-page">
    <!-- 后端接口未就绪时的预览提示（真实数据一通就自动消失） -->
    <el-alert
      v-if="groupFallback"
      class="at-alert"
      type="warning"
      :closable="false"
      show-icon
      title="页面预览模式"
      description="后端 /ai/toolgroup/* 接口尚未实现，左侧分组与勾选状态均为示例数据，保存/删除已禁用。工具目录同样退回内置快照。接口就绪后本提示会自动消失。"
    />

    <div class="at-layout">
      <!-- ============ 左：分组列表 ============ -->
      <aside class="at-side">
        <div class="at-side-head">
          <div class="at-side-head-text">
            <h2 class="at-side-title">工具分组</h2>
            <p class="at-side-sub">决定 AI 在每个页面能看到哪些工具</p>
          </div>
          <el-button type="primary" size="small" icon="plus" @click="handleCreate">新建</el-button>
        </div>

        <el-input
          v-model="groupKeyword"
          class="at-side-search"
          size="small"
          placeholder="搜索分组名称 / 标识"
          clearable
        >
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>

        <div v-loading="groupLoading" class="at-group-list">
          <div
            v-for="g in filteredGroups"
            :key="g.id"
            class="at-group-item"
            :class="{ 'at-group-item-active': form.id === g.id }"
            @click="handleSelect(g)"
          >
            <div class="at-group-item-top">
              <span class="at-group-name" :title="g.name">{{ g.name }}</span>
              <span v-if="g.isBuiltIn" class="at-badge at-badge-builtin">内置</span>
              <span v-else-if="g.isEnable !== 1" class="at-badge at-badge-off">停用</span>
            </div>
            <div class="at-group-item-bottom">
              <code class="at-group-code">{{ g.code }}</code>
              <span class="at-group-count">{{ g.toolCount ?? 0 }} 个工具</span>
            </div>
          </div>

          <el-empty
            v-if="!groupLoading && !filteredGroups.length"
            :image-size="60"
            description="暂无分组"
          />
        </div>
      </aside>

      <!-- ============ 右：分组详情 ============ -->
      <section class="at-main">
        <el-empty v-if="!form.id" :image-size="120" description="从左侧选一个分组，或点「新建」创建" />

        <template v-else>
          <!-- 头部 -->
          <div class="at-main-head">
            <div class="at-main-head-text">
              <h2 class="at-main-title">
                {{ form.name || '未命名分组' }}
                <span v-if="dirty" class="at-badge at-badge-dirty">未保存</span>
              </h2>
              <p class="at-main-sub">
                <code class="at-group-code">{{ form.code }}</code>
                <span v-if="form.isBuiltIn" class="at-hint-inline">
                  · 内置场景，工具清单由代码里的 BuildScopeRules 提示词配套约束，改动后需同步
                </span>
              </p>
            </div>
            <div class="at-main-actions">
              <el-button :disabled="!dirty" @click="handleRevert">还原</el-button>
              <el-button type="primary" :disabled="!dirty" :loading="saving" @click="handleSave">保存</el-button>
              <el-tooltip :disabled="!form.isBuiltIn" content="内置场景分组不允许删除" placement="top">
                <el-button type="danger" plain :disabled="form.isBuiltIn" @click="handleDelete">删除</el-button>
              </el-tooltip>
            </div>
          </div>

          <!-- 基本信息 -->
          <div class="at-card">
            <el-form :model="form" label-width="76px" class="at-form">
              <el-row :gutter="16">
                <el-col :span="10">
                  <el-form-item label="分组名称">
                    <el-input v-model="form.name" maxlength="50" placeholder="例如：技能管理" />
                  </el-form-item>
                </el-col>
                <el-col :span="8">
                  <el-form-item label="分组标识">
                    <el-tooltip content="标识就是页面调用 AI 接口时传的 scope 值，创建后不可修改；要换请新建分组" placement="top">
                      <el-input v-model="form.code" disabled placeholder="例如：skill" />
                    </el-tooltip>
                  </el-form-item>
                </el-col>
                <el-col :span="6">
                  <el-form-item label="启用">
                    <el-switch
                      :model-value="form.isEnable === 1"
                      @change="handleToggleEnable"
                    />
                  </el-form-item>
                </el-col>
              </el-row>
              <el-form-item label="描述">
                <el-input
                  v-model="form.describe"
                  type="textarea"
                  :rows="2"
                  maxlength="200"
                  show-word-limit
                  placeholder="这个分组给谁用、放行哪些能力，写清楚便于后来人维护"
                />
              </el-form-item>
            </el-form>
          </div>

          <!-- AI 视角预览 -->
          <div class="at-preview" :class="previewLevelClass">
            <div class="at-preview-left">
              <el-icon class="at-preview-icon"><View /></el-icon>
              <div>
                <div class="at-preview-title">
                  AI 视角：这个分组会让模型看到
                  <strong>{{ selectedCount }}</strong> 个工具
                </div>
                <div class="at-preview-sub">
                  <template v-if="selectedCount === 0">
                    没选任何工具 —— 该页面调 AI 时模型将无工具可用（无法查询、无法执行）
                  </template>
                  <template v-else>
                    工具说明合计约 {{ catalogChars.toLocaleString() }} 字，约占上下文 {{ estimateTokens }} tokens
                    <span v-if="dangerCount" class="at-preview-danger">
                      · 含 {{ dangerCount }} 个删除类工具
                    </span>
                  </template>
                </div>
              </div>
            </div>
            <div class="at-preview-right">
              <span v-if="catalogFallback" class="at-badge at-badge-snapshot">
                内置快照（未取到后端目录）
              </span>
              <el-button text size="small" @click="previewVisible = !previewVisible">
                {{ previewVisible ? '收起清单' : '查看模型看到的清单' }}
              </el-button>
            </div>
          </div>

          <!-- 模型视角清单（展开） -->
          <div v-show="previewVisible" class="at-card at-model-view">
            <div class="at-model-view-head">
              以下内容就是模型实际收到的工具说明（name + description），也是它决定「调不调、调哪个」的全部依据
            </div>
            <div v-if="!selectedCount" class="at-model-view-empty">（无）</div>
            <div v-for="t in selectedTools" :key="t.name" class="at-model-view-row">
              <code class="at-tool-name">{{ t.name }}</code>
              <span class="at-model-view-desc">{{ t.description }}</span>
            </div>
          </div>

          <!-- 工具清单 -->
          <div class="at-card at-tools">
            <div class="at-tools-head">
              <div class="at-tools-head-left">
                <h3 class="at-tools-title">工具清单</h3>
                <span class="at-tools-counter">
                  已选 <strong>{{ selectedCount }}</strong> / {{ catalog.length }}
                </span>
              </div>
              <div class="at-tools-head-right">
                <el-input
                  v-model="toolKeyword"
                  class="at-tool-search"
                  size="small"
                  placeholder="搜索工具名或说明"
                  clearable
                >
                  <template #prefix><el-icon><Search /></el-icon></template>
                </el-input>
                <el-button size="small" @click="handleSelectAllVisible">全选当前结果</el-button>
                <el-button size="small" @click="handleClearAll">清空</el-button>
              </div>
            </div>

            <!-- 未被任何分组引用的工具：新增后端工具后最容易漏的一步，主动提示 -->
            <div v-if="orphanTools.length" class="at-orphan">
              <el-icon class="at-orphan-icon"><WarningFilled /></el-icon>
              <div class="at-orphan-body">
                <div class="at-orphan-title">
                  有 {{ orphanTools.length }} 个工具还没被任何分组引用
                </div>
                <div class="at-orphan-desc">
                  它们在「没传 scope 且未启用两级加载」的场景下才可能被模型看到；
                  否则就算后端注册了，模型也拿不到。
                  <span class="at-orphan-names">{{ orphanNames.join('、') }}</span>
                </div>
              </div>
              <el-button text size="small" @click="orphanOnly ? (orphanOnly = false) : filterOrphans()">
                {{ orphanOnly ? '退出筛选' : '只看这些' }}
              </el-button>
            </div>

            <!-- 工具族筛选 -->
            <div class="at-families">
              <button
                class="at-chip"
                :class="{ 'at-chip-active': familyFilter === 'all' }"
                @click="familyFilter = 'all'"
              >
                全部 {{ catalog.length }}
              </button>
              <button
                v-for="f in familyStats"
                :key="f.key"
                class="at-chip"
                :class="{ 'at-chip-active': familyFilter === f.key }"
                @click="familyFilter = f.key"
              >
                <i class="at-chip-dot" :style="{ background: f.color }" />
                {{ f.label }} {{ f.total }}
              </button>
            </div>

            <!-- 分组勾选 -->
            <div class="at-tool-groups">
              <div v-for="grp in visibleFamilies" :key="grp.key" class="at-tool-group">
                <div class="at-tool-group-head">
                  <i class="at-chip-dot" :style="{ background: grp.color }" />
                  <span class="at-tool-group-label">{{ grp.label }}</span>
                  <span class="at-tool-group-count">{{ grp.selectedCount }}/{{ grp.tools.length }}</span>
                  <el-button
                    text
                    size="small"
                    class="at-tool-group-all"
                    @click="toggleFamily(grp)"
                  >
                    {{ grp.allSelected ? '取消本族' : '全选本族' }}
                  </el-button>
                </div>

                <div class="at-tool-list">
                  <label
                    v-for="t in grp.tools"
                    :key="t.name"
                    class="at-tool-item"
                    :class="{ 'at-tool-item-on': selectedSet.has(t.name) }"
                  >
                    <el-checkbox
                      :model-value="selectedSet.has(t.name)"
                      @change="v => toggleTool(t.name, v)"
                    />
                    <div class="at-tool-body">
                      <div class="at-tool-line">
                        <code class="at-tool-name">{{ t.name }}</code>
                        <span class="at-level" :class="'at-level-' + t.level">{{ LEVEL_TEXT[t.level] }}</span>
                      </div>
                      <div class="at-tool-desc" :title="t.description">{{ t.description }}</div>
                    </div>
                  </label>
                </div>
              </div>

              <el-empty
                v-if="!visibleFamilies.length"
                :image-size="60"
                description="没有匹配的工具"
              />
            </div>
          </div>
        </template>
      </section>
    </div>

    <!-- 新建分组 -->
    <el-dialog title="新建工具分组" v-model="createOpen" width="520px" append-to-body>
      <el-form ref="createFormRef" :model="createForm" :rules="createRules" label-width="76px">
        <el-form-item label="分组标识" prop="code">
          <el-input v-model="createForm.code" placeholder="英文标识，例如：report / kb / stream" />
          <div class="at-form-tip">
            标识 = 页面传 scope 时用的键。建议用小写英文或下划线，创建后不可修改。
          </div>
        </el-form-item>
        <el-form-item label="分组名称" prop="name">
          <el-input v-model="createForm.name" placeholder="例如：报表助手" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="createForm.describe" type="textarea" :rows="2" placeholder="可选" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="createOpen = false">{{ $t('btn.cancel') }}</el-button>
        <el-button type="primary" :loading="creating" @click="submitCreate">{{ $t('btn.submit') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="AiTools">
import { listToolGroup, queryToolGroup, saveToolGroup, delToolGroup, setToolGroupStatus, listAllTools } from '@csharp/api/ai/toolGroup'
import { FAMILIES, TOOL_CATALOG_SNAPSHOT, DYNAMIC_SKILL_TOOL_PREFIX } from './toolCatalog'
import { Search, View, WarningFilled } from '@element-plus/icons-vue'

const { proxy } = getCurrentInstance()

const LEVEL_TEXT = { read: '只读', write: '写入', danger: '删除' }

// ============ 分组列表 ============
const groupLoading = ref(false)
const groups = ref([])
const groupKeyword = ref('')
/** true = 后端分组接口还没就绪，当前展示的是示例数据（只读预览，不能保存） */
const groupFallback = ref(false)

/**
 * 预览用示例数据。
 * 仅在 /ai/toolgroup/list 调不通时启用，让页面在后端就绪前也能看到完整效果；
 * 后端接口一通就自动切回真实数据，届时本段可以整个删掉。
 * 其中 skill 组的工具清单与 PlatformToolsService.ScopeToolNames["skill"] 完全一致，
 * 是为了让人一眼看出「分组 = 现在的代码白名单」。
 */
const DEMO_GROUPS = [
  {
    id: -1,
    code: 'skill',
    name: '技能管理',
    describe: '技能管理页：按需求生成技能、运行已有技能',
    isEnable: 1,
    isBuiltIn: true,
    toolCount: 22
  },
  {
    id: -2,
    code: 'stream',
    name: '连接流编排',
    describe: '连接流页：查询画布、编排节点、上线运行',
    isEnable: 1,
    isBuiltIn: false,
    toolCount: 8
  },
  {
    id: -3,
    code: 'report',
    name: '报表助手',
    describe: '只读查询类工具，不允许任何写入',
    isEnable: 0,
    isBuiltIn: false,
    toolCount: 5
  }
]

const DEMO_DETAILS = {
  '-1': [
    'query_skills', 'get_skill_detail', 'create_skill', 'update_skill',
    'delete_skill', 'set_skill_online', 'get_skill_doc',
    'get_current_time', 'query_global_param',
    'query_connect_bridge_list', 'connect_bridgeapiconfig_list',
    'query_connect_stream_list', 'connect_stream_chart_get',
    'connect_bridgeapiconfig_call', 'connect_stream_run',
    'query_sql_connection_list', 'db_list_tables', 'db_get_table_schema', 'db_validate_sql',
    'connect_bridge_add', 'connect_bridgesqlconfig_save', 'query_bridge_sql_config'
  ],
  '-2': [
    'query_connect_stream_list', 'connect_stream_chart_get', 'connect_stream_chart_save',
    'connect_stream_add', 'connect_stream_edit', 'connect_stream_set_online',
    'connect_stream_run', 'connect_stream_delete'
  ],
  '-3': [
    'query_sql_connection_list', 'db_list_tables', 'db_get_table_schema',
    'db_validate_sql', 'query_global_param'
  ]
}

/**
 * 不在左侧分组列表里展示的分组标识：技能(skill) / 知识库(kb)。
 *
 * 这两个是平台内部能力分组，不对外暴露。
 * ⚠️ 只是**不展示**，分组本身照旧生效 —— 页面调 AI 时传的 scope 仍按 code 命中它们，
 *    所以不要在这里做删除/停用，那会让对应页面的 AI 直接失去能力范围。
 */
const HIDDEN_GROUP_CODES = new Set(['skill', 'kb'])

/** 页面上可见的分组（后端数据 + 预览数据都过这一层） */
const visibleGroups = computed(() =>
  (groups.value || []).filter(g => !HIDDEN_GROUP_CODES.has(String(g.code || '').toLowerCase()))
)

const filteredGroups = computed(() => {
  const kw = groupKeyword.value.trim().toLowerCase()
  const rows = visibleGroups.value
  if (!kw) return rows
  return rows.filter(
    g => String(g.name || '').toLowerCase().includes(kw) || String(g.code || '').toLowerCase().includes(kw)
  )
})

// ============ 工具目录 ============
// catalog 优先用后端返回；后端接口未就绪时退回内置快照，仅用于预览
const catalog = ref([])
const catalogFallback = ref(false)

/**
 * 不在「功能总览」里展示的工具族：知识库(kb) / 技能(skill)。
 *
 * 这两族是平台内部能力，不对外暴露 —— 页面上看不到它们的工具、族筛选项和统计数字。
 * ⚠️ 只做**展示层**过滤：后端注册、工具分组里已保存的勾选、运行时 AI 的实际能力都不受影响。
 *    （已勾进分组的名字仍留在 toolNames 里原样提交，见 selectedSet 的注释）
 */
const HIDDEN_FAMILIES = new Set(['kb', 'skill'])

/** 过滤掉不展示的工具族；family 大小写不敏感，缺失按 other 保留 */
function onlyVisibleTools(rows) {
  return (rows || []).filter(t => !HIDDEN_FAMILIES.has(String(t?.family || '').toLowerCase()))
}

const familyMap = computed(() => {
  const m = {}
  FAMILIES.forEach(f => { m[f.key] = f })
  return m
})

function familyMeta(key) {
  return familyMap.value[key] || { key, label: key || '其他', color: '#94a3b8' }
}

/**
 * 目录里**实际出现**的族，以数据为准而不是以 FAMILIES 为准。
 * 为什么要这样：FAMILIES 只是配色表，若按它过滤（FAMILIES.filter(f => buckets[f.key])），
 * 后端一旦新增了一个族（比如 kb / sql），整族工具会在页面上**凭空消失**，而且没有任何报错。
 * 这里改成「先收集数据里的族、再按 FAMILIES 的顺序排、没配色的用灰色兜底」。
 */
const observedFamilies = computed(() => {
  const map = new Map()
  catalog.value.forEach(t => {
    const key = t.family || 'other'
    if (map.has(key)) return
    const meta = familyMap.value[key]
    map.set(key, {
      key,
      label: meta?.label || t.familyLabel || key,
      color: meta?.color || '#94a3b8'
    })
  })
  const order = new Map(FAMILIES.map((f, i) => [f.key, i]))
  return [...map.values()].sort((a, b) => (order.get(a.key) ?? 999) - (order.get(b.key) ?? 999))
})

const familyStats = computed(() => {
  const count = {}
  catalog.value.forEach(t => { count[t.family] = (count[t.family] || 0) + 1 })
  return observedFamilies.value.filter(f => count[f.key]).map(f => ({ ...f, total: count[f.key] }))
})

// ============ 未被任何分组引用的工具 ============
// 新增一个后端工具要做两件事：① 在 PlatformToolsService 注册；② 勾进某个分组。
// 只做 ① 时工具对模型永远不可见（除非页面 scope 为空且未启用两级加载），而且没有任何报错 ——
// 属于最典型的"静默失效"，所以这里主动把它标出来。
//
// 注意：动态注册的上线技能工具（skill_{id}）不在任何分组的勾选名单里是**正常的**
// （运行时生成，没法预先勾选），它们按领域跟随 skill 分组放行，所以要排除掉，否则会一直误报。
const orphanTools = computed(() => {
  if (groupFallback.value) return []   // 预览模式下分组数据是假的，算出来没意义
  const used = new Set()
  ;(groups.value || []).forEach(g => (g.toolNames || []).forEach(n => used.add(n)))
  return catalog.value
    .filter(t => !used.has(t.name))
    .filter(t => !String(t.name).startsWith(DYNAMIC_SKILL_TOOL_PREFIX))
})

const orphanNames = computed(() => orphanTools.value.map(t => t.name))

// ============ 当前编辑的分组 ============
const emptyForm = () => ({
  id: null,
  code: '',
  name: '',
  describe: '',
  isEnable: 1,
  isBuiltIn: false,
  toolNames: []
})

const form = ref(emptyForm())
const saving = ref(false)
/** 打开分组时的原始快照，用于判断是否有未保存改动 + 还原 */
const snapshot = ref(null)

/**
 * 当前可见目录里的工具名集合。
 * 用来把「已保存但页面不展示」的工具（技能/知识库族）从勾选状态与计数里排除掉 ——
 * 它们仍留在 form.toolNames 里原样提交（运行期能力不变），只是在页面上看不见、也不该被计入。
 */
const catalogNames = computed(() => new Set(catalog.value.map(t => t.name)))

const selectedSet = computed(() => new Set((form.value.toolNames || []).filter(n => catalogNames.value.has(n))))
const selectedCount = computed(() => selectedSet.value.size)

const dirty = computed(() => {
  if (!snapshot.value) return false
  const a = snapshot.value
  const b = form.value
  if (a.name !== b.name) return true
  if ((a.describe || '') !== (b.describe || '')) return true
  const x = [...(a.toolNames || [])].sort().join(',')
  const y = [...(b.toolNames || [])].sort().join(',')
  return x !== y
})

// ============ 工具筛选 ============
const toolKeyword = ref('')
const familyFilter = ref('all')
const previewVisible = ref(false)
/** 只看「未被任何分组引用」的工具（临时视图；切换分组 / 手动改筛选条件时自动退出） */
const orphanOnly = ref(false)

function filterOrphans() {
  orphanOnly.value = true
  familyFilter.value = 'all'
  toolKeyword.value = ''
}

const matchedTools = computed(() => {
  const kw = toolKeyword.value.trim().toLowerCase()
  const orphans = new Set(orphanNames.value)
  return catalog.value.filter(t => {
    if (orphanOnly.value && !orphans.has(t.name)) return false
    if (familyFilter.value !== 'all' && t.family !== familyFilter.value) return false
    if (!kw) return true
    return String(t.name).toLowerCase().includes(kw) || String(t.description).toLowerCase().includes(kw)
  })
})

/** 按工具族聚合，只保留有命中的族（族的全集以 observedFamilies 为准，见上） */
const visibleFamilies = computed(() => {
  const buckets = {}
  matchedTools.value.forEach(t => {
    if (!buckets[t.family]) buckets[t.family] = []
    buckets[t.family].push(t)
  })
  return observedFamilies.value.filter(f => buckets[f.key]).map(f => {
    const tools = buckets[f.key]
    const sel = tools.filter(t => selectedSet.value.has(t.name)).length
    return {
      ...f,
      tools,
      selectedCount: sel,
      allSelected: sel === tools.length
    }
  })
})

/** 模型视角清单：按目录顺序展示已选工具 */
const selectedTools = computed(() => catalog.value.filter(t => selectedSet.value.has(t.name)))

/** 已选工具的说明字数（用于粗略估算上下文占用） */
const catalogChars = computed(() =>
  selectedTools.value.reduce((sum, t) => sum + String(t.name).length + String(t.description).length + 120, 0)
)

const estimateTokens = computed(() => Math.round(catalogChars.value * 0.7).toLocaleString())

const dangerCount = computed(() => selectedTools.value.filter(t => t.level === 'danger').length)

/** 选择过宽/过窄时给出提示色 */
const previewLevelClass = computed(() => {
  if (selectedCount.value === 0) return 'at-preview-empty'
  if (selectedCount.value > 25) return 'at-preview-warn'
  return ''
})

// ============ 数据加载 ============
function getGroups() {
  groupLoading.value = true
  listToolGroup({})
    .then(res => {
      // 只有后端用标准 ApiResult 正常应答（code=200）才算「接口已就绪」；
      // 哪怕返回的是空列表也认 —— 那是「还没建分组」，不是「接口没实现」。
      // 其余形态（HTML 兜底页、字符串、undefined）一律按未就绪处理。
      if (!res || res.code !== 200) throw new Error('unexpected response shape')

      const rows = res.data?.result ?? res.data ?? []
      groups.value = Array.isArray(rows) ? rows : []
      groupFallback.value = false
      // 默认选中「可见的」第一个分组：groups[0] 是内置的技能分组，页面上已经不展示了
      if (!form.value.id && visibleGroups.value.length) handleSelect(visibleGroups.value[0])
    })
    .catch(() => {
      // 后端 /ai/toolgroup/* 还没实现 —— 退回示例数据，让页面能先看效果
      groups.value = DEMO_GROUPS
      groupFallback.value = true
      if (!form.value.id && visibleGroups.value.length) loadGroup(visibleGroups.value[0].id)
    })
    .finally(() => { groupLoading.value = false })
}

/**
 * 拉取工具目录。
 * 后端 /ai/tool/catalog 还没实现时会走 catch，退回内置快照，
 * 页面照样能看效果 —— 但会明确标注「内置快照」，不会让人误以为在编辑真实目录。
 */
function loadCatalog() {
  listAllTools()
    .then(res => {
      if (!res || res.code !== 200) throw new Error('unexpected response shape')
      const rows = res.data?.result ?? res.data
      // 后端应答了但目录为空说明注册表出了问题（工具是代码注册的，不该为空），
      // 此时同样退回快照，至少页面不会空着
      if (!Array.isArray(rows) || !rows.length) throw new Error('empty catalog')
      catalog.value = onlyVisibleTools(rows)
      catalogFallback.value = false
    })
    .catch(() => {
      catalog.value = onlyVisibleTools(TOOL_CATALOG_SNAPSHOT)
      catalogFallback.value = true
    })
}

// ============ 交互 ============
function handleSelect(g) {
  if (!g || !g.id) return
  if (form.value.id === g.id) return
  if (dirty.value) {
    proxy.$modal.confirm('当前分组有未保存的改动，切换后将丢失。确定切换吗？').then(() => loadGroup(g.id)).catch(() => {})
    return
  }
  loadGroup(g.id)
}

function loadGroup(id) {
  // 预览模式：不走接口，直接读示例数据
  if (groupFallback.value) {
    const g = DEMO_GROUPS.find(x => x.id === id)
    if (!g) return
    const next = {
      id: g.id,
      code: g.code,
      name: g.name,
      describe: g.describe,
      isEnable: g.isEnable,
      isBuiltIn: g.isBuiltIn,
      toolNames: [...(DEMO_DETAILS[String(g.id)] || [])]
    }
    form.value = next
    snapshot.value = { name: next.name, describe: next.describe, toolNames: [...next.toolNames] }
    toolKeyword.value = ''
    familyFilter.value = 'all'
    orphanOnly.value = false
    previewVisible.value = false
    return
  }

  queryToolGroup(id).then(res => {
    const d = res.data?.result || res.data || {}
    const next = {
      id: d.id,
      code: d.code || '',
      name: d.name || '',
      describe: d.describe || '',
      isEnable: d.isEnable ?? 1,
      isBuiltIn: !!d.isBuiltIn,
      toolNames: Array.isArray(d.toolNames) ? [...d.toolNames] : parseToolNames(d.toolNames)
    }
    form.value = next
    snapshot.value = { name: next.name, describe: next.describe, toolNames: [...next.toolNames] }
    toolKeyword.value = ''
    familyFilter.value = 'all'
    orphanOnly.value = false
    previewVisible.value = false
  }).catch(() => {})
}

/** toolNames 兼容后端返回字符串（逗号/换行分隔）或数组两种形态 */
function parseToolNames(raw) {
  if (!raw) return []
  if (Array.isArray(raw)) return [...raw]
  return String(raw).split(/[\s,;]+/).map(s => s.trim()).filter(Boolean)
}

function toggleTool(name, checked) {
  const list = form.value.toolNames || []
  if (checked) {
    if (!list.includes(name)) form.value.toolNames = [...list, name]
  } else {
    form.value.toolNames = list.filter(n => n !== name)
  }
}

function toggleFamily(grp) {
  const names = grp.tools.map(t => t.name)
  if (grp.allSelected) {
    form.value.toolNames = (form.value.toolNames || []).filter(n => !names.includes(n))
  } else {
    const set = new Set(form.value.toolNames || [])
    names.forEach(n => set.add(n))
    form.value.toolNames = [...set]
  }
}

function handleSelectAllVisible() {
  const set = new Set(form.value.toolNames || [])
  matchedTools.value.forEach(t => set.add(t.name))
  form.value.toolNames = [...set]
}

function handleClearAll() {
  proxy.$modal.confirm(`确认清空当前分组已选的 ${selectedCount.value} 个工具吗？（保存后才生效）`).then(() => {
    // 只清「页面上看得见」的：不可见的族（技能/知识库）若被一并清掉，
    // 就是用户看不见却动了它们的配置，保存后会静默削弱那些页面的 AI 能力
    form.value.toolNames = (form.value.toolNames || []).filter(n => !catalogNames.value.has(n))
  }).catch(() => {})
}

function handleRevert() {
  if (!snapshot.value) return
  form.value.name = snapshot.value.name
  form.value.describe = snapshot.value.describe
  form.value.toolNames = [...snapshot.value.toolNames]
}

/** 预览模式下所有写操作都拦下来，避免发出一堆必然失败的请求 */
function blockInPreview() {
  if (!groupFallback.value) return false
  proxy.$modal.msgWarning('后端分组接口还没就绪，当前只是页面预览，暂时不能保存')
  return true
}

function handleSave() {
  if (blockInPreview()) return
  if (!form.value.name.trim()) {
    proxy.$modal.msgWarning('请填写分组名称')
    return
  }
  saving.value = true
  saveToolGroup({
    id: form.value.id,
    code: form.value.code,
    name: form.value.name.trim(),
    describe: form.value.describe,
    isEnable: form.value.isEnable,
    toolNames: form.value.toolNames
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('保存成功')
      snapshot.value = {
        name: form.value.name,
        describe: form.value.describe,
        toolNames: [...form.value.toolNames]
      }
      getGroups()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).finally(() => { saving.value = false })
}

function handleToggleEnable(val) {
  if (blockInPreview()) return
  const next = val ? 1 : 0
  if (dirty.value) {
    proxy.$modal.msgWarning('请先保存或还原当前改动，再切换启用状态')
    return
  }
  setToolGroupStatus({ id: form.value.id, isEnable: next }).then(res => {
    if (res.code === 200) {
      form.value.isEnable = next
      proxy.$modal.msgSuccess(next === 1 ? '已启用' : '已停用')
      getGroups()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  })
}

function handleDelete() {
  if (blockInPreview()) return
  const label = `分组「${form.value.name}」`
  proxy.$modal.confirm(`确认删除${label}吗？引用该标识的页面调 AI 时将失去能力范围限制（变成全部放开）。`).then(() => {
    return delToolGroup(form.value.id)
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('删除成功')
      form.value = emptyForm()
      snapshot.value = null
      getGroups()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

// ============ 新建分组 ============
const createOpen = ref(false)
const creating = ref(false)
const createForm = ref({ code: '', name: '', describe: '' })
const createRules = {
  code: [
    { required: true, message: '分组标识不能为空', trigger: 'blur' },
    {
      pattern: /^[a-zA-Z][a-zA-Z0-9_-]{0,31}$/,
      message: '只能是字母开头的英文、数字、下划线或连字符（最长 32 位）',
      trigger: 'blur'
    }
  ],
  name: [{ required: true, message: '分组名称不能为空', trigger: 'blur' }]
}

function handleCreate() {
  createForm.value = { code: '', name: '', describe: '' }
  createOpen.value = true
}

function submitCreate() {
  if (blockInPreview()) { createOpen.value = false; return }
  proxy.$refs['createFormRef'].validate(valid => {
    if (!valid) return
    const code = createForm.value.code.trim()
    if (groups.value.some(g => String(g.code).toLowerCase() === code.toLowerCase())) {
      proxy.$modal.msgError(`标识「${code}」已被占用，请换一个`)
      return
    }
    creating.value = true
    saveToolGroup({
      id: null,
      code,
      name: createForm.value.name.trim(),
      describe: createForm.value.describe,
      isEnable: 1,
      toolNames: []
    }).then(res => {
      if (res.code === 200) {
        proxy.$modal.msgSuccess('创建成功，请在右侧勾选该分组要放行的工具')
        createOpen.value = false
        const newId = res.data?.result?.id || res.data?.id
        listToolGroup({}).then(r => {
          groups.value = r.data?.result || r.data || []
          if (newId) loadGroup(newId)
        })
      } else {
        proxy.$modal.msgError(res.msg)
      }
    }).finally(() => { creating.value = false })
  })
}

getGroups()
loadCatalog()
</script>

<style scoped>
.ai-tools-page {
  padding-bottom: 0;
  display: flex;
  flex-direction: column;
  height: calc(100vh - 84px);
  min-height: 560px;
  box-sizing: border-box;
}

.at-alert {
  flex: none;
  margin-bottom: 12px;
}

/* ============ 左右分栏 ============ */
.at-layout {
  flex: 1 1 auto;
  min-height: 0;
  display: flex;
  align-items: stretch;
  gap: 16px;
}

.at-side {
  flex: 0 0 260px;
  width: 260px;
  display: flex;
  flex-direction: column;
  padding: 14px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 12px;
  box-sizing: border-box;
}

.at-side-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 8px;
  margin-bottom: 10px;
}

.at-side-title {
  margin: 0 0 2px;
  font-size: 16px;
  font-weight: 600;
  line-height: 1.4;
  color: var(--el-text-color-primary);
}

.at-side-sub {
  margin: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.at-side-search {
  margin-bottom: 10px;
}

.at-group-list {
  flex: 1;
  min-height: 120px;
  overflow-y: auto;
  margin-right: -6px;
  padding-right: 6px;
}

.at-group-list::-webkit-scrollbar {
  width: 6px;
}

.at-group-list::-webkit-scrollbar-thumb {
  background: #d8d8d8;
  border-radius: 3px;
}

.at-group-item {
  padding: 10px 12px;
  margin-bottom: 8px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  cursor: pointer;
  transition: border-color .18s, background .18s, box-shadow .18s;
}

.at-group-item:hover {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-fill-color-lighter);
}

.at-group-item-active,
.at-group-item-active:hover {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  box-shadow: 0 0 0 1px var(--el-color-primary-light-7) inset;
}

.at-group-item-top {
  display: flex;
  align-items: center;
  gap: 6px;
}

.at-group-name {
  flex: 1;
  min-width: 0;
  font-size: 14px;
  font-weight: 500;
  color: var(--el-text-color-primary);
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.at-group-item-bottom {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  margin-top: 5px;
}

.at-group-code {
  padding: 1px 6px;
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 11px;
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-radius: 4px;
}

.at-group-count {
  font-size: 11px;
  color: var(--el-text-color-placeholder);
  white-space: nowrap;
}

/* ============ 右侧主体 ============ */
.at-main {
  flex: 1 1 auto;
  min-width: 0;
  overflow-y: auto;
  overflow-x: hidden;
  padding-right: 6px;
  box-sizing: border-box;
}

.at-main::-webkit-scrollbar {
  width: 7px;
}

.at-main::-webkit-scrollbar-thumb {
  background: #d8d8d8;
  border-radius: 4px;
}

.at-main-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.at-main-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 4px;
  font-size: 19px;
  font-weight: 600;
  line-height: 1.4;
  color: var(--el-text-color-primary);
}

.at-main-sub {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
  margin: 0;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.at-hint-inline {
  color: var(--el-color-warning);
}

.at-main-actions {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* ============ 卡片 ============ */
.at-card {
  padding: 16px;
  margin-bottom: 14px;
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 10px;
}

.at-form :deep(.el-form-item) {
  margin-bottom: 14px;
}

.at-form :deep(.el-form-item:last-child) {
  margin-bottom: 0;
}

.at-form-tip {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-placeholder);
}

/* ============ 徽标 ============ */
.at-badge {
  flex: none;
  padding: 1px 7px;
  font-size: 11px;
  line-height: 17px;
  border-radius: 4px;
  white-space: nowrap;
}

.at-badge-builtin {
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
}

.at-badge-off {
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color);
}

.at-badge-dirty {
  color: var(--el-color-warning);
  background: var(--el-color-warning-light-9);
}

.at-badge-snapshot {
  color: var(--el-color-info);
  background: var(--el-color-info-light-9);
}

/* ============ AI 视角预览 ============ */
.at-preview {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  padding: 12px 16px;
  margin-bottom: 14px;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 10px;
}

.at-preview-warn {
  background: var(--el-color-warning-light-9);
  border-color: var(--el-color-warning-light-7);
}

.at-preview-empty {
  background: var(--el-fill-color-light);
  border-color: var(--el-border-color-lighter);
}

.at-preview-left {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  min-width: 0;
}

.at-preview-icon {
  margin-top: 2px;
  font-size: 16px;
  color: var(--el-color-primary);
}

.at-preview-warn .at-preview-icon {
  color: var(--el-color-warning);
}

.at-preview-title {
  font-size: 14px;
  color: var(--el-text-color-primary);
}

.at-preview-title strong {
  font-size: 16px;
  color: var(--el-color-primary);
}

.at-preview-warn .at-preview-title strong {
  color: var(--el-color-warning);
}

.at-preview-sub {
  margin-top: 3px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.at-preview-danger {
  color: var(--el-color-danger);
}

.at-preview-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

/* ============ 模型视角清单 ============ */
.at-model-view {
  padding: 0;
  overflow: hidden;
}

.at-model-view-head {
  padding: 10px 16px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
  background: var(--el-fill-color-light);
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.at-model-view-row {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 8px 16px;
  border-bottom: 1px dashed var(--el-border-color-lighter);
}

.at-model-view-row:last-child {
  border-bottom: none;
}

.at-model-view-empty {
  padding: 16px;
  font-size: 13px;
  color: var(--el-text-color-placeholder);
}

.at-model-view-desc {
  flex: 1;
  min-width: 0;
  font-size: 12px;
  line-height: 1.7;
  color: var(--el-text-color-regular);
  word-break: break-word;
}

/* ============ 工具清单 ============ */
.at-tools {
  padding: 16px;
}

.at-tools-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  flex-wrap: wrap;
  margin-bottom: 12px;
}

.at-tools-head-left {
  display: flex;
  align-items: baseline;
  gap: 10px;
}

.at-tools-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.at-tools-counter {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.at-tools-counter strong {
  color: var(--el-color-primary);
  font-size: 14px;
}

.at-tools-head-right {
  display: flex;
  align-items: center;
  gap: 8px;
}

.at-tool-search {
  width: 220px;
}

/* 未被任何分组引用的工具提示 */
.at-orphan {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 10px 12px;
  margin-bottom: 14px;
  border: 1px solid #fde68a;
  border-radius: 6px;
  background: #fffbeb;
}

.at-orphan-icon {
  margin-top: 2px;
  color: #d97706;
  flex-shrink: 0;
}

.at-orphan-body {
  flex: 1;
  min-width: 0;
}

.at-orphan-title {
  font-size: 13px;
  font-weight: 600;
  color: #92400e;
  line-height: 1.5;
}

.at-orphan-desc {
  margin-top: 2px;
  font-size: 12px;
  color: #a16207;
  line-height: 1.6;
}

.at-orphan-names {
  display: block;
  margin-top: 2px;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  color: #b45309;
  word-break: break-all;
}

/* 工具族筛选 chips */
.at-families {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
  margin-bottom: 14px;
}

.at-chip {
  display: inline-flex;
  align-items: center;
  gap: 5px;
  padding: 4px 12px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-regular);
  background: var(--el-fill-color-light);
  border: 1px solid transparent;
  border-radius: 14px;
  cursor: pointer;
  transition: all .18s;
}

.at-chip:hover {
  color: var(--el-color-primary);
}

.at-chip-active {
  color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  border-color: var(--el-color-primary-light-5);
  font-weight: 500;
}

.at-chip-dot {
  width: 7px;
  height: 7px;
  border-radius: 50%;
  flex: none;
}

/* 分组勾选 */
.at-tool-group {
  margin-bottom: 16px;
}

.at-tool-group:last-child {
  margin-bottom: 0;
}

.at-tool-group-head {
  display: flex;
  align-items: center;
  gap: 8px;
  padding-bottom: 8px;
  margin-bottom: 8px;
  border-bottom: 1px solid var(--el-border-color-lighter);
}

.at-tool-group-label {
  font-size: 13px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.at-tool-group-count {
  font-size: 12px;
  color: var(--el-text-color-placeholder);
}

.at-tool-group-all {
  margin-left: auto;
}

.at-tool-list {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 8px;
}

.at-tool-item {
  display: flex;
  align-items: flex-start;
  gap: 8px;
  padding: 9px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  cursor: pointer;
  transition: border-color .18s, background .18s;
}

.at-tool-item:hover {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-fill-color-lighter);
}

.at-tool-item-on {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}

.at-tool-item :deep(.el-checkbox) {
  height: auto;
  margin-top: 1px;
}

.at-tool-body {
  flex: 1;
  min-width: 0;
}

.at-tool-line {
  display: flex;
  align-items: center;
  gap: 6px;
  flex-wrap: wrap;
}

.at-tool-name {
  font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
  font-size: 12px;
  font-weight: 600;
  color: var(--el-text-color-primary);
  word-break: break-all;
}

.at-level {
  padding: 0 6px;
  font-size: 11px;
  line-height: 16px;
  border-radius: 3px;
  white-space: nowrap;
}

.at-level-read {
  color: var(--el-color-success);
  background: var(--el-color-success-light-9);
}

.at-level-write {
  color: var(--el-color-warning);
  background: var(--el-color-warning-light-9);
}

.at-level-danger {
  color: var(--el-color-danger);
  background: var(--el-color-danger-light-9);
}

.at-tool-desc {
  margin-top: 3px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
  display: -webkit-box;
  -webkit-line-clamp: 2;
  -webkit-box-orient: vertical;
  overflow: hidden;
}

@media (max-width: 1280px) {
  .at-side {
    flex-basis: 220px;
    width: 220px;
  }
}
</style>
