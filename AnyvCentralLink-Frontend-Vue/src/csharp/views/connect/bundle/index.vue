<template>
  <div class="app-container">
    <cl-head>
      <div class="cl-head-left">
        <h3 class="cl-title">打包中心</h3>
        <p class="cl-sub">
          把平台上各类资源收进暂存区 → 一键打成一个包导出；或导入一个包，一键落库。
          在资源页勾选内容后点「发送到打包中心」即可收集，暂存在本机浏览器，刷新不丢。
        </p>
      </div>
      <div class="cl-head-right">
        <el-button :disabled="bundleStore.isEmpty" @click="clearStaging">
          <el-icon><delete /></el-icon>
          清空暂存区
        </el-button>
      </div>
    </cl-head>

    <!-- ============ 顶部两个动作区：打包导出 / 一键导入 ============ -->
    <el-row :gutter="16" class="bd-actions">
      <!-- 导出 -->
      <el-col :xs="24" :md="12">
        <el-card shadow="never" class="bd-panel">
          <template #header>
            <div class="bd-panel-head">
              <span class="bd-panel-title">
                <el-icon><box /></el-icon>
                一键打包导出
              </span>
              <el-tag v-if="!bundleStore.isEmpty" type="primary" effect="light">
                共 {{ bundleStore.total }} 项
              </el-tag>
            </div>
          </template>

          <el-empty v-if="bundleStore.isEmpty" description="暂存区为空 —— 请先到各资源页勾选内容并「发送到打包中心」" :image-size="72" />

          <template v-else>
            <p class="bd-summary">{{ bundleStore.summaryText }}</p>
            <el-button type="primary" :loading="exporting" @click="handleExport">
              <el-icon><download /></el-icon>
              打包并下载 ({{ bundleStore.total }} 项)
            </el-button>
          </template>
        </el-card>
      </el-col>

      <!-- 导入 -->
      <el-col :xs="24" :md="12">
        <el-card shadow="never" class="bd-panel">
          <template #header>
            <div class="bd-panel-head">
              <span class="bd-panel-title">
                <el-icon><upload /></el-icon>
                一键导入
              </span>
              <el-tag v-if="loadedBundle" type="success" effect="light">
                包内 {{ loadedBundle.items?.length || 0 }} 项
              </el-tag>
            </div>
          </template>

          <el-alert type="warning" :closable="false" show-icon class="bd-alert"
            title="导入会新建资源；整包单事务，任一条真失败全部回滚。" />

          <!-- 冲突处理：默认跳过；勾选后改为自动改名建副本 -->
          <div class="bd-conflict">
            <el-checkbox v-model="renameOnConflict" :disabled="importing">
              冲突时自动改名建副本（不勾选＝跳过同名项）
            </el-checkbox>
            <div class="bd-conflict-tip">
              <template v-if="renameOnConflict">
                同名资源将改名为「<span class="bd-mono">原名_导入1</span>」照常建出，已有的那份不动；
                包内引用会一并指向新建的这份（全局参数会同步改写 <span class="bd-mono">&#123;&#123;global.…&#125;&#125;</span> 引用）。
              </template>
              <template v-else>
                同名/同 key 的资源将被<b>跳过</b>，在结果里逐条列出，不改动库里已有数据。
              </template>
            </div>
          </div>

          <div class="bd-import-zone" :class="{ 'is-dragover': dragOver }"
            @dragover.prevent="dragOver = true" @dragleave.prevent="dragOver = false"
            @drop.prevent="onDrop">
            <el-icon class="bd-import-icon"><upload-filled /></el-icon>
            <div class="bd-import-title">将 .json 包拖拽到此处</div>
            <div class="bd-import-sub">
              或
              <el-button text type="primary" @click="pickFile">点击选择文件</el-button>
            </div>
            <input ref="fileInput" type="file" accept=".json,application/json" style="display:none" @change="onFileChange" />
          </div>

          <el-alert v-if="importError" type="error" :closable="false" show-icon class="bd-alert"
            :title="importError" style="margin-top: 12px" />

          <div v-if="loadedBundle && !importError" class="bd-import-preview">
            <p class="bd-summary">
              来源 {{ loadedBundle.source || '未知' }} ·
              导出于 {{ formatDate(loadedBundle.exportTime) }}
            </p>
            <el-tag v-for="(count, type) in loadedBundle.summary || {}" :key="type"
              size="small" effect="plain" class="bd-tag">
              {{ resourceLabel(type) }} {{ count }}
            </el-tag>

            <div class="bd-import-actions">
              <el-button type="primary" :loading="importing" @click="handleImport">
                <el-icon><upload /></el-icon>
                一键导入 ({{ loadedBundle.items?.length || 0 }} 项)
              </el-button>
              <el-button text @click="resetImport">取消</el-button>
            </div>
          </div>
        </el-card>
      </el-col>
    </el-row>

    <!-- ============ 暂存区明细 ============ -->
    <el-card shadow="never" class="bd-staging">
      <template #header>
        <div class="bd-panel-head">
          <span class="bd-panel-title">
            <el-icon><files /></el-icon>
            暂存区明细
          </span>
          <span class="bd-hint">按导入落库顺序排列 —— 上面先建，下面后建</span>
        </div>
      </template>

      <el-empty v-if="bundleStore.isEmpty" description="还没有收集任何内容" :image-size="72" />

      <div v-for="(group, gi) in bundleStore.groups" :key="group.resourceType" class="bd-group">
        <div class="bd-group-head">
          <span class="bd-group-order">{{ gi + 1 }}</span>
          <span class="bd-group-label">{{ group.label }}</span>
          <el-tag size="small" effect="plain" type="info">{{ group.count }} 项</el-tag>
          <el-button text type="danger" size="small" @click="bundleStore.removeGroup(group.resourceType)">
            清空该类
          </el-button>
        </div>

        <el-table :data="group.items" border size="small" style="width: 100%">
          <el-table-column prop="name" label="名称" min-width="180" show-overflow-tooltip />
          <el-table-column prop="subType" label="类型" width="120" align="center">
            <template #default="{ row }">
              <el-tag v-if="row.subType" size="small" effect="plain">{{ row.subType }}</el-tag>
              <span v-else class="bd-muted">—</span>
            </template>
          </el-table-column>
          <el-table-column prop="from" label="来源页" width="110" align="center" />
          <el-table-column prop="id" label="当前ID" width="90" align="center" />
          <el-table-column label="操作" width="80" align="center">
            <template #default="{ row }">
              <el-button text type="danger" size="small"
                @click="bundleStore.remove(row.resourceType, row.id)">移除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </div>
    </el-card>

    <!-- ============ 导入结果对话框 ============ -->
    <el-dialog title="导入结果" v-model="resultOpen" width="720px" append-to-body>
      <el-result v-if="importResult && importResult.success"
        :icon="importResult.skipped?.length ? 'warning' : 'success'"
        :title="importResult.skipped?.length ? '导入完成（有跳过项）' : '导入成功'"
        :sub-title="resultSummary" />

      <el-alert v-if="importResult && !importResult.success" type="error" :closable="false" show-icon
        :title="importResult.error || '导入失败'" />

      <!-- 成功创建的 -->
      <template v-if="createdRows.length">
        <h4 class="bd-result-h4">已创建</h4>
        <el-table :data="createdRows" border size="small" style="width: 100%">
          <el-table-column prop="label" label="资源类型" width="120" />
          <el-table-column prop="count" label="数量" width="90" align="center" />
          <el-table-column label="新ID" min-width="200">
            <template #default="{ row }">
              <span v-if="row.ids.length">{{ row.ids.join('、') }}</span>
              <span v-else class="bd-muted">—</span>
            </template>
          </el-table-column>
        </el-table>
      </template>

      <!-- 因冲突被自动改名的 -->
      <template v-if="importResult && importResult.renamed?.length">
        <h4 class="bd-result-h4">
          已改名新建
          <span class="bd-muted">（{{ importResult.renamed.length }} 条 · 库里已有同名，这些是新建的副本）</span>
        </h4>
        <el-table :data="importResult.renamed" border size="small" style="width: 100%">
          <el-table-column label="资源类型" width="110">
            <template #default="{ row }">{{ row.resourceType ? resourceLabel(row.resourceType) : '—' }}</template>
          </el-table-column>
          <el-table-column prop="originalName" label="原名称" min-width="150" show-overflow-tooltip />
          <el-table-column label="实际落库名" min-width="170" show-overflow-tooltip>
            <template #default="{ row }">
              <span class="bd-mono">{{ row.newName }}</span>
            </template>
          </el-table-column>
          <el-table-column prop="newId" label="新ID" width="90" align="center" />
        </el-table>
      </template>

      <!-- 跳过的 -->
      <template v-if="importResult && importResult.skipped?.length">
        <h4 class="bd-result-h4">
          已跳过
          <span class="bd-muted">（{{ importResult.skipped.length }} 条）</span>
        </h4>
        <el-table :data="importResult.skipped" border size="small" style="width: 100%">
          <el-table-column label="资源类型" width="110">
            <template #default="{ row }">{{ row.resourceType ? resourceLabel(row.resourceType) : '—' }}</template>
          </el-table-column>
          <el-table-column prop="name" label="名称" width="160" show-overflow-tooltip />
          <el-table-column label="原因" min-width="240" show-overflow-tooltip>
            <template #default="{ row }">
              <el-tag size="small" :type="skipTagType(row.reasonCode)" effect="plain" class="bd-tag-gap">
                {{ skipReasonLabel(row.reasonCode) }}
              </el-tag>
              {{ row.reason }}
            </template>
          </el-table-column>
        </el-table>
      </template>

      <template #footer>
        <el-button type="primary" @click="resultOpen = false">知道了</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup name="ConnectBundle">
import { ref, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { Box, Download, Upload, UploadFilled, Delete, Files } from '@element-plus/icons-vue'
import useBundleStore, { RESOURCE_LABELS } from '@csharp/store/modules/bundle'
import { exportBundle, importBundle } from '@csharp/api/connect/bundle'
import { formatDate } from '../components/cardHelper'

const bundleStore = useBundleStore()

const exporting = ref(false)
const importing = ref(false)
const dragOver = ref(false)
const fileInput = ref()

/** 导入时遇到同名资源：false=跳过（默认）/ true=自动改名建副本 */
const renameOnConflict = ref(false)

/** 已读入待导入的包 */
const loadedBundle = ref(null)
const importError = ref('')

/** 导入结果 */
const resultOpen = ref(false)
const importResult = ref(null)

/** 已创建明细（资源类型 / 数量 / 新ID列表） */
const createdRows = computed(() => {
  const created = importResult.value?.created || {}
  const resolved = importResult.value?.resolvedIds || {}
  return Object.keys(created).map((type) => ({
    type,
    label: resourceLabel(type),
    count: created[type],
    ids: Object.values(resolved[type] || {})
  }))
})

const resultSummary = computed(() => {
  if (!importResult.value) return ''
  const created = importResult.value.created || {}
  const parts = Object.keys(created).map((t) => `${resourceLabel(t)} ${created[t]}`)
  const skipped = importResult.value.skipped?.length || 0
  return `已创建：${parts.length ? parts.join(' / ') : '无'}${skipped ? `；跳过 ${skipped} 条（详见下表）` : ''}`
})

function resourceLabel(type) {
  return RESOURCE_LABELS[type] || type
}

function skipReasonLabel(code) {
  return {
    conflict: '已存在',
    dependency: '依赖缺失',
    unsupported: '不支持',
    invalid: '数据不合法'
  }[code] || code
}

function skipTagType(code) {
  return {
    conflict: 'warning',
    dependency: 'danger',
    unsupported: 'info',
    invalid: 'danger'
  }[code] || 'info'
}

/* ---------------- 导出 ---------------- */
function handleExport() {
  if (bundleStore.isEmpty) {
    ElMessage.warning('暂存区为空，请先在资源页勾选内容并发送到打包中心')
    return
  }

  exporting.value = true
  exportBundle(bundleStore.exportPayload)
    .then((resp) => {
      if (resp.code !== 200) {
        ElMessage.error(resp.msg || '导出失败')
        return
      }

      const bundle = resp.data
      const stamp = new Date().toISOString().slice(0, 19).replace(/[:T]/g, '-')
      downloadJson(bundle, `wowei-bundle-${stamp}.json`)

      const total = bundle.items?.length || 0
      ElMessage.success(`打包成功，共 ${total} 项${total !== bundleStore.total ? `（暂存区 ${bundleStore.total} 项，部分已不存在被忽略）` : ''}`)
    })
    .catch(() => {})
    .finally(() => {
      exporting.value = false
    })
}

function downloadJson(data, filename) {
  const blob = new Blob([JSON.stringify(data, null, 2)], { type: 'application/json' })
  const url = window.URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  window.URL.revokeObjectURL(url)
}

/* ---------------- 导入 ---------------- */
function pickFile() {
  fileInput.value?.click()
}

function onFileChange(e) {
  const file = e.target.files?.[0]
  if (file) readFile(file)
  e.target.value = ''
}

function onDrop(e) {
  dragOver.value = false
  const file = e.dataTransfer?.files?.[0]
  if (file) readFile(file)
}

function readFile(file) {
  importError.value = ''
  const reader = new FileReader()
  reader.onload = () => {
    try {
      const parsed = JSON.parse(reader.result)
      if (!parsed || typeof parsed !== 'object') throw new Error('不是合法的 JSON 对象')
      if (!Array.isArray(parsed.items) || parsed.items.length === 0) {
        throw new Error('包里没有任何资源（items 为空）')
      }
      if (parsed.format && parsed.format !== 'wowei-bundle') {
        throw new Error(`包格式不匹配：期望 wowei-bundle，实际 ${parsed.format}`)
      }
      loadedBundle.value = parsed
    } catch (err) {
      loadedBundle.value = null
      importError.value = '读取失败：' + (err.message || '文件内容不是合法的资源包')
    }
  }
  reader.onerror = () => {
    importError.value = '读取文件失败，请重试'
  }
  reader.readAsText(file, 'utf-8')
}

function resetImport() {
  loadedBundle.value = null
  importError.value = ''
}

function handleImport() {
  if (!loadedBundle.value) return

  // skip：同名跳过并报告（默认，不动库里有数据）
  // rename：同名自动改名建副本「原名_导入1」，包内引用一并指向新建的这份
  const policy = renameOnConflict.value ? 'rename' : 'skip'

  importing.value = true
  importBundle(loadedBundle.value, policy)
    .then((resp) => {
      if (resp.code !== 200) {
        ElMessage.error(resp.msg || '导入失败')
        return
      }
      importResult.value = resp.data
      resultOpen.value = true
      resetImport()
      // 暂存区里的旧 id 在本环境已失效，按后端返回的名字映射换成新 id
      bundleStore.remapAfterImport(resp.data?.resolvedIds)
    })
    .catch(() => {})
    .finally(() => {
      importing.value = false
    })
}

/* ---------------- 其它 ---------------- */
function clearStaging() {
  bundleStore.clear()
  ElMessage.success('暂存区已清空')
}
</script>

<style lang="scss" scoped>
@use '../components/cardList' as *;

.bd-actions {
  margin-bottom: 16px;
}

.bd-panel {
  height: 100%;

  :deep(.el-card__body) {
    min-height: 168px;
  }
}

.bd-panel-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
}

.bd-panel-title {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
}

.bd-summary {
  margin: 0 0 12px;
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.bd-hint {
  font-size: 12px;
  color: var(--el-text-color-secondary);
}

.bd-alert {
  margin-bottom: 12px;
}

/* 冲突处理选项 */
.bd-conflict {
  margin-bottom: 12px;
  padding: 10px 12px;
  border: 1px solid var(--el-border-color-lighter);
  border-radius: 6px;
  background: var(--el-fill-color-blank);
}

.bd-conflict-tip {
  margin-top: 4px;
  padding-left: 24px;
  font-size: 12px;
  line-height: 1.6;
  color: var(--el-text-color-secondary);
}

.bd-mono {
  font-family: var(--font-mono, monospace);
  padding: 0 2px;
  color: var(--el-color-primary);
}

/* 拖拽区 */
.bd-import-zone {
  display: flex;
  flex-direction: column;
  align-items: center;
  justify-content: center;
  padding: 20px 12px;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
  background: var(--el-fill-color-blank);
  transition: all 0.2s;

  &.is-dragover {
    border-color: var(--el-color-primary);
    background: var(--el-color-primary-light-9);
  }
}

.bd-import-icon {
  font-size: 32px;
  color: var(--el-text-color-placeholder);
  margin-bottom: 8px;
}

.bd-import-title {
  font-size: 14px;
  color: var(--el-text-color-regular);
}

.bd-import-sub {
  font-size: 13px;
  color: var(--el-text-color-secondary);
}

.bd-import-preview {
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--el-border-color-lighter);
}

.bd-tag {
  margin: 0 6px 6px 0;
}

.bd-tag-gap {
  margin-right: 6px;
}

.bd-import-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 8px;
}

/* 暂存区明细 */
.bd-staging {
  margin-bottom: 16px;
}

.bd-group {
  margin-bottom: 18px;

  &:last-child {
    margin-bottom: 0;
  }
}

.bd-group-head {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 8px;
}

.bd-group-order {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 20px;
  height: 20px;
  border-radius: 50%;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 12px;
  flex: none;
}

.bd-group-label {
  font-size: 14px;
  font-weight: 600;
}

.bd-muted {
  color: var(--el-text-color-placeholder);
}

.bd-result-h4 {
  margin: 16px 0 8px;
  font-size: 14px;
  font-weight: 600;
}
</style>
