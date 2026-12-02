<template>
  <div class="app-container">
    <!-- 头部：标题 + 搜索 + 新建 -->
    <div class="cl-head">
      <div>
        <h2 class="cl-title">定时任务</h2>
        <p class="cl-sub">按 Cron 周期触发 HTTP 请求或连接流，上线后才会被调度器接管</p>
      </div>
      <div class="cl-head-right">
        <el-input
          v-model="queryParams.Keyword"
          class="cl-search"
          placeholder="搜索名称 / 类型 / 描述 / Cron"
          clearable
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        >
          <template #suffix>
            <el-icon class="cl-search-icon" @click="handleQuery"><Search /></el-icon>
          </template>
        </el-input>
        <el-button circle icon="refresh" @click="resetQuery" />
        <el-button type="primary" icon="plus" @click="handleAdd">新建任务</el-button>
      </div>
    </div>

    <!-- 筛选行：状态（前端过滤当前页）+ 右侧全局操作 -->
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
        <el-button type="info" plain icon="document" @click="logOpen = true">任务日志</el-button>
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

    <!-- 批量操作条 -->
    <div v-if="batchMode" class="cl-batchbar">
      <span class="cl-batchbar-info">
        <el-checkbox :model-value="allChecked" :indeterminate="someChecked" @change="toggleAll">
          全选当前页
        </el-checkbox>
        已选 <strong>{{ selectedIds.length }}</strong> 项
      </span>
      <span class="cl-batchbar-actions">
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
          <el-checkbox :model-value="isSelected(item)" @change="() => toggleSelect(item)" />
        </span>

        <div class="cl-card-top">
          <div class="cl-avatar" :style="{ background: avatarBg(item.name) }">{{ avatarText(item.name) }}</div>
          <div class="cl-card-title">
            <div class="cl-name" :title="item.name">{{ item.name }}</div>
            <div class="cl-tags">
              <span class="cl-tag cl-tag-info" :title="'执行方式：' + jobTypeLabel(item.type)">
                {{ jobTypeLabel(item.type) }}
              </span>
              <span class="cl-tag" :class="item.isOnline === 1 ? 'cl-tag-on' : 'cl-tag-off'">
                {{ item.isOnline === 1 ? '已上线' : '未上线' }}
              </span>
            </div>
          </div>
        </div>

        <p class="cl-desc">{{ item.describe || '（暂无描述）' }}</p>

        <div class="cl-card-foot">
          <span class="cl-meta" :title="formatCron(item.cronExpr)">{{ cronText(item) }}</span>
          <span v-if="!batchMode" class="cl-actions">
            <el-tooltip content="立即执行一次（有入参会先弹出填写）" placement="top">
              <el-button size="small" text type="primary" icon="video-play" @click.stop="handleRunOnce(item)" />
            </el-tooltip>
            <el-tooltip content="编辑基本信息（名称 / 执行方式 / 描述）" placement="top">
              <el-button size="small" text icon="edit-pen" @click.stop="handleUpdate(item)" />
            </el-tooltip>
            <el-tooltip content="配置（执行间隔 / 入参 / 出参）" placement="top">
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
        description="暂无定时任务，点右上角「新建任务」或「导入」"
      />
    </div>

    <pagination v-model:total="total" v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize"
      @pagination="getList" />

    <!-- 添加或修改job对话框 -->
    <el-dialog :title="title" v-model="open" width="500px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入名称" />
        </el-form-item>
        <el-form-item label="执行方式" prop="type">
          <el-radio-group v-model="form.type">
            <el-radio label="HTTP">HTTP</el-radio>
            <el-radio label="FLOW">连接流</el-radio>
          </el-radio-group>
          <div style="color: #909399; font-size: 12px; margin-top: 4px">
            <template v-if="form.type === 'FLOW'">连接流模式：进入配置页选择具体连接流并设定入参/出参</template>
            <template v-else>HTTP 模式进入配置页后输入请求地址与参数</template>
          </div>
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

    <!-- 批量导入对话框 -->
    <el-dialog title="批量导入任务" v-model="importOpen" width="760px" append-to-body @close="resetImport">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
        title="导入的 JSON 必须为一个数组，每个元素严格对应一条任务配置（ConnectJob 完整字段）。">
        <template #default>
          必填：name、type（HTTP / FLOW）、cronExpr（或 scheduleInterval）、httpMethod；不允许携带 id 字段（由系统自动生成）<br />
          可选：describe、httpHeaders、inputParams、outputParams、mappingField、globalPropertiesId、isOnline、flowId（FLOW 用）<br />
          导入预览中可修改：名称、描述、执行间隔(分钟，将自动转为 cron)；不填执行间隔则沿用文件中的 cron<br />
          ⚠️ 按天 / 按周 / 按月任务无法用分钟数表达，预览里「执行间隔」会留空并显示原 cron，留空即保持原频率<br />
          示例：<code style="word-break: break-all">[{"name":"任务A","type":"HTTP","cronExpr":"0 0/5 * * * ?","httpUrl":"https://...","httpMethod":"POST","inputParams":"{}","isOnline":1}]</code><br />
          连接流示例：<code style="word-break: break-all">[{"name":"每日跑连接流","type":"FLOW","cronExpr":"0 0 8 * * ?","flowId":10080,"isOnline":1}]</code><br />
          按月型示例：<code style="word-break: break-all">[{"name":"每月1号对账","type":"FLOW","cronExpr":"0 30 2 1 * ?","flowId":10080,"isOnline":1}]</code>
        </template>
      </el-alert>

      <el-input v-model="importText" type="textarea" :rows="8" placeholder="在此粘贴 JSON，或将 .json 文件拖拽到下方区域" />

      <div class="import-drop-zone" :class="{ 'is-dragover': dragOver }"
        @dragover.prevent="dragOver = true" @dragleave.prevent="dragOver = false"
        @drop.prevent="onImportDrop">
        <el-icon class="import-drop-icon"><upload-filled /></el-icon>
        <div class="import-drop-title">将 .json 文件拖拽到此处</div>
        <div class="import-drop-sub">
          或
          <el-button text type="primary" @click="pickFile">点击选择文件</el-button>
        </div>
        <input ref="fileInput" type="file" accept=".json,application/json" style="display:none" @change="onFileChange" />
      </div>

      <el-alert v-if="importError" type="error" :closable="false" show-icon style="margin-top: 12px" :title="importError" />

      <!-- 间隔非法时逐行提示：Quartz 的「分」字段步进上限是 59，
           60~1439 之间非 60 整数倍无法用 Cron 表达，须先改掉才能导入 -->
      <el-alert v-if="!importError && importIntervalErrors.length" type="error" :closable="false" show-icon
        style="margin-top: 12px"
        :title="'以下行的执行间隔无法用 Cron 表达，请修改后再导入：' + importIntervalErrors.map(e => `第 ${e.row} 行「${e.name}」`).join('、')"
        :description="importIntervalErrors[0].message" />

      <el-table v-if="!importError && importPreview.length" :data="importPreview" border style="width: 100%; margin-top: 12px">
        <el-table-column type="index" label="#" width="50" align="center" />
        <el-table-column label="名称" min-width="120">
          <template #default="{ row }">
            <el-input v-model="row.name" placeholder="请输入名称" />
          </template>
        </el-table-column>
        <el-table-column prop="type" label="执行方式" width="120" align="center" />
        <el-table-column prop="httpMethod" label="请求方法" width="100" align="center" />
        <el-table-column label="执行间隔(分)" width="180">
          <template #default="{ row }">
            <el-input v-model="row._interval" type="number" min="1"
              :placeholder="row._cronRaw ? '留空=沿用原 cron' : '如 5'"
              :class="{ 'is-interval-error': intervalErrorOf(row._interval) }" />
            <div v-if="intervalErrorOf(row._interval)" class="interval-error-tip">
              {{ intervalErrorOf(row._interval) }}
            </div>
            <!-- 按天/按周/按月任务无法用分钟数表达，这里直接显示原 cron，避免用户误以为会被改成每 60 分钟 -->
            <div v-else-if="row._interval === '' || row._interval === null" class="interval-raw-tip">
              沿用 {{ row._cronRaw || '（未填，默认每 60 分钟）' }}
            </div>
          </template>
        </el-table-column>
        <el-table-column label="描述" min-width="120">
          <template #default="{ row }">
            <el-input v-model="row.describe" placeholder="请输入描述" />
          </template>
        </el-table-column>
      </el-table>

      <template #footer>
        <el-button text @click="importOpen = false">{{ $t('btn.cancel') }}</el-button>
        <el-button type="primary" :disabled="!canImport" :loading="importing" @click="confirmImport">
          确认导入 ({{ importPreview.length }})
        </el-button>
      </template>
    </el-dialog>

    <!-- 立即执行对话框：按任务 inputParams 定义渲染入参，逐行卡片式一长条，用户填写覆盖默认值 -->
    <el-dialog :title="'立即执行：' + (runJobName || '')" v-model="runOpen" width="600px" append-to-body @close="resetRun">
      <el-alert v-if="!runParamDefs.length" type="info" :closable="false" show-icon
        title="该任务未配置入参，点击下方按钮将直接按默认配置执行一次。" />
      <div v-else class="run-params">
        <div v-for="p in runParamDefs" :key="p.name" class="run-param-item" :class="{ 'is-required': !p.nullable }">
          <div class="run-param-head">
            <span class="run-param-name">
              {{ p.name }}
              <span v-if="!p.nullable" class="required-star">*</span>
            </span>
            <el-tag v-if="p.type" size="small" effect="plain" type="info">{{ p.type }}</el-tag>
            <el-tag v-if="p.nullable" size="small" effect="plain" type="warning">可空</el-tag>
            <el-tooltip v-if="p.description" :content="p.description" placement="top">
              <el-icon class="run-param-tip">
                <question-filled />
              </el-icon>
            </el-tooltip>
          </div>
          <el-input v-model="runForm[p.name]" :placeholder="buildPlaceholder(p)"
            :type="p.type === 'number' ? 'number' : 'text'" />
          <div class="run-param-default">
            <span v-if="!p.nullable && p.exampleValue">未填写时使用默认值：{{ p.exampleValue }}</span>
            <span v-else-if="p.nullable">不填写将传 null</span>
          </div>
        </div>
      </div>
      <template #footer>
        <el-button text @click="runOpen = false">{{ $t('btn.cancel') }}</el-button>
        <el-button type="success" :loading="saving" @click="confirmSaveParams">保存</el-button>
        <el-button type="primary" :loading="running" @click="confirmRun">执行一次</el-button>
      </template>
    </el-dialog>

    <!-- 连接流执行结果：轨迹（含每个节点的实际入参/出参）、业务数据、最终输出，与连接流列表页共用同一组件 -->
    <run-result-dialog v-model:visible="runResultVisible" :result="runResultData" />

    <!-- 定时任务日志对话框（biz_log 分表查询） -->
    <job-log-dialog v-model="logOpen" />
  </div>
</template>

<script setup name="Jobs">
  import { useRouter } from 'vue-router'
  import { Search } from '@element-plus/icons-vue'
  import { listJobs, addJob, updateJob, delJob, setOnline, exportBatch, importBatch } from '@csharp/api/connect/jobs'
  import { runConnectJobOnce, saveJobInputParams, getJobApiDetail } from '@csharp/api/connect/jobApi'
  import { runStream } from '@csharp/api/connect/stream'
  import { menuPath } from '@csharp/utils/menuRoute'
  import RunResultDialog from '../components/RunResultDialog.vue'
  import { cronToMinutes, minutesToCron, formatCron, validateInterval } from '@csharp/utils/cron'
  import { avatarBg, avatarText } from '../components/cardHelper'
  import JobLogDialog from './logDialog.vue'
  const router = useRouter()

  // 定时任务日志弹窗
  const logOpen = ref(false)

  // 遮罩层
  const loading = ref(false)
  // 总条数
  const total = ref(0)
  // job表格数据
  const jobList = ref([])
  // 弹出层标题
  const title = ref('')
  // 是否显示弹出层
  const open = ref(false)
  const queryParams = reactive({
    pageNum: 1,
    pageSize: 20,
    // 关键词检索：后端 ConnectJobQueryDto.Keyword 同时匹配 名称/类型/描述/Cron 表达式
    Keyword: undefined,
    // 上线状态：1 已上线 / 0 未上线 / undefined 全部（后端分页前过滤，跨页准确）
    IsOnline: undefined
  })

  // ============ 卡片视图：状态筛选 + 批量管理 ============
  // 状态筛选走**后端**（ConnectJobQueryDto.IsOnline），分页前先筛，跨页准确。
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
  const filteredList = computed(() => jobList.value || [])

  /** 执行方式中文名（后端存 HTTP / FLOW） */
  function jobTypeLabel(type) {
    const t = String(type || '').toUpperCase()
    if (t === 'FLOW') return '连接流'
    return 'HTTP'
  }

  /** 卡片底栏的执行间隔文案：去掉 formatCron 结尾的「执行一次」，卡片位置窄，
   *  完整文案仍挂在 title 上，鼠标悬停可见。 */
  function cronText(item) {
    if (!item || !item.cronExpr) return '未设置执行间隔'
    return formatCron(item.cronExpr).replace(/执行一次$/, '')
  }

  // 批量管理：表格勾选列没了，改由「批量管理」开关 + 卡片右上角勾选框承担；
  // selectedIds 就是原表格的 ids，删除 / 导出逻辑照旧吃它。
  const batchMode = ref(false)
  const selectedIds = ref([])

  const allChecked = computed(() =>
    filteredList.value.length > 0 && filteredList.value.every(r => selectedIds.value.includes(r.id))
  )
  const someChecked = computed(() => selectedIds.value.length > 0 && !allChecked.value)

  // 发送到打包中心用：把选中的 id 还原成完整对象（暂存区要展示名称与执行方式）
  const selectedRows = computed(() =>
    (filteredList.value || [])
      .filter(r => selectedIds.value.includes(r.id))
      .map(r => ({ id: r.id, name: r.name, subType: jobTypeLabel(r.type) }))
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

  /** 卡片点击：批量管理时 = 勾选；普通态 = 进配置页（等价于点「配置」按钮） */
  function onCardClick(item) {
    if (batchMode.value) toggleSelect(item)
    else handleConfig(item)
  }
  const state = reactive({
    form: {},
    rules: {
      name: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
      type: [{ required: true, message: '类型不能为空', trigger: 'blur' }]
    }
  })
  const formRef = ref()
  const { form, rules } = toRefs(state)
  const { proxy } = getCurrentInstance()

  /** 查询job列表（模拟） */
  function getList() {
  loading.value = true
  listJobs(queryParams).then(res => {
    jobList.value = res.data.result        // ← 改成 res.data.result
    total.value = res.data.totalNum        // ← 改成 res.data.totalNum
    loading.value = false
  }).catch(() => { loading.value = false })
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
      type: 'HTTP',
      describe: undefined,
      flowId: undefined,
      inputParams: undefined,
      outputParams: undefined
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
    title.value = '添加Job'
  }
  /** 修改按钮操作（卡片版总是带着整行数据进来，不再依赖表格选中项） */
  function handleUpdate(row) {
    if (!row || !row.id) {
      proxy.$modal.msgWarning('请先选择一条数据')
      return
    }
    reset()
    // 回显：后端返回的是 Cron 字符串，flowId / 入参 / 出参可能为空，
    // 统一兜成 undefined 以免表单出现 "null"。
    form.value = {
      ...row,
      flowId: row.flowId ?? undefined,
      inputParams: row.inputParams ?? undefined,
      outputParams: row.outputParams ?? undefined
    }
    open.value = true
    title.value = '修改Job'
  }
  /** 配置按钮操作 */
  function handleConfig(row) {
    const jobRow = row && row.id ? row : jobList.value.find((item) => item.id === selectedIds.value[0])
    if (!jobRow) {
      proxy.$modal.msgWarning('请先选择一条数据')
      return
    }
    const targetSegment = jobRow.type === 'SQL' ? 'jobSqlConfig' : 'jobsConfig'
    router.push({
      // 按路由末段反查真实路径：配置页菜单挪到任何区块下都能命中
      path: menuPath(targetSegment),
      query: {
        id: jobRow.id,
        name: jobRow.name,
        type: jobRow.type || '',
        describe: jobRow.describe || ''
      }
    })
  }
  /** 上线/下线按钮操作（模拟） */
  function handleOnline(row) {
    const newStatus = row.isOnline === 1 ? 0 : 1
    const actionText = newStatus === 1 ? '上线' : '下线'
    proxy
      .$confirm('是否确认将"' + row.name + '"' + actionText + '？')
      .then(function () {
        return setOnline({ id: row.id, isOnline: newStatus })
      })
      .then(() => {
        proxy.$modal.msgSuccess(actionText + '成功')
        getList()
      })
      .catch(() => { })
  }
  /** 提交按钮 */
function submitForm() {
  proxy.$refs['formRef'].validate((valid) => {
    if (!valid) return
    // 执行方式只能为 HTTP / FLOW
    if (!['HTTP', 'FLOW'].includes(form.value.type)) {
      proxy.$modal.msgWarning('执行方式仅支持 HTTP 或 连接流')
      return
    }
    const isEdit = form.value.id != undefined
    // 本对话框只填名称/执行方式/描述，执行频率在配置页设置，所以新增时必然走下面的默认值。
    // ⚠️ 默认值必须是**合法的** Quartz 表达式：旧值 '0 0/60 * * * ?' 的「分」字段步进是 60，
    //    超过上限 59，Quartz 判为非法 → 新建出来的任务永远不会被注册、也永远不会触发。
    //    这里改用 minutesToCron(60)（= "0 0 0/1 * * ?"，每 60 分钟），与配置页的换算保持同一个来源。
    const payload = {
      ...form.value,
      cronExpr: form.value.cronExpr || minutesToCron(60)
    }
    const req = isEdit ? updateJob(payload) : addJob(payload)
    req.then(() => {
      proxy.$modal.msgSuccess(isEdit ? '修改成功' : '新增成功')
      open.value = false
      getList()
    }).catch(() => {})
  })
}

  /** 删除按钮操作：带 row = 删这一张卡片；不带 row = 删批量管理里勾选的全部 */
  function handleDelete(row) {
    const hasRow = !!(row && row.id)
    const deleteIds = hasRow ? [row.id] : selectedIds.value
    if (!deleteIds.length) {
      proxy.$modal.msgWarning('请先选择要删除的数据')
      return
    }
    const names = hasRow
      ? row.name
      : jobList.value.filter(item => selectedIds.value.includes(item.id)).map(item => item.name).join('、')
    proxy
      .$confirm('是否确认删除Job"' + names + '"？')
      .then(function () {
        // 调用删除接口，后端批量接收 ids 数组
        return delJob(deleteIds)
      })
      .then(() => {
        clearSelection()
        getList()
        proxy.$modal.msgSuccess('删除成功')
      })
      .catch(() => { })
  }

  /** 批量导出：勾选（批量管理模式下）→ 剔 id 的 JSON 下载 */
  function handleBatchExport() {
    if (!selectedIds.value.length) { proxy.$modal.msgWarning('请先勾选要导出的任务'); return }
    exportBatch(selectedIds.value).then(resp => {
      if (resp.code === 200) {
        const payload = resp.data.map(({ id, ...rest }) => rest)
        const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' })
        const url = window.URL.createObjectURL(blob)
        const a = document.createElement('a')
        a.href = url
        a.download = `jobs_export_${Date.now()}.json`
        a.click()
        window.URL.revokeObjectURL(url)
        proxy.$modal.msgSuccess(`导出成功，共 ${payload.length} 条`)
      } else {
        proxy.$modal.msgError(resp.msg || '导出失败')
      }
    })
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
    else if (parsed.name && parsed.type) items = [parsed]
    else { importError.value = 'JSON 格式不正确，请使用导出的配置文件'; return }
    if (!items.length) { importError.value = '文件内容无效或为空'; return }
    const first = items[0]
    if (!first.name || !first.type) {
      importError.value = 'JSON 缺少任务的 name 或 type 字段，请检查格式'
      return
    }
    // 不允许携带 id；cronExpr 预解析为执行间隔(分钟)便于编辑
    // ⚠️ 只有「按分钟/每小时」能用分钟数表达（cronToMinutes 返回数字）；
    //    按天 / 按周 / 按月 是固定时刻，cronToMinutes 返回 null。
    //    此时 _interval 留空、把原始 cron 存进 _cronRaw，提交时沿用原 cron ——
    //    否则「每月 1 号 8 点」会在导入时被静默改写成「每 60 分钟」，频率完全变样。
    items.forEach((it) => {
      delete it.id
      const minutes = it.cronExpr ? cronToMinutes(it.cronExpr) : null
      it._cronRaw = it.cronExpr || ''
      it._interval = minutes === null ? '' : minutes
    })
    importPreview.value = items
  }

  // 导入预览里「执行间隔(分钟)」的错误：留空表示沿用文件中的原 cron，不算错
  function intervalErrorOf(v) {
    if (v === '' || v === null || v === undefined) return null
    return validateInterval(v)
  }

  function resetImport() {
    importText.value = ''
    importPreview.value = []
    importError.value = ''
    dragOver.value = false
    importing.value = false
  }

  // 导入行的「执行间隔(分钟)」校验：60~1439 之间非 60 的整数倍 Quartz cron 表达不了
  // （详见 utils/cron.js 文件头注释），拦在导入前，避免一次写进一批永远不会触发的任务。
  const importIntervalErrors = computed(() =>
    importPreview.value
      .map((it, i) => ({
        row: i + 1,
        name: it.name || '(未命名)',
        message: intervalErrorOf(it._interval)
      }))
      .filter((x) => x.message)
  )

  const canImport = computed(() =>
    importPreview.value.length > 0 && !importing.value && importIntervalErrors.value.length === 0
  )

  watch(importText, () => { parseImport() })

  async function confirmImport() {
    if (!canImport.value) {
      if (importIntervalErrors.value.length) {
        // 逐行列出问题，用户才知道该改哪一行
        proxy.$modal.msgError(
          '执行间隔无法用 Cron 表达：' +
            importIntervalErrors.value.map((e) => `第 ${e.row} 行「${e.name}」`).join('、')
        )
      } else if (importError.value) proxy.$modal.msgError(importError.value)
      else proxy.$modal.msgError('没有可导入的任务数据')
      return
    }
    importing.value = true
    try {
      // 提交前把「执行间隔(分钟)」转回 cron 表达式，并剔除临时字段 _interval / _cronRaw
      // 执行间隔留空 = 用户没有改频率，沿用文件里的原 cron（按天/按周/按月任务走这条）
      const jobs = importPreview.value.map(({ _interval, _cronRaw, ...rest }) => {
        const blank = _interval === '' || _interval === null || _interval === undefined
        return {
          ...rest,
          cronExpr: blank ? (_cronRaw || minutesToCron(60)) : minutesToCron(Number(_interval) || 60)
        }
      })
      const resp = await importBatch({ jobs })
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

  // ===== 立即执行（带运行时入参） =====
  const runOpen = ref(false)
  const running = ref(false)
  const saving = ref(false)
  const runJobId = ref(0)
  const runJobName = ref('')
  // FLOW（连接流）任务：直接走连接流执行接口
  const runIsFlow = ref(false)
  const runFlowId = ref(0)
  // 连接流执行结果弹窗：原来只弹一句「执行成功」，节点级失败（如钉钉 errcode 41020）完全看不到，
  // 现在把后端返回的 trace（含每个节点的实际入参/出参）+ output 全量摊给用户
  const runResultVisible = ref(false)
  const runResultData = ref({})
  // 入参定义：[{ name, type, exampleValue, placeholder, description }]
  const runParamDefs = ref([])
  // 用户填写的扁平值：{ name: value }，未填写的字段不传，后端回退默认值
  const runForm = reactive({})

  function resetRun() {
    runParamDefs.value = []
    runJobId.value = 0
    runJobName.value = ''
    runIsFlow.value = false
    runFlowId.value = 0
    Object.keys(runForm).forEach((k) => delete runForm[k])
  }

  /** 点击「立即执行」：读取任务入参定义；有入参则弹窗填写，无入参则直接执行（不要求配置出参） */
  async function handleRunOnce(row) {
    const id = row.id
    if (!id) { proxy.$modal.msgWarning('任务Id缺失'); return }
    proxy.$modal.loading('正在读取任务明细...')
    try {
      const res = await getJobApiDetail(id)
      const detail = res.data?.result || res.data?.data || res.data
      // FLOW（连接流）任务：直接走连接流执行接口，须已绑定连接流
      runIsFlow.value = detail?.type === 'FLOW' || row.type === 'FLOW'
      runFlowId.value = detail?.flowId ?? row.flowId ?? 0
      if (runIsFlow.value && !runFlowId.value) {
        proxy.$modal.closeLoading()
        proxy.$modal.msgWarning('连接流任务未绑定连接流(flowId)，请先在配置页选择连接流')
        return
      }
      // 读取入参定义（出参不是执行的前置条件，无需校验）
      const inputRaw = detail?.inputParams || detail?.InputParams
      let defs = []
      try { defs = typeof inputRaw === 'string' ? JSON.parse(inputRaw) : inputRaw } catch (e) { defs = [] }
      runParamDefs.value = Array.isArray(defs) ? defs : []
      runJobId.value = id
      runJobName.value = detail?.name || row.name
      // 预填默认值（exampleValue），用户可覆盖
      runParamDefs.value.forEach((p) => {
        runForm[p.name] = p.exampleValue ?? ''
      })
      // 没有入参定义：直接执行，不弹窗
      if (runParamDefs.value.length === 0) {
        proxy.$modal.closeLoading()
        confirmRun()
        return
      }
      runOpen.value = true
    } catch (e) {
      proxy.$modal.msgError('读取任务明细失败：' + (e.message || e))
    } finally {
      proxy.$modal.closeLoading()
    }
  }

  function buildPlaceholder(p) {
    if (p.placeholder) return p.placeholder
    if (!p.nullable && p.exampleValue) return '默认值：' + p.exampleValue
    return p.nullable ? '可空，不填传 null' : '请输入'
  }

  /** 把弹框里用户填写的值写回参数定义的 exampleValue，返回 JSON 字符串 */
  function buildInputParamsJson() {
    runParamDefs.value.forEach((p) => {
      const v = runForm[p.name]
      p.exampleValue = (v !== undefined && v !== null) ? String(v) : ''
    })
    return JSON.stringify(runParamDefs.value)
  }

  /** 收集弹框里的运行时入参：
   *  - 所有参数都传给后端，没填的可空参数传 null，没填的必填参数传空字符串（后端会回退默认值）
   *  - 这样后端能区分「用户没传」和「用户显式传了空串」
   */
  function buildRunUserValues() {
    const userValues = {}
    runParamDefs.value.forEach((p) => {
      const v = runForm[p.name]
      const hasValue = v !== undefined && v !== null && String(v).trim() !== ''
      if (hasValue) {
        userValues[p.name] = p.type === 'number' ? Number(v) : v
      } else if (p.nullable) {
        userValues[p.name] = null
      } else {
        // 必填但没写：传空字符串占位，后端会回退到 exampleValue
        userValues[p.name] = ''
      }
    })
    return userValues
  }

  /** 保存入参：把当前弹框里的值写回任务配置的 input_params */
  async function confirmSaveParams() {
    saving.value = true
    try {
      const inputParams = buildInputParamsJson()
      await saveJobInputParams({ id: runJobId.value, inputParams })
      proxy.$modal.msgSuccess('入参已保存')
      // 不关闭弹窗，用户可继续执行
    } catch (e) {
      proxy.$modal.msgError('保存入参失败：' + (e.message || e))
    } finally {
      saving.value = false
    }
  }

  /** 确认执行：校验必填，收集运行时值，调用 runOnce */
  async function confirmRun() {
    // 必填校验
    const missing = runParamDefs.value.filter((p) => !p.nullable && (!runForm[p.name] || String(runForm[p.name]).trim() === ''))
    if (missing.length > 0) {
      proxy.$modal.msgWarning('请填写必填入参：' + missing.map((p) => p.name).join('、'))
      return
    }
    running.value = true
    try {
      const userValues = buildRunUserValues()
      let data
      if (runIsFlow.value) {
        // 连接流任务：调用连接流现成的执行接口（后端 /connect/stream/run，认 id + input）
        const resp = await runStream({
          id: runFlowId.value,
          input: userValues
        })
        data = resp.data || resp
        // 一律把完整结果摊进弹窗：连接流内部节点失败（如钉钉 41020）不会让 success=false，
        // 只弹一句「执行成功」等于把问题藏起来 —— 必须让 trace 里的入参/出参可见。
        runResultData.value = data || {}
        runResultVisible.value = true
        if (data?.success === false) {
          proxy.$modal.msgError('执行失败：' + (data.error || '未知错误'))
        } else if ((data?.output?.warning_count ?? 0) > 0) {
          // 有节点 warning（业务失败但没中断流程）—— 不能报「成功」，否则用户以为消息发出去了
          proxy.$modal.msgWarning(`执行完成，但有 ${data.output.warning_count} 个节点告警，请查看执行结果`)
          getList()
        } else {
          proxy.$modal.msgSuccess('连接流执行成功，耗时 ' + (data?.elapsedMs ?? '?') + ' ms')
          // 执行成功后刷新列表，更新任务状态等全局参数
          getList()
        }
      } else {
        const resp = await runConnectJobOnce({
          id: runJobId.value,
          inputParams: JSON.stringify(userValues)
        })
        data = resp.data || resp
        if (data?.success === false) {
          proxy.$modal.msgError('执行失败：' + (data.error || '未知错误'))
        } else {
          proxy.$modal.msgSuccess('执行成功，耗时 ' + (data?.elapsedMs ?? '?') + ' ms')
          // 执行成功后刷新列表，更新任务状态等全局参数
          getList()
        }
      }
      runOpen.value = false
    } catch (e) {
      proxy.$modal.msgError('执行异常：' + (e.message || e))
    } finally {
      running.value = false
    }
  }
</script>

<style lang="scss" scoped>
/* 卡片列表通用样式（头部 / 筛选行 / 批量条 / 网格 / 卡片）
   ⚠️ 必须 @use，不能 @import；样式块也必须带 lang="scss" */
@use '../components/cardList' as *;

.import-drop-zone {
  margin-top: 12px;
  border: 1.5px dashed var(--el-border-color);
  border-radius: 8px;
  padding: 36px 24px;
  min-height: 160px;
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  gap: 8px;
  text-align: center;
  background: #fafafa;
  transition: all 0.2s;
  cursor: pointer;
}
.import-drop-zone:hover {
  border-color: var(--el-color-primary-light-5);
  background: var(--el-color-primary-light-9);
}
.import-drop-zone.is-dragover {
  border-color: var(--el-color-primary);
  border-width: 2px;
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}
.import-drop-icon {
  font-size: 44px;
  color: var(--el-color-primary);
  opacity: 0.85;
}
.import-drop-title {
  font-size: 15px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.import-drop-sub {
  font-size: 13px;
  color: #909399;
  display: flex;
  align-items: center;
  gap: 4px;
}

/* 立即执行：入参逐行卡片式一长条 */
.run-params {
  display: flex;
  flex-direction: column;
  gap: 14px;
  max-height: 56vh;
  overflow-y: auto;
  padding-right: 6px;
}
.run-param-item {
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 8px;
  padding: 12px 14px;
  background: var(--el-fill-color-blank);
}
.run-param-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}
.run-param-name {
  font-weight: 600;
  font-size: 14px;
  color: var(--el-text-color-primary);
}
.required-star {
  color: var(--el-color-danger);
  margin-left: 2px;
}
.run-param-tip {
  color: var(--el-color-info);
  cursor: help;
}
.run-param-default {
  color: #909399;
  font-size: 12px;
  margin-top: 4px;
}

/* 批量导入：执行间隔非法时标红该输入框并给出原因 */
.is-interval-error :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px var(--el-color-danger) inset;
}
.interval-error-tip {
  color: var(--el-color-danger);
  font-size: 12px;
  line-height: 1.4;
  margin-top: 4px;
}
/* 按天/按周/按月任务：间隔留空，显示沿用中的原 cron */
.interval-raw-tip {
  color: #909399;
  font-size: 12px;
  line-height: 1.4;
  margin-top: 4px;
  word-break: break-all;
}
</style>
