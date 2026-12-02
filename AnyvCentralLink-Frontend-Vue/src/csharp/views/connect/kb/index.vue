<template>
  <div class="kb-page">

    <!-- ==================== 视图一：库主页 ==================== -->
    <template v-if="view === 'kb'">
      <div class="page-head">
        <div class="head-left">
          <span class="head-title">知识库</span>
          <span class="head-sub">共 {{ kbCards.length }} 个库</span>
        </div>
        <div class="head-search">
          <el-select v-model="searchMode" class="search-mode">
            <el-option label="按知识库名称" value="kb" />
            <el-option label="按文档名称" value="doc" />
          </el-select>
          <el-input v-model="searchText" clearable class="search-input"
            :placeholder="searchMode === 'kb' ? '按名称/描述过滤知识库卡片' : '搜索文档标题，匹配的文档在卡片内置顶高亮'"
            @input="onSearchInput" @clear="clearSearch" />
        </div>
      </div>

      <!-- 知识库卡片 -->
      <div class="kb-grid">
        <div v-for="kb in filteredCards" :key="kb.id" class="kb-card" @click="enterKb(kb)">
          <div class="kb-card-head">
            <span class="kb-icon">
              <img v-if="kb.icon" :src="kbIconUrl(kb)" class="kb-icon-img" alt="" />
              <el-icon v-else><Reading /></el-icon>
            </span>
            <div class="kb-card-title">
              <span class="kb-name">{{ kb.name }}</span>
              <span class="kb-desc" v-if="kb.describe">{{ kb.describe }}</span>
            </div>
            <span class="kb-more" @click.stop>
              <el-dropdown trigger="click" @command="cmd => handleKbMenu(cmd, kb)">
                <el-icon class="kb-more-icon"><MoreFilled /></el-icon>
                <template #dropdown>
                  <el-dropdown-menu>
                    <el-dropdown-item command="edit">
                      <el-icon><EditPen /></el-icon>编辑知识库
                    </el-dropdown-item>
                    <el-dropdown-item command="delete" divided>
                      <span class="menu-danger"><el-icon><Delete /></el-icon>删除知识库</span>
                    </el-dropdown-item>
                  </el-dropdown-menu>
                </template>
              </el-dropdown>
            </span>
          </div>
          <div class="kb-card-docs">
            <template v-if="searchMode === 'doc' && searchText.trim()">
              <div v-for="d in matchedDocsOf(kb.code)" :key="d.id" class="kb-doc-row hit" @click.stop="enterKb(kb)">
                <span class="kb-doc-title">{{ d.title }}</span>
                <span class="kb-doc-time">{{ d.updateTime }}</span>
              </div>
              <div v-if="!matchedDocsOf(kb.code).length" class="kb-doc-empty">无匹配文档</div>
            </template>
            <template v-else>
              <div v-for="d in kb.recentDocs" :key="d.id" class="kb-doc-row">
                <span class="kb-doc-title">{{ d.title }}</span>
                <span class="kb-doc-time">{{ d.t }}</span>
              </div>
              <div v-if="!kb.recentDocs || !kb.recentDocs.length" class="kb-doc-empty">暂无文档</div>
            </template>
          </div>
          <div class="kb-card-foot">{{ kb.docCount }} 个文档</div>
        </div>

        <div class="kb-card kb-card-add" @click="openKbDialog()">
          <el-icon class="kb-add-icon"><Plus /></el-icon>
          <span>新建知识库</span>
        </div>
      </div>
    </template>

    <!-- ==================== 视图二：文档列表 ==================== -->
    <template v-else>
      <div class="doc-head">
        <el-button text icon="Back" class="back-btn" @click="backToKb">返回</el-button>
        <span class="kb-icon big">
          <img v-if="currentKb?.icon" :src="kbIconUrl(currentKb)" class="kb-icon-img" alt="" />
          <el-icon v-else><Reading /></el-icon>
        </span>
        <div class="doc-head-info">
          <span class="doc-head-name">{{ currentKb?.name }}</span>
          <span class="doc-head-desc">{{ currentKb?.describe || '暂无描述（在库卡片「…」里编辑）' }}</span>
        </div>
        <div class="doc-head-actions">
          <template v-if="manageMode">
            <el-select v-model="embedSelection" class="embed-select" :disabled="rebuilding"
              placeholder="嵌入服务" @change="onEmbedChange">
              <el-option label="服务器嵌入服务（bge-m3 · 1024维）" value="local" />
              <el-option v-for="p in embedProviders" :key="p.id"
                :label="`${p.name}（${p.model} · ${p.dimensions}维）`" :value="p.id" />
            </el-select>
            <el-button icon="Plus" :disabled="rebuilding" @click="openEmbedDlg">云端服务</el-button>
          </template>
          <el-button :type="manageMode ? 'primary' : 'default'" icon="Setting" :disabled="rebuilding" @click="toggleManage">
            {{ manageMode ? '退出管理' : '管理库' }}
          </el-button>
          <el-button type="primary" icon="upload" :disabled="rebuilding" @click="uploadOpen = true">上传文档</el-button>
        </div>
      </div>

      <el-alert v-if="rebuilding" type="warning" :closable="false" class="rebuild-alert">
        <template #title>
          正在重构嵌入向量（{{ rebuildInfo.done || 0 }}/{{ rebuildInfo.total || 0 }}）——切换了嵌入服务，期间该库检索不可用
        </template>
      </el-alert>
      <el-alert v-if="rebuildError" type="error" :closable="false" class="rebuild-alert">
        <template #title>
          重构中断：{{ rebuildError }}
          <el-button size="small" text type="primary" @click="resumeRebuild">续嵌剩余部分</el-button>
        </template>
      </el-alert>

      <div class="doc-section-row">
        <el-input v-model="queryParams.Keyword" placeholder="搜索文档标题" clearable class="doc-search"
          @keyup.enter="handleDocSearch" @clear="handleDocSearch">
          <template #prefix><el-icon><Search /></el-icon></template>
        </el-input>
        <span v-if="manageMode" class="manage-actions">
          <el-button size="small" type="warning" plain icon="refresh" :disabled="!selectedRows.length || rebuilding"
            @click="handleBatchRebuild">批量重构{{ selectedRows.length ? `（${selectedRows.length}）` : '' }}</el-button>
          <el-button size="small" type="danger" plain icon="delete" :disabled="!selectedRows.length"
            @click="handleBatchDelete">批量删除{{ selectedRows.length ? `（${selectedRows.length}）` : '' }}</el-button>
        </span>
      </div>
      <el-table v-loading="loading" :data="docList" class="doc-table" @row-click="onRowClick"
        @selection-change="onSelectionChange">
        <el-table-column v-if="manageMode" type="selection" width="46" align="center" />
        <el-table-column label="名称">
          <template #default="scope">
            <div class="doc-title-cell">
              <el-icon class="doc-icon" :style="{ color: docTypeOf(scope.row).color }">
                <component :is="docTypeOf(scope.row).icon" />
              </el-icon>
              <span class="doc-title">{{ scope.row.title }}</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="更新时间" width="120" align="center">
          <template #default="scope">
            <span class="time-text">{{ scope.row.updateTime?.slice(5, 10) }}</span>
          </template>
        </el-table-column>
        <el-table-column v-if="manageMode" label="操作" width="270" align="center">
          <template #default="scope">
            <el-button size="small" text icon="edit" @click.stop="openDocDialog(scope.row)">改名</el-button>
            <el-button size="small" text icon="view" @click.stop="handleChunks(scope.row)">分段</el-button>
            <el-button size="small" text type="warning" icon="refresh" :disabled="rebuilding"
              @click.stop="handleDocRebuild(scope.row)">重构</el-button>
            <el-button size="small" text type="danger" icon="delete" @click.stop="handleDocDelete(scope.row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <div class="doc-empty">
            <el-icon class="doc-empty-icon"><FolderOpened /></el-icon>
            <p>还没有文档，点右上角「上传文档」放入第一份资料</p>
          </div>
        </template>
      </el-table>
      <div class="pager-row">
        <pagination v-model:total="total" v-model:page="queryParams.pageNum" v-model:limit="queryParams.pageSize"
          @pagination="getList" />
      </div>
    </template>

    <!-- ==================== 文档预览抽屉 ==================== -->
    <el-drawer v-model="previewOpen" :size="previewFull ? '100%' : '62%'" :with-header="false" destroy-on-close>
      <div class="preview-wrap">
        <div class="preview-bar">
          <div class="preview-title">
            <el-icon><Document /></el-icon>
            <span>{{ previewDoc?.title }}</span>
          </div>
          <div class="preview-actions">
            <template v-if="previewEditing">
              <el-button size="small" text @click="cancelEdit">取消</el-button>
              <el-button size="small" type="primary" :loading="previewSaving" @click="saveFullContent">保存</el-button>
            </template>
            <template v-else>
              <el-tooltip content="编辑内容（保存后重新向量化）" placement="bottom">
                <el-button size="small" icon="edit" @click="startEdit">编辑</el-button>
              </el-tooltip>
              <el-tooltip content="全屏查看" placement="bottom">
                <el-button size="small" icon="FullScreen" @click="previewFull = !previewFull" />
              </el-tooltip>
              <el-tooltip content="下载（txt）" placement="bottom">
                <el-button size="small" icon="download" @click="downloadDoc" />
              </el-tooltip>
            </template>
            <el-button size="small" text icon="Close" @click="previewOpen = false" />
          </div>
        </div>
        <div class="preview-body" v-loading="previewLoading">
          <el-input v-if="previewEditing" v-model="previewDraft" type="textarea"
            :autosize="{ minRows: 22 }" class="preview-editor" />
          <!-- 浏览器原生渲染器：pdf/html 原文件直渲染，office 系按需转 PDF；图片直显；其余按文本渲染 -->
          <iframe v-else-if="previewSrc && (previewKind === 'iframe' || previewKind === 'office')"
            :src="previewSrc" class="preview-frame" />
          <div v-else-if="previewFileUrl && previewKind === 'image'" class="preview-image-wrap">
            <img :src="previewSrc" class="preview-image" :alt="previewDoc?.title" />
          </div>
          <div v-else class="preview-render">
            <MdPreview :model-value="previewRender" theme="light" preview-theme="github"
              code-theme="github" editor-id="kb-preview-md" :show-code-row-number="false"
              :auto-fold-threshold="999999" />
          </div>
        </div>
      </div>
    </el-drawer>

    <!-- ==================== 上传对话框 ==================== -->
    <el-dialog title="上传文档" v-model="uploadOpen" width="480px" append-to-body>
      <el-alert type="info" :closable="false" class="upload-tip">
        支持 .docx / .doc / .xlsx / .xls / .csv / .pptx / .pdf / .txt / .md / .html / .xml / .json；
        图片（.jpg .jpeg .png .webp）及文档内嵌图片需知识库绑定多模态嵌入模型（DashScope）。同名文件入库前会询问是否覆盖旧文件
      </el-alert>
      <el-upload ref="uploadRef" drag multiple :auto-upload="false" :on-change="onFilePick" :on-remove="onFileRemove"
        accept=".docx,.doc,.xlsx,.xls,.csv,.txt,.md,.pptx,.pdf,.html,.htm,.xml,.json,.jpg,.jpeg,.png,.webp" class="upload-area">
        <el-icon class="upload-icon"><Upload /></el-icon>
        <div class="el-upload__text">拖拽文件到这里（支持多选），或 <em>点击选择</em></div>
      </el-upload>
      <template #footer>
        <el-button text @click="uploadOpen = false">取消</el-button>
        <el-button type="primary" :disabled="!uploadFiles.length" :loading="uploading" @click="doUpload">
          {{ uploading ? `入库中 ${uploadDone}/${uploadFiles.length}` : `开始入库（${uploadFiles.length} 个文件）` }}
        </el-button>
      </template>
    </el-dialog>

    <!-- ==================== 知识库新增/编辑对话框 ==================== -->
    <el-dialog :title="kbForm.id ? '编辑知识库' : '新建知识库'" v-model="kbOpen" width="460px" append-to-body>
      <el-form ref="kbFormRef" :model="kbForm" :rules="kbRules" label-width="70px">
        <el-form-item label="图标" v-if="kbForm.id">
          <el-upload :show-file-list="false" :auto-upload="false" :on-change="onIconPick"
            accept=".png,.jpg,.jpeg,.webp" class="kb-icon-upload">
            <img v-if="iconPreview" :src="iconPreview" class="icon-preview" alt="" />
            <div v-else class="icon-placeholder">
              <el-icon><Plus /></el-icon>
              <span>上传图标</span>
            </div>
          </el-upload>
          <span class="icon-tip">png / jpg / jpeg / webp，≤ 2MB</span>
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="kbForm.name" placeholder="如：车间操作手册" />
        </el-form-item>
        <el-form-item label="描述" prop="describe">
          <el-input v-model="kbForm.describe" type="textarea" :rows="3" placeholder="描述会被 AI 用于判断检索哪个库，写清楚内容范围" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="kbOpen = false">取消</el-button>
        <el-button type="primary" @click="submitKb">保存</el-button>
      </template>
    </el-dialog>

    <!-- ==================== 文档改名对话框 ==================== -->
    <el-dialog title="修改文档名称" v-model="docOpen" width="420px" append-to-body>
      <el-input v-model="docForm.title" placeholder="文档标题，会作为检索来源展示" />
      <template #footer>
        <el-button text @click="docOpen = false">取消</el-button>
        <el-button type="primary" @click="submitDoc">保存</el-button>
      </template>
    </el-dialog>

    <!-- ==================== 云端嵌入服务管理 ==================== -->
    <el-dialog title="云端嵌入服务" v-model="embedDlgOpen" width="680px" append-to-body>
      <el-alert type="info" :closable="false" class="upload-tip">
        支持 OpenAI 兼容协议（POST {baseUrl}/embeddings）与阿里云百炼 DashScope 多模态嵌入协议（qwen3-vl-embedding 等），
        维度仅支持 1024 / 2048（qwen3-vl-embedding 默认 2560 维，须在下方"维度"显式选择）。apiKey 全局保存、脱敏展示，编辑时留空表示沿用原值。
      </el-alert>
      <div v-if="embedProviders.length" class="embed-list">
        <div v-for="p in embedProviders" :key="p.id" class="embed-item">
          <div class="embed-item-main">
            <span class="embed-item-name">{{ p.name }}</span>
            <span class="embed-item-meta">{{ p.protocol === 'dashscope' ? 'DashScope' : 'OpenAI兼容' }} · {{ p.model }} · {{ p.dimensions }}维 · {{ p.baseUrl }}</span>
            <span class="embed-item-key" :class="{ 'key-missing': !p.apiKeyMasked }">
              {{ p.apiKeyMasked || '⚠ 未配置 apiKey' }}
            </span>
          </div>
          <span class="embed-item-ops">
            <el-button size="small" text icon="edit" @click="editEmbed(p)">编辑</el-button>
            <el-button size="small" text type="danger" icon="delete" @click="delEmbed(p)">删除</el-button>
          </span>
        </div>
      </div>
      <el-empty v-if="!embedProviders.length" description="还没有云端服务，在下方添加" :image-size="60" />
      <div class="embed-form-title">{{ embedForm.id ? '编辑服务' : '新增服务' }}</div>
      <el-form :model="embedForm" label-width="90px" class="embed-form">
        <el-form-item label="协议" required>
          <el-select v-model="embedForm.protocol" @change="onProtocolChange">
            <el-option label="OpenAI 兼容（/embeddings）" value="openai" />
            <el-option label="阿里百炼 DashScope（多模态嵌入）" value="dashscope" />
          </el-select>
        </el-form-item>
        <el-form-item label="名称" required>
          <el-input v-model="embedForm.name" placeholder="如：阿里云百炼 / 硅基流动 / 智谱" />
        </el-form-item>
        <el-form-item label="Base URL" required>
          <el-input v-model="embedForm.baseUrl" :placeholder="baseUrlPlaceholder" />
        </el-form-item>
        <el-form-item label="API Key" :required="!embedForm.id">
          <el-input v-model="embedForm.apiKey" show-password
            :placeholder="embedForm.id ? '留空沿用原值' : 'sk-...'" />
        </el-form-item>
        <el-form-item label="模型" required>
          <el-input v-model="embedForm.model"
            :placeholder="embedForm.protocol === 'dashscope' ? '如 qwen3-vl-embedding / qwen2.5-vl-embedding' : '如 text-embedding-v4 / embedding-3 / BAAI/bge-m3'" />
        </el-form-item>
        <el-form-item label="维度" required>
          <el-select v-model="embedForm.dimensions" class="dim-select">
            <el-option label="1024 维" :value="1024" />
            <el-option label="2048 维" :value="2048" />
          </el-select>
          <span v-if="embedForm.protocol === 'dashscope'" class="dim-hint">qwen3-vl 默认 2560 维，必须在此显式选择</span>
          <el-button class="test-btn" :loading="embedTesting" @click="testEmbed">测试连接</el-button>
          <span v-if="testResult" :class="testResult.ok ? 'test-ok' : 'test-fail'">{{ testResult.message }}</span>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="resetEmbedForm">重置</el-button>
        <el-button type="primary" :loading="embedSaving" @click="saveEmbedDlg">保存列表</el-button>
      </template>
    </el-dialog>

    <!-- ==================== 分段详情对话框 ==================== -->
    <el-dialog v-model="chunkOpen" width="760px" append-to-body>
      <template #header>
        <div class="chunk-dialog-head">
          <span class="chunk-doc-name">{{ currentDoc?.title }}</span>
          <span class="chunk-count-tag">{{ chunks.length }} 块</span>
          <span class="chunk-tip">编辑分段后保存会自动重新向量化</span>
        </div>
      </template>
      <div v-loading="chunkLoading" class="chunk-list">
        <div v-for="c in chunks" :key="c.id" class="chunk-item">
          <div class="chunk-head">
            <span class="chunk-idx">#{{ c.chunkIndex }}</span>
            <span class="chunk-tokens">{{ c.tokenCount }} 字符</span>
            <span class="chunk-ops">
              <template v-if="editChunkId === c.id">
                <el-button size="small" type="primary" :loading="chunkSaving" @click="saveChunk(c)">保存</el-button>
                <el-button size="small" text @click="cancelChunkEdit">取消</el-button>
              </template>
              <template v-else>
                <el-button size="small" text icon="edit" @click="startChunkEdit(c)">编辑</el-button>
                <el-button size="small" text type="danger" icon="delete" @click="handleChunkDelete(c)">删除</el-button>
              </template>
            </span>
          </div>
          <el-input v-if="editChunkId === c.id" v-model="editChunkContent" type="textarea" :rows="5" class="chunk-edit" />
          <div v-else class="chunk-body">{{ c.content }}</div>
          <el-collapse v-if="c.parentContent">
            <el-collapse-item name="parent">
              <template #title><span class="chunk-parent-title">父块上下文（检索命中后返回给 AI 的完整章节）</span></template>
              <div class="chunk-body chunk-parent">{{ c.parentContent }}</div>
            </el-collapse-item>
          </el-collapse>
        </div>
        <el-empty v-if="!chunkLoading && !chunks.length" description="该文档没有分块" :image-size="70" />
      </div>
    </el-dialog>
  </div>
</template>

<script setup name="Kb">
import { MdPreview } from 'md-editor-v3'
import 'md-editor-v3/lib/preview.css'
import { Search, Plus, Reading, Document, EditPen, Upload, Back, FullScreen, Close, FolderOpened, MoreFilled, Setting, Delete, Grid, Tickets, Notebook, Picture, Files } from '@element-plus/icons-vue'
import { kbOverview, searchKbDoc, listKbDoc, delKbDoc,
  addKb, editKb, delKb, editKbDoc, docContent, docFullUpdate, uploadKbDoc, checkKbDocName,
  docChunks, editKbChunk, delKbChunk, batchDelKbDoc, uploadKbIcon,
  listEmbedProviders, saveEmbedProviders, testEmbedConnection, switchKbEmbed,
  getRebuildStatus, resumeKbRebuild, rebuildKbDocs } from '@csharp/api/connect/kb'

const { proxy } = getCurrentInstance()

// ==================== 视图状态 ====================
const view = ref('kb')            // kb=库主页 / docs=文档列表
const kbCards = ref([])
const currentKb = ref(null)
const manageMode = ref(false)     // 文档列表管理模式（批量选择+操作栏）
const selectedRows = ref([])

function toggleManage() {
  manageMode.value = !manageMode.value
  selectedRows.value = []
  if (manageMode.value) {
    loadEmbedProviders()
    embedSelection.value = currentSelection()
    if (currentKb.value?.embedStatus === 2 && !rebuilding.value) startPollRebuild()
  }
}

// ==================== 嵌入服务切换（管理模式） ====================
const embedProviders = ref([])          // 云端服务列表（apiKey 已脱敏）
const embedSelection = ref('local')     // 当前下拉框选中值
const rebuilding = ref(false)           // 该库是否正在重构
const rebuildInfo = ref({})             // {running,total,done,failed,error,ok}
const rebuildError = ref('')
let rebuildTimer = null

const embedDlgOpen = ref(false)
const embedSaving = ref(false)
const embedTesting = ref(false)
const testResult = ref(null)
const embedForm = ref({ id: '', name: '', protocol: 'openai', baseUrl: '', apiKey: '', model: '', dimensions: 1024 })

const baseUrlPlaceholder = computed(() =>
  embedForm.value.protocol === 'dashscope'
    ? 'https://dashscope.aliyuncs.com/api/v1 或 https://{业务空间ID}.cn-beijing.maas.aliyuncs.com/api/v1'
    : 'https://dashscope.aliyuncs.com/compatible-mode/v1')

function onProtocolChange() {
  testResult.value = null
}

/** 当前库实际绑定的下拉值：云端协议（openai/dashscope）→ providerId；否则 local */
function currentSelection() {
  return ['openai', 'dashscope'].includes(currentKb.value?.embedProvider)
    ? (currentKb.value.embedProviderId || 'local') : 'local'
}

function loadEmbedProviders() {
  listEmbedProviders().then(res => { embedProviders.value = res.data || [] })
}

function onEmbedChange(pid) {
  const cur = currentSelection()
  if (pid === cur) return
  const target = pid === 'local'
    ? { name: '服务器嵌入服务', model: 'bge-m3', dimensions: 1024 }
    : embedProviders.value.find(p => p.id === pid)
  const label = target ? `${target.name}（${target.model} · ${target.dimensions}维）` : pid
  const rollback = () => { embedSelection.value = cur }
  proxy.$modal.confirm(
    `确认把「${currentKb.value.name}」的嵌入服务切换为 ${label} 吗？该库 ${currentKb.value.docCount} 个文档将全量重构向量，期间此库检索不可用。`
  ).then(() => {
    switchKbEmbed({ kbId: currentKb.value.id, providerId: pid }).then(res => {
      if (res.code === 200) {
        rebuildError.value = ''
        const skipped = res.data?.skipped
        proxy.$modal.msgSuccess(skipped
          ? `已切换嵌入服务（该库暂无文档，无需重构）`
          : `已开始全量重构（${res.data?.docCount ?? '?'} 个文档），完成后自动恢复检索`)
        currentKb.value.embedProvider = pid === 'local' ? 'local' : (target?.protocol || 'openai')
        currentKb.value.embedProviderId = pid === 'local' ? '' : pid
        currentKb.value.embedStatus = skipped ? 1 : 2
        if (!skipped) startPollRebuild()
      } else {
        proxy.$modal.msgError(res.msg)
        rollback()
      }
    }).catch(() => rollback())
  }).catch(() => rollback())
}

/** 停止重构轮询；reset=true 时连进度/错误横幅一起清掉（切换知识库用） */
function stopPollRebuild(reset = false) {
  clearInterval(rebuildTimer)
  rebuildTimer = null
  rebuilding.value = false
  if (reset) {
    rebuildInfo.value = {}
    rebuildError.value = ''
  }
}

function startPollRebuild() {
  const kbCode = currentKb.value?.code
  rebuilding.value = true
  clearInterval(rebuildTimer)
  rebuildTimer = setInterval(() => {
    // 用户已切到别的知识库：静默停止轮询，进度横幅只属于发起重构的那个库
    if (currentKb.value?.code !== kbCode) {
      stopPollRebuild()
      return
    }
    getRebuildStatus(kbCode).then(res => {
      rebuildInfo.value = res.data || {}
      if (!rebuildInfo.value.running) {
        clearInterval(rebuildTimer)
        rebuildTimer = null
        rebuilding.value = false
        if (rebuildInfo.value.error) {
          rebuildError.value = rebuildInfo.value.error
          proxy.$modal.msgError('重构中断：' + rebuildInfo.value.error)
        } else {
          rebuildError.value = ''
          proxy.$modal.msgSuccess(`全量重构完成（${rebuildInfo.value.done}/${rebuildInfo.value.total}），已恢复检索`)
        }
        loadOverview()
      }
    })
  }, 3000)
}

// 组件卸载/失活时清理轮询与防抖定时器：
// 此前无任何清理钩子，keep-alive 下「切库自停」条件永不成立，离开页面后仍每 3 秒请求重构状态
onBeforeUnmount(() => {
  stopPollRebuild(true)
  clearTimeout(searchTimer)
})
onDeactivated(() => {
  stopPollRebuild(true)
  clearTimeout(searchTimer)
})

function resumeRebuild() {
  resumeKbRebuild(currentKb.value?.code).then(res => {
    if (res.code === 200) {
      rebuildError.value = ''
      startPollRebuild()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  })
}

// ==================== 云端嵌入服务管理弹窗 ====================
function openEmbedDlg() {
  loadEmbedProviders()
  resetEmbedForm()
  embedDlgOpen.value = true
}

function resetEmbedForm() {
  embedForm.value = { id: '', name: '', baseUrl: '', apiKey: '', model: '', dimensions: 1024 }
  testResult.value = null
}

function editEmbed(p) {
  embedForm.value = { id: p.id, name: p.name, protocol: p.protocol || 'openai', baseUrl: p.baseUrl, apiKey: '', model: p.model, dimensions: p.dimensions }
  testResult.value = null
}

function delEmbed(p) {
  proxy.$modal.confirm(`确认删除云端服务「${p.name}」吗？（已绑定该服务的知识库将按原配置继续运行）`).then(() => {
    const list = embedProviders.value.filter(x => x.id !== p.id).map(x => ({
      id: x.id, name: x.name, protocol: x.protocol || 'openai', baseUrl: x.baseUrl,
      model: x.model, dimensions: x.dimensions, apiKey: ''
    }))
    saveEmbedProviders(list).then(res => {
      if (res.code === 200) {
        embedProviders.value = res.data || []
        proxy.$modal.msgSuccess('已删除')
      } else {
        proxy.$modal.msgError(res.msg)
      }
    })
  }).catch(() => {})
}

function testEmbed() {
  if (!embedForm.value.baseUrl || !embedForm.value.model ||
      (!embedForm.value.apiKey && !embedForm.value.id)) {
    proxy.$modal.msgWarning('请先填写 Base URL / API Key / 模型')
    return
  }
  embedTesting.value = true
  testEmbedConnection(embedForm.value).then(res => {
    testResult.value = res.data || { ok: false, message: '无响应' }
  }).finally(() => { embedTesting.value = false })
}

function saveEmbedDlg() {
  if (!embedForm.value.name || !embedForm.value.baseUrl || !embedForm.value.model) {
    proxy.$modal.msgWarning('名称 / Base URL / 模型必填')
    return
  }
  // 未编辑的项 apiKey 传空 → 后端沿用旧值；新增/编辑项传用户输入
  const list = embedProviders.value.map(p => ({
    id: p.id, name: p.name, protocol: p.protocol || 'openai', baseUrl: p.baseUrl,
    model: p.model, dimensions: p.dimensions, apiKey: ''
  }))
  if (embedForm.value.id) {
    const it = list.find(x => x.id === embedForm.value.id)
    if (it) Object.assign(it, {
      name: embedForm.value.name, protocol: embedForm.value.protocol || 'openai', baseUrl: embedForm.value.baseUrl,
      model: embedForm.value.model, dimensions: embedForm.value.dimensions,
      apiKey: embedForm.value.apiKey
    })
  } else {
    list.push({
      id: '', name: embedForm.value.name, protocol: embedForm.value.protocol || 'openai', baseUrl: embedForm.value.baseUrl,
      model: embedForm.value.model, dimensions: embedForm.value.dimensions, apiKey: embedForm.value.apiKey
    })
  }
  embedSaving.value = true
  saveEmbedProviders(list).then(res => {
    if (res.code === 200) {
      embedProviders.value = res.data || []
      proxy.$modal.msgSuccess('已保存')
      resetEmbedForm()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).finally(() => { embedSaving.value = false })
}

function onRowClick(row) {
  if (!manageMode.value) openPreview(row)
}

function onSelectionChange(rows) {
  selectedRows.value = rows
}

function handleKbMenu(cmd, kb) {
  if (cmd === 'edit') openKbDialog(kb)
  else if (cmd === 'delete') handleKbDelete(kb)
}

// ==================== 库主页搜索 ====================
// 两种模式：按知识库名称（客户端过滤卡片）/ 按文档名称（后端跨库搜索，命中库保留、命中文档卡片内置顶高亮）
const searchMode = ref('kb')
const searchText = ref('')
const docMatches = ref([])       // 按文档名称搜索的命中结果 [{id,title,kbCode,kbName,updateTime}]
const searchDone = ref(false)    // 结果返回前不过滤，避免卡片闪空
let searchTimer = null

const matchedKbCodes = computed(() => new Set(docMatches.value.map(m => m.kbCode)))

const filteredCards = computed(() => {
  if (!searchText.value.trim()) return kbCards.value
  if (searchMode.value === 'kb') {
    const kw = searchText.value.trim().toLowerCase()
    return kbCards.value.filter(k =>
      k.name.toLowerCase().includes(kw) || (k.describe || '').toLowerCase().includes(kw))
  }
  // 按文档名称：结果回来前保持全部卡片，回来后只保留含命中文档的库
  if (!searchDone.value) return kbCards.value
  return kbCards.value.filter(k => matchedKbCodes.value.has(k.code))
})

function matchedDocsOf(kbCode) {
  return docMatches.value.filter(m => m.kbCode === kbCode)
}

function onSearchInput() {
  clearTimeout(searchTimer)
  if (!searchText.value.trim()) { clearSearch(); return }
  if (searchMode.value === 'kb') return   // 名称过滤是纯前端，无需请求
  searchTimer = setTimeout(() => {
    searchKbDoc(searchText.value.trim()).then(res => {
      docMatches.value = res.data || []
      searchDone.value = true
    }).catch(() => { searchDone.value = true })
  }, 400)
}

function clearSearch() {
  docMatches.value = []
  searchDone.value = false
}

// 头像存知识库 PG（icon_data bytea），经后端接口输出（img 标签无法带鉴权头，接口为匿名 GET）
function kbIconUrl(kb) {
  return import.meta.env.VITE_APP_BASE_API + `/connect/kb/icon/${kb.id}?v=${kb.icon || ''}`
}

// ==================== 进入/返回库 ====================
function enterKb(kb) {
  currentKb.value = kb
  view.value = 'docs'
  manageMode.value = false
  selectedRows.value = []
  queryParams.value = { pageNum: 1, pageSize: 20, Keyword: '' }
  getList()
  // 换库时清掉上一个库的重构横幅与轮询，避免别的库误显"正在重构"
  stopPollRebuild(true)
  // 该库自身正处于重构状态时自动进入轮询（比如刚在别的端切换了嵌入服务）
  if (kb.embedStatus === 2) startPollRebuild()
}

function backToKb() {
  view.value = 'kb'
  loadOverview()
}

// ==================== 文档列表 ====================
const loading = ref(false)
const docList = ref([])
const total = ref(0)
const queryParams = ref({ pageNum: 1, pageSize: 20, Keyword: '' })

function getList() {
  loading.value = true
  listKbDoc({ ...queryParams.value, kbCode: currentKb.value?.code }).then(res => {
    docList.value = res.data.result || []
    total.value = res.data.totalNum || 0
  }).finally(() => { loading.value = false })
}

function handleDocSearch() {
  queryParams.value.pageNum = 1
  getList()
}

/** 按文件扩展名/来源返回文档类型图标与颜色（word 蓝 / 表格 绿 / 演示 橙 / pdf 红 / 图片 紫 / 代码 青） */
function docTypeOf(row) {
  if (row.sourceType === 'manual') return { icon: EditPen, color: '#b26a00' }
  const ext = (row.filePath || '').split('.').pop()?.toLowerCase() || ''
  const map = {
    doc: { icon: Document, color: '#2b579a' },
    docx: { icon: Document, color: '#409EFF' },
    xls: { icon: Grid, color: '#217346' },
    xlsx: { icon: Grid, color: '#2ba471' },
    csv: { icon: Grid, color: '#2ba471' },
    pptx: { icon: Tickets, color: '#d24726' },
    pdf: { icon: Document, color: '#e03e3e' },
    txt: { icon: Tickets, color: '#6b7280' },
    md: { icon: Notebook, color: '#7c3aed' },
    html: { icon: Notebook, color: '#13a8a8' },
    htm: { icon: Notebook, color: '#13a8a8' },
    xml: { icon: Files, color: '#8f8f8f' },
    json: { icon: Files, color: '#c9a227' },
    jpg: { icon: Picture, color: '#c261d6' },
    jpeg: { icon: Picture, color: '#c261d6' },
    png: { icon: Picture, color: '#c261d6' },
    webp: { icon: Picture, color: '#c261d6' }
  }
  return map[ext] || { icon: Document, color: '#9aaef0' }
}

// ==================== 文档预览 / 编辑 / 下载 ====================
const previewOpen = ref(false)
const previewFull = ref(false)
const previewLoading = ref(false)
const previewSaving = ref(false)
const previewEditing = ref(false)
const previewDoc = ref(null)
const previewContent = ref('')
const previewDraft = ref('')
const previewFileUrl = ref('')     // 原始文件地址（非空 = 已落盘，可源文件预览）
const previewCode = ref('')        // json/xml 原文（拉取落盘文件做代码高亮预览）

/** 预览类型：pdf/html 原文件直渲染，office 系按需转 PDF 查看，图片直显，json/xml 代码高亮，其余按文本渲染 */
const previewKind = computed(() => {
  const ext = (previewDoc.value?.filePath || previewFileUrl.value || '').split('.').pop()?.toLowerCase() || ''
  if (ext === 'pdf' || ext === 'html' || ext === 'htm') return 'iframe'
  if (['jpg', 'jpeg', 'png', 'webp'].includes(ext)) return 'image'
  if (ext === 'json' || ext === 'xml') return 'code'
  if (['doc', 'docx', 'xls', 'xlsx', 'pptx'].includes(ext)) return 'office'
  return 'text'
})
const previewSrc = computed(() => {
  const base = import.meta.env.VITE_APP_BASE_API || ''
  if (!previewDoc.value) return ''
  // office 系走"按需转 PDF"代理；其余直接用落盘原文件地址
  if (previewKind.value === 'office') {
    if (!previewFileUrl.value) return ''
    // preview 端点匿名访问同样要求 KbFileToken 签名，复用 fileUrl 附带的 exp/sig 查询串
    const qIndex = previewFileUrl.value.indexOf('?')
    const query = qIndex >= 0 ? previewFileUrl.value.substring(qIndex) : ''
    return `${base}/connect/kb/preview/${previewDoc.value.id}${query}`
  }
  return base + previewFileUrl.value
})

/**
 * 预览 Markdown 净化：交给 md-editor-v3 渲染（代码高亮 / mermaid 图表 / GFM 表格）
 * - 跳过分块锚点行「[文档标题]」（每块开头都有，纯检索用，预览不需要）
 * - 管道表格补分隔行：xlsx 入库的表格只有数据行，没有 GFM 的 |---|---|，不补渲染不成表
 * - 表格被分块切断时中间夹着空行，前后都是管道行则跳过空行拼回去
 */
const previewMarkdown = computed(() => {
  // 锚点行 = [文档标题｜章节路径]（结构感知分块后路径可能较长，上限 120）
  const anchor = /^\[[^\[\]]{1,120}\]$/
  const lines = (previewContent.value || '').split('\n').filter((l) => !(l.trim() && anchor.test(l.trim())))
  const isPipe = (s) => s.includes('|') && (s.includes(' | ') || s.trim().startsWith('|'))
  const isSep = (s) => /^[\s|:-]*-[\s|:-]*$/.test(s)
  const cols = (s) => {
    let n = s.split('|').length
    if (s.trim().startsWith('|')) n--
    if (s.trim().endsWith('|')) n--
    return Math.max(n, 1)
  }
  const out = []
  for (let i = 0; i < lines.length; i++) {
    const cur = lines[i]
    // 分块边界空行：前后都是管道行 → 跳过，被分块切断的同一张表拼回去
    if (!cur.trim() && out.length && isPipe(out[out.length - 1]) && i + 1 < lines.length && isPipe(lines[i + 1])) continue
    // 表头后补 GFM 分隔行（xlsx 旧解析数据没有 |---|---|，不补渲染不成表）。
    // 判定必须回溯「前一个非空行」而非前一行：分块边界处前一行是（锚点过滤后的）空行，
    // 只看前一行会把下一分块的首个数据行误判成表头，凭空插出一条 --- 数据行。
    const prevNonEmpty = (() => {
      for (let j = out.length - 1; j >= 0; j--) if (out[j].trim()) return out[j]
      return ''
    })()
    out.push(cur)
    if (
      isPipe(cur) && !isSep(cur) &&
      i + 1 < lines.length && isPipe(lines[i + 1]) && !isSep(lines[i + 1]) &&
      !isPipe(prevNonEmpty)
    ) {
      out.push(Array(cols(cur)).fill('---').join(' | '))
    }
  }
  return out.join('\n')
})

/** json/xml：拉取落盘原文做代码高亮预览；原文拉取失败或过大时回退到入库文本渲染 */
const previewRender = computed(() => {
  if (previewKind.value === 'code' && previewCode.value) {
    const lang = (previewDoc.value?.filePath || '').split('.').pop()?.toLowerCase() === 'json' ? 'json' : 'xml'
    return `\`\`\`${lang}\n${previewCode.value}\n\`\`\``
  }
  return previewMarkdown.value
})

function openPreview(row) {
  previewDoc.value = row
  previewOpen.value = true
  previewFull.value = false
  previewEditing.value = false
  previewLoading.value = true
  previewContent.value = ''
  previewFileUrl.value = ''
  previewCode.value = ''
  docContent(row.id).then(res => {
    previewContent.value = res.data?.content || ''
    previewFileUrl.value = res.data?.fileUrl || ''
    if (previewFileUrl.value && previewKind.value === 'code') {
      // doc/file 是匿名 GET，直接 fetch 原文；超大文件（>300KB）回退文本渲染，避免卡顿
      fetch(previewSrc.value)
        .then(r => (r.ok ? r.text() : Promise.reject(new Error(r.status))))
        .then(t => { if (t.length <= 300000) previewCode.value = t })
        .catch(() => {})
    }
  }).finally(() => { previewLoading.value = false })
}

function startEdit() {
  previewDraft.value = previewContent.value
  previewEditing.value = true
}

function cancelEdit() {
  previewEditing.value = false
}

function saveFullContent() {
  if (!previewDraft.value.trim()) {
    proxy.$modal.msgWarning('内容不能为空')
    return
  }
  previewSaving.value = true
  docFullUpdate({ id: previewDoc.value.id, content: previewDraft.value }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess(`保存成功，已重新分块向量化（${res.data?.chunks ?? '?'} 块）`)
      previewContent.value = previewDraft.value
      previewEditing.value = false
      getList()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).finally(() => { previewSaving.value = false })
}

function downloadDoc() {
  const blob = new Blob([previewContent.value], { type: 'text/plain;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${previewDoc.value?.title || 'document'}.txt`
  a.click()
  URL.revokeObjectURL(url)
}

// ==================== 上传文档（支持批量，逐个入库；同名先询问是否覆盖） ====================
const uploadOpen = ref(false)
const uploading = ref(false)
const uploadFiles = ref([])
const uploadDone = ref(0)
const uploadRef = ref(null)

function onFilePick(file) {
  uploadFiles.value.push(file.raw)
}

function onFileRemove(file) {
  uploadFiles.value = uploadFiles.value.filter(f => f !== file.raw)
}

/** 清空 el-upload 组件内部文件列表与本地暂存（否则重开弹窗旧文件还挂在界面上） */
function resetUploadPanel() {
  uploadFiles.value = []
  uploadDone.value = 0
  uploadRef.value?.clearFiles()
}

async function doUpload() {
  if (!uploadFiles.value.length) return
  const kbCode = currentKb.value?.code || 'default'

  // 同名检查（去扩展名比对）：库内已有同名文件时让用户决定是否覆盖。
  // 确认框点「不覆盖」会以 'cancel' reject —— 必须与"检查接口失败"分开捕获，
  // 不覆盖 = 继续正常上传（保留两个版本），只有接口异常才静默降级
  let overwrite = false
  try {
    const check = await checkKbDocName({ kbCode, titles: uploadFiles.value.map(f => f.name) })
    const exists = (check.data || []).map(d => d.title)
    if (exists.length) {
      try {
        await proxy.$confirm(
          `以下文件在知识库中已存在：\n${exists.join('、')}\n是否覆盖旧文件？（不覆盖将同时保留新旧两个版本）`,
          '同名文件确认',
          { confirmButtonText: '覆盖旧文件', cancelButtonText: '不覆盖，保留两个版本', type: 'warning' }
        )
        overwrite = true
      } catch (e) {
        overwrite = false   // 点了「不覆盖」或关闭确认框：照常上传，不清理旧文档
      }
    }
  } catch (e) {
    // 同名检查接口失败：不阻断上传，仅按不覆盖继续
  }

  uploading.value = true
  uploadDone.value = 0
  const ok = [], failFiles = []
  // 有界并发（3）：几百个文件串行逐个入库耗时不可接受；并发过高又会放大嵌入服务连接层压力
  // （Python 端入库实际并发为 2），3 路并行 + 失败保留重试是平衡值
  const CONCURRENCY = 3
  const queue = [...uploadFiles.value]
  async function uploadWorker() {
    while (queue.length) {
      const f = queue.shift()
      const fd = new FormData()
      fd.append('file', f)
      fd.append('kbCode', kbCode)
      if (overwrite) fd.append('overwrite', 'true')
      try {
        const res = await uploadKbDoc(fd)
        if (res.code === 200) {
          const d = res.data || {}
          ok.push(`「${d.title}」${d.chunks} 块${d.action === 'updated' ? '(覆盖)' : ''}`)
        } else {
          failFiles.push({ file: f, msg: res.msg })
        }
      } catch (e) {
        failFiles.push({ file: f, msg: '请求失败' })
      }
      uploadDone.value++
    }
  }
  await Promise.all(Array.from({ length: Math.min(CONCURRENCY, queue.length) }, () => uploadWorker()))
  uploading.value = false
  if (ok.length) proxy.$modal.msgSuccess(`成功入库 ${ok.length} 个：${ok.join('、')}`)
  if (failFiles.length) proxy.$modal.msgError(`失败 ${failFiles.length} 个：${failFiles.map(x => `「${x.file.name}」${x.msg}`).join('；')}`)
  // 成功入库的文件从弹窗移除；失败的保留在面板里便于重试（修复：退出重进弹窗文件残留）
  resetUploadPanel()
  for (const x of failFiles) uploadRef.value?.handleStart(x.file)
  if (!failFiles.length) uploadOpen.value = false
  getList()
}

// ==================== 知识库 CRUD ====================
const kbOpen = ref(false)
const kbForm = ref({ id: null, name: '', describe: '', icon: '' })
const iconPreview = ref('')
const kbRules = {
  name: [{ required: true, message: '名称不能为空', trigger: 'blur' }]
}

function openKbDialog(kb) {
  kbForm.value = kb
    ? { id: kb.id, name: kb.name, describe: kb.describe, icon: kb.icon }
    : { id: null, name: '', describe: '', icon: '' }
  iconPreview.value = kb?.icon ? kbIconUrl(kb) : ''
  kbOpen.value = true
}

function onIconPick(file) {
  const ext = '.' + (file.name.split('.').pop() || '').toLowerCase()
  if (!['.png', '.jpg', '.jpeg', '.webp'].includes(ext)) {
    proxy.$modal.msgWarning(`图标仅支持 png/jpg/jpeg/webp，收到 ${ext}`)
    return
  }
  iconPreview.value = URL.createObjectURL(file.raw)
  const fd = new FormData()
  fd.append('file', file.raw)
  fd.append('id', kbForm.value.id)
  uploadKbIcon(fd).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('图标已更新')
      loadOverview()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  })
}

function submitKb() {
  proxy.$refs['kbFormRef'].validate(valid => {
    if (!valid) return
    const action = kbForm.value.id ? editKb : addKb
    action(kbForm.value).then(res => {
      if (res.code === 200) {
        proxy.$modal.msgSuccess(kbForm.value.id ? '保存成功' : '新建成功（编码已自动生成）')
        kbOpen.value = false
        loadOverview()
      } else {
        proxy.$modal.msgError(res.msg)
      }
    })
  })
}

function handleKbDelete(kb) {
  proxy.$modal.confirm(
    `确认删除知识库「${kb.name}」吗？库下 ${kb.docCount} 个文档的检索将立即失效（数据保留，可人工恢复）`).then(() => {
    return delKb(kb.id)
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('删除成功')
      backToKb()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

// ==================== 文档改名/删除 ====================
const docOpen = ref(false)
const docForm = ref({ id: null, title: '' })

function openDocDialog(row) {
  docForm.value = { id: row.id, title: row.title }
  docOpen.value = true
}

function submitDoc() {
  if (!docForm.value.title.trim()) {
    proxy.$modal.msgWarning('名称不能为空')
    return
  }
  editKbDoc(docForm.value).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('保存成功')
      docOpen.value = false
      getList()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  })
}

function handleDocDelete(row) {
  proxy.$modal.confirm(
    `确认删除文档「${row.title}」吗？将连带删除其 ${row.actualChunks} 个分块（原文文件不动，重新入库可恢复）`).then(() => {
    return delKbDoc(row.id)
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess(`删除成功（清理 ${res.data?.deletedChunks ?? 0} 个分块）`)
      getList()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

function handleBatchDelete() {
  const ids = selectedRows.value.map(r => r.id)
  if (!ids.length) return
  proxy.$modal.confirm(
    `确认批量删除选中的 ${ids.length} 个文档吗？将连带删除全部分块（原文文件不动，重新入库可恢复）`).then(() => {
    return batchDelKbDoc(ids)
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess(`批量删除成功（清理 ${res.data?.deletedChunks ?? 0} 个分块）`)
      selectedRows.value = []
      getList()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

// ==================== 文档重构（重新向量化，单/批量共用） ====================
// 按当前库绑定的嵌入服务重算文档全部分块的向量；后台异步执行，进度走 rebuilding 轮询。

function handleDocRebuild(row) {
  if (rebuilding.value) return
  proxy.$modal.confirm(
    `确认重新向量化文档「${row.title}」吗？将按当前嵌入服务重算其 ${row.actualChunks} 个分块的向量。`).then(() => {
    return rebuildKbDocs({ kbCode: currentKb.value?.code, ids: [row.id] })
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess(`已开始重构（共 ${res.data?.total ?? '?'} 块）`)
      startPollRebuild()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

function handleBatchRebuild() {
  if (rebuilding.value) return
  const ids = selectedRows.value.map(r => r.id)
  if (!ids.length) return
  const totalChunks = selectedRows.value.reduce((s, r) => s + (r.actualChunks || 0), 0)
  proxy.$modal.confirm(
    `确认批量重构选中的 ${ids.length} 个文档吗？将按当前嵌入服务重算共 ${totalChunks} 个分块的向量，期间这些文档的检索结果可能不完整。`).then(() => {
    return rebuildKbDocs({ kbCode: currentKb.value?.code, ids })
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess(`已开始批量重构（共 ${res.data?.total ?? '?'} 块）`)
      selectedRows.value = []
      startPollRebuild()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

// ==================== 分段查看/编辑/删除 ====================
const chunkOpen = ref(false)
const chunkLoading = ref(false)
const chunks = ref([])
const currentDoc = ref(null)
const editChunkId = ref(null)
const editChunkContent = ref('')
const chunkSaving = ref(false)

function handleChunks(row) {
  currentDoc.value = row
  chunkOpen.value = true
  loadChunks()
}

function loadChunks() {
  chunkLoading.value = true
  chunks.value = []
  docChunks(currentDoc.value.id).then(res => {
    chunks.value = res.data || []
  }).finally(() => { chunkLoading.value = false })
}

function startChunkEdit(row) {
  editChunkId.value = row.id
  editChunkContent.value = row.content
}

function cancelChunkEdit() {
  editChunkId.value = null
  editChunkContent.value = ''
}

function saveChunk(row) {
  if (!editChunkContent.value.trim()) {
    proxy.$modal.msgWarning('内容不能为空')
    return
  }
  chunkSaving.value = true
  editKbChunk({ id: row.id, content: editChunkContent.value }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('保存成功，已重新向量化')
      cancelChunkEdit()
      loadChunks()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).finally(() => { chunkSaving.value = false })
}

function handleChunkDelete(row) {
  proxy.$modal.confirm(`确认删除第 ${row.chunkIndex} 块吗？`).then(() => {
    return delKbChunk(row.id)
  }).then(res => {
    if (res.code === 200) {
      proxy.$modal.msgSuccess('删除成功')
      loadChunks()
      getList()
    } else {
      proxy.$modal.msgError(res.msg)
    }
  }).catch(() => {})
}

// ==================== 初始化 ====================
function loadOverview() {
  kbOverview().then(res => {
    kbCards.value = res.data || []
    if (currentKb.value) {
      currentKb.value = kbCards.value.find(k => k.code === currentKb.value.code) || null
    }
  })
}

loadOverview()
</script>

<style scoped>
.kb-page { padding: 16px 20px 8px; }

/* ---- 页头 ---- */
.page-head {
  display: flex; align-items: center; justify-content: space-between;
  margin-bottom: 16px;
}
.head-left { display: flex; align-items: baseline; gap: 10px; }
.head-title { font-size: 18px; font-weight: 600; color: #1f2329; }
.head-sub { font-size: 12px; color: #909399; }
.head-search { display: flex; }
.search-mode { width: 150px; flex: none; }
.search-mode :deep(.el-select__wrapper) { border-radius: 6px 0 0 6px; }
.search-input { width: 380px; }
.search-input :deep(.el-input__wrapper) { border-radius: 0 6px 6px 0; }

/* ---- 搜索结果 ---- */
.search-results {
  background: #fff; border: 1px solid #ebeef5; border-radius: 10px;
  padding: 8px 14px 10px; margin-bottom: 14px;
}
.search-result-title { font-size: 12px; color: #909399; padding: 6px 0; }
.search-hit {
  display: flex; align-items: center; gap: 10px;
  padding: 8px 6px; border-radius: 6px; cursor: pointer;
}
.search-hit:hover { background: #f7f8fa; }
.search-hit + .search-hit { border-top: 1px solid #f2f3f5; }
.hit-score { font-size: 12px; font-weight: 600; padding: 1px 8px; border-radius: 10px; flex: none; }
.search-hit-title { flex: 1; font-size: 13px; color: #1f2329; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.search-hit-kb { font-size: 12px; color: #409EFF; background: #eef2fd; padding: 1px 8px; border-radius: 10px; flex: none; }
.search-hit-time { font-size: 12px; color: #a8abb2; flex: none; }
.search-empty { padding: 16px; text-align: center; font-size: 13px; color: #909399; }

/* ---- 库卡片网格 ---- */
.kb-grid {
  display: grid; gap: 14px;
  grid-template-columns: repeat(auto-fill, minmax(280px, 1fr));
}
.kb-card {
  background: #fff; border: 1px solid #ebeef5; border-radius: 10px;
  padding: 14px 16px 10px; cursor: pointer;
  display: flex; flex-direction: column;
  transition: border-color 0.15s ease, box-shadow 0.15s ease;
}
.kb-card:hover { border-color: #c6d4f4; box-shadow: 0 3px 10px rgba(64, 158, 255, 0.1); }
.kb-card-head { display: flex; gap: 10px; align-items: flex-start; margin-bottom: 10px; }
.kb-more { margin-left: auto; flex: none; }
.kb-more-icon { color: #909399; font-size: 16px; cursor: pointer; padding: 2px; border-radius: 4px; }
.kb-more-icon:hover { color: #409EFF; background: #eef2fd; }
.kb-icon {
  width: 34px; height: 34px; border-radius: 8px; flex: none;
  background: #eef2fd; color: #409EFF;
  display: inline-flex; align-items: center; justify-content: center; font-size: 18px;
}
.kb-icon.big { width: 44px; height: 44px; font-size: 24px; }
.kb-card-title { min-width: 0; display: flex; flex-direction: column; }
.kb-name { font-size: 14px; font-weight: 600; color: #1f2329; }
.kb-desc { font-size: 12px; color: #909399; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.kb-card-docs { flex: 1; display: flex; flex-direction: column; gap: 2px; }
.kb-doc-row { display: flex; justify-content: space-between; gap: 10px; font-size: 12px; padding: 3px 0; }
.kb-doc-row::before { content: '·'; color: #c0c4cc; margin-right: 2px; }
.kb-doc-title { flex: 1; color: #4b5563; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.kb-doc-time { color: #a8abb2; flex: none; }
.kb-doc-empty { font-size: 12px; color: #c0c4cc; padding: 8px 0; }
.kb-card-foot { font-size: 12px; color: #a8abb2; margin-top: 8px; padding-top: 8px; border-top: 1px solid #f2f3f5; }

.kb-card-add {
  align-items: center; justify-content: center;
  min-height: 150px; color: #909399;
  border-style: dashed;
}
.kb-card-add:hover { color: #409EFF; border-color: #9aaef0; }
.kb-add-icon { font-size: 26px; margin-bottom: 6px; }

/* ---- 文档列表页 ---- */
.doc-head { display: flex; align-items: center; gap: 12px; margin-bottom: 18px; }
.back-btn { font-size: 13px; }
.doc-head-info { min-width: 0; flex: 1; display: flex; flex-direction: column; }
.doc-head-name { font-size: 16px; font-weight: 600; color: #1f2329; }
.doc-head-desc {
  font-size: 12px; color: #a8abb2; cursor: pointer;
  display: inline-flex; align-items: center; gap: 4px; margin-top: 2px;
}
.doc-head-desc:hover { color: #409EFF; }
.desc-edit { font-size: 12px; }
.doc-head-actions { display: flex; gap: 8px; flex: none; }

.doc-section-row { display: flex; align-items: center; justify-content: space-between; margin-bottom: 8px; }
.doc-section-title { font-size: 13px; font-weight: 600; color: #1f2329; }
.manage-actions { display: flex; gap: 8px; }
.doc-table { border-radius: 8px; }
.doc-title-cell { display: flex; align-items: center; gap: 8px; }
.doc-icon { color: #9aaef0; font-size: 17px; flex: none; }
.doc-title { font-size: 13px; color: #1f2329; }
.time-text { font-size: 12px; color: #909399; }
.doc-empty { padding: 30px 0; color: #909399; }
.doc-empty-icon { font-size: 40px; color: #c0c4cc; margin-bottom: 8px; }
.pager-row { display: flex; justify-content: flex-end; margin-top: 10px; }

/* ---- 预览抽屉 ---- */
.preview-wrap { display: flex; flex-direction: column; height: 100%; }
.preview-bar {
  display: flex; align-items: center; justify-content: space-between;
  padding-bottom: 12px; border-bottom: 1px solid #f2f3f5; margin-bottom: 12px;
}
.preview-title {
  display: flex; align-items: center; gap: 8px;
  font-size: 15px; font-weight: 600; color: #1f2329;
}
.preview-actions { display: flex; gap: 6px; align-items: center; }
.preview-body { flex: 1; overflow-y: auto; }
.preview-text {
  font-family: inherit; font-size: 13px; color: #374151;
  line-height: 1.9; white-space: pre-wrap; word-break: break-word; margin: 0;
}
.preview-editor :deep(textarea) { line-height: 1.8; font-size: 13px; }

/* ---- Markdown 预览（md-editor-v3：代码高亮 + mermaid） ---- */
.preview-render :deep(.markdown-body) {
  font-size: 13px;
  color: #374151;
  line-height: 1.9;
  background: transparent;
}
.preview-render :deep(.markdown-body table) {
  display: table;
  width: auto;
  max-width: 100%;
}
.preview-render :deep(td),
.preview-render :deep(th) {
  white-space: pre-wrap;
  word-break: break-word;
}

/* ---- 库图标 / 头像上传 ---- */
.kb-icon-img { width: 100%; height: 100%; object-fit: cover; border-radius: 8px; }
.kb-icon-upload :deep(.el-upload) { display: flex; }
.icon-preview { width: 64px; height: 64px; border-radius: 8px; object-fit: cover; border: 1px solid #ebeef5; }
.icon-placeholder {
  width: 64px; height: 64px; border: 1px dashed #dcdfe6; border-radius: 8px;
  display: flex; flex-direction: column; align-items: center; justify-content: center;
  color: #909399; font-size: 11px; cursor: pointer;
}
.icon-placeholder:hover { border-color: #409EFF; color: #409EFF; }
.icon-tip { font-size: 11px; color: #a8abb2; margin-left: 10px; }

/* ---- 搜索命中文档高亮 ---- */
.kb-doc-row.hit { background: #fffbe8; border-radius: 4px; padding: 3px 4px; }
.kb-doc-row.hit .kb-doc-title { color: #b26a00; font-weight: 500; }
.menu-danger { color: #f56c6c; display: inline-flex; align-items: center; gap: 6px; }
.doc-search { width: 240px; }

/* ---- 分段弹窗 ---- */
.chunk-dialog-head { display: flex; align-items: center; gap: 8px; }
.chunk-doc-name { font-size: 14px; font-weight: 600; color: #1f2329; }
.chunk-count-tag { font-size: 12px; background: #eef2fd; color: #409EFF; padding: 2px 8px; border-radius: 10px; }
.chunk-tip { font-size: 12px; color: #a8abb2; margin-left: auto; }
.chunk-list { max-height: 480px; overflow-y: auto; display: flex; flex-direction: column; gap: 10px; }
.chunk-item { border: 1px solid #ebeef5; border-radius: 8px; padding: 10px 12px; background: #fafbfc; }
.chunk-head { display: flex; align-items: center; gap: 8px; margin-bottom: 6px; }
.chunk-idx { font-size: 12px; font-weight: 600; color: #409EFF; background: #eef2fd; padding: 1px 8px; border-radius: 6px; }
.chunk-tokens { font-size: 12px; color: #a8abb2; }
.chunk-ops { margin-left: auto; }
.chunk-body { font-size: 13px; color: #4b5563; line-height: 1.7; white-space: pre-wrap; }
.chunk-edit { margin-top: 4px; }
.chunk-parent-title { font-size: 12px; color: #909399; }
.chunk-parent { white-space: pre-wrap; max-height: 260px; overflow: auto; background: #f8f9fb; border-radius: 6px; padding: 8px; margin-top: 4px; }

/* ---- 上传 ---- */
.upload-tip { margin-bottom: 12px; }
.upload-area :deep(.el-upload-dragger) { padding: 24px; }
.upload-icon { font-size: 34px; color: #9aaef0; margin-bottom: 6px; }

/* ---- 嵌入服务切换 ---- */
.embed-select { width: 280px; }
.rebuild-alert { margin-bottom: 10px; }
.embed-list { margin-bottom: 12px; }
.embed-item {
  display: flex; align-items: center; gap: 10px;
  padding: 8px 12px; border: 1px solid #ebeef5; border-radius: 8px; margin-bottom: 6px;
  background: #fafbfc;
}
.embed-item-main { flex: 1; display: flex; flex-direction: column; gap: 2px; min-width: 0; }
.embed-item-name { font-size: 13px; font-weight: 600; color: #1f2329; }
.embed-item-meta { font-size: 12px; color: #909399; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.embed-item-key { font-size: 12px; color: #a8abb2; }
.embed-item-key.key-missing { color: #e6a23c; }
.embed-item-ops { flex: none; }
.embed-form-title { font-size: 13px; font-weight: 600; color: #1f2329; margin: 14px 0 10px; }
.dim-select { width: 140px; }
.preview-frame { width: 100%; height: calc(100vh - 180px); border: 0; border-radius: 8px; background: #f5f6f8; }
.preview-image-wrap { display: flex; justify-content: center; align-items: flex-start; overflow: auto; }
.preview-image { max-width: 100%; border-radius: 8px; box-shadow: 0 1px 6px rgba(0,0,0,.08); }
.dim-hint { font-size: 12px; color: #b26a00; margin-left: 10px; }
.test-btn { margin-left: 12px; }
.test-ok { color: #1a7f37; font-size: 12px; margin-left: 10px; }
.test-fail { color: #f56c6c; font-size: 12px; margin-left: 10px; }
</style>
