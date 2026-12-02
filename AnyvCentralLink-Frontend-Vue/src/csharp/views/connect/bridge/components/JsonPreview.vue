<template>
  <div class="json-viewer-wrap">
    <!-- 顶部提示（红字）：用于「响应过大已截断」这类需要用户注意的说明 -->
    <div v-if="notice" class="json-viewer-notice">{{ notice }}</div>
    <div
      ref="boxRef"
      class="json-viewer"
      :style="{ maxHeight: maxHeight + 'px' }"
      @scroll.passive="onScroll"
    >
      <div class="json-viewer-spacer" :style="{ height: totalHeight + 'px' }">
        <div
          v-for="item in visibleItems"
          :key="item.index"
          class="json-viewer-line"
          :style="{ transform: `translateY(${item.index * LINE_H}px)` }"
        >{{ item.text }}</div>
      </div>
      <div v-if="!rowCount" class="json-viewer-empty">{{ emptyText }}</div>
    </div>
    <button
      v-if="text"
      type="button"
      class="json-viewer-copy"
      :title="copied ? '已复制' : '复制完整原文'"
      @click.stop="copyText"
    >{{ copied ? '已复制' : '复制原文' }}</button>
  </div>
</template>

<script setup>
/**
 * 超大 JSON 文本的虚拟滚动查看器：
 * 完整文本仍保留在内存/页面数据里，但只把可视区域的几十行挂到 DOM，
 * 几十万行、几十 MB 的 JSON 全量展示也不会因整段文本一次性布局而卡死。
 *
 * 由于虚拟滚动只渲染可视行，鼠标全选只能复制到屏幕上的部分内容，
 * 右上角提供「复制原文」按钮：一键把完整 JSON 原文复制到剪贴板。
 */
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { ElMessage } from 'element-plus'

const props = defineProps({
  // 待展示的完整文本（内部按行虚拟化渲染）
  text: { type: String, default: '' },
  // 容器最大高度
  maxHeight: { type: Number, default: 400 },
  emptyText: { type: String, default: '（无内容）' },
  // 顶部红色提示文案（如「响应过大已截断」）；为空则不占位
  notice: { type: String, default: '' }
})

const LINE_H = 20 // 固定行高，与样式 line-height 保持一致
const OVERSCAN = 10 // 上下额外预渲染行数，保证快速滚动不露白

const boxRef = ref(null)
const scrollTop = ref(0)
const viewportH = ref(0)
const copied = ref(false)

// 按换行拆行（仅文本变化时重算一次；V8 子串共享底层大字符串，不会整份拷贝）
const rows = computed(() => {
  const t = props.text
  if (!t) return []
  return t.split('\n')
})
const rowCount = computed(() => rows.value.length)
const totalHeight = computed(() => rowCount.value * LINE_H)

const visibleItems = computed(() => {
  const list = rows.value
  const start = Math.max(0, Math.floor(scrollTop.value / LINE_H) - OVERSCAN)
  const end = Math.min(list.length, Math.ceil((scrollTop.value + viewportH.value) / LINE_H) + OVERSCAN)
  const items = []
  for (let i = start; i < end; i++) {
    items.push({ index: i, text: list[i] })
  }
  return items
})

function onScroll() {
  const el = boxRef.value
  if (!el) return
  scrollTop.value = el.scrollTop
  viewportH.value = el.clientHeight
}
function measure() {
  const el = boxRef.value
  if (el) viewportH.value = el.clientHeight
}

// 复制完整原文到剪贴板：优先 Clipboard API，失败降级为 textarea + execCommand
async function copyText() {
  const text = props.text
  if (!text) return
  let ok = false
  try {
    await navigator.clipboard.writeText(text)
    ok = true
  } catch (e) {
    const ta = document.createElement('textarea')
    ta.value = text
    ta.style.position = 'fixed'
    ta.style.opacity = '0'
    document.body.appendChild(ta)
    ta.select()
    try {
      ok = document.execCommand('copy')
    } finally {
      document.body.removeChild(ta)
    }
  }
  if (ok) {
    copied.value = true
    ElMessage.success('已复制原文')
    setTimeout(() => { copied.value = false }, 1500)
  } else {
    ElMessage.warning('复制失败，请手动全选复制')
  }
}

let ro = null
onMounted(() => {
  measure()
  if (typeof ResizeObserver !== 'undefined') {
    ro = new ResizeObserver(measure)
    if (boxRef.value) ro.observe(boxRef.value)
  }
})
onBeforeUnmount(() => {
  if (ro) ro.disconnect()
})
</script>

<style scoped>
.json-viewer-wrap {
  position: relative;
}
.json-viewer-notice {
  margin-bottom: 6px;
  padding: 6px 10px;
  color: #f56c6c;
  background: rgba(245, 108, 108, 0.08);
  border: 1px solid rgba(245, 108, 108, 0.35);
  border-radius: 4px;
  font-size: 12.5px;
  line-height: 1.7;
  white-space: normal;
}
.json-viewer {
  position: relative;
  overflow: auto;
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 8px 0 8px 16px;
  border-radius: 4px;
  margin: 0;
  font-family: Consolas, Monaco, 'Courier New', monospace;
  font-size: 13px;
  white-space: pre;
}
.json-viewer-spacer {
  position: relative;
  width: max-content;
  min-width: 100%;
}
.json-viewer-line {
  position: absolute;
  left: 0;
  top: 0;
  white-space: pre;
  line-height: 20px;
}
.json-viewer-empty {
  position: sticky;
  left: 0;
  color: #909399;
  font-size: 13px;
  line-height: 20px;
  white-space: normal;
}
.json-viewer-copy {
  position: absolute;
  top: 6px;
  right: 8px;
  z-index: 10;
  padding: 2px 10px;
  font-size: 12px;
  line-height: 20px;
  color: #409eff;
  background: rgba(30, 30, 30, 0.85);
  border: 1px solid rgba(64, 158, 255, 0.5);
  border-radius: 4px;
  cursor: pointer;
  user-select: none;
}
.json-viewer-copy:hover {
  background: rgba(64, 158, 255, 0.18);
  color: #79bbff;
}
</style>
