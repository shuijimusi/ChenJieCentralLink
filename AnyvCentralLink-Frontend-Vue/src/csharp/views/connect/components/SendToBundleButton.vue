<template>
  <el-button
    size="small"
    type="primary"
    plain
    icon="box"
    :disabled="disabled"
    :loading="sending"
    @click="handleSend"
  >
    发送到打包中心
  </el-button>
</template>

<script setup name="SendToBundleButton">
/**
 * 「发送到打包中心」按钮
 *
 * 用途：各资源页批量条里放一个，把当前勾选的资源塞进打包中心暂存区。
 * 纯前端动作 —— 只写 Pinia store（persist 到 localStorage），不发任何请求、不碰数据库。
 *
 * 入参约定：`rows` 必须带 id；name 用于展示；subType 可选（连接器类型、任务执行方式等）。
 * 已有同名 id 在暂存区时视为重复，不报错，只提示「已存在 N 项」。
 */
import { ref } from 'vue'
import { ElMessage } from 'element-plus'
import { useRouter } from 'vue-router'
import useBundleStore, { RESOURCE_LABELS } from '@csharp/store/modules/bundle'

const props = defineProps({
  /** 资源类型码：bridge / sqlConnection / globalProperties / stream / skill / job */
  resourceType: {
    type: String,
    required: true
  },
  /** 要发送的资源列表，元素需含 { id, name, subType? } */
  rows: {
    type: Array,
    default: () => []
  },
  /** 来源页显示名，默认取资源类型中文名 */
  fromLabel: {
    type: String,
    default: ''
  },
  disabled: {
    type: Boolean,
    default: false
  }
})

const emit = defineEmits(['sent'])

const bundleStore = useBundleStore()
const router = useRouter()
const sending = ref(false)

function handleSend() {
  const rows = (props.rows || []).filter((r) => r && Number(r.id) > 0)
  if (!rows.length) {
    ElMessage.warning('请先勾选要发送的内容')
    return
  }

  sending.value = true
  try {
    const label = props.fromLabel || RESOURCE_LABELS[props.resourceType] || props.resourceType
    const { added, duplicated } = bundleStore.stage(props.resourceType, rows, label)

    const parts = []
    if (added > 0) parts.push(`已发送 ${added} 项到打包中心`)
    if (duplicated > 0) parts.push(`${duplicated} 项已在暂存区，未重复添加`)

    if (added > 0) {
      ElMessage.success({
        message: parts.join('；') + `（暂存区共 ${bundleStore.total} 项）`,
        duration: 3000
      })
    } else {
      ElMessage.info(parts.join('；') || '没有可发送的内容')
    }

    emit('sent', { added, duplicated })
  } finally {
    sending.value = false
  }
}

// 供父组件需要时跳转到打包中心（当前不主动跳，避免打断批量操作）
defineExpose({
  goToBundle: () => router.push({ path: '/connect/bundle/index' })
})
</script>
