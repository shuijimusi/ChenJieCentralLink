<template>
  <div class="param-tree-editor">
    <div class="tree-toolbar">
      <el-button type="primary" text icon="plus" @click="handleAddRoot">添加根参数</el-button>
      <el-button type="primary" text icon="upload" @click="openJsonEditor">导入JSON</el-button>
      <el-button
        v-if="showAlias"
        type="warning"
        text
        icon="refresh"
        @click="$emit('syncFromStep2')"
      >
        从步骤2同步
      </el-button>
    </div>

    <div class="tree-container" v-if="treeData.length > 0">
      <el-tree
        :data="treeData"
        node-key="id"
        default-expand-all
        :expand-on-click-node="false"
        :props="{ children: 'children', label: 'key' }"
      >
        <template #default="{ data }">
          <div class="tree-node-content">
            <span class="node-key">{{ data.key || '(未命名)' }}</span>
            <el-tag :type="typeTagMap[data.type] || 'info'" size="small" effect="plain">
              {{ data.type || 'string' }}
            </el-tag>
            <el-tag v-if="data.required" type="danger" size="small" effect="plain">必填</el-tag>
            <span v-if="showAlias && data.alias" class="node-alias">
              <el-icon><ArrowRight /></el-icon>
              <span class="alias-text">{{ data.alias }}</span>
            </span>
            <span
              v-if="data.description"
              class="node-desc"
              :title="data.description"
            >
              {{ data.description }}
            </span>
            <span
              v-if="!hideDefaultValue && data.defaultValue !== undefined && data.defaultValue !== ''"
              class="node-default"
            >
              默认: {{ data.defaultValue }}
            </span>
            <span class="node-actions">
              <el-button
                v-if="canHaveChildren(data.type)"
                size="small"
                text
                type="primary"
                icon="plus"
                @click.stop="handleAddChild(data)"
                title="添加子节点"
              />
              <el-button
                size="small"
                text
                icon="edit"
                @click.stop="handleEdit(data)"
                title="编辑"
              />
              <el-button
                size="small"
                text
                icon="delete"
                type="danger"
                @click.stop="handleDelete(data)"
                title="删除"
              />
            </span>
          </div>
        </template>
      </el-tree>
    </div>
    <el-empty v-else description="暂无参数，请添加或导入JSON" :image-size="60" />

    <!-- 添加/编辑参数对话框 -->
    <el-dialog
      v-model="dialogVisible"
      :title="dialogTitle"
      width="500px"
      append-to-body
      @close="resetDialogForm"
    >
      <el-form
        ref="dialogFormRef"
        :model="dialogForm"
        label-width="80px"
      >
        <el-form-item
          label="参数名"
          prop="key"
          :rules="[{ required: true, message: '请输入参数名', trigger: 'blur' }]"
        >
          <el-input v-model="dialogForm.key" placeholder="请输入参数名" />
        </el-form-item>
        <el-form-item label="类型" prop="type">
          <el-select v-model="dialogForm.type" placeholder="请选择类型" style="width: 100%">
            <el-option label="string" value="string" />
            <el-option label="number" value="number" />
            <el-option label="boolean" value="boolean" />
            <el-option label="object" value="object" />
            <el-option label="array" value="array" />
          </el-select>
        </el-form-item>
        <el-form-item label="是否必填">
          <el-switch v-model="dialogForm.required" />
        </el-form-item>
        <el-form-item label="描述">
          <el-input v-model="dialogForm.description" placeholder="请输入描述" />
        </el-form-item>
        <el-form-item v-if="!hideDefaultValue" label="默认值">
          <el-input v-model="dialogForm.defaultValue" placeholder="请输入默认值" />
        </el-form-item>
        <el-form-item v-if="showAlias" label="别名">
          <el-input
            v-model="dialogForm.alias"
            placeholder="请输入别名（如 employeeId）"
          />
          <div class="form-item-tip">设置别名后，连接器出参将显示别名而非原始参数名</div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleDialogConfirm">确定</el-button>
      </template>
    </el-dialog>

    <!-- 编辑JSON对话框 -->
    <el-dialog
      v-model="importDialogVisible"
      title="编辑JSON"
      width="700px"
      append-to-body
      @close="importJsonText = ''"
    >
      <el-alert
        title="树结构 JSON：数组每个元素含 key(名称)/type(类型)/description(描述)，入参还可含 defaultValue(默认值)、children(子节点)。也可粘贴旧版纯值对象 JSON 自动兼容。"
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 12px"
      />
      <el-input
        v-model="importJsonText"
        type="textarea"
        :rows="16"
        placeholder='[
  {
    "key": "userId",
    "type": "string",
    "description": "用户ID",
    "defaultValue": "admin"
  },
  {
    "key": "age",
    "type": "number",
    "description": "年龄",
    "defaultValue": "25"
  },
  {
    "key": "address",
    "type": "object",
    "description": "地址",
    "children": [
      { "key": "city", "type": "string", "description": "城市", "defaultValue": "北京" }
    ]
  }
]'
        style="font-family: 'Consolas', 'Monaco', monospace; font-size: 13px"
      />
      <div v-if="jsonParseError" style="margin-top: 8px">
        <el-alert :title="jsonParseError" type="error" :closable="false" show-icon />
      </div>
      <div style="margin-top: 8px; color: #909399; font-size: 12px">
        提示：type 支持 string/number/boolean/object/array；object/array 用 children 嵌套子节点；出参场景不含 defaultValue。
      </div>
      <template #footer>
        <el-button @click="importDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="handleImportJson">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { ArrowRight } from '@element-plus/icons-vue'

const props = defineProps({
  modelValue: {
    type: Array,
    default: () => []
  },
  // 是否显示别名字段（步骤3使用）
  showAlias: {
    type: Boolean,
    default: false
  },
  // true=隐藏"默认值"编辑与节点展示（出参场景使用）
  hideDefaultValue: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['update:modelValue', 'syncFromStep2'])

// 类型对应的 el-tag 颜色
const typeTagMap = {
  string: 'success',
  number: 'warning',
  boolean: 'info',
  object: 'primary',
  array: 'danger'
}

// 可以拥有子节点的类型
function canHaveChildren(type) {
  return type === 'object' || type === 'array'
}

// 生成唯一ID
let idCounter = 0
function generateId() {
  return 'param_' + Date.now() + '_' + (idCounter++)
}

// 创建新节点
function createNode(key = '') {
  return {
    id: generateId(),
    key,
    type: 'string',
    required: false,
    description: '',
    defaultValue: '',
    alias: '',
    children: []
  }
}

// 当前树数据（从 modelValue 计算）
const treeData = computed({
  get: () => props.modelValue,
  set: (val) => emit('update:modelValue', val)
})

// ============ 对话框相关 ============
const dialogVisible = ref(false)
const dialogTitle = ref('添加参数')
const dialogFormRef = ref(null)
const editingNode = ref(null) // 正在编辑的节点
const parentNode = ref(null)  // 添加子节点时的父节点

const dialogForm = reactive({
  key: '',
  type: 'string',
  required: false,
  description: '',
  defaultValue: '',
  alias: ''
})

function resetDialogForm() {
  dialogForm.key = ''
  dialogForm.type = 'string'
  dialogForm.required = false
  dialogForm.description = ''
  dialogForm.defaultValue = ''
  dialogForm.alias = ''
  editingNode.value = null
  parentNode.value = null
  dialogFormRef.value?.resetFields()
}

// 在树中查找节点（深度优先）
function findNode(tree, id) {
  for (const node of tree) {
    if (node.id === id) return node
    if (node.children && node.children.length > 0) {
      const found = findNode(node.children, id)
      if (found) return found
    }
  }
  return null
}

// 在树中查找父节点
function findParent(tree, id, parent = null) {
  for (const node of tree) {
    if (node.id === id) return { parent, index: tree.indexOf(node) }
    if (node.children && node.children.length > 0) {
      const found = findParent(node.children, id, node)
      if (found) return found
    }
  }
  return null
}

// 添加根节点
function handleAddRoot() {
  dialogTitle.value = '添加根参数'
  resetDialogForm()
  dialogVisible.value = true
}

// 添加子节点
function handleAddChild(parentData) {
  dialogTitle.value = `添加子参数（父节点: ${parentData.key || '(未命名)'}）`
  resetDialogForm()
  parentNode.value = parentData
  dialogVisible.value = true
}

// 编辑节点
function handleEdit(data) {
  dialogTitle.value = `编辑参数: ${data.key || '(未命名)'}`
  editingNode.value = data
  dialogForm.key = data.key
  dialogForm.type = data.type
  dialogForm.required = data.required
  dialogForm.description = data.description
  dialogForm.defaultValue = data.defaultValue
  dialogForm.alias = data.alias || ''
  dialogVisible.value = true
}

// 确认对话框
function handleDialogConfirm() {
  dialogFormRef.value?.validate((valid) => {
    if (!valid) return

    const newTree = JSON.parse(JSON.stringify(treeData.value))

    if (editingNode.value) {
      // 编辑模式：更新节点
      const node = findNode(newTree, editingNode.value.id)
      if (node) {
        // 如果类型从 object/array 改为其他，清空子节点
        if (!canHaveChildren(dialogForm.type) && node.children && node.children.length > 0) {
          node.children = []
        }
        node.key = dialogForm.key
        node.type = dialogForm.type
        node.required = dialogForm.required
        node.description = dialogForm.description
        node.defaultValue = dialogForm.defaultValue
        node.alias = dialogForm.alias
      }
    } else if (parentNode.value) {
      // 添加子节点
      const node = findNode(newTree, parentNode.value.id)
      if (node) {
        if (!node.children) node.children = []
        node.children.push({
          ...createNode(dialogForm.key),
          type: dialogForm.type,
          required: dialogForm.required,
          description: dialogForm.description,
          defaultValue: dialogForm.defaultValue,
          alias: dialogForm.alias
        })
      }
    } else {
      // 添加根节点
      newTree.push({
        ...createNode(dialogForm.key),
        type: dialogForm.type,
        required: dialogForm.required,
        description: dialogForm.description,
        defaultValue: dialogForm.defaultValue,
        alias: dialogForm.alias
      })
    }

    emit('update:modelValue', newTree)
    dialogVisible.value = false
    resetDialogForm()
  })
}

// 删除节点
function handleDelete(data) {
  const { proxy } = getCurrentInstance()
  const hasChildren = data.children && data.children.length > 0
  const msg = hasChildren
    ? `确定删除"${data.key || '(未命名)'}"及其所有子节点吗？`
    : `确定删除"${data.key || '(未命名)'}"吗？`

  proxy.$confirm(msg, '删除确认', { type: 'warning' }).then(() => {
    const newTree = JSON.parse(JSON.stringify(treeData.value))
    const result = findParent(newTree, data.id)
    if (result) {
      result.parent ? result.parent.children.splice(result.index, 1) : newTree.splice(result.index, 1)
    }
    emit('update:modelValue', newTree)
    proxy.$modal.msgSuccess('删除成功')
  }).catch(() => {})
}

// ============ JSON导入/编辑相关 ============
const importDialogVisible = ref(false)
const importJsonText = ref('')
const jsonParseError = ref('')

// 打开JSON编辑器：将当前树数据转为【树结构 JSON】显示（含 key/type/description/defaultValue/children）
function openJsonEditor() {
  jsonParseError.value = ''
  importJsonText.value = treeData.value.length > 0
    ? exportTreeStructure(treeData.value)
    : ''
  importDialogVisible.value = true
}

// 树节点 → 树结构 JSON（保留全部字段，便于导入导出复用）
function exportTreeStructure(nodes) {
  const mapNode = (node) => {
    const item = {
      key: node.key,
      type: node.type || 'string',
      description: node.description || ''
    }
    if (!hideDefaultValue.value) {
      item.defaultValue = node.defaultValue || ''
    }
    if (node.required) item.required = true
    if (node.children && node.children.length > 0) {
      item.children = node.children.map(mapNode)
    }
    return item
  }
  return JSON.stringify(nodes.map(mapNode), null, 2)
}

// 树结构 JSON → 树节点
function structureToTreeNodes(arr) {
  const mapNode = (item) => {
    const node = createNode(item.key || '')
    node.type = item.type || 'string'
    node.description = item.description || ''
    if (!hideDefaultValue.value) {
      node.defaultValue = item.defaultValue || ''
    }
    node.required = !!item.required
    if (item.children && Array.isArray(item.children) && item.children.length > 0) {
      node.children = item.children.map(mapNode)
    }
    return node
  }
  return arr.map(mapNode)
}

// 树节点 → JSON 对象
function treeToJson(nodes) {
  const result = {}
  for (const node of nodes) {
    result[node.key] = nodeToJsonValue(node)
  }
  return JSON.stringify(result, null, 2)
}

// 单个节点 → JSON 值
function nodeToJsonValue(node) {
  switch (node.type) {
    case 'string':
      return node.defaultValue || 'string'
    case 'number':
      return node.defaultValue ? Number(node.defaultValue) : 0
    case 'boolean':
      return node.defaultValue === 'true'
    case 'object': {
      const obj = {}
      for (const child of (node.children || [])) {
        obj[child.key] = nodeToJsonValue(child)
      }
      return obj
    }
    case 'array': {
      if (node.children && node.children.length > 0) {
        // 单个 items 子节点 → 简单类型数组
        if (node.children.length === 1 && node.children[0].key === 'items') {
          return [nodeToJsonValue(node.children[0])]
        }
        // 多个子节点 → 对象数组
        const obj = {}
        for (const child of node.children) {
          obj[child.key] = nodeToJsonValue(child)
        }
        return [obj]
      }
      return []
    }
    default:
      return node.defaultValue || ''
  }
}

function handleImportJson() {
  jsonParseError.value = ''

  if (!importJsonText.value.trim()) {
    // 清空树数据
    emit('update:modelValue', [])
    importDialogVisible.value = false
    const { proxy } = getCurrentInstance()
    proxy.$modal.msgSuccess('已清空参数树')
    return
  }

  try {
    const parsed = JSON.parse(importJsonText.value)
    let nodes = []
    if (Array.isArray(parsed)) {
      // 树结构 JSON 数组（含 key/type/description/defaultValue/children）
      nodes = structureToTreeNodes(parsed)
    } else if (typeof parsed === 'object' && parsed !== null) {
      // 兼容旧版拍平纯值 JSON 对象
      nodes = jsonToTreeNodes(parsed)
    } else {
      jsonParseError.value = 'JSON 必须是节点数组（[ ... ]）或对象（{ ... }）'
      return
    }
    emit('update:modelValue', nodes)
    importDialogVisible.value = false
    importJsonText.value = ''
    const { proxy } = getCurrentInstance()
    proxy.$modal.msgSuccess('保存成功，参数树已同步更新')
  } catch (e) {
    jsonParseError.value = 'JSON 格式错误: ' + e.message
  }
}

// JSON 转树节点
function jsonToTreeNodes(obj) {
  const nodes = []
  for (const [key, value] of Object.entries(obj)) {
    const node = createNode(key)
    if (typeof value === 'string') {
      node.type = 'string'
      if (value) node.defaultValue = value
    } else if (typeof value === 'number') {
      node.type = 'number'
      node.defaultValue = String(value)
    } else if (typeof value === 'boolean') {
      node.type = 'boolean'
      node.defaultValue = String(value)
    } else if (Array.isArray(value)) {
      node.type = 'array'
      if (value.length > 0 && typeof value[0] === 'object' && !Array.isArray(value[0])) {
        // 对象数组
        node.children = jsonToTreeNodes(value[0])
      } else if (value.length > 0) {
        // 基本类型数组
        const itemNode = createNode('items')
        itemNode.type = typeof value[0]
        if (typeof value[0] !== 'object') {
          itemNode.defaultValue = String(value[0])
        }
        node.children = [itemNode]
      }
    } else if (typeof value === 'object' && value !== null) {
      node.type = 'object'
      node.children = jsonToTreeNodes(value)
    } else if (value === null) {
      node.type = 'string'
      node.defaultValue = 'null'
    }
    nodes.push(node)
  }
  return nodes
}
</script>

<style scoped lang="scss">
.param-tree-editor {
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  padding: 12px;
  min-height: 200px;
  background: #fff;
}

.tree-toolbar {
  display: flex;
  gap: 8px;
  margin-bottom: 12px;
  padding-bottom: 12px;
  border-bottom: 1px solid #ebeef5;
}

.tree-container {
  min-height: 100px;

  :deep(.el-tree-node__content) {
    height: auto;
    padding: 4px 0;
  }
}

.tree-node-content {
  display: flex;
  align-items: center;
  gap: 8px;
  flex: 1;
  padding: 4px 8px;
  border-radius: 4px;
  flex-wrap: wrap;

  &:hover {
    background: #f5f7fa;

    .node-actions {
      opacity: 1;
    }
  }

  .node-key {
    font-weight: 600;
    color: #303133;
    font-family: 'Consolas', 'Monaco', monospace;
    min-width: 40px;
  }

  .node-alias {
    display: flex;
    align-items: center;
    gap: 4px;
    color: #e6a23c;
    font-size: 12px;

    .alias-text {
      font-weight: 500;
      font-family: 'Consolas', 'Monaco', monospace;
    }
  }

  .node-desc {
    color: #909399;
    font-size: 12px;
    max-width: 200px;
    overflow: hidden;
    text-overflow: ellipsis;
    white-space: nowrap;
  }

  .node-default {
    color: #b0b3bb;
    font-size: 11px;
    font-family: 'Consolas', 'Monaco', monospace;
  }

  .node-actions {
    margin-left: auto;
    opacity: 0;
    transition: opacity 0.2s;
    display: flex;
    gap: 2px;
    flex-shrink: 0;
  }
}

.form-item-tip {
  font-size: 12px;
  color: #909399;
  margin-top: 4px;
}
</style>
