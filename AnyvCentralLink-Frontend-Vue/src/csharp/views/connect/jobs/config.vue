<template>
  <div class="job-config-container">
    <!-- 顶部 Job 信息栏 -->
    <div class="job-info-bar">
      <el-page-header @back="handleBack" :content="pageTitle">
        <template #icon>
          <el-icon><Timer /></el-icon>
        </template>
      </el-page-header>
      <div class="job-meta">
        <span class="meta-item">
          <el-tag type="primary" effect="plain" size="small">名称</el-tag>
          {{ jobInfo.name }}
        </span>
        <span class="meta-item" v-if="jobInfo.type">
          <el-tag type="success" effect="plain" size="small">类型</el-tag>
          {{ jobInfo.type }}
        </span>
        <span class="meta-item" v-if="jobInfo.describe">
          <el-tag type="info" effect="plain" size="small">描述</el-tag>
          {{ jobInfo.describe }}
        </span>
      </div>
    </div>

    <!-- 主体：左侧步骤 + 右侧配置 -->
    <div class="config-body">
      <!-- 左侧步骤导航 -->
      <div class="step-sidebar">
        <div class="step-nav-title">配置步骤</div>
        <div
          v-for="(step, index) in steps"
          :key="index"
          class="step-nav-item"
          :class="{
            'is-active': currentStep === index,
            'is-done': savedSteps.has(index) && currentStep !== index,
            'is-locked': index > 0 && !savedSteps.has(index - 1),
            'is-clickable': !(index > 0 && !savedSteps.has(index - 1))
          }"
          @click="handleStepClick(index)"
        >
          <div class="step-indicator">
            <span v-if="savedSteps.has(index) && currentStep !== index" class="step-check">
              <el-icon><CircleCheck /></el-icon>
            </span>
            <span v-else class="step-num">{{ index + 1 }}</span>
          </div>
          <div class="step-info">
            <div class="step-info-title">{{ step.title }}</div>
            <div class="step-info-desc">
              <span v-if="savedSteps.has(index)" class="saved-badge">已保存</span>
              <span v-else class="unsaved-badge">未保存</span>
            </div>
          </div>
        </div>
      </div>

      <!-- 右侧配置内容区 -->
      <div class="step-content">
        <!-- 步骤1：任务配置 -->
        <div v-show="currentStep === 0" class="step-panel">
          <h3 class="step-panel-title">
            <el-icon><Timer /></el-icon>
            步骤1：任务配置
          </h3>
          <el-divider />

          <el-form :model="step1Data" label-width="120px" class="config-form">
            <!-- 定时设置 -->
            <el-divider content-position="left">
              <el-icon><Clock /></el-icon>
              <span style="margin-left: 4px">定时设置</span>
            </el-divider>

            <el-form-item label="执行频率">
              <el-select v-model="step1Data.scheduleMode" style="width: 140px">
                <el-option label="按分钟执行" value="interval" />
                <el-option label="每小时执行" value="hourly" />
                <el-option label="按天执行" value="daily" />
                <el-option label="按周执行" value="weekly" />
                <el-option label="按月执行" value="monthly" />
              </el-select>
              <template v-if="step1Data.scheduleMode === 'interval'">
                <span class="sch-label">每隔</span>
                <el-input-number v-model="step1Data.scheduleInterval" :min="1" :max="1440" :step="1" style="width: 150px" />
                <span class="sch-label">分钟执行一次</span>
              </template>              <template v-else-if="step1Data.scheduleMode === 'hourly'">
                <span class="sch-label">每小时第</span>
                <el-input-number v-model="step1Data.scheduleMinute" :min="0" :max="59" :step="1" style="width: 140px" />
                <span class="sch-label">分执行</span>
              </template>
              <template v-else-if="step1Data.scheduleMode === 'weekly'">
                <span class="sch-label">每周</span>
                <el-select v-model="step1Data.scheduleWeek" style="width: 100px">
                  <el-option v-for="d in WEEK_DAY_OPTIONS" :key="d.value" :label="d.label" :value="d.value" />
                </el-select>
                <el-input-number v-model="step1Data.scheduleHour" :min="0" :max="23" :step="1" style="width: 140px" />
                <span class="sch-label">点</span>
                <el-input-number v-model="step1Data.scheduleMinute" :min="0" :max="59" :step="1" style="width: 140px" />
                <span class="sch-label">分执行</span>
              </template>
              <template v-else-if="step1Data.scheduleMode === 'monthly'">
                <span class="sch-label">每月</span>
                <el-select v-model="step1Data.scheduleDay" style="width: 100px">
                  <el-option v-for="d in MONTH_DAY_OPTIONS" :key="d.value" :label="d.label" :value="d.value" />
                </el-select>
                <el-input-number v-model="step1Data.scheduleHour" :min="0" :max="23" :step="1" style="width: 140px" />
                <span class="sch-label">点</span>
                <el-input-number v-model="step1Data.scheduleMinute" :min="0" :max="59" :step="1" style="width: 140px" />
                <span class="sch-label">分执行</span>
              </template>
              <template v-else-if="step1Data.scheduleMode === 'daily'">
                <span class="sch-label">每天</span>
                <el-input-number v-model="step1Data.scheduleHour" :min="0" :max="23" :step="1" style="width: 140px" />
                <span class="sch-label">点</span>
                <el-input-number v-model="step1Data.scheduleMinute" :min="0" :max="59" :step="1" style="width: 140px" />
                <span class="sch-label">分执行</span>
              </template>
              <span style="margin-left: 10px; color: #909399; font-size: 12px">{{ schedulePreview }}</span>
            </el-form-item>
            <!-- 按月执行选 29/30/31 号时的提醒：没有该日期的月份会被 Quartz 直接跳过，
                 避免用户以为"每月 31 号"会每月都跑 -->
            <el-form-item v-if="step1Data.scheduleMode === 'monthly' && step1Data.scheduleDay > 28">
              <el-alert :title="MONTH_DAY_SKIP_HINT" type="warning" :closable="false" show-icon />
            </el-form-item>
            <!-- 间隔非法提示：Quartz 的「分」字段步进上限是 59，60~1439 之间非 60 整数倍
                 无法用 Cron 表达，这里明确拦住，避免存成永远不会触发的任务 -->
            <el-form-item v-if="scheduleIntervalError">
              <el-alert :title="scheduleIntervalError" type="error" :closable="false" show-icon />
            </el-form-item>

            <!-- HTTP 请求配置 -->
            <template v-if="type === 'HTTP'">
            <el-divider content-position="left">
              <el-icon><Link /></el-icon>
              <span style="margin-left: 4px">HTTP 请求</span>
            </el-divider>

            <el-form-item label="请求方法" prop="httpMethod">
              <el-select v-model="httpMethod" style="width: 140px">
                <el-option label="GET" value="GET" />
                <el-option label="POST" value="POST" />
                <el-option label="PUT" value="PUT" />
                <el-option label="DELETE" value="DELETE" />
              </el-select>
            </el-form-item>

            <el-form-item label="请求地址" prop="httpUrl">
              <el-input
                v-model="httpUrl"
                placeholder="请输入 HTTP 接口地址，如 https://api.example.com/notify"
                style="width: 560px"
              />
            </el-form-item>

            <!-- 请求头 -->
            <el-divider content-position="left">
              <el-icon><Document /></el-icon>
              <span style="margin-left: 4px">请求头</span>
            </el-divider>

            <el-form-item label="Headers">
              <div class="kv-list">
                <div class="kv-row" v-for="(h, idx) in headers" :key="idx">
                  <el-input v-model="h.key" placeholder="Header 名称" style="width: 220px" />
                  <span style="margin: 0 8px; color: #909399">:</span>
                  <el-input v-model="h.value" placeholder="Header 值" style="width: 320px" />
                  <el-button
                    type="danger"
                    link
                    :icon="Delete"
                    style="margin-left: 8px"
                    @click="removeHeader(idx)"
                  />
                </div>
                <el-button type="primary" plain :icon="Plus" @click="addHeader">新增请求头</el-button>
              </div>
              <div style="margin-top: 6px; color: #909399; font-size: 12px">
                请求头将以 JSON 格式（{ "key": "value" }）随配置一同保存到后端
              </div>
            </el-form-item>

            <!-- 请求参数 -->
            <el-divider content-position="left">
              <el-icon><List /></el-icon>
              <span style="margin-left: 4px">请求参数</span>
            </el-divider>

            <el-form-item label="Body(入参)">
              <div class="output-config-block">
                <div class="json-tools" style="margin-bottom: 12px">
                  <el-button size="small" :icon="Upload" @click="openImportDialog('step1')">导入 JSON</el-button>
                  <el-button size="small" :icon="Download" @click="exportJson">导出 JSON</el-button>
                  <el-button size="small" :icon="MagicStick" @click="formatJson">格式化</el-button>
                </div>

                <InputParamListEditor v-model="inputParamList" />

                <div v-if="jsonError" class="json-error">
                  {{ jsonError }}
                </div>
              </div>
            </el-form-item>

            <!-- 其他设置 -->
            <el-divider content-position="left">
              <el-icon><Setting /></el-icon>
              <span style="margin-left: 4px">其他设置</span>
            </el-divider>

            <el-form-item label="执行方式" prop="type">
              <el-input v-model="type" style="width: 200px" disabled />
              <span style="margin-left: 10px; color: #909399; font-size: 12px">
                <template v-if="type === 'FLOW'">连接流：选择一条连接流并按设定时间自动执行</template>
                <template v-else>HTTP 模式固定为 HTTP</template>
              </span>
            </el-form-item>
            </template>

            <!-- 连接流配置（FLOW） -->
            <template v-else-if="type === 'FLOW'">
              <el-divider content-position="left">
                <el-icon><Link /></el-icon>
                <span style="margin-left: 4px">连接流配置</span>
              </el-divider>

              <el-form-item label="选择连接流" prop="id">
                <el-select
                  v-model="id"
                  filterable
                  placeholder="请选择要执行的连接流"
                  style="width: 480px"
                  :loading="streamLoading"
                  @focus="loadStreamOptions"
                >
                  <el-option v-for="s in streamOptions" :key="s.id" :label="s.name" :value="s.id" />
                </el-select>
                <span style="margin-left: 10px; color: #909399; font-size: 12px">
                  选择一条已配置好的连接流，到点后自动调用执行
                </span>
              </el-form-item>

              <!-- 入参 -->
              <el-divider content-position="left">
                <el-icon><List /></el-icon>
                <span style="margin-left: 4px">入参（传给连接流的变量）</span>
              </el-divider>
              <el-form-item label="入参">
                <div class="output-config-block">
                  <div class="json-tools" style="margin-bottom: 12px">
                    <el-button size="small" :icon="Upload" @click="openImportDialog('step1')">导入 JSON</el-button>
                    <el-button size="small" :icon="Download" @click="exportJson">导出 JSON</el-button>
                    <el-button size="small" :icon="MagicStick" @click="formatJson">格式化</el-button>
                  </div>
                  <InputParamListEditor v-model="inputParamList" />
                  <div v-if="jsonError" class="json-error">{{ jsonError }}</div>
                </div>
              </el-form-item>
            </template>

            <el-form-item label="启用状态" prop="isOnline">
              <el-switch v-model="isOnline" active-text="启用" inactive-text="停用" />
            </el-form-item>
          </el-form>

          <div class="step-footer">
            <el-button type="primary" :icon="Check" @click="saveStep(0)" :loading="savingStep === 0 || autoFillLoading">
              保存步骤1（自动解析响应→出参）
            </el-button>
            <el-button v-if="type === 'HTTP'" type="success" plain :icon="Connection" @click="testConnect" :loading="testing">
              测试联通
            </el-button>
            <span v-if="type === 'HTTP'" style="margin-left: 8px; color: #909399; font-size: 12px">
              用当前地址、请求头与 Body 真实发送一次请求（类似 Postman）
            </span>
          </div>
        </div>

        <!-- 步骤2：响应存储配置 -->
        <div v-show="currentStep === 1" class="step-panel">
          <h3 class="step-panel-title">
            <el-icon><FolderOpened /></el-icon>
            步骤2：响应存储配置
          </h3>
          <el-divider />

          <el-alert
            title="执行返回的结果将存储到选定的 GlobalProperties 数据中。请配置出参并从出参中选择需要存储的字段，再选择存储目标。"
            type="info"
            :closable="false"
            show-icon
            style="margin-bottom: 16px"
          />

          <el-form :model="step2Data" label-width="120px" class="config-form">
            <!-- 出参配置 -->
            <el-divider content-position="left">
              <el-icon><List /></el-icon>
              <span style="margin-left: 4px">出参配置</span>
            </el-divider>

            <div class="output-config-block">
              <div class="json-tools" style="margin-bottom: 12px">
                <el-button :icon="Download" @click="exportOutputJson">导出 JSON</el-button>
                <el-button size="small" type="primary" :icon="VideoPlay"
                  :loading="flowTesting" :disabled="!id" @click="testRunFlow">测试执行并填充出参</el-button>
                <span class="tools-tip">
                  <template v-if="type === 'FLOW'">点击「测试执行并填充出参」调用连接流，返回结果自动填入下方出参编辑器</template>
                  <template v-else>连接流任务可点击「测试执行并填充出参」自动填充响应；非连接流请使用步骤1的「测试联通」</template>
                </span>
              </div>

              <OutputTreeEditor v-model="step2OutputObj" />
            </div>

            <!-- 选择要存储的字段 -->
            <el-divider content-position="left">
              <el-icon><FolderOpened /></el-icon>
              <span style="margin-left: 4px">存储映射</span>
            </el-divider>

            <el-form-item label="映射字段" prop="mappingField">
              <el-select
                v-model="step2Data.mappingField"
                placeholder="请选择要存储到GlobalProperties的出参字段"
                style="width: 400px"
                filterable
                clearable
              >
                <el-option
                  v-for="item in outputFieldOptions"
                  :key="item.value"
                  :label="item.label"
                  :value="item.value"
                />
              </el-select>
              <span style="margin-left: 10px; color: #909399; font-size: 12px">
                选择HTTP响应出参中的字段作为存储值
              </span>
              <div v-if="outputFieldOptions.length === 0" style="margin-top: 6px; color: #e6a23c; font-size: 12px">
                <el-icon><Warning /></el-icon>
                请先在出参配置中添加字段，映射字段选项将自动从出参叶子节点生成
              </div>
            </el-form-item>

            <!-- 选择 GlobalProperties 存储目标 -->
            <el-form-item label="存储目标" prop="globalPropertiesId">
              <!-- 类型筛选框：全局参数一多（dt_stream_* 等按业务域铺开），光靠名称很难找，
                   先按类型收窄候选，再用右侧下拉自带的 filterable 搜名称/key -->
              <span class="sch-label">类型</span>
              <el-select
                v-model="gpTypeFilter"
                placeholder="全部"
                clearable
                style="width: 140px"
              >
                <el-option v-for="t in gpTypeOptions" :key="t" :label="t" :value="t" />
              </el-select>
              <el-select
                v-model="step2Data.globalPropertiesId"
                placeholder="请选择要存储到的 GlobalProperties"
                style="width: 400px"
                filterable
              >
                <el-option
                  v-for="item in filteredGlobalProperties"
                  :key="item.id"
                  :label="`${item.name} (${item.key || ''})`"
                  :value="item.id"
                >
                  <div style="display: flex; justify-content: space-between; align-items: center">
                    <span>{{ item.name }}</span>
                    <span style="color: #909399; font-size: 12px; margin-left: 12px">
                      <span v-if="item.type">{{ item.type }} · </span>{{ item.key }}
                    </span>
                  </div>
                </el-option>
              </el-select>
              <span style="margin-left: 10px; color: #909399; font-size: 12px">
                将上方选中的出参字段值存入此GlobalProperties
              </span>
              <div v-if="gpTypeFilter && gpTypeMatched.length === 0"
                style="margin-top: 6px; color: #e6a23c; font-size: 12px">
                <el-icon><Warning /></el-icon>
                没有「{{ gpTypeFilter }}」类型的全局参数，请换一个类型或清空筛选
              </div>
            </el-form-item>
          </el-form>

          <div class="step-footer">
            <el-button type="primary" :icon="Check" @click="saveStep(1)" :loading="savingStep === 1">
              保存步骤2
            </el-button>
          </div>
        </div>
      </div>
    </div>

    <!-- 测试联通结果弹窗（类似 Postman 响应区） -->
    <el-dialog v-model="testDialog" title="测试联通结果" width="720px" append-to-body>
      <div v-if="testResult" class="test-result">
        <div class="test-status-bar">
          <el-tag :type="testResult.success ? 'success' : 'danger'" size="large">
            {{ testResult.success ? '请求成功' : '请求失败' }}
          </el-tag>
          <span class="test-meta">耗时：{{ testResult.elapsedMs }} ms</span>
          <span v-if="testResult.statusCode" class="test-meta">状态码：{{ testResult.statusCode }}</span>
        </div>

        <div class="test-section-title">响应内容</div>
        <el-input
          :model-value="testResult.response || testResult.error || ''"
          type="textarea"
          :rows="14"
          readonly
          class="test-response"
          style="font-family: monospace"
        />
      </div>
      <div v-else class="test-empty">暂无测试结果</div>
    </el-dialog>

    <!-- 自动解析的原始响应弹窗（可直接复制查看） -->
    <el-dialog v-model="rawResponseDialog" title="自动解析的原始响应（可直接复制）" width="720px" append-to-body>
      <pre class="raw-response">{{ rawResponseText }}</pre>
      <template #footer>
        <el-button type="primary" @click="copyRawResponse">复制 JSON</el-button>
        <el-button @click="rawResponseDialog = false">关闭</el-button>
      </template>
    </el-dialog>

    <!-- 公共 JSON 导入弹窗（粘贴/拖拽解析 → 表格编辑） -->
    <el-dialog v-model="importJsonDialog" title="导入 JSON（解析为可编辑表格）" width="860px" append-to-body>
      <div class="import-json-body">
        <el-alert type="info" :closable="false" show-icon style="margin-bottom: 12px"
          title="粘贴一段 JSON（对象或数组）或拖入 .json 文件，解析后会变成下方表格，可逐项编辑、删除字段、新增字段，确认后导入。" />

        <el-input
          v-model="importJsonText"
          type="textarea"
          :rows="5"
          placeholder="在此粘贴 JSON 内容，或将 JSON 文件拖入下方区域（解析后下方表格可编辑）"
          resize="none"
        />
        <div class="json-parse-tools">
          <el-button size="small" :icon="MagicStick" @click="parseImportText">解析为表格</el-button>
          <span class="json-drop-zone-inline" @click="triggerImportFileSelect">
            <el-icon><Upload /></el-icon> 选择文件
          </span>
          <span class="json-drop-zone-inline" @drop.prevent="onImportDrop" @dragover.prevent @dragleave.prevent>
            <el-icon><Upload /></el-icon> 拖拽到此处
          </span>
          <input
            ref="importFileInput"
            type="file"
            accept="application/json,.json"
            style="display: none"
            @change="onImportFileChange"
          />
        </div>

        <el-table v-if="importParamList.length > 0" :data="importParamList" border style="margin-top: 12px">
          <el-table-column type="index" label="#" width="48" align="center" />
          <el-table-column label="name" min-width="150">
            <template #default="{ row }">
              <el-input v-model="row.name" placeholder="参数名" />
            </template>
          </el-table-column>
          <el-table-column label="type" width="120">
            <template #default="{ row }">
              <el-select v-model="row.type" style="width: 100%">
                <el-option label="string" value="string" />
                <el-option label="number" value="number" />
                <el-option label="boolean" value="boolean" />
              </el-select>
            </template>
          </el-table-column>
          <el-table-column label="exampleValue" min-width="150">
            <template #default="{ row }">
              <el-input v-model="row.exampleValue" placeholder="示例值" />
            </template>
          </el-table-column>
          <el-table-column label="placeholder" min-width="150">
            <template #default="{ row }">
              <el-input v-model="row.placeholder" placeholder="占位" />
            </template>
          </el-table-column>
          <el-table-column label="description" min-width="180">
            <template #default="{ row }">
              <el-input v-model="row.description" placeholder="描述" />
            </template>
          </el-table-column>
          <el-table-column label="操作" width="70" align="center" fixed="right">
            <template #default="{ row }">
              <el-button size="small" type="danger" link :icon="Delete" @click="removeImportParam(row)" />
            </template>
          </el-table-column>
        </el-table>
        <div v-else class="import-empty">暂无字段，请粘贴/拖拽 JSON 后点击「解析为表格」</div>

        <div class="import-add-row">
          <el-button size="small" type="primary" plain :icon="Plus" @click="addImportParam">新增字段</el-button>
        </div>

        <div v-if="importJsonError" class="import-json-error">{{ importJsonError }}</div>
      </div>
      <template #footer>
        <el-button @click="importJsonDialog = false">取消</el-button>
        <el-button type="primary" @click="confirmImportJson">导入</el-button>
      </template>
    </el-dialog>

    <!-- 连接流测试执行结果弹窗 -->
    <el-dialog v-model="flowTestDialog" title="连接流测试执行结果" width="760px" append-to-body>
      <div v-if="flowTestResult" class="test-result">
        <div class="test-status-bar">
          <el-tag :type="flowTestResult.success ? 'success' : 'danger'" size="large">
            {{ flowTestResult.success ? '执行成功' : '执行失败' }}
          </el-tag>
          <span v-if="flowTestResult.branchTrace && flowTestResult.branchTrace.length" class="test-meta">
            分支走向：{{ flowTestResult.branchTrace.join(' → ') }}
          </span>
        </div>

        <template v-if="flowTestResult.traceList && flowTestResult.traceList.length">
          <div class="test-section-title">执行轨迹</div>
          <stream-trace-list :trace="flowTestResult.traceList" />
        </template>

        <template v-if="flowTestResult.context">
          <div class="test-section-title">流程上下文（已用于填充出参）</div>
          <el-input
            :model-value="flowTestResult.context"
            type="textarea"
            :rows="14"
            readonly
            class="test-response"
            style="font-family: monospace"
          />
        </template>
        <template v-else-if="flowTestResult.error">
          <div class="test-section-title">错误信息</div>
          <div class="json-error">{{ flowTestResult.error }}</div>
        </template>
        <template v-else>
          <div class="test-section-title">执行成功</div>
          <div class="json-error">无输出内容</div>
        </template>
      </div>
      <div v-else class="test-empty">暂无测试结果</div>
    </el-dialog>
  </div>
</template>

<script setup name="JobConfig">
import { Check, Timer, FolderOpened, Clock, List, CircleCheck, Warning, Setting, Link, Document, Delete, Plus, Upload, Download, MagicStick, Connection, VideoPlay, Refresh } from '@element-plus/icons-vue'
import InputParamListEditor from '@csharp/views/connect/bridge/components/InputParamListEditor.vue'
import OutputTreeEditor from '@csharp/views/connect/jobs/components/OutputTreeEditor.vue'
import StreamTraceList from '@csharp/views/connect/components/StreamTraceList.vue'
import { getJobApiDetail, saveJobApiStep1, saveJobApiStep2, getGlobalPropertiesList, testJobApi } from '@csharp/api/connect/jobApi'
import { listStream, runStream } from '@csharp/api/connect/stream'
import { menuPath } from '@csharp/utils/menuRoute'
import { scheduleToCron, cronToSchedule, formatCron, validateInterval, WEEK_DAY_OPTIONS, MONTH_DAY_OPTIONS, MONTH_DAY_SKIP_HINT } from '@csharp/utils/cron'

const { proxy } = getCurrentInstance()
const router = useRouter()
const route = useRoute()

// ============ Job 基本信息（从路由参数获取） ============
const jobInfo = reactive({
  id: route.query.id || '',
  name: route.query.name || '未知',
  type: route.query.type || '',
  describe: route.query.describe || ''
})

const pageTitle = computed(() => `${jobInfo.name} - 配置`)

// ============ 步骤定义 ============
const steps = [
  { title: '任务配置', desc: '选择任务、配置参数与定时' },
  { title: '响应存储配置', desc: '配置出参并选择存储到GlobalProperties的字段' }
]

const currentStep = ref(0)
const savedSteps = ref(new Set())
const savingStep = ref(-1)

// ============ GlobalProperties ============
const globalPropertiesList = ref([])
const gpLoading = ref(false)

async function fetchGlobalProperties() {
  if (globalPropertiesList.value.length > 0) return // 已加载则不重复请求
  gpLoading.value = true
  try {
    const res = await getGlobalPropertiesList({ pageNum: 1, pageSize: 9999 })
    globalPropertiesList.value = res.data?.result || res.data?.rows || res.data || []
  } catch {
    // 忽略加载失败
  } finally {
    gpLoading.value = false
  }
}

// ============ 存储目标的「类型」筛选 ============
// 全局参数按业务域铺开后数量不少，光靠名称/Key 找很费眼；
// 先按 type 收窄候选，再配合下拉自带的 filterable 搜名称。
const gpTypeFilter = ref('')

// 类型选项由「已加载的全局参数」去重得到 —— type 在管理页是 allow-create 的自由输入，
// 没有固定枚举，所以不能在前端写死；空类型不参与筛选。
const gpTypeOptions = computed(() => {
  const set = new Set()
  for (const g of globalPropertiesList.value) {
    const t = (g.type || '').trim()
    if (t) set.add(t)
  }
  return [...set].sort((a, b) => a.localeCompare(b, 'zh-Hans-CN'))
})

// 按类型命中的存储目标；未选类型时即全量
const gpTypeMatched = computed(() => {
  const t = gpTypeFilter.value
  if (!t) return globalPropertiesList.value
  return globalPropertiesList.value.filter(g => (g.type || '').trim() === t)
})

// 下拉实际选项 = 命中项 +（必要时）置顶保留的「当前已选项」。
// 为什么要置顶保留：筛选只是用来"找"的，不能把用户已经选好的存储目标筛没了 ——
// 一旦对应 option 消失，el-select 找不到 label，会把 id 原样显示出来（看着像乱码）。
const filteredGlobalProperties = computed(() => {
  const hit = gpTypeMatched.value
  const cur = step2Data.globalPropertiesId
  if (cur === undefined || cur === null || cur === '') return hit
  if (hit.some(g => Number(g.id) === Number(cur))) return hit
  const selected = globalPropertiesList.value.find(g => Number(g.id) === Number(cur))
  return selected ? [selected, ...hit] : hit
})

// ============ 步骤数据 ============
const step1Data = reactive({
  scheduleMode: 'interval', // 执行频率模式：interval 按分钟 / hourly 每小时 / daily 按天 / weekly 按周 / monthly 按月
  scheduleInterval: 60,     // 按分钟模式：每隔 N 分钟（1~1440）
  scheduleHour: 0,          // 按天/按周/按月模式：几点（0~23）
  scheduleMinute: 0,        // 每小时/按天/按周/按月模式：第几分（0~59）
  scheduleWeek: 2,          // 按周模式：周几（Quartz 星期值：1=周日 … 7=周六），默认周一
  scheduleDay: 1            // 按月模式：每月几号（1~31），默认 1 号
})

// 执行频率统一取值（预览与提交共用，字段名与 scheduleToCron 对齐）
const scheduleFields = computed(() => ({
  mode: step1Data.scheduleMode,
  interval: step1Data.scheduleInterval,
  hour: step1Data.scheduleHour,
  minute: step1Data.scheduleMinute,
  week: step1Data.scheduleWeek,
  day: step1Data.scheduleDay
}))

// 「按分钟执行」的间隔校验：60~1439 之间非 60 的整数倍 Quartz cron 表达不了
// （详见 utils/cron.js 文件头注释），提前提示并拦截保存，避免写进库变成永远不触发的任务。
const scheduleIntervalError = computed(() =>
  step1Data.scheduleMode === 'interval' ? validateInterval(step1Data.scheduleInterval) : null
)

// 执行频率可读预览；间隔无法用 Cron 表达时给出明确提示，而不是照旧显示一个假的频率
const schedulePreview = computed(() => {
  const cron = scheduleToCron(scheduleFields.value)
  return cron ? formatCron(cron) : '⚠ 该间隔无法用 Cron 表达，请调整'
})

// ============ HTTP 配置相关状态 ============
const httpUrl = ref('')          // 请求地址
const httpMethod = ref('POST')   // 请求方法
const headers = reactive([])     // 请求头键值对 [{ key, value }]
const inputParamList = ref([])   // 入参配置对象数组 [{ name, type, exampleValue, placeholder, description }]
const jsonError = ref('')        // JSON 校验错误信息
const type = ref('HTTP')         // 执行方式：HTTP / FLOW
const isOnline = ref(true)       // 启用状态

// ============ 连接流（FLOW）配置 ============
const id = ref()             // 关联的连接流 id（connect_stream.id）
const streamOptions = ref([])    // 连接流下拉选项
const streamLoading = ref(false)
const streamLoaded = ref(false)  // 是否已拉取过全量列表
const flowTesting = ref(false)   // 测试执行中
const flowTestDialog = ref(false)
const flowTestResult = ref(null)
function loadStreamOptions() {
  if (streamLoaded.value || streamLoading.value) return
  streamLoading.value = true
  listStream({ pageNum: 1, pageSize: 1000 })
    .then(res => { streamOptions.value = (res.data?.result || res.data?.data || res.data || []) })
    .catch(() => {})
    .finally(() => { streamLoading.value = false; streamLoaded.value = true })
}

// 测试执行连接流：把入参提交给后端 run 接口，返回结果填充出参编辑器
async function testRunFlow() {
  if (type.value !== 'FLOW') {
    proxy?.$modal?.msgWarning('仅连接流（FLOW）类型任务支持该测试执行')
    return
  }
  if (!id.value) {
    proxy?.$modal?.msgWarning('请先选择连接流')
    return
  }
  flowTesting.value = true
  try {
    const res = await runStream({
      id: id.value,
      input: inputParamListToJson(inputParamList.value) || {}
    })
    const data = res?.data ?? res ?? {}
    const trace = data.trace || data.Trace || []
    flowTestResult.value = {
      success: !!data.success,
      branchTrace: trace.map(t => t.label ?? t.Label ?? ''),
      // 保留原始轨迹：每个节点的实际入参/出参都在里面，节点级业务失败（如钉钉 errcode 41020）
      // 只有在这里才看得到 —— 后端不会把它变成 success=false。
      traceList: trace,
      context: typeof data.output === 'string' ? data.output : JSON.stringify(data.output ?? {}, null, 2),
      error: data.error || data.Error || ''
    }
    flowTestDialog.value = true

    // 用返回上下文自动填充出参（output 为纯 JSON 对象，直接赋值给 OutputTreeEditor）
    if (data.output && typeof data.output === 'object') {
      step2OutputObj.value = data.output
      // 节点级 warning（如钉钉业务失败）不会让 success=false —— 不能报「执行成功」把问题盖过去
      if ((data.output.warning_count ?? 0) > 0) {
        proxy?.$modal?.msgWarning(`执行完成，但有 ${data.output.warning_count} 个节点告警，请查看执行轨迹`)
      } else {
        proxy?.$modal?.msgSuccess('执行成功，已自动填充出参')
      }
    } else if (!data.success) {
      proxy?.$modal?.msgError('执行失败：' + (data.error || data.Error || '未知错误'))
    }
  } catch (e) {
    flowTestResult.value = { success: false, error: e?.message || '请求异常' }
    flowTestDialog.value = true
    proxy?.$modal?.msgError('测试执行异常：' + (e?.message || '未知错误'))
  } finally {
    flowTesting.value = false
  }
}

// ============ 请求头增删 ============
function addHeader() {
  headers.push({ key: '', value: '' })
}
function removeHeader(idx) {
  headers.splice(idx, 1)
}

// 将 [{ key, value }] 序列化为对象（仅保留 key 非空项），用于提交后端
function serializeHeaders() {
  const obj = {}
  headers.forEach(h => {
    if (h.key && h.key.trim()) {
      obj[h.key.trim()] = h.value
    }
  })
  return obj
}

// 将后端返回的 httpHeaders（对象或 JSON 字符串）解析为 [{ key, value }] 列表
function parseHeaders(raw) {
  if (!raw) return []
  let obj = raw
  if (typeof raw === 'string') {
    try {
      obj = JSON.parse(raw)
    } catch {
      return []
    }
  }
  if (obj && typeof obj === 'object' && !Array.isArray(obj)) {
    return Object.keys(obj).map(k => ({ key: k, value: obj[k] == null ? '' : String(obj[k]) }))
  }
  return []
}

// ============ 入参对象数组 <-> 请求体对象 转换 ============
// 入参对象数组结构：{ name, type, exampleValue, placeholder, description }
// 转成真实请求体对象：以 name 为 key，exampleValue 为值
function inputParamListToJson(list) {
  const obj = {}
  ;(list || []).forEach(item => {
    if (item && item.name) {
      let val = item.exampleValue
      if (item.type === 'number' && val !== '' && val !== null && val !== undefined) {
        const n = Number(val)
        if (!isNaN(n)) val = n
      } else if (item.type === 'boolean') {
        val = val === true || val === 'true'
      }
      obj[item.name] = val
    }
  })
  return obj
}

// 请求体对象/树形JSON/入参定义数组 -> 入参对象数组（用于从后端/导入的对象反写）
// - 入参定义数组（保存格式 [{name,type,exampleValue,...}]）→ 原样映射
// - 树形对象 {a:1, b:{c:2}} → 递归展开为扁平参数，嵌套路径用 . 连接（如 b.c）
// - 数据数组 [{...},{...}] → 元素按下标展开（如 0.field）
// - 嵌套数组 → exampleValue 存 JSON 文本，type 标 array，避免 String() 转成 "1,2,3"
function objectToInputParamList(obj) {
  if (Array.isArray(obj) && isParamDefArray(obj)) {
    return obj.map(item => ({
      name: item.name || item.key || '',
      type: item.type || 'string',
      exampleValue: item.exampleValue !== undefined ? item.exampleValue : (item.defaultValue !== undefined ? item.defaultValue : ''),
      placeholder: item.placeholder || item.alias || '',
      description: item.description || ''
    }))
  }
  const result = []
  const push = (name, v) => {
    if (v === null || v === undefined) {
      result.push({ name, type: 'string', exampleValue: '', placeholder: '', description: '' })
      return
    }
    if (typeof v === 'object') {
      if (Array.isArray(v)) {
        // 嵌套数组：整体存 JSON 文本，避免 String() 把数组转成 "1,2,3"
        result.push({ name, type: 'array', exampleValue: JSON.stringify(v), placeholder: '', description: '' })
      } else {
        // 嵌套对象：递归展开，路径用 . 连接
        Object.keys(v).forEach(k => push(name ? `${name}.${k}` : k, v[k]))
      }
      return
    }
    let type = 'string'
    if (typeof v === 'number') type = 'number'
    else if (typeof v === 'boolean') type = 'boolean'
    result.push({ name, type, exampleValue: String(v), placeholder: '', description: '' })
  }
  if (Array.isArray(obj)) {
    obj.forEach((item, i) => push(String(i), item))
  } else if (obj && typeof obj === 'object') {
    Object.keys(obj).forEach(k => push(k, obj[k]))
  }
  return result
}

// 判断是否为入参定义数组：所有元素都是入参定义项（键集仅包含 name/type/exampleValue 等定义字段）
function isParamDefArray(list) {
  if (!Array.isArray(list) || list.length === 0) return false
  const defKeys = ['name', 'key', 'type', 'exampleValue', 'placeholder', 'description', 'nullable', 'alias', 'defaultValue']
  return list.every(item => {
    if (!item || typeof item !== 'object' || Array.isArray(item)) return false
    const keys = Object.keys(item)
    if (keys.length === 0) return false
    const hasName = !!item.name || !!item.key
    return hasName && keys.every(k => defKeys.includes(k))
  })
}

// ============ 请求参数 JSON 导入/导出/格式化 ============
function validateJson() {
  try {
    JSON.stringify(inputParamListToJson(inputParamList.value))
    jsonError.value = ''
    return true
  } catch (e) {
    jsonError.value = e.message
    return false
  }
}

// ============ 公共 JSON 导入弹窗（粘贴/拖拽解析 → 表格编辑） ============
const importJsonDialog = ref(false)
const importJsonText = ref('')
const importJsonError = ref('')
const importTarget = ref('step1') // 'step1' | 'step2'
const importFileInput = ref(null)
const importParamList = ref([]) // 解析后可编辑的入参数组

function openImportDialog(target) {
  importTarget.value = target
  importJsonText.value = target === 'step1'
    ? JSON.stringify(inputParamList.value, null, 2)
    : JSON.stringify(step2OutputObj.value, null, 2)
  // 打开时直接把当前内容解析进表格，方便编辑
  importParamList.value = target === 'step1'
    ? inputParamList.value.map(p => ({ ...p }))
    : objectToInputParamList(safeParseJson(importJsonText.value) || {})
  importJsonError.value = ''
  importJsonDialog.value = true
}

function triggerImportFileSelect() {
  importFileInput.value && importFileInput.value.click()
}

function readImportFile(file) {
  if (!file) return
  const reader = new FileReader()
  reader.onload = () => {
    importJsonText.value = String(reader.result || '')
    importJsonError.value = ''
    parseImportText()
    proxy.$modal.msgSuccess('文件已读取并解析为表格')
  }
  reader.onerror = () => proxy.$modal.msgError('文件读取失败')
  reader.readAsText(file)
}

function onImportFileChange(e) {
  const file = e.target.files && e.target.files[0]
  if (file) readImportFile(file)
  e.target.value = ''
}

function onImportDrop(e) {
  const file = e.dataTransfer && e.dataTransfer.files[0]
  if (file) readImportFile(file)
}

// 把文本框里的 JSON 解析成可编辑表格
function parseImportText() {
  if (!importJsonText.value.trim()) {
    importParamList.value = []
    return
  }
  let parsed = null
  try {
    parsed = JSON.parse(importJsonText.value)
  } catch (e) {
    importJsonError.value = 'JSON 格式错误：' + e.message
    proxy.$modal.msgError('JSON 格式错误：' + e.message)
    return
  }
  if (parsed === null || typeof parsed !== 'object') {
    importJsonError.value = 'JSON 根节点必须是对象或数组'
    proxy.$modal.msgWarning('JSON 根节点必须是对象或数组')
    return
  }
  importParamList.value = objectToInputParamList(parsed)
  importJsonError.value = ''
  proxy.$modal.msgSuccess('已解析为表格，可编辑后导入')
}

function addImportParam() {
  importParamList.value = importParamList.value.concat([createImportParam()])
}

function removeImportParam(row) {
  const idx = importParamList.value.indexOf(row)
  if (idx > -1) {
    const next = importParamList.value.slice()
    next.splice(idx, 1)
    importParamList.value = next
  }
}

function createImportParam() {
  return { name: '', type: 'string', exampleValue: '', placeholder: '', description: '' }
}

function confirmImportJson() {
  if (importTarget.value === 'step1') {
    inputParamList.value = importParamList.value.map(p => ({ ...p }))
    jsonError.value = ''
    proxy.$modal.msgSuccess('已导入 Body 入参')
  } else {
    step2OutputObj.value = arrayToOutputObj(importParamList.value)
    proxy.$modal.msgSuccess('已导入并填充出参配置')
  }
  importJsonDialog.value = false
}

function exportJson() {
  const arr = inputParamList.value
  const blob = new Blob([JSON.stringify(arr, null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `body_${jobInfo.id || 'params'}.json`
  a.click()
  URL.revokeObjectURL(url)
}

function formatJson() {
  inputParamList.value = objectToInputParamList(inputParamListToJson(inputParamList.value))
  proxy.$modal.msgSuccess('格式化成功')
}

const step2Data = reactive({
  globalPropertiesId: undefined,
  outputParams: [],
  mappingField: '' // 从出参中选择映射到 GlobalProperties 的字段
})

// 步骤2出参树形JSON编辑器绑定的对象树（纯值JSON，如 {code:0, data:{id:1}}）
// 与后端响应结构一致；映射字段从叶子路径生成
const step2OutputObj = ref({})

// 递归收集对象树中所有叶子节点的完整路径（如 data.user.id）
function collectLeafPaths(obj, prefix = '', out = []) {
  if (!obj || typeof obj !== 'object' || Array.isArray(obj)) return out
  for (const [k, v] of Object.entries(obj)) {
    const path = prefix ? `${prefix}.${k}` : k
    if (v !== null && typeof v === 'object') {
      collectLeafPaths(v, path, out)
    } else {
      out.push(path)
    }
  }
  return out
}

// 旧数组格式 [{name,type,exampleValue}] -> 对象树 {name: value}
function arrayToOutputObj(arr) {
  const obj = {}
  ;(arr || []).forEach(p => {
    if (!p || !p.name) return
    obj[p.name] = p.type === 'number' ? (Number(p.exampleValue) || 0)
      : (p.type === 'boolean' ? (p.exampleValue === 'true' || p.exampleValue === true) : (p.exampleValue || ''))
  })
  return obj
}

// ============ 从对象树叶子路径中提取可选映射字段 ============
const outputFieldOptions = computed(() => {
  return collectLeafPaths(step2OutputObj.value).map(p => ({ label: p, value: p }))
})

// ============ 步骤导航 ============
function handleStepClick(index) {
  // 任务2(及之后)需要前置步骤已保存才能进入，否则锁定不给点
  if (index > 0 && !savedSteps.value.has(index - 1)) {
    ElMessage.warning(`请先保存步骤${index}后再配置`)
    return
  }
  currentStep.value = index
}

// ============ 加载 Job 配置明细 ============
const detailLoading = ref(false)

function safeParseJson(str) {
  if (!str) return []
  try {
    return JSON.parse(str)
  } catch {
    return []
  }
}

async function loadJobDetail() {
  if (!jobInfo.id) {
    proxy.$modal.msgWarning('缺少 Job ID，无法加载配置')
    handleBack()
    return
  }
  detailLoading.value = true
  try {
    const res = await getJobApiDetail(jobInfo.id)
    const detail = res.data || res
    if (detail) {
      // 后端返回的任务配置格式：
      // { name, cronExpr, type, httpUrl, httpMethod, inputParams: 'JSON字符串', isOnline: 1|0 }
      type.value = detail.type || 'HTTP'
      httpUrl.value = detail.httpUrl || ''
      // FLOW 模式：反写关联连接流与入参/出参
      if (type.value === 'FLOW') {
        id.value = detail.flowId ?? undefined
        // 后端已返回连接流名字，先塞进下拉选项，避免未加载时 el-select 显示裸 id
        if (detail.flowId && detail.flowName) {
          const exists = streamOptions.value.some(s => s.id === detail.flowId)
          if (!exists) streamOptions.value.push({ id: detail.flowId, name: detail.flowName })
        }
        // 入参：后端存的是 JSON 字符串（数组或对象），回填到 InputParamListEditor
        const rawFlowInput = typeof detail.inputParams === 'string'
          ? safeParseJson(detail.inputParams)
          : (detail.inputParams || [])
        inputParamList.value = Array.isArray(rawFlowInput)
          ? objectToInputParamList(rawFlowInput)
          : (rawFlowInput && typeof rawFlowInput === 'object' ? objectToInputParamList(rawFlowInput) : [])
        // 出参：与 HTTP 共用 step2OutputObj
        const rawFlowOutput = typeof detail.outputParams === 'string'
          ? safeParseJson(detail.outputParams)
          : (detail.outputParams || {})
        step2OutputObj.value = (rawFlowOutput && typeof rawFlowOutput === 'object' && !Array.isArray(rawFlowOutput))
          ? rawFlowOutput
          : {}
      }
      httpMethod.value = detail.httpMethod || 'POST'
      // isOnline 后端为 int：1 上线，0 下线（兼容历史 boolean）
      isOnline.value = Number(detail.isOnline) === 1
      // 执行频率回显：cron 反解析为模式 + 参数；无法识别时回退默认（按分钟/60）
      const sched = cronToSchedule(detail.cronExpr)
      if (sched) {
        step1Data.scheduleMode = sched.mode
        if (sched.mode === 'interval') step1Data.scheduleInterval = sched.interval
        if (sched.mode === 'daily' || sched.mode === 'weekly' || sched.mode === 'monthly') step1Data.scheduleHour = sched.hour
        if (sched.mode === 'hourly' || sched.mode === 'daily' || sched.mode === 'weekly' || sched.mode === 'monthly') step1Data.scheduleMinute = sched.minute
        if (sched.mode === 'weekly') step1Data.scheduleWeek = sched.week
        if (sched.mode === 'monthly') step1Data.scheduleDay = sched.day
      }
      // 反写请求参数：后端 inputParams 为 JSON 字符串，解析成树
      const rawInputParams = typeof detail.inputParams === 'string'
        ? detail.inputParams
        : (detail.inputParams ? JSON.stringify(detail.inputParams) : '')
      const parsedInputParams = safeParseJson(rawInputParams)
      inputParamList.value = parsedInputParams && typeof parsedInputParams === 'object' && !Array.isArray(parsedInputParams)
        ? objectToInputParamList(parsedInputParams)
        : (Array.isArray(parsedInputParams) ? objectToInputParamList(parsedInputParams) : [])
      // 反写请求头：后端 httpHeaders 为 JSON 对象/字符串，回填到 Headers 键值对列表
      const parsedHeaders = parseHeaders(detail.httpHeaders)
      headers.splice(0, headers.length, ...parsedHeaders)
      step2Data.globalPropertiesId = detail.globalPropertiesId
      // 出参回显：兼容三种格式
      // 1) 纯值JSON对象 {code:0, data:{id:1}}  -> 直接作为树
      // 2) 入参定义数组 [{name,type,exampleValue}] -> 转对象树
      // 3) 旧树节点数组 [{key,type,children}] -> 转对象树
      const rawOutput = typeof detail.outputParams === 'string'
        ? detail.outputParams
        : (detail.outputParams ? JSON.stringify(detail.outputParams) : '')
      const parsedOutput = safeParseJson(rawOutput)
      if (parsedOutput && typeof parsedOutput === 'object' && !Array.isArray(parsedOutput)) {
        step2OutputObj.value = parsedOutput
      } else if (Array.isArray(parsedOutput)) {
        // 旧树节点(key/children)先转成 name 数组，再统一转对象树
        const normalized = parsedOutput.map(p => {
          if (p && p.key !== undefined && p.name === undefined) {
            return { name: p.key, type: p.type, exampleValue: p.defaultValue }
          }
          return p
        })
        step2OutputObj.value = arrayToOutputObj(normalized)
      } else {
        step2OutputObj.value = {}
      }
      step2Data.mappingField = detail.mappingField || ''
      // 后端返回的出参不为null/空，说明已配置过，直接开放步骤2（无需先保存步骤1）
      if (Object.keys(step2OutputObj.value).length > 0) {
        savedSteps.value.add(0)
      }
    }
  } catch {
    // 后端接口尚未实现时忽略，保持空表单由用户选择任务
  } finally {
    detailLoading.value = false
  }
}

onMounted(() => {
  loadJobDetail()
  fetchGlobalProperties()
})

// ============ 保存步骤 ============
async function saveStep(stepIndex) {
  savingStep.value = stepIndex

  try {
    if (stepIndex === 0) {
      // 步骤1：保存任务配置（调用 /connect/jobApi/save1）
      // 先拦非法执行频率：scheduleToCron 表达不了时会返回 null，
      // 若放过去就会存成空 Cron 或非法表达式，任务永远不会按预期触发。
      if (scheduleIntervalError.value) {
        proxy.$modal.msgWarning(scheduleIntervalError.value)
        return
      }
      if (!scheduleToCron(scheduleFields.value)) {
        proxy.$modal.msgWarning('当前执行频率无法转换成合法的 Cron 表达式，请调整后重试')
        return
      }
      if (type.value === 'FLOW') {
        if (!id.value) {
          proxy.$modal.msgWarning('请选择要执行的连接流')
          return
        }
        await saveJobApiStep1({
          id: Number(jobInfo.id) || 0,
          name: jobInfo.name,
          cronExpr: scheduleToCron(scheduleFields.value),
          type: 'FLOW',
          flowId: Number(id.value) || 0,
          inputParams: JSON.stringify(inputParamList.value) || '[]',
          isOnline: isOnline.value ? 1 : 0
        })
      } else {
        if (!httpUrl.value.trim()) {
          proxy.$modal.msgWarning('请输入请求地址')
          return
        }
        if (!validateJson()) {
          proxy.$modal.msgWarning('请求参数 JSON 格式有误，请检查')
          return
        }
        // 执行频率：下拉选模式 + 参数，提交时转换为 Cron 表达式字符串传给后端（后端存储 string cron）
        await saveJobApiStep1({
          id: Number(jobInfo.id) || 0,
          name: jobInfo.name,
          cronExpr: scheduleToCron(scheduleFields.value),
          type: type.value,
          httpUrl: httpUrl.value.trim(),
          httpMethod: httpMethod.value,
          inputParams: JSON.stringify(inputParamList.value) || '[]',
          httpHeaders: JSON.stringify(serializeHeaders()),
          isOnline: isOnline.value ? 1 : 0
        })
      }
    } else if (stepIndex === 1) {
      // 步骤2：调用 /connect/jobApi/save2
      // 后端 Id / GlobalPropertiesId 均为 long，路由参数和 select 返回的 id 是字符串，需转成数字再传
      await saveJobApiStep2({
        id: Number(jobInfo.id) || 0,
        globalPropertiesId: Number(step2Data.globalPropertiesId) || null,
        // outputParams 存纯值JSON对象树，与测试响应结构一致（映射字段取叶子路径）
        outputParams: JSON.stringify(step2OutputObj.value),
        mappingField: step2Data.mappingField
      })
    }

    savedSteps.value.add(stepIndex)
    proxy.$modal.msgSuccess(`步骤${stepIndex + 1} 保存成功`)

    // 步骤1保存后自动跳转到步骤2，并用步骤1配置跑一次测试，把响应填充到出参
    if (stepIndex === 0) {
      await autoFillFromStep1()
      currentStep.value = 1
    }
    // 步骤2保存成功后返回定时任务列表
    if (stepIndex === 1) {
      handleBack()
    }
  } catch (error) {
    proxy.$modal.msgError(`步骤${stepIndex + 1} 保存失败：${error.message || '未知错误'}`)
  } finally {
    savingStep.value = -1
  }
}

// ============ 返回 ============

// ============ 测试联通（类似 Postman Send） ============
const testing = ref(false)
const testDialog = ref(false)
const testResult = ref(null)

async function testConnect() {
  if (!httpUrl.value.trim()) {
    proxy.$modal.msgWarning('请先填写请求地址')
    return
  }
  if (!validateJson()) {
    proxy.$modal.msgWarning('请求参数 JSON 格式有误，请检查后再测试')
    return
  }
  testing.value = true
  testDialog.value = true
  try {
    const res = await testJobApi({
      url: httpUrl.value.trim(),
      method: httpMethod.value,
      body: JSON.stringify(inputParamListToJson(inputParamList.value)) || '{}',
      headers: JSON.stringify(serializeHeaders())
    })
    // 后端 TestConnect 始终返回 SUCCESS，结果在 data 里
    testResult.value = res.data || res
  } catch (error) {
    testResult.value = { success: false, elapsedMs: 0, error: error.message || '请求异常' }
  } finally {
    testing.value = false
  }
}

// ============ 把测试响应自动填充到步骤2出参 ============
// 出参为对象数组结构，复用 inputParamListToJson / objectToInputParamList

// 保存步骤1成功后：自动用当前配置跑一次测试，把响应填充到出参并弹窗展示
const autoFillLoading = ref(false)
const rawResponseDialog = ref(false)
const rawResponseText = ref('')

async function autoFillFromStep1() {
  if (!httpUrl.value.trim()) return
  autoFillLoading.value = true
  try {
    const res = await testJobApi({
      url: httpUrl.value.trim(),
      method: httpMethod.value,
      body: JSON.stringify(inputParamListToJson(inputParamList.value)) || '{}',
      headers: JSON.stringify(serializeHeaders())
    })
    const data = res.data || res
    // 弹窗展示原始响应：已是字符串则原样显示（避免 JSON.stringify 转义成 \"），对象则格式化
    const rawResp = data?.response ?? data
    rawResponseText.value = typeof rawResp === 'string' ? rawResp : JSON.stringify(rawResp, null, 2)
    rawResponseDialog.value = true
    // 解析响应并自动填充到步骤2出参树
    let parsed = data?.response
    if (typeof parsed === 'string') {
      try { parsed = JSON.parse(parsed) } catch { parsed = null }
    }
    if (parsed && typeof parsed === 'object') {
      // 直接填充纯值JSON对象树，保持与响应结构一致（映射字段取叶子路径）
      step2OutputObj.value = Array.isArray(parsed) ? { data: parsed } : parsed
      proxy.$modal.msgSuccess('已自动解析响应并填充出参配置')
    } else {
      proxy.$modal.msgWarning('响应不是 JSON 对象，未自动填充出参')
    }
  } catch (e) {
    proxy.$modal.msgWarning('自动解析响应失败：' + (e.message || '未知错误'))
  } finally {
    autoFillLoading.value = false
  }
}

async function copyRawResponse() {
  try {
    await navigator.clipboard.writeText(rawResponseText.value)
    proxy.$modal.msgSuccess('已复制到剪贴板')
  } catch {
    proxy.$modal.msgWarning('复制失败，请手动选择复制')
  }
}

// ============ 出参配置 JSON 导入/导出/格式化（与步骤1一致） ============
function exportOutputJson() {
  const obj = step2OutputObj.value || {}
  const blob = new Blob([JSON.stringify(obj, null, 2)], { type: 'application/json' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `output_${jobInfo.id || 'params'}.json`
  a.click()
  URL.revokeObjectURL(url)
}

// ============ 返回 ============
function handleBack() {
  // 按路由末段反查真实路径：菜单挪到任何区块下都能回到集成任务列表
  router.push({ path: menuPath('jobs') })
}
</script>

<style scoped lang="scss">
// 执行频率横向布局标签
.sch-label {
  margin: 0 8px;
  color: #606266;
  font-size: 13px;
  white-space: nowrap;
}
// 测试联通结果弹窗
.test-result {
  .test-status-bar {
    display: flex;
    align-items: center;
    gap: 16px;
    margin-bottom: 14px;
  }
  .test-meta {
    font-size: 13px;
    color: #606266;
  }
  .test-section-title {
    font-size: 13px;
    font-weight: 600;
    color: #303133;
    margin: 8px 0;
  }
  .test-response {
    :deep(.el-textarea__inner) {
      background: #1e1e1e;
      color: #d4d4d4;
      white-space: pre;
      overflow: auto;
    }
  }
}
.test-empty {
  text-align: center;
  color: #909399;
  padding: 40px 0;
}

.job-config-container {
  padding: 16px;
  background: #f0f2f5;
  min-height: calc(100vh - 84px);
}

// 顶部信息栏
.job-info-bar {
  background: #fff;
  padding: 16px 20px;
  border-radius: 4px;
  margin-bottom: 16px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);

  .job-meta {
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

// 主体布局
.config-body {
  display: flex;
  gap: 16px;
  align-items: flex-start;
}

// 左侧步骤
.step-sidebar {
  width: 200px;
  flex-shrink: 0;
  background: #fff;
  border-radius: 4px;
  padding: 20px 0;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  position: sticky;
  top: 16px;

  .step-nav-title {
    font-size: 14px;
    font-weight: 600;
    color: #303133;
    padding: 0 20px 12px;
    border-bottom: 1px solid #ebeef5;
    margin-bottom: 8px;
  }

  .step-nav-item {
    display: flex;
    align-items: flex-start;
    gap: 12px;
    padding: 12px 20px;
    transition: background 0.2s;

    &.is-clickable {
      cursor: pointer;

      &:hover {
        background: #f5f7fa;
      }
    }

    &.is-locked {
      cursor: not-allowed;
      opacity: 0.5;

      &:hover {
        background: transparent;
      }

      .step-info-title::after {
        content: ' 🔒';
        font-size: 12px;
      }
    }

    &.is-active {
      background: #ecf5ff;

      .step-indicator .step-num {
        background: #409eff;
        color: #fff;
        border-color: #409eff;
      }

      .step-info-title {
        color: #409eff;
        font-weight: 600;
      }
    }

    &.is-done {
      .step-info-title {
        color: #67c23a;
      }
    }
  }

  .step-indicator {
    flex-shrink: 0;
    width: 28px;
    height: 28px;
    display: flex;
    align-items: center;
    justify-content: center;

    .step-num {
      width: 24px;
      height: 24px;
      border-radius: 50%;
      border: 2px solid #c0c4cc;
      display: flex;
      align-items: center;
      justify-content: center;
      font-size: 12px;
      font-weight: 600;
      color: #909399;
      transition: all 0.3s;
    }

    .step-check {
      color: #67c23a;
      font-size: 22px;
      display: flex;
      align-items: center;
    }
  }

  .step-info {
    flex: 1;
    min-width: 0;
    padding-top: 2px;

    .step-info-title {
      font-size: 14px;
      color: #303133;
      transition: color 0.2s;
    }

    .step-info-desc {
      font-size: 12px;
      margin-top: 2px;

      .saved-badge {
        color: #67c23a;
      }

      .unsaved-badge {
        color: #c0c4cc;
      }
    }
  }
}

// 右侧内容区
.step-content {
  flex: 1;
  min-width: 0;
}

.step-panel {
  background: #fff;
  border-radius: 4px;
  padding: 24px;
  box-shadow: 0 1px 3px rgba(0, 0, 0, 0.06);
  min-height: 400px;

  .step-panel-title {
    font-size: 16px;
    font-weight: 600;
    color: #303133;
    display: flex;
    align-items: center;
    gap: 8px;
    margin: 0;

    .el-icon {
      color: #409eff;
    }
  }
}

.config-form {
  max-width: 900px;

  :deep(.el-form-item__label) {
    font-weight: 500;
  }
}

.kv-list {
  width: 100%;

  .kv-row {
    display: flex;
    align-items: center;
    margin-bottom: 6px;
  }

  > .el-button {
    margin-top: 4px;
  }
}

.output-params-section {
  width: 100%;
}

.json-tools {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
  align-items: center;
}

.tools-tip {
  color: #909399;
  font-size: 12px;
  margin-left: 4px;
}

.output-config-block {
  width: 100%;
}

.json-error {
  margin-top: 8px;
  color: #f56c6c;
  font-size: 12px;
}

.import-json-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.json-parse-tools {
  display: flex;
  align-items: center;
  gap: 16px;
  flex-wrap: wrap;
}

.json-drop-zone-inline {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  padding: 5px 12px;
  border: 1px dashed #dcdfe6;
  border-radius: 4px;
  color: #606266;
  cursor: pointer;
  font-size: 13px;
  transition: border-color 0.2s, color 0.2s;
}

.json-drop-zone-inline:hover {
  border-color: #409eff;
  color: #409eff;
}

.import-empty {
  padding: 20px;
  text-align: center;
  color: #909399;
  font-size: 13px;
  border: 1px dashed #ebeef5;
  border-radius: 4px;
}

.import-add-row {
  margin-top: 10px;
}

.import-json-error {
  color: #f56c6c;
  font-size: 13px;
}

.raw-response {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 16px;
  border-radius: 4px;
  font-size: 13px;
  line-height: 1.6;
  overflow-x: auto;
  white-space: pre-wrap;
  word-break: break-all;
  max-height: 420px;
  overflow-y: auto;
  margin: 0;
}

.step-footer {
  margin-top: 24px;
  padding-top: 16px;
  border-top: 1px solid #ebeef5;
  display: flex;
  gap: 12px;
}
</style>
