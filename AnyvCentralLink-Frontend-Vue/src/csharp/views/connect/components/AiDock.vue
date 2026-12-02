<template>
  <!-- 连接模块通用 AI 助手抽屉（连接器配置页 / 连接流画布页共用）：
       由页面顶部信息栏里的「AI 助手」按钮打开，弹窗内 × 关闭。
       浮层覆盖在页面之上（teleport 到 body），不占位、不挤压配置页；
       顶部/右侧/底部贴边（靠在最右边），仅左侧圆角浮在内容之上；
       面板头部有「时钟」历史会话、「+」新对话、「×」关闭弹窗；
       无遮罩且可穿透 —— 弹窗打开时主页面格式不变、依旧可点可滚动。

       位置说明：本组件原先放在 views/connect/bridge/components/ 下，
       连接流画布页也要用，故提到 views/connect/components/ 作为连接模块共用组件。
       逻辑完全由 props 驱动，不含任何连接器专属代码。 -->
  <el-drawer
    v-model="panelVisible"
    class="ai-dock-drawer"
    body-class="ai-dock-drawer__body"
    modal-class="ai-dock-mask"
    direction="rtl"
    size="480px"
    :with-header="false"
    :modal="false"
    modal-penetrable
    :lock-scroll="false"
    :close-on-click-modal="false"
    :destroy-on-close="false"
    append-to-body
    :style="popupRect"
  >
    <AiChatFloat
      v-model:visible="panelVisible"
      embedded
      show-close
      show-skill-picker
      :title="title"
      :context-prompt="contextPrompt"
      :context-prompt-first-only="contextPromptFirstOnly"
      :suggestions="suggestions"
      :skill-type="skillType"
      :persist-key="persistKey"
      :scope="scope"
      @turn-done="(e) => emit('turn-done', e)"
    />
  </el-drawer>
</template>

<script setup name="ConnectAiDock">
import { computed, nextTick, onBeforeUnmount, onDeactivated, onMounted, ref, watch } from 'vue'
import AiChatFloat from '@csharp/views/components/AiChat/AiChatFloat.vue'

const props = defineProps({
  // 展开状态（v-model:visible）：由页面顶部信息栏里的「AI 助手」按钮打开、弹窗内 × 关闭
  visible: {
    type: Boolean,
    default: false
  },
  /**
   * 场景上下文（各页面按当前状态动态生成，如「我要配置的连接器id=10176，type=SQL」）。
   * 它**并入用户消息**一起发给后端，不占 systemPrompt —— 见 AiChatFloat 的同名 prop 说明。
   */
  contextPrompt: {
    type: String,
    default: ''
  },
  /**
   * 是否只在「新对话的第一条消息」带上 contextPrompt（默认 false = 每条消息都带）。
   * 连接器配置页开启：上下文只有「我要配置的连接器id=…，type=…」这一条固定信息，不必每轮重复发。
   */
  contextPromptFirstOnly: {
    type: Boolean,
    default: false
  },
  // 快捷提问
  suggestions: {
    type: Array,
    default: () => []
  },
  // 连接器类型（SQL / API / KingdeeSDK / MCP，金蝶页传「金蝶SDK」）：
  // 透传给 AiChatFloat 的技能选择器，按技能名自动选中该类型对应的技能
  skillType: {
    type: String,
    default: ''
  },
  /**
   * 后端工具范围（scope）—— 透传给 AiChatFloat → 后端 PlatformToolsService.Build 的**硬边界**。
   *
   * 连接器配置页统一传 'bridge'（只放开查连接器 / 查入参 / 试跑 / 通用调用 / 工作区，
   * 刻意不含保存与 delete 类工具，配置必须由用户自己在页面上点保存）；
   * 连接流画布页传 'stream'（放开查连接器 / 生成并落库画布 / 建连接器 / 试跑，不含任何 delete 类工具）。
   *
   * ⚠️ 不传 = 后端 ceiling 为 null = **不限制**，AI 会拿到全部工具（含删连接器、删连接流、删数据源）。
   *    所以每个挂载本组件的页面都必须显式传。
   */
  scope: {
    type: String,
    default: ''
  },
  // 弹窗标题
  title: {
    type: String,
    default: 'AI 助手'
  },
  // 会话持久化 key（sessionStorage）：刷新页面后能恢复对话记录。
  // 每个页面必须传一个**互不相同**的 key，否则各页面的对话会互相串。
  // 留空 = 不持久化（关掉弹窗再打开仍在，但刷新页面即丢）。
  persistKey: {
    type: String,
    default: ''
  }
})
const emit = defineEmits(['update:visible', 'turn-done'])

// 双向绑定：面板自带关闭按钮、弹窗自身关闭（ESC）都同步回页面状态
const panelVisible = computed({
  get: () => props.visible,
  set: (val) => emit('update:visible', val)
})

// 弹窗位置/高度：顶部与内容区齐平、右侧贴屏幕右边（上下填满配置子页面）
const POPUP_RIGHT_GAP = 0
const popupRect = ref({})

function syncRect() {
  const main = document.querySelector('.app-main')
  if (!main) return
  const mainTop = Math.max(Math.round(main.getBoundingClientRect().top), 0)
  const viewH = document.documentElement.clientHeight || window.innerHeight
  popupRect.value = {
    top: `${mainTop}px`,
    right: `${POPUP_RIGHT_GAP}px`,
    height: `${Math.max(viewH - mainTop, 320)}px`
  }
}

onMounted(() => {
  syncRect()
  window.addEventListener('resize', syncRect)
})

// 展开/收起后页面尺寸可能已变化，重新量一次
watch(
  () => props.visible,
  () => nextTick(syncRect)
)

// 弹窗被 teleport 到 body，不会随页面一起隐藏；离开页面（keep-alive 缓存）时主动收起
onDeactivated(() => {
  if (props.visible) emit('update:visible', false)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', syncRect)
})
</script>

<style>
/* 抽屉内容 teleport 到 body，样式不能加 scoped */

/* 无遮罩可穿透：容器不吃鼠标事件，弹窗打开时主页面照常可点、可滚动 */
.ai-dock-mask {
  pointer-events: none !important;
}
.ai-dock-mask .el-drawer {
  pointer-events: auto !important;
}

/* 覆盖 el-drawer 默认的 body 内边距，让 AI 面板铺满弹窗（只有消息区滚动） */
.ai-dock-drawer .el-drawer__body,
.ai-dock-drawer__body {
  padding: 0;
  overflow: hidden;
}
.ai-dock-drawer .el-drawer__body > * {
  height: 100%;
}

.ai-dock-drawer {
  /* 顶部/右侧/底部贴边，右侧不留圆角，视觉上"靠在最右边" */
  border-radius: 12px 0 0 12px;
}

@media (max-width: 1400px) {
  .ai-dock-drawer {
    width: 420px !important;
  }
}
</style>
