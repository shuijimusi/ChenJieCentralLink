<template>
  <el-dialog v-model="visible" :title="title" width="1100px" top="4vh" append-to-body @open="onOpen">
    <!-- 筛选区：第一行 = 时间范围 + 内容 + 级别；第二行 = 日志来源 + 查询/重置（固定第二行） -->
    <div class="log-filter-bar">
      <div class="log-filter-row">
        <el-date-picker v-model="timeRange" class="log-filter-field" type="datetimerange" range-separator="至"
          start-placeholder="开始时间" end-placeholder="结束时间" value-format="YYYY-MM-DD HH:mm:ss"
          :clearable="false" :disabled-date="disabledDate" :default-time="defaultTime" />
        <el-input v-model="query.message" class="log-filter-field" placeholder="按内容筛选（如连接器名称 / 接口）"
          clearable @keyup.enter="handleQuery" />
        <el-select v-model="query.level" placeholder="级别" clearable style="width: 110px">
          <el-option label="Info" value="Info" />
          <el-option label="Warn" value="Warn" />
          <el-option label="Error" value="Error" />
          <el-option label="Debug" value="Debug" />
        </el-select>
      </div>
      <div class="log-filter-row">
        <el-select v-model="query.loggerNames" multiple clearable filterable class="log-source-select"
          placeholder="日志来源（可多选）" @change="handleQuery">
          <el-option v-for="s in loggerSources" :key="s.value" :label="s.label" :value="s.value" />
        </el-select>
        <el-button type="primary" icon="search" @click="handleQuery">查询</el-button>
        <el-button icon="refresh" @click="resetQuery">重置</el-button>
      </div>
    </div>

    <el-table v-loading="loading" :data="logList" height="460">
      <el-table-column label="时间" prop="createTime" width="170" />
      <el-table-column label="级别" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="levelTag(row.logLevel)" size="small">{{ row.logLevel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="来源" prop="loggerName" width="260" class-name="log-ellipsis" />
      <el-table-column label="内容" prop="message" class-name="log-ellipsis" />
      <el-table-column label="操作" width="70" align="center">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="showDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-model:total="total" v-model:page="pager.pageNum" v-model:limit="pager.pageSize" @pagination="getList" />

    <!-- 统一日志详情 -->
    <log-detail-dialog v-model="detailOpen" :log="detailRow" title="连接器日志详情" />
  </el-dialog>
</template>

<script setup name="BridgeLogDialog">
  import { listJobLogs } from '@csharp/api/connect/jobs'
  import LogDetailDialog from '../components/LogDetailDialog.vue'

  const props = defineProps({
    modelValue: { type: Boolean, default: false },
    // 弹窗标题
    title: { type: String, default: '连接器日志' }
  })
  const emit = defineEmits(['update:modelValue'])

  // 日志来源选项：label 为中文展示，value 为后端 LoggerName 的模糊匹配关键字。
  // 每项同时覆盖「控制层 Controller」与「服务层 Service」两处日志来源；
  // 多个关键字用英文逗号分隔，后端按逗号拆分后以 OR 连接（任一命中即返回）。
  const loggerSources = [
    { label: '连接器日志', value: 'BridgeInfoService,BridgeController' },
    { label: 'API配置日志', value: 'BridgeApiConfigService,BridgeApiConfigController' },
    { label: 'SQL配置日志', value: 'BridgeSqlConfigService,BridgeSqlConfigController' },
    { label: '金蝶SDK配置日志', value: 'BridgeKingdeeSDKConfigService,BridgeKingdeeSDKConfigController' },
    { label: 'MCP配置日志', value: 'BridgeMcpConfigService,BridgeMcpConfigController' }
  ]
  const allSourceValues = loggerSources.map((s) => s.value)

  const visible = computed({
    get: () => props.modelValue,
    set: (val) => emit('update:modelValue', val)
  })

  const loading = ref(false)
  const logList = ref([])
  const total = ref(0)
  const pager = reactive({ pageNum: 1, pageSize: 20 })
  const query = reactive({ message: '', level: '', loggerNames: [...allSourceValues] })
  const timeRange = ref([])

  const detailOpen = ref(false)
  const detailRow = ref(null)

  // 打开弹窗：默认最近24小时，首次加载
  function onOpen() {
    // 每次打开都恢复默认：日志来源五个全选
    query.loggerNames = [...allSourceValues]
    if (!timeRange.value || timeRange.value.length !== 2) {
      const now = new Date()
      const begin = new Date(now.getTime() - 24 * 3600 * 1000)
      timeRange.value = [fmt(begin), fmt(now)]
    }
    pager.pageNum = 1
    getList()
  }

  function fmt(d) {
    const p = (n) => String(n).padStart(2, '0')
    return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
  }

  // 日志最多可查 3 天内的
  const MAX_DAYS = 3

  function disabledDate(time) {
    // 禁用 3 天前与未来日期
    return time.getTime() < Date.now() - MAX_DAYS * 86400 * 1000 || time.getTime() > Date.now()
  }

  const defaultTime = ref([new Date(2000, 0, 1, 0, 0, 0), new Date(2000, 0, 1, 23, 59, 59)])

  function getList() {
    if (!timeRange.value || timeRange.value.length !== 2) {
      proxy.$modal.msgWarning('请选择时间范围')
      return
    }
    if (new Date(timeRange.value[1]) - new Date(timeRange.value[0]) > MAX_DAYS * 86400 * 1000) {
      proxy.$modal.msgWarning(`日志最多只能查询 ${MAX_DAYS} 天内的`)
      return
    }
    loading.value = true
    listJobLogs({
      pageNum: pager.pageNum,
      pageSize: pager.pageSize,
      beginTime: timeRange.value[0],
      endTime: timeRange.value[1],
      message: query.message,
      level: query.level,
      // 多选值用英文逗号拼接后交给后端（后端按逗号拆分做 OR 模糊匹配）；
      // 全部取消（清空）时按"五个全选"处理，即仍然只查全部连接器来源
      loggerName: (query.loggerNames.length ? query.loggerNames : allSourceValues).join(',')
    })
      .then((res) => {
        logList.value = res.data.result || []
        total.value = res.data.totalNum || 0
      })
      .finally(() => (loading.value = false))
  }

  function handleQuery() {
    pager.pageNum = 1
    getList()
  }

  function resetQuery() {
    query.message = ''
    query.level = ''
    query.loggerNames = [...allSourceValues]
    const now = new Date()
    timeRange.value = [fmt(new Date(now.getTime() - 24 * 3600 * 1000)), fmt(now)]
    pager.pageNum = 1
    getList()
  }

  function showDetail(row) {
    detailRow.value = row
    detailOpen.value = true
  }

  function levelTag(level) {
    switch (level) {
      case 'Error':
      case 'Fatal':
        return 'danger'
      case 'Warn':
        return 'warning'
      case 'Debug':
      case 'Trace':
        return 'info'
      default:
        return 'primary'
    }
  }

  const { proxy } = getCurrentInstance()
</script>

<style scoped>
  /* 来源/内容：单行截断，不再用 hover 气泡显示全文（完整内容走「详情」） */
  :deep(.log-ellipsis .cell) {
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }
  /* 筛选区：上下两行固定 —— 第一行 时间/内容/级别，第二行 来源/查询/重置 */
  .log-filter-bar {
    display: flex;
    flex-direction: column;
    gap: 10px;
    margin-bottom: 12px;
  }
  .log-filter-row {
    display: flex;
    align-items: center;
    gap: 10px;
    flex-wrap: wrap;
  }
  /* 时间范围与内容筛选强制等宽（同一尺寸），级别保持定宽 */
  .log-filter-field {
    width: 280px;
    flex: 0 0 auto;
  }

  /* 日志来源多选：固定 660px，标签全部展示（不折叠 +N）不压缩尺寸 */
  .log-source-select {
    width: 660px;
    flex: 0 0 auto;
  }


</style>
