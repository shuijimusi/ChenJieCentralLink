<template>
  <div class="app-container">
    <div class="pc-head">
      <div>
        <h2 class="pc-title">平台配置</h2>
        <p class="pc-sub">
          维护连接器可选的「平台 → 子产品 → 版本」三级目录。这里配什么，连接器的新建、编辑、批量归类下拉框里就能选什么。
        </p>
      </div>
      <div class="pc-head-right">
        <el-button circle icon="refresh" title="刷新" @click="loadTree" />
        <el-button type="primary" icon="plus" @click="openAddPlatform">新增平台</el-button>
      </div>
    </div>

    <el-table
      v-loading="loading"
      :data="rows"
      row-key="rowKey"
      :tree-props="{ children: 'children' }"
      :row-class-name="rowClass"
      :default-expand-all="treeExpanded"
      border
    >
      <el-table-column label="名称" min-width="240">
        <template #default="{ row }">
          <span :class="nameClass(row.nodeType)">{{ row.name }}</span>
        </template>
      </el-table-column>

      <el-table-column label="层级" width="90" align="center">
        <template #default="{ row }">
          <el-tag :type="levelMeta(row.nodeType).tag" effect="plain" size="small">
            {{ levelMeta(row.nodeType).label }}
          </el-tag>
        </template>
      </el-table-column>

      <el-table-column label="下级数量" width="96" align="center">
        <template #default="{ row }">
          <span v-if="row.children">{{ row.children.length }}</span>
          <span v-else class="pc-muted">—</span>
        </template>
      </el-table-column>

      <el-table-column prop="orderNum" label="排序" width="76" align="center" />

      <el-table-column label="状态" width="88" align="center">
        <template #default="{ row }">
          <el-tag :type="row.status === 0 ? 'success' : 'info'" size="small">
            {{ row.status === 0 ? '启用' : '停用' }}
          </el-tag>
        </template>
      </el-table-column>

      <el-table-column prop="remark" label="备注" min-width="150" show-overflow-tooltip />

      <el-table-column label="操作" width="240" align="right" fixed="right">
        <template #default="{ row }">
          <el-button
            v-if="row.nodeType === 'platform'"
            link
            type="primary"
            icon="plus"
            @click="openAddSub(row)"
          >
            子产品
          </el-button>
          <el-button
            v-else-if="row.nodeType === 'sub'"
            link
            type="primary"
            icon="plus"
            @click="openAddVersion(row)"
          >
            版本
          </el-button>
          <el-button link type="primary" icon="edit" @click="openEdit(row)">编辑</el-button>
          <el-button link type="danger" icon="delete" @click="handleRemove(row)">删除</el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-dialog v-model="open" :title="dialogTitle" width="470px" append-to-body @closed="resetForm">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
        <el-form-item v-if="formType === 'sub'" label="所属平台">
          <el-input :model-value="form.platformName" disabled />
        </el-form-item>

        <template v-if="formType === 'version'">
          <el-form-item label="所属平台">
            <el-input :model-value="form.platformName" disabled />
          </el-form-item>
          <el-form-item label="所属子产品">
            <el-input :model-value="form.subProductName" disabled />
          </el-form-item>
        </template>

        <el-form-item :label="nameLabel" prop="name">
          <el-input v-model="form.name" maxlength="100" show-word-limit :placeholder="namePlaceholder" />
        </el-form-item>

        <el-form-item label="排序" prop="orderNum">
          <el-input-number v-model="form.orderNum" :min="0" :max="9999" controls-position="right" style="width: 140px" />
          <span class="pc-tip">数字小的排前面</span>
        </el-form-item>

        <el-form-item label="状态">
          <el-radio-group v-model="form.status">
            <el-radio :value="0">启用</el-radio>
            <el-radio :value="1">停用</el-radio>
          </el-radio-group>
          <div class="pc-tip pc-tip-block">停用后不出现在下拉候选里，已有连接器不受影响</div>
        </el-form-item>

        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="500" show-word-limit />
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="open = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="ConnectPlatform">
import { computed, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import {
  listPlatformTree,
  addPlatform,
  editPlatform,
  removePlatform,
  addSubProduct,
  editSubProduct,
  removeSubProduct,
  addVersion,
  editVersion,
  removeVersion
} from '@csharp/api/connect/platform'
import { getHabits } from '@csharp/utils/userHabits'

// 树形表格默认展开/收起来自「右上角头像 → 操作习惯」；页面打开时读一次即可，
// 改了偏好后重新进入本页生效（default-expand-all 是初始化属性，不适合运行中热切）
const treeExpanded = getHabits().platformTreeExpanded === true

const loading = ref(false)
const rawList = ref([])

const LEVEL_META = {
  platform: { label: '平台', tag: 'primary' },
  sub: { label: '子产品', tag: 'info' },
  version: { label: '版本', tag: 'warning' }
}

function levelMeta(nodeType) {
  return LEVEL_META[nodeType] || LEVEL_META.platform
}

function nameClass(nodeType) {
  if (nodeType === 'platform') return 'pc-name-platform'
  if (nodeType === 'sub') return 'pc-name-sub'
  return 'pc-name-version'
}

/**
 * 后端返回三层结构（平台 → children → versions），这里补两个表格要用的字段：
 *  - rowKey：三层 id 各自独立，必须带前缀，否则树形表格展开状态会串
 *  - nodeType：同一张表里混了三种行，操作列按它区分按钮
 */
const rows = computed(() =>
  (rawList.value || []).map((p) => {
    const subs = (p.children || []).map((s) => {
      const versions = (s.versions || []).map((v) => ({
        ...v,
        rowKey: `v:${v.id}`,
        nodeType: 'version',
        platformId: p.id,
        platformName: p.name,
        subProductId: s.id,
        subProductName: s.name
      }))
      return {
        ...s,
        rowKey: `s:${s.id}`,
        nodeType: 'sub',
        platformId: p.id,
        platformName: p.name,
        // 空数组会让 el-table 渲染一个永远展不开的箭头，没有下级时干脆不给 children
        children: versions.length ? versions : undefined
      }
    })
    return {
      ...p,
      rowKey: `p:${p.id}`,
      nodeType: 'platform',
      children: subs.length ? subs : undefined
    }
  })
)

const platformCount = computed(() => (rawList.value || []).length)

function rowClass({ row }) {
  if (row.nodeType === 'platform') return 'pc-row-platform'
  if (row.nodeType === 'version') return 'pc-row-version'
  return ''
}

function loadTree() {
  loading.value = true
  listPlatformTree()
    .then((res) => {
      rawList.value = res.data || []
    })
    .catch(() => {
      rawList.value = []
    })
    .finally(() => {
      loading.value = false
    })
}

/* ---------------- 弹窗 ---------------- */

const open = ref(false)
const saving = ref(false)
const formType = ref('platform')
const formRef = ref(null)

const emptyForm = () => ({
  id: undefined,
  platformId: undefined,
  platformName: '',
  subProductId: undefined,
  subProductName: '',
  name: '',
  orderNum: 0,
  status: 0,
  remark: ''
})

const form = ref(emptyForm())

const rules = {
  name: [{ required: true, message: '请输入名称', trigger: 'blur' }]
}

const dialogTitle = computed(() => {
  const isEdit = !!form.value.id
  const map = { platform: '平台', sub: '子产品', version: '版本' }
  return `${isEdit ? '编辑' : '新增'}${map[formType.value] || ''}`
})

const nameLabel = computed(() => {
  const map = { platform: '平台名称', sub: '子产品名称', version: '版本名称' }
  return map[formType.value] || '名称'
})

const namePlaceholder = computed(() => {
  const map = {
    platform: '如：金蝶、用友、SAP',
    sub: '如：金蝶云星空、用友U8+',
    version: '如：V8.1、V9.0、V9.2'
  }
  return map[formType.value] || ''
})

function resetForm() {
  form.value = emptyForm()
  formRef.value?.clearValidate()
}

function openAddPlatform() {
  formType.value = 'platform'
  resetForm()
  form.value.orderNum = platformCount.value + 1
  open.value = true
}

function openAddSub(row) {
  formType.value = 'sub'
  resetForm()
  form.value.platformId = row.id
  form.value.platformName = row.name
  form.value.orderNum = (row.children || []).length + 1
  open.value = true
}

function openAddVersion(row) {
  formType.value = 'version'
  resetForm()
  form.value.platformId = row.platformId
  form.value.platformName = row.platformName || ''
  form.value.subProductId = row.id
  form.value.subProductName = row.name
  form.value.orderNum = (row.children || []).length + 1
  open.value = true
}

function openEdit(row) {
  formType.value = row.nodeType
  resetForm()
  form.value = {
    id: row.id,
    platformId: row.platformId,
    platformName: row.platformName || '',
    subProductId: row.subProductId,
    subProductName: row.subProductName || '',
    name: row.name,
    orderNum: row.orderNum ?? 0,
    status: row.status ?? 0,
    remark: row.remark || ''
  }
  open.value = true
}

function submit() {
  formRef.value?.validate((valid) => {
    if (!valid) return

    saving.value = true
    const type = formType.value

    // platformName / subProductName 只用于弹窗展示，不提交
    const payload = { ...form.value }
    delete payload.platformName
    delete payload.subProductName

    const hasId = !!payload.id
    let req
    if (type === 'platform') {
      req = hasId ? editPlatform(payload) : addPlatform(payload)
    } else if (type === 'sub') {
      req = hasId ? editSubProduct(payload) : addSubProduct(payload)
    } else {
      req = hasId ? editVersion(payload) : addVersion(payload)
    }

    req
      .then(() => {
        ElMessage.success('保存成功')
        open.value = false
        loadTree()
      })
      .catch(() => {
        // 失败原因由请求拦截器统一提示
      })
      .finally(() => {
        saving.value = false
      })
  })
}

function handleRemove(row) {
  const type = row.nodeType
  const childCount = (row.children || []).length

  let tip
  if (type === 'platform') {
    tip = childCount
      ? `平台「${row.name}」下还有 ${childCount} 个子产品，需要先删除子产品才能删平台。`
      : `确定删除平台「${row.name}」？删除后连接器的下拉里不再出现该平台，已有连接器不受影响。`
  } else if (type === 'sub') {
    tip = childCount
      ? `子产品「${row.name}」下还有 ${childCount} 个版本，需要先删除版本才能删子产品。`
      : `确定删除子产品「${row.name}」？删除后连接器的下拉里不再出现它，已有连接器不受影响。`
  } else {
    tip = `确定删除版本「${row.name}」？删除后连接器的下拉里不再出现它。`
  }

  ElMessageBox.confirm(tip, '删除确认', {
    type: 'warning',
    confirmButtonText: '删除',
    cancelButtonText: '取消'
  })
    .then(() => {
      if (type === 'platform') return removePlatform(row.id)
      if (type === 'sub') return removeSubProduct(row.id)
      return removeVersion(row.id)
    })
    .then(() => {
      ElMessage.success('已删除')
      loadTree()
    })
    .catch(() => {
      // 取消 / 删除失败：失败原因由拦截器提示
    })
}

loadTree()
</script>

<style scoped>
.pc-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 16px;
}

.pc-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.pc-sub {
  margin: 6px 0 0;
  font-size: 13px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.pc-head-right {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-shrink: 0;
}

.pc-name-platform {
  font-weight: 600;
  color: var(--el-text-color-primary);
}

.pc-name-sub {
  color: var(--el-text-color-regular);
}

.pc-name-version {
  color: var(--el-text-color-secondary);
  font-family: var(--el-font-family-mono, ui-monospace, SFMono-Regular, Menlo, monospace);
}

.pc-muted {
  color: var(--el-text-color-placeholder);
}

.pc-tip {
  margin-left: 8px;
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.pc-tip-block {
  display: block;
  margin: 2px 0 0;
  line-height: 1.5;
}

:deep(.pc-row-platform) {
  background: var(--el-fill-color-lighter);
}

:deep(.pc-row-version) {
  background: var(--el-fill-color-lighter);
}
</style>
