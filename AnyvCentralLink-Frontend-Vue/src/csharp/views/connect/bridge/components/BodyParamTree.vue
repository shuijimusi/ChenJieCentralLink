<template>
  <div class="body-param-tree">
    <!-- JSON 控制面板（独立子组件：jsonText 更新不再触发整棵表格重渲染） -->
    <JsonPanel
      v-if="isJsonContentType"
      :model-value="jsonText"
      :template-json="templateJson"
      @apply="onJsonApply"
    />

    <!-- 树形参数表格 -->
    <el-table
      :data="flatRows"
      border
      row-key="_rowId"
      :row-class-name="getRowClassName"
      :tree-props="{ children: '_noChildren' }"
      class="param-tree-table"
      @row-contextmenu="onRowContextmenu"
    >
      <!-- 展开/收缩列 -->
      <el-table-column label="" width="50" align="center" :resizable="false">
        <template #default="scope">
          <el-icon
            v-if="isContainer(scope.row)"
            class="tree-toggle"
            :class="{ collapsed: isRowCollapsed(scope.row) }"
            @click="toggleRowCollapse(scope.row)"
          >
            <ArrowRight v-if="isRowCollapsed(scope.row)" />
            <ArrowDown v-else />
          </el-icon>
        </template>
      </el-table-column>

      <!-- 参数名列 -->
      <el-table-column :label="isInbound ? '参数名' : '后端参数名'" width="160">
        <template #default="scope">
          <!-- 骨架占位行：子层还在异步构建中 -->
          <div v-if="scope.row._skeletonRow" class="skeleton-cell">
            <el-skeleton animated :rows="1" />
          </div>
          <div v-else class="param-name-cell" :style="{ paddingLeft: (getRowDepth(scope.row) * 20) + 'px' }">
            <el-tag
              v-if="scope.row.outType === 'object'"
              type="primary"
              size="small"
              effect="dark"
              class="type-tag"
            >object</el-tag>
            <el-tag
              v-else-if="scope.row.outType === 'array'"
              type="warning"
              size="small"
              effect="dark"
              class="type-tag"
            >array</el-tag>
            <el-input
              v-model="scope.row.outName"
              :placeholder="getParamNamePlaceholder(scope.row)"
              size="small"
              :class="{ 'input-error': isDuplicateName(scope.row) }"
              @change="(val) => onNameChange(scope.row, val)"
            />
          </div>
        </template>
      </el-table-column>

      <!-- 类型列 -->
      <el-table-column label="类型" width="160">
        <template #default="scope">
          <div v-if="!scope.row._skeletonRow" class="type-cell">
            <el-select
              v-model="scope.row.outType"
              size="small"
              style="flex: 1"
              @change="(val) => onTypeChange(scope.row, val)"
            >
              <el-option
                v-for="o in paramTypeOptions"
                :key="o.value"
                :label="o.label"
                :value="o.value"
              />
            </el-select>
            <el-tooltip v-if="isContainer(scope.row)" content="增加次级" placement="top">
              <el-button
                size="small"
                type="primary"
                plain
                icon="plus"
                circle
                class="add-child-btn"
                @click="addChildRow(scope.row)"
              />
            </el-tooltip>
          </div>
        </template>
      </el-table-column>

      <!-- 必填列（仅入站模式） -->
      <el-table-column v-if="isInbound" label="必填" width="60" align="center">
        <template #default="scope">
          <el-checkbox
            v-if="!scope.row._skeletonRow"
            v-model="scope.row.required"
            size="small"
            @change="() => onRequiredChange(scope.row)"
          />
        </template>
      </el-table-column>

      <!-- 映射值/默认值 + 操作列 -->
      <el-table-column :label="isInbound ? '默认值 / 操作' : '映射值 / 操作'" min-width="340">
        <template #default="scope">
          <!-- 骨架占位行不渲染编辑控件 -->
          <template v-if="!scope.row._skeletonRow">
          <!-- 容器类型（object/array）：映射值输入框封死（容器本身不存映射值，只通过级联填到子节点） + 下拉框仍可用 -->
          <div v-if="isContainer(scope.row)" class="leaf-cell">
            <div class="leaf-cell-wrapper">
              <!-- 出站模式：el-cascader 级联下拉（只匹配同类型 object/array 入参） -->
              <el-tooltip v-if="!isGlobalOnlyMapping" content="按层级选择同类型入参变量（将级联到子节点）" placement="top">
                <span class="cascader-wrapper" :data-cascader-row="scope.row._rowId">
                  <el-cascader
                    v-model="scope.row._insertVar"
                    :key="scope.row._cascaderKey || 0"
                    :options="buildContainerCascaderOptions(scope.row)"
                    :props="cascaderProps"
                    expand-trigger="hover"
                    placeholder="入参变量"
                    size="small"
                    clearable
                    popper-class="bridge-cascader-no-dot"
                    style="width: 100px; flex-shrink: 0"
                    @change="(val, selected) => insertVarToRow(scope.row, val, selected)"
                  />
                </span>
              </el-tooltip>
              <!-- 入站模式：全局参数下拉框（仅匹配同类型 object/array 全局参数） -->
              <el-tooltip v-else content="插入同类型全局参数（将级联到子节点）" placement="top">
                <el-select
                  v-model="scope.row._insertGlobal"
                  placeholder="全局参数"
                  size="small"
                  style="width: 100px; flex-shrink: 0"
                  @change="(val) => insertGlobalToRow(scope.row, val)"
                >
                  <el-option
                    v-for="g in getContainerGlobalParams(scope.row)"
                    :key="'g-' + g.id"
                    :label="g.name || g.key"
                    :value="'{{' + globalRefPrefix + g.key + '}}'"
                  />
                </el-select>
              </el-tooltip>
              <!-- 容器类型映射值输入框（禁用） -->
              <el-input
                v-model="scope.row.transform"
                :placeholder="isInbound ? '容器类型由子节点映射' : '容器类型由子节点映射'"
                size="small"
                disabled
                class="container-locked"
                style="flex: 1; margin-left: 4px"
              />
            </div>
          </div>
          <!-- 叶子类型：显示映射值/默认值输入框 + 下拉框 -->
          <div v-else class="leaf-cell">
            <div class="leaf-cell-wrapper">
              <!-- 出站模式：el-cascader 级联下拉（固定按钮，选择后写入输入框） -->
              <el-tooltip
                v-if="!isGlobalOnlyMapping"
                content="按层级选择入参变量"
                placement="top"
              >
                <span class="cascader-wrapper" :data-cascader-row="scope.row._rowId">
                  <el-cascader
                    v-model="scope.row._insertVar"
                    :key="scope.row._cascaderKey || 0"
                    :options="cascaderOptions"
                    :props="cascaderProps"
                    expand-trigger="hover"
                    placeholder="入参变量"
                    size="small"
                    clearable
                    popper-class="bridge-cascader-no-dot"
                    style="width: 100px; flex-shrink: 0"
                    @change="(val, selected) => insertVarToRow(scope.row, val, selected)"
                  />
                </span>
              </el-tooltip>
              <!-- 入站模式：全局参数下拉框 -->
              <el-tooltip v-else content="点击插入全局参数" placement="top">
                <el-select
                  v-model="scope.row._insertGlobal"
                  placeholder="全局参数"
                  size="small"
                  style="width: 100px; flex-shrink: 0"
                  @change="(val) => insertGlobalToRow(scope.row, val)"
                >
                  <el-option
                    v-for="g in globalPropertiesList"
                    :key="g.id"
                    :label="g.name || g.key"
                    :value="'{{' + globalRefPrefix + g.key + '}}'"
                  />
                </el-select>
              </el-tooltip>
              <!-- 映射值输入框 -->
              <el-input
                v-model="scope.row.transform"
                :placeholder="isGlobalOnlyMapping ? globalRefPlaceholder : '支持常量；{{入参}}；拼接形式'"
                size="small"
                :class="{ 'input-error': hasInvalidRef(scope.row) || (isInbound && isRequiredButNoDefault(scope.row)) }"
                @input="(val) => onTransformChange(scope.row, val)"
                style="flex: 1; margin-left: 4px"
              />
            </div>
            <!-- 必填但无默认值提示（仅入站模式） -->
            <div v-if="isInbound && isRequiredButNoDefault(scope.row)" class="parse-hint warn">
              ⚠ 必填参数必须填写默认值
            </div>
            <div v-else-if="scope.row._parseHint" class="parse-hint" :class="{ warn: scope.row._parseHintWarn }">
              {{ scope.row._parseHint }}
            </div>
          </div>
          </template>
        </template>
      </el-table-column>

      <!-- 描述列 -->
      <el-table-column label="描述" min-width="160">
        <template #default="scope">
          <el-input v-if="!scope.row._skeletonRow" v-model="scope.row.outDesc" placeholder="参数说明" size="small" />
        </template>
      </el-table-column>

      <!-- 操作列 -->
      <el-table-column label="操作" width="60" align="center">
        <template #default="scope">
          <el-button
            v-if="!scope.row._skeletonRow"
            size="small"
            text
            type="danger"
            icon="delete"
            @click="removeRow(scope.row)"
          />
        </template>
      </el-table-column>
    </el-table>

    <div class="table-footer">
      <el-button size="small" type="primary" plain icon="plus" @click="addRootRow">
        添加{{ isInbound ? '入参' : 'Body参数' }}
      </el-button>
      <span v-if="_building" class="building-tip">
        <i class="building-spinner"></i>
        正在构建参数树，逐层加载中…
      </span>
      <span class="footer-tip">
        提示：类型选择 object 或 array 后，类型后的「+」按钮可添加嵌套子参数；右键表格行可快捷收缩/展开
      </span>
    </div>

    <!-- 右键收缩菜单 -->
    <div v-if="ctxMenu.visible" class="ctx-overlay" @click="closeCtxMenu" @contextmenu.prevent="closeCtxMenu">
      <ul class="ctx-menu" :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }" @click.stop>
        <li class="ctx-menu-item" @click="collapseAllContainers">全部收缩</li>
        <li class="ctx-menu-item" @click="expandAllContainers">全部展开</li>
      </ul>
    </div>
  </div>
</template>

<script setup>
import { ref, computed, watch, onMounted, onBeforeUnmount, nextTick } from 'vue'
import { ArrowRight, ArrowDown } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import JsonPanel from './JsonPanel.vue'
import { getStructureSignatureCached, invalidateStructureSigCache } from './bodyTreeUtils'

// ============ Props ============
const props = defineProps({
  modelValue: {
    type: Array,
    default: () => []
  },
  isJsonContentType: {
    type: Boolean,
    default: false
  },
  paramTypeOptions: {
    type: Array,
    default: () => []
  },
  inputParams: {
    type: Array,
    default: () => []
  },
  inboundBodyTreeRows: {
    type: Array,
    default: () => []
  },
  globalPropertiesList: {
    type: Array,
    default: () => []
  },
  systemVarOptions: {
    type: Array,
    default: () => []
  },
  // 可选：JSON 模板（聚焦空框按 Tab 或点击「示例模板」自动填入）
  templateJson: {
    type: String,
    default: ''
  },
  mode: {
    type: String,
    default: 'outbound' // 'inbound' | 'outbound' | 'globalAuth'
    // 'globalAuth'：与 outbound 视觉一致（后端参数名 + 映射值/操作，无必填），
    //              但映射列只暴露「全局参数」下拉，不出现「入参变量」级联（金蝶第三方授权配置等场景使用）。
  },
  // 全局参数引用前缀：API 配置页入站为 'global.'（{{global.xxx}}）；
  // 金蝶/SQL 等场景后端按 {{key}} 解析，传空字符串（默认）。
  globalPrefix: {
    type: String,
    default: ''
  }
})

const emit = defineEmits(['update:modelValue', 'build-start', 'build-end'])

const isInbound = computed(() => props.mode === 'inbound')
const isGlobalAuth = computed(() => props.mode === 'globalAuth')
// 是否仅暴露「全局参数」映射（inbound / globalAuth）；为 true 时不渲染「入参变量」级联
const isGlobalOnlyMapping = computed(() => isInbound.value || isGlobalAuth.value)

// 全局参数引用前缀（API 配置页入站为 'global.'，其它场景为空）
const globalRefPrefix = computed(() => props.globalPrefix || '')
// 入站/globalAuth 映射值输入框提示（按前缀展示全局参数语法）
const globalRefPlaceholder = computed(() => `支持常量；{{${globalRefPrefix.value}key}} 引用全局参数`)

// 剥掉全局参数引用前缀，得到全局参数本身的 key
function stripGlobalPrefix(raw) {
  const prefix = globalRefPrefix.value
  return prefix && raw.startsWith(prefix) ? raw.slice(prefix.length) : raw
}

// ============ 基础工具 ============
let _seq = 0
function genId() { return `bpt_${Date.now()}_${++_seq}` }

function isContainer(row) {
  return row.outType === 'object' || row.outType === 'array'
}

// ============ 折叠状态 ============
const collapsedMap = ref({})
function isRowCollapsed(row) { return !!collapsedMap.value[row._rowId] }
function toggleRowCollapse(row) {
  collapsedMap.value = { ...collapsedMap.value, [row._rowId]: !collapsedMap.value[row._rowId] }
}

// 右键菜单
const ctxMenu = reactive({ visible: false, x: 0, y: 0 })
function onRowContextmenu(row, column, event) {
  event.preventDefault()
  ctxMenu.x = event.clientX
  ctxMenu.y = event.clientY
  ctxMenu.visible = true
}
function closeCtxMenu() {
  ctxMenu.visible = false
}

// 递归收集所有容器行的 _rowId（含渐进构建中尚未生成子层的 _skeleton 容器）
function collectContainerRowIds(nodes, out = []) {
  for (const n of nodes) {
    if (n.outType === 'object' || n.outType === 'array') {
      if (n._skeleton || (n.children && n.children.length > 0)) {
        out.push(n._rowId)
      }
    }
    if (n.children) collectContainerRowIds(n.children, out)
  }
  return out
}

// 全部收缩：折叠所有有子节点的容器行
function collapseAllContainers() {
  const m = {}
  const ids = collectContainerRowIds(treeRows.value)
  for (const id of ids) m[id] = true
  collapsedMap.value = m
  ctxMenu.visible = false
}

// 全部展开
function expandAllContainers() {
  collapsedMap.value = {}
  ctxMenu.visible = false
}

// ============ 树形 <-> 扁平转换 ============
// 渐进构建期间的本地树（reactive）。非 null 时优先使用本地树渲染（此时 modelValue 同步持有同一引用），
// 构建完成置 null 恢复由 props.modelValue 驱动。
const _localTree = ref(null)

const treeRows = computed({
  get: () => _localTree.value !== null ? _localTree.value : props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

// 扁平展开（考虑折叠状态）
const flatRows = computed(() => {
  const result = []
  const traverse = (nodes, depth = 0, parentCollapsed = false) => {
    for (const node of nodes) {
      if (!node._rowId) node._rowId = genId()
      if (node._depth === undefined) node._depth = depth
      result.push(node)
      const hasChildren = node.children && node.children.length > 0
      const isThisCollapsed = isRowCollapsed(node)
      // 渐进构建中：容器行子层尚未生成时，注入骨架占位行（不进入 modelValue，仅展示层）
      if (node._skeleton && isContainer(node) && !parentCollapsed && !isThisCollapsed) {
        result.push({
          _rowId: node._rowId + '__sk',
          _skeletonRow: true,
          _depth: depth + 1,
          _parentId: node._rowId,
          outName: '',
          outType: '',
          children: []
        })
      }
      if (hasChildren && !parentCollapsed && !isThisCollapsed) {
        traverse(node.children, depth + 1, false)
      }
    }
  }
  traverse(treeRows.value)
  return result
})

function getRowDepth(row) {
  return row._depth || 0
}

function getRowClassName({ row }) {
  if (row.outType === 'object') return 'object-row'
  if (row.outType === 'array') return 'array-row'
  return ''
}

// ============ 重名检测 & 参数名变更 ============
// 性能优化：一次性预计算全树同级重名行集合（O(n)），
// 替代原先模板中每行调用 findSiblings 全树递归（O(n²)，输入时每键触发导致卡顿）
const duplicateRowIdSet = computed(() => {
  const result = new Set()
  const visit = (nodes) => {
    const nameCount = new Map()
    for (const n of nodes) {
      if (!n.outName) continue
      nameCount.set(n.outName, (nameCount.get(n.outName) || 0) + 1)
    }
    for (const n of nodes) {
      if (n.outName && nameCount.get(n.outName) > 1) result.add(n._rowId)
    }
    for (const n of nodes) {
      if (n.children && n.children.length > 0) visit(n.children)
    }
  }
  visit(treeRows.value || [])
  return result
})

// 仅检测同级（兄弟节点）重名，不同层级允许同名（路径不同，不影响映射）
function findSiblings(nodes, rowId) {
  for (const n of nodes) {
    if (n._rowId === rowId) return nodes
    if (n.children) {
      const found = findSiblings(n.children, rowId)
      if (found) return found
    }
  }
  return null
}

function isDuplicateName(row) {
  return !!row.outName && duplicateRowIdSet.value.has(row._rowId)
}

function onNameChange(row, newName) {
  const oldName = row._prevOutName || ''
  if (newName && oldName !== newName) {
    const siblings = findSiblings(treeRows.value, row._rowId)
    const isDup = siblings && siblings.some(n => n._rowId !== row._rowId && n.outName === newName)
    if (isDup) {
      const { proxy } = getCurrentInstance()
      proxy?.$modal?.msgWarning?.(`同级参数名「${newName}」已存在，已换回「${oldName || '原名'}」`)
      row.outName = oldName || ''
      return
    }
  }
  row._prevOutName = newName
}

// ============ 占位符 ============
const paramNameExamples = ['data', 'userInfo', 'list', 'items', 'result', 'config']
function getParamNamePlaceholder(row) {
  const depth = getRowDepth(row)
  return paramNameExamples[depth % paramNameExamples.length] || '如：paramName'
}

// ============ 行增删改 ============
function createDefaultRow() {
  return {
    _rowId: genId(),
    _parentId: null,
    outName: '',
    _prevOutName: '',
    outType: 'string',
    transform: '',
    outDesc: '',
    required: false,
    children: [],
    _insertVar: '',
    _insertGlobal: '',
    _cascaderKey: 0,
    _parseHint: '',
    _parseHintWarn: false
  }
}

function addRootRow() {
  const newTree = [...treeRows.value, createDefaultRow()]
  emit('update:modelValue', newTree)
}

function addChildRow(parentRow) {
  const newTree = JSON.parse(JSON.stringify(treeRows.value))
  invalidateStructureSigCache() // 结构变化，失效签名缓存
  const target = findRowById(newTree, parentRow._rowId)
  if (target) {
    if (!target.children) target.children = []
    const child = createDefaultRow()
    child._parentId = target._rowId
    if (target.outType === 'array') {
      child.outName = String(target.children.length)
      child._prevOutName = child.outName
    }
    target.children.push(child)
    collapsedMap.value = { ...collapsedMap.value, [target._rowId]: false }
    emit('update:modelValue', newTree)
  }
}

function removeRow(row) {
  const newTree = JSON.parse(JSON.stringify(treeRows.value))
  invalidateStructureSigCache() // 结构变化，失效签名缓存
  const result = findParentAndIndex(newTree, row._rowId)
  if (result) {
    if (result.parent) result.parent.children.splice(result.index, 1)
    else newTree.splice(result.index, 1)
    emit('update:modelValue', newTree)
  }
}

function findRowById(nodes, id) {
  for (const n of nodes) {
    if (n._rowId === id) return n
    if (n.children) {
      const found = findRowById(n.children, id)
      if (found) return found
    }
  }
  return null
}

function findParentAndIndex(nodes, id, parent = null) {
  for (let i = 0; i < nodes.length; i++) {
    if (nodes[i]._rowId === id) return { parent, index: i }
    if (nodes[i].children) {
      const found = findParentAndIndex(nodes[i].children, id, nodes[i])
      if (found) return found
    }
  }
  return null
}

// ============ 类型变更处理 ============
function onTypeChange(row, newType) {
  invalidateStructureSigCache() // 类型可能变化（含 leaf→leaf 直改属性的场景），先失效签名缓存
  const oldType = row.outType
  const wasContainer = oldType === 'object' || oldType === 'array'
  const nowContainer = newType === 'object' || newType === 'array'

  // 容器类型转换限制：
  // 1. 容器（object/array）有子节点时，禁止转为其他类型（包括 object↔array）
  // 2. 容器无子节点时，允许转换
  if (wasContainer && newType !== oldType) {
    const hasChildrenData = row.children && row.children.length > 0
    if (hasChildrenData) {
      // 有次级目录，禁止转换，还原类型
      row.outType = oldType
      ElMessage.warning('有次级目录存在，暂不支持类型转换')
      return
    }
  }

  if (!wasContainer && nowContainer) {
    const newTree = JSON.parse(JSON.stringify(treeRows.value))
    const target = findRowById(newTree, row._rowId)
    if (target) {
      target.children = target.children || []
      target.transform = ''
      target._parseHint = ''
      target._parseHintWarn = false
      emit('update:modelValue', newTree)
    }
  }
  if (wasContainer && !nowContainer) {
    collapsedMap.value = { ...collapsedMap.value, [row._rowId]: false }
  }
}

// ============ 映射值/默认值解析 & 下拉框 ============
function onTransformChange(row, val) {
  // 入站模式与 globalAuth 模式：映射值均为全局参数引用 {{key}} / {{key.path}}，按全局参数校验
  if (isInbound.value || isGlobalAuth.value) {
    parseInboundRefs(row, val)
  } else {
    parseOutboundRefs(row, val)
  }
}

// 入站模式：解析 {{key}}（或带前缀的 {{global.key}}）及 {{key.path}} 全局参数引用
function parseInboundRefs(row, val) {
  if (!val) {
    row._parseHint = ''
    row._parseHintWarn = false
    return
  }
  const prefix = globalRefPrefix.value
  const globalKeys = new Set(props.globalPropertiesList.map(g => g.key))
  // 仅匹配未转义的 {{xxx}}（\{{xxx}} 为字面量，跳过）
  const matches = [...val.matchAll(/(?<!\\)\{\{([^\}]+)\}\}/g)]
  const valid = []
  const invalid = []
  for (const m of matches) {
    const raw = m[1].trim()
    // 配置了前缀却漏写（如 API 配置页写成 {{token}}）→ 视为无效引用
    if (prefix && !raw.startsWith(prefix)) {
      invalid.push(raw)
      continue
    }
    // 剥掉前缀后提取根 key（点号或方括号前的部分）
    const keyMatch = stripGlobalPrefix(raw).match(/^([^\.\[]+)/)
    const rootKey = keyMatch ? keyMatch[1] : ''
    if (rootKey && globalKeys.has(rootKey)) valid.push(raw)
    else invalid.push(raw)
  }
  if (valid.length === 0 && invalid.length === 0) {
    row._parseHint = ''
    row._parseHintWarn = false
  } else if (invalid.length > 0) {
    row._parseHint = `⚠ 无效引用：${invalid.join('、')}`
    row._parseHintWarn = true
  } else {
    row._parseHint = `✓ 已绑定全局参数：${valid.join('、')}`
    row._parseHintWarn = false
  }
}

// 收集入站 body 的叶子路径（与 cascaderOptions 构造规则一致：容器有子节点时递归，否则作为叶子，路径前缀 body.，array 父节点用 [idx]）
// 供出站模式 parseOutboundRefs 校验 {{body.xxx}} 引用，避免与级联下拉不同步
function collectInboundBodyRefPaths(rows, parentPath = '', parentType = null) {
  const set = new Set()
  for (const row of rows || []) {
    const key = row.outName || ''
    if (!key) continue
    let fullPath
    if (parentPath === '') fullPath = key
    else if (parentType === 'array') fullPath = parentPath + '[' + key + ']'
    else fullPath = parentPath + '.' + key
    const hasChildren = row.children && row.children.length > 0
    const isContainer = row.outType === 'object' || row.outType === 'array'
    if (isContainer && hasChildren) {
      for (const p of collectInboundBodyRefPaths(row.children, fullPath, row.outType)) set.add(p)
    } else {
      set.add('body.' + fullPath)
    }
  }
  return set
}

// 出站模式：解析 {{入参}} 引用
// 出站表达式可引用两类值：
//   · 入参     {{header.xxx}} / {{body.xxx}} —— 本次调用方传入
//   · 全局参数  {{global.xxx}} —— 环境级配置（鉴权 token、基地址等），后端 ResolveGoParams 会替换
// 全局参数必须能在出站引用：token 不是入参，写死会导致换环境要改每个连接器。
// 但 global. 前缀仍不能被当成入参名 —— 必须命中全局参数表，否则提示 key 不存在。
function parseOutboundRefs(row, val) {
  if (!val) {
    row._parseHint = ''
    row._parseHintWarn = false
    return
  }
  // 合法入参名集合 = 入站 header/query/path 的 name ∪ 入站 body 的叶子路径（body.<fullPath>）
  const inputNameSet = new Set(props.inputParams.filter(p => p.name).map(p => p.name))
  for (const p of collectInboundBodyRefPaths(props.inboundBodyTreeRows || [])) inputNameSet.add(p)
  const globalKeySet = new Set((props.globalPropertiesList || []).map(g => g.key))
  // 仅匹配未转义的 {{xxx}}（\{{xxx}} 为字面量，跳过）
  const matches = [...val.matchAll(/(?<!\\)\{\{([^}]+)\}\}/g)]
  const valid = []
  const invalid = []
  const unknownGlobal = []
  for (const m of matches) {
    const raw = m[1].trim()
    if (!raw) continue
    if (/^global\./i.test(raw)) {
      const gm = /^global\.([\w-]+)/i.exec(raw)
      const key = gm ? gm[1] : ''
      // 全局参数尚未加载（列表为空）时不判定，避免一进页面就误报
      if (globalKeySet.size === 0 || (key && globalKeySet.has(key))) valid.push(raw)
      else unknownGlobal.push(raw)
      continue
    }
    if (inputNameSet.has(raw)) valid.push(raw)
    else invalid.push(raw)
  }
  if (valid.length === 0 && invalid.length === 0 && unknownGlobal.length === 0) {
    row._parseHint = ''
    row._parseHintWarn = false
  } else if (unknownGlobal.length > 0) {
    row._parseHint = `⚠ 引用了不存在的全局参数：${unknownGlobal.join('、')}`
    row._parseHintWarn = true
  } else if (invalid.length > 0) {
    row._parseHint = `⚠ 引用不存在的入参：${invalid.join('、')}`
    row._parseHintWarn = true
  } else {
    row._parseHint = `✓ 已绑定 ${valid.length} 个引用：${valid.join('、')}`
    row._parseHintWarn = false
  }
}

function hasInvalidRef(row) {
  return !!row._parseHintWarn
}

// 入站模式：必填但无默认值
function isRequiredButNoDefault(row) {
  if (!isInbound.value) return false
  if (isContainer(row)) return false
  return !!row.required && !row.transform
}

function onRequiredChange(row) {
  // 响应式自动处理提示显示/隐藏，无需额外操作
}

function insertVarToRow(row, val, selected) {
  // el-cascader @change 的 val 形态取决于 emitPath：
  //  - emitPath:false 时为叶子节点 value（字符串，形如 {{header.Authorization}}）
  //  - emitPath:true（或个别版本组合）时为路径值数组，需取最后一个非空的叶子 value
  // 统一解析出叶子节点的引用字符串（已含 {{}}），避免把数组 toString 写成 "undefined,{{header.Authorization}}" 这类无括号/带杂质的文本。
  let ref = null
  if (Array.isArray(val)) {
    // 路径数组：从后往前取第一个非空的 value
    for (let i = val.length - 1; i >= 0; i--) {
      if (val[i] != null && val[i] !== '') { ref = val[i]; break }
    }
  } else {
    ref = val
  }
  // 兜底：用 selectedOptions 最后一节点的 value（已是 {{...}} 形式）
  if ((ref == null || ref === '') && selected && Array.isArray(selected) && selected.length) {
    const lastNode = selected[selected.length - 1]
    if (lastNode && lastNode.value != null) ref = lastNode.value
  }
  if (ref == null || ref === '') return
  const refStr = String(ref)

  if (isContainer(row)) {
    // 容器行：清空 transform，级联映射到子节点
    row.transform = ''
    const match = refStr.match(/^\{\{(.+)\}\}$/)
    if (match) {
      cascadeMapping(row, match[1])
    }
  } else {
    // 叶子行：追加模式（不清空原有内容）
    row.transform = (row.transform || '') + refStr
  }

  // 清空 cascader 显示 placeholder + 递增 key 强制重建组件
  // 重建后：内部展开列路径、is-active 高亮、radio 实心圆圈全部清除
  nextTick(() => {
    row._insertVar = null
    row._cascaderKey = (row._cascaderKey || 0) + 1
    onTransformChange(row, row.transform)
  })
}

// 判断入参 name 是否是 inputName 的直接子节点（只多一级），返回子节点 key 或 null
// 适配 .key（对象子节点）与 [idx]（数组子节点）两种路径格式
function getDirectChildKey(name, inputName) {
  if (!name || !inputName || !name.startsWith(inputName)) return null
  const remainder = name.substring(inputName.length)
  if (!remainder) return null
  // 对象子节点：.key（key 不含 . 或 [，确保只多一级）
  let m = remainder.match(/^\.([^.[]+)$/)
  if (m) return m[1]
  // 数组子节点：[数字]
  m = remainder.match(/^\[(\d+)\]$/)
  if (m) return m[1]
  return null
}

// 级联映射：将父节点的入参映射传播到所有子节点，递归直到叶子节点
function cascadeMapping(outputRow, inputName) {
  if (!outputRow.children || outputRow.children.length === 0) return

  // 找到入参的直接子节点（只多一级，适配 .key 和 [idx] 两种路径格式）
  const inputDirectChildren = []
  for (const ip of props.inputParams) {
    const childKey = getDirectChildKey(ip.name, inputName)
    if (childKey !== null) {
      inputDirectChildren.push({ ip, childKey })
    }
  }

  if (outputRow.outType === 'array') {
    // 数组：按索引位置匹配（子节点 childKey 为数组索引 "0"/"1"/...）
    for (let i = 0; i < outputRow.children.length; i++) {
      const found = inputDirectChildren.find(c => c.childKey === String(i))
      if (found) applyCascadeToChild(outputRow.children[i], found.ip)
    }
  } else {
    // 对象：按类型签名匹配（字段名可能不同）
    const usedInputs = new Set()
    for (const outputChild of outputRow.children) {
      const childSig = getStructureSignature(outputChild)
      const found = inputDirectChildren.find(c => {
        if (usedInputs.has(c.ip.name)) return false
        if (c.ip.structSig && childSig) return c.ip.structSig === childSig
        return c.ip.type === outputChild.outType
      })
      if (found) {
        usedInputs.add(found.ip.name)
        applyCascadeToChild(outputChild, found.ip)
      }
    }
  }
}

function applyCascadeToChild(outputChild, inputChild) {
  let inputName = inputChild.name || ''
  
  if (outputChild.outType === 'object' || outputChild.outType === 'array') {
    // 容器子节点：输入框封死，不写入 transform，只继续向下级联
    outputChild.transform = ''
    onTransformChange(outputChild, '')
    cascadeMapping(outputChild, inputName)
  } else {
    // 叶子子节点：写入映射值
    outputChild.transform = `{{${inputName}}}`
    onTransformChange(outputChild, outputChild.transform)
  }
}

function insertGlobalToRow(row, varName) {
  if (!varName) return
  if (isContainer(row)) {
    // 容器行：不写入自身映射值（输入框封死），只级联到子节点
    row.transform = ''
    row._insertGlobal = ''
    const match = varName.match(/^\{\{(.+)\}\}$/)
    if (match) {
      cascadeGlobalMapping(row, match[1])
    }
  } else {
    // 叶子行：追加到映射值
    row.transform = (row.transform || '') + varName
    row._insertGlobal = ''
  }
  onTransformChange(row, row.transform)
}

// 入站模式：容器行可用全局参数（仅 array/object 类型，且结构签名匹配）
// 性能优化：全局参数的 JSON.parse + 签名计算只随 globalPropertiesList 变化做一次（computed 缓存），
// 替代原先模板中每行每次渲染都对所有全局参数重新 JSON.parse（行多时卡顿主因之一）
const parsedGlobalParams = computed(() => {
  return props.globalPropertiesList.map(g => {
    let ok = false
    let parsed = null
    let sig = ''
    if (g.key && g.value) {
      try {
        parsed = JSON.parse(g.value)
        ok = true
        sig = getJsonValueSignature(parsed)
      } catch { ok = false }
    }
    return {
      g,
      ok,
      isArr: ok && Array.isArray(parsed),
      isObj: ok && !Array.isArray(parsed) && typeof parsed === 'object' && parsed !== null,
      sig
    }
  })
})

function getContainerGlobalParams(row) {
  const rowSig = getStructureSignature(row)
  return parsedGlobalParams.value.filter(p => {
    if (!p.ok) return false
    if (row.outType === 'array' && !p.isArr) return false
    if (row.outType === 'object' && !p.isObj) return false
    // 结构签名匹配
    return p.sig === rowSig
  }).map(p => p.g)
}

// 从 JSON 值生成结构签名（用于全局参数匹配）
function getJsonValueSignature(value) {
  if (value === null || value === undefined) return 'null'
  if (Array.isArray(value)) {
    if (value.length === 0) return 'array[]'
    return 'array[' + value.map(v => getJsonValueSignature(v)).join(',') + ']'
  }
  if (typeof value === 'object') {
    const keys = Object.keys(value)
    if (keys.length === 0) return 'object{}'
    const childSigs = keys.map(k => getJsonValueSignature(value[k]))
    // 对象无序，排序后比较
    childSigs.sort()
    return 'object{' + childSigs.join(',') + '}'
  }
  // 叶子值：按 JS 类型推断
  if (typeof value === 'number') return Number.isInteger(value) ? 'int' : 'float'
  if (typeof value === 'boolean') return 'bool'
  return 'string'
}

// 级联全局参数映射：将父节点的全局参数引用传播到子节点
// globalRef 是完整引用（含前缀，如 global.token）；查找全局参数时需剥前缀，生成子节点引用时沿用完整引用
function cascadeGlobalMapping(outputRow, globalRef) {
  if (!outputRow.children || outputRow.children.length === 0) return
  // 找到对应全局参数
  const g = props.globalPropertiesList.find(x => x.key === stripGlobalPrefix(globalRef))
  if (!g || !g.value) return
  let parsed
  try { parsed = JSON.parse(g.value) } catch { return }
  // 递归填充
  fillChildrenFromJsonValue(outputRow, parsed, globalRef)
}

// 递归填充子节点：用 JSON 值的结构映射到输出行的子节点
function fillChildrenFromJsonValue(outputRow, jsonValue, pathExpr) {
  if (!outputRow.children || outputRow.children.length === 0) return

  if (Array.isArray(jsonValue)) {
    // 数组：按索引匹配
    for (let i = 0; i < outputRow.children.length && i < jsonValue.length; i++) {
      const childValue = jsonValue[i]
      const childExpr = `${pathExpr}[${i}]`
      applyGlobalCascadeToChild(outputRow.children[i], childValue, childExpr)
    }
  } else if (jsonValue && typeof jsonValue === 'object') {
    // 对象：按类型签名匹配字段
    const jsonKeys = Object.keys(jsonValue)
    const usedKeys = new Set()
    for (const outputChild of outputRow.children) {
      // 查找 JSON 中与该子节点类型签名匹配的字段
      let matchedKey = null
      const childSig = getStructureSignature(outputChild)
      for (const jk of jsonKeys) {
        if (usedKeys.has(jk)) continue
        const jSig = getJsonValueSignature(jsonValue[jk])
        // 类型匹配：叶子直接比类型，容器比签名
        if (outputChild.outType === 'object' || outputChild.outType === 'array') {
          if (jSig === childSig) { matchedKey = jk; break }
        } else {
          // 叶子：按 JSON 类型推断
          const inferredType = inferOutTypeFromJsonValue(jsonValue[jk])
          if (inferredType === outputChild.outType) { matchedKey = jk; break }
        }
      }
      if (matchedKey) {
        usedKeys.add(matchedKey)
        const childExpr = `${pathExpr}.${matchedKey}`
        applyGlobalCascadeToChild(outputChild, jsonValue[matchedKey], childExpr)
      }
    }
  }
}

function applyGlobalCascadeToChild(outputChild, jsonValue, pathExpr) {
  if (outputChild.outType === 'object' || outputChild.outType === 'array') {
    // 容器子节点：封死，继续递归
    outputChild.transform = ''
    onTransformChange(outputChild, '')
    fillChildrenFromJsonValue(outputChild, jsonValue, pathExpr)
  } else {
    // 叶子子节点：写入 {{key.path}} 引用
    outputChild.transform = `{{${pathExpr}}}`
    onTransformChange(outputChild, outputChild.transform)
  }
}

// 从 JSON 值推断 outType
function inferOutTypeFromJsonValue(value) {
  if (value === null || value === undefined) return 'string'
  if (Array.isArray(value)) return 'array'
  if (typeof value === 'object') return 'object'
  if (typeof value === 'number') return Number.isInteger(value) ? 'int' : 'float'
  if (typeof value === 'boolean') return 'bool'
  return 'string'
}

// 出站模式：获取叶子行可用的入参变量（computed 缓存，替代模板内每次渲染 filter）
const leafInputParams = computed(() => props.inputParams.filter(p => p.name))

// el-cascader 字段映射配置
const cascaderProps = {
  value: 'value',
  label: 'label',
  children: 'children',
  emitPath: false,
  checkStrictly: true,
  expandOnClickNode: false, // 仅点击右侧箭头或悬停切换展开/收缩
  hoverTrigger: true
}

// el-cascader 级联选项：按位置分类 + 树形结构构建层级
// 第一级：header/body/query/path（位置分类）
// body 参数：使用 inboundBodyTreeRows 树形结构构建
// header/query/path 参数：扁平结构
// 重要规则：容器节点（有 children）没有 value，叶子节点（无 children）有 value
const cascaderOptions = computed(() => {
  const inputParams = props.inputParams || []
  const bodyTreeRows = props.inboundBodyTreeRows || []
  
  // body 参数：使用树形结构构建级联选项
  // 容器节点（有子节点）：只有 label，没有 value
  // 叶子节点（无子节点）：有 label 和 value
  // 路径拼接与后端一致：父节点为 array 时用 [key]（如 list[0]），否则用 .key
  const buildBodyCascader = (rows, parentPath = '', parentType = null) => {
    const result = []
    for (const row of rows) {
      const key = row.outName || ''
      if (!key) continue
      let fullPath
      if (parentPath === '') {
        fullPath = key
      } else if (parentType === 'array') {
        fullPath = parentPath + '[' + key + ']'
      } else {
        fullPath = parentPath + '.' + key
      }
      const hasChildren = row.children && row.children.length > 0
      const isContainer = row.outType === 'object' || row.outType === 'array'

      if (isContainer && hasChildren) {
        // 容器节点：只有 label，没有 value（el-cascader 不允许选中）
        result.push({
          label: key,
          children: buildBodyCascader(row.children, fullPath, row.outType)
        })
      } else {
        // 叶子节点：有 label 和 value
        result.push({
          value: '{{body.' + fullPath + '}}',
          label: key
        })
      }
    }
    return result
  }
  
  const bodyChildren = buildBodyCascader(bodyTreeRows)
  
  // header/query/path 参数
  const otherParams = inputParams.filter(p => p.location && p.location !== 'body')
  const byLocation = {}
  for (const p of otherParams) {
    const loc = p.location
    if (!byLocation[loc]) byLocation[loc] = []
    byLocation[loc].push(p)
  }

  const locationLabels = {
    header: 'Header',
    body: 'Body',
    query: 'Query',
    path: 'Path'
  }

  const result = []

  // 添加 body 分类（容器节点，只有 label）
  if (bodyChildren.length > 0) {
    result.push({
      label: locationLabels['body'],
      children: bodyChildren
    })
  }

  // 添加其他位置分类
  for (const [loc, params] of Object.entries(byLocation)) {
    const children = []
    for (const p of params) {
      children.push({
        value: '{{' + p.name + '}}',
        label: p.key || (p.name || '').replace(/^.*\./, '')
      })
    }
    if (children.length > 0) {
      result.push({
        label: locationLabels[loc] || loc,
        children: children
      })
    }
  }

  // 添加系统变量
  const systemVars = props.systemVarOptions || []
  if (systemVars.length > 0) {
    result.push({
      label: '系统变量',
      children: systemVars.map(sv => ({
        value: sv.value,
        label: sv.label
      }))
    })
  }

  return result
})

// 生成树节点的结构签名：递归比较类型与每层子节点数目
// 数组有序（按索引），对象无序（排序后比较，因字段名可能不同）
// 性能优化：使用 WeakMap 缓存版本，结构变化时调用 invalidateStructureSigCache 失效
const getStructureSignature = getStructureSignatureCached

// 出站模式：获取容器行可用的入参变量
// 要求类型一致（array↔array, object↔object）且结构签名完全一致（每层子节点数目和类型都对应）
function getContainerInputParams(row) {
  const rowSig = getStructureSignature(row)
  return props.inputParams.filter(ip => {
    if (!ip.name) return false
    if (ip.type !== row.outType) return false
    // Body 入参带 structSig，要求深层结构完全一致
    if (ip.structSig) return ip.structSig === rowSig
    return true
  })
}

// 出站模式：为容器行构建级联选项
// 只显示匹配同类型（object/array）的入参变量，支持层级结构
function buildContainerCascaderOptions(row) {
  const matchedParams = getContainerInputParams(row)
  const bodyTreeRows = props.inboundBodyTreeRows || []
  const matchedNames = new Set(matchedParams.map(p => p.name))
  
  // 递归构建 body 参数的级联选项
  // 路径拼接与后端一致：父节点为 array 时用 [key]（如 list[0]），否则用 .key
  const buildBodyTree = (rows, parentPath = '', parentType = null) => {
    const result = []
    for (const r of rows) {
      const key = r.outName || ''
      if (!key) continue
      let fullPath
      if (parentPath === '') {
        fullPath = key
      } else if (parentType === 'array') {
        fullPath = parentPath + '[' + key + ']'
      } else {
        fullPath = parentPath + '.' + key
      }
      const fullName = 'body.' + fullPath
      const hasChildren = r.children && r.children.length > 0
      const isContainer = r.outType === 'object' || r.outType === 'array'
      const isMatchedContainer = isContainer && matchedNames.has(fullName)
      const isMatchedLeaf = !isContainer && matchedNames.has(fullName)

      if (isMatchedContainer) {
        // 匹配的容器节点 - 有值和子节点
        const children = hasChildren ? buildBodyTree(r.children, fullPath, r.outType) : []
        result.push({
          value: '{{' + fullName + '}}',
          label: key,
          children: children.length > 0 ? children : undefined
        })
      } else if (isMatchedLeaf) {
        // 叶子节点匹配
        result.push({
          value: '{{' + fullName + '}}',
          label: key
        })
      } else if (hasChildren) {
        // 容器节点但不匹配，继续向下查找（不带 value）
        const subChildren = buildBodyTree(r.children, fullPath, r.outType)
        if (subChildren.length > 0) {
          result.push({
            label: key,
            children: subChildren
          })
        }
      }
    }
    return result
  }

  // 按位置分组
  const byLocation = {}
  for (const p of matchedParams) {
    const loc = p.location || 'header'
    if (!byLocation[loc]) byLocation[loc] = []
    byLocation[loc].push(p)
  }

  const locationLabels = {
    header: 'Header',
    body: 'Body',
    query: 'Query',
    path: 'Path'
  }

  const result = []

  // body 参数：构建完整的树形结构
  if (matchedParams.some(p => p.location === 'body')) {
    const bodyChildren = buildBodyTree(bodyTreeRows)
    if (bodyChildren.length > 0) {
      result.push({
        label: locationLabels['body'],
        children: bodyChildren
      })
    }
  }

  // 其他位置参数
  for (const [loc, params] of Object.entries(byLocation)) {
    if (loc === 'body') continue
    const children = params.map(p => ({
      value: '{{' + p.name + '}}',
      label: p.key || (p.name || '').replace(/^.*\./, '')
    }))
    if (children.length > 0) {
      result.push({
        label: locationLabels[loc] || loc,
        children: children
      })
    }
  }

  return result
}

// 检测入参重名，生成带位置标签
const _dupInputNames = computed(() => {
  const counts = {}
  props.inputParams.forEach(p => {
    if (p.name) counts[p.name] = (counts[p.name] || 0) + 1
  })
  return new Set(Object.keys(counts).filter(k => counts[k] > 1))
})
function buildInputVarLabel(ip) {
  const base = `{{${ip.name}}}`
  if (_dupInputNames.value.has(ip.name)) {
    const locMap = { header: 'Header', body: 'Body', query: 'Query', path: 'Path' }
    const locLabel = locMap[ip.location] || ip.location
    return `${base} (${locLabel})`
  }
  return base
}

// ============ JSON 面板同步（面板交互逻辑在 JsonPanel 子组件中） ============
const jsonText = ref('')

// 防止循环同步的标志
let _syncingFromJson = false

// JsonPanel 校验通过后回调：应用到参数树
function onJsonApply(text) {
  if (!text || !text.trim()) {
    // 清空 JSON = 清空树（若正在渐进构建，先中止）
    _abortBuild()
    _syncingFromJson = true
    emit('update:modelValue', [])
    nextTick(() => { _syncingFromJson = false })
    return
  }
  applyJsonToTree(text)
}

// ============ 渐进式树构建（分支粒度：加载完一个分支展示一个分支） ============
// 大 JSON 一次全量构建 + 全量渲染会阻塞主线程导致页面卡死。
// 方案：
//   1. 同步构建最外层（顶层 key）并立即渲染，容器行标记 _skeleton 显示骨架占位；
//   2. 每个顶层容器分支为一个任务，每帧（~16ms）把一整个分支的子树同步递归构建完
//      并立即展示 —— "加载完一个分支展示一个分支"；
//   3. 分支过大（单帧行数预算耗尽）时暂停，剩余子容器压回队首下帧继续；
//   4. 构建期间不向父组件 emit，只更新本地树驱动渲染，避免每帧触发父页面整树重算
//      （旧实现每帧 emit 导致帧间隔被拉长，页面看起来"只出骨架不干活"）。
const _buildQueue = []          // 分支任务队列：[{ row, jsonValue }]（row 为 reactive 代理容器行）
const _building = ref(false)    // 是否正在渐进构建（工具栏提示）
let _buildTimer = null
let _buildCanceled = false
const _FRAME_ROW_BUDGET = 600   // 每帧最多生成的行数：小分支一帧完成，超大分支自动分帧
const _newContainerIds = []     // 构建过程中新建的容器行 _rowId：每帧批量写入折叠状态，保持"只展示收缩状态的最外层"

// 单个 JSON 值 -> 树形行（容器行 children 留空并标记 _skeleton，原始 JSON 值暂存于 __jsonValue 供后续构建）
// arrayChildParentId：仅当该行创建于数组递归且自身是容器时传入（= 外层数组行 id），
// 用于保持与旧实现的 ParentId 传播语义：对象递归的子层用容器行自身 id，数组递归的子层沿用外层数组行 id。
function createRowForValue(key, value, parentId, depth, arrayChildParentId) {
  const row = createDefaultRow()
  row._parentId = parentId
  row._depth = depth
  row.outName = key
  row._prevOutName = key
  if (Array.isArray(value)) {
    row.outType = 'array'
    row.children = []
    row._skeleton = true
    row.__jsonValue = value
    row._childParentId = arrayChildParentId !== undefined ? arrayChildParentId : row._rowId
  } else if (value !== null && typeof value === 'object') {
    row.outType = 'object'
    row.children = []
    row._skeleton = true
    row.__jsonValue = value
    row._childParentId = arrayChildParentId !== undefined ? arrayChildParentId : row._rowId
  } else {
    if (typeof value === 'number') {
      row.outType = Number.isInteger(value) ? 'int' : 'float'
      row.transform = String(value)
    } else if (typeof value === 'boolean') {
      row.outType = 'bool'
      row.transform = String(value)
    } else if (value === null || value === undefined) {
      row.outType = 'string'
      row.transform = 'null'
    } else {
      row.outType = 'string'
      row.transform = String(value)
    }
  }
  return row
}

// 构建某容器行的直接子层（数组元素以索引为名；对象按 key 生成）
// ParentId 语义与旧实现一致：子行 parentId = 当前容器行的"子层传参"（对象递归=自身id，数组递归=外层数组id）
function buildChildrenOf(row, jsonValue) {
  const children = []
  const childPid = row._childParentId !== undefined ? row._childParentId : row._rowId
  if (Array.isArray(jsonValue)) {
    jsonValue.forEach((item, idx) => {
      children.push(createRowForValue(String(idx), item, childPid, row._depth + 1, childPid))
    })
  } else {
    for (const [key, value] of Object.entries(jsonValue)) {
      children.push(createRowForValue(key, value, childPid, row._depth + 1))
    }
  }
  return children
}

// Phase 1：同步构建最外层（顶层 key 全部生成，容器行带骨架标记）
function buildTopLevelRows(obj) {
  const rows = []
  for (const [key, value] of Object.entries(obj)) {
    rows.push(createRowForValue(key, value, null, 0))
  }
  return rows
}

// 取消进行中的构建（不清 _localTree，由调用方决定后续处理）
function _cancelIncrementalBuild() {
  _buildCanceled = true
  if (_buildTimer) { clearTimeout(_buildTimer); _buildTimer = null }
  _buildQueue.length = 0
}

// 外部干预（如用户在构建中编辑了表格，modelValue 已被外部替换）→ 放弃本次构建，保留外部树
function _abortBuild() {
  _cancelIncrementalBuild()
  if (_localTree.value !== null) {
    // 构建中间态可能被用户编辑带出到 modelValue，清理 _skeleton/临时字段，避免出现"永远加载中"的骨架行
    const cleanup = (nodes) => {
      for (const n of nodes) {
        n._skeleton = false
        delete n.__jsonValue
        delete n._childParentId
        if (n.children && n.children.length) cleanup(n.children)
      }
    }
    cleanup(props.modelValue)
    _localTree.value = null
    _building.value = false
    _syncingFromJson = false
    emit('build-end')
  }
}

// 构建完成：清理标记、落盘完整树、恢复 props 驱动
function _finishBuild() {
  _cancelIncrementalBuild()
  const tree = _localTree.value
  if (tree === null) return
  // 清理暂存的原始 JSON 值（避免污染提交数据）
  const cleanup = (nodes) => {
    for (const n of nodes) {
      n._skeleton = false
      delete n.__jsonValue
      delete n._childParentId
      if (n.children && n.children.length) cleanup(n.children)
    }
  }
  cleanup(tree)
  _localTree.value = null
  invalidateStructureSigCache() // 构建期间缓存过"半成品"签名，整树落盘后必须失效重建
  emit('update:modelValue', tree)
  try {
    const obj = treeRowsToJsonObject(tree)
    jsonText.value = JSON.stringify(obj, null, 2)
  } catch { /* 忽略 */ }
  nextTick(() => {
    _syncingFromJson = false
    _building.value = false
    emit('build-end')
  })
}

// 分帧调度：每帧从队列取分支构建，直到队列清空
function _scheduleNextFrame() {
  if (_buildTimer || _buildCanceled) return
  _buildTimer = setTimeout(() => {
    _buildTimer = null
    _processBuildQueue()
  }, 16)
}

// 同步构建一个分支（或其剩余部分）的完整子树；显式栈 DFS，支持暂停/恢复。
// 返回 { paused, generated }：paused=true 表示本帧行数预算耗尽，剩余子容器已放入 pendingList。
function _buildBranch(task, pendingList, budget) {
  const stack = [{ row: task.row, jsonValue: task.jsonValue }]
  let generated = 0
  while (stack.length) {
    const { row, jsonValue } = stack.pop()
    if (jsonValue === undefined) { row._skeleton = false; continue }
    const children = buildChildrenOf(row, jsonValue)
    row.children = children
    row._skeleton = false
    delete row.__jsonValue
    generated += children.length
    // 子容器按逆序入栈，pop 时保持原始顺序（DFS 先深后广，保证"分支先完整再切下一个"）
    for (let i = children.length - 1; i >= 0; i--) {
      const c = children[i]
      if (c._skeleton) {
        stack.push({ row: c, jsonValue: c.__jsonValue })
        _newContainerIds.push(c._rowId) // 构建生成的新容器默认折叠（等展开父层时才按需展开）
      }
    }
    if (generated >= budget && stack.length) {
      // 本帧预算耗尽：剩余子容器按后续处理顺序压回队首（下帧继续该分支剩余部分）
      for (let i = stack.length - 1; i >= 0; i--) pendingList.push(stack[i])
      return { paused: true, generated }
    }
  }
  return { paused: false, generated }
}

function _processBuildQueue() {
  if (_buildCanceled) return
  if (_localTree.value === null) {
    _abortBuild()
    return
  }
  if (_buildQueue.length === 0) {
    _finishBuild()
    return
  }
  const pendingList = []
  let generated = 0
  // 每帧：完整构建一个分支后继续下一个，直到本帧累计生成行数达到预算或队列清空
  while (_buildQueue.length && generated < _FRAME_ROW_BUDGET) {
    const task = _buildQueue.shift()
    const r = _buildBranch(task, pendingList, _FRAME_ROW_BUDGET - generated)
    generated += r.generated
    if (r.paused) break // 该分支本帧未完成，剩余部分已在 pendingList，停止本帧
  }
  _buildQueue.unshift(...pendingList)
  // 本帧新建的容器行批量写入折叠状态（展开父层时这些分支仍保持收缩）
  if (_newContainerIds.length) {
    const m = { ...collapsedMap.value }
    for (const id of _newContainerIds) m[id] = true
    collapsedMap.value = m
    _newContainerIds.length = 0
  }
  // 构建期间的变更已直接落在 _localTree（reactive）上，无需 emit，父页面不被每帧打扰
  _scheduleNextFrame()
}

// JSON -> 树形参数（渐进式：先最外层，再按分支逐个补全；格式校验已由 JsonPanel 完成，这里保留防御）
function applyJsonToTree(text) {
  try {
    const parsed = JSON.parse(text)
    if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
      return
    }
    _cancelIncrementalBuild() // 取消上一次进行中的构建
    _buildCanceled = false    // 重置取消标记：本次是新构建，允许后续帧调度
    invalidateStructureSigCache() // 整树替换前失效签名缓存
    const topRows = buildTopLevelRows(parsed)
    _localTree.value = topRows
    _buildQueue.length = 0
    for (const row of topRows) {
      if (row._skeleton) _buildQueue.push({ row, jsonValue: row.__jsonValue })
    }
    // 渐进构建默认整体折叠：一开始只展示收缩状态的最外层。
    // 展开尚未构建完成的分支 → 显示骨架屏；展开已构建完成的分支 → 显示真实行。
    const collapseM = {}
    for (const id of collectContainerRowIds(topRows)) collapseM[id] = true
    collapsedMap.value = collapseM
    _newContainerIds.length = 0
    _syncingFromJson = true
    _building.value = true
    // 注意：构建期间不 emit（只更新本地树驱动渲染），构建完成时一次性 emit 完整树
    emit('build-start')
    if (_buildQueue.length === 0) {
      // 纯叶子顶层：无需渐进，立即完成
      _finishBuild()
    } else {
      _scheduleNextFrame()
    }
  } catch { /* 防御：忽略 */ }
}

onBeforeUnmount(() => {
  _cancelIncrementalBuild()
})

// 构建期间：props.modelValue 被外部替换（用户增删行 emit 新树 / 父页面加载新数据）→ 中止构建，保留外部树。
// 构建期间不 emit，故不能用"引用不等"作为中止信号，改由 watch 监听引用变化。
watch(() => props.modelValue, (newVal) => {
  if (_localTree.value !== null && newVal !== _localTree.value) {
    _abortBuild()
  }
})

// 树形参数 -> JSON 字符串
function treeRowsToJsonObject(rows) {
  const result = {}
  for (const row of rows) {
    const key = row.outName || ''
    if (!key) continue
    const type = row.outType || 'string'
    if (type === 'object') {
      result[key] = row.children ? treeRowsToJsonObject(row.children) : {}
    } else if (type === 'array') {
      result[key] = row.children ? treeRowsToJsonArray(row.children) : []
    } else {
      let val = row.transform || ''
      if (val) {
        try {
          if (['int', 'byte', 'short', 'long'].includes(type)) val = parseInt(val) || 0
          else if (['float', 'double', 'decimal'].includes(type)) val = parseFloat(val) || 0
          else if (type === 'bool') val = val === 'true' || val === true
        } catch { /* 保持字符串 */ }
      }
      result[key] = val
    }
  }
  return result
}

function treeRowsToJsonArray(children) {
  const arr = []
  const objItems = {}
  for (const child of children) {
    const key = child.outName || ''
    const type = child.outType || 'string'
    if (/^\d+$/.test(key)) {
      const idx = parseInt(key)
      let val
      if (type === 'object') val = child.children ? treeRowsToJsonObject(child.children) : {}
      else if (type === 'array') val = child.children ? treeRowsToJsonArray(child.children) : []
      else val = child.transform || ''
      while (arr.length <= idx) arr.push(undefined)
      arr[idx] = val
    } else {
      if (type === 'object') objItems[key] = child.children ? treeRowsToJsonObject(child.children) : {}
      else if (type === 'array') objItems[key] = child.children ? treeRowsToJsonArray(child.children) : []
      else objItems[key] = child.transform || ''
    }
  }
  if (Object.keys(objItems).length > 0) {
    arr.push(objItems)
  }
  return arr.filter(x => x !== undefined)
}

// ============ 实时同步：表格 -> JSON ============
let _treeSyncTimer = null
let _isFirstLoad = true
watch(() => props.modelValue, (newVal) => {
  // 首次有数据的加载：初始化 JSON 文本并默认折叠容器行（避免大树全量展开渲染卡顿）
  // 注意：组件挂载时 modelValue 通常为空数组（配置由父页面异步加载回填），
  // 空数据不消费首载标志，等真正数据到达再初始化，否则加载已有配置时首屏会全量展开渲染
  if (_isFirstLoad) {
    if (!newVal || newVal.length === 0) {
      jsonText.value = ''
      return // 保持首载标志，等待异步回填的真实数据
    }
    _isFirstLoad = false
    try {
      const obj = treeRowsToJsonObject(newVal)
      jsonText.value = JSON.stringify(obj, null, 2)
    } catch { /* 忽略 */ }
    // 有数据时默认折叠所有容器行，减少首屏渲染行数
    nextTick(() => collapseAllContainers())
    return
  }
  if (_syncingFromJson) return // 从 JSON 同步过来的，不反向回写
  // 防抖：避免编辑表格时每次按键都触发 tree→JSON 深度遍历
  // （jsonText 更新只影响 JsonPanel 子组件，不再触发整棵表格重渲染）
  clearTimeout(_treeSyncTimer)
  _treeSyncTimer = setTimeout(() => {
    try {
      const obj = treeRowsToJsonObject(newVal || [])
      const newText = JSON.stringify(obj, null, 2)
      // 仅当内容确实变化时才更新，避免光标跳动
      if (newText !== jsonText.value) {
        jsonText.value = newText
      }
    } catch { /* 忽略 */ }
  }, 300)
}, { deep: true, immediate: true })

// 供父页面在加载已有配置时，用保存的 JSON 字符串直接填充参数树，
// 同时把 JSON 输入框规整为标准缩进（{} 格式）显示
function loadJson(text) {
  if (!text) return
  // 解析 + 兼容历史脏数据：若解析结果仍是字符串（双重 JSON.stringify），再剥一层
  let obj = null
  try {
    let parsed = JSON.parse(text)
    if (typeof parsed === 'string') {
      try { parsed = JSON.parse(parsed) } catch { /* keep as string */ }
    }
    if (parsed && typeof parsed === 'object' && !Array.isArray(parsed)) obj = parsed
  } catch { /* 非合法 JSON，保持原样 */ }
  if (obj) {
    jsonText.value = JSON.stringify(obj, null, 2)
    // applyJsonToTree 需要能被解析为对象的 JSON 字符串，传单层 stringify
    applyJsonToTree(JSON.stringify(obj))
  } else {
    jsonText.value = text
    applyJsonToTree(text)
  }
}
defineExpose({ loadJson })
</script>

<style scoped lang="scss">
.body-param-tree {
  width: 100%;
}

/* ============ 参数树形表格 ============ */
.param-tree-table {
  margin-top: 8px;

  :deep(.object-row td) {
    background: rgba(64, 158, 255, 0.06);
    font-weight: 500;
  }
  :deep(.array-row td) {
    background: rgba(230, 162, 60, 0.06);
    font-weight: 500;
  }
}

.tree-toggle {
  cursor: pointer;
  color: #909399;
  font-size: 14px;
  transition: all 0.2s;

  &:hover {
    color: #409eff;
  }
}

.param-name-cell {
  display: flex;
  align-items: center;
  gap: 6px;
}

.type-tag {
  flex-shrink: 0;
  font-size: 11px;
  height: 22px;
  line-height: 20px;
  padding: 0 6px;
}

.type-cell {
  display: flex;
  align-items: center;
  gap: 4px;
}

.add-child-btn {
  flex-shrink: 0;
}

.leaf-cell {
  width: 100%;
}

.leaf-cell-wrapper {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;

  .var-cascader-wrapper {
    flex-shrink: 0;
    width: 140px;
  }

  .cascader-wrapper {
    flex-shrink: 0;
    display: inline-block;
  }
  
  /* ============ 彻底隐藏 el-cascader 所有选中视觉（小圆圈+路径高亮+实心圆点） ============ */
  /* 隐藏单选/多选圆圈外层容器 */
  :deep(.el-cascader-node__check) {
    display: none !important;
  }
  :deep(.el-cascader-node .el-radio) {
    display: none !important;
  }
  :deep(.el-cascader-node .el-radio__input) {
    display: none !important;
  }
  /* 隐藏 radio 内部实心/空心圆圈（关键：选中态后再次打开出现的小实心圆点） */
  :deep(.el-cascader-node .el-radio__inner) {
    display: none !important;
  }
  :deep(.el-cascader-node .el-checkbox) {
    display: none !important;
  }
  :deep(.el-cascader-node .el-checkbox__inner) {
    display: none !important;
  }
  /* 清除节点选中和激活路径高亮背景色、文字色 */
  :deep(.el-cascader-node.is-active),
  :deep(.el-cascader-node.in-active-path) {
    background-color: transparent !important;
    color: inherit !important;
    font-weight: inherit !important;
  }
  /* 清除节点悬停背景与选中背景冲突 */
  :deep(.el-cascader-node.is-active:hover),
  :deep(.el-cascader-node.in-active-path:hover) {
    background-color: var(--el-fill-color-light) !important;
  }
  /* 让整个节点可点击 */
  :deep(.el-cascader-node) {
    cursor: pointer;
  }

  :deep(.el-cascader-node__label) {
    display: block;
    width: 100%;
  }

  .global-select {
    flex-shrink: 0;
    width: 90px;
  }
}

/* 自定义级联菜单样式已移除，使用 el-cascader 原生样式 */

.parse-hint {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.4;
  color: #67c23a;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.parse-hint.warn {
  color: #f56c6c;
}

.table-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
  margin-top: 8px;
}

.footer-tip {
  font-size: 12px;
  color: #909399;
}

/* 渐进构建提示 */
.building-tip {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  color: #409eff;
}
.building-spinner {
  display: inline-block;
  width: 12px;
  height: 12px;
  border: 2px solid #b3d8ff;
  border-top-color: #409eff;
  border-radius: 50%;
  animation: building-spin 0.8s linear infinite;
}
@keyframes building-spin {
  to { transform: rotate(360deg); }
}

/* 骨架占位行 */
.skeleton-cell {
  padding: 6px 0;
  .el-skeleton {
    width: 100%;
  }
}

:deep(.input-error .el-input__wrapper) {
  box-shadow: 0 0 0 1px #f56c6c inset !important;
}

/* 容器行映射值输入框封死样式：灰底提示不可编辑 */
:deep(.container-locked .el-input__wrapper) {
  background-color: #f5f7fa;
  cursor: not-allowed;
}
:deep(.container-locked .el-input__inner) {
  color: #c0c4cc;
  font-style: italic;
}

/* 右键收缩菜单 */
.ctx-overlay {
  position: fixed;
  inset: 0;
  z-index: 3000;
}
.ctx-menu {
  position: fixed;
  z-index: 3001;
  margin: 0;
  padding: 4px 0;
  list-style: none;
  min-width: 120px;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.15);
}
.ctx-menu-item {
  padding: 8px 16px;
  font-size: 13px;
  cursor: pointer;
  color: #303133;
}
.ctx-menu-item:hover {
  background: #f5f7fa;
  color: #409eff;
}
</style>
