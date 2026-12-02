<template>
  <el-dialog
    v-model="visible"
    :title="`版本控制 · ${bridgeName || '连接器'}`"
    width="820px"
    top="6vh"
    append-to-body
    @open="handleOpen"
  >
    <div class="ver-toolbar">
      <el-input
        v-model="newNote"
        class="ver-note"
        placeholder="本次变更说明（可选，例：调整入参映射）"
        clearable
        maxlength="200"
        @keyup.enter="handleCreate"
      />
      <el-button type="primary" icon="plus" :loading="creating" @click="handleCreate">
        保存当前为版本
      </el-button>
      <el-button icon="refresh" @click="loadList">刷新</el-button>
    </div>

    <el-alert
      type="info"
      :closable="false"
      show-icon
      class="ver-tip"
      title="版本保存的是「连接器主表 + 当前类型配置」的整份快照。回滚不会删除历史，且回滚前会自动把当前状态再存一版。"
    />

    <el-table v-loading="loading" :data="list" border size="small" max-height="400" class="ver-table">
      <el-table-column label="版本" width="110">
        <template #default="{ row }">
          <span class="ver-no">v{{ row.versionNo }}</span>
          <el-tag v-if="row.isCurrent === 1" type="success" size="small" effect="plain" class="ver-cur">当前</el-tag>
        </template>
      </el-table-column>
      <el-table-column prop="versionName" label="名称" width="130" show-overflow-tooltip>
        <template #default="{ row }">{{ row.versionName || '—' }}</template>
      </el-table-column>
      <el-table-column prop="changeNote" label="变更说明" min-width="180" show-overflow-tooltip>
        <template #default="{ row }">{{ row.changeNote || '—' }}</template>
      </el-table-column>
      <el-table-column prop="createBy" label="创建人" width="100">
        <template #default="{ row }">{{ row.createBy || '—' }}</template>
      </el-table-column>
      <el-table-column label="创建时间" width="160">
        <template #default="{ row }">{{ formatTime(row.createTime) }}</template>
      </el-table-column>
      <el-table-column label="操作" width="140" fixed="right">
        <template #default="{ row }">
          <el-button link type="primary" size="small" @click="openSnapshot(row)">查看</el-button>
          <el-button
            link
            type="warning"
            size="small"
            :disabled="row.isCurrent === 1"
            @click="handleRollback(row)"
          >
            回滚
          </el-button>
        </template>
      </el-table-column>
    </el-table>

    <el-empty
      v-if="!loading && !list.length"
      :image-size="70"
      description="还没有版本，点「保存当前为版本」建第一个基线"
    />

    <!-- 快照查看：只读，避免误改历史内容 -->
    <el-dialog v-model="snapshotOpen" :title="`快照内容 · v${snapshotRow.versionNo}`" width="720px" append-to-body>
      <div v-loading="snapshotLoading" class="ver-snapshot-wrap">
        <div class="ver-snapshot-meta">
          <span>类型：<strong>{{ snapshotTypeLabel }}</strong></span>
          <el-button text type="primary" size="small" icon="document-copy" @click="copySnapshot">复制</el-button>
        </div>
        <pre class="ver-snapshot">{{ snapshotText }}</pre>
      </div>
    </el-dialog>
  </el-dialog>
</template>

<script setup name="BridgeVersionDialog">
  import { computed, ref } from 'vue'
  import { ElMessage, ElMessageBox } from 'element-plus'
  import { parseTime } from '@csharp/utils/ruoyi'
  import {
    listBridgeVersion,
    getBridgeVersionDetail,
    createBridgeVersion,
    rollbackBridgeVersion
  } from '@csharp/api/connect/bridgeVersion'

  const props = defineProps({
    modelValue: { type: Boolean, default: false },
    bridgeId: { type: [Number, String], default: null },
    bridgeName: { type: String, default: '' }
  })
  const emit = defineEmits(['update:modelValue', 'changed'])

  const visible = computed({
    get: () => props.modelValue,
    set: (val) => emit('update:modelValue', val)
  })

  const loading = ref(false)
  const creating = ref(false)
  const list = ref([])
  const newNote = ref('')

  const snapshotOpen = ref(false)
  const snapshotLoading = ref(false)
  const snapshotText = ref('')
  const snapshotRow = ref({})
  const snapshotTypeLabel = ref('—')

  function formatTime(t) {
    return t ? parseTime(t) : '—'
  }

  function handleOpen() {
    newNote.value = ''
    loadList()
  }

  function loadList() {
    if (!props.bridgeId) {
      list.value = []
      return
    }
    loading.value = true
    listBridgeVersion(props.bridgeId)
      .then((res) => {
        list.value = res.data || []
      })
      .catch(() => {
        list.value = []
      })
      .finally(() => {
        loading.value = false
      })
  }

  function handleCreate() {
    if (!props.bridgeId) return
    creating.value = true
    createBridgeVersion({ bridgeId: props.bridgeId, changeNote: newNote.value || undefined })
      .then(() => {
        ElMessage.success('已保存为最新版本')
        newNote.value = ''
        loadList()
        emit('changed')
      })
      .catch(() => {})
      .finally(() => {
        creating.value = false
      })
  }

  function handleRollback(row) {
    ElMessageBox.confirm(
      `确定回滚到 v${row.versionNo}？当前配置会被覆盖，但回滚前会自动留一版，可再滚回来。`,
      '回滚确认',
      { type: 'warning', confirmButtonText: '回滚', cancelButtonText: '取消' }
    )
      .then(() => rollbackBridgeVersion(row.id))
      .then(() => {
        ElMessage.success(`已回滚到 v${row.versionNo}`)
        loadList()
        emit('changed')
      })
      .catch(() => {})
  }

  function openSnapshot(row) {
    snapshotRow.value = row
    snapshotText.value = ''
    snapshotTypeLabel.value = '—'
    snapshotOpen.value = true
    snapshotLoading.value = true
    getBridgeVersionDetail(row.id)
      .then((res) => {
        const data = res.data || {}
        const raw = data.snapshot || ''
        if (!raw) {
          snapshotText.value = '该版本没有快照内容'
          return
        }
        try {
          const parsed = JSON.parse(raw)
          snapshotTypeLabel.value = parsed.configType || '—'
          snapshotText.value = JSON.stringify(parsed, null, 2)
        } catch (e) {
          // 快照不是合法 JSON 时原文照显，别吞掉内容让用户无从排查
          snapshotText.value = raw
        }
      })
      .catch(() => {
        snapshotText.value = '快照加载失败'
      })
      .finally(() => {
        snapshotLoading.value = false
      })
  }

  function copySnapshot() {
    if (!snapshotText.value) return
    const text = snapshotText.value
    if (navigator.clipboard && window.isSecureContext) {
      navigator.clipboard.writeText(text).then(() => ElMessage.success('已复制')).catch(() => {})
      return
    }
    // 非安全上下文（http 内网访问）没有 clipboard API，退回 textarea 方案
    const ta = document.createElement('textarea')
    ta.value = text
    ta.style.position = 'fixed'
    ta.style.opacity = '0'
    document.body.appendChild(ta)
    ta.select()
    try {
      document.execCommand('copy')
      ElMessage.success('已复制')
    } catch (e) {
      ElMessage.warning('复制失败，请手动选择文本')
    }
    document.body.removeChild(ta)
  }

  defineExpose({ loadList })
</script>

<style lang="scss" scoped>
.ver-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 10px;
}
.ver-note {
  flex: 1;
}
.ver-tip {
  margin-bottom: 12px;
}
.ver-table {
  margin-bottom: 4px;
}
.ver-no {
  font-weight: 500;
  color: var(--el-text-color-primary);
}
.ver-cur {
  margin-left: 6px;
}
.ver-snapshot-wrap {
  min-height: 120px;
}
.ver-snapshot-meta {
  display: flex;
  align-items: center;
  justify-content: space-between;
  font-size: 13px;
  color: var(--el-text-color-secondary);
  margin-bottom: 6px;
}
.ver-snapshot {
  max-height: 460px;
  overflow: auto;
  margin: 0;
  padding: 12px;
  border-radius: 6px;
  background: var(--el-fill-color-light);
  border: 1px solid var(--el-border-color-lighter);
  font-family: var(--font-mono, monospace);
  font-size: 12px;
  line-height: 1.55;
  white-space: pre-wrap;
  word-break: break-all;
  color: var(--el-text-color-primary);
}
</style>
