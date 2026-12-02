<template>
  <div class="stream-run-trace" v-loading="loading">
    <el-empty v-if="!loading && !runLog" :image-size="60"
      description="该次执行暂无结构化报告（历史日志或报告表尚未启用），可查看下方原始日志" />

    <template v-else-if="runLog">
      <div class="run-summary">
        <div class="run-title">
          <span>{{ runLog.streamName || ('连接流 #' + runLog.streamId) }}</span>
          <el-tag :type="runLog.success ? 'success' : 'danger'" effect="dark">
            {{ runLog.success ? '执行成功' : '执行失败' }}
          </el-tag>
          <el-button v-if="runLog.logId" link type="primary" size="small" @click="copyLogId">复制 LogId</el-button>
        </div>
        <div class="run-meta">
          <span>LogId：<b class="mono">{{ runLog.logId || '-' }}</b></span>
          <span>耗时：{{ runLog.elapsedMs ?? '-' }} ms</span>
          <span>时间：{{ runLog.createTime || '-' }}</span>
        </div>
      </div>

      <div class="run-section-title">执行输入</div>
      <pre class="run-json">{{ pretty(runLog.input) }}</pre>

      <div class="run-section-title">
        执行轨迹
        <span class="run-count">{{ traceSteps.length }} 步</span>
      </div>
      <el-timeline class="run-timeline">
        <el-timeline-item v-for="(step, index) in traceSteps" :key="index"
          :color="stepColor(step.status)" placement="top">
          <div class="trace-card" :class="{ 'trace-error': isError(step.status) }">
            <div class="trace-head">
              <span class="trace-index">#{{ index + 1 }}</span>
              <strong class="trace-label">{{ step.label }}</strong>
              <el-tag :type="statusTag(step.status)" size="small">{{ step.status }}</el-tag>
              <span class="trace-shape">{{ shapeLabel(step.shape) }}</span>
              <span class="trace-elapsed">{{ step.elapsedMs ?? 0 }} ms</span>
            </div>
            <div v-if="step.message" class="trace-message">{{ step.message }}</div>

            <div v-if="hasData(step.inputs) || hasData(step.outputs)" class="trace-data-grid">
              <div v-if="hasData(step.inputs)" class="trace-data-block">
                <div class="trace-data-title">入参 / 业务数据</div>
                <pre class="run-json trace-json">{{ pretty(step.inputs) }}</pre>
              </div>
              <div v-if="hasData(step.outputs)" class="trace-data-block">
                <div class="trace-data-title">出参 / 业务数据</div>
                <pre class="run-json trace-json">{{ pretty(step.outputs) }}</pre>
              </div>
            </div>
          </div>
        </el-timeline-item>
      </el-timeline>

      <div class="run-section-title">最终输出</div>
      <pre class="run-json run-output">{{ pretty(runLog.output) }}</pre>

      <template v-if="runLog.error">
        <div class="run-section-title run-error-title">错误信息</div>
        <pre class="run-json run-json-error">{{ runLog.error }}</pre>
      </template>
    </template>
  </div>
</template>

<script setup name="StreamRunTrace">
  import { getStreamRunLog } from '@csharp/api/connect/stream'

  const props = defineProps({
    logId: { type: String, default: '' }
  })
  const { proxy } = getCurrentInstance()

  const loading = ref(false)
  const runLog = ref(null)

  const traceSteps = computed(() => {
    const trace = runLog.value?.trace
    if (!Array.isArray(trace)) return []
    return trace.map((step) => ({
      shape: step.shape ?? step.Shape ?? '',
      label: step.label ?? step.Label ?? '未命名节点',
      status: step.status ?? step.Status ?? 'ok',
      message: step.message ?? step.Message ?? '',
      elapsedMs: step.elapsedMs ?? step.ElapsedMs ?? 0,
      inputs: step.inputs ?? step.Inputs ?? null,
      outputs: step.outputs ?? step.Outputs ?? null
    }))
  })

  async function load() {
    runLog.value = null
    if (!props.logId) return
    loading.value = true
    try {
      const res = await getStreamRunLog(props.logId)
      runLog.value = res.data || null
    } catch (e) {
      runLog.value = null
    } finally {
      loading.value = false
    }
  }

  function pretty(value) {
    if (value === undefined || value === null) return '-'
    if (typeof value === 'string') {
      try {
        return JSON.stringify(JSON.parse(value), null, 2)
      } catch (e) {
        return value
      }
    }
    return JSON.stringify(value, null, 2)
  }

  function hasData(value) {
    if (value === undefined || value === null) return false
    if (Array.isArray(value)) return value.length > 0
    if (typeof value === 'object') return Object.keys(value).length > 0
    return String(value).length > 0
  }

  function isError(status) {
    return String(status).toLowerCase() === 'error'
  }

  function statusTag(status) {
    const s = String(status || '').toLowerCase()
    if (s === 'error') return 'danger'
    if (s === 'warning') return 'warning'
    if (s === 'skipped') return 'info'
    return 'success'
  }

  function stepColor(status) {
    const s = String(status || '').toLowerCase()
    if (s === 'error') return '#f56c6c'
    if (s === 'warning') return '#e6a23c'
    if (s === 'skipped') return '#909399'
    return '#67c23a'
  }

  function shapeLabel(shape) {
    const map = {
      'start-node': '开始',
      'bridge-node': '连接器',
      'branch-node': '条件分支',
      'while-node': '循环',
      'script-node': 'JS 脚本',
      'end-node': '结束',
      'gp-node': '全局参数'
    }
    return map[shape] || shape || '-'
  }

  async function copyLogId() {
    try {
      await navigator.clipboard.writeText(runLog.value.logId)
      proxy.$modal.msgSuccess('LogId 已复制')
    } catch (e) {
      proxy.$modal.msgError('复制失败，请手动选择 LogId')
    }
  }

  watch(() => props.logId, load, { immediate: true })
</script>

<style scoped>
  .stream-run-trace {
    min-height: 120px;
  }
  .run-summary {
    padding: 12px 14px;
    background: #f7f9fc;
    border: 1px solid #e4e7ed;
    border-radius: 8px;
    margin-bottom: 14px;
  }
  .run-title {
    display: flex;
    align-items: center;
    gap: 10px;
    font-size: 15px;
    font-weight: 600;
    flex-wrap: wrap;
  }
  .run-meta {
    display: flex;
    flex-wrap: wrap;
    gap: 20px;
    margin-top: 8px;
    color: #606266;
    font-size: 12px;
  }
  .mono {
    font-family: Consolas, Monaco, monospace;
    font-weight: normal;
  }
  .run-section-title {
    margin: 14px 0 8px;
    padding-left: 8px;
    border-left: 3px solid #409eff;
    font-weight: 600;
    color: #303133;
    line-height: 1.2;
  }
  .run-error-title {
    border-left-color: #f56c6c;
    color: #c45656;
  }
  .run-count {
    margin-left: 8px;
    color: #909399;
    font-weight: normal;
    font-size: 12px;
  }
  .run-json {
    margin: 0;
    padding: 10px 12px;
    background: #f7f9fc;
    border: 1px solid #e4e7ed;
    border-radius: 6px;
    max-height: 280px;
    overflow: auto;
    white-space: pre-wrap;
    word-break: break-all;
    font-size: 12px;
    line-height: 1.65;
    color: #303133;
  }
  .run-output {
    max-height: 360px;
  }
  .run-json-error {
    background: #fef0f0;
    border-color: #fde2e2;
    color: #c45656;
  }
  .run-timeline {
    padding-left: 4px;
  }
  .trace-card {
    border: 1px solid #e4e7ed;
    border-radius: 8px;
    padding: 10px 12px;
    background: #fff;
  }
  .trace-error {
    border-color: #fbc4c4;
    background: #fffafa;
  }
  .trace-head {
    display: flex;
    align-items: center;
    gap: 8px;
    flex-wrap: wrap;
  }
  .trace-index {
    color: #909399;
    font-family: Consolas, Monaco, monospace;
    font-size: 12px;
  }
  .trace-label {
    color: #303133;
  }
  .trace-shape {
    color: #909399;
    font-size: 12px;
  }
  .trace-elapsed {
    margin-left: auto;
    color: #909399;
    font-size: 12px;
  }
  .trace-message {
    margin-top: 6px;
    color: #606266;
    font-size: 12px;
    line-height: 1.6;
    word-break: break-all;
  }
  .trace-data-grid {
    display: grid;
    grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
    gap: 10px;
    margin-top: 8px;
  }
  .trace-data-title {
    font-size: 12px;
    color: #409eff;
    margin-bottom: 4px;
    font-weight: 600;
  }
  .trace-json {
    max-height: 220px;
  }
</style>
