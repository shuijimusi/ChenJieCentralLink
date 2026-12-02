<template>
  <div v-if="trace.length" class="trace-list">
    <div v-for="(t, i) in trace" :key="i" class="trace-item" :class="'st-' + normStatus(t.status)">
      <div class="trace-head">
        <el-tag size="small" :type="tagOf(t.status)">{{ t.status }}</el-tag>
        <span class="trace-label">{{ i + 1 }}. {{ t.label || t.shape }}</span>
        <span class="trace-shape">{{ t.shape }}</span>
        <span v-if="t.elapsedMs != null" class="trace-ms">{{ t.elapsedMs }}ms</span>
      </div>
      <div v-if="t.message" class="trace-msg">{{ t.message }}</div>
      <!-- 入参/出参是排查的关键：钉钉的 ok=false / errcode / errmsg / response 全在出参里。
           后端只有 bridge 节点会填充这两个字段，其余节点为 null，所以按需渲染。 -->
      <div v-if="hasIo(t)" class="trace-io">
        <div v-if="hasKeys(t.inputs)" class="io-block">
          <div class="io-title">入参（实际发给连接器的）</div>
          <pre class="io-pre">{{ pretty(t.inputs) }}</pre>
        </div>
        <div v-if="hasKeys(t.outputs)" class="io-block">
          <div class="io-title">出参（连接器返回的原文）</div>
          <pre class="io-pre">{{ pretty(t.outputs) }}</pre>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup name="StreamTraceList">
// 连接流执行轨迹的统一渲染（含每个节点的实际入参/出参）。
// 三处入口共用：连接流列表「执行」/ 定时任务「立即执行」/ 定时任务「测试执行」——
// 各写一份必然导致「一处能看到错误、另一处只弹一句成功」。
defineProps({
  // 后端 StreamRunResult.trace（StreamTraceItem[]）
  trace: { type: Array, default: () => [] }
})

/** 状态归一：skipped / skip 都是引擎里的"跳过"语义，统一按 warning 着色 */
function normStatus(status) {
  if (status === 'error') return 'error'
  if (status === 'warning' || status === 'skipped' || status === 'skip') return 'warning'
  return 'ok'
}

/** 轨迹项状态 → el-tag 类型 */
function tagOf(status) {
  const s = normStatus(status)
  if (s === 'error') return 'danger'
  if (s === 'warning') return 'warning'
  return 'success'
}

/** 对象是否有可展示的键（后端未填充入参/出参时为 null / undefined） */
function hasKeys(obj) {
  return !!obj && typeof obj === 'object' && Object.keys(obj).length > 0
}

/** 该轨迹项是否带入参或出参（只有 bridge 节点有） */
function hasIo(t) {
  return hasKeys(t?.inputs) || hasKeys(t?.outputs)
}

/** 后端对象 → 缩进 JSON 文本；序列化失败退化成 String()，不让展示层把结果弹窗搞崩 */
function pretty(obj) {
  if (obj === null || obj === undefined) return ''
  if (typeof obj === 'string') return obj
  try {
    return JSON.stringify(obj, null, 2)
  } catch (e) {
    return String(obj)
  }
}
</script>

<style scoped>
.trace-list {
  max-height: 460px;
  overflow-y: auto;
}

.trace-item {
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 8px 10px;
  margin-bottom: 8px;
}

/* 失败/警告的节点在长列表里一眼跳出来 */
.trace-item.st-error {
  border-color: #f56c6c;
}

.trace-item.st-warning {
  border-color: #e6a23c;
}

.trace-head {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}

.trace-label {
  font-weight: 600;
}

.trace-shape,
.trace-ms {
  font-size: 12px;
  color: #909399;
}

.trace-msg {
  margin-top: 4px;
  font-size: 12px;
  color: #606266;
  white-space: pre-wrap;
  word-break: break-all;
}

.trace-io {
  margin-top: 6px;
}

.io-block + .io-block {
  margin-top: 6px;
}

.io-title {
  font-size: 12px;
  color: #909399;
  margin-bottom: 2px;
}

.io-pre {
  margin: 0;
  background: #f5f7fa;
  padding: 8px;
  border-radius: 4px;
  max-height: 240px;
  overflow: auto;
  font-size: 12px;
  line-height: 1.5;
  white-space: pre-wrap;
  word-break: break-all;
}
</style>
