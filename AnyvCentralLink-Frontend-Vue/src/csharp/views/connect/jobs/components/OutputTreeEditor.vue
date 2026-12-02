<template>
  <div class="output-tree-editor">
    <!-- 工具栏 -->
    <div class="ot-toolbar">
      <el-radio-group v-model="viewMode" size="small">
        <el-radio-button value="tree">树形</el-radio-button>
        <el-radio-button value="text">文本</el-radio-button>
      </el-radio-group>

      <el-switch
        v-model="compact"
        active-text="压缩"
        inactive-text="展开"
        size="small"
        class="ot-compact-switch"
      />

      <el-button size="small" type="primary" text :icon="Plus" @click="addRoot">添加字段</el-button>
      <el-button size="small" text :icon="Upload" @click="openTextMode">编辑JSON</el-button>
      <span class="ot-tip">树形/文本双视图，压缩开关控制展示格式；叶子节点值将作为响应字段存储</span>
    </div>

    <!-- 树形视图 -->
    <div v-if="viewMode === 'tree'" class="ot-tree-view">
      <el-empty
        v-if="Object.keys(treeData).length === 0"
        description="暂无出参字段，可从测试响应自动填充、或点击「添加字段」手动配置"
        :image-size="60"
      />
      <el-tree
        v-else
        ref="treeRef"
        :data="treeNodes"
        node-key="id"
        :default-expand-all="!compact"
        :expand-on-click-node="false"
        :props="{ children: 'children', label: 'key' }"
      >
        <template #default="{ data }">
          <div class="ot-node">
            <span class="ot-key" :title="data.path">{{ data.key }}</span>
            <el-tag
              v-if="data.type === 'object'"
              size="small"
              type="primary"
              effect="plain"
            >object</el-tag>
            <el-tag
              v-else-if="data.type === 'array'"
              size="small"
              type="warning"
              effect="plain"
            >array</el-tag>
            <span v-if="data.type !== 'object' && data.type !== 'array'" class="ot-value" :title="data.value">
              {{ data.value }}
            </span>
            <span class="ot-path" :title="data.path">{{ data.path }}</span>
            <span class="ot-actions">
              <el-button
                v-if="data.type === 'object' || data.type === 'array'"
                size="small"
                text
                type="primary"
                icon="plus"
                @click.stop="addChild(data)"
                title="添加子节点"
              />
              <el-button
                size="small"
                text
                icon="edit"
                @click.stop="editNode(data)"
                title="编辑"
              />
              <el-button
                size="small"
                text
                icon="delete"
                type="danger"
                @click.stop="removeNode(data)"
                title="删除"
              />
            </span>
          </div>
        </template>
      </el-tree>
    </div>

    <!-- 文本视图 -->
    <div v-else class="ot-text-view">
      <el-input
        v-model="textModel"
        type="textarea"
        :rows="16"
        class="ot-textarea"
        placeholder='{
  "code": 0,
  "data": {
    "userId": "1001"
  }
}'
      />
      <div v-if="textError" class="ot-text-error">
        <el-icon><WarningFilled /></el-icon>
        <span>{{ textError }}</span>
      </div>
      <div class="ot-text-footer">
        <el-button size="small" text @click="resetText">重置</el-button>
        <span class="ot-text-hint">压缩开关关闭时显示缩进格式，打开时显示紧凑格式；编辑即时生效</span>
      </div>
    </div>

    <!-- 添加/编辑字段对话框 -->
    <el-dialog v-model="dialogVisible" :title="dialogTitle" width="480px" append-to-body>
      <el-form :model="dialogForm" label-width="80px">
        <el-form-item label="字段名" prop="key">
          <el-input v-model="dialogForm.key" placeholder="如 userId" />
        </el-form-item>
        <el-form-item label="类型" prop="type">
          <el-select v-model="dialogForm.type" style="width: 100%">
            <el-option label="string" value="string" />
            <el-option label="number" value="number" />
            <el-option label="boolean" value="boolean" />
            <el-option label="object" value="object" />
            <el-option label="array" value="array" />
          </el-select>
        </el-form-item>
        <el-form-item v-if="dialogForm.type !== 'object' && dialogForm.type !== 'array'" label="值" prop="value">
          <el-input v-model="dialogForm.value" placeholder="叶子节点值（将存储到 GlobalProperties）" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmDialog">确定</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { Plus, Upload, WarningFilled } from '@element-plus/icons-vue'

const props = defineProps({
  // 纯值 JSON 对象树，如 { code: 0, data: { userId: '1001' } }
  modelValue: {
    type: Object,
    default: () => ({})
  }
})
const emit = defineEmits(['update:modelValue'])

// ============ 视图状态 ============
const viewMode = ref('tree') // 'tree' | 'text'
const compact = ref(false)  // false=展开(格式化)，true=压缩(紧凑)

// ============ 树形视图 ============
let idSeq = 0
function genId() { return 'ot_' + Date.now() + '_' + (idSeq++) }

// 对象树 -> el-tree 节点数组（叶子存 path/value，容器存 children）
function objectToNodes(obj, prefix = '') {
  if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return []
  return Object.keys(obj).map(k => {
    const v = obj[k]
    const path = prefix ? `${prefix}.${k}` : k
    if (v !== null && typeof v === 'object') {
      return {
        id: genId(),
        key: k,
        path,
        type: Array.isArray(v) ? 'array' : 'object',
        value: '',
        children: objectToNodes(v, path)
      }
    }
    return {
      id: genId(),
      key: k,
      path,
      type: typeof v === 'number' ? 'number' : (typeof v === 'boolean' ? 'boolean' : 'string'),
      value: v === null || v === undefined ? '' : String(v),
      children: []
    }
  })
}

const treeNodes = computed(() => objectToNodes(props.modelValue))
const treeData = computed(() => props.modelValue)

// 应用新对象
function applyObject(newObj) {
  emit('update:modelValue', newObj)
}



// ============ 对话框操作 ============
const dialogVisible = ref(false)
const dialogTitle = ref('添加字段')
const dialogForm = reactive({ key: '', type: 'string', value: '' })
let editingNode = null   // 编辑中的节点
let addParentPath = ''   // 添加子节点时的父节点路径

function resetForm() {
  dialogForm.key = ''
  dialogForm.type = 'string'
  dialogForm.value = ''
  editingNode = null
  addParentPath = ''
}

function addRoot() {
  dialogTitle.value = '添加根字段'
  resetForm()
  dialogVisible.value = true
}

function addChild(node) {
  dialogTitle.value = `添加子字段（${node.path}）`
  resetForm()
  addParentPath = node.path
  dialogVisible.value = true
}

function editNode(node) {
  dialogTitle.value = `编辑字段：${node.path}`
  editingNode = node
  dialogForm.key = node.key
  dialogForm.type = node.type
  dialogForm.value = node.type === 'object' || node.type === 'array' ? '' : node.value
  dialogVisible.value = true
}

// 把字符串值按类型转为真实值
function valueToType(type, raw) {
  if (type === 'number') { const n = Number(raw); return isNaN(n) ? 0 : n }
  if (type === 'boolean') return raw === 'true' || raw === true
  if (type === 'object') return {}
  if (type === 'array') return []
  return raw
}

function confirmDialog() {
  if (!dialogForm.key) return
  const newObj = JSON.parse(JSON.stringify(props.modelValue))
  const value = valueToType(dialogForm.type, dialogForm.value)

  if (editingNode) {
    // 编辑：先删旧 key，再在父对象下写新 key
    const parent = getParentObject(newObj, editingNode.path)
    if (parent && typeof parent === 'object') {
      delete parent[editingNode.key]
      parent[dialogForm.key] = value
    }
    applyObject(newObj)
  } else if (addParentPath) {
    // 添加子节点
    const parentObj = getObjectByPath(newObj, addParentPath)
    if (parentObj && typeof parentObj === 'object') {
      parentObj[dialogForm.key] = value
    }
    applyObject(newObj)
  } else {
    // 添加根节点
    newObj[dialogForm.key] = value
    applyObject(newObj)
  }
  dialogVisible.value = false
  resetForm()
}

// 按路径获取父对象（去掉最后一段）
function getParentObject(obj, path) {
  if (!path) return obj
  const parts = path.split('.')
  let cur = obj
  for (let i = 0; i < parts.length - 1; i++) {
    cur = cur[parts[i]]
    if (!cur || typeof cur !== 'object') return null
  }
  return cur
}

// 按路径获取对象本身
function getObjectByPath(obj, path) {
  if (!path) return obj
  const parts = path.split('.')
  let cur = obj
  for (const p of parts) {
    cur = cur[p]
    if (!cur || typeof cur !== 'object') return null
  }
  return cur
}

function removeNode(node) {
  const { proxy } = getCurrentInstance()
  proxy.$confirm(`确定删除"${node.path}"吗？`, '删除确认', { type: 'warning' }).then(() => {
    const newObj = JSON.parse(JSON.stringify(props.modelValue))
    const parent = getParentObject(newObj, node.path)
    if (parent && typeof parent === 'object') {
      delete parent[node.key]
    }
    applyObject(newObj)
    proxy.$modal.msgSuccess('已删除')
  }).catch(() => {})
}

// ============ 文本视图 ============
// 文本与树形共享同一个 modelValue（纯 JSON 对象），二者始终保持一致
const textError = ref('')

// 文本编辑框直接读写 modelValue：get 序列化、set 解析后回写
// 这样无论树形还是文本，显示/编辑的都是同一份数据
const textModel = computed({
  get() {
    return JSON.stringify(props.modelValue, null, compact.value ? 0 : 2)
  },
  set(val) {
    textError.value = ''
    if (!val || !val.trim()) {
      applyObject({})
      return
    }
    try {
      const parsed = JSON.parse(val)
      if (typeof parsed !== 'object' || parsed === null || Array.isArray(parsed)) {
        textError.value = 'JSON 必须是对象（{...}），不能是数组或基本类型'
        return
      }
      applyObject(parsed)
    } catch (e) {
      textError.value = 'JSON 格式错误：' + e.message
    }
  }
})

function openTextMode() {
  textError.value = ''
  viewMode.value = 'text'
}

function resetText() {
  textError.value = ''
}

// 树实例
const treeRef = ref(null)

// 压缩开关：true=折叠所有容器（紧凑），false=全部展开
// 文本模式下 textModel 是 computed，依赖 compact，会自动重算，无需手动刷新
watch(compact, (val) => {
  if (viewMode.value === 'text') return
  // 树形视图：动态展开/折叠所有节点
  nextTick(() => {
    const tree = treeRef.value
    if (!tree) return
    const nodes = tree.store?.nodesMap
    if (!nodes) return
    Object.values(nodes).forEach(n => {
      if (n.childNodes && n.childNodes.length > 0) {
        n.expanded = !val
      }
    })
  })
})
</script>

<style scoped lang="scss">
.output-tree-editor {
  border: 1px solid #dcdfe6;
  border-radius: 4px;
  padding: 12px;
  background: #fff;

  .ot-toolbar {
    display: flex;
    align-items: center;
    gap: 12px;
    margin-bottom: 12px;
    flex-wrap: wrap;

    .ot-compact-switch {
      :deep(.el-switch__label) {
        font-size: 12px;
      }
    }

    .ot-tip {
      color: #909399;
      font-size: 12px;
    }
  }

  .ot-tree-view {
    min-height: 100px;

    :deep(.el-tree-node__content) {
      height: auto;
      padding: 4px 0;
    }
  }

  .ot-node {
    display: flex;
    align-items: center;
    gap: 8px;
    flex: 1;
    padding: 2px 8px;
    border-radius: 4px;
    flex-wrap: wrap;

    &:hover {
      background: #f5f7fa;

      .ot-actions {
        opacity: 1;
      }
    }

    .ot-key {
      font-weight: 600;
      color: #303133;
      font-family: 'Consolas', 'Monaco', monospace;
      min-width: 30px;
    }

    .ot-value {
      color: #67c23a;
      font-size: 12px;
      font-family: 'Consolas', 'Monaco', monospace;
      max-width: 220px;
      overflow: hidden;
      text-overflow: ellipsis;
      white-space: nowrap;
    }

    .ot-path {
      color: #909399;
      font-size: 11px;
      font-family: 'Consolas', 'Monaco', monospace;
    }

    .ot-actions {
      margin-left: auto;
      opacity: 0;
      transition: opacity 0.2s;
      display: flex;
      gap: 2px;
      flex-shrink: 0;
    }
  }

  .ot-text-view {
    .ot-textarea {
      :deep(.el-textarea__inner) {
        font-family: 'Consolas', 'Monaco', 'Courier New', monospace;
        font-size: 13px;
        line-height: 1.6;
      }
    }

    .ot-text-error {
      margin-top: 8px;
      color: #f56c6c;
      font-size: 12px;
      display: flex;
      align-items: center;
      gap: 6px;
    }

    .ot-text-footer {
      margin-top: 8px;
      display: flex;
      align-items: center;
      gap: 8px;

      .ot-text-hint {
        color: #909399;
        font-size: 12px;
      }
    }
  }
}
</style>
