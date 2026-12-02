<template>
  <div class="app-container">
    <!-- 顶部信息栏 -->
    <el-card shadow="never" style="margin-bottom: 16px">
      <div style="display: flex; align-items: center; justify-content: space-between; gap: 24px">
        <!-- 左侧信息组：从「返回」到「描述」，独立成组，避免被右侧按钮的布局影响 -->
        <div style="display: flex; align-items: center; gap: 24px; min-width: 0">
          <el-button text icon="arrow-left" @click="goBack">返回</el-button>
          <el-divider direction="vertical" />
          <span><strong>Bridge 名称：</strong>{{ bridgeName }}</span>
          <span><strong>类型：</strong><el-tag>{{ bridgeType }}</el-tag></span>
          <span><strong>描述：</strong>{{ bridgeDesc || '-' }}</span>
          <span><strong>BridgeId：</strong>{{ bridgeId || '-' }}</span>
        </div>
        <!-- AI 助手：普通按钮，靠外层 space-between 固定在信息栏**本行最右端**（不用绝对定位/不跟随描述），弹窗由右上角 × 关闭 -->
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
    </el-card>

    <!-- 配置页（AI 助手是从右侧弹出的浮层弹窗，不占位、不影响本页布局） -->
    <div class="page-with-ai">
      <!-- 左右布局 -->
      <div class="config-layout">
      <!-- 左侧步骤导航 -->
      <div class="left-steps">
        <div
          v-for="(step, index) in steps"
          :key="index"
          class="step-item"
          :class="{ active: activeStep === index, completed: activeStep > index }"
          @click="activeStep = index"
        >
          <div class="step-icon">
            <el-icon v-if="activeStep > index"><CircleCheck /></el-icon>
            <span v-else>{{ index + 1 }}</span>
          </div>
          <div class="step-info">
            <div class="step-title">{{ step.title }}</div>
            <div class="step-desc">{{ step.desc }}</div>
          </div>
        </div>
      </div>

      <!-- 右侧操作区 -->
      <div class="right-content">
        <!-- 步骤1：选择数据源 -->
        <div v-show="activeStep === 0">
          <el-alert title="请选择 SQL 连接数据源" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

          <!-- 调用接口配置（可编辑） -->
          <el-form label-width="100px" class="config-form">
            <el-form-item label="接口路径" required>
              <el-input v-model="inboundPathSuffix" placeholder="如：/5（前缀固定 /api，后面自己填）" @blur="normalizeInboundPath">
                <template #prepend>{{ INBOUND_URL_PREFIX }}</template>
              </el-input>
              <div class="form-tip">完整地址 = /api + 输入内容；输入未以 / 开头会自动补全；保存时只存输入框里的内容（前缀 /api 不落库）</div>
            </el-form-item>
            <el-form-item label="请求方法">
              <el-select v-model="inbound.method" style="width: 200px">
                <el-option label="POST" value="POST" />
              </el-select>
            </el-form-item>
            <el-form-item label="Content-Type">
              <el-select v-model="inbound.contentType" style="width: 200px">
                <el-option label="application/json" value="application/json" />
              </el-select>
            </el-form-item>
          </el-form>

          <el-table
            v-loading="connLoading"
            :data="connList"
            highlight-current-row
            @current-change="handleConnSelect"
            max-height="450"
          >
            <el-table-column width="55" align="center">
              <template #default="scope">
                <el-radio v-model="selectedConnId" :value="scope.row.id" @change="handleConnSelect(scope.row)">&nbsp;</el-radio>
              </template>
            </el-table-column>
            <el-table-column label="名称" prop="name" :show-overflow-tooltip="true" />
            <el-table-column label="数据库类型" prop="dbType" width="110">
              <template #default="scope">
                <el-tag :type="scope.row.dbType === 'mysql' ? '' : 'warning'" effect="light">
                  {{ scope.row.dbType === 'mysql' ? 'MySQL' : 'SQL Server' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="主机地址" prop="host" width="150" />
            <el-table-column label="数据库" prop="database" :show-overflow-tooltip="true" />
            <el-table-column label="状态" prop="status" width="80">
              <template #default="scope">
                <el-tag :type="scope.row.status === 1 ? 'success' : 'info'">
                  {{ scope.row.status === 1 ? '已连接' : '未连接' }}
                </el-tag>
              </template>
            </el-table-column>
          </el-table>

          <!-- 入站接口预览 -->
          <el-divider />
          <div class="api-preview-card">
            <div class="api-preview-title">入站接口预览</div>
            <div class="api-preview-url">
              <el-tag :type="inboundMethodTag" effect="dark" size="small">{{ inbound.method }}</el-tag>
              <span class="api-url-text">{{ inboundUrl || '/...' }}</span>
            </div>
            <div v-if="inputParams.length > 0" class="api-preview-params">
              <span class="params-label">入参：</span>
              <el-tag v-for="(p, i) in inputParams" :key="i" size="small" style="margin-right: 4px; margin-bottom: 2px">
                {{ p.name || '?' }}<span v-if="p.type" style="color: #909399">:{{ p.type }}</span>
              </el-tag>
            </div>
          </div>
        </div>

        <!-- 步骤2：入参配置 -->
        <div v-show="activeStep === 1">
          <el-alert title="定义入参，参数名称对应 SQL 中的占位符（如 @id、{name} 等）" type="info" :closable="false" show-icon style="margin-bottom: 16px" />
          <el-alert
            title="入参默认值支持用 {{key}} 引用全局参数（如：{{token}}）；调用时若请求体传了同名参数，将以实时传入值为准"
            type="warning"
            :closable="false"
            show-icon
            style="margin-bottom: 16px"
          />
          <el-table :data="inputParams" border>
            <el-table-column label="参数名称" width="150">
              <template #default="scope">
                <el-input v-model="scope.row.name" placeholder="如：userId" size="small" />
              </template>
            </el-table-column>
            <el-table-column label="参数类型" width="130">
              <template #default="scope">
                <el-select v-model="scope.row.type" size="small" style="width: 100%">
                  <el-option label="string" value="string" />
                  <el-option label="int" value="int" />
                  <el-option label="float" value="float" />
                  <el-option label="date" value="date" />
                  <el-option label="bool" value="bool" />
                </el-select>
              </template>
            </el-table-column>
            <el-table-column label="默认值" min-width="280">
              <template #default="scope">
                <el-input
                  v-model="scope.row.defaultValue"
                  placeholder="支持常量；{{key}} 引用全局参数，如：{{token}}"
                  size="small"
                >
                  <template #prepend>
                    <el-tooltip content="点击插入全局参数" placement="top">
                      <el-select
                        v-model="scope.row._insertGlobal"
                        placeholder="全局参数"
                        size="small"
                        style="width: 90px"
                        @change="(val) => insertVarToDefault(scope.row, val)"
                      >
                        <el-option
                          v-for="g in globalPropertiesList"
                          :key="g.id"
                          :label="g.name || g.key"
                          :value="'{{' + g.key + '}}'"
                        />
                      </el-select>
                    </el-tooltip>
                  </template>
                </el-input>
              </template>
            </el-table-column>
            <el-table-column label="SQL 占位符" width="180">
              <template #default="scope">
                <el-input v-model="scope.row.placeholder" placeholder="如：@userId" size="small" />
              </template>
            </el-table-column>
            <el-table-column label="描述" min-width="150">
              <template #default="scope">
                <el-input v-model="scope.row.description" placeholder="参数说明" size="small" />
              </template>
            </el-table-column>
            <el-table-column label="操作" width="60" align="center">
              <template #default="scope">
                <el-button size="small" text type="danger" icon="delete" @click="removeInputParam(scope.$index)" />
              </template>
            </el-table-column>
          </el-table>
          <el-button style="margin-top: 12px" size="small" type="primary" plain icon="plus" @click="addInputParam">添加入参</el-button>
        </div>

        <!-- 步骤3：编写 SQL -->
        <div v-show="activeStep === 2">
          <el-form label-width="80px">
            <el-form-item label="语句类型">
              <el-radio-group v-model="sqlType" @change="onSqlTypeChange">
                <el-radio-button value="sql">SQL 语句</el-radio-button>
                <el-radio-button value="procedure">存储过程</el-radio-button>
              </el-radio-group>
            </el-form-item>

            <!-- 入参快速插入 -->
            <el-form-item v-if="inputParams.length > 0" label="入参引用">
              <div style="display: flex; flex-wrap: wrap; gap: 6px">
                <el-tag
                  v-for="param in inputParams"
                  :key="param.name"
                  type="success"
                  style="cursor: pointer"
                  @click="insertPlaceholder(param.placeholder || '@' + param.name)"
                >
                  {{ param.placeholder || '@' + param.name }}
                </el-tag>
                <span v-if="inputParams.length === 0" style="color: #909399; font-size: 13px">暂无入参，可在步骤2中添加</span>
              </div>
            </el-form-item>

            <el-form-item :label="sqlType === 'procedure' ? '存储过程' : 'SQL 语句'">
              <el-input
                v-model="sqlText"
                type="textarea"
                :rows="8"
                :placeholder="sqlType === 'procedure'
                  ? '请输入存储过程名称，如：usp_GetUserById（点击「获取入参」自动读取参数）'
                  : '请输入 SQL 语句，如：SELECT * FROM users WHERE id = @userId'" />
            </el-form-item>

            <!-- 存储过程模式：获取入参确认按钮 -->
            <el-form-item v-if="sqlType === 'procedure'">
              <el-button type="primary" plain size="small" :loading="procLoading" @click="handleFetchProcParams">
                获取入参
              </el-button>
              <span style="color: #909399; font-size: 13px; margin-left: 8px">
                点击后将从数据源读取该存储过程的参数定义，回填到步骤2的入参表格
              </span>
            </el-form-item>

            <!-- 当前执行参数预览 -->
            <el-form-item v-if="inputParams.length > 0" label="执行参数">
              <div class="param-preview">
                <div v-for="param in inputParams" :key="param.name" class="param-preview-item">
                  <span class="param-key">{{ param.placeholder || '@' + param.name }}</span>
                  <span class="param-arrow">→</span>
                  <span class="param-value">{{ param.defaultValue || '(空)' }}</span>
                  <span class="param-type">[{{ param.type }}]</span>
                </div>
              </div>
            </el-form-item>

            <el-form-item>
              <el-button type="primary" :loading="executing" @click="handleExecute">
                {{ executing ? '执行中...' : '测试执行' }}
              </el-button>
              <el-button v-if="executed" @click="executed = false">清除结果</el-button>
              <el-checkbox v-model="rollbackAfter" style="margin-left: 16px">
                测试后回滚（事务保护，验证语句但不实际写入数据）
              </el-checkbox>
            </el-form-item>
          </el-form>

          <!-- 执行结果 -->
          <div v-if="executed" style="margin-top: 16px">
            <el-alert
              :title="executeResultMsg"
              :type="executeSuccess ? 'success' : 'error'"
              :closable="false"
              show-icon
              style="margin-bottom: 16px" />

            <template v-if="executeSuccess && resultColumns.length > 0">
              <div style="margin-bottom: 8px; font-weight: bold">查询结果：</div>
              <div class="result-table-wrapper">
                <table class="result-table">
                  <thead>
                    <tr>
                      <th class="row-num">#</th>
                      <th v-for="(col, index) in resultColumns" :key="index">
                        {{ col }}
                      </th>
                    </tr>
                  </thead>
                  <tbody>
                    <tr v-for="(row, rowIdx) in resultRows" :key="rowIdx">
                      <td class="row-num">{{ rowIdx + 1 }}</td>
                      <td v-for="(cell, colIdx) in row" :key="colIdx">{{ cell }}</td>
                    </tr>
                  </tbody>
                </table>
              </div>

              <el-collapse style="margin-top: 16px">
                <el-collapse-item title="JSON 预览" name="json">
                  <pre class="json-preview">{{ resultJson }}</pre>
                </el-collapse-item>
              </el-collapse>
            </template>
          </div>
        </div>

        <!-- 步骤4：出参配置 -->
        <div v-show="activeStep === 3">
          <el-alert title="将 SQL 执行结果的列映射到步骤2中定义的入参名（作为出参输出），不映射的列将不会输出。" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

          <div v-if="!executed && configChanged" style="text-align: center; padding: 40px; color: #909399">
            <el-icon :size="48"><Warning /></el-icon>
            <p style="margin-top: 12px">请先在步骤3中执行 SQL，获取结果列后再配置出参映射</p>
          </div>

          <template v-else-if="outputParamRows.length > 0">
            <!-- 字段级权限：默认全隐藏，按角色开放 -->
            <div class="field-auth-bar">
              <span class="field-auth-title">字段权限</span>
              <el-switch v-model="fieldAuthEnabled" active-text="启用" inactive-text="关闭" />
              <span class="field-auth-hint">
                启用后按「隐藏 + 可见角色」裁剪返回字段；关闭时所有登录用户可见（存量连接器默认关闭）
              </span>
            </div>
            <el-alert
              v-if="fieldAuthEnabled && hasHiddenFields && !hasAnyRoleConfigured"
              title="当前所有隐藏字段都还没有选择可见角色：只有管理员和系统身份能看到这些字段。"
              type="warning"
              :closable="false"
              show-icon
              style="margin-bottom: 12px" />

            <el-table :data="outputParamRows" border>
              <el-table-column label="结果列名" width="180">
                <template #default="scope">
                  <span>{{ scope.row.columnName }}</span>
                </template>
              </el-table-column>
              <el-table-column label="SQL类型" width="120">
                <template #default="scope">
                  <el-tag size="small" effect="plain" type="info" style="font-family: monospace; font-size: 12px">
                    {{ scope.row.dataType || '-' }}
                  </el-tag>
                </template>
              </el-table-column>
              <el-table-column label="示例值" width="200">
                <template #default="scope">
                  <span style="color: #909399; font-size: 13px">{{ scope.row.exampleValue }}</span>
                </template>
              </el-table-column>
              <el-table-column label="映射出参名" min-width="180">
                <template #default="scope">
                  <el-select
                    v-model="scope.row.paramName"
                    placeholder="选择或输入出参名（留空不映射）"
                    clearable
                    filterable
                    allow-create
                    default-first-option
                    size="small"
                    style="width: 100%"
                  >
                    <el-option
                      v-for="p in getRowOptions(scope.row)"
                      :key="p.name"
                      :label="p.name"
                      :value="p.name"
                    />
                  </el-select>
                </template>
              </el-table-column>
              <el-table-column label="出参类型" width="130">
              <template #default="scope">
                <template v-if="scope.row.paramName">
                  <!-- 映射入参：显示入参类型 -->
                  <el-tag v-if="getMappedInputParam(scope.row.paramName)" type="success" size="small" effect="plain">
                    {{ getMappedInputParam(scope.row.paramName).type }}
                  </el-tag>
                  <!-- 自定义出参名：显示 SQL 列类型 + 自定义标识 -->
                  <el-tag v-else type="warning" size="small" effect="plain">
                    {{ scope.row.dataType || 'string' }}
                  </el-tag>
                  <el-tag v-if="!getMappedInputParam(scope.row.paramName)" type="info" size="small" style="margin-left: 4px">
                    自定义
                  </el-tag>
                </template>
                <span v-else style="color: #909399; font-size: 13px">-</span>
              </template>
            </el-table-column>
              <el-table-column label="字段权限" width="260">
                <template #default="scope">
                  <div style="display: flex; align-items: center; gap: 8px">
                    <el-switch
                      v-model="scope.row.isHidden"
                      :disabled="!fieldAuthEnabled"
                      size="small" />
                    <span style="font-size: 12px; color: #909399">
                      {{ !fieldAuthEnabled ? '未启用' : (scope.row.isHidden ? '隐藏' : '可见') }}
                    </span>
                  </div>
                  <el-select
                    v-if="fieldAuthEnabled && scope.row.isHidden"
                    v-model="scope.row.roleIds"
                    multiple
                    collapse-tags
                    collapse-tags-tooltip
                    size="small"
                    placeholder="选择可见角色（留空=仅管理员）"
                    :disabled="!fieldAuthEnabled"
                    style="width: 100%; margin-top: 4px">
                    <el-option
                      v-for="r in roleOptions"
                      :key="r.roleId"
                      :label="r.roleName"
                      :value="r.roleId" />
                  </el-select>
                </template>
              </el-table-column>
            </el-table>

            <div style="margin-top: 12px; color: #909399; font-size: 13px; display: flex; gap: 16px; align-items: center">
              <span>已映射 <strong style="color: #409eff">{{ mappedOutputCount }}</strong> / {{ outputParamRows.length }} 列</span>
              <span v-if="customOutputCount > 0">
                其中自定义出参 <strong style="color: #e6a23c">{{ customOutputCount }}</strong> 个
              </span>
            </div>

          </template>

          <template v-else>
            <div style="text-align: center; padding: 40px; color: #909399">
              <p>暂无有效的执行结果</p>
            </div>
          </template>

          <el-alert
            title="测试执行是管理员配置视图，不受字段权限影响；实际调用时按登录用户的角色裁剪返回字段。"
            type="info"
            :closable="false"
            show-icon
            style="margin-top: 12px" />

          <!-- 调用结果（应用出参映射） -->
          <el-divider content-position="left">
            <span style="font-weight: 600; color: #303133">调用结果</span>
            <span style="margin-left: 8px; color: #909399; font-size: 12px">已应用出参映射（有映射的列显示出参名，未映射保留原列名）</span>
          </el-divider>

          <template v-if="mappedResultColumns.length > 0">
            <div class="result-table-wrapper">
              <table class="result-table">
                <thead>
                  <tr>
                    <th class="row-num">#</th>
                    <th v-for="(col, index) in mappedResultColumns" :key="index"
                        :class="{ 'col-unmapped': !col.isMapped, 'col-mapped': col.isMapped }"
                        :title="col.isMapped ? `已映射：${col.columnName} → ${col.displayName}` : `未映射：${col.columnName}`">
                      {{ col.displayName }}
                      <el-tag v-if="!col.isMapped" size="small" type="info" effect="plain" style="margin-left: 4px; font-size: 10px">原列</el-tag>
                    </th>
                  </tr>
                </thead>
                <tbody>
                  <tr v-for="(row, rowIdx) in mappedResultRows" :key="rowIdx">
                    <td class="row-num">{{ rowIdx + 1 }}</td>
                    <td v-for="(col, colIdx) in mappedResultColumns" :key="colIdx">
                      {{ row[col.displayName] === null || row[col.displayName] === undefined ? '' : row[col.displayName] }}
                    </td>
                  </tr>
                </tbody>
              </table>
            </div>

            <el-collapse style="margin-top: 16px">
              <el-collapse-item title="JSON 预览" name="json">
                <pre class="json-preview">{{ mappedResultJson }}</pre>
              </el-collapse-item>
            </el-collapse>
          </template>

          <template v-else-if="resultColumns.length > 0">
            <div style="text-align: center; padding: 20px; background: #f5f7fa; border-radius: 4px; color: #909399">
              已执行 SQL 但尚未配置出参映射，请在上方的出参配置区填写映射后查看结果
            </div>
          </template>

          <div v-else style="text-align: center; padding: 20px; background: #f5f7fa; border-radius: 4px; color: #909399">
            请先在步骤3执行 SQL 后查看结果
          </div>

        </div>

        <!-- 底部操作按钮 -->
        <div class="bottom-actions">
          <el-button v-if="activeStep > 0" @click="activeStep--">上一步</el-button>
          <el-button v-if="activeStep < steps.length - 1" type="primary" :disabled="!canNext" @click="handleNext">
            下一步
          </el-button>
          <el-button v-if="activeStep === steps.length - 1" type="primary" @click="handleSave">
            保存配置
          </el-button>
        </div>
      </div>
      </div>

      <!-- 右侧：AI 助手弹窗（默认收起，由右上角固定按钮打开、弹窗内 × 关闭；步骤切换时不跟随跳转、不销毁） -->
      <AiDock v-model:visible="aiVisible" title="数据库配置 AI 助手" :context-prompt="aiContextPrompt"
        context-prompt-first-only skill-type="SQL" scope="bridge" persist-key="bridge-sql-config-ai"
        @turn-done="onAiTurnDone" />
    </div>
  </div>
</template>

<script setup name="BridgeSqlConfig">
import { onBeforeUnmount } from 'vue'
import { CircleCheck, Warning, InfoFilled } from '@element-plus/icons-vue'
import { listSqlConnection } from '@csharp/api/connect/sqlConnection'
import { listSqlConfig, executeSql, getProcParams, addSqlConfig, updateSqlConfig, getSqlFieldRoles } from '@csharp/api/connect/sqlConfig'
import { listGlobalProperties } from '@csharp/api/connect/globalProperties'
import AiDock from '../components/AiDock.vue'
import { useAiConnectorDraft } from './components/useAiConnectorDraft'
import { normalizeSqlDraft, mergeOutputMappings } from './components/aiDraftNormalize'

const { proxy } = getCurrentInstance()
const router = useRouter()
const route = useRoute()

// ============ Bridge 信息 ============
const bridgeId = ref(route.query.id || '')
const bridgeName = ref(route.query.name || '')
const bridgeType = ref(route.query.type || '')
const bridgeDesc = ref(route.query.describe || '')
const existingConfigId = ref(null)
const configChanged = ref(false)
let skipWatch = false

// ============ 步骤定义 ============
const steps = [
  { title: '数据源', desc: '选择连接' },
  { title: '入参', desc: '定义参数' },
  { title: 'SQL 编写', desc: '编辑测试' },
  { title: '出参', desc: '映射结果' }
]
const activeStep = ref(0)

// ============ 右侧 AI 助手（默认收起，由页面右上角固定按钮打开、弹窗内 × 关闭；见 ../components/AiDock.vue） ============
const aiVisible = ref(false)

// AI 上下文：只保留一行「我要配置的连接器id=…，type=…」。
// 它**并入新对话的第一条用户消息**（不再走 systemPrompt，见 AiChatFloat.doAsk），
// 且只带首句（contextPromptFirstOnly）——写成用户原话才会被模型当成本轮指令。
const aiContextPrompt = computed(() =>
  `我要配置的连接器id=${bridgeId.value}，type=${bridgeType.value}。` +
  '请严格按本类型对应的配置技能走「分段询问」：先读技能文档，然后一次只问页面上当前这一段需要的字段，' +
  '写入后等我确认再问下一段；严禁把多段要素（请求地址、请求方法、请求头、请求入参、响应字段等）列成一张清单一次问完。'
)

// ============ AI 草稿：每轮对话后把 AI 写进会话工作区的配置应用到页面（边聊边填） ============
// 草稿顶层键 = stepN（本页 step1=数据源 / step2=入参 / step3=SQL编写 / step4=出参）
const aiDraft = useAiConnectorDraft({
  getBridgeId: () => bridgeId.value,
  onStep: applyAiDraftStep,
  onError: (msg) => proxy.$modal.msgWarning(msg)
})

/** 一轮对话结束：记住会话ID（首轮才有），然后把 AI 刚写的草稿应用进来 */
function onAiTurnDone(payload) {
  aiDraft.setConversation(payload && payload.conversationId)
  aiDraft.sync()
}

/** 把数组或 JSON 字符串统一成数组（AI 两种写法都可能给） */
function asArray(v) {
  if (Array.isArray(v)) return v
  if (typeof v === 'string' && v.trim()) {
    try { return JSON.parse(v) || [] } catch { return [] }
  }
  return []
}

/**
 * 应用某一步的 AI 草稿，并自动跳到该步骤。
 * 草稿字段名与保存接口一致（connectionId / inputParams / sqlText / outputParams），这里直接写进对应状态。
 */
function applyAiDraftStep(stepIndex, payload) {
  try {
    // 新草稿落地 → 撤销上一次还没执行的自动前进（那一跳已经过期了）
    cancelAutoAdvance()
    // AI 写的字段名常与保存接口不一致（path / sql / params / outputs…），先过一层宽容解析；
    // 解析不出来的键是 undefined —— 下面一律"只为显式给出的键赋值"，
    // 否则 `sqlText.value = payload.sqlText || ''` 这类写法会把页面已填内容清空。
    const p = normalizeSqlDraft(stepIndex, payload)

    if (stepIndex === 0) {
      // 数据源 + 入站路径
      if (p.enterPath !== undefined) fillInboundPathFromSaved(p.enterPath)
      if (p.connectionId !== undefined) {
        selectedConnId.value = p.connectionId
        const conn = connList.value.find(c => c.id === p.connectionId)
        if (conn) selectedConn.value = conn
      }
    } else if (stepIndex === 1) {
      // 入参定义
      if (Array.isArray(p.inputParams)) inputParams.value = p.inputParams
    } else if (stepIndex === 2) {
      // SQL 语句
      if (p.sqlType !== undefined) sqlType.value = p.sqlType
      if (p.sqlText !== undefined) sqlText.value = p.sqlText
    } else if (stepIndex === 3) {
      // 出参映射：按列名把 paramName 填到已有结果列上（还没执行过 SQL 时结果列为空，提示用户先执行）
      if (!p.outputParams) return
      if (!outputParamRows.value.length) {
        proxy.$modal.msgWarning('AI 已生成出参映射，但本页还没有执行结果列 —— 请先在第 3 步执行一次 SQL 再回填')
      } else if (!mergeOutputMappings(outputParamRows.value, p.outputParams, 'paramName')) {
        proxy.$modal.msgWarning('AI 给的出参映射没有列名能对上当前结果列，请核对字段名')
      }
    } else {
      return
    }

    activeStep.value = stepIndex

    const title = (steps[stepIndex] || {}).title || ''
    if (needsUserAction(stepIndex)) {
      // 需要用户亲自点「测试 / 保存」的步骤：停在原地，别把按钮翻走
      proxy.$modal.msgSuccess(`AI 已把第 ${stepIndex + 1} 步「${title}」填到页面，请核对后点「${stepIndex === steps.length - 1 ? '保存配置' : '测试执行'}」`)
    } else {
      // 其余步骤填完**留 10 秒**让用户先核对刚填的内容，再自动前进（不用手点「下一步」）
      scheduleAutoAdvance(stepIndex)
      proxy.$modal.msgSuccess(`AI 已填好第 ${stepIndex + 1} 步「${title}」，${AUTO_ADVANCE_DELAY / 1000} 秒后自动跳到第 ${stepIndex + 2} 步`)
    }
  } catch (e) {
    proxy.$modal.msgWarning('应用 AI 配置失败：' + ((e && e.message) || e))
  }
}

/**
 * 该步骤是否必须由用户亲自操作（点「测试」/「保存」）。
 *
 * 本页 4 步：数据源 / 入参 / SQL 编写 / 出参 —— 规律与另外两个配置页一致：
 *   · **倒数第 2 步是「测试」步**（SQL 编写，按钮文案是「测试执行」）；
 *   · **最后一步是「保存」步**（保存按钮 v-if="activeStep === steps.length - 1"）。
 * 填完这两类步骤必须停在原地，否则按钮会被翻走，用户就没机会点了。
 */
function needsUserAction(stepIndex) {
  return stepIndex >= steps.length - 2
}

/**
 * 「自动前进」的等待时长（毫秒）。
 * 不立刻跳是为了留出核对时间 —— 马上翻页的话，用户根本看不到 AI 刚填了什么。
 */
const AUTO_ADVANCE_DELAY = 10000

// 待执行的自动前进定时器（同一时刻只保留一个）
let autoAdvanceTimer = null

/** 撤销待执行的自动前进：用户自己翻过页 / 又有新草稿落地 / 页面卸载时都要撤销 */
function cancelAutoAdvance() {
  if (autoAdvanceTimer) {
    clearTimeout(autoAdvanceTimer)
    autoAdvanceTimer = null
  }
}

/**
 * 延迟把页面推到下一步。
 * 等待期内用户若已自己翻页（activeStep 不再是 fromStep），就放弃这一跳 ——
 * 否则会把用户已经翻走的页面硬拽回来。
 */
function scheduleAutoAdvance(fromStep) {
  cancelAutoAdvance()
  autoAdvanceTimer = setTimeout(() => {
    autoAdvanceTimer = null
    if (activeStep.value !== fromStep) return
    activeStep.value = fromStep + 1
    proxy.$modal.msgSuccess(`已自动跳到第 ${fromStep + 2} 步「${(steps[fromStep + 1] || {}).title || ''}」`)
  }, AUTO_ADVANCE_DELAY)
}

// 页面卸载时清掉定时器，避免在已销毁的组件上触发跳转与提示
onBeforeUnmount(cancelAutoAdvance)

const canNext = computed(() => {
  if (activeStep.value === 0) return !!selectedConnId.value && !!inboundPathSuffix.value.trim()
  return true
})

function goBack() {
  router.back()
}

// ============ 步骤1：数据源 ============
const connLoading = ref(false)
const connList = ref([])
const selectedConnId = ref(null)
const selectedConn = ref(null)

// 调用接口配置（入站）：固定前缀 /api 只做展示，自定义段（含开头 /）写入连接器主表 url
const INBOUND_URL_PREFIX = '/api'
// 入站自定义路径（含开头 /）——输入框内容即落库内容
const inboundPathSuffix = ref('')

// 默认入站路径 /{连接器ID}（完整地址 = /api + 该段）；用户可自行改成别的路径
function autoFillInboundPath() {
  inboundPathSuffix.value = bridgeId.value ? '/' + bridgeId.value : ''
}

// 输入未以 / 开头时自动补全（失焦时在输入框内补齐）
function normalizeInboundPath() {
  const v = (inboundPathSuffix.value || '').trim()
  inboundPathSuffix.value = v && !v.startsWith('/') ? '/' + v : v
}

// 回填已保存的入站路径（库里只存 /api 之后的自定义段）；没有保存过则默认 /{连接器ID}
function fillInboundPathFromSaved(saved) {
  const v = (saved || '').trim()
  if (!v) {
    autoFillInboundPath()
    return
  }
  inboundPathSuffix.value = v
  normalizeInboundPath()
}

const inbound = reactive({
  method: 'POST',
  contentType: 'application/json'
})

// 入站接口完整地址（展示用）= 固定前缀 /api + 自定义路径
const inboundUrl = computed(() => INBOUND_URL_PREFIX + (inboundPathSuffix.value || '').trim())
const inboundMethodTag = computed(() => {
  const map = { GET: 'success', POST: 'primary', PUT: 'warning', DELETE: 'danger', PATCH: 'info' }
  return map[inbound.method] || 'info'
})

// 必填拦截：空路径不允许进入下一步
function validateInboundPathSuffix() {
  if (!(inboundPathSuffix.value || '').trim()) {
    proxy.$modal.msgError('请填写接口路径')
    return false
  }
  return true
}

function handleNext() {
  if (activeStep.value === 0 && !validateInboundPathSuffix()) return
  activeStep.value++
}

async function loadConnections() {
  connLoading.value = true
  try {
    const resp = await listSqlConnection({ pageNum: 1, pageSize: 100 })
    connList.value = resp.data?.result ?? resp.data?.rows ?? []
  } catch (e) { proxy.$modal.msgError('加载数据源失败') }
  connLoading.value = false
}

function handleConnSelect(row) {
  selectedConn.value = row
  selectedConnId.value = row?.id ?? null
}

// ============ 步骤2：入参 ============
const inputParams = ref([])
const globalPropertiesList = ref([])

async function loadGlobalProperties() {
  try {
    const res = await listGlobalProperties({ pageNum: 1, pageSize: 1000 })
    globalPropertiesList.value = res.data?.result || res.data?.rows || res.data || []
  } catch (e) {
    // 加载失败忽略，下拉无选项
  }
}

function addInputParam() {
  inputParams.value.push({
    name: '',
    type: 'string',
    defaultValue: '',
    placeholder: '',
    description: '',
    _insertGlobal: ''
  })
}

function insertVarToDefault(row, varName) {
  row.defaultValue = (row.defaultValue || '') + varName
  row._insertGlobal = ''
}

function removeInputParam(index) {
  inputParams.value.splice(index, 1)
}

// ============ 步骤3：SQL 编写与执行 ============
const sqlType = ref('sql')
const sqlText = ref('')
const executing = ref(false)
const executed = ref(false)
// 测试后回滚（事务保护）：真实执行校验语句但立即回滚，防止测试数据污染数据库
const rollbackAfter = ref(true)
const executeSuccess = ref(false)
const executeResultMsg = ref('')
const resultColumns = ref([])
const resultRows = ref([])

// 步骤3 执行结果 JSON 预览
const resultJson = computed(() => {
  if (!resultColumns.value.length) return ''
  const data = resultRows.value.map(row => {
    const obj = {}
    resultColumns.value.forEach((col, i) => {
      obj[col] = row[i]
    })
    return obj
  })
  return JSON.stringify(data, null, 2)
})

function onSqlTypeChange() {
  executed.value = false
}

// ============ 存储过程：获取入参并回填步骤2 ============
const procLoading = ref(false)

async function handleFetchProcParams() {
  if (!selectedConnId.value) { proxy.$modal.msgWarning('请先在步骤1中选择数据源'); return }
  // 只取第一个单词作为过程名，兼容误带行内参数的写法
  const procName = sqlText.value.trim().split(/\s+/)[0]
  if (!procName) { proxy.$modal.msgWarning('请先输入存储过程名称'); return }

  procLoading.value = true
  try {
    const resp = await getProcParams({ connectionId: selectedConnId.value, procName })
    const list = resp.data ?? []
    let added = 0, updated = 0
    list.forEach(p => {
      const exist = inputParams.value.find(row => row.name === p.name)
      if (exist) {
        // 同名参数：刷新类型/占位符，保留用户已填的默认值和描述
        exist.type = p.type
        exist.placeholder = p.placeholder
        updated++
      } else {
        inputParams.value.push({ ...p, defaultValue: '', description: '' })
        added++
      }
    })
    proxy.$modal.msgSuccess(`获取成功：新增 ${added} 个参数，更新 ${updated} 个参数`)
  } catch (e) {
    proxy.$modal.msgError('获取失败：' + (e.message || '网络错误'))
  } finally {
    procLoading.value = false
  }
}

function insertPlaceholder(text) {
  sqlText.value += ' ' + text
}


async function handleExecute() {
  if (!sqlText.value.trim()) { proxy.$modal.msgWarning('请输入 SQL 语句或存储过程'); return }
  if (!selectedConnId.value) { proxy.$modal.msgWarning('请先在步骤1中选择数据源'); return }

  executing.value = true; executed.value = false
  try {
    const params = inputParams.value
      .filter(p => p.name)
      .map(p => ({
        name: p.name,
        type: p.type,
        exampleValue: p.defaultValue,
        placeholder: p.placeholder || '@' + p.name,
        description: p.description || ''
      }))

    const resp = await executeSql({
      bridgeId: Number(bridgeId.value),
      connectionId: selectedConnId.value,
      sqlType: sqlType.value,
      sqlText: sqlText.value,
      params: params,
      rollbackAfter: rollbackAfter.value
    })

    const result = resp.data.result ?? resp.data
    executed.value = true

    if (result.success) {
      executeSuccess.value = true
      configChanged.value = false
      resultColumns.value = result.columns?.map(c => c.columnName) ?? []
      resultRows.value = (result.rows ?? []).map(row => {
        const rowKeys = Object.keys(row)
        return result.columns.map(c => {
          const matchedKey = rowKeys.find(k => k.toLowerCase() === c.columnName.toLowerCase())
          return matchedKey !== undefined ? row[matchedKey] : undefined
        })
      })
      if (result.affectedRows != null) {
        // INSERT/UPDATE 等非查询语句：无结果集，显示受影响行数；事务保护下附带表数据变化预览
        const rollbackTip = rollbackAfter.value ? '，事务保护：已回滚，未实际写入' : ''
        const previewTip = (result.columns?.length ?? 0) > 0 ? '，下表为事务内的数据变化预览' : ''
        executeResultMsg.value = `SQL 执行成功，影响 ${result.affectedRows} 行${rollbackTip}${previewTip}（数据源：${selectedConn.value?.name || '未知'}）`
      } else {
        executeResultMsg.value = `SQL 执行成功，查询到 ${result.total} 条记录（数据源：${selectedConn.value?.name || '未知'}）`
      }
      buildOutputParamRows(result.columns, result.rows)
      // 把执行结果交给 AI（写进会话工作区）—— 第 4 段生成出参映射时 AI 会用 workspace_get 读它。
      // 行数截前 20 行，避免大结果集把工作区撑爆
      aiDraft.uploadTestResult({
        columns: result.columns || [],
        rows: (result.rows || []).slice(0, 20),
        total: result.total
      })
    } else {
      executeSuccess.value = false
      executeResultMsg.value = '执行失败：' + (result.message || '未知错误')
      resultColumns.value = []; resultRows.value = []
    }
  } catch (e) {
    executing.value = false; executed.value = true
    executeSuccess.value = false
    executeResultMsg.value = '执行请求失败：' + (e.message || '网络错误')
    resultColumns.value = []; resultRows.value = []
    return
  }
  executing.value = false
}

// ============ 步骤4：出参 ============
const outputParamRows = ref([])

// 字段级权限：新连接器默认开启（所有字段先隐藏）；存量连接器按接口返回值回填（默认关闭）
const fieldAuthEnabled = ref(true)
const roleOptions = ref([])

// 是否存在隐藏字段 / 是否已经给某个隐藏字段配了可见角色；用于提示“当前仅管理员可见”
const hasHiddenFields = computed(() => outputParamRows.value.some(r => r.isHidden))
const hasAnyRoleConfigured = computed(() =>
  outputParamRows.value.some(r => r.isHidden && Array.isArray(r.roleIds) && r.roleIds.length > 0)
)

async function loadRoles() {
  try {
    const res = await getSqlFieldRoles()
    roleOptions.value = res.data?.result ?? res.data ?? []
  } catch (e) {
    roleOptions.value = []
  }
}

// 从“关闭”切到“开启”时，按需求默认全隐藏（重新开放需要逐字段勾角色）
watch(fieldAuthEnabled, (val, old) => {
  if (val && !old) {
    outputParamRows.value.forEach(r => {
      r.isHidden = true
      r.roleIds = []
    })
  }
})

// 入参选项 computed（避免模板里每次渲染都 filter）
const inputParamOptions = computed(() => {
  return inputParams.value.filter(p => p.name)
})

// 获取每行的下拉选项：入参列表 + 当前行已有的自定义出参名（解决回显问题）
function getRowOptions(row) {
  const options = [...inputParamOptions.value]
  // 当前行有值，且不在入参列表中 → 说明是自定义出参名，加入选项以便回显
  if (row.paramName && !options.find(p => p.name === row.paramName)) {
    options.push({ name: row.paramName })
  }
  return options
}

// 根据 paramName 查找对应的入参（找不到说明是自定义出参名）
function getMappedInputParam(paramName) {
  if (!paramName) return null
  return inputParams.value.find(p => p.name === paramName) || null
}

const mappedOutputCount = computed(() => {
  return outputParamRows.value.filter(r => r.paramName).length
})

// 统计自定义出参名数量
const customOutputCount = computed(() => {
  return outputParamRows.value.filter(r => r.paramName && !getMappedInputParam(r.paramName)).length
})

// ============ 映射后的结果预览 ============
// 映射后的列定义（所有列都展示：已映射显示 paramName，未映射保留原始 columnName）
const mappedResultColumns = computed(() => {
  return outputParamRows.value.map(r => ({
    displayName: r.paramName || r.columnName,  // 表头显示名
    columnName: r.columnName,                  // 原始列名（用于定位数据）
    isMapped: !!r.paramName                    // 是否已映射
  }))
})

// columnName → resultColumns index 映射，用于快速定位原始数据列位置
const columnIndexMap = computed(() => {
  const map = {}
  resultColumns.value.forEach((col, idx) => { map[col] = idx })
  return map
})

// 映射后的结果行（所有列都保留，已映射列名替换为出参名，未映射保留原列名）
const mappedResultRows = computed(() => {
  if (mappedResultColumns.value.length === 0) return []
  const mappedRows = []
  for (const row of resultRows.value) {
    const mappedRow = {}
    mappedResultColumns.value.forEach(col => {
      const idx = columnIndexMap.value[col.columnName]
      mappedRow[col.displayName] = idx !== undefined ? row[idx] : null
    })
    mappedRows.push(mappedRow)
  }
  return mappedRows
})

// 映射结果的 JSON 预览
const mappedResultJson = computed(() => {
  if (mappedResultRows.value.length === 0) return ''
  return JSON.stringify(mappedResultRows.value, null, 2)
})

function buildOutputParamRows(columns, rows) {
  if (!columns || columns.length === 0) { outputParamRows.value = []; return }
  const firstRow = rows?.[0] ?? {}

  // 保留已有配置（按原始列名匹配）：映射名、隐藏开关、可见角色都不能在重新执行 SQL 后丢失
  const oldByColumn = {}
  outputParamRows.value.forEach(r => {
    if (r.columnName) {
      oldByColumn[String(r.columnName).toLowerCase()] = {
        paramName: r.paramName,
        isHidden: r.isHidden,
        roleIds: r.roleIds || []
      }
    }
  })

  outputParamRows.value = columns.map(col => {
    const old = oldByColumn[String(col.columnName).toLowerCase()]
    return {
      columnName: col.columnName,
      dataType: col.dataType || 'string',
      exampleValue: col.exampleValue ?? firstRow[col.columnName],
      paramName: old?.paramName || '',
      // 新列：字段权限开启时默认隐藏；关闭时默认可见
      isHidden: old ? old.isHidden : fieldAuthEnabled.value,
      roleIds: old?.roleIds || []
    }
  })
}

// ============ 保存 ============
async function handleSave() {
if (!validateInboundPathSuffix()) return
  // output_params 只保留原有字段，字段权限单独放 fieldPermissions，避免污染出参 JSON
  const outputParamsToSave = outputParamRows.value.map(row => ({
    columnName: row.columnName,
    dataType: row.dataType,
    exampleValue: row.exampleValue ?? null,
    paramName: row.paramName || ''
  }))
  const fieldPermissionsToSave = outputParamRows.value.map(row => ({
    columnName: row.columnName,
    isHidden: !!row.isHidden,
    roleIds: Array.isArray(row.roleIds) ? row.roleIds : []
  }))
  const data = {
    bridgeId: Number(bridgeId.value),
    connectionId: selectedConnId.value,
    sqlType: sqlType.value,
    sqlText: sqlText.value,
    inputParams: JSON.stringify(inputParams.value.filter(p => p.name)),
    outputParams: JSON.stringify(outputParamsToSave),
    fieldAuthEnabled: fieldAuthEnabled.value,
    fieldPermissions: fieldPermissionsToSave,
    // 入站接口路径：只提交输入框内容（/api 之后的自定义段，含开头 /），前缀 /api 由运行期拼接
    enterPath: (inboundPathSuffix.value || '').trim()
  }
const configId = existingConfigId.value
  try {
    if (configId) {
      data.id = Number(configId)
      await updateSqlConfig(data)
    } else {
      await addSqlConfig(data)
    }
    proxy.$modal.msgSuccess('保存成功')
    router.back()
  } catch (e) {
    proxy.$modal.msgError('保存失败：' + (e.message || ''))
  }
}
// 加载已有配置，有则回填表单
async function loadExistingConfig() {
  if (!bridgeId.value) return
  try {
    const resp = await listSqlConfig({ bridgeId: bridgeId.value, pageNum: 1, pageSize: 1 })
    const rows = resp.data?.result ?? resp.data?.rows ?? []
    if (rows.length === 0) return  // 没有配置，新建模式

    const config = rows[0]
    existingConfigId.value = config.id

    // 回填已保存的入站路径（只存 /api 之后的自定义段）；没有保存过则默认 /{连接器ID}
    fillInboundPathFromSaved(config.enterPath)

    // 步骤1：回填数据源
    selectedConnId.value = config.connectionId
    const conn = connList.value.find(c => c.id === config.connectionId)
    if (conn) selectedConn.value = conn

    // 步骤2：回填入参
    if (config.inputParams) {
      try { inputParams.value = JSON.parse(config.inputParams) || [] } catch { }
    }

    // 步骤3：回填 SQL
    sqlType.value = config.sqlType || 'sql'
    sqlText.value = config.sqlText || ''

    // 步骤4：回填出参映射与字段权限
    const savedMappings = {}
    if (config.outputParams) {
      try {
        const saved = JSON.parse(config.outputParams) || []
        saved.forEach(r => {
          if (r.columnName) savedMappings[String(r.columnName).toLowerCase()] = r.paramName
        })
      } catch { }
    }

    // 字段权限开关：存量连接器后端返回 0/false，保持原行为；新连接器为 1/true
    fieldAuthEnabled.value = config.fieldAuthEnabled === true || config.fieldAuthEnabled === 1

    const savedPerms = {}
    ;(config.fieldPermissions || []).forEach(p => {
      if (!p || !p.columnName) return
      savedPerms[String(p.columnName).toLowerCase()] = {
        isHidden: p.isHidden === true || p.isHidden === 1,
        roleIds: Array.isArray(p.roleIds) ? p.roleIds : []
      }
    })

    // 用已保存的配置自动执行一次，拿到全部列2（事务保护：回填预览不实际写入）
    const execResp = await executeSql({
      bridgeId: Number(bridgeId.value),
      connectionId: config.connectionId,
      sqlType: config.sqlType || 'sql',
      sqlText: config.sqlText || '',
      rollbackAfter: true,
      params: (JSON.parse(config.inputParams || '[]')).filter(p => p.name).map(p => ({
        name: p.name, type: p.type, exampleValue: p.defaultValue,
        placeholder: p.placeholder || '@' + p.name, description: p.description || ''
      }))
    })
    const execResult = execResp.data.result ?? execResp.data
    if (execResult.success) {
      // 填回 resultColumns 和 resultRows，供步骤4映射预览使用
      resultColumns.value = execResult.columns?.map(c => c.columnName) ?? []
      resultRows.value = (execResult.rows ?? []).map(row => {
        const rowKeys = Object.keys(row)
        return (execResult.columns || []).map(c => {
          const matchedKey = rowKeys.find(k => k.toLowerCase() === c.columnName.toLowerCase())
          return matchedKey !== undefined ? row[matchedKey] : undefined
        })
      })
      executeSuccess.value = true

      // 构建全部列，回填保存的 paramName 与字段权限
      outputParamRows.value = (execResult.columns || []).map(col => {
        const key = String(col.columnName).toLowerCase()
        const perm = savedPerms[key]
        return {
          columnName: col.columnName,
          dataType: col.dataType || 'string',
          exampleValue: col.exampleValue,
          paramName: savedMappings[key] || '',
          // 没有权限行时：开启字段权限 → 默认隐藏；关闭 → 默认可见
          isHidden: perm ? perm.isHidden : fieldAuthEnabled.value,
          roleIds: perm ? perm.roleIds : []
        }
      })
    }
    configChanged.value = false
    executed.value = false  // 不展示步骤3的执行结果区域，只在步骤4用
  } catch (e) { /* 加载失败按新建处理 */ }
}


// ============ 监听步骤变化 ============
// function setupWatchers() {
//   watch([selectedConnId, sqlType, sqlText], () => {
//     if (skipWatch) return
//     configChanged.value = true
//     executed.value = false
//   })

//   watch(inputParams, () => {
//     if (skipWatch) return
//     configChanged.value = true
//     executed.value = false
//   }, { deep: true })
// }
// ============ 监听步骤变化 ============
function setupWatchers() {
  // 步骤1 变了 → 只标记 changed，不清空后续步骤
  watch(selectedConnId, () => {
    if (skipWatch) return
    configChanged.value = true
    executed.value = false
  })

  // 步骤2 变了 → 只标记 changed，不清空步骤3
  watch(inputParams, () => {
    if (skipWatch) return
    configChanged.value = true
    executed.value = false
  }, { deep: true })

  // 步骤3 内部变化 → 只标记 changed
  watch([sqlType, sqlText], () => {
    if (skipWatch) return
    configChanged.value = true
    executed.value = false
  })
}


// ============ 初始化 ============
;(async () => {
  await loadConnections()
  await loadGlobalProperties()
  await loadRoles()
  await loadExistingConfig()
  setupWatchers()
})()
</script>

<style scoped>
/* 页面 + AI 助手 外层布局：原页面在左，AI 常驻在右 */
.page-with-ai {
  display: flex;
  gap: 16px;
  align-items: stretch;
}


/* 右侧 AI 助手箱体样式见 ../components/AiDock.vue */
.config-layout {
  flex: 1;
  min-width: 0;
  display: flex;
  gap: 20px;
  min-height: 500px;
}

.left-steps {
  width: 180px;
  flex-shrink: 0;
  border-right: 1px solid #e4e7ed;
  padding-right: 16px;
}

.step-item {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 14px 12px;
  border-radius: 8px;
  cursor: pointer;
  transition: all 0.2s;
  margin-bottom: 4px;
}

.step-item:hover { background: #f5f7fa; }
.step-item.active { background: #ecf5ff; border: 1px solid #409eff; }
.step-item.completed { opacity: 0.7; }

.step-icon {
  width: 28px; height: 28px;
  border-radius: 50%;
  display: flex; align-items: center; justify-content: center;
  font-size: 13px; font-weight: 600; flex-shrink: 0;
  background: #e4e7ed; color: #606266;
  transition: all 0.2s;
}

.step-item.active .step-icon { background: #409eff; color: #fff; }
.step-item.completed .step-icon { background: #67c23a; color: #fff; }

.step-info { line-height: 1.4; }
.step-title { font-size: 14px; font-weight: 500; color: #303133; }
.step-desc { font-size: 12px; color: #909399; margin-top: 2px; }

.right-content {
  flex: 1; min-width: 0;
  display: flex; flex-direction: column;
}

.bottom-actions {
  margin-top: auto; padding-top: 20px;
  display: flex; justify-content: flex-end; gap: 12px;
  border-top: 1px solid #e4e7ed;
}

/* 字段权限配置条 */
.field-auth-bar {
  display: flex;
  align-items: center;
  gap: 12px;
  flex-wrap: wrap;
  padding: 10px 12px;
  margin-bottom: 12px;
  background: #f5f7fa;
  border-radius: 4px;
}
.field-auth-title {
  font-weight: 600;
  color: #303133;
}
.field-auth-hint {
  color: #909399;
  font-size: 12px;
}

.param-preview {
  background: #f5f7fa; border: 1px solid #e4e7ed;
  border-radius: 6px; padding: 10px 14px;
  display: flex; flex-wrap: wrap; gap: 8px;
}

.param-preview-item { display: flex; align-items: center; gap: 4px; font-size: 13px; }
.param-key { color: #409eff; font-weight: 500; font-family: monospace; }
.param-arrow { color: #c0c4cc; }
.param-value { color: #e6a23c; font-family: monospace; }
.param-type { color: #909399; font-size: 12px; }

.result-table-wrapper { max-height: 300px; overflow: auto; border: 1px solid #e4e7ed; border-radius: 4px; }
.result-table { width: 100%; border-collapse: collapse; font-size: 13px; }
.result-table th, .result-table td {
  padding: 8px 12px; border-bottom: 1px solid #ebeef5;
  border-right: 1px solid #ebeef5; text-align: left; white-space: nowrap;
}
.result-table th { background: #f5f7fa; font-weight: 500; }
.result-table .row-num { width: 40px; text-align: center; color: #909399; background: #fafafa; }
.result-table tbody tr:hover { background: #f5f7fa; }

/* 已映射列：蓝色字头 */
.result-table th.col-mapped {
  color: #409eff;
  background: #ecf5ff;
  border-bottom-color: #c6e2ff;
}
/* 未映射列：灰色字头，提示用户该列未配置出参 */
.result-table th.col-unmapped {
  color: #909399;
  background: #fafafa;
  font-style: italic;
  font-weight: 400;
}

.json-preview {
  background: #1e1e1e; color: #d4d4d4; padding: 16px;
  border-radius: 4px; overflow-x: auto; font-size: 13px;
  line-height: 1.6; margin: 0; max-height: 400px; overflow-y: auto;
}

/* ============ 调用接口预览卡片 ============ */
.config-form { max-width: 900px; }
.form-tip { font-size: 12px; color: #909399; margin-top: 4px; }
.form-tip.warn { color: #e6a23c; }
.api-preview-card {
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 8px;
  padding: 16px;
}
.api-preview-title {
  font-size: 13px; color: #909399; margin-bottom: 8px;
}
.api-preview-url {
  display: flex; align-items: center; gap: 10px;
  font-family: monospace; font-size: 14px;
}
.api-url-text { color: #303133; word-break: break-all; }
.api-preview-params {
  margin-top: 10px; display: flex; align-items: center; flex-wrap: wrap; gap: 4px;
}
.params-label { font-size: 13px; color: #909399; margin-right: 4px; }

/* 校验错误红框 */
.input-error :deep(.el-input__wrapper) {
  box-shadow: 0 0 0 1px #f56c6c inset;
}
</style>
