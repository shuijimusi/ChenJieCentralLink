<template>
  <div class="stream-config-container">
    <!-- 顶部信息栏 -->
    <div class="config-header">
      <div class="header-top">
        <el-page-header @back="handleBack" :content="pageTitle">
          <template #icon>
            <el-icon><Share /></el-icon>
          </template>
        </el-page-header>
        <!-- AI 助手：普通按钮，靠外层 space-between 固定在信息栏本行最右端（弹窗由右上角 × 关闭） -->
        <el-button
          style="flex-shrink: 0"
          type="info"
          plain
          icon="magic-stick"
          @click="aiVisible = true"
        >
          AI 助手
        </el-button>
      </div>
      <div class="stream-meta">
        <span class="meta-item">
          <el-tag type="primary" effect="plain" size="small">名称</el-tag>
          {{ streamInfo.name }}
        </span>
        <span class="meta-item" v-if="streamInfo.type">
          <el-tag type="success" effect="plain" size="small">类型</el-tag>
          {{ streamInfo.type }}
        </span>
        <span class="meta-item" v-if="streamInfo.describe">
          <el-tag type="info" effect="plain" size="small">描述</el-tag>
          {{ streamInfo.describe }}
        </span>
      </div>
    </div>

    <div class="config-body">
      <!-- 左侧节点面板 -->
      <div class="node-palette">
        <div class="palette-section">
          <h4 class="palette-title">
            <el-icon><Connection /></el-icon>
            Bridge 节点
          </h4>
          <el-button type="primary" plain icon="plus" style="width: 100%" @click="openBridgeDialog">
            添加 Bridge 节点
          </el-button>
        </div>
        <div class="palette-section">
          <h4 class="palette-title">
            <el-icon><Document /></el-icon>
            GlobalProperties 节点
          </h4>
          <el-button type="success" plain icon="plus" style="width: 100%" @click="openGpDialog">
            添加 GlobalProperties 节点
          </el-button>
        </div>
        <div class="palette-section">
          <h4 class="palette-title">
            <el-icon><Connection /></el-icon>
            条件分支节点
          </h4>
          <el-button type="warning" plain icon="plus" style="width: 100%" @click="openBranchDialog">
            添加条件分支节点
          </el-button>
        </div>
        <div class="palette-section">
          <h4 class="palette-title">
            <el-icon><Refresh /></el-icon>
            循环节点
          </h4>
          <el-button type="danger" plain icon="plus" style="width: 100%" @click="openWhileDialog">
            添加循环节点
          </el-button>
        </div>
        <div class="palette-section">
          <h4 class="palette-title">
            <el-icon><Cpu /></el-icon>
            JS 脚本节点
          </h4>
          <el-button type="info" plain icon="plus" style="width: 100%" @click="openScriptDialog">
            添加 JS 脚本节点
          </el-button>
        </div>
        <div class="palette-section">
          <h4 class="palette-title">
            <el-icon><VideoPlay /></el-icon>
            开始节点
          </h4>
          <el-button type="success" plain icon="plus" style="width: 100%" @click="openStartDialog">
            添加开始节点
          </el-button>
        </div>
        <div class="palette-section">
          <h4 class="palette-title">
            <el-icon><CircleClose /></el-icon>
            结束节点
          </h4>
          <el-button type="danger" plain icon="plus" style="width: 100%" @click="openEndDialog">
            添加结束节点
          </el-button>
        </div>
        <div class="palette-section">
          <h4 class="palette-title">操作提示</h4>
          <ul class="tips-list">
            <li>拖拽节点可调整位置</li>
            <li>从节点<strong>右侧绿色圆点</strong>拖拽到另一节点<strong>左侧蓝色圆点</strong>可创建连线</li>
            <li>循环节点：循环体从「循环」口（绿）接出，最后连回循环入口形成回边</li>
            <li>选中节点或连线按 Delete 键删除</li>
            <li>滚轮缩放画布，空白处拖拽平移</li>
          </ul>
        </div>
      </div>

      <!-- 右侧流程图画布 (AntV X6) -->
      <div class="flow-canvas-wrapper">
        <div ref="graphContainer" class="flow-canvas"></div>
        <!-- 自定义缩放手柄（X6 3.x 核心包不含 Transform 插件） -->
        <div v-if="resizeBox.visible" class="node-resizer"
          :style="{ left: resizeBox.left + 'px', top: resizeBox.top + 'px', width: resizeBox.width + 'px', height: resizeBox.height + 'px' }">
          <span v-for="dir in resizeDirs" :key="dir" :class="['resize-handle', dir]"
            @mousedown.prevent.stop="startResize($event, dir)"></span>
        </div>
      </div>
    </div>

    <!-- 底部操作栏 -->
    <div class="config-footer">
      <el-button type="primary" :icon="Check" @click="handleSave" :loading="saving">保存流程图</el-button>
      <el-button :icon="RefreshRight" @click="handleClear">清空画布</el-button>
    </div>

    <!-- 选择 Bridge 节点对话框 -->
    <el-dialog title="选择 Bridge 节点" v-model="bridgeDialogVisible" width="700px" append-to-body>
      <el-table ref="bridgeTableRef" :data="bridgeList" @selection-change="onBridgeSelectionChange" max-height="400">
        <el-table-column type="selection" width="55" />
        <el-table-column label="名称" prop="name" />
        <el-table-column label="类型" prop="type" />
        <el-table-column label="描述" prop="describe" :show-overflow-tooltip="true" />
        <el-table-column label="状态" prop="isOnline" width="80">
          <template #default="scope">
            <el-tag :type="scope.row.isOnline === 1 ? 'success' : 'info'" size="small">
              {{ scope.row.isOnline === 1 ? '上线' : '下线' }}
            </el-tag>
          </template>
        </el-table-column>
      </el-table>
      <template #footer>
        <el-button text @click="bridgeDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmAddBridgeNodes">添加到画布</el-button>
      </template>
    </el-dialog>

    <!-- 选择 GlobalProperties 节点对话框 -->
    <el-dialog title="选择 GlobalProperties 节点" v-model="gpDialogVisible" width="700px" append-to-body>
      <el-table ref="gpTableRef" :data="gpList" @selection-change="onGpSelectionChange" max-height="400">
        <el-table-column type="selection" width="55" />
        <el-table-column label="名称" prop="name" />
        <el-table-column label="Key" prop="key" />
        <el-table-column label="Value" prop="value" :show-overflow-tooltip="true" />
      </el-table>
      <template #footer>
        <el-button text @click="gpDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmAddGpNodes">添加到画布</el-button>
      </template>
    </el-dialog>

    <el-dialog :title="editingNode ? '编辑条件分支节点' : '添加条件分支节点'" v-model="branchDialogVisible" width="500px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="节点名称">
          <el-input v-model="branchForm.label" placeholder="例如：金额大于100" />
        </el-form-item>
        <el-form-item label="条件表达式">
          <el-input v-model="branchForm.expression" placeholder="例如：{{查询用户.amount}} > 100" />
          <div v-pre style="font-size:12px;color:#909399;line-height:1.6;margin-top:4px">
            引用须用 {{节点Label.字段}} 命名空间路径，如 {{查询用户.score}}、{{全局参数.token}}、{{流程开始.userId}}；支持逻辑与/或及比较运算。求值失败或引用缺失将中断流程。
          </div>
        </el-form-item>
        <el-form-item label="分支输出项">
          <div style="width:100%">
            <div v-for="(b, i) in branchForm.branches" :key="i" style="display:flex;gap:8px;width:100%;margin-bottom:8px">
              <el-input v-model="branchForm.branches[i]" placeholder="分支名，如 true（留空=else）" />
              <el-button text type="danger" icon="Delete" :disabled="branchForm.branches.length <= 1" @click="branchForm.branches.splice(i, 1)" />
            </div>
            <el-button text type="primary" icon="Plus" :disabled="branchForm.branches.length >= 2" @click="branchForm.branches.push('')">添加分支</el-button>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="branchDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmAddBranchNode">确定</el-button>
      </template>
    </el-dialog>

    <!-- 添加/编辑循环（while）节点对话框 -->
    <el-dialog :title="editingWhileNode ? '编辑循环节点' : '添加循环节点'" v-model="whileDialogVisible" width="500px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="节点名称">
          <el-input v-model="whileForm.label" placeholder="例如：批量删除循环" />
        </el-form-item>
        <el-form-item label="循环条件">
          <el-input v-model="whileForm.expression" placeholder="例如：{{查询待删列表.__sql_total}} > 0" />
          <div v-pre style="font-size:12px;color:#909399;line-height:1.6;margin-top:4px">
            条件为 true 执行循环体，为 false 走"退出"口；引用须用 {{节点Label.字段}} 命名空间路径，支持逻辑与/或及比较运算。可用 {{__loop.count}} 获取当前轮次（从 1 开始）。求值失败或引用缺失将中断流程。
          </div>
        </el-form-item>
        <el-form-item label="最大循环">
          <el-input-number v-model="whileForm.maxLoops" :min="1" :max="10000" :step="10" step-strictly />
          <span style="font-size:12px;color:#909399;margin-left:8px">超过该次数后流程中断报错，防止死循环</span>
        </el-form-item>
      </el-form>
      <el-alert type="info" :closable="false" show-icon
                title="用法：循环体节点从「循环」口（绿色）接出，最后一条边连回循环节点的入口（蓝色）形成回边；每轮循环体内节点重新执行。" />
      <template #footer>
        <el-button text @click="whileDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmWhileDialog">确定</el-button>
      </template>
    </el-dialog>

    <!-- 添加/编辑开始节点对话框 -->
    <el-dialog :title="editingStartNode ? '编辑开始节点' : '添加开始节点'" v-model="startDialogVisible" width="560px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="节点名称">
          <el-input v-model="startForm.label" placeholder="例如：流程开始" />
        </el-form-item>
        <el-form-item label="入参定义">
          <div style="width:100%">
            <div v-for="(p, i) in startForm.inputs" :key="i" style="display:flex;gap:8px;width:100%;margin-bottom:8px">
              <el-input v-model="p.name" placeholder="参数名，如 userId" style="width:200px" />
              <el-input v-model="p.description" placeholder="说明（选填）" />
              <el-button text type="danger" icon="Delete" @click="startForm.inputs.splice(i, 1)" />
            </div>
            <el-button text type="primary" icon="Plus" @click="startForm.inputs.push({ name: '', description: '' })">添加入参</el-button>
            <div style="font-size:12px;color:#909399;line-height:1.6;margin-top:4px">
              执行时按此定义填入参数值，后续连接器入参可手动映射为 &#123;&#123;节点名称.参数名&#125;&#125;（如 &#123;&#123;流程开始.userId&#125;&#125;）。
            </div>
          </div>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="startDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmAddStartNode">确定</el-button>
      </template>
    </el-dialog>

    <!-- 添加/编辑结束节点对话框 -->
    <el-dialog :title="editingEndNode ? '编辑结束节点' : '添加结束节点'" v-model="endDialogVisible" width="460px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="节点名称">
          <el-input v-model="endForm.label" placeholder="例如：流程结束" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="endDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmAddEndNode">确定</el-button>
      </template>
    </el-dialog>

    <!-- 编辑 Bridge 节点对话框（含入参映射） -->
    <el-dialog title="编辑 Bridge 节点" v-model="bridgeEditVisible" width="720px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="节点名称">
          <el-input v-model="bridgeEditForm.label" placeholder="画布上显示的名称" />
        </el-form-item>
        <el-form-item label="连接器">
          <span>{{ bridgeEditForm.meta.name }}
            <el-tag size="small" :type="String(bridgeEditForm.meta.type).toUpperCase() === 'SQL' ? 'warning' : 'primary'" style="margin-left:8px">{{ bridgeEditForm.meta.type }}</el-tag>
          </span>
        </el-form-item>
        <el-form-item v-if="bridgeEditForm.meta.describe" label="描述">
          <span>{{ bridgeEditForm.meta.describe }}</span>
        </el-form-item>
      </el-form>
      <el-divider content-position="left">入参映射</el-divider>
      <el-alert type="info" :closable="false" show-icon style="margin-bottom:10px"
                title="留空 = 自动按直接上游连接器出参同名取值（前面无连接器时需手动映射）；映射 = 选上游节点 → 字段，生成 {{节点Label.字段}} 引用；常量 = 固定值，也可手输 {{节点Label.字段}} 表达式（如取开始节点入参）。" />
      <el-table :data="bridgeEditForm.rows" max-height="320" size="small" border>
        <el-table-column label="入参名" prop="paramKey" width="150" />
        <el-table-column label="类型" prop="dataType" width="80" />
        <el-table-column label="必填" width="60">
          <template #default="scope">
            <el-tag v-if="scope.row.isRequired === 1" type="danger" size="small">是</el-tag>
            <el-tag v-else type="info" size="small">否</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="说明" prop="description" :show-overflow-tooltip="true" min-width="120" />
        <el-table-column label="映射来源" min-width="300">
          <template #default="scope">
            <div style="display:flex;gap:6px;align-items:center;flex-wrap:wrap">
              <el-select :model-value="sourceSelectMode(scope.row)" @update:model-value="v => onSourceMode(scope.row, v)"
                         size="small" style="width:104px" placeholder="来源">
                <el-option label="留空" value="same" />
                <el-option label="手动映射" value="up" :disabled="!upstreamGroups.length" />
                <el-option label="常量" value="const" />
              </el-select>
              <el-cascader v-if="sourceSelectMode(scope.row) === 'up'" :model-value="currentUpstreamValue(scope.row)"
                           @update:model-value="v => onUpstreamPick(scope.row, v)" :options="upstreamTree"
                           :props="{ emitPath: false, checkStrictly: true, expandTrigger: 'hover' }"
                           size="small" style="width:186px" placeholder="选择映射字段（可逐级展开）"
                           filterable clearable />
              <el-input v-else-if="sourceSelectMode(scope.row) === 'const'" v-model="scope.row.source"
                        size="small" style="width:186px" placeholder="常量或 {{字段}} 表达式" />
            </div>
          </template>
        </el-table-column>
      </el-table>
      <div v-if="bridgeEditForm.rows.length === 0" style="color:#909399;font-size:13px;padding:8px 0">
        该连接器未配置入站参数，无需映射。
      </div>
      <template #footer>
        <el-button text @click="bridgeEditVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmEditBridgeNode">保存</el-button>
      </template>
    </el-dialog>

    <!-- 编辑 GlobalProperties 节点对话框 -->
    <el-dialog title="编辑 GlobalProperties 节点" v-model="gpEditVisible" width="460px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="节点名称">
          <el-input v-model="gpEditForm.label" placeholder="画布上显示的名称" />
        </el-form-item>
        <el-form-item label="Key">
          <el-input v-model="gpEditForm.key" placeholder="注入变量池的字段名" />
        </el-form-item>
        <el-form-item label="Value">
          <el-input v-model="gpEditForm.value" placeholder="常量或 {{字段}} 表达式" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button text @click="gpEditVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmEditGpNode">确定</el-button>
      </template>
    </el-dialog>

    <!-- 添加/编辑 JS 脚本节点 -->
    <el-dialog :title="scriptEditingNode ? '编辑 JS 脚本节点' : '添加 JS 脚本节点'" v-model="scriptDialogVisible" width="880px" append-to-body>
      <el-form label-width="90px">
        <el-form-item label="节点名称">
          <el-input v-model="scriptForm.label" placeholder="例如：整理结果" />
        </el-form-item>
      </el-form>

      <el-divider content-position="left">入参映射</el-divider>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        style="margin-bottom: 10px"
        title="入参名会作为脚本里的 params.xxx；值支持上游节点字段引用或常量。不配也可以，脚本可通过 globals 读取全部变量。" />
      <el-table :data="scriptForm.inputRows" size="small" border max-height="220">
        <el-table-column label="入参名" width="180">
          <template #default="scope">
            <el-input v-model="scope.row.key" size="small" placeholder="如 rows" />
          </template>
        </el-table-column>
        <el-table-column label="值 / 表达式">
          <template #default="scope">
            <el-input v-model="scope.row.source" size="small" :placeholder="'如 {{查询用户.rows}} 或常量'" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="60" align="center">
          <template #default="scope">
            <el-button text type="danger" icon="Delete" @click="scriptForm.inputRows.splice(scope.$index, 1)" />
          </template>
        </el-table-column>
      </el-table>
      <el-button text type="primary" icon="Plus" style="margin-top: 8px" @click="scriptForm.inputRows.push({ key: '', source: '' })">添加入参</el-button>

      <el-divider content-position="left">JS 脚本</el-divider>
      <CodeScriptEditor
        v-model="scriptForm.script"
        title="JS 脚本"
        badge="节点执行时运行"
        description="params 为上方入参映射结果，globals 为当前连接流变量池；必须 return 一个对象，作为本节点出参。"
        :template="SCRIPT_TEMPLATE"
        :variables="SCRIPT_VARIABLES"
        :helpers="SCRIPT_HELPERS"
        :show-enabled="false"
      />
      <template #footer>
        <el-button text @click="scriptDialogVisible = false">取消</el-button>
        <el-button type="primary" @click="confirmScriptNode">确定</el-button>
      </template>
    </el-dialog>

    <!-- AI 助手弹窗（默认收起，由信息栏右上角按钮打开、弹窗内 × 关闭）。
         scope="stream" = 后端只放开连接流相关工具（生成并落库画布 / 建连接器 / 试跑），
         刻意不含任何 delete 类工具。不传 scope 会拿到全部工具（含删连接器、删数据源）。 -->
    <ConnectAiDock
      v-model:visible="aiVisible"
      title="连接流 AI 助手"
      :context-prompt="aiContextPrompt"
      scope="stream"
      persist-key="stream-config-ai"
      :suggestions="aiSuggestions"
      @turn-done="onAiTurnDone"
    />
  </div>
</template>

<script setup name="StreamConfig">
import { ref, reactive, computed, onMounted, onBeforeUnmount, onActivated, getCurrentInstance, nextTick } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { Graph, Shape } from '@antv/x6'
import { Connection, Document, Share, Check, RefreshRight, Refresh, VideoPlay, CircleClose, Cpu } from '@element-plus/icons-vue'
import { listBridge } from '@csharp/api/connect/bridge'
import { listGlobalProperties } from '@csharp/api/connect/globalProperties'
import { getBridgeApiConfig } from '@csharp/api/connect/bridgeApiConfig'
import { getBridgeKingdeeSDKConfig } from '@csharp/api/connect/bridgeKingdeeSDKConfig'
import { listSqlConfig } from '@csharp/api/connect/sqlConfig'
import { saveStreamChart, getStreamChart } from '@csharp/api/connect/stream'
import ConnectAiDock from '../components/AiDock.vue'
import CodeScriptEditor from '../bridge/components/CodeScriptEditor.vue'
import { menuPath } from '@csharp/utils/menuRoute'

// ============ 页面基础数据 ============
const { proxy } = getCurrentInstance()
const router = useRouter()
const route = useRoute()

const streamInfo = reactive({
  id: route.query.id || '',
  name: route.query.name || '未知',
  type: route.query.type || '',
  protocol: route.query.protocol || '',
  describe: route.query.describe || ''
})

const pageTitle = computed(() => `${streamInfo.name} - 流程图配置`)
const saving = ref(false)

// ============ AI 助手（生成/修改画布）============
// 与连接器配置页的「边聊边填」不同：连接流这条链路里 AI 是**直接把画布写进库**的
// （connect_stream_build 编译 + 落库），前端只需在每轮对话结束后把画布重新拉一遍。
// 这样少一层草稿映射，也不会出现「AI 说的和画布上的不一致」。
const aiVisible = ref(false)

// 场景上下文：并入**每条**用户消息（不设 contextPromptFirstOnly），
// 因为用户可能中途切换话题问别的，AI 每轮都得知道当前在配哪条流。
const aiContextPrompt = computed(() =>
  `当前正在配置的连接流：id=${streamInfo.id}，名称=${streamInfo.name}` +
  (streamInfo.describe ? `，描述=${streamInfo.describe}` : '') +
  `。要生成或修改流程图时，请调用 connect_stream_build（streamId 传 ${streamInfo.id}，save 传 true）` +
  '把流程描述编译成画布；不要手写 X6 画布 JSON。'
)

const aiSuggestions = [
  '帮我看看这条连接流的画布有没有问题',
  '把这条流改成：先查数据库，有数据就发钉钉通知，没有就结束',
  '这条流里用到的连接器都上线了吗'
]

/** 一轮对话结束：AI 可能刚把画布落库，重新加载一次让用户立刻看到 */
function onAiTurnDone() {
  if (streamInfo.id) loadChart()
}

// ============ AntV X6 节点形状与端口 ============
// 关键点：HTML 节点的连接端口用 absolute 定位推到节点外侧约 10px，
// 避免被 foreignObject 盖住（上次 X6 "连不了线" 的根因），r=7 + magnet 保证可抓取。
const NODE_PORTS = {
  groups: {
    in: {
      position: { name: 'absolute', args: { x: -10, y: 55 } },
      attrs: {
        circle: {
          r: 7,
          magnet: true,
          stroke: '#409eff',
          strokeWidth: 2,
          fill: '#fff',
          'pointer-events': 'all'
        }
      }
    },
    out: {
      position: { name: 'absolute', args: { x: 250, y: 55 } },
      attrs: {
        circle: {
          r: 7,
          magnet: true,
          stroke: '#67c23a',
          strokeWidth: 2,
          fill: '#fff',
          'pointer-events': 'all'
        }
      }
    }
  },
  items: [
    { id: 'in', group: 'in' },
    { id: 'out', group: 'out' }
  ]
}

// 条件分支节点：1 入 + 2 出（true 绿 / false 红），固定两分支
const BRANCH_NODE_PORTS = {
  groups: {
    in: {
      position: { name: 'absolute', args: { x: -10, y: 68 } },
      attrs: { circle: { r: 7, magnet: true, stroke: '#409eff', strokeWidth: 2, fill: '#fff', 'pointer-events': 'all' } }
    },
    out: {
      position: { name: 'absolute', args: { x: 250, y: 68 } },
      attrs: { circle: { r: 7, magnet: true, stroke: '#67c23a', strokeWidth: 2, fill: '#fff', 'pointer-events': 'all' } }
    }
  },
  items: [{ id: 'in', group: 'in' }]   // 出口端口在添加节点后按分支数动态 addPort
}

// 循环（while）节点：1 入 + 2 出（循环=绿 / 退出=红，固定端口）
const WHILE_NODE_PORTS = {
  groups: {
    in: {
      position: { name: 'absolute', args: { x: -10, y: 55 } },
      attrs: { circle: { r: 7, magnet: true, stroke: '#409eff', strokeWidth: 2, fill: '#fff', 'pointer-events': 'all' } }
    },
    out: {
      position: { name: 'absolute', args: { x: 250, y: 55 } },
      attrs: { circle: { r: 7, magnet: true, stroke: '#67c23a', strokeWidth: 2, fill: '#fff', 'pointer-events': 'all' } }
    }
  },
  items: [
    { id: 'in', group: 'in' },
    { id: 'out_loop', group: 'out', args: { x: 250, y: 35 },
      attrs: { circle: { r: 7, magnet: true, stroke: '#67c23a', strokeWidth: 2, fill: '#fff', 'pointer-events': 'all' } } },
    { id: 'out_exit', group: 'out', args: { x: 250, y: 75 },
      attrs: { circle: { r: 7, magnet: true, stroke: '#f56c6c', strokeWidth: 2, fill: '#fff', 'pointer-events': 'all' } } }
  ]
}

// 开始节点：仅 1 个出口端口（绿色），作为连接流起点（无入端口）
const START_NODE_PORTS = {
  groups: {
    out: {
      position: { name: 'absolute', args: { x: 250, y: 55 } },
      attrs: {
        circle: {
          r: 7,
          magnet: true,
          stroke: '#67c23a',
          strokeWidth: 2,
          fill: '#fff',
          'pointer-events': 'all'
        }
      }
    }
  },
  items: [{ id: 'out', group: 'out' }]
}

// 结束节点：仅 1 个入口端口（蓝色），作为连接流终点（无出端口）
const END_NODE_PORTS = {
  groups: {
    in: {
      position: { name: 'absolute', args: { x: -10, y: 55 } },
      attrs: {
        circle: {
          r: 7,
          magnet: true,
          stroke: '#409eff',
          strokeWidth: 2,
          fill: '#fff',
          'pointer-events': 'all'
        }
      }
    }
  },
  items: [{ id: 'in', group: 'in' }]
}

// 分支出口端口配色（按序号循环），便于多分支区分
const BRANCH_PORT_COLORS = ['#67c23a', '#f56c6c', '#e6a23c', '#409eff', '#909399', '#a855f7']
function branchColor(i) { return BRANCH_PORT_COLORS[i % BRANCH_PORT_COLORS.length] }

// 新节点放置位置：紧贴现有画布的右侧（流程图旁边），避免累加 count 导致越放越远
function getNextNodePos(index = 0) {
  const nodes = graph ? graph.getNodes() : []
  if (nodes.length === 0) {
    return { x: 120, y: 60 + index * 130 }
  }
  let minY = Infinity
  let maxX = -Infinity
  nodes.forEach((n) => {
    const b = n.getBBox()
    minY = Math.min(minY, b.y)
    maxX = Math.max(maxX, b.x + b.width)
  })
  return { x: maxX + 60, y: Math.round(minY) + index * 130 }
}

function escapeHtml(str) {
  return String(str == null ? '' : str)
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;')
}

// 用纯 HTML 字符串渲染卡片（X6 的 foreignObject 内不便直接放 Vue 组件）
function buildNodeEl(cell, isGp) {
  const d = cell.getData() || {}
  const el = document.createElement('div')
  el.className = 'flow-node ' + (isGp ? 'gp-node' : 'bridge-node')
  el.innerHTML = `
    <div class="node-header ${isGp ? 'gp-header' : ''}">
      <div class="node-icon">${isGp ? 'KV' : '&#8644;'}</div>
      <span class="node-title" title="${escapeHtml(d.label)}">${escapeHtml(d.label || '未命名')}</span>
    </div>
    <div class="node-body">
      ${
    isGp
      ? `<div class="node-row"><span class="node-label">Key:</span><span class="node-value" title="${escapeHtml(d.key)}">${escapeHtml(d.key || '-')}</span></div>
             <div class="node-row"><span class="node-label">Value:</span><span class="node-value" title="${escapeHtml(d.value)}">${escapeHtml(d.value || '-')}</span></div>`
      : `<div class="node-row"><span class="node-label">类型:</span><span class="node-value" title="${escapeHtml(d.type)}">${escapeHtml(d.type || '-')}</span></div>
             <div class="node-row"><span class="node-label">描述:</span><span class="node-value" title="${escapeHtml(d.describe)}">${escapeHtml(d.describe || '-')}</span></div>`
  }
    </div>`
  return el
}

// 条件分支节点卡片
function buildBranchNodeEl(cell) {
  const d = cell.getData() || {}
  const el = document.createElement('div')
  el.className = 'flow-node branch-node'
  const branches = Array.isArray(d.branches) ? d.branches : []
  const branchHtml = branches.length
    ? branches.map((b, i) => {
      const isElse = !b || !b.trim()
      return `<div class="node-row branch-row"><span class="branch-dot" style="background:${isElse ? '#909399' : branchColor(i)}"></span><span class="node-value" style="color:${isElse ? '#909399' : 'inherit'}">${escapeHtml(isElse ? 'else' : b)}</span></div>`
    }).join('')
    : '<div class="node-row node-muted">（无分支）</div>'
  const exprText = (d.expression && d.expression.trim()) ? d.expression : 'else'
  const exprColor = (d.expression && d.expression.trim()) ? 'inherit' : '#909399'
  el.innerHTML = `
    <div class="node-header branch-header">
      <div class="node-icon">&#10095;&#10095;</div>
      <span class="node-title" title="${escapeHtml(d.label)}">${escapeHtml(d.label || '条件分支')}</span>
    </div>
    <div class="node-body">
      <div class="node-row"><span class="node-label">条件:</span><span class="node-value" style="color:${exprColor}" title="${escapeHtml(d.expression || '')}">${escapeHtml(exprText)}</span></div>
      ${branchHtml}
    </div>`
  return el
}

// 循环（while）节点卡片：显示条件表达式与最大循环次数
function buildWhileNodeEl(cell) {
  const d = cell.getData() || {}
  const el = document.createElement('div')
  el.className = 'flow-node while-node'
  const exprText = (d.expression && d.expression.trim()) ? d.expression : '未配置条件'
  const exprColor = (d.expression && d.expression.trim()) ? 'inherit' : '#909399'
  el.innerHTML = `
    <div class="node-header while-header">
      <div class="node-icon">&#8635;</div>
      <span class="node-title" title="${escapeHtml(d.label)}">${escapeHtml(d.label || '循环节点')}</span>
    </div>
    <div class="node-body">
      <div class="node-row"><span class="node-label">条件:</span><span class="node-value" style="color:${exprColor}" title="${escapeHtml(d.expression || '')}">${escapeHtml(exprText)}</span></div>
      <div class="node-row"><span class="node-label">上限:</span><span class="node-value">${escapeHtml(String(d.maxLoops || 100))} 轮</span></div>
    </div>`
  return el
}

// 开始节点卡片（仅出口，作为起点）：显示名称与入参定义
function buildStartNodeEl(cell) {
  const d = cell.getData() || {}
  const el = document.createElement('div')
  el.className = 'flow-node start-node'
  // 兼容历史字符串数组与对象数组（{name, description}）两种形态
  const inputs = Array.isArray(d.inputs)
    ? d.inputs.map(x => (typeof x === 'string' ? { name: x, description: '' } : x)).filter(p => p && p.name && String(p.name).trim())
    : []
  const inputHtml = inputs.length
    ? inputs.map(p => `<div class="node-row"><span class="node-label">入参:</span><span class="node-value" title="${escapeHtml(p.description || p.name)}">${escapeHtml(p.name)}</span></div>`).join('')
    : ''
  el.innerHTML = `
    <div class="node-header start-header">
      <div class="node-icon">&#9654;</div>
      <span class="node-title" title="${escapeHtml(d.label)}">${escapeHtml(d.label || '开始')}</span>
    </div>
    <div class="node-body">
      <div class="node-row node-muted">流程起点${inputs.length ? ' · ' + inputs.length + ' 个入参' : ''}</div>
      ${inputHtml}
    </div>`
  return el
}

// 结束节点卡片（仅入口，作为终点）：显示名称
function buildEndNodeEl(cell) {
  const d = cell.getData() || {}
  const el = document.createElement('div')
  el.className = 'flow-node end-node'
  el.innerHTML = `
    <div class="node-header end-header">
      <div class="node-icon">&#9632;</div>
      <span class="node-title" title="${escapeHtml(d.label)}">${escapeHtml(d.label || '结束')}</span>
    </div>
    <div class="node-body">
      <div class="node-row node-muted">流程终点</div>
    </div>`
  return el
}

// JS 脚本节点卡片：显示代码行数与入参数量
function buildScriptNodeEl(cell) {
  const d = cell.getData() || {}
  const inputCount = Object.keys(d.inputMapping || {}).length
  const lineCount = String(d.code || '').split('\n').filter(x => x.trim()).length
  const el = document.createElement('div')
  el.className = 'flow-node script-node'
  el.innerHTML = `
    <div class="node-header script-header">
      <div class="node-icon">JS</div>
      <span class="node-title" title="${escapeHtml(d.label)}">${escapeHtml(d.label || 'JS脚本')}</span>
    </div>
    <div class="node-body">
      <div class="node-row"><span class="node-label">脚本:</span><span class="node-value">${lineCount ? lineCount + ' 行' : '未配置'}</span></div>
      <div class="node-row"><span class="node-label">入参:</span><span class="node-value">${inputCount} 个</span></div>
    </div>`
  return el
}

// 注册自定义 HTML 节点（v3 顶层不导出 HTML，需用 Shape.HTML.register）
try {
  Shape.HTML.register({
    shape: 'bridge-node',
    width: 240,
    height: 110,
    html: (cell) => buildNodeEl(cell, false),
    ports: NODE_PORTS
  })
  Shape.HTML.register({
    shape: 'gp-node',
    width: 240,
    height: 110,
    html: (cell) => buildNodeEl(cell, true),
    ports: NODE_PORTS
  })
  Shape.HTML.register({
    shape: 'script-node',
    width: 240,
    height: 110,
    html: (cell) => buildScriptNodeEl(cell),
    ports: NODE_PORTS
  })
  Shape.HTML.register({
    shape: 'branch-node',
    width: 240,
    height: 110,
    html: (cell) => buildBranchNodeEl(cell),
    ports: BRANCH_NODE_PORTS
  })
  Shape.HTML.register({
    shape: 'while-node',
    width: 240,
    height: 110,
    html: (cell) => buildWhileNodeEl(cell),
    ports: WHILE_NODE_PORTS
  })
  Shape.HTML.register({
    shape: 'start-node',
    width: 240,
    height: 110,
    html: (cell) => buildStartNodeEl(cell),
    ports: START_NODE_PORTS
  })
  Shape.HTML.register({
    shape: 'end-node',
    width: 240,
    height: 110,
    html: (cell) => buildEndNodeEl(cell),
    ports: END_NODE_PORTS
  })
} catch (e) {
  // 节点形状已注册（如 HMR 重载，Graph.registerNode 第三个参数为 true 会覆盖），忽略
}

// 节点尺寸变化后重算端口位置：普通节点上下居中，分支/循环出口按高度分布
function syncNodePorts(node) {
  if (!node || typeof node.getPorts !== 'function') return
  const size = typeof node.getSize === 'function' ? node.getSize() : node.size()
  if (!size) return
  const w = Number(size.width) || 0
  const h = Number(size.height) || 0
  if (!w || !h) return

  const ports = node.getPorts() || []
  const outPorts = ports.filter(p => p.group === 'out')
  const positions = {}
  ports.forEach((p) => {
    let x = p.group === 'in' ? -10 : w + 10
    let y = h / 2
    if (p.group === 'out') {
      if (String(p.id).startsWith('out-')) {
        const idx = outPorts.findIndex(o => o.id === p.id)
        y = Math.round(h * (idx + 1) / (outPorts.length + 1))
      } else if (p.id === 'out_loop') {
        y = Math.round(h * 0.32)
      } else if (p.id === 'out_exit') {
        y = Math.round(h * 0.68)
      }
    }
    positions[p.id] = { x, y }
  })

  if (typeof node.portProp === 'function') {
    Object.entries(positions).forEach(([id, args]) => node.portProp(id, 'args', args))
  } else {
    const items = (node.prop('ports/items') || []).map(it => positions[it.id] ? { ...it, args: positions[it.id] } : it)
    node.prop('ports/items', items)
  }
}

// ============ X6 Graph ============
const graphContainer = ref(null)
let graph = null
let selectedCell = null

// 自定义缩放手柄：X6 3.x 核心包不带 Transform 插件，这里用画布上的绝对定位手柄实现
const resizeDirs = ['nw', 'n', 'ne', 'e', 'se', 's', 'sw', 'w']
const resizeBox = reactive({ visible: false, left: 0, top: 0, width: 0, height: 0 })
let resizeDrag = null

function updateResizeBox(node) {
  if (!graph || !node || !graphContainer.value) {
    resizeBox.visible = false
    return
  }
  const client = graph.localToClient(node.getBBox())
  const host = graphContainer.value.getBoundingClientRect()
  resizeBox.visible = true
  resizeBox.left = client.x - host.left
  resizeBox.top = client.y - host.top
  resizeBox.width = client.width
  resizeBox.height = client.height
}

function hideResizeBox() {
  resizeBox.visible = false
}

function startResize(e, dir) {
  if (!graph || !selectedCell) return
  const start = graph.clientToLocal(e.clientX, e.clientY)
  const bbox = selectedCell.getBBox()
  resizeDrag = { node: selectedCell, dir, start, bbox }
  document.body.style.userSelect = 'none'
  window.addEventListener('mousemove', onResizeMove)
  window.addEventListener('mouseup', onResizeEnd)
}

function onResizeMove(e) {
  if (!resizeDrag || !graph) return
  const cur = graph.clientToLocal(e.clientX, e.clientY)
  const dx = cur.x - resizeDrag.start.x
  const dy = cur.y - resizeDrag.start.y
  const b = resizeDrag.bbox
  const dir = resizeDrag.dir
  let x = b.x
  let y = b.y
  let w = b.width
  let h = b.height

  if (dir.includes('e')) w = b.width + dx
  if (dir.includes('w')) {
    w = b.width - dx
    x = b.x + dx
  }
  if (dir.includes('s')) h = b.height + dy
  if (dir.includes('n')) {
    h = b.height - dy
    y = b.y + dy
  }

  const minW = 180
  const minH = 90
  const maxW = 800
  const maxH = 600
  if (w < minW) {
    if (dir.includes('w')) x = b.x + b.width - minW
    w = minW
  }
  if (h < minH) {
    if (dir.includes('n')) y = b.y + b.height - minH
    h = minH
  }
  if (w > maxW) {
    if (dir.includes('w')) x = b.x + b.width - maxW
    w = maxW
  }
  if (h > maxH) {
    if (dir.includes('n')) y = b.y + b.height - maxH
    h = maxH
  }

  resizeDrag.node.resize(w, h)
  resizeDrag.node.position(x, y)
  syncNodePorts(resizeDrag.node)
  updateResizeBox(resizeDrag.node)
}

function onResizeEnd() {
  resizeDrag = null
  document.body.style.userSelect = ''
  window.removeEventListener('mousemove', onResizeMove)
  window.removeEventListener('mouseup', onResizeEnd)
}

// 连线落在节点主体时，自动改接到目标节点的入端口，避免“怎么都对不准”
function snapEdgeTargetToPort(edge) {
  if (!graph || !edge) return
  const target = edge.getTarget()
  if (!target || target.port) return
  const cellId = typeof target.cell === 'string' ? target.cell : target.cell?.id
  if (!cellId) return
  const node = graph.getCellById(cellId)
  if (!node || typeof node.getPorts !== 'function') return
  const inPort = (node.getPorts() || []).find(p => p.group === 'in')
  if (!inPort) return
  edge.setTarget({ cell: node, port: inPort.id })
}

onMounted(() => {
  graph = new Graph({
    container: graphContainer.value,
    autoResize: true,
    grid: { visible: true, type: 'dot', args: { color: '#e0e0e0', thickness: 1 } },
    mousewheel: { enabled: true, minScale: 0.2, maxScale: 4 },
    panning: true, // 使用默认配置：左键拖拽空白处平移
    magnetThreshold: 24, // 靠近端口 24px 内按下即可开始连线，不必精确点到圆心
    interacting: { nodeMovable: true, edgeMovable: true, magnetConnectable: true },
    connecting: {
      allowNode: true,
      allowBlank: false,
      allowLoop: false,
      allowMulti: false,
      snap: { radius: 45 }, // 拖到目标节点附近自动吸附到端口
      highlight: true,
      router: 'manhattan',
      connector: { name: 'rounded', args: { radius: 8 } },
      createEdge() {
        return graph.createEdge({
          attrs: {
            line: {
              stroke: '#b1b1b7',
              strokeWidth: 2,
              targetMarker: { name: 'block', width: 10, height: 8 }
            }
          }
        })
      },
      // 只允许从 out 端口起拖
      validateMagnet({ cell, magnet }) {
        const portId = magnet.getAttribute('port')
        const port = portId && cell.getPort(portId)
        // 允许从任意非入端口（out / out-xxx 等）发起连线
        return !!(port && port.group !== 'in')
      },
      // 只允许 出端口 -> 入端口，且不能连自己；目标可以落在节点身上，后续自动吸附到最近入端口
      validateConnection({ sourceCell, targetCell, sourceMagnet, targetMagnet }) {
        if (!sourceMagnet || !targetCell) return false
        if (sourceCell === targetCell) return false
        const sGroup = sourceCell.getPort(sourceMagnet.getAttribute('port'))?.group
        if (sGroup === 'in') return false
        if (targetMagnet) {
          const tGroup = targetCell.getPort(targetMagnet.getAttribute('port'))?.group
          return tGroup === 'in'
        }
        // 落在节点主体：只要目标节点有入端口就接受，edge:connected 会吸附到端口
        return (targetCell.getPorts() || []).some(p => p.group === 'in')
      }
    }
  })

  graph.on('node:click', ({ node }) => {
    selectedCell = node
    updateResizeBox(node)
  })
  // 手动拖边框缩放后，端口按新宽高重新分布，连线仍接在边缘
  graph.on('node:resize', ({ node }) => {
    syncNodePorts(node)
    if (selectedCell === node) updateResizeBox(node)
  })
  graph.on('node:resized', ({ node }) => {
    syncNodePorts(node)
    if (selectedCell === node) updateResizeBox(node)
  })
  graph.on('node:change:size', ({ node }) => {
    syncNodePorts(node)
    if (selectedCell === node) updateResizeBox(node)
  })
  graph.on('node:moving', ({ node }) => {
    if (selectedCell === node) updateResizeBox(node)
  })
  graph.on('node:moved', ({ node }) => {
    if (selectedCell === node) updateResizeBox(node)
  })
  graph.on('node:change:position', ({ node }) => {
    if (selectedCell === node) updateResizeBox(node)
  })
  graph.on('node:removed', ({ node }) => {
    if (selectedCell === node) {
      selectedCell = null
      hideResizeBox()
    }
  })
  graph.on('scale', () => { if (selectedCell) updateResizeBox(selectedCell) })
  graph.on('translate', () => { if (selectedCell) updateResizeBox(selectedCell) })
  graph.on('resize', () => { if (selectedCell) updateResizeBox(selectedCell) })
  graph.on('edge:connected', ({ edge }) => snapEdgeTargetToPort(edge))
  graph.on('edge:added', ({ edge }) => snapEdgeTargetToPort(edge))
  graph.on('edge:change:target', ({ edge }) => snapEdgeTargetToPort(edge))
  graph.on('node:dblclick', ({ node }) => {
    const shape = node.shape
    if (shape === 'bridge-node') editBridgeNode(node)
    else if (shape === 'script-node') editScriptNode(node)
    else if (shape === 'branch-node') editBranchNode(node)
    else if (shape === 'while-node') editWhileNode(node)
    else if (shape === 'gp-node') editGpNode(node)
    else if (shape === 'start-node') editStartNode(node)
    else if (shape === 'end-node') editEndNode(node)
  })
  graph.on('edge:click', ({ edge }) => {
    selectedCell = edge
    hideResizeBox()
  })
  graph.on('blank:click', () => {
    selectedCell = null
    hideResizeBox()
  })

  window.addEventListener('keydown', onKeydown)

  fetchBridgeList()
  fetchGpList()
  loadChart()
})

onBeforeUnmount(() => {
  window.removeEventListener('keydown', onKeydown)
  if (graph) {
    graph.dispose()
    graph = null
  }
})

onActivated(() => {
  // keep-alive 缓存后切回，重新启用交互能力并校正容器尺寸
  if (graph) {
    graph.enablePanning()
    graph.enableMouseWheel()
    graph.resize()
  }
})

function onKeydown(e) {
  if (e.key !== 'Delete' && e.key !== 'Backspace') return
  const tag = e.target && e.target.tagName
  if (tag === 'INPUT' || tag === 'TEXTAREA') return
  if (selectedCell) {
    e.preventDefault()
    graph.removeCell(selectedCell)
    selectedCell = null
  }
}

// ============ Bridge 列表 ============
const bridgeList = ref([])
const bridgeDialogVisible = ref(false)
const selectedBridges = ref([])
const bridgeTableRef = ref(null)

function fetchBridgeList() {
  listBridge({ pageNum: 1, pageSize: 999 }).then((response) => {
    bridgeList.value = response.data.result || []
  })
}

function openBridgeDialog() {
  bridgeDialogVisible.value = true
  nextTick(() => {
    selectedBridges.value = []
    bridgeTableRef.value?.clearSelection()
  })
}

function onBridgeSelectionChange(selection) {
  selectedBridges.value = selection
}

function confirmAddBridgeNodes() {
  if (selectedBridges.value.length === 0) {
    proxy.$modal.msgWarning('请至少选择一条 Bridge 数据')
    return
  }
  selectedBridges.value.forEach((bridge, index) => {
    const pos = getNextNodePos(index)
    graph.addNode({
      shape: 'bridge-node',
      x: pos.x,
      y: pos.y,
      width: 240,
      height: 110,
      data: { label: bridge.name, type: bridge.type, describe: bridge.describe, sourceId: bridge.id }
    })
  })
  bridgeDialogVisible.value = false
  proxy.$modal.msgSuccess(`已添加 ${selectedBridges.value.length} 个 Bridge 节点`)
}

// ============ Bridge 节点编辑（双击画布节点，含入参映射） ============
const bridgeEditVisible = ref(false)
const bridgeEditForm = ref({ label: '', meta: { name: '', type: '', describe: '' }, rows: [] })
let editingBridgeNode = null

// 读取连接器入参定义：API → enterHeaders + enterBodys；SQL → inputParams JSON
async function editBridgeNode(node) {
  const d = node.getData() || {}
  const sourceId = d.sourceId || 0
  const type = String(d.type || '').toUpperCase()
  editingBridgeNode = node
  bridgeEditForm.value = {
    label: d.label || '',
    meta: { name: d.label || '', type: d.type || '', describe: d.describe || '' },
    rows: []
  }

  let rows = []
  try {
    if (type === 'SQL') {
      // 与 fetchBridgeOutputKeys 同样对齐：按 BridgeId 查 list，而非 query(id)（连主表 id ≠ 副表 Id）
      const resp = await listSqlConfig({ bridgeId: sourceId, pageNum: 1, pageSize: 1 })
      const dto = (resp.data?.result || [])[0] || {}
      let list = []
      try { list = JSON.parse(dto.inputParams || '[]') || [] } catch (e) { list = [] }
      rows = list.map(p => ({
        paramKey: p.name || '',
        dataType: p.type || '',
        isRequired: 1, // SQL 连接器入参全部视为必填，与后端 GetRequiredParams 逻辑对齐
        description: p.description || '',
        source: ''
      }))
    } else if (type === 'KINGDEESDK') {
      // 金蝶SDK连接器：入参 = 入站 Header + 入站 Body（叶子节点），与后端 GetRequiredParams 口径一致
      const resp = await getBridgeKingdeeSDKConfig(sourceId)
      const dto = resp.data || {}
      const dataJson = dto.dataJson || {}
      const enterHeaders = dataJson.enterHeader || []
      const enterBodys = (dataJson.enterBody || []).filter(p => p.kind !== 'object' && p.kind !== 'array')
      rows = [...enterHeaders, ...enterBodys].map(p => ({
        paramKey: p.paramKey || '',
        dataType: p.dataType || '',
        isRequired: p.isRequired || 0,
        description: p.description || '',
        source: ''
      }))
    } else if (type === 'WECOM') {
      // 企业微信连接器：没有独立配置表（参数 = 画布映射 + 全局参数 wecom_*）。
      // 这里给静态清单，保证画布上的入参下拉可用；全部可选，与后端 GetRequiredParams 返回空集合一致。
      rows = [
        { paramKey: 'mode', dataType: 'string', isRequired: 0, description: 'app 应用消息（默认）/ group 群机器人 / api 透传', source: '' },
        { paramKey: 'touser', dataType: 'string', isRequired: 0, description: 'app 模式收件人 UserID；回发起人填 {{消息.senderStaffId}}', source: '' },
        { paramKey: 'toparty', dataType: 'string', isRequired: 0, description: 'app 模式部门 ID，多个用 | 分隔', source: '' },
        { paramKey: 'totag', dataType: 'string', isRequired: 0, description: 'app 模式标签 ID，多个用 | 分隔', source: '' },
        { paramKey: 'title', dataType: 'string', isRequired: 0, description: '消息标题（缺省「通知」）', source: '' },
        { paramKey: 'text', dataType: 'string', isRequired: 0, description: '消息正文（markdown）', source: '' },
        { paramKey: 'msgType', dataType: 'string', isRequired: 0, description: 'markdown（默认）/ text / textcard', source: '' },
        { paramKey: 'webhook', dataType: 'string', isRequired: 0, description: 'group 模式群机器人地址；只给 key 会自动拼官方地址', source: '' },
        { paramKey: 'apiPath', dataType: 'string', isRequired: 0, description: 'api 模式接口路径（/cgi-bin/...）或完整 URL', source: '' },
        { paramKey: 'method', dataType: 'string', isRequired: 0, description: 'api 模式 HTTP 方法（默认 POST）', source: '' },
        { paramKey: 'body', dataType: 'object', isRequired: 0, description: 'api 模式请求体 JSON 对象', source: '' }
      ]
    } else {
      const resp = await getBridgeApiConfig(sourceId)
      const dto = resp.data || {}
      const enterHeaders = (dto.enterHeadersAndGoHeaders || {}).enterHeaders || []
      const enterBodys = (dto.enterBodysAndGoBodys || {}).enterBodys || []
      rows = [...enterHeaders, ...enterBodys].map(p => ({
        paramKey: p.paramKey || '',
        dataType: p.dataType || '',
        isRequired: p.isRequired || 0,
        description: p.description || '',
        source: ''
      }))
    }
  } catch (e) {
    console.error('读取连接器入参失败:', e)
    proxy.$modal.msgWarning('读取连接器入参失败：' + (e && e.message ? e.message : e))
  }

  // 回填已保存的映射（只保留仍存在的入参行），并为每行做初始 mode 推断
  //   _sourceMode：UI 显示的来源模式（same/up/const），用户切过即锁；首次根据 row.source 推断
  //   _modeUserSet：用户是否在本次会话内显式切换过模式，loadUpstreamOutputs 完成后只在未显式切过的行上升级推断（不覆盖用户选择）
  const mapping = d.inputMapping || {}
  rows.forEach(r => {
    r.source = mapping[r.paramKey] ?? ''
    r._sourceMode = sourceSelectMode(r)
  })
  bridgeEditForm.value.rows = rows
  bridgeEditVisible.value = true
  // 后台加载手动映射候选；加载完后复查一次——把"source 形如 {{X.Y}} 但首次推断被错判为 const/same"的行升级为 up
  loadUpstreamOutputs(node).then(() => {
    bridgeEditForm.value.rows.forEach(r => {
      if (r._modeUserSet) return
      const s = (r.source || '').trim()
      const m = s.match(/^\{\{\s*([^{}]+?)\s*\}\}$/)
      if (m && findGroupByNamespace(m[1].trim())) r._sourceMode = 'up'
    })
  })
}

async function confirmEditBridgeNode() {
  const node = editingBridgeNode
  if (!node) return
  // 留空校验：留空的入参按"直接上游连接器出参同名"取值；若当前节点前面没有任何连接器，
  // 运行时必然取不到值，弹确认提示（不强制拦截，用户可确认仍保存）
  const blankRows = bridgeEditForm.value.rows.filter(r => !(r.source || '').trim())
  if (blankRows.length) {
    const upBridges = collectUpstreamNodes(node).bridges
    if (upBridges.length === 0) {
      const names = blankRows.map(r => r.paramKey).join('、')
      const ok = await new Promise((resolve) => {
        proxy.$confirm(
          `入参「${names}」选择留空：将自动按直接上游连接器出参同名取值，但当前节点前面没有任何连接器，运行时可能取不到值。是否仍保存？`,
          '留空映射提示',
          { type: 'warning', confirmButtonText: '仍保存', cancelButtonText: '返回修改' }
        ).then(() => resolve(true)).catch(() => resolve(false))
      })
      if (!ok) return
    }
  }
  const old = node.getData() || {}
  const inputMapping = {}
  bridgeEditForm.value.rows.forEach(r => {
    const s = (r.source || '').trim()
    // 留空显式存 ""：触发后端 ResolveBlankFromUpstream（只取直接上游连接器出参，不回退变量池）。
    // 若此处用 if (s) 跳过，key 不会进入 inputMapping，后端会按"变量池整池种子"继承 vars 值，等同回退变量池。
    inputMapping[r.paramKey] = s
  })
  node.replaceData({
    ...old,
    label: bridgeEditForm.value.label.trim() || old.label,
    inputMapping
  })
  bridgeEditVisible.value = false
  proxy.$modal.msgSuccess('已更新 Bridge 节点')
}

// ============ JS 脚本节点 ============
const SCRIPT_TEMPLATE = `// params: 本节点入参映射结果；globals: 当前连接流全部变量
// 返回一个对象，作为本节点出参；下游用 {{节点Label.字段}} 引用
return {
  ok: true,
  input: params
}`

const SCRIPT_VARIABLES = [
  { name: 'params', desc: '本节点“入参映射”解析后的对象，如 params.rows' },
  { name: 'globals', desc: '当前连接流全部变量（按节点 Label 命名空间），如 globals.查询用户.rows' }
]

const SCRIPT_HELPERS = [
  { name: 'log(msg)', desc: '写入平台日志' },
  { name: 'md5(str)', desc: 'MD5 十六进制' },
  { name: 'sha1(str)', desc: 'SHA-1 十六进制' },
  { name: 'sha256(str)', desc: 'SHA-256 十六进制' },
  { name: 'hmacSha256(str, key)', desc: 'HMAC-SHA256 十六进制' },
  { name: 'base64Encode(str) / base64Decode(str)', desc: 'Base64 编解码' },
  { name: 'urlEncode(str) / urlDecode(str)', desc: 'URL 编解码' },
  { name: 'timestamp() / timestampMs()', desc: '秒 / 毫秒时间戳' },
  { name: 'now() / utcNow()', desc: '当前时间字符串' },
  { name: 'uuid()', desc: '32 位 UUID' }
]

const scriptDialogVisible = ref(false)
const scriptEditingNode = ref(null)
const scriptForm = ref({
  label: '',
  inputRows: [],
  script: { enabled: true, code: SCRIPT_TEMPLATE, timeoutMs: 3000 }
})

function openScriptDialog() {
  scriptEditingNode.value = null
  scriptForm.value = {
    label: '',
    inputRows: [],
    script: { enabled: true, code: SCRIPT_TEMPLATE, timeoutMs: 3000 }
  }
  scriptDialogVisible.value = true
}

function editScriptNode(node) {
  const d = node.getData() || {}
  const mapping = d.inputMapping || {}
  scriptEditingNode.value = node
  scriptForm.value = {
    label: d.label || '',
    inputRows: Object.keys(mapping).map(k => ({ key: k, source: mapping[k] ?? '' })),
    script: {
      // 脚本节点存在即启用；这里固定 true，模板里用 show-enabled=false 隐藏开关
      enabled: true,
      code: d.code || SCRIPT_TEMPLATE,
      timeoutMs: Number(d.timeoutMs) > 0 ? Number(d.timeoutMs) : 3000
    }
  }
  scriptDialogVisible.value = true
}

function confirmScriptNode() {
  const editing = scriptEditingNode.value
  const label = (scriptForm.value.label || '').trim()
  if (!label) {
    proxy.$modal.msgWarning('请填写节点名称')
    return
  }
  if (/[./>|:]/.test(label)) {
    proxy.$modal.msgWarning('节点名称不能包含 . / > | :')
    return
  }
  const code = scriptForm.value.script.code || ''
  if (!code.trim()) {
    proxy.$modal.msgWarning('请填写 JS 脚本代码')
    return
  }

  const duplicate = graph.getNodes().some(n => {
    if (editing && n.id === editing.id) return false
    return ((n.getData() || {}).label || '').trim() === label
  })
  if (duplicate) {
    proxy.$modal.msgWarning('节点名称已存在，请换一个')
    return
  }

  const inputMapping = {}
  const seen = new Set()
  for (const row of scriptForm.value.inputRows) {
    const key = (row.key || '').trim()
    if (!key) continue
    if (seen.has(key)) {
      proxy.$modal.msgWarning(`入参名重复：${key}`)
      return
    }
    seen.add(key)
    inputMapping[key] = (row.source || '').trim()
  }

  const timeoutMs = Math.min(30000, Math.max(100, Number(scriptForm.value.script.timeoutMs) || 3000))
  const data = { label, inputMapping, code, timeoutMs }
  if (editing) {
    editing.replaceData({ ...(editing.getData() || {}), ...data })
    proxy.$modal.msgSuccess('已更新 JS 脚本节点')
  } else {
    const pos = getNextNodePos(0)
    graph.addNode({ shape: 'script-node', x: pos.x, y: pos.y, width: 240, height: 110, data })
    proxy.$modal.msgSuccess('已添加 JS 脚本节点')
  }
  scriptDialogVisible.value = false
}

// ---- 映射来源下拉：上游连接器出参候选 + 取值/回写 ----
// 语义（与执行引擎拓扑序一致）：
//   1. bridge 分组 = 沿入边【可达】的全部上游连接器（跨分支/跨中间节点回溯，后面的节点永不出现）
//   2. gp 分组 = 全局参数节点（全图枚举，作为补充）
const upstreamGroups = ref([])

// 沿入边递归回溯，收集当前节点【前面】的全部 bridge / start 节点（含跨分支、跨中间节点），
// 与执行引擎的拓扑执行顺序一致：列出的节点必然先于当前节点执行。
// start 节点的入参在执行时由调用方填入并挂到其 Label 命名空间下，因此也是合法的映射来源。
function collectUpstreamNodes(selfNode) {
  if (!graph) return { bridges: [], starts: [] }
  const bridges = []
  const starts = []
  const visited = new Set([selfNode && selfNode.id])
  const stack = [selfNode]
  while (stack.length) {
    const cur = stack.pop()
    if (!cur) continue
    let inEdges = []
    try {
      inEdges = (typeof graph.getIncomingEdges === 'function') ? (graph.getIncomingEdges(cur) || []) : []
    } catch (e) {
      inEdges = []
    }
    if (!inEdges.length) {
      // 兜底：手工过滤所有以 cur 为目标节点的边（兼容不同 X6 版本/数据形态）
      inEdges = (graph.getEdges() || []).filter(e => {
        const t = e.getTargetNode ? e.getTargetNode() : null
        return t && t.id === cur.id
      })
    }
    for (const edge of inEdges) {
      const src = edge.getSourceNode ? edge.getSourceNode() : null
      if (!src || visited.has(src.id)) continue
      visited.add(src.id)
      if (src.shape === 'bridge-node') bridges.push(src)
      else if (src.shape === 'start-node') starts.push(src)
      stack.push(src) // 继续向上回溯（start / branch / gp 等中间节点也要穿过）
    }
  }
  return { bridges, starts }
}

async function loadUpstreamOutputs(node) {
  upstreamGroups.value = []
  if (!graph) {
    console.warn('[loadUpstreamOutputs] graph 未初始化，直接返回，upstreamGroups 将为空')
    return
  }
  const seen = new Set()
  const groups = []
  const keyCache = {} // sourceId:type -> keys，避免同连接器多次出现时重复请求出参
  // 1. bridge：沿入边可达的全部上游连接器（拓扑序，排除当前节点后面的节点与无关分支）
  //    命名空间 = 节点 Label（与后端 vars[Label] 一致），按 Label 去重
  const upstream = collectUpstreamNodes(node)
  for (const src of upstream.bridges) {
    const d = src.getData() || {}
    const ns = (d.label || '').trim()
    if (!d.sourceId || !ns || seen.has('b_' + ns)) continue
    seen.add('b_' + ns)
    const cacheKey = d.sourceId + ':' + String(d.type || '').toUpperCase()
    let keys = keyCache[cacheKey]
    if (!keys) { keys = await fetchBridgeOutputKeys(d.sourceId, String(d.type || '').toUpperCase()); keyCache[cacheKey] = keys }
    if (keys.length) {
      groups.push({
        namespace: ns,
        label: d.label,
        keys,
        tree: buildUpstreamTree(keys)
      })
    }
  }
  // 2. start：沿入边可达的开始节点，其入参定义即映射候选（执行时挂到 vars[StartNodeLabel] 下），按 Label 去重
  for (const src of upstream.starts) {
    const d = src.getData() || {}
    const ns = (d.label || '').trim()
    if (!ns || seen.has('st_' + ns)) continue
    const defs = Array.isArray(d.inputs)
      ? d.inputs.map(x => (typeof x === 'string' ? { name: x, description: '' } : x)).filter(p => p && (p.name || '').trim())
      : []
    if (!defs.length) continue
    seen.add('st_' + ns)
    const names = defs.map(p => String(p.name).trim())
    groups.push({
      namespace: ns,
      label: '开始入参 · ' + ns,
      keys: names,
      tree: buildUpstreamTree(names)
    })
  }
  // 3. gp：全局参数节点（全图枚举，补充分组，命名空间 = 节点 Label）
  const gpNodes = (graph.getNodes() || []).filter(n => n.shape === 'gp-node')
  for (const src of gpNodes) {
    const d = src.getData() || {}
    const ns = (d.label || '').trim()
    const k = (d.key || '').trim()
    if (!ns || !k || seen.has('gp_' + ns)) continue
    seen.add('gp_' + ns)
    groups.push({
      namespace: ns,
      label: '全局参数 · ' + (d.label || k),
      keys: [k],
      tree: buildUpstreamTree([k])
    })
  }
  upstreamGroups.value = groups
}

// API / 金蝶SDK 出参：按 ParentId + Kind 构建层级路径（如 data.pageSize / result[0].name），
// 使 buildUpstreamTree 能正确展示树状结构；路径分隔符与后端 ResolveTemplate 一致。
function collectMappedResponseKeys(mapped, keys) {
  const idMap = {}
  mapped.forEach(m => { if (m.id != null) idMap[m.id] = m })

  mapped.forEach(m => {
    const segments = []
    let cur = m
    while (cur) {
      const name = (cur.returnField || cur.backendField || '').trim()
      if (name) segments.unshift({ name, kind: String(cur.kind || '').toLowerCase() })
      if ((cur.parentId == null || cur.parentId <= 0) || !idMap[cur.parentId]) break
      cur = idMap[cur.parentId]
    }
    if (!segments.length) return

    let path = segments[0].name
    for (let i = 1; i < segments.length; i++) {
      const parentKind = segments[i - 1].kind
      if (parentKind === 'array') {
        path += `[${segments[i].name}]`
      } else {
        path += `.${segments[i].name}`
      }
    }
    keys.add(path)
  })
}

async function fetchBridgeOutputKeys(sourceId, type) {
  const keys = new Set()
  // 企业微信连接器：出参固定，没有配置表可查（与 WECOM 服务返回结构保持一致）
  if (type === 'WECOM') {
    return ['ok', 'sent', 'failures', 'message', 'httpStatus', 'response', 'responseObj']
  }
  try {
    if (type === 'SQL') {
      // 修复根因②：节点 data 持有的是 bridge.id（连主表 connect_bridge_info.Id），
      // 不能用 query(id) 按副表 connect_bridge_sql_config.Id 查（几乎不可能相等，导致 outputParams=undefined）。
      // 改用 list 接口按 BridgeId 过滤，与 callBridgeSql(BridgeId) 的查询口径一致。
      const resp = await listSqlConfig({ bridgeId: sourceId, pageNum: 1, pageSize: 1 })
      const hitList = resp.data?.result || []
      const dto = hitList[0] || {}
      let list = []
      try { list = JSON.parse(dto.outputParams || '[]') || [] } catch (e) { list = [] }
      // SQL 出参：paramName 为空时回退用 columnName（用户没填映射时引擎输出原列名，dropdown 也要能选）
      list.forEach(m => {
        const k = (m.paramName || m.columnName || '').trim()
        if (k) keys.add(k)
      })
      if (keys.size) keys.add('__sql_total') // 引擎为 SQL 节点额外注入的总行数
    } else if (type === 'KINGDEESDK') {
      // 金蝶SDK出参：与 API 相同的 mappedResponses 层级路径构建逻辑
      const resp = await getBridgeKingdeeSDKConfig(sourceId)
      const dto = resp.data || {}
      collectMappedResponseKeys(dto.mappedResponses || [], keys)
    } else {
      const resp = await getBridgeApiConfig(sourceId)
      const dto = resp.data || {}
      collectMappedResponseKeys(dto.mappedResponses || [], keys)
    }
  } catch (e) {
    console.warn('读取上游连接器出参失败:', e)
  }
  return [...keys]
}

// 支持的分隔符：点 / 斜杠 / 大于 / 竖线 / 冒号，兼容不同上游的出参命名风格
// 不含 '-'：出参字段名可能含连字符（如 user-id），需作为整体展示与生成路径；与后端 PathSplitRegex 保持一致
const TREE_SEPARATORS = /[./>|:]/
// 把扁平出参 key 列表（可能含路径，如 Body.chen.0 / data>item / a|b）组装成树状结构，供 el-cascader 逐级展开
function buildUpstreamTree(keys) {
  const root = []
  for (const key of keys) {
    const segs = String(key).split(TREE_SEPARATORS).filter(s => s !== '')
    let level = root
    let prefix = ''
    for (let i = 0; i < segs.length; i++) {
      const realSeg = segs[i]
      prefix = prefix ? prefix + '.' + realSeg : realSeg
      let node = level.find(n => n.label === realSeg)
      if (!node) {
        node = { label: realSeg, value: prefix, children: [] }
        level.push(node)
      }
      level = node.children
    }
  }
  const clean = (nodes) => {
    nodes.forEach(n => {
      if (n.children && n.children.length) clean(n.children)
      else delete n.children
    })
  }
  clean(root)
  return root
}

// 聚合所有上游 group 为单一树：顶层 value = 节点 Label（命名空间，Label 唯一保证不冲突），
// 子节点 value = 命名空间 + '.' + 字段路径，叶子 value 即 {{}} 内的完整路径
const upstreamTree = computed(() => {
  const withNs = (nodes, ns) => nodes.map(n => ({
    label: n.label,
    value: ns + '.' + n.value,
    children: n.children && n.children.length ? withNs(n.children, ns) : undefined
  }))
  return upstreamGroups.value.map(g => ({
    label: g.label,
    value: g.namespace,
    children: withNs(g.tree || [], g.namespace)
  }))
})

// 按命名空间定位 group：path === namespace 或以 namespace + '.' 开头即命中
function findGroupByNamespace(path) {
  return upstreamGroups.value.find(g => {
    const ns = g.namespace
    return path === ns || path.startsWith(ns + '.')
  })
}

// 由 row.source 推导当前来源模式：'' → same；{{节点Label.字段}} 命中手动映射候选 → up；其余 → const
// 优先读 row._sourceMode（用户显式切换的 UI 状态），缺失时再推断——否则用户切到「手动映射」后
// 由于 row.source 仍是 ''，推断回 'same'，导致 el-cascader v-if=false 永远不显示
function sourceSelectMode(row) {
  if (row._sourceMode) return row._sourceMode
  const s = (row.source || '').trim()
  if (!s) return 'same'
  const m = s.match(/^\{\{\s*([^{}]+?)\s*\}\}$/)
  if (!m) return 'const'
  if (findGroupByNamespace(m[1].trim())) return 'up'
  return 'const'
}

// 当前手动映射值在树中的完整 value（= {{}} 内的路径），无命中返回 undefined
function currentUpstreamValue(row) {
  const s = (row.source || '').trim()
  const m = s.match(/^\{\{\s*([^{}]+?)\s*\}\}$/)
  if (!m) return undefined
  const path = m[1].trim()
  return findGroupByNamespace(path) ? path : undefined
}

// 来源模式切换：写 row._sourceMode 让 sourceSelectMode 立即响应；同步置 _modeUserSet 锁住用户意图，
// 防止 loadUpstreamOutputs 完成后的复查逻辑把用户已选的 const/same 错误升级为 up
function onSourceMode(row, mode) {
  row._sourceMode = mode
  row._modeUserSet = true
  const cur = (row.source || '').trim()
  if (mode === 'same') {
    row.source = ''
  } else if (mode === 'up') {
    if (!cur) return                                       // same → up：保留空，让用户在级联里挑
    if (cur.startsWith('{{') && cur.endsWith('}}')) return // 已是 up 引用：保留
    row.source = ''                                        // const 内容 → up：清空让用户在级联里挑
  } else if (mode === 'const') {
    if (cur.startsWith('{{') && cur.endsWith('}}')) row.source = '' // up → const：清空让用户手填
  }
}

// 级联选中回写：value 即完整命名空间路径（节点Label 或 节点Label.字段）→ source = {{value}}；清空 → ''
function onUpstreamPick(row, val) {
  if (!val) { row.source = ''; row._sourceMode = 'up'; return }
  row.source = '{{' + val + '}}'
  row._sourceMode = 'up'
}

// ============ GlobalProperties 列表 ============
const gpList = ref([])
const gpDialogVisible = ref(false)
const selectedGps = ref([])
const gpTableRef = ref(null)

function fetchGpList() {
  listGlobalProperties({ pageNum: 1, pageSize: 999 }).then((response) => {
    gpList.value = response.data.result || []
  })
}

function openGpDialog() {
  gpDialogVisible.value = true
  nextTick(() => {
    selectedGps.value = []
    gpTableRef.value?.clearSelection()
  })
}

function onGpSelectionChange(selection) {
  selectedGps.value = selection
}

function confirmAddGpNodes() {
  if (selectedGps.value.length === 0) {
    proxy.$modal.msgWarning('请至少选择一条 GlobalProperties 数据')
    return
  }
  selectedGps.value.forEach((gp, index) => {
    const pos = getNextNodePos(index)
    graph.addNode({
      shape: 'gp-node',
      x: pos.x,
      y: pos.y,
      width: 240,
      height: 110,
      data: { label: gp.name, key: gp.key, value: gp.value, sourceId: gp.id }
    })
  })
  gpDialogVisible.value = false
  proxy.$modal.msgSuccess(`已添加 ${selectedGps.value.length} 个 GlobalProperties 节点`)
}

// ============ GlobalProperties 节点编辑（双击画布节点） ============
const gpEditVisible = ref(false)
const gpEditForm = ref({ label: '', key: '', value: '' })
let editingGpNode = null

function editGpNode(node) {
  const d = node.getData() || {}
  editingGpNode = node
  gpEditForm.value = { label: d.label || '', key: d.key || '', value: d.value || '' }
  gpEditVisible.value = true
}

function confirmEditGpNode() {
  const node = editingGpNode
  if (!node) return
  const old = node.getData() || {}
  node.replaceData({
    ...old,
    label: gpEditForm.value.label.trim() || old.label,
    key: gpEditForm.value.key.trim(),
    value: gpEditForm.value.value
  })
  gpEditVisible.value = false
  proxy.$modal.msgSuccess('已更新 GlobalProperties 节点')
}

// ============ 条件分支节点 ============
const branchDialogVisible = ref(false)
const branchForm = ref({ label: '', expression: '', branches: ['true', 'false'] })
const editingNode = ref(null)   // 正在编辑的节点，null = 新增模式

function openBranchDialog() {
  branchForm.value = { label: '', expression: '', branches: ['true', 'false'] }
  editingNode.value = null
  branchDialogVisible.value = true
}

// 双击画布上的分支节点 → 预填并打开编辑
function editBranchNode(node) {
  const d = node.getData() || {}
  branchForm.value = {
    label: d.label || '',
    expression: d.expression || '',
    branches: Array.isArray(d.branches) && d.branches.length ? d.branches.slice() : ['true', 'false']
  }
  editingNode.value = node
  branchDialogVisible.value = true
}

function confirmAddBranchNode() {
  if (!branchForm.value.label.trim()) {
    proxy.$modal.msgWarning('请输入节点名称')
    return
  }
  const names = (branchForm.value.branches || []).map(s => (s || '').trim())
  if (names.length === 0) {
    proxy.$modal.msgWarning('至少需要一个分支输出项')
    return
  }
  const h = Math.max(110, 84 + names.length * 26)

  if (editingNode.value) {
    // 编辑模式：保留用户手动拖拽后的宽度/高度，只保证高度能容纳分支行
    const node = editingNode.value
    const currentSize = node.getSize()
    node.resize(currentSize.width, Math.max(currentSize.height, h))
    node.replaceData({
      label: branchForm.value.label,
      expression: branchForm.value.expression,
      sourceId: (node.getData() || {}).sourceId || 0,
      branches: names
    })
    // 移除旧 out 端口，按新分支数重建（无文字标签，避免拦截拖动）
    node.getPorts().filter(p => p.group === 'out').forEach(p => node.removePort(p.id))
    const width = node.getSize().width
    const height = node.getSize().height
    names.forEach((name, i) => {
      const y = Math.round(height * (i + 1) / (names.length + 1))
      node.addPort({
        id: `out-${i}`,
        group: 'out',
        args: { x: width + 10, y },
        attrs: { circle: { r: 7, magnet: true, stroke: branchColor(i), strokeWidth: 2, fill: '#fff', 'pointer-events': 'all' } }
      })
    })
    syncNodePorts(node)
    editingNode.value = null
    branchDialogVisible.value = false
    proxy.$modal.msgSuccess('已更新条件分支节点')
    return
  }

  // 新增模式
  const pos = getNextNodePos(0)
  const node = graph.addNode({
    shape: 'branch-node',
    x: pos.x,
    y: pos.y,
    width: 240,
    height: h,
    data: { label: branchForm.value.label, expression: branchForm.value.expression, sourceId: 0, branches: names }
  })
  // 动态生成出口端口（无文字标签，避免拦截拖动）；按分支数均匀分布，颜色与卡片圆点一致
  names.forEach((name, i) => {
    const y = Math.round(h * (i + 1) / (names.length + 1))
    node.addPort({
      id: `out-${i}`,
      group: 'out',
      args: { x: 250, y },
      attrs: { circle: { r: 7, magnet: true, stroke: branchColor(i), strokeWidth: 2, fill: '#fff', 'pointer-events': 'all' } }
    })
  })
  syncNodePorts(node)
  branchDialogVisible.value = false
  proxy.$modal.msgSuccess('已添加条件分支节点')
}

// ============ 循环（while）节点 ============
const whileDialogVisible = ref(false)
const whileForm = ref({ label: '', expression: '', maxLoops: 100 })
let editingWhileNode = null   // 正在编辑的节点，null = 新增模式

function openWhileDialog() {
  whileForm.value = { label: '', expression: '', maxLoops: 100 }
  editingWhileNode = null
  whileDialogVisible.value = true
}

// 双击画布上的循环节点 → 预填并打开编辑
function editWhileNode(node) {
  const d = node.getData() || {}
  whileForm.value = {
    label: d.label || '',
    expression: d.expression || '',
    maxLoops: Number(d.maxLoops) > 0 ? Number(d.maxLoops) : 100
  }
  editingWhileNode = node
  whileDialogVisible.value = true
}

function confirmWhileDialog() {
  if (!whileForm.value.label.trim()) {
    proxy.$modal.msgWarning('请输入节点名称')
    return
  }
  const maxLoops = Number(whileForm.value.maxLoops) > 0 ? Number(whileForm.value.maxLoops) : 100

  if (editingWhileNode) {
    // 编辑模式：原地更新数据与卡片
    editingWhileNode.replaceData({
      label: whileForm.value.label,
      expression: whileForm.value.expression,
      maxLoops
    })
    editingWhileNode = null
    whileDialogVisible.value = false
    proxy.$modal.msgSuccess('已更新循环节点')
    return
  }

  // 新增模式
  const pos = getNextNodePos(0)
  graph.addNode({
    shape: 'while-node',
    x: pos.x,
    y: pos.y,
    width: 240,
    height: 110,
    data: { label: whileForm.value.label, expression: whileForm.value.expression, maxLoops }
  })
  whileDialogVisible.value = false
  proxy.$modal.msgSuccess('已添加循环节点')
}

// ============ 开始节点（仅出口，流程起点，sourceId:0，不带头任何 cron） ============
const startDialogVisible = ref(false)
const startForm = ref({ label: '', inputs: [] })
let editingStartNode = null

function openStartDialog() {
  startForm.value = { label: '', inputs: [] }
  editingStartNode = null
  startDialogVisible.value = true
}

// 双击画布上的开始节点 → 预填并打开编辑（历史字符串入参归一化为对象）
function editStartNode(node) {
  const d = node.getData() || {}
  startForm.value = {
    label: d.label || '',
    inputs: Array.isArray(d.inputs)
      ? d.inputs.map(x => (typeof x === 'string' ? { name: x, description: '' } : { name: x?.name || '', description: x?.description || '' }))
      : []
  }
  editingStartNode = node
  startDialogVisible.value = true
}

function confirmAddStartNode() {
  if (!startForm.value.label.trim()) {
    proxy.$modal.msgWarning('请输入开始节点名称')
    return
  }
  // 入参定义校验：名称非空、去重、不含路径分隔符（否则 {{Label.参数}} 路径解析被切断）
  const inputs = startForm.value.inputs
    .map(p => ({ name: (p.name || '').trim(), description: (p.description || '').trim() }))
    .filter(p => p.name)
  const seen = new Set()
  for (const p of inputs) {
    if (LABEL_SEPARATORS.test(p.name)) {
      proxy.$modal.msgWarning(`入参名「${p.name}」含路径分隔符（. / > | :），请改名`)
      return
    }
    const key = p.name.toLowerCase()
    if (seen.has(key)) {
      proxy.$modal.msgWarning(`入参名重复：「${p.name}」，请保持唯一`)
      return
    }
    seen.add(key)
  }
  // 编辑模式：原地更新现有节点
  if (editingStartNode) {
    const node = editingStartNode
    const old = node.getData() || {}
    node.replaceData({ ...old, label: startForm.value.label.trim() || old.label, inputs })
    editingStartNode = null
    startDialogVisible.value = false
    proxy.$modal.msgSuccess('已更新开始节点')
    return
  }
  const pos = getNextNodePos(0)
  graph.addNode({
    shape: 'start-node',
    x: pos.x,
    y: pos.y,
    width: 240,
    height: 110,
    data: { label: startForm.value.label.trim(), sourceId: 0, inputs }
  })
  startDialogVisible.value = false
  proxy.$modal.msgSuccess('已添加开始节点')
}

// ============ 结束节点（仅入口，流程终点） ============
const endDialogVisible = ref(false)
const endForm = ref({ label: '' })
let editingEndNode = null

function openEndDialog() {
  endForm.value = { label: '' }
  editingEndNode = null
  endDialogVisible.value = true
}

// 双击画布上的结束节点 → 预填并打开编辑
function editEndNode(node) {
  const d = node.getData() || {}
  endForm.value = { label: d.label || '' }
  editingEndNode = node
  endDialogVisible.value = true
}

function confirmAddEndNode() {
  if (!endForm.value.label.trim()) {
    proxy.$modal.msgWarning('请输入结束节点名称')
    return
  }
  // 编辑模式：原地更新现有节点
  if (editingEndNode) {
    const node = editingEndNode
    const old = node.getData() || {}
    node.replaceData({ ...old, label: endForm.value.label.trim() })
    editingEndNode = null
    endDialogVisible.value = false
    proxy.$modal.msgSuccess('已更新结束节点')
    return
  }
  const pos = getNextNodePos(0)
  graph.addNode({
    shape: 'end-node',
    x: pos.x,
    y: pos.y,
    width: 240,
    height: 110,
    data: { label: endForm.value.label, sourceId: 0 }
  })
  endDialogVisible.value = false
  proxy.$modal.msgSuccess('已添加结束节点')
}

// ============ 保存 ============
// 节点 Label 校验：非空、全图唯一、且不含路径分隔符（. / > | : 否则后端路径解析被切断；允许 '-'，字段名可含连字符）
const LABEL_SEPARATORS = /[./>|:]/
function validateNodeLabels() {
  if (!graph) return { ok: true }
  const cells = graph.toJSON().cells || []
  const nodes = cells.filter(c => c.shape && c.shape !== 'edge')
  const seen = new Set()
  // 历史画布被 SQLCMD/Excel 等工具转码后，中文常变成 Cyrillic/替换符；
  // 保存前拦截，避免继续把乱码写进 chart_data。
  const suspiciousEncoding = /[\u0400-\u04FF\uFFFD]/
  for (const c of nodes) {
    const label = ((c.data && c.data.label) || '').trim()
    if (!label) return { ok: false, msg: '画布存在未命名节点，请为每个节点设置标题' }
    if (suspiciousEncoding.test(label)) {
      return { ok: false, msg: `节点标题「${label}」疑似编码损坏（乱码），请重新输入中文标题后再保存` }
    }
    if (LABEL_SEPARATORS.test(label)) return { ok: false, msg: `节点标题「${label}」含路径分隔符（. / > | :），请改名` }
    // end-node 不参与路径解析，Label 允许重复（多分支汇入同名终点）
    if (c.shape !== 'end-node') {
      const key = label.toLowerCase()
      if (seen.has(key)) return { ok: false, msg: `节点标题重复：「${label}」，请保持唯一` }
      seen.add(key)
    }
  }
  return { ok: true }
}

async function handleSave() {
  if (!streamInfo.id) {
    proxy.$modal.msgWarning('未获取到连接流ID，请重新进入配置页')
    return
  }
  const v = validateNodeLabels()
  if (!v.ok) {
    proxy.$modal.msgWarning(v.msg)
    return
  }
  saving.value = true
  try {
    // 整存整取：X6 graph.toJSON() 序列化为 chart_data，与后端 saveChart / getChart 契约一致
    const chartData = JSON.stringify(graph.toJSON())
    await saveStreamChart({ id: streamInfo.id, chartData })
    proxy.$modal.msgSuccess('流程图保存成功')
  } catch (e) {
    console.error('保存流程图失败:', e)
    proxy.$modal.msgError('保存失败：' + (e && e.message ? e.message : e))
  } finally {
    saving.value = false
  }
}

// ============ 打开配置页时回填画布 ============
async function loadChart() {
  if (!streamInfo.id) return
  try {
    const res = await getStreamChart(streamInfo.id)
    // 响应拦截器已解包到 {code,msg,data} 层，data 即后端 {chartData}
    const chartData = res.data?.chartData ?? (res.data?.data?.chartData)
    if (!chartData) return
    if (!graph) return

    // ⚠️ 必须先清空再 fromJSON：fromJSON 是**合并**语义，AI 改画布后（如删掉一个节点、
    // 换掉一条连线）旧 cell 不会被移除，画布上会留下"幽灵节点"。首次进入时画布本来就是空的，
    // 清空是空操作，不影响原有行为。
    graph.clearCells()
    graph.fromJSON(JSON.parse(chartData))
    // 历史画布可能保存的是放大前的端口坐标，按当前节点尺寸再对齐一次
    graph.getNodes().forEach(syncNodePorts)
    selectedCell = null
    hideResizeBox()
  } catch (e) {
    console.error('加载画布配置失败:', e)
  }
}

// ============ 清空画布 ============
function handleClear() {
  proxy.$confirm('确认清空画布上的所有节点和连线？').then(() => {
    if (!graph) {
      proxy.$modal.msgError('画布尚未初始化，请稍候重试')
      return
    }
    try {
      // 显式取出所有 cell 后逐个移除，避免批量 clear 在 HTML 节点场景下偶发的视图残留
      const cells = graph.getCells()
      graph.removeCells(cells)
      selectedCell = null
      proxy.$modal.msgSuccess(`画布已清空（共移除 ${cells.length} 个节点/连线）`)
    } catch (e) {
      console.error('清空画布失败:', e)
      proxy.$modal.msgError('清空失败：' + (e && e.message ? e.message : e))
    }
  }).catch(() => { })
}

// ============ 返回 ============
function handleBack() {
  // 按路由末段反查真实路径：菜单挪到任何区块下都能回到连接流列表
  router.push({ path: menuPath('stream') })
}
</script>

<style scoped lang="scss">
.stream-config-container {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 84px);
  background: #f0f2f5;
}

// 顶部信息栏
.config-header {
  background: #fff;
  padding: 16px 20px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  flex-shrink: 0;

  // 第一行：返回 + 标题在左，「AI 助手」按钮固定在右端
  .header-top {
    display: flex;
    align-items: center;
    justify-content: space-between;
    gap: 24px;

    // el-page-header 默认 width:100% 会把按钮挤走
    :deep(.el-page-header) {
      flex: 1;
      min-width: 0;
    }
  }

  .stream-meta {
    display: flex;
    gap: 24px;
    margin-top: 12px;
    flex-wrap: wrap;

    .meta-item {
      display: flex;
      align-items: center;
      gap: 6px;
      font-size: 14px;
      color: #606266;
    }
  }
}

// 主体区域
.config-body {
  display: flex;
  flex: 1;
  overflow: hidden;
}

// 左侧节点面板
.node-palette {
  width: 240px;
  background: #fff;
  border-right: 1px solid #e8e8e8;
  padding: 16px;
  display: flex;
  flex-direction: column;
  gap: 20px;
  flex-shrink: 0;
  overflow-y: auto;

  .palette-section {
    .palette-title {
      font-size: 14px;
      font-weight: 600;
      color: #303133;
      display: flex;
      align-items: center;
      gap: 6px;
      margin: 0 0 12px;
      padding-bottom: 8px;
      border-bottom: 1px solid #f0f0f0;
    }

    .tips-list {
      margin: 0;
      padding-left: 16px;
      font-size: 12px;
      color: #909399;
      line-height: 1.9;

      strong {
        color: #606266;
      }
    }
  }
}

// 画布区域
.flow-canvas-wrapper {
  flex: 1;
  position: relative;
  overflow: hidden;
}

.flow-canvas {
  width: 100%;
  height: 100%;
  touch-action: none;

  // 确保 X6 内部容器及 SVG 铺满并接收事件
  :deep(.x6-graph),
  :deep(.x6-graph > svg),
  :deep(.x6-graph-svg),
  :deep(.x6-graph > svg > g),
  :deep(.x6-graph-content) {
    width: 100% !important;
    height: 100% !important;
    display: block;
    touch-action: none;
  }

  :deep(.x6-graph-svg) {
    overflow: visible;
  }
}

/* 手动缩放手柄 */
.node-resizer {
  position: absolute;
  border: 1px dashed #409eff;
  box-sizing: border-box;
  pointer-events: none;
  z-index: 30;
}

.resize-handle {
  position: absolute;
  width: 10px;
  height: 10px;
  background: #fff;
  border: 1px solid #409eff;
  border-radius: 2px;
  pointer-events: auto;
  box-sizing: border-box;

  &.nw { left: -5px; top: -5px; cursor: nwse-resize; }
  &.n { left: 50%; top: -5px; transform: translateX(-50%); cursor: ns-resize; }
  &.ne { right: -5px; top: -5px; cursor: nesw-resize; }
  &.e { right: -5px; top: 50%; transform: translateY(-50%); cursor: ew-resize; }
  &.se { right: -5px; bottom: -5px; cursor: nwse-resize; }
  &.s { left: 50%; bottom: -5px; transform: translateX(-50%); cursor: ns-resize; }
  &.sw { left: -5px; bottom: -5px; cursor: nesw-resize; }
  &.w { left: -5px; top: 50%; transform: translateY(-50%); cursor: ew-resize; }
}


// 底部操作栏
.config-footer {
  flex-shrink: 0;
  background: #fff;
  border-top: 1px solid #e8e8e8;
  padding: 12px 20px;
  display: flex;
  gap: 12px;
  justify-content: flex-end;
}
</style>

<style lang="scss">
/* AntV X6 不需要全局 CSS 文件；以下是自定义节点卡片样式（渲染在 foreignObject 内，需全局） */
.flow-node {
  width: 100%;
  min-height: 100px;
  height: 100%;
  box-sizing: border-box;
  background: #fff;
  border: 2px solid #409eff;
  border-radius: 8px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.1);
  font-size: 13px;
  overflow: hidden;
  user-select: none;
  cursor: grab;
  pointer-events: auto;

  & * {
    pointer-events: none;
  }

  &:hover {
    box-shadow: 0 4px 16px rgba(0, 0, 0, 0.15);
  }

  .node-header {
    display: flex;
    align-items: center;
    gap: 8px;
    padding: 9px 14px;
    background: #ecf5ff;
    border-bottom: 1px solid #d9ecff;

    .node-icon {
      display: flex;
      align-items: center;
      justify-content: center;
      width: 18px;
      height: 18px;
      color: #409eff;
      font-size: 14px;
      font-weight: 700;
    }

    .node-title {
      font-weight: 600;
      color: #303133;
      white-space: nowrap;
      overflow: hidden;
      text-overflow: ellipsis;
    }
  }

  .gp-header {
    background: #f0f9eb;
    border-bottom-color: #e1f3d8;

    .node-icon {
      color: #67c23a;
    }
  }

  .node-body {
    padding: 9px 14px;
    display: flex;
    flex-direction: column;
    gap: 6px;

    .node-row {
      display: flex;
      gap: 6px;

      .node-label {
        color: #909399;
        flex-shrink: 0;
      }

      .node-value {
        color: #303133;
        overflow: hidden;
        text-overflow: ellipsis;
        white-space: nowrap;
      }
    }
  }

  &.gp-node {
    border-color: #67c23a;
  }

  &.branch-node {
    border-color: #e6a23c;

    .branch-header {
      background: #fdf6ec;
      color: #b8821f;
    }
    .branch-row {
      display: flex;
      align-items: center;
      gap: 6px;
    }

    /* 分支条件/true/false 完整展示，不再用单行省略号裁掉 */
    .node-value {
      white-space: normal;
      overflow: visible;
      text-overflow: clip;
      line-height: 1.4;
      word-break: break-all;
    }

    .branch-dot {
      width: 8px;
      height: 8px;
      border-radius: 50%;
      flex: 0 0 8px;
    }

    .node-muted {
      color: #a8a8a8;
      font-style: italic;
    }
  }

  &.while-node {
    border-color: #a855f7;

    .while-header {
      background: #f5f0fb;
      color: #7c3aed;

      .node-icon {
        color: #a855f7;
      }
    }
  }

  &.script-node {
    border-color: #14b8a6;

    .script-header {
      background: #ecfdf5;
      color: #0f766e;

      .node-icon {
        color: #14b8a6;
      }
    }
  }

  &.start-node {
    border-color: #67c23a;

    .start-header {
      background: #f0f9eb;
      color: #529b2e;

      .node-icon {
        color: #67c23a;
      }
    }
  }

  &.end-node {
    border-color: #409eff;

    .end-header {
      background: #ecf5ff;
      color: #2d8cf0;

      .node-icon {
        color: #409eff;
      }
    }
  }
}

/* X6 连接端口 hover 放大，提升抓取体验 */
.x6-port-body:hover {
  r: 9;
  stroke-width: 3;
}
</style>
