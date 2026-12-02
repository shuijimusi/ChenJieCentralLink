<template>
  <el-dialog :model-value="visible" title="执行结果" width="900px" append-to-body
    @update:model-value="(v) => emit('update:visible', v)">
    <el-alert :title="success ? '执行成功' : '执行失败'"
      :type="success ? 'success' : 'error'" :closable="false" show-icon />
    <div v-if="logId" style="margin-top:8px;color:#909399;font-size:12px">
      LogId：<span style="font-family:Consolas,monospace">{{ logId }}</span>
    </div>
    <div v-if="errorText"
      style="margin-top:12px;color:#f56c6c;white-space:pre-wrap;word-break:break-all">{{ errorText }}</div>

    <!-- 执行轨迹：入参/出参的渲染统一交给 StreamTraceList（三个入口共用同一套），
         钉钉的 ok=false / errcode / errmsg / response 这类失败细节在这里直接可见，
         不用再去翻服务器日志猜「错哪了」。 -->
    <div v-if="trace.length" style="margin-top:12px">
      <div style="font-weight:600;margin-bottom:6px">执行轨迹</div>
      <stream-trace-list :trace="trace" />
    </div>

    <!-- 业务数据：结束节点带回的 output.data，自动出表格，不用去读 JSON -->
    <template v-if="dataTables.length">
      <div style="margin-top:14px;font-weight:600">业务数据</div>
      <div v-for="(tb, ti) in dataTables" :key="ti" style="margin-top:8px">
        <div v-if="dataTables.length > 1" style="font-size:12px;color:#909399;margin-bottom:4px">{{ tb.title }}</div>
        <el-table :data="tb.rows" size="small" border max-height="300" style="width:100%">
          <el-table-column v-for="c in tb.columns" :key="c" :prop="c" :label="c" show-overflow-tooltip min-width="110" />
        </el-table>
      </div>
      <div v-if="truncated" style="margin-top:6px;font-size:12px;color:#e6a23c">
        ⚠️ 数据量超过单次返回上限（200 条/列），已截断；需要全量请走 SQL 连接器分页取数
      </div>
    </template>

    <div style="margin-top:12px;font-weight:600">最终输出</div>
    <pre style="background:#f5f7fa;padding:12px;border-radius:6px;max-height:280px;overflow:auto">{{ outputText }}</pre>

    <template #footer>
      <el-button type="primary" @click="emit('update:visible', false)">关闭</el-button>
    </template>
  </el-dialog>
</template>

<script setup name="RunResultDialog">
// 连接流执行结果的统一展示弹窗。三处入口共用（连接流列表「执行」/ 定时任务「立即执行」/ 定时任务「测试执行」），
// 避免各写一份导致「一边能看到错误、另一边只弹一句成功」。
// props.result 直接吃后端 /connect/stream/run 的 data（StreamRunResult）。
import { computed } from 'vue'
import StreamTraceList from './StreamTraceList.vue'

const props = defineProps({
  visible: { type: Boolean, default: false },
  result: { type: Object, default: () => ({}) }
})
const emit = defineEmits(['update:visible'])

const success = computed(() => props.result?.success === true)
const logId = computed(() => props.result?.logId || props.result?.LogId || '')
const errorText = computed(() => props.result?.error || props.result?.Error || '')
// trace 兼容 camelCase / PascalCase（后端序列化策略不同时两边都认）
const trace = computed(() => props.result?.trace || props.result?.Trace || [])
const outputText = computed(() => {
  const out = props.result?.output ?? props.result?.Output ?? {}
  return typeof out === 'string' ? out : pretty(out)
})
const truncated = computed(() => props.result?.output?.data?.__capture_truncated === true)

// ============ 业务数据：结束节点带回的 output.data，自动渲染成表格 ============
// 后端 ConnectStreamService.CaptureEndOutput 把「结束节点捕获到的数据」放进 output.data，
// 形态有三种，这里统一归一成「若干张表」：
//   ① 数组                → 一张表（每项一行）
//   ② 每个键都是数组       → SQL 多行的列式聚合（{报工单数:[18],报工数量:[38555]}）→ 转置成一张宽表
//   ③ 混合                → 标量合成「字段」表，数组/对象各自成表
// 引擎内部字段（__sql_total / __capture_truncated）不展示，避免污染业务表格。
const dataTables = computed(() => {
  const d = props.result?.output?.data
  if (d === null || d === undefined || typeof d !== 'object') return []
  const tables = []
  const push = (title, rows) => {
    if (!Array.isArray(rows) || !rows.length) return
    const columns = []
    rows.forEach((r) => Object.keys(r || {}).forEach((k) => { if (!columns.includes(k)) columns.push(k) }))
    if (columns.length) tables.push({ title, rows, columns })
  }
  if (Array.isArray(d)) {
    push('数据', d)
    return tables
  }
  const entries = Object.entries(d).filter(([k]) => !k.startsWith('__'))
  // 形态②：全部是数组 → 转置
  if (entries.length && entries.every(([, v]) => Array.isArray(v))) {
    const n = Math.max(...entries.map(([, v]) => v.length))
    push('数据', Array.from({ length: n }, (_, i) => Object.fromEntries(entries.map(([k, v]) => [k, v[i] ?? null]))))
    return tables
  }
  // 形态③：混合
  const scalars = entries.filter(([, v]) => v === null || typeof v !== 'object')
  if (scalars.length) push('字段', [Object.fromEntries(scalars)])
  entries.filter(([, v]) => Array.isArray(v)).forEach(([k, v]) => push(k, v))
  entries.filter(([, v]) => v && !Array.isArray(v) && typeof v === 'object').forEach(([k, v]) => push(k, [v]))
  return tables
})

// ============ 最终输出 ============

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
