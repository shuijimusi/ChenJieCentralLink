<template>
  <div class="app-container">
    <!-- 头部：标题 + 搜索 + 刷新 + 新建（与连接器 / 定时任务页保持一致） -->
    <div class="cl-head">
      <div class="cl-head-left">
        <h2 class="cl-title">全局参数</h2>
        <p class="cl-sub">统一维护连接器、连接流和 AI 技能引用的公共参数；敏感值请选择「密钥」类型</p>
      </div>
      <div class="cl-head-right">
        <el-input v-model="queryParams.Keyword" class="cl-search" placeholder="搜索名称 / 键 / 类型" clearable
          @keyup.enter="handleQuery" @clear="handleQuery">
          <template #suffix>
            <el-icon class="cl-search-icon" @click="handleQuery"><Search /></el-icon>
          </template>
        </el-input>
        <el-button circle icon="refresh" @click="resetQuery" />
        <el-button type="primary" icon="plus" @click="handleAdd">新建参数</el-button>
      </div>
    </div>

    <!-- 筛选行：类型 + 批量管理 -->
    <div class="cl-filters">
      <div class="cl-filter-group">
        <span class="cl-filter-label">类型</span>
        <button v-for="f in typeFilters" :key="f.value" class="cl-chip"
          :class="{ 'cl-chip-active': typeFilter === f.value }" @click="handleTypeFilter(f.value)">
          {{ f.label }}
        </button>
      </div>
      <div class="cl-filter-right">
        <el-button :type="batchMode ? 'primary' : 'default'" plain icon="select" @click="toggleBatchMode">
          {{ batchMode ? '退出批量' : '批量管理' }}
        </el-button>
      </div>
    </div>

    <!-- 批量操作条：进入批量管理后才出现 -->
    <div v-if="batchMode" class="cl-batchbar">
      <span class="cl-batchbar-info">
        <el-checkbox :model-value="allChecked" :indeterminate="someChecked" @change="toggleAll">全选当前页</el-checkbox>
        已选 <strong>{{ ids.length }}</strong> 项
      </span>
      <span class="cl-batchbar-actions">
        <el-button size="small" type="danger" plain icon="delete" :disabled="!ids.length" @click="handleDelete()">
          批量删除
        </el-button>
        <el-button size="small" plain :disabled="!ids.length" @click="clearSelection">清空选择</el-button>
      </span>
    </div>

    <el-table ref="tableRef" v-loading="loading" :data="globalPropertiesList"
      @selection-change="handleSelectionChange">
      <el-table-column v-if="batchMode" type="selection" width="55" align="center" />
      <!-- 名称 / Key / Value 一律单行省略，不再用 hover 气泡展示全文（点「编辑」查看完整值） -->
      <el-table-column label="名称" align="center" prop="name" min-width="160" class-name="gp-ellipsis" />
      <el-table-column label="类型" align="center" prop="type" width="100" />
      <!-- Key 固定窄列（内容一般 20 字符以内），剩余宽度全部让给 Value -->
      <el-table-column label="Key" prop="key" width="220" class-name="gp-ellipsis">
        <template #default="{ row }">
          <span class="gp-key">{{ row.key }}</span>
        </template>
      </el-table-column>
      <el-table-column label="Value" align="center" min-width="360" class-name="gp-ellipsis">
        <template #default="{ row }">
          <span>{{ displayValue(row) }}</span>
        </template>
      </el-table-column>
      <el-table-column v-if="!batchMode" label="操作" align="center" width="200">
        <template #default="scope">
          <el-button size="small" text icon="edit" @click="handleUpdate(scope.row)">{{ $t('btn.edit') }}</el-button>
          <el-button size="small" text icon="delete" @click="handleDelete(scope.row)">{{ $t('btn.delete') }}</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-model:total="total" v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize"
      @pagination="getList" />

    <!-- 添加或修改globalProperties对话框 -->
    <el-dialog :title="title" v-model="open" width="500px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入名称" />
        </el-form-item>
        <el-form-item label="类型" prop="type">
          <el-select v-model="form.type" placeholder="请选择或输入类型" clearable allow-create filterable
            style="width: 100%" :disabled="secretLocked" @change="handleTypeChange">
            <el-option label="文本" value="文本" />
            <el-option label="密钥" value="密钥" />
            <el-option label="JSON" value="JSON" />
            <el-option label="布尔" value="布尔" />
          </el-select>
        </el-form-item>
        <el-form-item label="Key" prop="key">
          <el-input v-model="form.key" placeholder="请输入Key" />
        </el-form-item>
        <el-form-item label="Value" prop="value">
          <!-- 非管理员编辑已有密钥：只读显示掩码，值由后端保留，不能再改 -->
          <template v-if="secretLocked">
            <el-input v-model="form.value" disabled />
            <div class="secret-lock-tip">密钥值仅管理员和二级管理员可查看/修改</div>
          </template>
          <!-- 布尔：只允许 true/false 下拉选择，避免手输拼错 -->
          <el-select v-else-if="form.type === '布尔'" v-model="form.value" placeholder="请选择" style="width: 100%">
            <el-option label="true" value="true" />
            <el-option label="false" value="false" />
          </el-select>
          <!-- JSON：多行 + 打开/切换类型时自动格式化，便于查看 -->
          <div v-else-if="form.type === 'JSON'" style="width: 100%">
            <el-input v-model="form.value" type="textarea" :rows="8" resize="vertical"
              placeholder='请输入 JSON，如 {"key":"value"}' />
            <el-button link type="primary" size="small" style="margin-top: 4px" @click="formatJsonValue">
              格式化 JSON
            </el-button>
          </div>
          <!-- 文本：多行输入，可拖动调整高度 -->
          <el-input v-else-if="form.type === '文本'" v-model="form.value" type="textarea" :rows="4"
            resize="vertical" placeholder="请输入Value" />
          <!-- 密钥（新增时）及其他类型：保持原有单行输入 -->
          <el-input v-else v-model="form.value" placeholder="请输入Value" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="cancel">{{ $t('btn.cancel') }}</el-button>
        <el-button type="primary" @click="submitForm">{{ $t('btn.submit') }}</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="GlobalProperties">
  import { Search } from '@element-plus/icons-vue'
  import { listGlobalProperties, addGlobalProperties, updateGlobalProperties, delGlobalProperties } from '@csharp/api/connect/globalProperties'
  import useUserStore from '@csharp/store/modules/user'

  // 遮罩层
  const loading = ref(true)
  // 表格引用（批量管理里做全选 / 清空选择）
  const tableRef = ref()
  // 批量管理模式：开启后才显示勾选列和批量操作条
  const batchMode = ref(false)
  // 选中数组
  const ids = ref([])
  // 选中的完整行对象（发送到打包中心时要展示名称与类型，光有 id 不够）
  const selectedRows = ref([])
  // 类型筛选（走后端 Type 条件，跨页准确）
  const typeFilter = ref('')
  const typeFilters = [
    { label: '全部', value: '' },
    { label: '文本', value: '文本' },
    { label: '密钥', value: '密钥' },
    { label: 'JSON', value: 'JSON' },
    { label: '布尔', value: '布尔' }
  ]
  // 总条数
  const total = ref(0)
  // globalProperties表格数据
  const globalPropertiesList = ref([])
  // 弹出层标题
  const title = ref('')
  // 是否显示弹出层
  const open = ref(false)
  const queryParams = reactive({
    pageNum: 1,
    pageSize: 10,
    // 关键词检索：后端同时匹配 名称/键/类型（刻意不搜 Value —— 里面是密钥）
    Keyword: undefined,
    Type: undefined
  })
  const state = reactive({
    form: {},
    rules: {
      name: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
      key: [{ required: true, message: 'Key不能为空', trigger: 'blur' }]
    }
  })
  const formRef = ref()
  const { form, rules } = toRefs(state)
  const { proxy } = getCurrentInstance()

  const userStore = useUserStore()
  // 与后端 SecretMask 保持一致：非管理员看密钥只看到 6 个点
  const SECRET_MASK = '••••••'
  // 管理员（UserId=1）与二级管理员（角色标识 admin）可查看密钥明文
  const canViewSecret = computed(() => userStore.userId === 1 || (userStore.roles || []).includes('admin'))
  // 正在编辑一条「已有密钥」且当前用户无权查看：类型和值都锁住，防止改类型绕过脱敏
  const secretLocked = ref(false)

  /** 列表值展示：非管理员 + 密钥类型一律显示掩码（后端已脱敏，这里是兜底） */
  function displayValue(row) {
    if (!canViewSecret.value && String(row?.type || '').trim() === '密钥') return SECRET_MASK
    return row?.value ?? ''
  }

  /** 查询globalProperties列表 */
  function getList() {
    // 翻页/刷新后旧勾选可能已不可见，先清空，避免“看不见的批量删除”
    clearSelection()
    loading.value = true
    listGlobalProperties(queryParams).then((response) => {
      globalPropertiesList.value = response.data.result
      total.value = response.data.totalNum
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
    secretLocked.value = false
    form.value = {
      id: undefined,
      name: undefined,
      type: undefined,
      key: undefined,
      value: undefined
    }
    proxy.resetForm('formRef')
  }
  /** 搜索按钮操作 */
  function handleQuery() {
    queryParams.pageNum = 1
    getList()
  }
  /** 刷新：清空搜索词和类型筛选后重新查询（与卡片列表页右上角刷新键一致） */
  function resetQuery() {
    queryParams.Keyword = undefined
    queryParams.Type = undefined
    typeFilter.value = ''
    handleQuery()
  }
  /** 类型筛选：走后端条件，跨页也准确 */
  function handleTypeFilter(value) {
    typeFilter.value = value || ''
    queryParams.Type = typeFilter.value || undefined
    handleQuery()
  }
  /** 新增按钮操作 */
  function handleAdd() {
    reset()
    open.value = true
    title.value = '新增全局参数'
  }
  // 多选框选中数据
  function handleSelectionChange(selection) {
    ids.value = selection.map((item) => item.id)
    selectedRows.value = selection.map((item) => ({
      id: item.id,
      name: item.name,
      subType: item.type || ''
    }))
  }

  // 全选当前页 / 部分选中状态
  const allChecked = computed(() =>
    globalPropertiesList.value.length > 0 && globalPropertiesList.value.every((r) => ids.value.includes(r.id))
  )
  const someChecked = computed(() => ids.value.length > 0 && !allChecked.value)

  function toggleAll(checked) {
    if (checked) {
      globalPropertiesList.value.forEach((row) => tableRef.value?.toggleRowSelection(row, true))
    } else {
      tableRef.value?.clearSelection()
    }
  }

  function clearSelection() {
    tableRef.value?.clearSelection()
    ids.value = []
    selectedRows.value = []
  }

  function toggleBatchMode() {
    batchMode.value = !batchMode.value
    // 退出批量时清空勾选，避免下次进入还残留上次的选择
    if (!batchMode.value) clearSelection()
  }
  /** 修改按钮操作（仅行内单条编辑） */
  function handleUpdate(row) {
    reset()
    form.value = { ...row }
    // 非管理员编辑已有密钥：类型/值锁定，且强制显示掩码（后端未重启时也不泄露明文）
    secretLocked.value = !canViewSecret.value && String(row?.type || '').trim() === '密钥'
    if (secretLocked.value) form.value.value = SECRET_MASK
    // JSON 类型打开即格式化，方便查看/编辑
    if (form.value.type === 'JSON') formatJsonValue()
    open.value = true
    title.value = '修改全局参数'
  }
  /** JSON 类型格式化：非法 JSON 保持原样，交给用户自行修正 */
  function formatJsonValue() {
    const raw = form.value.value
    if (typeof raw !== 'string' || !raw.trim()) return
    try {
      form.value.value = JSON.stringify(JSON.parse(raw), null, 2)
    } catch {
      // 非法 JSON 不做处理
    }
  }
  /** 切换类型时把值适配到对应控件：JSON 自动格式化，布尔归一化为 true/false */
  function handleTypeChange(type) {
    if (type === 'JSON') {
      formatJsonValue()
      return
    }
    if (type === '布尔') {
      const v = String(form.value.value ?? '').trim().toLowerCase()
      form.value.value = v === 'true' || v === 'false' ? v : undefined
    }
  }
  /** 提交按钮 */
  function submitForm() {
    // JSON 落库前统一格式化，保证库里存的就是可读格式
    if (form.value.type === 'JSON') formatJsonValue()
    proxy.$refs['formRef'].validate((valid) => {
      if (valid) {
        if (form.value.id != undefined) {
          updateGlobalProperties(form.value).then((response) => {
            proxy.$modal.msgSuccess('修改成功')
            open.value = false
            getList()
          })
        } else {
          addGlobalProperties(form.value).then((response) => {
            proxy.$modal.msgSuccess('新增成功')
            open.value = false
            getList()
          })
        }
      }
    })
  }
  /** 删除：带 row = 删这一行；不带 row = 删批量勾选的全部 */
  function handleDelete(row) {
    const hasRow = !!(row && row.id)
    const deleteIds = hasRow ? [row.id] : ids.value
    if (!deleteIds.length) {
      proxy.$modal.msgWarning('请先选择要删除的数据')
      return
    }
    const names = hasRow
      ? row.name
      : globalPropertiesList.value.filter((item) => deleteIds.includes(item.id)).map((item) => item.name).join('、')
    proxy
      .$confirm('是否确认删除全局参数 "' + names + '"？删除后连接器和技能将无法再引用。')
      .then(function () {
        return delGlobalProperties(deleteIds)
      })
      .then(() => {
        clearSelection()
        getList()
        proxy.$modal.msgSuccess('删除成功')
      })
      .catch(() => { })
  }

  getList()
</script>

<style lang="scss" scoped>
/* 与连接器 / 定时任务 / 连接流页共用同一套头部、筛选行、批量条样式 */
@use '../components/cardList' as *;

/* 非管理员密钥锁定提示 */
.secret-lock-tip {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 12px;
  line-height: 1.4;
}

/* 名称 / Key / Value：单行省略，长内容不再弹 hover 气泡（完整值点编辑查看） */
:deep(.gp-ellipsis .cell) {
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

/* Key 列用等宽字体，便于核对 */
.gp-key {
  display: block;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  font-family: Consolas, Monaco, monospace;
}
</style>
