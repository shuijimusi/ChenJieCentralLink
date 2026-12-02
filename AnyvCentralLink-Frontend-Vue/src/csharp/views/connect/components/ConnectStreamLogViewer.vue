<template>
  <div class="stream-log-viewer">
    <div v-if="title" class="stream-log-title">{{ title }}</div>
    <el-table v-loading="loading" :data="logList" size="small" border :max-height="height" style="width:100%">
      <el-table-column label="时间" prop="createTime" width="165" />
      <el-table-column label="级别" width="76" align="center">
        <template #default="{ row }">
          <el-tag :type="levelTag(row.logLevel)" size="small">{{ row.logLevel }}</el-tag>
        </template>
      </el-table-column>
      <el-table-column label="LogId" width="275">
        <template #default="{ row }">{{ row.logId || '-' }}</template>
      </el-table-column>
      <el-table-column label="内容" prop="message" class-name="log-ellipsis" />
      <el-table-column label="操作" width="76" align="center" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="showDetail(row)">详情</el-button>
        </template>
      </el-table-column>
    </el-table>
    <el-empty v-if="!loading && !logList.length" :image-size="60" description="暂无连接流日志" />

    <log-detail-dialog v-model="detailOpen" :log="detailRow" title="连接流日志详情" />
    <stream-run-trace-dialog v-model="traceOpen" :log-id="traceLogId" />
  </div>
</template>

<script setup name="ConnectStreamLogViewer">
  import { listJobLogs } from '@csharp/api/connect/jobs'
  import LogDetailDialog from './LogDetailDialog.vue'
  import StreamRunTraceDialog from './StreamRunTraceDialog.vue'

  const props = defineProps({
    logId: { type: String, default: '' },
    streamName: { type: String, default: '' },
    title: { type: String, default: '' },
    height: { type: [String, Number], default: 320 }
  })

  const loading = ref(false)
  const logList = ref([])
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

  function extractLogId(message) {
    const m = String(message || '').match(/logId=([a-f0-9]{32})/i)
    return m ? m[1] : ''
  }

  function fmt(d) {
    const p = (n) => String(n).padStart(2, '0')
    return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`
  }

  async function getList() {
    const now = new Date()
    // 与 JobLogController 的最大查询跨度保持一致，避免查看前一天的定时任务时找不到连接流日志
    const begin = new Date(now.getTime() - 3 * 24 * 3600 * 1000)
    const keyword = props.logId || props.streamName || ''
    loading.value = true
    try {
      const res = await listJobLogs({
        pageNum: 1,
        pageSize: 200,
        beginTime: fmt(begin),
        endTime: fmt(now),
        message: keyword,
        level: '',
        loggerName: 'ConnectStream'
      })
      logList.value = (res.data?.result || []).map((row) => ({
        ...row,
        logId: extractLogId(row.message)
      }))
    } finally {
      loading.value = false
    }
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

  watch(() => [props.logId, props.streamName], () => getList(), { immediate: true })
</script>

<style scoped>
  /* 内容：单行截断，不再用 hover 气泡显示全文（完整内容走「详情」） */
  :deep(.log-ellipsis .cell) {
    overflow: hidden;
    white-space: nowrap;
    text-overflow: ellipsis;
  }
  .stream-log-title {
    font-weight: 600;
    margin: 10px 0 8px;
  }

</style>
