<template>
  <el-dialog v-model="visible" title="连接流日志" width="1180px" top="4vh" append-to-body @open="onOpen">
    <div class="log-filter-bar">
      <el-date-picker v-model="timeRange" type="datetimerange" range-separator="至"
        start-placeholder="开始时间" end-placeholder="结束时间" value-format="YYYY-MM-DD HH:mm:ss"
        :clearable="false" :disabled-date="disabledDate" :default-time="defaultTime" style="width: 360px" />
      <el-input v-model="query.message" placeholder="按内容 / 连接流名称 / LogId 筛选" clearable
        style="width: 260px" @keyup.enter="handleQuery" />
      <el-select v-model="query.level" placeholder="级别" clearable style="width: 110px">
        <el-option label="Info" value="Info" />
        <el-option label="Warn" value="Warn" />
        <el-option label="Error" value="Error" />
        <el-option label="Debug" value="Debug" />
      </el-select>
      <el-button type="primary" icon="search" @click="handleQuery">查询</el-button>
      <el-button icon="refresh" @click="resetQuery">重置</el-button>
    </div>

    <el-table v-loading="loading" :data="logList" height="480">
      <el-table-column label="时间" prop="createTime" width="170" />
      <el-table-column label="级别" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="levelTag(row.logLevel)" size="small">{{ row.logLevel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="LogId" width="275">
        <template #default="{ row }">
          <span class="log-id">{{ row.logId || '-' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="来源" prop="loggerName" width="230" class-name="log-ellipsis" />
      <el-table-column label="内容" prop="message" class-name="log-ellipsis" />
      <el-table-column label="操作" width="76" align="center" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-model:total="total" v-model:page="pager.pageNum" v-model:limit="pager.pageSize" @pagination="getList" />

    <log-detail-dialog v-model="detailOpen" :log="detailRow" title="连接流日志详情" />
    <stream-run-trace-dialog v-model="traceOpen" :log-id="traceLogId" />
  </el-dialog>
</template>

<script setup name="StreamLogDialog">
  import { listJobLogs } from '@csharp/api/connect/jobs'
  import LogDetailDialog from '../components/LogDetailDialog.vue'
  import StreamRunTraceDialog from '../components/StreamRunTraceDialog.vue'

  const props = defineProps({
    modelValue: { type: Boolean, default: false },
    streamName: { type: String, default: '' },
    logId: { type: String, default: '' }
  })
  const emit = defineEmits(['update:modelValue'])

  const visible = computed({
    get: () => props.modelValue,
    set: (val) => emit('update:modelValue', val)
  })

  const loading = ref(false)
  const logList = ref([])
  const total = ref(0)
  const pager = reactive({ pageNum: 1, pageSize: 20 })
  const query = reactive({ message: '', level: '' })
  const timeRange = ref([])
  const defaultTime = ref([new Date(2000, 0, 1, 0, 0, 0), new Date(2000, 0, 1, 23, 59, 59)])
  const detailOpen = ref(false)
  const detailRow = ref(null)
  const traceOpen = ref(false)
  const traceLogId = ref('')

  function showDetail(row) {
    if (row.logId) {
      traceLogId.value = row.logId
      traceOpen.value = true
      return
    }
    detailRow.value = row
    detailOpen.value = true
  }

  function fmt(d) {
    const p = (n) => String(n).padStart(2, '0')
    return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
  }

  function onOpen() {
    if (!timeRange.value || timeRange.value.length !== 2) {
      const now = new Date()
      timeRange.value = [fmt(new Date(now.getTime() - 24 * 3600 * 1000)), fmt(now)]
    }
    if (props.logId) query.message = props.logId
    else if (props.streamName && !query.message) query.message = props.streamName
    pager.pageNum = 1
    getList()
  }

  const MAX_DAYS = 3
  function disabledDate(time) {
    return time.getTime() < Date.now() - MAX_DAYS * 86400 * 1000 || time.getTime() > Date.now()
  }

  function extractLogId(message) {
    const m = String(message || '').match(/logId=([a-f0-9]{32})/i)
    return m ? m[1] : ''
  }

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
      loggerName: 'ConnectStream'
    })
      .then((res) => {
        logList.value = (res.data.result || []).map((row) => ({
          ...row,
          logId: extractLogId(row.message)
        }))
        total.value = res.data.totalNum || 0
      })
      .finally(() => (loading.value = false))
  }

  function handleQuery() {
    pager.pageNum = 1
    getList()
  }

  function resetQuery() {
    query.message = props.logId || ''
    query.level = ''
    const now = new Date()
    timeRange.value = [fmt(new Date(now.getTime() - 24 * 3600 * 1000)), fmt(now)]
    pager.pageNum = 1
    getList()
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
  .log-filter-bar {
    display: flex;
    align-items: center;
    gap: 10px;
    flex-wrap: wrap;
    margin-bottom: 12px;
  }
  .log-id {
    font-family: Consolas, monospace;
  }
</style>
