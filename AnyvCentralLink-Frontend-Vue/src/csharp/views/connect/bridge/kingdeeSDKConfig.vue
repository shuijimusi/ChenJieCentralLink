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
          <span><strong>Bridge ID：</strong>{{ bridgeId }}</span>
          <span><strong>类型：</strong><el-tag>{{ formatBridgeType(bridgeType) || '金蝶SDK' }}</el-tag></span>
          <span><strong>描述：</strong>{{ bridgeDesc || '-' }}</span>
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
    <!-- 左右布局：初始化（全局参数查询 → 已有配置回填）完成前用 loading 遮罩，
         避免配置里的 {{global.xxx}} 在全局参数未就绪时被误报为"不存在的全局参数" -->
    <div class="config-layout" v-loading="booting" element-loading-text="正在加载全局参数与配置...">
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
        <!-- ==================== 步骤1：入站接口定义（别人调这个） ==================== -->
        <div v-show="activeStep === 0" class="step-panel">
          <div class="step-content-anim">
            <el-alert title="定义对外暴露的入站接口，其他人通过此接口调用 Bridge（金蝶连接器）" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

            <el-form label-width="100px" class="config-form">
              <el-form-item label="接口路径" required>
                <el-input v-model="inboundPathSuffix" placeholder="如：/5（前缀固定 /api，后面自己填）" @blur="normalizeInboundPath">
                  <template #prepend>{{ INBOUND_URL_PREFIX }}</template>
                </el-input>
                <div class="form-tip">完整地址 = /api + 输入内容；输入未以 / 开头会自动补全；保存时只存输入框里的内容（前缀 /api 不落库）</div>
              </el-form-item>
              <el-form-item label="请求方法">
                <el-select v-model="inbound.method" style="width: 200px">
                  <el-option v-for="o in methodOptions" :key="o.value" :label="o.label" :value="o.value" />
                </el-select>
                <div class="form-tip">当前仅支持 POST</div>
              </el-form-item>
              <el-form-item label="Content-Type">
                <el-select v-model="inbound.contentType" style="width: 200px">
                  <el-option v-for="o in contentTypeOptions" :key="o.value" :label="o.label" :value="o.value" />
                </el-select>
                <div class="form-tip">当前仅支持 application/json</div>
              </el-form-item>
            </el-form>

            <el-divider>入参定义</el-divider>
            <el-alert
              class="tip-alert"
              title="定义调用方需要传递的入参，这些参数将映射到金蝶SDK请求中"
              description="入参默认值支持用 {{global.key}} 引用全局参数（如：{{global.token}}），也可用 {{global.key.path}} 取全局参数内的子字段；调用时若请求头/请求体传了同名参数，将以实时传入值为准"
              type="warning"
              :closable="false"
              show-icon
              style="margin-bottom: 16px"
            />

            <div v-for="loc in paramLocationOptions" :key="loc.value" style="margin-bottom: 20px">
              <div style="display: flex; align-items: center; margin-bottom: 12px">
                <div style="flex: 1; height: 1px; background: #409eff"></div>
                <span style="color: #409eff; font-weight: bold; font-size: 14px; padding: 0 16px">{{ loc.label }} 参数</span>
                <div style="flex: 1; height: 1px; background: #409eff"></div>
              </div>
              <!-- Body 参数：使用树形编辑器 + 全局参数 -->
              <BodyParamTree
                v-if="loc.value === 'body'"
                ref="inboundBodyTreeRef"
                v-model="inboundBodyTreeRows"
                :is-json-content-type="true"
                :param-type-options="bodyParamTypeOptions"
                :input-params="[]"
                :global-properties-list="globalPropertiesList"
                :system-var-options="[]"
                mode="inbound"
                global-prefix="global."
                @build-start="onTreeBuildStart"
                @build-end="onTreeBuildEnd"
              />
              <!-- 非 Body 参数（header/query/path）：扁平表格 -->
              <template v-else>
                <el-table :data="inboundParamsByLocation[loc.value] || []" border :row-key="r => r._id">
                  <el-table-column label="参数名" width="160">
                    <template #default="scope">
                      <el-input
                        v-model="scope.row.name"
                        :placeholder="getEnterParamNamePlaceholder(scope.row)"
                        size="small"
                        :class="{ 'input-error': isDuplicateInParamName(scope.row) }"
                        @keydown.tab.prevent="fillEnterParamNameOnTab(scope.row)"
                        @change="(val) => onInParamNameChange(scope.row, val)"
                      />
                    </template>
                  </el-table-column>
                  <el-table-column label="类型" width="110">
                    <template #default="scope">
                      <el-select v-model="scope.row.type" size="small" style="width: 100%">
                        <el-option v-for="o in standaloneParamTypeOptions" :key="o.value" :label="o.label" :value="o.value" />
                      </el-select>
                    </template>
                  </el-table-column>
                  <el-table-column label="必填" width="60" align="center">
                    <template #default="scope">
                      <el-checkbox
                        v-model="scope.row.required"
                        size="small"
                        @change="() => onDefaultValueChange(scope.row, scope.row.defaultValue)"
                      />
                    </template>
                  </el-table-column>
                  <el-table-column label="默认值" min-width="280">
                    <template #default="scope">
                      <div style="position: relative">
                        <el-input
                          v-model="scope.row.defaultValue"
                          :placeholder="scope.row.required ? '必填参数请填写默认值（测试请求时使用）；支持 {{global.key}} 全局参数' : '支持常量；{{global.key}} 引用全局参数，如：{{global.token}}'"
                          size="small"
                          :class="{ 'input-error': hasInvalidGlobalRef(scope.row) || isRequiredButNoDefault(scope.row) }"
                          @input="(val) => onDefaultValueChange(scope.row, val)"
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
                                  :value="'{{global.' + g.key + '}}'"
                                />
                              </el-select>
                            </el-tooltip>
                          </template>
                        </el-input>
                        <div v-if="isRequiredButNoDefault(scope.row)" class="parse-hint warn">
                          ⚠ 必填参数必须填写默认值（测试请求时使用）
                        </div>
                        <div v-else-if="scope.row._defaultParseHint" class="parse-hint" :class="{ warn: scope.row._defaultParseHintWarn }">
                          {{ scope.row._defaultParseHint }}
                        </div>
                      </div>
                    </template>
                  </el-table-column>
                  <el-table-column label="描述" min-width="160">
                    <template #default="scope">
                      <el-input v-model="scope.row.desc" placeholder="参数说明" size="small" />
                    </template>
                  </el-table-column>
                  <el-table-column label="操作" width="60" align="center">
                    <template #default="scope">
                      <el-button size="small" text type="danger" icon="delete" @click="removeInParam(scope.row._id)" />
                    </template>
                  </el-table-column>
                </el-table>
                <el-button style="margin-top: 8px" size="small" type="primary" plain icon="plus" @click="addInParam(loc.value)">添加{{ loc.label }}参数</el-button>
              </template>
            </div>

            <!-- 入站接口预览 -->
            <el-divider />
            <div class="api-preview-card">
              <div class="api-preview-title">入站接口预览</div>
              <div class="api-preview-url">
                <el-tag :type="inboundMethodTag" effect="dark" size="small">{{ inbound.method }}</el-tag>
                <span class="api-url-text">{{ inboundUrl || '/...' }}</span>
              </div>
              <div v-if="inbound.inputParams.length > 0" class="api-preview-params">
                <span class="params-label">入参：</span>
                <el-tag v-for="p in inbound.inputParams" :key="p._id" size="small" style="margin-right: 4px; margin-bottom: 2px">
                  {{ p.name || '?' }}<span v-if="p.required" style="color: #f56c6c"> *</span>
                  <span style="color: #909399">:{{ p.type }}</span>
                </el-tag>
              </div>
            </div>
          </div>
        </div>

        <!-- ==================== 步骤2：金蝶SDK请求 ==================== -->
        <div v-show="activeStep === 1" class="step-panel">
          <div class="step-content-anim">
            <el-alert title="配置金蝶SDK调用参数：第三方授权配置、业务id、请求方法与请求 Body" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

            <!-- 1. 金蝶SDK授权配置（与 SDK 请求 Body 同款参数树：独占一行、整宽、标题居中贯穿） -->
            <el-divider>金蝶SDK授权配置</el-divider>
            <div style="display: flex; align-items: center; gap: 12px; margin-bottom: 16px">
              <el-alert title="金蝶第三方授权配置（JSON），可直接粘贴示例 JSON 自动生成参数树" type="warning" :closable="false" show-icon style="flex: 1" />
              <span v-if="!authChecked" style="font-size: 12px; color: #909399; white-space: nowrap">走后端验证授权接口检测连通性</span>
              <span v-else :style="{ fontSize: '13px', color: authSuccess ? '#67c23a' : '#f56c6c', 'white-space': 'nowrap' }">
                {{ authSuccess ? '授权验证通过' : authMsg }}
              </span>
              <el-button type="primary" plain :loading="authChecking" @click="handleCheckAuth">
                {{ authChecking ? '验证中...' : '验证授权' }}
              </el-button>
            </div>
            <div class="form-tip" style="margin-top: -8px; margin-bottom: 12px">
              键名与金蝶登录配置一致：X-KDApi-ServerUrl / X-KDApi-AcctID / X-KDApi-UserName / X-KDApi-AppID / X-KDApi-AppSec / X-KDApi-Password / X-KDApi-LCID
            </div>

            <BodyParamTree
              ref="authTreeRef"
              v-model="authTreeRows"
              :is-json-content-type="true"
              :param-type-options="bodyParamTypeOptions"
              :input-params="[]"
              :global-properties-list="globalPropertiesList"
              :system-var-options="[]"
              :template-json="kingdeeAuthTemplate"
              mode="globalAuth"
              global-prefix="global."
              @update:model-value="resetAuthResult"
              @build-start="onTreeBuildStart"
              @build-end="onTreeBuildEnd"
            />

            <!-- 1.5 金蝶SDK参数配置（位于授权配置 body 表格下方，按需求不展示 JSON 输入框与参数树） -->
            <el-divider>金蝶SDK参数配置</el-divider>
            <el-alert title="金蝶SDK调用参数配置" type="warning" :closable="false" show-icon style="margin-bottom: 16px" />

            <!-- 2. 金蝶业务参数（请求方法 / 业务id） -->
            <el-form label-width="160px" class="config-form">
              <el-form-item label="金蝶请求方法" required>
                <el-select v-model="kingdee.operationType" placeholder="请选择金蝶请求方法" style="width: 320px">
                  <el-option v-for="o in kingdeeOperationTypeOptions" :key="o.value" :label="o.label" :value="o.value" />
                </el-select>
                <div class="form-tip">选项由后端配置接口下发（kingdeeOperationType 字典）</div>
              </el-form-item>

              <el-form-item v-if="isFormIdRequired" label="金蝶业务id" required>
                <el-input v-model="kingdee.formId" placeholder="如 CMK_AccountRefund" style="width: 320px" />
                <div class="form-tip">金蝶业务对象标识（FormId）</div>
              </el-form-item>
            </el-form>

            <!-- 4. SDK 请求 Body（复用 API 出站 Body 参数树） -->
            <el-divider>SDK 请求 Body</el-divider>
            <el-alert title="SDK 请求 Body 可通过 {{header.xxx}} / {{body.xxx}} 引用步骤1的入参值，可直接粘贴金蝶请求示例 JSON 自动生成参数树" type="warning" :closable="false" show-icon style="margin-bottom: 16px" />

            <BodyParamTree
              ref="bodyTreeRef"
              v-model="bodyTreeRows"
              :is-json-content-type="true"
              :param-type-options="bodyParamTypeOptions"
              :input-params="kingdeeEnterInputParams"
              :inbound-body-tree-rows="inboundBodyTreeRows"
              :global-properties-list="globalPropertiesList"
              :system-var-options="[]"
              @build-start="onTreeBuildStart"
              @build-end="onTreeBuildEnd"
            />

            <!-- 请求预览 -->
            <el-divider />
            <el-descriptions :column="2" border size="small" style="margin-bottom: 16px">
              <el-descriptions-item label="金蝶业务id">{{ kingdee.formId || '-' }}</el-descriptions-item>
              <el-descriptions-item label="金蝶请求方法">
                <el-tag v-if="kingdee.operationType" effect="dark" size="small">{{ kingdee.operationType }}</el-tag>
                <span v-else>-</span>
              </el-descriptions-item>
            </el-descriptions>

            <!-- 发送测试 -->
            <el-button type="primary" :loading="executing" size="large" @click="handleTestRequest">
              <el-icon v-if="!executing"><Promotion /></el-icon>
              {{ executing ? '发送中...' : '发送测试请求' }}
            </el-button>
            <el-button v-if="executed" @click="clearTestResult">清除结果</el-button>
            <span v-if="!executed" style="margin-left: 12px; font-size: 12px; color: #909399">
              走后端金蝶SDK测试接口，使用当前页面配置发起调用
            </span>

            <!-- 测试结果 -->
            <div v-if="executed" style="margin-top: 20px">
              <el-divider />
              <el-alert
                :title="testResultMsg"
                :type="testSuccess ? 'success' : 'error'"
                :closable="false" show-icon style="margin-bottom: 16px" />

              <el-descriptions :column="3" border size="small">
                <el-descriptions-item label="业务id">{{ testFormId || kingdee.formId || '-' }}</el-descriptions-item>
                <el-descriptions-item label="耗时">{{ testTime }}ms</el-descriptions-item>
                <el-descriptions-item label="大小">{{ testSize }}</el-descriptions-item>
              </el-descriptions>

              <el-collapse style="margin-top: 16px" model-value="resp">
                <el-collapse-item title="金蝶返回的原始响应（完整 JSON，超大文本自动虚拟滚动）" name="resp">
                  <div v-if="formatting" class="json-formatting-tip">正在全量格式化响应，请稍候…</div>
                  <JsonPreview v-else :text="testResponseJson" :max-height="400" :notice="responseTruncateNotice" />
                </el-collapse-item>
              </el-collapse>
            </div>
          </div>
        </div>

        <!-- ==================== 步骤3：响应映射（金蝶响应 → 返回给调用方） ==================== -->
        <div v-show="activeStep === 2" class="step-panel">
          <div class="step-content-anim">
            <el-alert title="将金蝶响应字段映射为返回给调用方的响应体" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

            <div v-if="!executed && !hasMappingData" style="text-align: center; padding: 40px; color: #909399">
              <el-icon :size="48"><WarningFilled /></el-icon>
              <p style="margin-top: 12px">请先在步骤2中发送测试请求，获取金蝶响应后再配置映射</p>
              <el-button type="primary" style="margin-top: 8px" @click="activeStep = 1">前往步骤2</el-button>
            </div>

            <template v-else-if="testSuccess || hasMappingData">
              <el-alert
                v-if="mappingNotice"
                :title="mappingNotice"
                type="warning"
                :closable="false"
                show-icon
                style="margin-bottom: 12px" />
              <!-- 响应字段映射表 -->
              <el-table :data="visibleOutputParamRows" border row-key="_uid" @row-contextmenu="onRowContextmenu" :row-class-name="row => row.row.kind === 'array' ? 'array-row' : row.row.kind === 'object' ? 'object-row' : ''">
                <el-table-column label="后端响应字段" min-width="260">
                  <template #default="scope">
                    <div style="display: flex; align-items: center; gap: 3px; flex-wrap: wrap; line-height: 1.8" :style="{ paddingLeft: (scope.row._depth || 0) * 20 + 'px' }">
                      <el-tag v-if="scope.row.kind === 'array'" type="warning" size="small" effect="dark" class="type-tag">array</el-tag>
                      <el-tag v-else-if="scope.row.kind === 'object'" type="primary" size="small" effect="dark" class="type-tag">object</el-tag>
                      <template v-if="(scope.row._pathLevels || []).length">
                        <span :style="{ color: '#000', fontSize: '12px', fontWeight: 500, whiteSpace: 'nowrap' }">{{ scope.row._pathLevels[scope.row._pathLevels.length - 1].name }}</span>
                      </template>
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="示例值" width="180">
                  <template #default="scope">
                    <div v-if="scope.row.kind === 'array' || scope.row.kind === 'object'" style="display: flex; align-items: center; gap: 4px">
                      <el-tag :type="scope.row.kind === 'array' ? 'warning' : 'primary'" size="small">{{ scope.row.sampleValue }}</el-tag>
                    </div>
                    <span v-else style="color: #000; font-size: 12px; word-break: break-all">{{ scope.row.sampleValue || '-' }}</span>
                  </template>
                </el-table-column>
                <el-table-column label="→" width="40" align="center">
                  <template #default>
                    <span style="color: #67c23a; font-weight: bold">→</span>
                  </template>
                </el-table-column>
                <el-table-column label="返回字段名" width="160">
                  <template #default="scope">
                    <el-input v-model="scope.row.outputName" placeholder="返回给调用方" size="small" @blur="refreshPreviewRows(true)" />
                  </template>
                </el-table-column>
                <el-table-column label="类型" width="110">
                  <template #default="scope">
                    <el-select v-model="scope.row.outputType" size="small" style="width: 100%" :disabled="!scope.row.outputName" @change="refreshPreviewRows(true)">
                      <el-option v-for="o in bodyParamTypeOptions" :key="o.value" :label="o.label" :value="o.value" />
                    </el-select>
                  </template>
                </el-table-column>
                <el-table-column label="描述" min-width="140">
                  <template #default="scope">
                    <el-input v-model="scope.row.description" placeholder="字段说明" size="small" />
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="60" align="center">
                  <template #default="scope">
                    <el-button size="small" text type="danger" icon="delete" @click="removeOutputParam(scope.row)" />
                  </template>
                </el-table-column>
                <el-table-column label="" width="50" align="center" :resizable="false">
                  <template #default="scope">
                    <el-icon
                      v-if="hasChildren(scope.row)"
                      class="collapse-toggle"
                      @click="toggleCollapse(scope.row)"
                    >
                      <ArrowDown v-if="!isCollapsed(scope.row)" />
                      <ArrowRight v-else />
                    </el-icon>
                  </template>
                </el-table-column>
              </el-table>
              <el-button style="margin-top: 8px" size="small" type="primary" plain icon="plus" @click="addOutputParam">手动添加字段</el-button>

              <!-- 右键收缩菜单 -->
              <div v-if="ctxMenu.visible" class="ctx-overlay" @click="closeCtxMenu" @contextmenu.prevent="closeCtxMenu">
                <ul class="ctx-menu" :style="{ left: ctxMenu.x + 'px', top: ctxMenu.y + 'px' }" @click.stop>
                  <li class="ctx-menu-item" @click="collapseAll">全部收缩</li>
                  <li class="ctx-menu-item" @click="expandAll">全部展开</li>
                </ul>
              </div>

              <!-- 响应预览对比 -->
              <el-divider />
              <el-row :gutter="16">
                <el-col :span="12">
                  <div class="compare-panel">
                    <div class="compare-title">金蝶原始响应</div>
                    <JsonPreview v-if="testResponseJson" :text="testResponseJson" :max-height="360" :notice="responseTruncateNotice" />
                    <div v-else class="json-preview-empty">（无响应内容）</div>
                  </div>
                </el-col>
                <el-col :span="12">
                  <div class="compare-panel">
                    <div class="compare-title">映射后返回给调用方</div>
                    <pre class="json-preview-compare">{{ mappedResponsePreview }}</pre>
                  </div>
                </el-col>
              </el-row>
            </template>

            <template v-else>
              <div style="text-align: center; padding: 40px; color: #909399">
                <p>暂无有效的金蝶响应数据可供映射</p>
              </div>
            </template>
          </div>
        </div>

        <!-- 底部操作按钮 -->
        <div class="bottom-actions">
          <el-button v-if="activeStep > 0" @click="activeStep--">上一步</el-button>
          <el-button v-if="activeStep < steps.length - 1" type="primary" @click="handleNextStep">下一步</el-button>
          <el-button v-if="activeStep === steps.length - 1" type="primary" @click="handleSave">保存配置</el-button>
        </div>
      </div>
    </div>

      <!-- 右侧：AI 助手弹窗（默认收起，由右上角固定按钮打开、弹窗内 × 关闭；步骤切换时不跟随跳转、不销毁） -->
      <AiDock v-model:visible="aiVisible" title="金蝶配置 AI 助手" :context-prompt="aiContextPrompt"
        context-prompt-first-only skill-type="金蝶SDK" scope="bridge" persist-key="bridge-kingdee-config-ai"
        @turn-done="onAiTurnDone" />
    </div>
  </div>
</template>

<script setup name="BridgeKingdeeConfig">
// 显式引入 Vue API：避免依赖 unplugin-auto-import 的注入（注入失效会直接白屏 ref is not defined）
import { ref, reactive, computed, watch, onBeforeUnmount, getCurrentInstance } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { CircleCheck, Promotion, WarningFilled, ArrowDown, ArrowRight } from '@element-plus/icons-vue'
import { testBridgeKingdeeSDK, getKingdeeSelectOptions, checkKingdeeAuth, getBridgeKingdeeSDKConfig, updateBridgeKingdeeSDKConfig } from '@csharp/api/connect/bridgeKingdeeSDKConfig'
import { listGlobalProperties } from '@csharp/api/connect/globalProperties'
import BodyParamTree from './components/BodyParamTree.vue'
import JsonPreview from './components/JsonPreview.vue'
import AiDock from '../components/AiDock.vue'
import { useAiConnectorDraft } from './components/useAiConnectorDraft'
import { normalizeKingdeeDraft, mergeOutputMappings } from './components/aiDraftNormalize'

const { proxy } = getCurrentInstance()
const router = useRouter()
const route = useRoute()

// ============ Bridge 信息（列表页 query 传入，暂不查询金蝶SDK配置，直接展示页面） ============
const bridgeId = ref(route.query.id || '')
const bridgeName = ref(route.query.name || '')
const bridgeType = ref(route.query.type || '')
const bridgeDesc = ref(route.query.describe || '')

function formatBridgeType(type) {
  const map = { sql: 'SQL', api: 'API', kingdeesdk: '金蝶SDK' }
  return map[(type || '').toLowerCase()] || type || ''
}

// ============ 步骤定义 ============
const steps = [
  { title: '入站接口', desc: '对外暴露的 API' },
  { title: '金蝶SDK请求', desc: '授权 & 业务参数' },
  { title: '响应映射', desc: '金蝶响应 → 返回体' }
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
// 草稿顶层键 = stepN（本页 step1=入站接口 / step2=金蝶SDK请求 / step3=响应映射）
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

/** 区块统一成字符串：AI 可能给区块对象，也可能给区块 JSON 字符串（保存接口里是字符串） */
function asBlockString(v) {
  if (v === undefined || v === null) return '{}'
  return typeof v === 'string' ? v : JSON.stringify(v)
}

/**
 * 应用某一步的 AI 草稿，并自动跳到该步骤。
 * 字段名与金蝶SDK保存接口一致（enterPath/enterHeaderJson/enterBodyJson、kingdeeConfigJson/formId/operationType/requestBodyJson、responseMappingJson）。
 */
function applyAiDraftStep(stepIndex, payload) {
  try {
    // 新草稿落地 → 撤销上一次还没执行的自动前进（那一跳已经过期了）
    cancelAutoAdvance()
    // AI 写的字段名常与保存接口不一致（path / headers / params / auth…），先过一层宽容解析；
    // 解析不出来的键是 undefined —— 下面一律"只为显式给出的键赋值"，避免半份草稿清空页面。
    const p = normalizeKingdeeDraft(stepIndex, payload)

    if (stepIndex === 0) {
      // 入站接口：路径 + 入站 Header/Body 行（直接回填行，保留必填/类型/描述/层级）
      if (p.enterPath !== undefined) fillInboundPathFromSaved(p.enterPath)
      if (p.enterHeaderJson !== undefined) {
        inbound.inputParams = deserializeInboundParams(blockToParamRows(asBlockString(p.enterHeaderJson)))
      }
      if (p.enterBodyJson !== undefined) {
        inboundBodyTreeRows.value = flatDtosToTreeRows(blockToParamRows(asBlockString(p.enterBodyJson)))
      }
    } else if (stepIndex === 1) {
      // 金蝶SDK请求：第三方授权区块 + 业务对象 + 请求体
      if (p.kingdeeConfigJson !== undefined) {
        authTreeRows.value = flatDtosToTreeRows(blockToParamRows(asBlockString(p.kingdeeConfigJson)))
      }
      if (p.formId !== undefined) kingdee.formId = p.formId
      if (p.operationType !== undefined) kingdee.operationType = p.operationType
      if (p.requestBodyJson !== undefined) {
        bodyTreeRows.value = flatDtosToTreeRows(blockToParamRows(asBlockString(p.requestBodyJson)))
      }
    } else if (stepIndex === 2) {
      // 响应映射：标准区块走页面已有的 fillMappingStep；扁平的「列名→出参名」按列名合并到已有行上
      if (p.responseMappingJson !== undefined) {
        fillMappingStep({ responseMappingJson: asBlockString(p.responseMappingJson) })
      } else if (p.outputParams && !mergeOutputMappings(outputParamRows.value, p.outputParams, 'outputName')) {
        proxy.$modal.msgWarning('AI 给的出参映射没有字段能对上当前响应列，请核对字段名')
      }
    } else {
      return
    }

    activeStep.value = stepIndex

    const title = (steps[stepIndex] || {}).title || ''
    if (needsUserAction(stepIndex)) {
      // 需要用户亲自点「测试 / 保存」的步骤：停在原地，别把按钮翻走
      proxy.$modal.msgSuccess(`AI 已把第 ${stepIndex + 1} 步「${title}」填到页面，请核对后点「${stepIndex === steps.length - 1 ? '保存配置' : '发送测试请求'}」`)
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
 * 本页 3 步：入站接口 / 金蝶SDK请求 / 响应映射 —— 规律与另外两个配置页一致：
 *   · **倒数第 2 步是「测试」步**（金蝶SDK请求，按钮文案是「发送测试请求」）；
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

function goBack() {
  router.back()
}

// ============ 金蝶SDK请求配置 ============
const kingdee = reactive({
  formId: '',
  operationType: ''
})

// 金蝶SDK第三方授权配置（与 SDK 请求 Body 共用 BodyParamTree 参数树）
const authTreeRows = ref([])

// 金蝶第三方授权 JSON 模板（空框聚焦按 Tab 或点击「示例模板」自动填入）
const kingdeeAuthTemplate = `{
  "X-KDApi-AcctID": "",
  "X-KDApi-UserName": "",
  "X-KDApi-AppID": "",
  "X-KDApi-AppSec": "",
  "X-KDApi-LCID": 2052,
  "X-KDApi-ServerUrl": "",
  "X-KDApi-Password": ""
}`

// SDK 请求 Body（结构与 API 出站 Body 参数树一致）
const bodyTreeRows = ref([])

// 参数树渐进构建期间禁止测试，避免提交残缺数据
const treeBuilding = ref(false)
function onTreeBuildStart() { treeBuilding.value = true }
function onTreeBuildEnd() { treeBuilding.value = false }

// ============ 子组件引用（加载已有配置时回填） ============
const authTreeRef = ref(null)
const bodyTreeRef = ref(null)
const saving = ref(false)
const loadingConfig = ref(false)
// 页面初始化中：全局参数查询 → 已有配置回填全部完成前，不展示配置表单、不做引用校验，
// 避免回填数据里的 {{global.xxx}} 在全局参数未就绪时被误报为"不存在的全局参数"
const booting = ref(true)

// ============ 加载已有金蝶SDK配置（按连接器主表ID查询） ============
async function loadBridgeKingdeeSDKConfig() {
  if (!bridgeId.value) return
  loadingConfig.value = true
  try {
    const resp = await getBridgeKingdeeSDKConfig(bridgeId.value)
    const dto = resp.data ?? resp
    if (!dto) return
    kingdee.formId = dto.formId || ''
    kingdee.operationType = dto.operationType || ''
    // 回填已保存的入站路径（只存 /api 之后的自定义段）；没有保存过则默认 /{连接器ID}
    fillInboundPathFromSaved(dto.enterPath)
    // 三个 Body 类区块：**直接回填组件的 v-model 行**，保留 必填(isRequired)/类型(dataType)/描述/层级。
    // 不能走 loadJson(纯值 JSON)：那条路只保留"值"，必填标记与描述会在转纯值时全部丢掉，
    // 后端存好的必填参数就回显不出来。
    authTreeRows.value = flatDtosToTreeRows(blockToParamRows(dto.kingdeeConfigJson))
    // 入站 Header 区块 → 行
    inbound.inputParams = deserializeInboundParams(blockToParamRows(dto.enterHeaderJson))
    inboundBodyTreeRows.value = flatDtosToTreeRows(blockToParamRows(dto.enterBodyJson))
    bodyTreeRows.value = flatDtosToTreeRows(blockToParamRows(dto.requestBodyJson))
    // 响应映射回填：后端只回吐区块字符串 responseMappingJson（DTO 里没有映射行数组字段）
    if (dto.responseMappingJson) fillMappingStep(dto)
  } catch (e) {
    // 新建模式或查询失败：保持空白，由用户填写
    console.warn('加载金蝶SDK配置失败', e)
  } finally {
    loadingConfig.value = false
  }
}

// ============ 步骤3：响应映射（金蝶响应 → 入站返回），直接移植自 API 配置页 config.vue ============
const outputParamRows = ref([])

// 折叠状态独立管理（不放在 row 对象上，避免 toggleCollapse 触发 outputParamRows 的 deep watch + 全量预览重算）
const collapsedMap = ref({})
function isCollapsed(row) { return !!collapsedMap.value[row._uid] }

// 响应映射构建提示位（展平已不再截断，保留该提示位用于其它需要告知用户的场景）
const mappingNotice = ref('')

// 步骤3是否有映射数据（独立于测试状态，加载配置时也能展示）
const hasMappingData = computed(() => outputParamRows.value.length > 0)

const mappedOutputCount = computed(() => {
  return outputParamRows.value.filter(r => r.outputName).length
})

// 全局唯一前端 ID（用于区分同名字段）
let _fidSeq = 0
function genFid() { return `fid_${++_fidSeq}` }

// ========== 映射树展平 ==========
// 不做任何条数/节点数限制：测试返回多少条就展平多少条，保证响应映射页能列出集合里
// 每一条记录供单独配置（与 API 配置页口径一致）。
let _flattenUidCounter = 0

// 本次展平被「前 N 条」规则挡掉的记录数（供上层红字提示用）；null = 不统计
let _flattenDropStats = null

// 扁平化 JSON 为行列表，直接带 fieldName 和 parentId（不再用路径前缀匹配）
// maxArrayItems：每个数组层级最多展开前 N 条（0 / 负数 = 不限制）
function flattenJsonPathsTree(obj, fieldName = '', parentUid = null, depth = 0, maxArrayItems = RESPONSE_RECORD_LIMIT, pathPrefix = '') {
  const paths = []

  if (obj === null || obj === undefined) {
    paths.push({ _uid: ++_flattenUidCounter, fieldName: fieldName || '(root)', parentId: parentUid, kind: 'leaf', sampleValue: 'null', suggestedType: 'string' })
    return paths
  }

  // 原始值（非 object / 非 array）
  if (typeof obj !== 'object') {
    let v = String(obj)
    if (obj === '') v = '""'
    const suggestedType = (typeof obj === 'number') ? (Number.isInteger(obj) ? 'int' : 'float') : 'string'
    paths.push({ _uid: ++_flattenUidCounter, fieldName: fieldName || '(root)', parentId: parentUid, kind: 'leaf', sampleValue: v.substring(0, 50), suggestedType })
    return paths
  }

  // 数组：每个层级只展开前 maxArrayItems 条（与 API 配置页口径一致）
  if (Array.isArray(obj)) {
    const uid = ++_flattenUidCounter
    // 最外层为数组时（parentUid 为 null），也必须生成一个根数组节点，
    // 否则数组外层会被直接丢弃，导致响应映射把数组误解析成对象
    const isRoot = parentUid == null
    const arrNode = { _uid: uid, fieldName: fieldName || '(root)', parentId: parentUid, kind: 'array', sampleValue: `array(${obj.length})`, suggestedType: 'array' }
    if (fieldName || isRoot) paths.push(arrNode)
    const childParent = (fieldName || isRoot) ? uid : parentUid
    // 与「响应只展示前 N 条」同一条规则：其余记录结构相同，由后端按首个元素兜底映射，
    // 无需把每条记录都展平成行（否则保存时组装映射会退化成 O(n²)，把界面直接卡死）
    const itemCount = maxArrayItems > 0 ? Math.min(obj.length, maxArrayItems) : obj.length
    if (itemCount < obj.length && _flattenDropStats) {
      const dropped = obj.length - itemCount
      if (dropped > _flattenDropStats.dropped) {
        _flattenDropStats.dropped = dropped
        _flattenDropStats.total = obj.length
        _flattenDropStats.shown = itemCount
        _flattenDropStats.path = pathPrefix || '(root)'
      }
    }
    for (let i = 0; i < itemCount; i++) {
      const childPath = pathPrefix ? `${pathPrefix}[${i}]` : String(i)
      paths.push(...flattenJsonPathsTree(obj[i], String(i), childParent, depth + 1, maxArrayItems, childPath))
    }
    return paths
  }

  // 对象
  const keys = Object.keys(obj)
  if (keys.length === 0) {
    if (fieldName) {
      paths.push({ _uid: ++_flattenUidCounter, fieldName, parentId: parentUid, kind: 'object', sampleValue: 'empty object', suggestedType: 'object' })
    }
    return paths
  }
  const uid = ++_flattenUidCounter
  const objNode = { _uid: uid, fieldName, parentId: parentUid, kind: 'object', sampleValue: `object(${keys.length})`, suggestedType: 'object' }
  if (fieldName) paths.push(objNode)
  for (const key of keys) {
    const childPath = pathPrefix ? `${pathPrefix}.${key}` : key
    paths.push(...flattenJsonPathsTree(obj[key], key, fieldName ? uid : parentUid, depth + 1, maxArrayItems, childPath))
  }
  return paths
}

// 默认折叠所有容器行（最压缩状态，减少首屏可见行数，加速渲染）
function applyDefaultCollapse(rows) {
  const m = {}
  for (const r of rows) {
    if ((r.kind === 'array' || r.kind === 'object') && hasChildrenSet.value.has(r._uid)) {
      m[r._uid] = true
    }
  }
  collapsedMap.value = m
}

function buildOutputParamRows(responseBody) {
  if (responseBody === null || responseBody === undefined) { outputParamRows.value = []; return }
  if (responseBody === '') {
    outputParamRows.value = [{ _uid: genFid(), fieldName: '(root)', parentId: null, kind: 'leaf', sampleValue: '""', outputName: '', outputType: 'string', description: '', suggestedType: 'string' }]
    return
  }
  _flattenUidCounter = 0
  mappingNotice.value = ''
  // 与响应展示同一条「前 N 条」规则：每个数组层级只展开前 RESPONSE_RECORD_LIMIT 条。
  // 全量展开会把几百条记录变成上万行，保存时组装映射（O(n²)）会直接把界面卡死。
  _flattenDropStats = { dropped: 0, total: 0, shown: 0, path: '' }
  const paths = flattenJsonPathsTree(responseBody, '', null, 0, RESPONSE_RECORD_LIMIT)
  // 嵌套数组（data 直接数组字段之外的那些）也可能被截断，此时 limitResponsePayload 不会给出提示，
  // 这里补上，保证「映射被截断」这件事对用户可见
  if (_flattenDropStats.dropped > 0 && !responseTruncateInfo.value) {
    responseTruncateInfo.value = {
      payload: null,
      truncated: true,
      total: _flattenDropStats.total,
      shown: _flattenDropStats.shown,
      path: _flattenDropStats.path || '(root)'
    }
  }
  _flattenDropStats = null
  const rows = paths.map(p => ({
    _uid: genFid(),
    _treeUid: p._uid,
    fieldName: p.fieldName,
    parentId: null,  // 将在下面映射
    kind: p.kind,
    sampleValue: p.sampleValue,
    outputName: '',
    outputType: p.suggestedType || 'string',
    description: '',
    suggestedType: p.suggestedType || 'string'
  }))
  // 用 _treeUid 映射 parentId（O(n) 用 Map 避免 find）
  const treeUidToRowUid = new Map()
  const treeUidToParentUid = new Map()
  for (const p of paths) {
    treeUidToParentUid.set(p._uid, p.parentId)
  }
  for (const r of rows) treeUidToRowUid.set(r._treeUid, r._uid)
  for (const r of rows) {
    const origParent = treeUidToParentUid.get(r._treeUid)
    if (origParent != null && treeUidToRowUid.has(origParent)) {
      r.parentId = treeUidToRowUid.get(origParent)
    }
    delete r._treeUid
  }
  outputParamRows.value = rows
  applyDefaultCollapse(outputParamRows.value)
}

function addOutputParam() {
  outputParamRows.value.push({
    _uid: genFid(), fieldName: '', parentId: null, kind: 'leaf', sampleValue: '', outputName: '', outputType: 'string', description: '', suggestedType: 'string'
  })
}

function removeOutputParam(row) {
  const idx = outputParamRows.value.indexOf(row)
  if (idx >= 0) outputParamRows.value.splice(idx, 1)
}

// ============ 行收缩/展开（基于 parentId 层级关系） ============
// 一次遍历计算：childrenMap、hasChildrenSet、rowDepthMap、预计算每行的 depth、jsonPath、pathLevels
const treeComputed = computed(() => {
  const rows = outputParamRows.value
  const childrenMap = new Map()
  const hasChildrenSet = new Set()
  const rowDepthMap = new Map()
  const uidToRow = new Map()

  // 第一遍：建索引
  for (const r of rows) {
    uidToRow.set(r._uid, r)
  }
  // 第二遍：构建 childrenMap 和 hasChildrenSet
  for (const r of rows) {
    if (r.parentId != null) {
      if (!childrenMap.has(r.parentId)) childrenMap.set(r.parentId, [])
      childrenMap.get(r.parentId).push(r)
      hasChildrenSet.add(r.parentId)
    }
  }
  // 从 parentId 链构建 jsonPath（替代路径前缀匹配）
  function buildJsonPath(row) {
    if (!row.fieldName || row.fieldName === '(root)') return ''
    const segments = [{ name: row.fieldName, parentIsArray: false }]
    let cur = row
    while (cur.parentId != null && uidToRow.has(cur.parentId)) {
      const parent = uidToRow.get(cur.parentId)
      if (parent.fieldName && parent.fieldName !== '(root)') {
        segments.unshift({ name: parent.fieldName, parentIsArray: parent.kind === 'array' })
      }
      cur = parent
    }
    // 修正当前段的 parentIsArray
    if (segments.length > 0 && cur.parentId != null && uidToRow.has(cur.parentId)) {
      segments[0].parentIsArray = uidToRow.get(cur.parentId)?.kind === 'array'
    }
    let path = ''
    for (const seg of segments) {
      if (seg.parentIsArray) {
        path += `[${seg.name}]`
      } else if (path) {
        path += `.${seg.name}`
      } else {
        path = seg.name
      }
    }
    return path
  }
  // 第三遍：BFS 计算深度 + 预计算 jsonPath 和 pathLevels
  const queue = []
  for (const r of rows) {
    if (r.parentId == null || !uidToRow.has(r.parentId)) {
      rowDepthMap.set(r._uid, 0)
      r._depth = 0
      r._jsonPath = buildJsonPath(r)
      r._pathLevels = getPathLevels(r._jsonPath)
      queue.push(r)
    }
  }
  while (queue.length > 0) {
    const cur = queue.shift()
    const curDepth = rowDepthMap.get(cur._uid) ?? 0
    const children = childrenMap.get(cur._uid)
    if (children) {
      for (const child of children) {
        rowDepthMap.set(child._uid, curDepth + 1)
        child._depth = curDepth + 1
        child._jsonPath = buildJsonPath(child)
        child._pathLevels = getPathLevels(child._jsonPath)
        queue.push(child)
      }
    }
  }
  // 防御：未访问到的节点（环或异常）默认深度 0
  for (const r of rows) {
    if (!rowDepthMap.has(r._uid)) {
      rowDepthMap.set(r._uid, 0)
      r._depth = 0
      r._jsonPath = buildJsonPath(r)
      r._pathLevels = getPathLevels(r._jsonPath)
    }
  }
  return { childrenMap, hasChildrenSet, rowDepthMap }
})

// 子节点映射：parentId → 子节点数组
const childrenMap = computed(() => treeComputed.value.childrenMap)

// 所有存在后代行的 uid 集合
const hasChildrenSet = computed(() => treeComputed.value.hasChildrenSet)

// 每行的深度
const rowDepthMap = computed(() => treeComputed.value.rowDepthMap)

// 判断某行是否有子行
function hasChildren(row) {
  return hasChildrenSet.value.has(row._uid)
}

// 朴素层级配色（低饱和度，循环使用）
const levelColors = [
  '#5470c6', // 靛蓝
  '#91a3b0', // 灰蓝
  '#7a9e7e', // 苔绿
  '#b08968', // 陶土棕
  '#9c6b8a', // 暮紫
  '#6b8e9c', // 雾青
  '#a89b7d', // 卡其
  '#8b7d8b'  // 烟紫
]

// 把 jsonPath 拆成层级数组（支持点号与数组索引），并赋予朴素颜色
const _pathLevelsCache = new Map()
function getPathLevels(jsonPath) {
  if (!jsonPath) return []
  const cached = _pathLevelsCache.get(jsonPath)
  if (cached) return cached
  const levels = []
  const segments = jsonPath.split('.')
  for (const seg of segments) {
    if (!seg) continue
    // 将 items[0][1] 拆成 items / [0] / [1]
    const m = seg.match(/^([^\[]*)((?:\[\d+\])*)$/)
    if (m) {
      if (m[1]) levels.push(m[1])
      if (m[2]) {
        const indices = m[2].match(/\[\d+\]/g)
        if (indices) levels.push(...indices)
      }
    } else {
      levels.push(seg)
    }
  }
  const len = levels.length
  const result = levels.map((name, idx) => ({
    name,
    color: levelColors[idx % levelColors.length],
    isLast: idx === len - 1
  }))
  _pathLevelsCache.set(jsonPath, result)
  return result
}

// 判断行是否处于折叠的祖先之下（基于 uidToRow 索引，避免 O(n) 查找）
function isUnderCollapsed(row, collapsedSet, uidToRow) {
  let cur = row
  const visited = new Set()
  while (cur && cur.parentId != null && !visited.has(cur._uid)) {
    visited.add(cur._uid)
    if (collapsedSet.has(cur.parentId)) return true
    cur = uidToRow.get(cur.parentId)
  }
  return false
}

// 可见行：基于 parentId 层级，隐藏处于折叠祖先之下的行
const visibleOutputParamRows = computed(() => {
  const rows = outputParamRows.value
  const cm = collapsedMap.value
  const hcSet = hasChildrenSet.value
  const collapsedSet = new Set()
  for (const r of rows) {
    if (cm[r._uid] && hcSet.has(r._uid)) collapsedSet.add(r._uid)
  }
  if (collapsedSet.size === 0) return rows
  // 构建 uidToRow 索引
  const uidToRow = new Map()
  for (const r of rows) uidToRow.set(r._uid, r)
  return rows.filter(r => !isUnderCollapsed(r, collapsedSet, uidToRow))
})

function toggleCollapse(row) {
  collapsedMap.value = { ...collapsedMap.value, [row._uid]: !collapsedMap.value[row._uid] }
}

// 右键菜单：全部收缩/全部展开
const ctxMenu = reactive({ visible: false, x: 0, y: 0 })
function onRowContextmenu(row, column, event) {
  event.preventDefault()
  ctxMenu.x = event.clientX
  ctxMenu.y = event.clientY
  ctxMenu.visible = true
}
function collapseAll() {
  const hcSet = hasChildrenSet.value
  const m = {}
  outputParamRows.value.forEach(r => { if (hcSet.has(r._uid)) m[r._uid] = true })
  collapsedMap.value = m
  ctxMenu.visible = false
}
function expandAll() {
  collapsedMap.value = {}
  ctxMenu.visible = false
}
function closeCtxMenu() {
  ctxMenu.visible = false
}

// 解析 jsonPath 为路径段数组
function parseJsonPath(path) {
  if (!path || path === '(root)') return []
  const segments = []
  const parts = path.split('.')
  for (const part of parts) {
    const match = part.match(/^([^\[\]]+)((?:\[\d+\])*)$/)
    if (match) {
      segments.push({ type: 'key', value: match[1] })
      const indices = match[2].match(/\d+/g)
      if (indices) {
        for (const idx of indices) {
          segments.push({ type: 'index', value: parseInt(idx) })
        }
      }
    }
  }
  return segments
}

// 根据路径从原始响应体中取值
function getValueAtPath(obj, path) {
  if (obj === null || obj === undefined) return undefined
  if (!path || path === '(root)') return obj
  const segments = parseJsonPath(path)
  let current = obj
  for (const seg of segments) {
    if (seg.type === 'key') {
      if (current && typeof current === 'object' && !Array.isArray(current)) {
        current = current[seg.value]
      } else {
        return undefined
      }
    } else if (seg.type === 'index') {
      if (Array.isArray(current)) {
        current = current[seg.value]
      } else {
        return undefined
      }
    }
    if (current === undefined || current === null) return current
  }
  return current
}

// 从 parentId 树重建原始响应体（不再用路径解析）
function buildOriginalBodyFromRows(rows) {
  const uidToRow = new Map()
  for (const r of rows) uidToRow.set(r._uid, r)

  const childrenMap = new Map()
  for (const r of rows) {
    if (r.parentId != null) {
      if (!childrenMap.has(r.parentId)) childrenMap.set(r.parentId, [])
      childrenMap.get(r.parentId).push(r)
    }
  }

  // 递归构建节点值
  function buildNode(row) {
    const children = childrenMap.get(row._uid)
    if (row.kind === 'array') {
      const arr = []
      if (children) {
        for (const child of children) {
          const idx = parseInt(child.fieldName) || 0
          while (arr.length <= idx) arr.push(null)
          arr[idx] = buildNode(child)
        }
      }
      return arr
    } else if (row.kind === 'object') {
      const obj = {}
      if (children) {
        for (const child of children) {
          obj[child.fieldName] = buildNode(child)
        }
      }
      return obj
    } else {
      // leaf
      let val = row.sampleValue
      if (val !== '' && val !== null && val !== undefined) {
        try { val = JSON.parse(val) } catch { /* 非JSON字符串保持原样 */ }
      }
      return val
    }
  }

  // 从根节点开始构建
  const rootNodes = rows.filter(r => r.parentId == null || !uidToRow.has(r.parentId))
  // 最外层为数组：以数组形式重建
  const rootArray = rootNodes.find(r => r.kind === 'array' && r.fieldName === '(root)')
  if (rootArray) return buildNode(rootArray)
  const result = {}
  for (const r of rootNodes) {
    if (r.fieldName && r.fieldName !== '(root)') {
      result[r.fieldName] = buildNode(r)
    }
  }
  return result
}

// 从 segments 数组构建路径字符串
function buildPathFromSegments(segments) {
  if (!segments || segments.length === 0) return '(root)'
  let path = ''
  for (const seg of segments) {
    if (seg.type === 'key') {
      path = path ? `${path}.${seg.value}` : seg.value
    } else {
      path += `[${seg.value}]`
    }
  }
  return path
}

// 预览防抖：键入时延迟重算，避免每键全量计算+stringify（_previewRows 为快照，断开对行的实时依赖）
// 仅在步骤激活时才监听，避免造成无谓重算
const _previewRows = ref([])
let _previewTimer = null
function refreshPreviewRows(immediate = false) {
  const run = () => { _previewRows.value = outputParamRows.value.map(r => ({ ...r })) }
  if (immediate) { clearTimeout(_previewTimer); run(); return }
  clearTimeout(_previewTimer)
  _previewTimer = setTimeout(run, 300)
}
watch(() => activeStep.value === 2, (step) => {
  if (step) refreshPreviewRows(true)
})
watch(() => outputParamRows.value.length, () => {
  if (activeStep.value === 2) refreshPreviewRows(false)
})
refreshPreviewRows(true)

let _testResponseBody = null

let _previewCache = null
let _previewCacheKey = ''
let _previewCacheRaw = null

const mappedResponsePreview = computed(() => {
  if (activeStep.value !== 2) return '{}'

  // 响应映射不再提供「是否启用映射」开关，全部行都参与预览
  const rows = _previewRows.value
  if (rows.length === 0) return '{}'

  const raw = _testResponseBody

  const structKey = rows.map(r => `${r._uid}:${r.fieldName}:${r.outputName}:${r.outputType}:${r.parentId}`).join('|')
  if (_previewCache && _previewCacheKey === structKey && _previewCacheRaw === raw) {
    return _previewCache
  }

  // 构建树索引
  const uidToRow = new Map()
  for (const r of rows) uidToRow.set(r._uid, r)
  const childrenMap = new Map()
  for (const r of rows) {
    if (r.parentId != null) {
      if (!childrenMap.has(r.parentId)) childrenMap.set(r.parentId, [])
      childrenMap.get(r.parentId).push(r)
    }
  }
  // 数组节点的子行按下标分组：下标 → 该下标的映射行（仅 [0]，其余走 [0] 模板）
  function childByIndex(uid, idx) {
    const list = childrenMap.get(uid)
    if (!list) return null
    const key = String(idx)
    return list.find(c => String(c.fieldName) === key) || null
  }

  // 复刻后端 HasRealMapping：该节点或任意后代中，存在返回字段名(outputName)与原始字段名(fieldName)不同（区分大小写）
  // → 视为"真正配置"（前端显式改过返回名）。list[1] 至少有一个字段改名就用 list[1] 自己的配置，不复用 list[0]。
  function hasRealMapping(row) {
    if (row.outputName && row.outputName !== row.fieldName) return true
    for (const child of childrenMap.get(row._uid) || []) {
      if (hasRealMapping(child)) return true
    }
    return false
  }

  // 取对象的原始字段名集合（区分大小写），非对象返回 null
  function getObjectKeys(obj) {
    if (obj && typeof obj === 'object' && !Array.isArray(obj)) {
      return Object.keys(obj)
    }
    return null
  }

  // 复刻后端 SameStructure：判断两个 list 元素的真实结构是否一致
  // 两者都不是对象（标量数组项）→ 无法按字段比较，视为一致，保留 list[0] 兜底；
  // 一方是对象一方不是 → 结构明显不同，不可复用；
  // 都是对象 → 字段名集合需完全相同（区分大小写），否则视为不同结构（如 list[0] 是对象1、list[i] 是对象2）。
  function sameStructure(a, b) {
    const ka = getObjectKeys(a)
    const kb = getObjectKeys(b)
    if (ka === null && kb === null) return true
    if (ka === null || kb === null) return false
    if (ka.length !== kb.length) return false
    for (const k of ka) {
      if (!kb.includes(k)) return false
    }
    return true
  }

  // 递归构建映射后的节点（复刻后端 BuildMappedResponseFromTree）：
  // 结构取自 rows（list[0] 模板 + outputName 覆盖），值优先取自原始响应；
  // 数组以原始响应实际长度为准逐项映射：
  //   某下标真正配置（至少一个字段改名）→ 用该下标自己的配置；
  //   某下标没配置 → 仅当其真实结构与 list[0] 一致才复用 list[0] 模板（取实际第 i 项的值），否则兜底为空；
  //   若 list[i] 是另一种对象（字段结构不同）→ 结构不匹配，不允许套用 list[0]，直接兜底为空。
  function buildNode(row, rawValue) {
    const children = childrenMap.get(row._uid)
    if (row.kind === 'array') {
      const rawArr = Array.isArray(rawValue) ? rawValue : null
      if (rawArr) {
        const arr = []
        // list[0] 配置作为辅助映射模板，list[0] 的实际后端对象作为"结构是否一致"的基准
        const tpl = childByIndex(row._uid, 0)
        const templateItem = rawArr.length > 0 ? rawArr[0] : null
        // 复刻后端：后端返回多少项就映射多少项，一切以实际返回的数组为准
        for (let i = 0; i < rawArr.length; i++) {
          const specific = childByIndex(row._uid, i)   // 该下标有专门映射行
          let useRow = null
          if (specific && hasRealMapping(specific)) {
            // 该下标真正配置了返回字段（至少一个字段改名）：用该下标的配置映射
            useRow = specific
          } else if (tpl) {
            // 该下标没真正配置：仅当真实结构与 list[0] 一致才复用 list[0] 模板
            const currentItem = rawArr[i]
            if (sameStructure(templateItem, currentItem)) {
              useRow = tpl   // 复用 list[0] 结构，但取实际第 i 项的值
            }
            // 结构不一致（如 list[0] 是对象1、list[i] 是对象2）→ useRow 保持 null，不复用，兜底为空
          }
          if (useRow) {
            arr.push(buildNode(useRow, rawArr[i]))
          } else {
            arr.push(null)   // 不单独配置且结构不一致，兜底为空（与后端一致，避免错把对象2按对象1字段取数）
          }
        }
        return arr
      }
      // 无原始响应时退化：按现有 list[0] 结构展示
      const arr = []
      if (children) {
        for (const child of children) {
          const idx = parseInt(child.fieldName) || 0
          while (arr.length <= idx) arr.push(null)
          arr[idx] = buildNode(child, undefined)
        }
      }
      return arr
    } else if (row.kind === 'object') {
      const obj = {}
      const rawObj = (rawValue && typeof rawValue === 'object' && !Array.isArray(rawValue)) ? rawValue : null
      if (children) {
        for (const child of children) {
          // 有返回字段名(outputName)用 outputName，否则用原始字段名(fieldName)
          const key = child.outputName || child.fieldName
          const childRaw = rawObj ? rawObj[child.fieldName] : undefined
          obj[key] = buildNode(child, childRaw)
        }
      }
      return obj
    } else {
      // leaf：优先取原始响应的真实值，否则回退到示例值
      if (rawValue !== undefined && rawValue !== null) return rawValue
      let val = row.sampleValue
      if (val !== '' && val !== null && val !== undefined) {
        try { val = JSON.parse(val) } catch { /* 非JSON字符串保持原样 */ }
      }
      return val
    }
  }

  // 从根节点开始构建
  const rootNodes = rows.filter(r => r.parentId == null || !uidToRow.has(r.parentId))
  // 最外层为数组：以数组形式重建（按后端实际返回的数组长度逐项映射，与嵌套数组一致）
  const rootArray = rootNodes.find(r => r.kind === 'array' && r.fieldName === '(root)')
  let output
  if (rootArray) {
    output = JSON.stringify(buildNode(rootArray, Array.isArray(raw) ? raw : undefined), null, 2)
  } else {
    const result = {}
    for (const r of rootNodes) {
      if (r.fieldName && r.fieldName !== '(root)') {
        const key = r.outputName || r.fieldName
        const rootRaw = (raw && typeof raw === 'object' && !Array.isArray(raw)) ? raw[r.fieldName] : undefined
        result[key] = buildNode(r, rootRaw)
      }
    }
    output = JSON.stringify(result, null, 2)
  }
  _previewCache = output
  _previewCacheKey = structKey
  _previewCacheRaw = raw
  return output
})

// 从保存的响应映射回填步骤3。
// 数据源是区块的 **meta**：它按前序遍历记录了全部字段（含未配映射的），
// 每项含 field(后端原名) / mapped(返回名) / type / sample / description —— 与 API 配置页完全一致。
// 不能只从 data 恢复：data 只存"配了返回名"的节点，未配置的字段会整棵丢失。
function fillMappingStep(dto) {
  const meta = parseBlock(dto.responseMappingJson).meta
  // 旧配置里可能存了远超前 N 条的记录，rowsFromMeta 会按同一条规则裁掉，
  // 这里把「被裁掉了」明确告诉用户，免得以为配置丢了
  const limitInfo = metaRecordLimitInfo(meta)
  outputParamRows.value = rowsFromMeta(meta)
  applyDefaultCollapse(outputParamRows.value)

  // 从行重建原始响应体（供预览面板和编辑重算使用）
  responseTruncateInfo.value = limitInfo
    ? { payload: null, truncated: true, total: limitInfo.count, shown: RESPONSE_RECORD_LIMIT, path: limitInfo.path }
    : null
  _testResponseBody = buildOriginalBodyFromRows(outputParamRows.value)
  testResponseJson.value = _testResponseBody ? JSON.stringify(_testResponseBody, null, 2) : ''
  refreshPreviewRows(true)
}

// ============ 下拉框选项 ============
const _DEFAULT_PARAM_TYPE = [
  { label: 'string', value: 'string' },
  { label: 'byte', value: 'byte' },
  { label: 'short', value: 'short' },
  { label: 'int', value: 'int' },
  { label: 'long', value: 'long' },
  { label: 'float', value: 'float' },
  { label: 'double', value: 'double' },
  { label: 'decimal', value: 'decimal' },
  { label: 'bool', value: 'bool' },
  { label: 'date', value: 'date' },
  { label: 'datetime', value: 'datetime' },
  { label: 'object', value: 'object' },
  { label: 'array', value: 'array' }
]
// 金蝶请求方法（后端字典下发）
const kingdeeOperationTypeOptions = ref([])
// Body 参数类型（复用 API 配置的 bodyParamType 字典，缺失时用默认值兜底）
const bodyParamTypeOptions = ref([..._DEFAULT_PARAM_TYPE])

// 统一选项字段名（兼容后端 PascalCase / camelCase）；保留 isTrueByLable 供「字段是否必填/可隐藏」判断
// 注意：后端用 System.Text.Json + CamelCase，ISTrue → isTrue（首字母小写，非 iSTrue），需做大小写不敏感解析
function normalizeOptions(list) {
  if (!Array.isArray(list)) return []
  return list
    .map(o => {
      const raw = o.isTrueByLable ?? o.IsTrueByLable ?? null
      let isTrue = true
      let lable = ''
      if (raw && typeof raw === 'object') {
        for (const k of Object.keys(raw)) {
          const lk = k.toLowerCase()
          if (lk === 'lable' || lk === 'label') lable = String(raw[k] ?? '').toLowerCase()
          else if (lk.includes('istrue')) {
            const v = raw[k]
            isTrue = !(v === false || v === 'false' || v === 'False')
          }
        }
      }
      return {
        label: o.label ?? o.Label ?? '',
        value: o.value ?? o.Value ?? '',
        isTrueByLable: raw ? { lable, isTrue } : null
      }
    })
    .filter(o => o.value !== '')
}

async function loadKingdeeOptions() {
  try {
    const resp = await getKingdeeSelectOptions()
    const data = resp.data ?? resp
    kingdeeOperationTypeOptions.value = normalizeOptions(data?.kingdeeOperationType ?? data?.KingdeeOperationType)
  } catch (e) {
    kingdeeOperationTypeOptions.value = []
  }
}

// ============ 金蝶业务id 是否必填（同时决定输入框是否展示）============
// 依据后端字典 kingdeeOperationType 中选中项的 IsTrueByLable：
// 仅当 Lable=="formid" 且 ISTrue=false 时，业务id 非必填且隐藏。
const isFormIdRequired = computed(() => {
  const opt = kingdeeOperationTypeOptions.value.find(o => o.value === kingdee.operationType)
  const it = opt?.isTrueByLable
  if (it && it.lable === 'formid') {
    return !!it.isTrue
  }
  return true
})
// 当业务id不再需要时，清空其内容（隐藏即视为不传），兼容「切换/字典延迟加载」两种场景
watch(
  () => `${kingdee.operationType}|${kingdeeOperationTypeOptions.value.map(o => o.value).join(',')}`,
  () => {
    if (!isFormIdRequired.value) kingdee.formId = ''
  }
)

// ============ 全局参数（供 金蝶SDK授权配置 / 请求Body 引用 {{global.key}}）============
const globalPropertiesList = ref([])
// 全局参数是否已查询返回：未返回前一律不判定 {{global.xxx}} 引用，避免误报"不存在的全局参数"
const globalPropertiesLoaded = ref(false)
async function loadGlobalProperties() {
  try {
    const res = await listGlobalProperties({ pageNum: 1, pageSize: 1000 })
    globalPropertiesList.value = res.data?.result || res.data?.rows || res.data || []
  } catch (e) {
    // 加载失败则忽略，下拉框中无全局参数选项
  } finally {
    // 请求结束即视为就绪（失败时交由后端兜底校验），避免前端一直拿空列表误报
    globalPropertiesLoaded.value = true
  }
}

// ============ Body 参数树 → 金蝶请求 JSON（与 API 出站 Body 的 JSON 生成规则一致） ============
function treeRowsToJsonObject(rows) {
  const result = {}
  for (const row of rows || []) {
    const key = row.outName || ''
    if (!key) continue
    const type = row.outType || 'string'
    if (type === 'object') {
      result[key] = row.children ? treeRowsToJsonObject(row.children) : {}
    } else if (type === 'array') {
      result[key] = row.children ? treeRowsToJsonArray(row.children) : []
    } else {
      result[key] = convertLeafValue(row.transform, type)
    }
  }
  return result
}

function treeRowsToJsonArray(children) {
  const arr = []
  const objItems = {}
  for (const child of children || []) {
    const key = child.outName || ''
    const type = child.outType || 'string'
    let val
    if (type === 'object') val = child.children ? treeRowsToJsonObject(child.children) : {}
    else if (type === 'array') val = child.children ? treeRowsToJsonArray(child.children) : []
    else val = convertLeafValue(child.transform, type)
    if (/^\d+$/.test(key)) {
      const idx = parseInt(key)
      while (arr.length <= idx) arr.push(undefined)
      arr[idx] = val
    } else if (key) {
      objItems[key] = val
    }
  }
  if (Object.keys(objItems).length > 0) arr.push(objItems)
  return arr.map(v => (v === undefined ? '' : v))
}

// 叶子值按类型转换（与 API 出站 Body 的 JSON 预览保持一致）
function convertLeafValue(raw, type) {
  let val = raw || ''
  if (!val) return val
  try {
    if (['int', 'byte', 'short', 'long'].includes(type)) val = parseInt(val) || 0
    else if (['float', 'double', 'decimal'].includes(type)) val = parseFloat(val) || 0
    else if (type === 'bool') val = val === 'true' || val === true
  } catch {
    // 转换失败保持原字符串
  }
  return val
}

// ============ 验证授权 ============
const authChecking = ref(false)
const authChecked = ref(false)
const authSuccess = ref(false)
const authMsg = ref('')

function resetAuthResult() {
  authChecked.value = false
  authSuccess.value = false
  authMsg.value = ''
}

async function handleCheckAuth() {
  if (authTreeRows.value.length === 0) {
    proxy.$modal.msgWarning('请先填写金蝶SDK第三方授权配置')
    return
  }
  const cfg = paramRowsToBlock(serializeKingdeeParamRows(authTreeRows.value))
  authChecking.value = true
  try {
    const resp = await checkKingdeeAuth({ kingdeeConfigJson: cfg })
    const data = resp.data ?? resp
    authChecked.value = true
    authSuccess.value = data?.isSuccess ?? data?.IsSuccess ?? false
    authMsg.value = authSuccess.value
      ? '授权验证通过'
      : (data?.errorMsg || data?.ErrorMsg || '授权验证失败')
  } catch (err) {
    authChecked.value = true
    authSuccess.value = false
    authMsg.value = '验证授权异常：' + (err?.message || err)
  } finally {
    authChecking.value = false
  }
}

// ============ 测试请求 ============
const executing = ref(false)
const executed = ref(false)
const testSuccess = ref(false)
const testResultMsg = ref('')
const testTime = ref(0)
const testSize = ref('0 B')
const testFormId = ref('')
const testResponseJson = ref('')

// ============ 超大响应保护：只展示 data 里的前 N 条（与 API 配置页口径一致）============
// 下游一次性返回几百上千条时，全量展开成映射行 + 全量 JSON 文本会把页面卡死。
// 这里统一截断到前 N 条（展示与映射共用同一份数据），并在界面上红字提示用户去设分页参数。
const RESPONSE_DISPLAY_LIMIT = 10
// 同一条「前 N 条」规则也套用到映射行构建与保存/加载：数组每个层级最多取前 N 条记录。
// 否则几百条记录会被全量展平成上万行 —— 保存时组装映射是 O(n²)，会把界面直接卡死。
const RESPONSE_RECORD_LIMIT = RESPONSE_DISPLAY_LIMIT
const DATA_LIST_KEYS = ['list', 'rows', 'items', 'records', 'data', 'result', 'content']
// 截断信息：null = 本次响应未截断
const responseTruncateInfo = ref(null)

/** 在 data 对象里挑出承载数据列表的数组字段名 */
function pickDataListKey(data) {
  for (const k of DATA_LIST_KEYS) {
    if (Array.isArray(data[k])) return k
  }
  for (const k of Object.keys(data)) {
    if (Array.isArray(data[k])) return k
  }
  return ''
}

/**
 * 把响应体里「data 包着的数据列表」截断到前 limit 条。
 * 返回 { payload, truncated, total, shown, path }（未命中或未超限时 truncated=false，payload 原样返回）。
 */
function limitResponsePayload(payload, limit = RESPONSE_DISPLAY_LIMIT) {
  const none = { payload, truncated: false, total: 0, shown: 0, path: '' }
  if (!payload || typeof payload !== 'object') return none

  if (Array.isArray(payload)) {
    if (payload.length <= limit) return none
    return { payload: payload.slice(0, limit), truncated: true, total: payload.length, shown: limit, path: '(root)' }
  }

  if (!Object.prototype.hasOwnProperty.call(payload, 'data')) return none
  const data = payload.data

  if (Array.isArray(data)) {
    if (data.length <= limit) return none
    return {
      payload: { ...payload, data: data.slice(0, limit) },
      truncated: true, total: data.length, shown: limit, path: 'data'
    }
  }

  if (data && typeof data === 'object') {
    const key = pickDataListKey(data)
    if (!key) return none
    const arr = data[key]
    if (arr.length <= limit) return none
    return {
      payload: { ...payload, data: { ...data, [key]: arr.slice(0, limit) } },
      truncated: true, total: arr.length, shown: limit, path: `data.${key}`
    }
  }
  return none
}

// 给 JsonPreview 的红字提示（未截断时为空串，组件不占位）
const responseTruncateNotice = computed(() => {
  const info = responseTruncateInfo.value
  if (!info || !info.truncated) return ''
  const where = info.path && info.total ? `（${info.path} 共 ${info.total} 条）` : ''
  return `响应数据量过大${where}，此处只展示前 ${info.shown} 条：由于返还量过多无法显示全部字段，如果需要展示全部字段，请自行设置分页参数。`
})

// 全量格式化/展示标记：大响应格式化期间给用户可见的 loading
// （展示端由 JsonPreview 虚拟滚动承载全量美化文本，不再截断/省略大响应内容）
const formatting = ref(false)

function formatSize(bytes) {
  if (bytes == null || bytes <= 0) return '0 B'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(2)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

function clearTestResult() {
  executed.value = false
  testSuccess.value = false
  testResultMsg.value = ''
  testTime.value = 0
  testSize.value = '0 B'
  testFormId.value = ''
  testResponseJson.value = ''
  mappingNotice.value = ''
  responseTruncateInfo.value = null
  formatting.value = false
  _testResponseBody = null // 释放大响应解析对象内存
}

async function handleTestRequest() {
  if (authTreeRows.value.length === 0) {
    proxy.$modal.msgWarning('请先填写金蝶SDK第三方授权配置')
    return
  }
  if (isFormIdRequired.value && !(kingdee.formId || '').trim()) {
    proxy.$modal.msgWarning('请先填写金蝶业务id')
    return
  }
  if (!kingdee.operationType) {
    proxy.$modal.msgWarning('请先选择金蝶请求方法')
    return
  }
  if (treeBuilding.value) {
    proxy.$modal.msgWarning('参数树正在构建中，请稍后再试')
    return
  }

  executing.value = true
  executed.value = false
  mappingNotice.value = ''
  try {
    const dto = {
      connectBridgeInfoId: Number(bridgeId.value) || 0,
      formId: kingdee.formId.trim(),
      operationType: kingdee.operationType,
      kingdeeConfigJson: paramRowsToBlock(serializeKingdeeParamRows(authTreeRows.value)),
      enterHeaderJson: paramRowsToBlock(serializeKingdeeEnterHeader(inbound.inputParams)),
      enterBodyJson: paramRowsToBlock(serializeKingdeeParamRows(inboundBodyTreeRows.value)),
      requestBodyJson: paramRowsToBlock(serializeKingdeeParamRows(bodyTreeRows.value))
    }
    const resp = await testBridgeKingdeeSDK(dto)
    const result = resp.data ?? resp
    testSuccess.value = result?.success ?? result?.Success ?? false
    testTime.value = result?.elapsedMilliseconds ?? result?.ElapsedMilliseconds ?? 0
    testSize.value = formatSize(result?.responseSize ?? result?.ResponseSize ?? 0)
    testFormId.value = result?.formId ?? result?.FormId ?? ''
    const raw = result?.responseJson ?? result?.ResponseJson ?? ''

    testResultMsg.value = testSuccess.value
      ? '金蝶SDK调用成功'
      : (result?.errorMessage || result?.ErrorMessage || '金蝶SDK调用失败')
    executed.value = true

    // 把测试响应交给 AI（写进会话工作区）—— 第 3 段生成响应映射时 AI 会用 workspace_get 读它
    try {
      aiDraft.uploadTestResult(raw ? JSON.parse(raw) : {})
    } catch {
      aiDraft.uploadTestResult({ raw: String(raw || '') })
    }

    // 超大响应保护：先按「data 里的前 N 条」截断，再美化展示（否则全量展开会把页面卡死）；
    // 截断后的文本仍交给 JsonPreview 虚拟滚动渲染
    formatting.value = true
    await new Promise(resolve => setTimeout(resolve, 0))
    try {
      if (raw) {
        const parsedBody = JSON.parse(raw)
        // 展示与映射共用同一份截断后的数据，保证「看到的就是映射用的」
        const limited = limitResponsePayload(parsedBody)
        responseTruncateInfo.value = limited.truncated ? limited : null
        _testResponseBody = limited.payload
        testResponseJson.value = JSON.stringify(limited.payload, null, 2)
        buildOutputParamRows(limited.payload)
      } else {
        _testResponseBody = null
        responseTruncateInfo.value = null
        testResponseJson.value = ''
        outputParamRows.value = []
      }
    } catch {
      // 非合法 JSON：完整原文原样展示
      _testResponseBody = null
      responseTruncateInfo.value = null
      testResponseJson.value = raw || ''
      if (raw !== '') {
        buildOutputParamRows({ value: raw })
      } else {
        outputParamRows.value = []
      }
    } finally {
      formatting.value = false
    }
  } catch (err) {
    testSuccess.value = false
    testResultMsg.value = '测试请求异常：' + (err?.message || err)
    executed.value = true
  } finally {
    executing.value = false
  }
}

// ============ 保存（新增/修改：按 connectBridgeInfoId 落库） ============
async function handleSave() {
  if (treeBuilding.value) {
    proxy.$modal.msgWarning('参数树正在构建中，请稍后再试')
    return
  }
  if (!validateInboundPathSuffix()) return
  if (isFormIdRequired.value && !(kingdee.formId || '').trim()) {
    proxy.$modal.msgWarning('请先填写金蝶业务id')
    return
  }
  if (!kingdee.operationType) {
    proxy.$modal.msgWarning('请先选择金蝶请求方法')
    return
  }
  const inboundErrors = validateInboundRefs()
  if (inboundErrors.length) {
    proxy.$modal.msgWarning(inboundErrors[0])
    return
  }
  saving.value = true
  try {
    // 只提交后端 ConnectBridgeKingdeeSDKConfigDto 契约内的字段：
    // - DataJson（enterHeader/enterBody/requestBody 的聚合串）由后端实体自行拼装，前端不传；
    // - KingdeeConfig / MappedResponses 不在 DTO 契约里，传了也会被忽略；
    //   响应映射后端只认 responseMappingJson 区块，无需再传映射行数组。
    const dto = {
      connectBridgeInfoId: Number(bridgeId.value) || 0,
      formId: (kingdee.formId || '').trim(),
      operationType: kingdee.operationType,
      // 入站接口路径：只提交输入框内容（/api 之后的自定义段，含开头 /），前缀 /api 由运行期拼接
      enterPath: (inboundPathSuffix.value || '').trim(),
      kingdeeConfigJson: paramRowsToBlock(serializeKingdeeParamRows(authTreeRows.value)),
      enterHeaderJson: paramRowsToBlock(serializeKingdeeEnterHeader(inbound.inputParams)),
      enterBodyJson: paramRowsToBlock(serializeKingdeeParamRows(inboundBodyTreeRows.value)),
      requestBodyJson: paramRowsToBlock(serializeKingdeeParamRows(bodyTreeRows.value)),
      responseMappingJson: mappingRowsToBlock(outputParamRows.value)
    }
    await updateBridgeKingdeeSDKConfig(dto)
    proxy.$modal.msgSuccess('保存成功')
    router.back()
  } catch (e) {
    proxy.$modal.msgError('保存失败：' + (e?.message || ''))
  } finally {
    saving.value = false
  }
}

// ============ 入站接口地址 ============
// 固定前缀：只做输入框前缀展示，不落库；自定义段（含开头 /）存 connect_bridge_info.url
const INBOUND_URL_PREFIX = '/api'
// 入站自定义路径（含开头 /）——输入框内容即落库内容
const inboundPathSuffix = ref('')
// 完整入站地址（展示用）= 固定前缀 /api + 自定义路径
const inboundUrl = computed(() => INBOUND_URL_PREFIX + (inboundPathSuffix.value || '').trim())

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

// 必填校验：路径为空时拦截，下一步与保存前都会调用
function validateInboundPathSuffix() {
  if (!(inboundPathSuffix.value || '').trim()) {
    proxy.$modal.msgWarning('请填写入站接口路径')
    return false
  }
  return true
}

// 下一步：步骤1（入站接口）需先通过路径必填校验
function handleNextStep() {
  if (activeStep.value === 0 && !validateInboundPathSuffix()) return
  activeStep.value++
}

// 固定下拉选项（前端假数据）
const methodOptions = [{ label: 'POST', value: 'POST' }]
const contentTypeOptions = [{ label: 'application/json', value: 'application/json' }]
const paramLocationOptions = [
  { label: 'Header', value: 'header' },
  { label: 'Body', value: 'body' }
]
const standaloneParamTypeOptions = [
  { label: 'string', value: 'string' },
  { label: 'number', value: 'number' },
  { label: 'boolean', value: 'boolean' },
  { label: 'object', value: 'object' },
  { label: 'array', value: 'array' }
]
const paramNameExamplesEnter = { header: ['Authorization'], body: ['userId'] }

const inbound = reactive({
  method: 'POST',
  contentType: 'application/json',
  inputParams: []
})
const inboundBodyTreeRows = ref([])
const inboundBodyTreeRef = ref(null)

// Body 类区块回填已改为直接写 v-model 行（见 flatDtosToTreeRows / loadBridgeKingdeeSDKConfig），
// 不再需要"纯值 JSON 暂存 + loadJson"那套 —— 那条路会把必填标记与描述丢掉。

// 入站参数（含位置前缀）用于请求 Body 的「入参变量」级联下拉。
// name 加上位置前缀（header.Authorization），与后端 {{header.xxx}}/{{body.xxx}} 解析保持一致；
// 直接传裸 name 会导致级联生成的 {{name}} 无法被后端映射解析。
const kingdeeEnterInputParams = computed(() => {
  return (inbound.inputParams || []).map(p => ({
    ...p,
    name: (p.location || 'header') + '.' + (p.name || ''),
    key: p.name,
    parentId: -1,
    children: 0
  }))
})

// 默认入站路径 /{连接器ID}（完整地址 = /api + 该段）；用户可自行改成别的路径
function autoFillInboundPath() {
  inboundPathSuffix.value = bridgeId.value ? '/' + bridgeId.value : ''
}

function addInParam(location = 'header') {
  inbound.inputParams.push({
    _id: genFid(),
    name: '',
    _prevName: '',
    type: 'string',
    location,
    required: false,
    defaultValue: '',
    desc: '',
    _insertGlobal: '',
    _defaultParseHint: '',
    _defaultParseHintWarn: false
  })
}
function removeInParam(_id) {
  const idx = inbound.inputParams.findIndex(p => p._id === _id)
  if (idx >= 0) inbound.inputParams.splice(idx, 1)
}

const _duplicateNames = computed(() => {
  const counts = {}
  inbound.inputParams.forEach(p => { if (p.name) counts[p.name] = (counts[p.name] || 0) + 1 })
  return new Set(Object.keys(counts).filter(k => counts[k] > 1))
})
function isDuplicateInParamName(row) { return !!row.name && _duplicateNames.value.has(row.name) }
function getEnterParamNamePlaceholder(row) {
  const examples = paramNameExamplesEnter[row.location] || []
  const emptyRows = inbound.inputParams.filter(p => p.location === row.location && !p.name)
  const idx = emptyRows.findIndex(p => p._id === row._id)
  return examples[idx % examples.length] || '如：paramName'
}
function fillEnterParamNameOnTab(row) {
  if (row.name) return
  const ph = getEnterParamNamePlaceholder(row)
  if (ph && ph !== '如：paramName') row.name = ph
}
function onInParamNameChange(row, newName) {
  const oldName = row._prevName
  if (newName && oldName !== newName) {
    const isDup = inbound.inputParams.some(p => p._id !== row._id && p.name === newName)
    if (isDup) {
      proxy.$modal.msgWarning(`参数名「${newName}」已存在，已换回「${oldName || '原名'}」`)
      row.name = oldName || ''
      return
    }
  }
  row._prevName = newName
}

function parseDefaultValueRefs(defaultValue) {
  const valid = []
  const invalid = []
  if (!defaultValue) return { valid, invalid }
  const globalKeySet = new Set(globalPropertiesList.value.map(g => g.key))
  const matches = [...defaultValue.matchAll(/(?<!\\)\{\{([^}.\s]+)((?:\.[^}\s]+|\[\d+\])*)\}\}/g)]
  for (const m of matches) {
    // 只认 {{global.xxx}} 写法：首段必须是 global，key 取紧随其后的第一段
    if ((m[1] || '').toLowerCase() !== 'global') continue
    const key = (m[2] || '').replace(/^\./, '').split(/[.[]/)[0]
    if (key) {
      if (globalKeySet.has(key)) valid.push(m[0])
      else invalid.push(m[0])
    }
  }
  return { valid: [...new Set(valid)], invalid: [...new Set(invalid)] }
}
function onDefaultValueChange(row, val) {
  // 全局参数尚未查询返回：先不判定引用，避免误报"不存在的全局参数"
  // （返回后由 globalPropertiesLoaded 的 watch 统一复核）
  if (!globalPropertiesLoaded.value) {
    row._defaultParseHint = ''
    row._defaultParseHintWarn = false
    return
  }
  const { valid, invalid } = parseDefaultValueRefs(val)
  if (valid.length === 0 && invalid.length === 0) {
    row._defaultParseHint = ''
    row._defaultParseHintWarn = false
  } else if (invalid.length > 0) {
    row._defaultParseHint = `⚠ 不存在的全局参数：${invalid.join('、')}`
    row._defaultParseHintWarn = true
  } else {
    row._defaultParseHint = `✓ 引用 ${valid.length} 个全局参数：${valid.join('、')}`
    row._defaultParseHintWarn = false
  }
}
function hasInvalidGlobalRef(row) { return !!row._defaultParseHintWarn }
function isRequiredButNoDefault(row) { return !!row.required && !row.defaultValue }
function insertVarToDefault(row, varName) {
  const newVal = (row.defaultValue || '') + varName
  row.defaultValue = newVal
  row._insertGlobal = ''
  onDefaultValueChange(row, newVal)
}

const inboundParamsByLocation = computed(() => {
  const map = {}
  for (const p of inbound.inputParams) {
    const loc = p.location || 'header'
    if (!map[loc]) map[loc] = []
    map[loc].push(p)
  }
  return map
})
const inboundMethodTag = computed(() => {
  const map = { GET: 'success', POST: 'primary', PUT: 'warning', DELETE: 'danger', PATCH: 'info' }
  return map[inbound.method] || 'info'
})

// 入站默认值全局参数引用校验（保存前拦截）
function validateInboundRefs() {
  // 全局参数未查询返回时不判定，避免保存/测试时误报"不存在的全局参数"
  if (!globalPropertiesLoaded.value) return []
  const errors = []
  const globalKeySet = new Set(globalPropertiesList.value.map(g => g.key))
  const refRe = /(?<!\\)\{\{([^}.\s]+)((?:\.[^}\s]+|\[\d+\])*)\}\}/g
  for (const p of inbound.inputParams) {
    if (!p.defaultValue) continue
    refRe.lastIndex = 0
    let m
    while ((m = refRe.exec(p.defaultValue)) !== null) {
      // 全局参数引用统一写作 {{global.xxx}}，校验时剥掉 global. 前缀按全局参数 key 比对
      const inner = (m[1] || '').toLowerCase() === 'global'
        ? (m[2] || '').replace(/^\./, '')
        : m[1] + (m[2] || '')
      const rootKey = inner.split(/[.[]|$/)[0]
      if (!globalKeySet.has(rootKey)) errors.push(`入参「${p.name}」默认值中的全局参数 ${m[0]} 未配置对应映射（请检查全局参数 key）`)
    }
  }
  return errors
}

// 全局参数查询返回后，统一复核入站 Header 默认值里的引用提示，
// 纠正"全局参数未就绪"窗口期内产生的提示缺失/误报
watch(globalPropertiesLoaded, (ready) => {
  if (!ready) return
  inbound.inputParams.forEach(row => onDefaultValueChange(row, row.defaultValue))
})

// 入站参数行 ↔ 可序列化结构（去除仅 UI 使用的临时字段）
function deserializeInboundParams(rows) {
  return (rows || []).map(p => {
    // 兼容后端 ConnectBridgeKingdeeSDKParamDto（camelCase）与历史前端结构
    const isDto = p && (p.paramKey !== undefined || p.paramValue !== undefined)
    const name = isDto ? (p.paramKey || '') : (p.name || '')
    return {
      _id: p._id || p.id || genFid(),
      name,
      _prevName: name,
      type: isDto ? (p.dataType || 'string') : (p.type || 'string'),
      location: 'header',
      required: isDto ? (p.isRequired === 1 || p.isRequired === true) : !!p.required,
      defaultValue: isDto ? (p.paramValue || '') : (p.defaultValue || ''),
      desc: isDto ? (p.description || '') : (p.desc || ''),
      _insertGlobal: '',
      _defaultParseHint: '',
      _defaultParseHintWarn: false
    }
  })
}
// 入站 Header 参数 → 后端 ConnectBridgeKingdeeSDKParamDto 扁平列表
// 字段名统一小驼峰 camelCase，与后端 Newtonsoft CamelCasePropertyNamesContractResolver 输出契约一致
function serializeKingdeeEnterHeader(params) {
  return (params || [])
    .filter(p => (p.location || 'header') === 'header')
    .map((p, idx) => {
      const item = {
        id: idx + 1,
        paramKey: p.name || '',
        paramValue: p.defaultValue ?? '',
        dataType: p.type || 'string'
      }
      if (p.required) item.isRequired = 1
      if (p.desc) item.description = p.desc
      return item
    })
}

// BodyParamTree 嵌套行 → 后端 ConnectBridgeKingdeeSDKParamDto 扁平列表
// 递归展平：容器行（object/array）仅占位、不写 paramValue；叶子行写 paramValue + dataType；
// 仅在确有值时才带 isRequired / description / kind / parentId（与后端默认值对齐）
function serializeKingdeeParamRows(treeRows) {
  const list = []
  let idSeq = 0
  const walk = (nodes, parentId) => {
    for (const node of (nodes || [])) {
      const id = ++idSeq
      const isContainer = node.outType === 'object' || node.outType === 'array'
      const item = {
        id,
        paramKey: node.outName ?? '',
        paramValue: isContainer ? '' : (node.transform ?? ''),
        dataType: node.outType ?? 'string'
      }
      if (node.required) item.isRequired = 1
      if (node.outDesc) item.description = node.outDesc
      if (isContainer) item.kind = node.outType
      if (parentId != null && parentId !== -1) item.parentId = parentId
      list.push(item)
      if (isContainer && node.children && node.children.length) walk(node.children, id)
    }
  }
  walk(treeRows, -1)
  return list
}

// 后端 ConnectBridgeKingdeeSDKParamDto 扁平列表 → BodyParamTree 的行数组（直接回填 v-model）。
// 与"转纯值 JSON 再 loadJson"不同，这里**完整保留元数据**：
// isRequired(必填) / dataType(类型) / description(描述) / kind(层级)，只有值按类型还原。
function flatDtosToTreeRows(flatDtos) {
  if (!flatDtos || !flatDtos.length) return []
  const byId = new Map(flatDtos.map(d => [d.id, d]))
  const childrenOf = new Map()
  const roots = []
  for (const d of flatDtos) {
    const pid = d.parentId == null ? -1 : Number(d.parentId)
    if (pid < 0 || !byId.has(pid)) roots.push(d)
    else {
      if (!childrenOf.has(pid)) childrenOf.set(pid, [])
      childrenOf.get(pid).push(d)
    }
  }
  const build = (d) => {
    const isContainer = d.kind === 'object' || d.kind === 'array'
    let kids = childrenOf.get(d.id) || []
    // 数组元素按 parmKey 的下标顺序还原
    if (d.kind === 'array') kids = kids.slice().sort((a, b) => (parseInt(a.paramKey) || 0) - (parseInt(b.paramKey) || 0))
    return {
      _rowId: genFid(),
      outName: d.paramKey ?? '',
      outType: d.dataType || (isContainer ? d.kind : 'string'),
      transform: isContainer ? '' : (d.paramValue ?? ''),
      required: d.isRequired === 1 || d.isRequired === true,
      outDesc: d.description || '',
      children: kids.map(build),
      _insertVar: '',
      _insertGlobal: '',
      _cascaderKey: 0,
      _parseHint: '',
      _parseHintWarn: false
    }
  }
  return roots.map(build)
}

// 后端 ConnectBridgeKingdeeSDKParamDto 扁平列表 → 嵌套 JSON
// 供 BodyParamTree.loadJson 重建树形结构；leaf 值按 dataType 还原为正确 JSON 类型
function deserializeKingdeeParamRowsToJson(flatDtos) {
  if (!flatDtos || !flatDtos.length) return {}
  const byId = new Map()
  for (const d of flatDtos) byId.set(d.id, d)
  const childrenOf = new Map()
  const roots = []
  for (const d of flatDtos) {
    const pidNum = d.parentId == null ? -1 : Number(d.parentId)
    if (pidNum < 0 || !byId.has(pidNum)) roots.push(d)
    else {
      if (!childrenOf.has(pidNum)) childrenOf.set(pidNum, [])
      childrenOf.get(pidNum).push(d)
    }
  }
  const leafValue = (val, type) => {
    if (val == null) return ''
    if (['int', 'byte', 'short', 'long'].includes(type)) { const n = parseInt(val); return isNaN(n) ? val : n }
    if (['float', 'double', 'decimal'].includes(type)) { const n = parseFloat(val); return isNaN(n) ? val : n }
    if (type === 'bool') return val === true || val === 'true'
    return val
  }
  const buildValue = (d) => {
    if (d.kind === 'object') {
      const obj = {}
      for (const c of (childrenOf.get(d.id) || [])) obj[c.paramKey] = buildValue(c)
      return obj
    }
    if (d.kind === 'array') {
      const kids = (childrenOf.get(d.id) || []).slice().sort((a, b) => (parseInt(a.paramKey) || 0) - (parseInt(b.paramKey) || 0))
      return kids.map(buildValue)
    }
    return leafValue(d.paramValue, d.dataType)
  }
  if (roots.length === 1 && roots[0].kind === 'object') return buildValue(roots[0])
  const obj = {}
  for (const r of roots) obj[r.paramKey] = buildValue(r)
  return obj
}

// ============ 区块（{"data":{...},"meta":{...}}）与参数行互转 ============
// 区块是前后端契约与存储格式；本页内部沿用参数行模型，读写边界各转一次。
// 路径规则与后端 meta 键一致：根用 key；父为 object 用 .key；父为 array 用 [索引]。
function parseBlock(json) {
  try { return JSON.parse(json || '{}') || {} } catch { return {} }
}
function valueToText(val) {
  if (val === null || val === undefined) return ''
  return typeof val === 'object' ? JSON.stringify(val) : String(val)
}
function guessType(val) {
  if (typeof val === 'number') return Number.isInteger(val) ? 'int' : 'double'
  if (typeof val === 'boolean') return 'bool'
  return 'string'
}
// 文本 → 按声明类型还原为 JSON 值（含 {{}} 引用时保持字符串）
function coerceValue(val, type) {
  if (val === null || val === undefined || val === '') return ''
  if (typeof val !== 'string') return val
  if (val.includes('{{')) return val
  const t = (type || 'string').toLowerCase()
  if (['int', 'byte', 'short', 'long', 'number'].includes(t)) { const n = parseInt(val); return isNaN(n) ? val : n }
  if (['float', 'double', 'decimal'].includes(t)) { const n = parseFloat(val); return isNaN(n) ? val : n }
  if (t === 'bool' || t === 'boolean') return val === 'true'
  if (t === 'object' || t === 'array') { try { return JSON.parse(val) } catch { return val } }
  return val
}

// 区块 → 参数行（id 从 1 递增，parentId 关联层级；类型/必填/描述取自 meta[路径]）
function blockToParamRows(json) {
  const block = parseBlock(json)
  const data = block.data && typeof block.data === 'object' ? block.data : {}
  const meta = block.meta && typeof block.meta === 'object' ? block.meta : {}
  const rows = []
  let seq = 0
  const walk = (key, value, parentId, path) => {
    const id = ++seq
    const isArr = Array.isArray(value)
    const isObj = value !== null && typeof value === 'object' && !isArr
    const kind = isArr ? 'array' : (isObj ? 'object' : 'leaf')
    const m = meta[path] || {}
    rows.push({
      id,
      parentId,
      paramKey: key,
      paramValue: kind === 'leaf' ? valueToText(value) : '',
      dataType: m.type || (kind === 'leaf' ? guessType(value) : kind),
      isRequired: m.required ? 1 : 0,
      description: m.description || '',
      kind
    })
    if (isObj) for (const [k, v] of Object.entries(value)) walk(k, v, id, `${path}.${k}`)
    else if (isArr) value.forEach((v, i) => walk(String(i), v, id, `${path}[${i}]`))
  }
  for (const [k, v] of Object.entries(data)) walk(k, v, -1, k)
  return rows
}

// 参数行 → 区块 jsonString（data 按 kind/parentId 重建树，meta 按路径汇总）
function paramRowsToBlock(rows) {
  const list = rows || []
  const byId = new Map(list.map(r => [r.id, r]))
  const childrenOf = (pid) => list.filter(r => r.parentId === pid)
  const buildValue = (row) => {
    if (row.kind === 'object') {
      const obj = {}
      for (const c of childrenOf(row.id)) obj[c.paramKey] = buildValue(c)
      return obj
    }
    if (row.kind === 'array') return childrenOf(row.id).map(buildValue)
    return coerceValue(row.paramValue, row.dataType)
  }
  const data = {}
  for (const r of list) {
    const isRoot = r.parentId == null || r.parentId === -1 || !byId.has(r.parentId)
    if (isRoot && r.paramKey) data[r.paramKey] = buildValue(r)
  }
  const meta = {}
  for (const r of list) {
    if (!r.paramKey) continue
    const path = rowPathOf(r, byId)
    if (!path) continue
    meta[path] = {
      type: r.dataType || r.kind || 'string',
      required: !!r.isRequired,
      description: r.description || ''
    }
  }
  return JSON.stringify({ data, meta })
}
// ============ 响应映射：树形行 ↔ 区块 ============
// 响应映射行 → 区块（与 API 配置页同一套结构）
// - data：只放「配了返回字段名」的节点（未配的不进 data，运行时由后端以原始返回为基准原样带出）；
//   数组按元素逐个存（配了的存模板、没配的用 null 占位，尾部 null 去掉），
//   list 套 list / list→object→list 逐层展开；叶子值 = {{该叶子自身的后端字段名}}
//   （不拼父级路径：后端逐层就地改名，且字段名本身可能含点号，拼路径会产生歧义）。
// - meta：**全部字段**都写（含未配映射的），键为后端字段路径，值含
//   field(后端原名) / mapped(返回名，配了才写) / type / sample / description，
//   供重新打开配置时恢复完整字段树（data 只有配了的节点，光靠 data 会丢字段）。
function mappingRowsToBlock(rows) {
  const list = (rows || []).filter(r => r.fieldName || r.outputName)
  const childrenOf = (uid) => list.filter(r => (r.parentId ?? null) === uid)
  const meta = {}

  // 拼接"后端字段路径"：逐层用**原始字段名**（数组元素用下标），与返回名无关
  const pathOf = (row, parentPath, parentIsArray) => {
    const name = String(row.fieldName || '').trim()
    if (parentPath === '') return name
    if (parentIsArray) return `${parentPath}[${name || '0'}]`
    return name ? `${parentPath}.${name}` : parentPath
  }

  const buildNode = (row, path, parentIsArray) => {
    const children = childrenOf(row._uid)
    const isArr = row.kind === 'array'
    const isObj = row.kind === 'object'

    meta[path] = {
      type: isArr ? 'array' : (isObj ? 'object' : (row.outputType || 'string')),
      field: row.fieldName || '',
      sample: row.sampleValue == null ? '' : String(row.sampleValue),
      description: row.description || ''
    }
    if (row.outputName) meta[path].mapped = row.outputName

    if (isArr) {
      const tpl = []
      let hasMapping = false
      // 只提交前 RESPONSE_RECORD_LIMIT 条（同「响应只展示前 N 条」规则）：
      // 旧配置可能存了上百条，全量提交既拖慢组装（O(n²)）又白白撑大请求体
      for (const c of children.slice(0, RESPONSE_RECORD_LIMIT)) {
        const built = buildNode(c, pathOf(c, path, true), true)
        tpl.push(built.tpl)                       // 未配映射的下标用 null 占位
        if (built.hasMapping) hasMapping = true
      }
      while (tpl.length && tpl[tpl.length - 1] === null) tpl.pop()
      return { tpl: hasMapping ? tpl : null, hasMapping }
    }

    if (isObj) {
      const obj = {}
      let hasMapping = !!row.outputName
      for (const c of children) {
        const built = buildNode(c, pathOf(c, path, false), false)
        if (!built.hasMapping) continue           // 未配映射的字段不进 data
        const ck = String(c.outputName || c.fieldName || '').trim() || '0'
        obj[ck] = built.tpl
        hasMapping = true
      }
      return { tpl: hasMapping ? obj : null, hasMapping }
    }

    return {
      tpl: row.outputName ? '{{' + (row.fieldName || '') + '}}' : null,
      hasMapping: !!row.outputName
    }
  }

  const data = {}
  for (const r of childrenOf(null)) {
    const built = buildNode(r, String(r.fieldName || '').trim(), false)
    if (!built.hasMapping) continue
    const key = String(r.outputName || r.fieldName || '').trim()
    if (!key) continue
    data[key] = built.tpl
  }
  return JSON.stringify({ data, meta })
}

// 路径里是否出现「第 N 条之后」的数组下标（如 (root)[12].FMaterialID）。
// 用于加载旧配置时套用与响应展示同一条「前 N 条」规则 —— 历史大配置一打开就会把界面卡死。
function pathExceedsRecordLimit(path, limit = RESPONSE_RECORD_LIMIT) {
  const re = /\[(\d+)\]/g
  let m
  while ((m = re.exec(path)) !== null) {
    if (Number(m[1]) >= limit) return true
  }
  return false
}

// 旧配置 meta 里被「前 N 条」挡掉的记录情况：{ count, path }；未超限返回 null。
// 只用来生成红字提示，不参与裁剪（裁剪由 pathExceedsRecordLimit 完成）。
function metaRecordLimitInfo(meta, limit = RESPONSE_RECORD_LIMIT) {
  let maxIdx = -1
  let where = ''
  const re = /([^.[\]]*)\[(\d+)\]/g
  for (const key of Object.keys(meta || {})) {
    re.lastIndex = 0
    let m
    while ((m = re.exec(key)) !== null) {
      const idx = Number(m[2])
      if (idx > maxIdx) {
        maxIdx = idx
        where = m[1] || '(root)'
      }
    }
  }
  if (maxIdx < limit) return null
  return { count: maxIdx + 1, path: where }
}

// meta（后端字段路径 → field/mapped/type/sample/description，含未配映射的字段）→ 响应映射行。
// meta 键是「前序遍历」写入的（父先于子、同级按原字段顺序），按它的顺序成行即可，
// 这样子行紧跟在父行之后，表格展开/缩进才是正常树形；不要额外排序。
function rowsFromMeta(meta) {
  const rows = []
  const byPath = new Map()
  const fallbackName = (p) => {
    const m = /([^.\[\]]+)\s*$/.exec(String(p || ''))
    return m ? m[1] : ''
  }
  // 同一条「前 N 条」规则：第 N 条之后的记录（下标 >= N）连同其子字段一律不还原
  for (const path of Object.keys(meta || {}).filter(k => k && !pathExceedsRecordLimit(k))) {
    const m = meta[path] || {}
    const kind = m.type === 'array' ? 'array' : (m.type === 'object' ? 'object' : 'leaf')
    const row = {
      _uid: genFid(),
      parentId: null,
      _metaPath: path,
      fieldName: m.field || fallbackName(path),
      kind,
      outputName: m.mapped || '',
      outputType: kind === 'leaf' ? (m.type || 'string') : kind,
      description: m.description || '',
      sampleValue: m.sample == null ? '' : String(m.sample),
      suggestedType: m.type || 'string'
    }
    rows.push(row)
    byPath.set(path, row)
  }

  // 挂父级：从路径最长前缀往前找第一个存在的祖先。
  // 不能只按一级父路径挂 —— 字段名本身可能含点号（如 FMaterialID.FNumber），
  // "(root)[0].FMaterialID.FNumber" 的一级父 "(root)[0].FMaterialID" 并不存在，
  // 只找一级会把这行错挂到根上。
  for (const r of rows) {
    const path = r._metaPath
    delete r._metaPath
    if (!path || path === '(root)') { r.parentId = null; continue }
    let parentPath = null
    for (let i = path.length - 1; i >= 0; i--) {
      const ch = path[i]
      if (ch === '.' || ch === '[') {
        const candidate = path.substring(0, i)
        if (byPath.has(candidate)) {
          parentPath = candidate
          break
        }
      }
    }
    r.parentId = parentPath ? byPath.get(parentPath)._uid : null
  }
  return rows
}

// 沿 parentId 链拼路径（父为 array 用 [索引]，否则 .key）
function rowPathOf(row, byId) {
  const chain = []
  const visited = new Set()
  let cur = row
  while (cur && !visited.has(cur.id)) {
    visited.add(cur.id)
    chain.push(cur)
    cur = byId.get(cur.parentId)
  }
  chain.reverse()
  let path = ''
  chain.forEach((node, i) => {
    if (!node.paramKey) return
    if (path === '') path = (i > 0 && chain[i - 1].kind === 'array') ? `[${node.paramKey}]` : node.paramKey
    else path += chain[i - 1].kind === 'array' ? `[${node.paramKey}]` : `.${node.paramKey}`
  })
  return path
}

// ============ 初始化：先加载下拉字典（保证 operationType 回填时能正确映射到 label），
// 再查询全局参数，最后查询已有金蝶SDK配置回填。
// 顺序不可调换：必须先拿到全局参数再回填配置，否则配置里的 {{global.xxx}}
// 会被误报为"不存在的全局参数"
;(async () => {
  try {
    await loadKingdeeOptions()
    await loadGlobalProperties()
    await loadBridgeKingdeeSDKConfig()
  } finally {
    // 全部就绪后再展示配置表单（失败也解除遮罩，避免页面卡在 loading）
    booting.value = false
  }
})()
</script>

<style scoped>
/* ============ 页面 + AI 助手 外层布局：原页面在左，AI 常驻在右 ============ */
.page-with-ai {
  display: flex;
  gap: 16px;
  align-items: stretch;
}

/* ============ 左右布局 ============ */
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

.step-item.active {
  background: #ecf5ff;
  border: 1px solid #409eff;
}

.step-item.completed { opacity: 0.7; }

.step-icon {
  width: 28px; height: 28px;
  border-radius: 50%;
  display: flex; align-items: center; justify-content: center;
  font-size: 13px; font-weight: 600;
  flex-shrink: 0;
  background: #e4e7ed;
  color: #606266;
  transition: all 0.2s;
}

.step-item.active .step-icon { background: #409eff; color: #fff; }
.step-item.completed .step-icon { background: #67c23a; color: #fff; }

.step-info { line-height: 1.4; }
.step-title { font-size: 14px; font-weight: 500; color: #303133; }
.step-desc { font-size: 12px; color: #909399; margin-top: 2px; }

/* ============ 右侧内容区 ============ */
.right-content {
  flex: 1; min-width: 0;
  display: flex; flex-direction: column;
}

.step-content-anim {
  animation: stepContentFadeIn 0.25s ease-out;
}
@keyframes stepContentFadeIn {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

/* 待开发占位 */
.todo-panel {
  display: flex;
  align-items: center;
  justify-content: center;
  min-height: 360px;
  font-size: 20px;
  color: #909399;
  letter-spacing: 4px;
  border: 1px dashed #dcdfe6;
  border-radius: 8px;
  background: #fafafa;
}

.bottom-actions {
  margin-top: auto;
  padding-top: 20px;
  display: flex; justify-content: flex-end; gap: 12px;
  border-top: 1px solid #e4e7ed;
}

/* ============ 表单 ============ */
.config-form { max-width: 900px; }
.form-tip { font-size: 12px; color: #909399; margin-top: 4px; }
.form-tip.warn { color: #e6a23c; }

/* ============ 提示文案字体统一 ============ */
/* el-alert 同时带 title + description 时，标题默认会被放大到 16px；这里统一为 14px 常规字重，与其它提示保持一致 */
.tip-alert :deep(.el-alert__title),
.tip-alert :deep(.el-alert__description) {
  font-size: 14px;
  font-weight: 400;
  line-height: 1.6;
}

/* ============ JSON 预览 ============ */
.json-preview {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 16px;
  border-radius: 4px;
  overflow-x: auto;
  font-size: 13px; line-height: 1.6;
  margin: 0;
  max-height: 400px;
  overflow-y: auto;
}

/* ============ 响应对比面板 ============ */
.compare-panel {
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  overflow: hidden;
}

.compare-title {
  background: #f5f7fa;
  padding: 8px 12px;
  font-size: 13px;
  font-weight: 500;
  color: #606266;
  border-bottom: 1px solid #e4e7ed;
}

.json-preview-compare {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 12px;
  overflow-x: auto;
  font-size: 12px; line-height: 1.5;
  margin: 0;
  max-height: 360px;
  overflow-y: auto;
  border-radius: 0;
}
.json-formatting-tip {
  background: #1e1e1e;
  color: #d4d4d4;
  padding: 16px;
  border-radius: 4px;
  font-size: 13px;
}
.json-preview-empty {
  color: #909399;
  font-size: 13px;
  padding: 16px;
  background: #f5f7fa;
  border-radius: 4px;
}

/* 类型标志：与 body 参数树 type-tag 尺寸一致 */
.type-tag {
  flex-shrink: 0;
  font-size: 11px;
  height: 22px;
  line-height: 20px;
  padding: 0 6px;
}

/* 容器行（array/object）：行底色与 body 参数树统一 + 全黑字体 */
:deep(.object-row td) {
  background: rgba(64, 158, 255, 0.06);
  color: #000;
  font-weight: 500;
}
:deep(.array-row td) {
  background: rgba(230, 162, 60, 0.06);
  color: #000;
  font-weight: 500;
}

/* ============ 行收缩三角 + 右键菜单 ============ */
.collapse-toggle {
  cursor: pointer;
  color: #909399;
  font-size: 14px;
  vertical-align: middle;
}
.collapse-toggle:hover {
  color: #409eff;
}

.ctx-overlay {
  position: fixed;
  inset: 0;
  z-index: 3000;
}
.ctx-menu {
  position: fixed;
  z-index: 3001;
  margin: 0;
  padding: 4px 0;
  list-style: none;
  min-width: 120px;
  background: #fff;
  border: 1px solid #e4e7ed;
  border-radius: 4px;
  box-shadow: 0 2px 12px rgba(0, 0, 0, 0.15);
}
.ctx-menu-item {
  padding: 8px 16px;
  font-size: 13px;
  cursor: pointer;
  color: #303133;
}
.ctx-menu-item:hover {
  background: #f5f7fa;
  color: #409eff;
}

/* ============ 入站接口预览 ============ */
.api-preview-card {
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 14px 16px;
  background: #fafafa;
}
.api-preview-title { font-size: 13px; font-weight: 600; color: #303133; margin-bottom: 10px; }
.api-preview-url { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.api-url-text { font-family: monospace; font-size: 13px; color: #606266; word-break: break-all; }
.api-preview-params { margin-top: 10px; display: flex; align-items: center; flex-wrap: wrap; gap: 4px; }
.params-label { font-size: 13px; color: #909399; }

/* ============ 全局参数引用提示 ============ */
.parse-hint { font-size: 12px; color: #67c23a; margin-top: 2px; }
.parse-hint.warn { color: #e6a23c; }

/* 校验错误红框 */
.input-error :deep(.el-input__wrapper),
.input-error :deep(.el-textarea__inner) {
  box-shadow: 0 0 0 1px #f56c6c inset;
}
</style>
