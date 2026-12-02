<template>
  <el-dialog v-model="visible" :title="title" width="900px" top="6vh" append-to-body class="log-detail-dialog">
    <div v-if="log" class="log-detail-body">
      <div class="log-detail-head">
        <el-tag :type="levelTag" effect="dark" size="large">{{ levelText }}</el-tag>
        <span class="log-detail-time">{{ timeText }}</span>
        <el-button v-if="logIdText" link type="primary" size="small" @click="copyLogId">复制 LogId</el-button>
      </div>

      <el-descriptions :column="2" border size="small" class="log-detail-desc">
        <el-descriptions-item label="LogId">
          <span class="log-mono">{{ logIdText || '-' }}</span>
        </el-descriptions-item>
        <el-descriptions-item label="来源">
          {{ loggerText || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="时间">
          {{ timeText || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="级别">
          <el-tag :type="levelTag" size="small">{{ levelText }}</el-tag>
        </el-descriptions-item>
      </el-descriptions>

      <div class="log-section-title">消息内容</div>
      <pre class="log-content">{{ messageText || '-' }}</pre>

      <template v-if="exceptionText">
        <div class="log-section-title log-error-title">异常信息</div>
        <pre class="log-content log-content-error">{{ exceptionText }}</pre>
      </template>

      <slot name="extra" />
    </div>

    <template #footer>
      <el-button @click="visible = false">关 闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup name="LogDetailDialog">
  const props = defineProps({
    modelValue: { type: Boolean, default: false },
    log: { type: Object, default: null },
    title: { type: String, default: '日志详情' }
  })
  const emit = defineEmits(['update:modelValue'])
  const { proxy } = getCurrentInstance()

  const visible = computed({
    get: () => props.modelValue,
    set: (val) => emit('update:modelValue', val)
  })

  const timeText = computed(() => props.log?.createTime || props.log?.CreateTime || '')
  const loggerText = computed(() => props.log?.loggerName || props.log?.LoggerName || '')
  const messageText = computed(() => props.log?.message || props.log?.Message || props.log?.jobMessage || '')
  const exceptionText = computed(() => props.log?.exception || props.log?.Exception || '')
  const logIdText = computed(() => props.log?.logId || props.log?.LogId || props.log?.traceId || props.log?.TraceId || '')
  const levelText = computed(() => props.log?.logLevel || props.log?.LogLevel || (props.log?.status === '1' ? 'Error' : 'Info'))

  const levelTag = computed(() => {
    switch (levelText.value) {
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
  })

  async function copyLogId() {
    if (!logIdText.value) return
    try {
      await navigator.clipboard.writeText(logIdText.value)
      proxy.$modal.msgSuccess('LogId 已复制')
    } catch (e) {
      proxy.$modal.msgError('复制失败，请手动选择 LogId')
    }
  }
</script>

<style scoped>
  .log-detail-body {
    padding: 2px 4px;
  }
  .log-detail-head {
    display: flex;
    align-items: center;
    gap: 12px;
    margin-bottom: 12px;
  }
  .log-detail-time {
    color: #606266;
    font-size: 13px;
  }
  .log-detail-desc {
    margin-bottom: 14px;
  }
  .log-mono {
    font-family: Consolas, Monaco, monospace;
    font-size: 12px;
    word-break: break-all;
  }
  .log-section-title {
    margin: 12px 0 6px;
    font-weight: 600;
    color: #303133;
    border-left: 3px solid #409eff;
    padding-left: 8px;
    line-height: 1.2;
  }
  .log-error-title {
    border-left-color: #f56c6c;
    color: #c45656;
  }
  .log-content {
    margin: 0;
    padding: 12px;
    background: #f7f9fc;
    border: 1px solid #e4e7ed;
    border-radius: 6px;
    max-height: 360px;
    overflow: auto;
    white-space: pre-wrap;
    word-break: break-all;
    font-size: 12px;
    line-height: 1.7;
    color: #303133;
  }
  .log-content-error {
    background: #fef0f0;
    border-color: #fde2e2;
    color: #c45656;
  }
</style>
