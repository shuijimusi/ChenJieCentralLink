<template>
  <el-dialog v-model="visible" title="定时任务日志" width="1100px" top="4vh" append-to-body @open="onOpen">
    <!-- 筛选行：横向长条布局 -->
    <div class="log-filter-bar">
      <el-date-picker v-model="timeRange" type="datetimerange" range-separator="至" start-placeholder="开始时间"
        end-placeholder="结束时间" value-format="YYYY-MM-DD HH:mm:ss" :clearable="false"
        :disabled-date="disabledDate" :default-time="defaultTime" style="width: 360px" />
      <el-input v-model="query.message" placeholder="按内容筛选（如任务名称）" clearable style="width: 200px"
        @keyup.enter="handleQuery" />
      <el-select v-model="query.level" placeholder="级别" clearable style="width: 110px">
        <el-option label="Info" value="Info" />
        <el-option label="Warn" value="Warn" />
        <el-option label="Error" value="Error" />
        <el-option label="Debug" value="Debug" />
      </el-select>
      <el-input v-model="query.loggerName" placeholder="Logger 包含" clearable style="width: 150px"
        @keyup.enter="handleQuery" />
      <el-button type="primary" icon="search" @click="handleQuery">查询</el-button>
      <el-button icon="refresh" @click="resetQuery">重置</el-button>
    </div>

    <el-table v-loading="loading" :data="logList" height="460">
      <el-table-column label="时间" prop="createTime" width="170" />
      <el-table-column label="级别" width="80" align="center">
        <template #default="{ row }">
          <el-tag :type="levelTag(row.logLevel)" size="small">{{ row.logLevel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="来源" prop="loggerName" width="210" class-name="log-ellipsis" />
      <el-table-column label="LogId" width="280">
        <template #default="{ row }">
          <span class="log-id">{{ row.logId || '-' }}</span>
        </template>
      </el-table-column>
      <el-table-column label="内容" prop="message" class-name="log-ellipsis" />
      <el-table-column label="操作" width="70" align="center">
        <template #default="{ row }">
          <el-button text type="primary" size="small" @click="showDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>

    <pagination v-model:total="total" v-model:page="pager.pageNum" v-model:limit="pager.pageSize" @pagination="getList" />

    <!-- 普通日志详情（HTTP 任务，或查不到连接流执行报告时） -->
    <log-detail-dialog v-model="detailOpen" :log="detailRow" title="定时任务日志详情">
      <template #extra>
        <el-alert v-if="flowReportMissing" type="warning" :closable="false" show-icon style="margin-top: 12px"
          title="这条 FLOW 任务日志没有关联到连接流执行报告：可能是旧版本后端写入的日志。后端升级/重启后，新执行的连接流任务会带上同一个 logId，即可查看完整执行轨迹。" />
      </template>
    </log-detail-dialog>

    <!-- 连接流执行报告：与连接流日志的「详情」同一个弹窗 -->
    <stream-run-trace-dialog v-model="traceOpen" :log-id="traceLogId" />
  </el-dialog>
</template>

<script setup name="JobLogDialog">
  import { listJobLogs } from '@csharp/api/connect/jobs'
  import { getStreamRunLog } from '@csharp/api/connect/stream'
  import LogDetailDialog from '../components/LogDetailDialog.vue'
  import StreamRunTraceDialog from '../components/StreamRunTraceDialog.vue'

  const props = defineProps({
    modelValue: { type: Boolean, default: false }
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
  const query = reactive({ message: '', level: '', loggerName: 'Job_' })
  const timeRange = ref([])

  const detailOpen = ref(false)
  const detailRow = ref(null)
  // 连接流执行报告（FLOW 任务）：与连接流日志的「详情」共用同一个弹窗
  const traceOpen = ref(false)
  const traceLogId = ref('')
  // FLOW 日志但查不到执行报告（通常是旧版本后端没把 logId 传给连接流）
  const flowReportMissing = ref(false)

  // 打开弹窗：默认最近24小时，首次加载
  function onOpen() {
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
      loggerName: query.loggerName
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

  function extractLogId(message) {
    const m = String(message || '').match(/logId=([a-f0-9]{32})/i)
    return m ? m[1] : ''
  }

  function handleQuery() {
    pager.pageNum = 1
    getList()
  }

  function resetQuery() {
    query.message = ''
    query.level = ''
    query.loggerName = 'Job_'
    const now = new Date()
    timeRange.value = [fmt(new Date(now.getTime() - 24 * 3600 * 1000)), fmt(now)]
    pager.pageNum = 1
    getList()
  }

  async function showDetail(row) {
    const flowLogId = row.logId || extractLogId(row.message)
    flowReportMissing.value = false
    // 能查到结构化执行报告 = 这条是连接流任务的日志 → 直接打开「连接流执行报告」
    // （与连接流日志点「详情」看到的完全一致；HTTP 任务查不到报告，回退普通日志详情）
    if (flowLogId) {
      try {
        const res = await getStreamRunLog(flowLogId)
        if (res?.data) {
          traceLogId.value = flowLogId
          traceOpen.value = true
          return
        }
      } catch (e) {
        // 查询失败按普通日志处理，不打断查看
      }
    }
    // 明确是 FLOW 任务的日志却查不到报告：提示可能是旧后端没串上 logId
    flowReportMissing.value = /\[定时任务-FLOW\]|FlowId=/.test(String(row.message || ''))
    detailRow.value = { ...row, logId: flowLogId }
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
