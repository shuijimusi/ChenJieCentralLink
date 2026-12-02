<template>
  <div class="app-container">
    <!-- 头部：标题 + 搜索 + 新建 -->
    <div class="cl-head">
      <div>
        <h2 class="cl-title">连接器</h2>
        <p class="cl-sub">统一管理 SQL / API / MCP / 脚本 / 连接流类型连接器，上线后才能被连接流与技能调用</p>
      </div>
      <div class="cl-head-right">
        <el-input
          v-model="queryParams.Keyword"
          class="cl-search"
          placeholder="搜索名称 / 类型 / 描述 / 接口地址"
          clearable
          @keyup.enter="handleQuery"
          @clear="handleQuery"
        >
          <template #suffix>
            <el-icon class="cl-search-icon" @click="handleQuery"><Search /></el-icon>
          </template>
        </el-input>
        <el-button circle icon="refresh" @click="resetQuery" />
        <el-button type="primary" icon="plus" @click="handleAdd">新建连接器</el-button>
      </div>
    </div>

    <!-- 筛选行：状态（前端过滤当前页）+ 右侧全局操作 -->
    <div class="cl-filters">
      <div class="cl-filter-group">
        <span class="cl-filter-label">状态</span>
        <button
          v-for="f in statusFilters"
          :key="f.value"
          class="cl-chip"
          :class="{ 'cl-chip-active': statusFilter === f.value }"
          @click="handleStatusFilter(f.value)"
        >
          {{ f.label }}
        </button>
      </div>
      <div class="cl-filter-right">
        <!-- 视图切换：卡片 / 横向列表。选择记在 localStorage，刷新和下次进来都保持 -->
        <el-radio-group v-model="viewMode" size="small" class="cl-view-switch">
          <el-radio-button value="card">卡片</el-radio-button>
          <el-radio-button value="list">横向</el-radio-button>
        </el-radio-group>
        <el-button type="info" plain icon="document" @click="logOpen = true">连接器日志</el-button>
        <el-button type="primary" plain icon="upload" @click="openImportDialog">导入</el-button>
        <el-button
          :type="batchMode ? 'primary' : 'default'"
          plain
          icon="select"
          @click="toggleBatchMode"
        >
          {{ batchMode ? '退出批量' : '批量管理' }}
        </el-button>
      </div>
    </div>

    <!-- 批量操作条：只有进入批量管理才出现，导出的勾选来源也从这里来 -->
    <div v-if="batchMode" class="cl-batchbar">
      <span class="cl-batchbar-info">
        <el-checkbox
          :model-value="allChecked"
          :indeterminate="someChecked"
          @change="toggleAll"
        >
          全选当前页
        </el-checkbox>
        已选 <strong>{{ selectedIds.length }}</strong> 项
      </span>
      <span class="cl-batchbar-actions">
        <el-button
          size="small"
          type="warning"
          plain
          icon="download"
          :disabled="!selectedIds.length"
          @click="handleExport"
        >
          批量导出
        </el-button>
        <el-button
          size="small"
          type="danger"
          plain
          icon="delete"
          :disabled="!selectedIds.length"
          @click="handleDelete()"
        >
          批量删除
        </el-button>
        <el-button size="small" plain icon="folder" :disabled="!selectedIds.length" @click="openCategoryDialog">
          设置归类
        </el-button>
        <el-button size="small" plain :disabled="!selectedIds.length" @click="clearSelection">清空选择</el-button>
      </span>
    </div>

    <!-- 卡片网格 -->
    <div v-if="viewMode === 'card'" v-loading="loading" class="cl-grid">
      <div
        v-for="item in filteredList"
        :key="item.id"
        class="cl-card cl-card-clickable"
        :class="{ 'cl-card-active': isSelected(item), 'cl-card-has-check': batchMode }"
        @click="onCardClick(item)"
      >
        <span v-if="batchMode" class="cl-check" @click.stop>
          <el-checkbox
            :model-value="isSelected(item)"
            @change="() => toggleSelect(item)"
          />
        </span>

        <div class="cl-card-top">
          <div class="cl-avatar" :style="{ background: avatarBg(item.name) }">{{ avatarText(item.name) }}</div>
          <div class="cl-card-title">
            <div class="cl-name" :title="item.name">{{ item.name }}</div>
            <div class="cl-tags">
              <span class="cl-tag cl-tag-info" :title="'类型：' + formatBridgeType(item.type)">
                {{ formatBridgeType(item.type) }}
              </span>
              <span class="cl-tag" :class="item.isOnline === 1 ? 'cl-tag-on' : 'cl-tag-off'">
                {{ item.isOnline === 1 ? '已上线' : '未上线' }}
              </span>
              <!-- 平台 · 子产品 · 版本：横向列表按这三个字段分树，卡片视图也得能看见，
                   否则在弹窗里配完归类、切回卡片就像没生效一样 -->
              <span
                v-if="item.platform || item.subProduct || item.version"
                class="cl-tag cl-tag-cat"
                :title="'平台：' + (item.platform || '未归类') + '；子产品：' + (item.subProduct || '未指定') + '；版本：' + (item.version || '未指定')"
              >
                {{ [item.platform, item.subProduct, item.version].filter(Boolean).join(' · ') }}
              </span>
            </div>
          </div>
        </div>

        <p class="cl-desc">{{ item.describe || '（暂无描述）' }}</p>

        <div class="cl-card-foot">
          <span class="cl-meta" :title="item.url || '未配置接口地址'">
            {{ item.url ? '接口：' + item.url : '未配置接口地址' }}
          </span>
          <span v-if="!batchMode" class="cl-actions">
            <el-tooltip content="编辑基本信息（名称 / 类型 / 描述）" placement="top">
              <el-button size="small" text icon="edit-pen" @click.stop="handleUpdate(item)" />
            </el-tooltip>
            <el-tooltip content="配置（按类型进入对应配置页）" placement="top">
              <el-button size="small" text icon="set-up" @click.stop="handleConfig(item)" />
            </el-tooltip>
            <el-tooltip :content="item.isOnline === 1 ? '下线' : '上线'" placement="top">
              <el-button
                size="small"
                text
                :icon="item.isOnline === 1 ? 'circle-close' : 'circle-check'"
                @click.stop="handleOnline(item)"
              />
            </el-tooltip>
            <el-tooltip content="删除" placement="top">
              <el-button size="small" text type="danger" icon="delete" @click.stop="handleDelete(item)" />
            </el-tooltip>
          </span>
        </div>
      </div>

      <el-empty
        v-if="!loading && !filteredList.length"
        class="cl-empty"
        description="暂无连接器，点右上角「新建连接器」或「导入」"
      />
    </div>

    <!-- 横向列表：按 一级平台 → 二级子产品 → 连接器 三级树展开。
         树是前端按 platform / subProduct 两个字段临时拼的，不是后端返回的嵌套结构 ——
         搜索与状态筛选仍复用同一份平铺列表数据，不用为列表视图单独开接口。
         注意：本视图**不分页**（一次取全量），否则同一棵树会被页码切碎。 -->
    <div v-else v-loading="loading" class="cl-list">
      <el-table
        ref="listTableRef"
        :data="treeRows"
        row-key="rowKey"
        :tree-props="{ children: 'children' }"
        :row-class-name="listRowClass"
        :default-expand-all="treeExpanded"
        border
        @selection-change="onListSelectionChange"
      >
        <el-table-column
          v-if="batchMode"
          type="selection"
          width="46"
          :selectable="isSelectableRow"
        />
        <el-table-column label="名称" min-width="320">
          <template #default="{ row }">
            <div v-if="row.nodeType === 'platform'" class="cl-tree-group">
              <span class="cl-tree-dot cl-tree-dot-platform"></span>
              <strong>{{ row.name }}</strong>
              <span class="cl-tree-count">{{ row.children.length }} 个子产品</span>
            </div>
            <div v-else-if="row.nodeType === 'sub'" class="cl-tree-group cl-tree-sub">
              <span class="cl-tree-dot cl-tree-dot-sub"></span>
              <span>{{ row.name }}</span>
              <span class="cl-tree-count">{{ row.children.length }} 个连接器</span>
            </div>
            <div v-else class="cl-tree-bridge">
              <div class="cl-avatar cl-avatar-sm" :style="{ background: avatarBg(row.name) }">
                {{ avatarText(row.name) }}
              </div>
              <div class="cl-tree-bridge-text">
                <div class="cl-name" :title="row.name">{{ row.name }}</div>
                <div class="cl-tree-desc">{{ row.describe || '（暂无描述）' }}</div>
              </div>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="类型" width="110" align="center">
          <template #default="{ row }">
            <span v-if="row.nodeType === 'bridge'" class="cl-tag cl-tag-info">
              {{ formatBridgeType(row.type) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <span
              v-if="row.nodeType === 'bridge'"
              class="cl-tag"
              :class="row.isOnline === 1 ? 'cl-tag-on' : 'cl-tag-off'"
            >
              {{ row.isOnline === 1 ? '已上线' : '未上线' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="接口地址" min-width="200" show-overflow-tooltip>
          <template #default="{ row }">
            <span v-if="row.nodeType === 'bridge'" class="cl-tree-url">
              {{ row.url || '未配置接口地址' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="290" fixed="right" align="center">
          <template #default="{ row }">
            <div v-if="row.nodeType === 'bridge'" class="cl-tree-actions">
              <el-button link type="primary" size="small" @click="handleConfig(row)">配置</el-button>
              <el-button link type="warning" size="small" @click="openVersion(row)">版本</el-button>
              <el-button link type="primary" size="small" @click="handleUpdate(row)">编辑</el-button>
              <el-button link size="small" @click="handleOnline(row)">
                {{ row.isOnline === 1 ? '下线' : '上线' }}
              </el-button>
              <el-button link type="danger" size="small" @click="handleDelete(row)">删除</el-button>
            </div>
          </template>
        </el-table-column>
      </el-table>

      <el-empty
        v-if="!loading && !filteredList.length"
        class="cl-empty"
        description="暂无连接器，点右上角「新建连接器」或「导入」"
      />
    </div>

    <!-- 版本控制弹窗：横向列表里每个连接器行都有「版本」入口 -->
    <bridge-version-dialog
      v-model="versionOpen"
      :bridge-id="versionBridgeId"
      :bridge-name="versionBridgeName"
      @changed="getList"
    />

    <!-- 分页只在卡片视图出现：横向列表是「平台 → 子产品 → 连接器」三级树，
         分页会把同一棵树切成几段，出现「子产品有 8 个连接器，但展开只有 2 个」这种假象。
         横向视图改为一次取全量（见 getList 里的 LIST_PAGE_SIZE）。 -->
    <pagination v-if="viewMode === 'card'" v-model:total="total" v-model:page="queryParams.pageNum"
      v-model:limit="queryParams.pageSize" @pagination="getList" />

    <!-- 添加或修改bridge对话框 -->
    <el-dialog :title="title" v-model="open" width="500px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="80px">
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入名称" />
        </el-form-item>
        <el-form-item label="类型" prop="type">
          <el-select v-model="form.type" placeholder="请选择类型" style="width: 100%">
            <el-option label="SQL" value="SQL" />
            <el-option label="API" value="API" />
            <el-option label="MCP" value="MCP" />
            <!-- 金蝶SDK 不再作为可选类型对外暴露（本质是 API 连接器的一种实现）。
                 但历史数据里仍有 type=KingdeeSDK 的连接器，编辑时要能原样显示，
                 否则下拉会退化成英文代码，而且用户可能顺手把类型改掉、丢掉原配置。 -->
            <el-option
              v-if="isKingdeeSdkType"
              label="金蝶SDK（历史类型）"
              value="KingdeeSDK"
              disabled
            />
            <el-option label="脚本" value="Script" />
            <el-option label="连接流" value="STREAM" />
            <!-- 企业微信：出站动作连接器（应用消息 / 群机器人 / qyapi 透传）。
                 入站回调由后端 /wecom/callback 承担，不在此页面配置。 -->
            <el-option label="企业微信" value="WECOM" />
          </el-select>
        </el-form-item>

        <!-- 平台 / 子产品：横向列表的三级树靠这两个字段分组，允许自由输入
             （子产品会随业务不断新增，做成固定字典反而每次都要改代码） -->
        <el-form-item label="平台">
          <el-select
            v-model="form.platform"
            placeholder="选择或输入一级平台"
            filterable
            allow-create
            default-first-option
            clearable
            style="width: 100%"
            @change="onFormPlatformChange"
          >
            <el-option v-for="p in platformOptions" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
        <el-form-item label="子产品">
          <el-select
            v-model="form.subProduct"
            :placeholder="form.platform ? '选择或输入二级子产品' : '先选平台，或直接输入'"
            filterable
            allow-create
            default-first-option
            clearable
            style="width: 100%"
            @change="onFormSubProductChange"
          >
            <el-option v-for="s in formSubProductOptions" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>

        <!-- 版本：第三级归类。同子产品不同版本的接口/鉴权可能不同，
             所以要能表达「这条连接器只对某个版本有效」 -->
        <el-form-item label="版本">
          <el-select
            v-model="form.version"
            :placeholder="form.subProduct ? '选择或输入三级版本' : '先选子产品，或直接输入'"
            filterable
            allow-create
            default-first-option
            clearable
            style="width: 100%"
          >
            <el-option v-for="v in formVersionOptions" :key="v" :label="v" :value="v" />
          </el-select>
        </el-form-item>

        <el-form-item label="描述" prop="describe">
          <el-input v-model="form.describe" type="textarea" placeholder="请输入描述" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="cancel">{{ $t('btn.cancel') }}</el-button>
        <el-button type="primary" @click="submitForm">{{ $t('btn.submit') }}</el-button>
      </template>
    </el-dialog>
    <!-- 导入配置弹窗 -->
    <el-dialog title="一键配置(导入)" v-model="importDialog" width="760px" append-to-body @close="resetImport">
      <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
        title="导入的 JSON 必须为一个数组，每个元素对应一条连接器配置。推荐使用「导出」功能生成的配置文件。">
        <template #default>
          <strong>SQL 连接器：</strong>需填写 name、type=SQL、connectionId（数据源ID），可选 describe<br />
          <strong>API 连接器：</strong>需填写 name、type=API、apiConfig（完整API配置，由导出接口生成），可选 describe<br />
          <strong>MCP 连接器：</strong>暂不支持一键导入，请在列表「配置」进入 MCP 页面逐个配置<br />
          <strong>连接流连接器：</strong>暂不支持一键导入，请在列表「配置」里选择目标连接流<br />
          示例（简化版）：<code style="word-break: break-all">[{"name":"SQL连接器","type":"SQL"},{"name":"API连接器","type":"API","apiConfig":{...}}]</code>
        </template>
      </el-alert>

      <el-form :model="importForm" label-width="100px" style="margin-bottom: 12px">
        <el-form-item label="默认数据源">
          <div style="display: flex; width: 100%; gap: 8px">
            <el-select v-model="importForm.connectionId" placeholder="选一个默认数据源，可一键应用到全部" style="flex: 1" filterable clearable>
              <el-option v-for="item in sqlConnectionList" :key="item.id" :label="item.name" :value="item.id" />
            </el-select>
            <el-button :disabled="!importForm.connectionId || !importPreview.length" @click="applyConnectionToAll">应用到全部</el-button>
          </div>
        </el-form-item>
      </el-form>

      <el-input v-model="importJsonText" type="textarea" :rows="8" placeholder="在此粘贴 JSON，或将 .json 文件拖拽到下方区域" />

      <div class="import-drop-zone" :class="{ 'is-dragover': dragOver }"
        @dragover.prevent="dragOver = true" @dragleave.prevent="dragOver = false"
        @drop.prevent="onImportDrop">
        将 .json 文件拖拽到此处，或
        <el-button text type="primary" @click="triggerFileSelect">点击选择文件</el-button>
        <input ref="importFileInput" type="file" accept=".json,application/json" style="display:none" @change="onFileChange" />
      </div>

      <el-alert v-if="importError" type="error" :closable="false" show-icon style="margin-top: 12px" :title="importError" />

      <template v-if="importPreview.length">
        <el-alert type="success" :closable="false" show-icon style="margin-top: 12px"
          :title="`校验通过，共 ${importPreview.length} 条连接器可导入`" />
        <el-table :data="importPreview" border size="small" style="margin-top: 12px">
          <el-table-column label="名称" min-width="160">
            <template #default="{ row }">
              <el-input v-model="row.name" placeholder="请输入名称" size="small" />
            </template>
          </el-table-column>
          <el-table-column label="类型" width="80" align="center">
            <template #default="{ row }">{{ formatBridgeType(row.type) }}</template>
          </el-table-column>
          <el-table-column label="描述" min-width="160">
            <template #default="{ row }">
              <el-input v-model="row.describe" placeholder="请输入描述" size="small" />
            </template>
          </el-table-column>
          <el-table-column label="数据源" min-width="180">
            <template #default="{ row }">
              <el-select v-if="row.type === 'SQL'" v-model="row.connectionId" placeholder="请选择数据源" style="width: 100%" filterable size="small">
                <el-option v-for="item in sqlConnectionList" :key="item.id" :label="item.name" :value="item.id" />
              </el-select>
              <span v-else style="color: var(--el-text-color-secondary)">—</span>
            </template>
          </el-table-column>
        </el-table>
      </template>

      <template #footer>
        <el-button text @click="importDialog = false">取消</el-button>
        <el-button type="primary" :disabled="!canImport" :loading="importing" @click="handleImport">
          确认导入 ({{ importPreview.length }})
        </el-button>
      </template>
    </el-dialog>

    <!-- 批量设置归类：存量连接器没有平台/子产品，逐个开编辑弹窗改太慢，这里一次改一批 -->
    <el-dialog title="批量设置归类" v-model="categoryOpen" width="480px" append-to-body>
      <el-form label-width="80px">
        <el-form-item label="平台">
          <el-select
            v-model="categoryForm.platform"
            placeholder="选择或输入一级平台"
            filterable
            allow-create
            default-first-option
            clearable
            style="width: 100%"
            @change="onCategoryPlatformChange"
          >
            <el-option v-for="p in platformOptions" :key="p" :label="p" :value="p" />
          </el-select>
        </el-form-item>
        <el-form-item label="子产品">
          <el-select
            v-model="categoryForm.subProduct"
            :placeholder="categoryForm.platform ? '选择或输入二级子产品' : '先选平台，或直接输入'"
            filterable
            allow-create
            default-first-option
            clearable
            style="width: 100%"
            @change="onCategorySubProductChange"
          >
            <el-option v-for="s in categorySubProductOptions" :key="s" :label="s" :value="s" />
          </el-select>
        </el-form-item>
        <el-form-item label="版本">
          <el-select
            v-model="categoryForm.version"
            :placeholder="categoryForm.subProduct ? '选择或输入三级版本' : '先选子产品，或直接输入'"
            filterable
            allow-create
            default-first-option
            clearable
            style="width: 100%"
          >
            <el-option v-for="v in categoryVersionOptions" :key="v" :label="v" :value="v" />
          </el-select>
        </el-form-item>
      </el-form>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        :title="`将作用于已选的 ${selectedIds.length} 个连接器；某项留空表示清空该字段（清空后归到「未归类 / 未指定子产品 / 未指定版本」）`"
      />
      <template #footer>
        <el-button text @click="categoryOpen = false">取消</el-button>
        <el-button type="primary" :loading="categorySaving" @click="submitCategory">确定</el-button>
      </template>
    </el-dialog>

    <!-- 连接器日志对话框（biz_log 分表查询，来源默认匹配 ConnectBridge 相关服务） -->
    <bridge-log-dialog v-model="logOpen" />
  </div>
</template>

<script setup name="Bridge">
  import { computed, watch } from 'vue'
  import { Search } from '@element-plus/icons-vue'
  import { listBridge, addBridge, updateBridge, delBridge, setOnline, setBridgeCategory } from '@csharp/api/connect/bridge'
  import { listSqlConnection } from '@csharp/api/connect/sqlConnection'
  import { listGlobalProperties } from '@csharp/api/connect/globalProperties'
  import { menuPath } from '@csharp/utils/menuRoute'
  import { avatarBg, avatarText } from '../components/cardHelper'
  import BridgeLogDialog from './logDialog.vue'
  import BridgeVersionDialog from './versionDialog.vue'
  import { PLATFORM_NAMES, subProductsOf } from './platformCatalog'
  import { getPlatformOptions } from '@csharp/api/connect/platform'
  import { getHabits, saveHabits } from '@csharp/utils/userHabits'

  const router = useRouter()
  // 连接器日志弹窗
  const logOpen = ref(false)
  // 类型展示统一为中文（后端存储值仍为英文代码，大小写不敏感）
  function formatBridgeType(type) {
    const map = { sql: 'SQL', api: 'API', mcp: 'MCP', kingdeesdk: '金蝶SDK', script: '脚本', stream: '连接流', wecom: '企业微信' }
    return map[(type || '').toLowerCase()] || type || '-'
  }

  // 遮罩层
  const loading = ref(true)
  // 导入相关
  const importDialog = ref(false)
  const importForm = reactive({ connectionId: null })
  const importJsonText = ref('')
  const dragOver = ref(false)
  const importPreview = ref([])
  const importError = ref('')
  const importing = ref(false)
  const sqlConnectionList = ref([])
  const importFileInput = ref(null)
  // 全局参数 key 列表（导入时校验 {{key}} 引用是否存在）
  const globalPropertiesList = ref([])
  // 总条数
  const total = ref(0)
  // bridge表格数据
  const bridgeList = ref([])
  // 弹出层标题
  const title = ref('')
  // 是否显示弹出层
  const open = ref(false)
  const queryParams = reactive({
    pageNum: 1,
    pageSize: 20,
    // 关键词检索：后端 ConnectBridgQueryInfo.Keyword 同时匹配 名称/类型/描述/接口地址。
    // 类型可传中文（如「金蝶」）—— 后端会把中文标签反查成库里的英文代码。
    Keyword: undefined,
    // 上线状态：1 已上线 / 0 未上线 / undefined 全部（后端分页前过滤，跨页准确）
    IsOnline: undefined
  })

  // 横向视图一次取全量的条数上限。取 9999 而不是真「不分页」：
  // 后端 listBridge 走 ToPageList，仍需要一个 pageSize；给个足够大的值即可，
  // 真到几千个连接器时这里也不会先崩（该改的是后端，不是把这个数字继续加大）。
  const LIST_PAGE_SIZE = 9999

  // ============ 卡片视图：状态筛选 + 批量管理 ============
  // 状态筛选走**后端**（ConnectBridgQueryInfo.IsOnline），分页前先筛，跨页准确。
  const statusFilter = ref('all')
  const statusFilters = [
    { label: '全部', value: 'all' },
    { label: '已上线', value: 'online' },
    { label: '未上线', value: 'offline' }
  ]

  function handleStatusFilter(value) {
    statusFilter.value = value || 'all'
    queryParams.IsOnline = value === 'online' ? 1 : value === 'offline' ? 0 : undefined
    handleQuery()
  }

  // 服务端已按状态筛过，这里只是模板/全选逻辑的数据源别名
  const filteredList = computed(() => bridgeList.value || [])

  // ============ 视图切换：卡片 / 横向列表 ============
  // 默认值来自「右上角头像 → 操作习惯」里的 bridgeViewMode；
  // 页面内切换后写回同一份偏好，下次进来就跟着走。
  const viewMode = ref(getHabits().bridgeViewMode === 'list' ? 'list' : 'card')

  // 横向树（平台 → 子产品 → 连接器）默认展开/收起来自「操作习惯」，
  // 页面打开时读一次即可；default-expand-all 是初始化属性，运行中热切不生效
  const treeExpanded = getHabits().bridgeTreeExpanded === true

  watch(viewMode, (val) => {
    saveHabits({ bridgeViewMode: val })
    // 两种视图取数的分页口径不同（横向取全量），切换后必须重取一次，
    // 否则从卡片（20 条）切到横向，树只会显示这 20 条，看起来像数据丢了。
    getList()
  })

  // ============ 版本控制弹窗 ============
  const versionOpen = ref(false)
  const versionBridgeId = ref(null)
  const versionBridgeName = ref('')

  function openVersion(row) {
    if (!row || !row.id) return
    versionBridgeId.value = row.id
    versionBridgeName.value = row.name || ''
    versionOpen.value = true
  }

  // ============ 批量设置归类 ============
  const categoryOpen = ref(false)
  const categorySaving = ref(false)
  const categoryForm = reactive({ platform: undefined, subProduct: undefined, version: undefined })

  function openCategoryDialog() {
    if (!selectedIds.value.length) {
      proxy.$modal.msgWarning('请先勾选要归类的连接器')
      return
    }
    // 每次打开都清空：批量改归类是"一次性动作"，残留上次的值容易误覆盖
    categoryForm.platform = undefined
    categoryForm.subProduct = undefined
    categoryForm.version = undefined
    categoryOpen.value = true
  }

  function submitCategory() {
    if (!selectedIds.value.length) {
      categoryOpen.value = false
      return
    }
    categorySaving.value = true
    setBridgeCategory({
      ids: [...selectedIds.value],
      // 空串交给后端转 null（后端 setCategory 里做了归一化）
      platform: categoryForm.platform || '',
      subProduct: categoryForm.subProduct || '',
      version: categoryForm.version || ''
    })
      .then(() => {
        proxy.$modal.msgSuccess('归类已更新')
        categoryOpen.value = false
        getList()
      })
      .catch(() => {})
      .finally(() => {
        categorySaving.value = false
      })
  }

  // 平台 / 子产品候选项有三个来源，优先级从高到低：
  //   ① 「企业数据 → 平台配置」里维护的目录（后端接口）：改完立刻生效，不用发版，这是主来源；
  //   ② platformCatalog.js 静态目录：接口没数据（未登录 / 接口异常 / 老库还没建表）时兜底，
  //      保证下拉不会是空的；
  //   ③ 列表里已经出现过的值：历史连接器可能归到目录之外的值，必须让它们仍能显示和保留。
  // allow-create 仍然开着 —— 目录只是"点一下就能选"，不是硬约束。
  const apiCatalog = ref([])

  function loadPlatformCatalog() {
    getPlatformOptions()
      .then((res) => {
        apiCatalog.value = Array.isArray(res.data) ? res.data : []
      })
      .catch(() => {
        // 接口不可用时静默回落到静态目录，不打扰用户
        apiCatalog.value = []
      })
  }

  /** 后端目录是否可用：有数据就以它为准，删掉的项不该被静态目录又补回来 */
  const useApiCatalog = computed(() => (apiCatalog.value || []).length > 0)

  const platformOptions = computed(() => {
    const set = new Set()
    if (useApiCatalog.value) {
      apiCatalog.value.forEach((p) => p.name && set.add(p.name))
    } else {
      PLATFORM_NAMES.forEach((n) => set.add(n))
    }
    ;(bridgeList.value || []).forEach((r) => {
      if (r.platform) set.add(r.platform)
    })
    return [...set]
  })

  /** 某平台下可选的子产品：后端目录（或静态兜底）+ 库里已有的（同平台的） */
  function subProductOptionsOf(platform) {
    const set = new Set()

    if (useApiCatalog.value) {
      const hit = apiCatalog.value.find((p) => p.name === platform)
      if (hit) (hit.subProducts || []).forEach((s) => set.add(s))
    } else {
      subProductsOf(platform).forEach((s) => set.add(s))
    }

    ;(bridgeList.value || []).forEach((r) => {
      if (!r.subProduct) return
      // 选了平台就只列这个平台下已有的；没选平台就全列出来，避免下拉一片「无数据」
      if (platform && (r.platform || '') !== platform) return
      set.add(r.subProduct)
    })
    return [...set]
  }

  const formSubProductOptions = computed(() => subProductOptionsOf(form.value.platform))
  const categorySubProductOptions = computed(() => subProductOptionsOf(categoryForm.platform))

  /**
   * 某子产品下可选的版本。
   *
   * 版本是连接器归类的第三级 —— 同一个 ERP 不同版本的接口路径、鉴权加密逻辑都可能不同，
   * 所以必须能表达「这条连接器只对 V6.5 有效」。
   * 来源优先级与平台/子产品一致：后端目录 > 列表里已有的值。
   * 与二级不同，这里**没有静态兜底**：版本号各家各版差异太大，硬编码一份只会误导。
   */
  function versionOptionsOf(platform, subProduct) {
    const set = new Set()

    if (useApiCatalog.value) {
      const hit = apiCatalog.value.find((p) => p.name === platform)
      const list = hit && hit.subProductVersions ? hit.subProductVersions[subProduct] : null
      if (Array.isArray(list)) list.forEach((v) => set.add(v))
    }

    ;(bridgeList.value || []).forEach((r) => {
      if (!r.version) return
      if (platform && (r.platform || '') !== platform) return
      if (subProduct && (r.subProduct || '') !== subProduct) return
      set.add(r.version)
    })
    return [...set]
  }

  const formVersionOptions = computed(() => versionOptionsOf(form.value.platform, form.value.subProduct))
  const categoryVersionOptions = computed(() =>
    versionOptionsOf(categoryForm.platform, categoryForm.subProduct)
  )

  /** 平台改了之后，原子产品若不属于新平台就清掉，避免出现「金蝶 + 用友U8+」这种组合 */
  function syncSubProduct(platform, currentValue) {
    if (!currentValue) return undefined
    return subProductOptionsOf(platform).includes(currentValue) ? currentValue : undefined
  }

  /** 子产品改了之后，原版本若不属于新子产品就清掉，避免「用友U9 cloud + 金蝶的V7.0」这种组合 */
  function syncVersion(platform, subProduct, currentValue) {
    if (!currentValue) return undefined
    return versionOptionsOf(platform, subProduct).includes(currentValue) ? currentValue : undefined
  }

  function onFormPlatformChange(val) {
    form.value.subProduct = syncSubProduct(val, form.value.subProduct)
    form.value.version = syncVersion(val, form.value.subProduct, form.value.version)
  }

  function onFormSubProductChange(val) {
    form.value.version = syncVersion(form.value.platform, val, form.value.version)
  }

  function onCategorySubProductChange(val) {
    categoryForm.version = syncVersion(categoryForm.platform, val, categoryForm.version)
  }

  function onCategoryPlatformChange(val) {
    categoryForm.subProduct = syncSubProduct(val, categoryForm.subProduct)
    categoryForm.version = syncVersion(val, categoryForm.subProduct, categoryForm.version)
  }

  // ============ 横向列表：平台 → 子产品 → 连接器 三级树 ============
  // 树是前端按 platform / subProduct 临时拼出来的，不是后端返回的嵌套结构 ——
  // 关键词搜索、状态筛选仍然复用同一份平铺列表数据，不用为列表视图单独开接口。
  // 该视图不分页，bridgeList 是全量（见 getList 的 LIST_PAGE_SIZE）。
  const UNCLASSIFIED = '未归类'
  const UNSPECIFIED_SUB = '未指定子产品'

  const treeRows = computed(() => {
    const platforms = new Map()

    ;(filteredList.value || []).forEach((item) => {
      const pName = (item.platform || '').trim() || UNCLASSIFIED
      const sName = (item.subProduct || '').trim() || UNSPECIFIED_SUB

      let p = platforms.get(pName)
      if (!p) {
        p = { rowKey: `p:${pName}`, nodeType: 'platform', name: pName, children: [], subMap: new Map() }
        platforms.set(pName, p)
      }

      let s = p.subMap.get(sName)
      if (!s) {
        s = { rowKey: `p:${pName}/s:${sName}`, nodeType: 'sub', name: sName, children: [] }
        p.subMap.set(sName, s)
        p.children.push(s)
      }

      s.children.push({ ...item, nodeType: 'bridge', rowKey: `b:${item.id}` })
    })

    // 分组顺序跟随列表顺序（后端按最后操作时间倒序），不额外按拼音排：
    // 用户找的是"最近动过的那个"，不是字典序。
    return [...platforms.values()].map((p) => ({
      rowKey: p.rowKey,
      nodeType: p.nodeType,
      name: p.name,
      children: p.children
    }))
  })

  function listRowClass({ row }) {
    return row.nodeType === 'bridge' ? 'cl-list-row-bridge' : 'cl-list-row-group'
  }

  /** 树上的平台 / 子产品行只是分组标题，不能勾选 */
  function isSelectableRow(row) {
    return row.nodeType === 'bridge'
  }

  /** 列表视图的勾选回写到 selectedIds，删除 / 导出 / 打包中心的逻辑不用改 */
  function onListSelectionChange(rows) {
    // 回填勾选状态时表格会连续触发本事件，若照单全收会把 selectedIds 越刷越少
    if (_syncingSelection) return
    selectedIds.value = (rows || [])
      .filter((r) => r.nodeType === 'bridge')
      .map((r) => r.id)
  }

  // 批量条上的「全选当前页」直接改 selectedIds，el-table 不会自己打勾，
  // 所以视图/数据变化后按 id 回填一次，避免"条上说已选 N 项、表格里一个勾都没有"。
  const listTableRef = ref()
  let _syncingSelection = false

  function syncListSelection() {
    if (viewMode.value !== 'list' || !batchMode.value) return
    nextTick(() => {
      const table = listTableRef.value
      if (!table) return
      _syncingSelection = true
      const walk = (rows) => {
        ;(rows || []).forEach((r) => {
          if (r.nodeType === 'bridge') {
            table.toggleRowSelection(r, selectedIds.value.includes(r.id))
          } else if (r.children) {
            walk(r.children)
          }
        })
      }
      walk(treeRows.value)
      // toggleRowSelection 的 selection-change 是同步抛的，但保险起见放到下一个 tick 再解锁
      nextTick(() => {
        _syncingSelection = false
      })
    })
  }

  // 批量管理：表格的勾选列没有了，改由「批量管理」开关 + 卡片右上角勾选框承担。
  // selectedIds 就是原表格的 ids，删除 / 导出逻辑照旧吃它。
  const batchMode = ref(false)
  const selectedIds = ref([])

  // 放在 batchMode 声明之后注册：watch 的依赖数组是**当场求值**的，
  // 提前引用会撞上 TDZ（ReferenceError: Cannot access 'batchMode' before initialization）。
  watch([viewMode, treeRows, batchMode], syncListSelection, { flush: 'post' })

  const allChecked = computed(() =>
    filteredList.value.length > 0 && filteredList.value.every(r => selectedIds.value.includes(r.id))
  )
  const someChecked = computed(() => selectedIds.value.length > 0 && !allChecked.value)

  // 发送到打包中心用：把选中的 id 还原成完整对象（暂存区要展示名称与类型）
  const selectedRows = computed(() =>
    (filteredList.value || [])
      .filter(r => selectedIds.value.includes(r.id))
      .map(r => ({ id: r.id, name: r.name, subType: formatBridgeType(r.type) }))
  )

  function isSelected(item) {
    return !!item && selectedIds.value.includes(item.id)
  }

  function toggleSelect(item) {
    if (!item || item.id == null) return
    const i = selectedIds.value.indexOf(item.id)
    if (i >= 0) selectedIds.value.splice(i, 1)
    else selectedIds.value.push(item.id)
  }

  /** 全选 / 取消全选：只作用于当前页可见（已过状态筛选）的卡片 */
  function toggleAll(checked) {
    selectedIds.value = checked ? filteredList.value.map(r => r.id) : []
  }

  function clearSelection() {
    selectedIds.value = []
  }

  function toggleBatchMode() {
    batchMode.value = !batchMode.value
    if (!batchMode.value) clearSelection()
  }

  /** 卡片点击：批量管理时 = 勾选；普通态 = 直接进配置页（等价于点「配置」按钮） */
  function onCardClick(item) {
    if (batchMode.value) toggleSelect(item)
    else handleConfig(item)
  }
  const state = reactive({
    form: {},
    rules: {
      name: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
      type: [{ required: true, message: '类型不能为空', trigger: 'blur' }]
    }
  })
  const formRef = ref()
  const { form, rules } = toRefs(state)

  // 金蝶SDK 已从「类型」下拉里移除（它本质是 API 连接器的一种实现），
  // 但历史数据里仍有 type=KingdeeSDK 的连接器：编辑时要能显示成中文并锁住，
  // 否则下拉退化成英文代码，用户还可能顺手改类型把原配置丢掉。
  const isKingdeeSdkType = computed(() => String(form.value?.type || '').toLowerCase() === 'kingdeesdk')
  const { proxy } = getCurrentInstance()

  /** 查询bridge列表 */
  function getList() {
    loading.value = true
    // 横向视图不分页：三级树必须拿到全量才能正确统计「N 个子产品 / N 个连接器」，
    // 否则树是按当前页的 20 条拼的，分组数量会随翻页乱跳。
    // 这里只改本次请求的分页参数，不动 queryParams —— 切回卡片时仍是用户原来的页码/每页条数。
    const params = viewMode.value === 'list'
      ? { ...queryParams, pageNum: 1, pageSize: LIST_PAGE_SIZE }
      : queryParams
    listBridge(params).then((response) => {
      bridgeList.value = response.data.result
      total.value = response.data.totalNum
    }).finally(() => {
      // .finally 关 loading：请求失败时列表不再永久卡在遮罩里
      loading.value = false
    })
  }
  // 取消按钮
  function cancel() {
    open.value = false
    reset()
  }
  // 表单重置
  function reset() {
    form.value = {
      id: undefined,
      name: undefined,
      type: undefined,
      platform: undefined,
      subProduct: undefined,
      version: undefined,
      describe: undefined
    }
    proxy.resetForm('formRef')
  }
  /** 搜索按钮操作 */
  function handleQuery() {
    queryParams.pageNum = 1
    getList()
  }
  /** 重置：搜索词和状态筛选一起清掉。
   *  卡片版没有 el-form 了，不能再靠 proxy.resetForm('queryForm')（会找不到表单而失效）。 */
  function resetQuery() {
    queryParams.Keyword = undefined
    queryParams.IsOnline = undefined
    statusFilter.value = 'all'
    handleQuery()
  }
  /** 新增按钮操作 */
  function handleAdd() {
    reset()
    open.value = true
    title.value = '添加Bridge'
  }
  /** 修改按钮操作（卡片版总是带着整行数据进来，不再依赖表格选中项） */
  function handleUpdate(row) {
    if (!row || !row.id) {
      proxy.$modal.msgWarning('请先选择一条数据')
      return
    }
    reset()
    form.value = { ...row }
    open.value = true
    title.value = '修改Bridge'
  }
  /** 配置按钮操作 */
  function handleConfig(row) {
    const bridgeRow = row && row.id ? row : bridgeList.value.find((item) => item.id === selectedIds.value[0])
    if (!bridgeRow) {
      proxy.$modal.msgWarning('请先选择一条数据')
      return
    }
    if (bridgeRow.type === 'SQL') {
      // SQL 类型 → 跳转 SQL 配置页面
      router.push({
        // 按路由末段反查真实路径：配置页菜单挪到任何区块下都能命中
        path: menuPath('sqlConfig'),
        query: {
          id: bridgeRow.id,
          name: bridgeRow.name,
          type: bridgeRow.type || '',
          describe: bridgeRow.describe || ''
        }
      })
    } else if (bridgeRow.type && bridgeRow.type.toLowerCase() === 'mcp') {
      // MCP 类型 → 跳转 MCP（Streamable HTTP）配置页面
      router.push({
        // 按路由末段反查真实路径：配置页菜单挪到任何区块下都能命中
        path: menuPath('mcpConfig'),
        query: {
          id: bridgeRow.id,
          name: bridgeRow.name,
          type: bridgeRow.type || '',
          describe: bridgeRow.describe || ''
        }
      })
    } else if (bridgeRow.type && bridgeRow.type.toLowerCase() === 'kingdeesdk') {
      // 金蝶SDK 类型 → 跳转金蝶SDK配置页面（不查询已有配置，直接展示页面）
      router.push({
        // 按路由末段反查真实路径：金蝶配置页菜单挪到任何区块下都能命中
        path: menuPath('kingdeeSDKConfig'),
        query: {
          id: bridgeRow.id,
          name: bridgeRow.name,
          type: bridgeRow.type || '',
          describe: bridgeRow.describe || ''
        }
      })
    } else if (bridgeRow.type && bridgeRow.type.toLowerCase() === 'script') {
      // 脚本 类型 → 跳转脚本配置页面（入站接口 + Python 脚本两步）
      router.push({
        // 按路由末段反查真实路径：配置页菜单挪到任何区块下都能命中
        path: menuPath('scriptConfig'),
        query: {
          id: bridgeRow.id,
          name: bridgeRow.name,
          type: bridgeRow.type || '',
          describe: bridgeRow.describe || ''
        }
      })
    } else if (bridgeRow.type && bridgeRow.type.toLowerCase() === 'stream') {
      // 连接流 类型 → 跳转连接流连接器配置页面
      router.push({
        // 菜单尚未加载时退回约定的完整路径，避免相对路径跳错
        path: menuPath('bridgeStreamConfig', '/connect/bridgeStreamConfig'),
        query: {
          id: bridgeRow.id,
          name: bridgeRow.name,
          type: bridgeRow.type || '',
          describe: bridgeRow.describe || ''
        }
      })
    } else if (bridgeRow.type && bridgeRow.type.toLowerCase() === 'wecom') {
      // 企业微信：没有独立配置页（参数全在画布节点入参 + 全局参数 wecom_* 里），
      // 不能落到 API 配置页 —— 那会让用户以为要配入站接口，保存后还会覆盖连接器主表字段
      proxy.$modal.msgInfo('企业微信连接器无需单独配置：在连接流画布中添加 WECOM 节点并映射入参即可，凭据在【全局参数】的 wecom_* 中维护')
    } else {
      // API 类型 → 走原来的 config 页面
      router.push({
        // 按路由末段反查真实路径：API 配置页菜单挪到任何区块下都能命中
        path: menuPath('bridgeConfig'),
        query: {
          id: bridgeRow.id,
          name: bridgeRow.name,
          type: bridgeRow.type || '',
          describe: bridgeRow.describe || ''
        }
      })
    }
  }
  /** 上线/下线按钮操作 */
  function handleOnline(row) {
    const newStatus = row.isOnline === 1 ? 0 : 1
    const actionText = newStatus === 1 ? '上线' : '下线'
    proxy
      .$confirm('是否确认将"' + row.name + '"' + actionText + '？')
      .then(function () {
        return setOnline({ id: row.id, isOnline: newStatus })
      })
      .then(() => {
        getList()
        proxy.$modal.msgSuccess(actionText + '成功')
      })
      .catch(() => { })
  }
  /** 提交按钮 */
  function submitForm() {
    proxy.$refs['formRef'].validate((valid) => {
      if (valid) {
        if (form.value.id != undefined) {
          updateBridge(form.value).then((response) => {
            proxy.$modal.msgSuccess('修改成功')
            open.value = false
            getList()
          })
        } else {
          addBridge(form.value).then((response) => {
            proxy.$modal.msgSuccess('新增成功')
            open.value = false
            getList()
          })
        }
      }
    })
  }
  /** 删除按钮操作：带 row = 删这一张卡片；不带 row = 删批量管理里勾选的全部 */
  function handleDelete(row) {
    const hasRow = !!(row && row.id)
    // 单删：row 有 id；多删：从 bridgeList 中按选中 ids 取出完整行
    const selectedBridges = hasRow
      ? [{ id: row.id, type: row.type }]
      : bridgeList.value
          .filter((item) => selectedIds.value.includes(item.id))
          .map((item) => ({ id: item.id, type: item.type }))

    if (selectedBridges.length === 0) {
      proxy.$modal.msgWarning('请先选择要删除的数据')
      return
    }

    // 用名称提示更直观（原来是拼接 id，用户看不懂）
    const names = hasRow
      ? `「${row.name}」`
      : bridgeList.value
          .filter((item) => selectedIds.value.includes(item.id))
          .map((item) => item.name)
          .join('、')
    proxy
      .$confirm('是否确认删除连接器' + names + '？')
      .then(function () {
        return delBridge(selectedBridges)
      })
      .then(() => {
        clearSelection()
        getList()
        proxy.$modal.msgSuccess('删除成功')
      })
      .catch(() => { })
  }
  /** 点击触发隐藏的 file input */
  function triggerFileSelect() {
    importFileInput.value?.click()
  }

  /** 点击选择文件 */
  function onFileChange(e) {
    const file = e.target.files[0]
    if (!file) return
    readFileContent(file)
    e.target.value = ''
  }

  /** 拖拽文件到区域 */
  function onImportDrop(e) {
    dragOver.value = false
    const file = e.dataTransfer.files && e.dataTransfer.files[0]
    if (!file) return
    readFileContent(file)
  }

  /** 读取文件内容 */
  function readFileContent(file) {
    if (!file.name.endsWith('.json')) {
      proxy.$modal.msgWarning('请选择 .json 格式文件')
      return
    }
    const reader = new FileReader()
    reader.readAsText(file)
    reader.onload = (e) => {
      importJsonText.value = e.target.result
      parseImport()
    }
    reader.onerror = () => {
      proxy.$modal.msgError('文件读取失败')
    }
  }

  /**
   * 从对象中按"忽略大小写"的方式取字段值，兼容多种命名形式。
   * 后端 JSON 序列化采用驼峰策略（Newtonsoft CamelCasePropertyNamesContractResolver）：
   *   KingdeeSDKConfig → kingdeeSDKConfig（仅首字母小写，SDK 保持大写）
   * 而历史导出文件/手写 JSON 可能是 PascalCase，前端内部也曾写作 kingdeeConfig，
   * 三者互不相同（kingdeesdkconfig / kingdeeconfig），故统一容错匹配，避免字段名对不上导致配置丢失。
   */
  function pickField(obj, ...names) {
    if (!obj || typeof obj !== 'object') return undefined
    const lowerNames = names.map(n => n.toLowerCase())
    const key = Object.keys(obj).find(k => lowerNames.includes(k.toLowerCase()))
    return key === undefined ? undefined : obj[key]
  }

  /** 解析 JSON 文本并校验，生成预览 */
  function parseImport() {
    importError.value = ''
    importPreview.value = []
    const text = (importJsonText.value || '').trim()
    if (!text) return
    let parsed
    try {
      parsed = JSON.parse(text)
    } catch (err) {
      importError.value = 'JSON 解析失败：' + err.message
      return
    }
    // 检测格式：期望有 items 数组，或数组，或单条连接器配置
    let items = []
    if (Array.isArray(parsed)) {
      items = parsed
    } else if (parsed.items && Array.isArray(parsed.items)) {
      items = parsed.items
    } else {
      // 单条记录：兼容 PascalCase 和 camelCase
      const hasName = parsed.name || parsed.Name
      const hasType = parsed.type || parsed.Type
      if (hasName && hasType) {
        items = [parsed]
      } else {
        importError.value = 'JSON 格式不正确，请使用"导出"功能生成的配置文件'
        return
      }
    }
    if (!items.length) {
      importError.value = '文件内容无效或为空'
      return
    }
    // 统一字段名（后端导出为 PascalCase，前端使用 camelCase）
    const normalized = items.map((it) => {
      const name = it.name || it.Name
      const type = it.type || it.Type
      const describe = it.describe || it.Describe || ''
      const sqlType = it.sqlType || it.SqlType || ''
      const sqlText = it.sqlText || it.SqlText || ''
      const inputParams = it.inputParams || it.InputParams || ''
      const outputParams = it.outputParams || it.OutputParams || ''
      const apiConfig = it.apiConfig || it.ApiConfig || null
      // 后端驼峰序列化实际输出的是 kingdeeSDKConfig（SDK 保持大写），必须一并兼容
      const kingdeeConfig = pickField(it, 'kingdeeSDKConfig', 'KingdeeSDKConfig', 'kingdeeConfig') || null
      // 只保留前端需要的字段，删除主键 id
      const result = { name, type, describe }
      if (type === 'SQL') {
        result.connectionId = it.connectionId || importForm.connectionId || null
        result.sqlType = sqlType
        result.sqlText = sqlText
        result.inputParams = inputParams
        result.outputParams = outputParams
      }
      if (type === 'API') {
        result.apiConfig = apiConfig
      }
      if ((type || '').toLowerCase() === 'kingdeesdk') {
        result.kingdeeConfig = kingdeeConfig
      }
      return result
    })
    // 校验必填字段
    const invalid = normalized.find(i => !i.name || !i.type)
    if (invalid) {
      importError.value = 'JSON 中存在缺少 name 或 type 字段的配置项，请检查格式'
      return
    }
    // 校验 API 类型配置的 {{}} 映射引用（入站全局参数 {{key}} / 出站入参引用 {{position.path}}）
    const globalKeySet = new Set(globalPropertiesList.value.map(g => g.key))
    const refErrors = []
    normalized.forEach((cfg, idx) => {
      if (cfg.type === 'API' && cfg.apiConfig) {
        const errs = validateImportApiConfigRefs(cfg.apiConfig, idx + 1, globalKeySet)
        refErrors.push(...errs)
      }
    })
    if (refErrors.length > 0) {
      importError.value = `存在未配置的映射引用，无法导入：\n` + refErrors.slice(0, 20).join('\n')
      return
    }
    importPreview.value = normalized
  }

  /**
   * 校验导入的 API 配置中 {{}} 映射引用是否完整（与后端 ValidateMappingRefs 对齐）。
   * - {{key}} / {{path.x}} 等位置前缀外 → 视为全局参数，需命中 globalKeySet
   * - {{header.x}} / {{body.x}} / {{path.x}} / {{query.x}} → 视为入参引用，需命中入参全路径集合
   * 返回缺失引用描述数组；兼容 PascalCase / camelCase 字段名。
   */
  function validateImportApiConfigRefs(apiConfig, index, globalKeySet) {
    const missing = []
    const pick = (obj, pas, cam) => (obj?.[pas] != null ? obj[pas] : obj?.[cam]) || []
    const name = apiConfig.name || apiConfig.Name || ''

    // 1. 构建入参全路径集合（与后端 BuildEnterNameToIdPathMap 对齐）
    const enterPaths = new Set()
    const enterHeaders = pick(apiConfig.EnterHeadersAndGoHeaders, 'EnterHeaders', 'enterHeaders')
    for (const h of enterHeaders) {
      if (h.ParamKey) enterPaths.add('header.' + h.ParamKey)
    }
    const enterBodys = pick(apiConfig.EnterBodysAndGoBodys, 'EnterBodys', 'enterBodys')
    const idToNode = {}
    for (const b of enterBodys) if (b.Id > 0) idToNode[b.Id] = b
    for (const b of enterBodys) {
      const isLeaf = !b.Kind || b.Kind === 'leaf'
      if (!isLeaf || !b.ParamKey || b.Id <= 0) continue
      const path = buildImportBodyPath(b, idToNode)
      if (path) enterPaths.add('body.' + path)
    }

    // 2. 扫描表达式（未转义的 {{...}}）
    const refRe = /(?<!\\)\{\{(\w+)((?:\.[^}\s]+|\[\d+\])*)\}\}/g
    const scan = (val, where) => {
      if (val == null) return
      const str = typeof val === 'string' ? val : JSON.stringify(val)
      let m
      refRe.lastIndex = 0
      while ((m = refRe.exec(str)) !== null) {
        const full = m[1] + (m[2] || '')
        const pos = m[1].toLowerCase()
        if (pos === 'header' || pos === 'body' || pos === 'query' || pos === 'path') {
          if (!enterPaths.has(full)) {
            missing.push(`第${index}条「${name}」${where}引用了不存在的入参：${full}`)
          }
        } else if (!globalKeySet.has(full)) {
          missing.push(`第${index}条「${name}」${where}引用了不存在的全局参数：${full}`)
        }
      }
    }

    // 3. 入站默认值（全局参数引用）
    for (const h of enterHeaders) scan(h.DefaultValue, '入站Header默认值')
    for (const b of enterBodys) scan(b.DefaultValue, '入站Body默认值(' + (b.ParamKey || '') + ')')

    // 4. 出站参数（入参引用）
    const goPaths = pick(apiConfig.GoPaths, 'GoPaths', 'goPaths')
    for (const g of goPaths) scan(g.Transform, '出站Path')
    const goQuerys = pick(apiConfig.GoQuerys, 'GoQuerys', 'goQuerys')
    for (const g of goQuerys) scan(g.Transform, '出站Query')
    const goHeaders = pick(apiConfig.EnterHeadersAndGoHeaders, 'GoHeaders', 'goHeaders')
    for (const g of goHeaders) scan(g.Transform, '出站Header')
    const goBodys = pick(apiConfig.EnterBodysAndGoBodys, 'GoBodys', 'goBodys')
    for (const g of goBodys) scan(g.Transform, '出站Body(' + (g.ParamKey || '') + ')')

    return missing
  }

  /** 按 ParentId 链从叶子反向拼接 Body 全路径（与后端 BuildBodyPathParam 对齐） */
  function buildImportBodyPath(leaf, idToNode) {
    const chain = []
    const visited = new Set()
    let cur = leaf
    while (cur && cur.Id > 0 && !visited.has(cur.Id)) {
      visited.add(cur.Id)
      chain.push(cur)
      if (cur.ParentId <= 0) break
      cur = idToNode[cur.ParentId]
    }
    chain.reverse()
    let sb = ''
    for (let i = 0; i < chain.length; i++) {
      const node = chain[i]
      if (!node.ParamKey) continue
      if (sb.length === 0) {
        sb += (i > 0 && chain[i - 1].Kind === 'array') ? '[' + node.ParamKey + ']' : node.ParamKey
      } else {
        const parent = chain[i - 1]
        sb += parent.Kind === 'array' ? '[' + node.ParamKey + ']' : '.' + node.ParamKey
      }
    }
    return sb
  }

  /** 关闭弹窗重置导入状态 */
  function resetImport() {
    importJsonText.value = ''
    importPreview.value = []
    importError.value = ''
    dragOver.value = false
    importing.value = false
  }

  /** 把默认数据源应用到所有 SQL 连接器 */
  function applyConnectionToAll() {
    if (!importForm.connectionId) {
      proxy.$modal.msgWarning('请先选择默认数据源')
      return
    }
    importPreview.value.forEach(item => {
      if (item.type === 'SQL') item.connectionId = importForm.connectionId
    })
  }

  // 是否可导入：有预览数据、无错误、且每条 SQL 连接器都已选择数据源（API 类型不需要数据源）
  const canImport = computed(() => {
    if (importError.value || !importPreview.value.length) return false
    const hasSqlItems = importPreview.value.some(i => i.type === 'SQL')
    const hasApiItems = importPreview.value.some(i => i.type === 'API')
    // 如果都是 SQL 类型，检查数据源
    if (hasSqlItems && !hasApiItems) {
      const unset = importPreview.value.filter(i => i.type === 'SQL' && !i.connectionId)
      if (unset.length) return false
    }
    const noName = importPreview.value.filter(i => !i.name || !i.name.trim())
    if (noName.length) return false
    return true
  })

  // 粘贴文本变化时实时校验预览（与数据库连接导入一致）
  watch(importJsonText, () => { parseImport() })

  /** 打开导入弹窗（懒加载数据源列表与全局参数） */
  function openImportDialog() {
    importDialog.value = true
    getSqlConnectionList()
    listGlobalProperties({ pageNum: 1, pageSize: 1000 })
      .then(res => { globalPropertiesList.value = res.data?.result || res.data?.rows || res.data || [] })
      .catch(() => { globalPropertiesList.value = [] })
  }

  /** 获取数据源列表 */
  function getSqlConnectionList() {
    listSqlConnection({ pageNum: 1, pageSize: 9999 }).then(res => {
      sqlConnectionList.value = res.data.result || []
    }).catch(() => {
      // 失败兜底：置空列表并让拦截器的统一提示生效，避免 unhandledrejection
      sqlConnectionList.value = []
    })
  }
  //导出逻辑
  async function handleExport() {
  if (selectedIds.value.length === 0) { proxy.$modal.msgWarning('请先勾选要导出的连接器'); return }

  // 1. 从列表中获取选中的连接器详细信息
  const selectedBridges = bridgeList.value.filter(item => selectedIds.value.includes(item.id));

  // 2. 按类型（SQL/API/KingdeeSDK）进行分组
  const sqlIds = selectedBridges.filter(b => b.type === 'SQL').map(b => b.id);
  const apiIds = selectedBridges.filter(b => b.type === 'API').map(b => b.id);
  const kingdeeIds = selectedBridges.filter(b => (b.type || '').toLowerCase() === 'kingdeesdk').map(b => b.id);

  try {
    let allItems = [];

    // 3. 分别调用对应的后端接口
    if (sqlIds.length > 0) {
      // 动态导入 SQL API
      const { exportSqlConfig } = await import('@csharp/api/connect/sqlConfig');
      const res = await exportSqlConfig({ bridgeIds: sqlIds });
      if (res && res.data) allItems = allItems.concat(res.data);
    }
    // API 类型的导出
    if (apiIds.length > 0) {
      const { exportApiConfig } = await import('@csharp/api/connect/bridgeApiConfig');
      const res = await exportApiConfig(apiIds);
      if (res && res.data) allItems = allItems.concat(res.data);
    }
    // 金蝶SDK 类型的导出
    if (kingdeeIds.length > 0) {
      const { exportKingdeeConfig } = await import('@csharp/api/connect/bridgeKingdeeSDKConfig');
      const res = await exportKingdeeConfig(kingdeeIds);
      if (res && res.data) allItems = allItems.concat(res.data);
    }

    if (allItems.length === 0) {
       proxy.$modal.msgWarning('未能获取到任何配置数据');
       return;
    }

    // 4. 合并结果并下载为一个 JSON 文件
    const payload = {
      version: "1.0",
      exportTime: new Date().toISOString(),
      items: allItems // items 里的每项自带 type 字段
    };

    const blob = new Blob([JSON.stringify(payload, null, 2)], { type: 'application/json' });
    const url = window.URL.createObjectURL(blob);
    const a = document.createElement('a');
    a.href = url;
    a.download = `bridge_config_export_${Date.now()}.json`;
    a.click();
    window.URL.revokeObjectURL(url);

    proxy.$modal.msgSuccess(`导出成功，共 ${allItems.length} 个配置`);
    } catch (e) {
    console.error(e);
    proxy.$modal.msgError('导出过程发生错误');
    }
  }

  //导入逻辑
  async function handleImport() {
    if (!canImport.value) {
      if (importError.value) proxy.$modal.msgError(importError.value)
      else if (!importPreview.value.length) proxy.$modal.msgError('没有可导入的连接器数据')
      else {
        const noName = importPreview.value.filter(i => !i.name || !i.name.trim())
        if (noName.length) proxy.$modal.msgWarning(`还有 ${noName.length} 条连接器名称为空`)
        else {
          const unset = importPreview.value.filter(i => i.type === 'SQL' && !i.connectionId)
          if (unset.length) proxy.$modal.msgWarning(`还有 ${unset.length} 条 SQL 连接器未选择数据源`)
          else proxy.$modal.msgWarning('请先完善配置信息')
        }
      }
      return
    }
  // 检查 SQL 类型是否都已选择数据源
  const unsetSql = importPreview.value.filter(i => i.type === 'SQL' && !i.connectionId)
  if (unsetSql.length) {
    proxy.$modal.msgWarning(`还有 ${unsetSql.length} 条 SQL 连接器未选择数据源`)
    return
  }
  importing.value = true
  try {
    const items = importPreview.value

    // 1. 按类型分别处理 SQL、API 和 KingdeeSDK
    const sqlItems = items.filter(i => i.type === 'SQL')
    const apiItems = items.filter(i => i.type === 'API')
    const kingdeeItems = items.filter(i => (i.type || '').toLowerCase() === 'kingdeesdk')

    let totalSuccess = 0
    let apiSuccessCount = 0
    let kingdeeSuccessCount = 0

// 2. 按数据源分组 SQL 连接器
    const groups = {}
    sqlItems.forEach(item => {
      const cid = item.connectionId
      if (!groups[cid]) groups[cid] = []
      groups[cid].push(item)
    })

    const { importSqlConfig } = await import('@csharp/api/connect/sqlConfig')
    for (const cid in groups) {
      // 转换为后端期望的 PascalCase 字段名
      const backendItems = groups[cid].map(it => ({
        Name: it.name,
        Type: it.type,
        Describe: it.describe,
        SqlType: it.sqlType || '',
        SqlText: it.sqlText || '',
        InputParams: it.inputParams || '',
        OutputParams: it.outputParams || ''
      }))
      const res = await importSqlConfig({ connectionId: Number(cid), items: backendItems })
      totalSuccess += res.data.successCount || 0
    }

// 3. 处理 API 类型导入（对接后端批量导入接口）
    if (apiItems.length > 0) {
      const { importApiConfig } = await import('@csharp/api/connect/bridgeApiConfig')
      // 转换为后端 DTO 期望的 PascalCase 字段名：Name, Type, Describe, ApiConfig
      // ApiConfig 为 null 时后端只导入连接器信息，不添加 API 配置
      const validApiItems = apiItems.map(i => ({
        Name: i.name || i.Name,
        Type: i.type || i.Type,
        Describe: i.describe || i.Describe || '',
        ApiConfig: i.apiConfig || i.ApiConfig || null
      }))
      if (validApiItems.length > 0) {
        const res = await importApiConfig(validApiItems)
        // 后端返回格式如 "成功导入 N 条连接器配置"，简单匹配数字
        const match = (res.data || '').match(/\d+/)
        apiSuccessCount = match ? Number(match[0]) : validApiItems.length
      }
    }

// 4. 处理金蝶SDK 类型导入（对接后端批量导入接口）
    if (kingdeeItems.length > 0) {
      const { importKingdeeConfig } = await import('@csharp/api/connect/bridgeKingdeeSDKConfig')
      const validKingdeeItems = kingdeeItems.map(i => ({
        Name: i.name || i.Name,
        Type: i.type || i.Type || 'KingdeeSDK',
        Describe: i.describe || i.Describe || '',
        KingdeeSDKConfig: pickField(i, 'kingdeeSDKConfig', 'KingdeeSDKConfig', 'kingdeeConfig') || null
      }))
      if (validKingdeeItems.length > 0) {
        const res = await importKingdeeConfig(validKingdeeItems)
        const match = (res.data || '').match(/\d+/)
        kingdeeSuccessCount = match ? Number(match[0]) : validKingdeeItems.length
      }
    }

    const totalAll = totalSuccess + apiSuccessCount + kingdeeSuccessCount
    if (totalAll === 0) {
      proxy.$modal.msgError('未检测到有效的连接器配置')
      importing.value = false
      return
    }

    const parts = []
    if (totalSuccess > 0) parts.push(`SQL ${totalSuccess} 个`)
    if (apiSuccessCount > 0) parts.push(`API ${apiSuccessCount} 个`)
    if (kingdeeSuccessCount > 0) parts.push(`金蝶SDK ${kingdeeSuccessCount} 个`)
    proxy.$modal.msgSuccess(`导入完成：成功 ${parts.join('，')}`)
    importDialog.value = false
    resetImport()
    getList() // 刷新列表
  } catch (e) {
    proxy.$modal.msgError('导入失败：' + e.message)
  } finally {
    importing.value = false
  }
}
  getList()
  // 平台/子产品下拉候选来自「企业数据 → 平台配置」，页面加载时取一次
  loadPlatformCatalog()
</script>

<style lang="scss" scoped>
/* 卡片列表通用样式（头部 / 筛选行 / 批量条 / 网格 / 卡片）
   ⚠️ 必须 @use，不能 @import；样式块也必须带 lang="scss" */
@use '../components/cardList' as *;

.import-drop-zone {
  margin-top: 12px;
  border: 1px dashed var(--el-border-color);
  border-radius: 6px;
  padding: 18px;
  text-align: center;
  background: #fafafa;
  transition: all 0.2s;
  cursor: pointer;
}
.import-drop-zone.is-dragover {
  border-color: var(--el-color-primary);
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
}

/* 视图切换 / 横向列表的通用样式已抽到 components/cardList.scss，
   与连接流页共用一份；本页只保留自己特有的样式。 */

/* 平台 · 子产品标签：与类型（蓝）、状态（绿/红）区分开，用中性色 */
.cl-tag-cat {
  color: var(--el-text-color-regular);
  background: var(--el-fill-color);
  max-width: 180px;
}

/* 横向列表样式见 components/cardList.scss（由上面 @use 引入） */


</style>



