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
          <span><strong>类型：</strong><el-tag>{{ bridgeType }}</el-tag></span>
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

        <!-- ==================== 步骤1：入站接口定义（别人调这个） ==================== -->
        <div v-show="activeStep === 0" class="step-panel" :class="{ 'step-active': activeStep === 0 }">
          <!-- 配置尚未拉回来时面板是空的 —— 给个明确占位，否则用户会以为"数据没了" -->
          <div v-if="!loadedSteps.has(0)" class="step-loading">正在加载配置…</div>
          <div v-if="loadedSteps.has(0)" class="step-content-anim">
            <el-alert title="定义对外暴露的入站接口，其他人通过此接口调用 Bridge" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

          <el-form label-width="100px" class="config-form">
            <el-form-item label="接口路径" required>
              <el-input v-model="inbound.url" placeholder="如：/5（前缀固定 /api，后面自己填）" @blur="normalizeInboundPath">
                <template #prepend>{{ INBOUND_URL_PREFIX }}</template>
              </el-input>
              <div class="form-tip">完整地址 = /api + 输入内容；输入未以 / 开头会自动补全；保存时只存输入框里的内容（前缀 /api 不落库）</div>
            </el-form-item>
            <el-form-item label="请求方法">
              <el-select v-model="inbound.method" style="width: 200px">
                <el-option v-for="o in selectOptions.httpMethodEnter" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="Content-Type">
              <el-select v-model="inbound.contentType" style="width: 200px">
                <el-option v-for="o in selectOptions.contentTypeEnter" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </el-form-item>
          </el-form>

          <el-divider>入参定义</el-divider>
          <el-alert
            class="tip-alert"
            title="定义调用方需要传递的入参，这些参数将映射到步骤2的后端请求中"
            description="入参默认值支持用 {{global.xxx}} 引用全局参数（如：{{global.token}}），也可用 {{global.xxx.path}} 取全局参数内的子字段；调用时若请求头/请求体传了同名参数，将以实时传入值为准"
            type="warning"
            :closable="false"
            show-icon
            style="margin-bottom: 16px"
          />

          <div v-for="loc in selectOptions.paramLocationEnter" :key="loc.value" style="margin-bottom: 20px">
            <div style="display: flex; align-items: center; margin-bottom: 12px">
              <div style="flex: 1; height: 1px; background: #409eff"></div>
              <span style="color: #409eff; font-weight: bold; font-size: 14px; padding: 0 16px">{{ loc.label }} 参数</span>
              <div style="flex: 1; height: 1px; background: #409eff"></div>
            </div>
            <!-- Body 参数：使用树形编辑器 + JSON 控制面板 -->
            <BodyParamTree
              v-if="loc.value === 'body'"
              v-model="inboundBodyTreeRows"
              :is-json-content-type="isInboundJsonContentType"
              :param-type-options="selectOptions.bodyParamType"
              :input-params="[]"
              :global-properties-list="globalPropertiesList"
              :system-var-options="[]"
              mode="inbound"
              global-prefix="global."
              @build-start="onTreeBuildStart"
              @build-end="onTreeBuildEnd"
            />
            <!-- 非 Body 参数（header/query/path）：保持原有扁平表格 -->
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
                      <el-option v-for="o in selectOptions.standaloneParamType" :key="o.value" :label="o.label" :value="o.value" />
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
              <span class="api-url-text">{{ inboundFullUrl || '/...' }}</span>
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
          <div v-else class="step-content-anim">
            <StepSkeleton variant="step0" />
          </div>
        </div>

        <!-- ==================== 步骤2：出站请求配置（Bridge 调后端） ==================== -->
        <div v-show="activeStep === 1" class="step-panel" :class="{ 'step-active': activeStep === 1 }">
          <!-- 配置尚未拉回来时面板是空的 —— 给个明确占位，否则用户会以为"数据没了" -->
          <div v-if="!loadedSteps.has(1)" class="step-loading">正在加载配置…</div>
          <div v-if="loadedSteps.has(1)" class="step-content-anim">
            <el-alert title="配置后端 HTTP 请求，将步骤1的入参映射到实际请求参数中" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

          <!-- 出站基本配置 -->
          <el-form label-width="100px" class="config-form">
            <el-form-item label="后端 URL" required>
              <el-input v-model="outbound.url"
                placeholder="如 https://api.backend.com/v1/users/{id}，或 {{global.API_BASE_URL}}/v1/users" />
              <div class="form-tip">
                填写完整的后端接口地址（含协议头）。地址里可引用全局参数，如
                <b v-pre>{{global.API_BASE_URL}}</b>/v1/users —— 换环境只改全局参数，不用逐个改连接器。
              </div>
            </el-form-item>
            <el-form-item label="请求方法">
              <el-select v-model="outbound.method" style="width: 200px">
                <el-option v-for="o in selectOptions.httpMethodGo" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </el-form-item>
            <el-form-item label="Content-Type">
              <el-select v-model="outbound.contentType" style="width: 200px">
                <el-option v-for="o in selectOptions.contentTypeGo" :key="o.value" :label="o.label" :value="o.value" />
              </el-select>
            </el-form-item>
          </el-form>

          <el-divider>出站参数配置</el-divider>
          <el-alert title="配置后端请求参数，可通过 {{header.xxx}} / {{body.xxx}} 引用步骤1的入参值，也可用 {{global.xxx}} 引用全局参数（如鉴权 token）" type="warning" :closable="false" show-icon style="margin-bottom: 16px" />

          <div v-for="loc in selectOptions.paramLocationGo" :key="loc.value" style="margin-bottom: 20px">
            <div style="display: flex; align-items: center; margin-bottom: 12px">
              <div style="flex: 1; height: 1px; background: #409eff"></div>
              <span style="color: #409eff; font-weight: bold; font-size: 14px; padding: 0 16px">{{ loc.label }} 参数</span>
              <div style="flex: 1; height: 1px; background: #409eff"></div>
            </div>
            <!-- Body 参数：使用树形编辑器 + JSON 控制面板 -->
            <BodyParamTree
              v-if="loc.value === 'body'"
              v-model="bodyTreeRows"
              :is-json-content-type="isOutboundJsonContentType"
              :param-type-options="selectOptions.bodyParamType"
              :input-params="allEnterInputParams"
              :inbound-body-tree-rows="inboundBodyTreeRows"
              :global-properties-list="globalPropertiesList"
              :system-var-options="selectOptions.systemVar"
              @build-start="onTreeBuildStart"
              @build-end="onTreeBuildEnd"
            />
            <!-- 非 Body 参数（path/query/header）：保持原有扁平表格 -->
            <template v-else>
              <el-table :data="paramMappingsByLocation[loc.value] || []" border :row-key="r => r._rowId">
                <el-table-column label="后端参数名" width="160">
                  <template #default="scope">
                    <el-input
                      v-model="scope.row.outName"
                      :placeholder="getGoParamNamePlaceholder(scope.row)"
                      size="small"
                      :class="{ 'input-error': isDuplicateOutParamName(scope.row) }"
                      @keydown.tab.prevent="fillGoParamNameOnTab(scope.row)"
                      @change="(val) => onOutParamNameChange(scope.row, val)"
                    />
                  </template>
                </el-table-column>
                <el-table-column label="类型" width="110">
                  <template #default="scope">
                    <el-select v-model="scope.row.outType" size="small" style="width: 100%">
                      <el-option v-for="o in selectOptions.standaloneParamType" :key="o.value" :label="o.label" :value="o.value" />
                    </el-select>
                  </template>
                </el-table-column>
                <el-table-column label="映射值/表达式" min-width="280">
                  <template #default="scope">
                    <div style="position: relative; display: flex; width: 100%">
                      <!-- 固定按钮：入参变量 -->
                      <el-tooltip content="按层级选择入参变量" placement="top">
                        <span class="cascader-wrapper" :data-cascader-row="scope.row._rowId">
                          <el-cascader
                            v-model="scope.row._insertVar"
                            :key="scope.row._cascaderKey || 0"
                            :options="cascaderOptions"
                            :props="cascaderProps"
                            expand-trigger="hover"
                            placeholder="入参变量"
                            size="small"
                            clearable
                            popper-class="bridge-cascader-no-dot"
                            style="width: 100px; flex-shrink: 0"
                            @change="(val) => insertVarToTransform(scope.row, val)"
                          />
                        </span>
                      </el-tooltip>
                      <!-- 映射值输入框 -->
                      <el-input
                        v-model="scope.row.transform"
                        placeholder="支持常量；{{header.xxx}} / {{body.xxx}} 引用入参"
                        size="small"
                        :class="{ 'input-error': hasInvalidInputRef(scope.row) }"
                        @input="(val) => onTransformChange(scope.row, val)"
                        style="flex: 1; margin-left: 4px"
                      />
                    </div>
                    <div v-if="scope.row._parseHint" class="parse-hint" :class="{ warn: scope.row._parseHintWarn }">
                      {{ scope.row._parseHint }}
                    </div>
                  </template>
                </el-table-column>
                <el-table-column label="描述" min-width="160">
                  <template #default="scope">
                    <el-input v-model="scope.row.outDesc" placeholder="参数说明" size="small" />
                  </template>
                </el-table-column>
                <el-table-column label="操作" width="60" align="center">
                  <template #default="scope">
                    <el-button size="small" text type="danger" icon="delete" @click="removeStandaloneRow(scope.row)" />
                  </template>
                </el-table-column>
              </el-table>
              <el-button style="margin-top: 8px" size="small" type="primary" plain icon="plus" @click="addStandaloneRow(loc.value)">添加{{ loc.label }}参数</el-button>
            </template>
          </div>

          <!-- 前置操作（可选）：请求发出前执行用户脚本，可改写最终出站请求 -->
          <el-divider>前置操作（可选）</el-divider>
          <CodeScriptEditor
            v-model="preScript"
            title="出站前置操作"
            badge="请求发出前执行"
            description="在真正请求后端之前执行自定义 JavaScript，可改写最终请求的 URL / 方法 / Content-Type / 请求头 / 请求体，常用于签名、加时间戳、加解密。未启用时不执行，出站请求按原有映射逻辑组装。"
            :template="PRE_SCRIPT_TEMPLATE"
            :variables="PRE_SCRIPT_VARIABLES"
            :helpers="SCRIPT_HELPERS"
            :error="preScriptError"
          />

          <el-divider />
          <el-descriptions :column="2" border size="small" style="margin-bottom: 16px">
            <el-descriptions-item label="后端 URL">{{ outboundPreviewUrl }}</el-descriptions-item>
            <el-descriptions-item label="请求方法">
              <el-tag :type="outboundMethodTag" effect="dark" size="small">{{ outbound.method }}</el-tag>
            </el-descriptions-item>
            <el-descriptions-item v-if="allParamMappingsForPreview.length > 0" label="参数映射" :span="2">
              <div style="display: flex; flex-wrap: wrap; gap: 4px">
                <el-tag v-for="m in allParamMappingsForPreview" :key="m._rowId" size="small" style="max-width: 300px; overflow: hidden; text-overflow: ellipsis">
                  <span style="color: #67c23a">[{{ m.outLocation }}]</span>
                  {{ m.outName || '?' }}
                  <span v-if="m.transform" style="color: #e6a23c"> ({{ m.transform }})</span>
                </el-tag>
              </div>
            </el-descriptions-item>
          </el-descriptions>

          <!-- 发送测试 -->
          <el-button type="primary" :loading="executing" size="large" @click="handleTestRequest">
            <el-icon v-if="!executing"><Promotion /></el-icon>
            {{ executing ? '发送中...' : '发送测试请求' }}
          </el-button>
          <el-button v-if="executed" @click="clearTestResult">清除结果</el-button>
          <span v-if="!executed" style="margin-left: 12px; font-size: 12px; color: #909399">
            使用步骤1参数的默认值发起测试请求
          </span>

          <!-- 出站响应 -->
          <div v-if="executed" style="margin-top: 20px">
            <el-divider />
            <el-alert
              :title="testResultMsg"
              :type="testSuccess ? 'success' : 'error'"
              :closable="false" show-icon style="margin-bottom: 16px" />

            <!-- 实际请求的完整URL（后端 result.Url 返回） -->
            <div v-if="testUrl" style="margin-bottom: 12px; font-size: 13px">
              <strong>请求URL：</strong>
              <span style="font-family: Consolas, monospace; color: #409eff; word-break: break-all">{{ testUrl }}</span>
            </div>

            <!-- 前置操作改写后的最终请求 -->
            <el-alert
              v-if="preScriptError"
              type="error"
              :closable="false"
              show-icon
              :title="preScriptError"
              style="margin-bottom: 12px"
            />
            <el-collapse v-if="finalRequest" style="margin-bottom: 12px">
              <el-collapse-item title="前置操作改写后的最终请求" name="finalReq">
                <pre class="json-preview">{{ finalRequestJson }}</pre>
              </el-collapse-item>
            </el-collapse>

            <template v-if="testSuccess">
              <el-descriptions :column="3" border size="small">
                <el-descriptions-item label="状态码">
                  <el-tag :type="testStatus >= 200 && testStatus < 300 ? 'success' : 'danger'">{{ testStatus }}</el-tag>
                </el-descriptions-item>
                <el-descriptions-item label="耗时">{{ testTime }}ms</el-descriptions-item>
                <el-descriptions-item label="大小">{{ testSize }}</el-descriptions-item>
              </el-descriptions>

              <el-collapse style="margin-top: 16px" model-value="resp">
                <el-collapse-item title="后端响应 Body（将映射到步骤3）" name="resp">
                  <!-- 全量展示：完整文本交给 JsonPreview 虚拟滚动渲染，超大响应不再整套 DOM 布局 -->
                  <JsonPreview :text="testResponseJson" :max-height="400" :notice="responseTruncateNotice" />
                </el-collapse-item>
              </el-collapse>

              <div style="margin-top: 12px; color: #409eff; font-size: 13px">
                <el-icon><InfoFilled /></el-icon>
                请前往 <strong>步骤3</strong> 将后端响应字段映射为入站接口的返回体
              </div>
            </template>
          </div>
          </div>
          <div v-else class="step-content-anim">
            <StepSkeleton variant="step1" />
          </div>
        </div>

        <!-- ==================== 步骤3：响应映射（后端响应 → 入站返回） ==================== -->
        <div v-show="activeStep === 2" class="step-panel" :class="{ 'step-active': activeStep === 2 }">
          <!-- 配置尚未拉回来时面板是空的 —— 给个明确占位，否则用户会以为"数据没了" -->
          <div v-if="!loadedSteps.has(2)" class="step-loading">正在加载配置…</div>
          <div v-if="loadedSteps.has(2)" class="step-content-anim">
            <el-alert title="配置如何把步骤2的后端响应转换成返回给调用方的响应体" type="info" :closable="false" show-icon style="margin-bottom: 16px" />

          <!-- 响应处理方式：可视化映射 / 代码处理（二选一） -->
          <el-form label-width="110px" class="config-form" style="margin-bottom: 4px">
            <el-form-item label="处理方式">
              <el-radio-group v-model="responseMode">
                <el-radio-button label="visual">可视化映射</el-radio-button>
                <el-radio-button label="code">代码处理</el-radio-button>
              </el-radio-group>
              <div class="form-tip">
                <template v-if="responseMode === 'visual'">用下方映射表逐字段配置「后端响应字段 → 返回字段」</template>
                <template v-else>用后置操作代码自行组装返回体，例如 <code>return { result: data.code }</code>；此时映射表不生效。<strong>脚本必须 return</strong>（直接写 <code>data.data.list</code> 不会生效）；return 的对象字段平铺进返回体，return 数组/标量（如 <code>return data.data.list</code>）整体作为返回体、不再包一层 <code>{ data: ... }</code></template>
              </div>
            </el-form-item>
          </el-form>

          <!-- 可视化映射：启用开关（与代码处理页的开关互斥：开一个就关另一个） -->
          <div v-if="responseMode === 'visual'" style="display: flex; align-items: center; justify-content: space-between; margin-bottom: 12px">
            <div style="font-weight: 600; font-size: 14px; color: #303133">可视化映射</div>
            <div style="display: flex; align-items: center; gap: 8px">
              <span style="font-size: 12px; color: #909399">{{ visualMappingEnabled ? '已启用' : '未启用' }}</span>
              <el-switch v-model="visualMappingEnabled" />
            </div>
          </div>

          <!-- 代码处理：后置操作 -->
          <CodeScriptEditor
            v-if="responseMode === 'code'"
            v-model="postScript"
            title="出站后置操作"
            badge="响应返回前执行"
            description="拿到后端响应后、返回给调用方之前执行自定义 JavaScript，脚本 return 的值即最终返回体：对象字段平铺、数组/标量整体作为 data（如 return data.data.list）。必须 return 才会生效。适合字段裁剪、重命名、拼接、解密等场景。开启后下方会预渲染代码处理结果：编辑器失焦时执行一次，编写过程中不跑。"
            :template="POST_SCRIPT_TEMPLATE"
            :variables="POST_SCRIPT_VARIABLES"
            :helpers="SCRIPT_HELPERS"
            :error="postScriptError"
            @focus="onScriptEditorFocus"
            @blur="onScriptEditorBlur"
          />

          <!-- 代码处理预览：后端原始响应 + 代码处理后的返回体（与可视化映射页一样两两对照，改代码实时重算） -->
          <template v-if="responseMode === 'code'">
            <el-divider />
            <div class="form-tip" style="margin-bottom: 8px">
              右侧返回体优先取 <strong>步骤2 测试请求</strong> 的真实执行结果；改了脚本或还没测过时，直接在前端沙箱里按当前脚本实时预渲染（不用重新发请求）。
              左侧原始响应没测过时用已保存的响应样例（meta）还原。
            </div>

            <el-row :gutter="16">
              <el-col :span="12">
                <div class="compare-panel">
                  <div class="compare-title">
                    后端原始响应
                    <el-tag size="small" type="info" effect="plain">{{ executed ? '步骤2测试结果' : '已保存样例还原' }}</el-tag>
                  </div>
                  <JsonPreview :text="testResponseJson" :max-height="360" :notice="responseTruncateNotice" empty-text="（暂无后端响应：请先在步骤2发送测试请求）" />
                </div>
              </el-col>
              <el-col :span="12">
                <div class="compare-panel">
                  <div class="compare-title">代码处理后的返回体（返回给调用方）</div>
                  <el-alert v-if="scriptPreview.error" type="error" :closable="false" show-icon :title="scriptPreview.error" />
                  <JsonPreview v-else :text="scriptPreview.text" :max-height="360" :empty-text="scriptPreview.emptyText" />
                </div>
              </el-col>
            </el-row>

            <!-- 脚本 log() 输出（本地预渲染时收集，线上由后端写入平台日志） -->
            <el-collapse v-if="scriptPreview.logs.length" style="margin-top: 12px">
              <el-collapse-item :title="`脚本 log() 输出（${scriptPreview.logs.length} 条，本地预渲染）`" name="scriptLogs">
                <pre class="json-preview-compare">{{ scriptPreview.logs.join('\n') }}</pre>
              </el-collapse-item>
            </el-collapse>

          </template>

          <div v-if="responseMode === 'visual' && !executed && !hasMappingData" style="text-align: center; padding: 40px; color: #909399">
            <el-icon :size="48"><WarningFilled /></el-icon>
            <p style="margin-top: 12px">请先在步骤2中发送测试请求，获取后端响应后再配置映射</p>
            <el-button type="primary" style="margin-top: 8px" @click="activeStep = 1">前往步骤2</el-button>
          </div>

          <template v-else-if="responseMode === 'visual' && (testSuccess || hasMappingData)">
            <!-- 可视化映射未启用时收起映射表（开关只影响启用状态，不切换子页面） -->
            <template v-if="visualMappingEnabled">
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
                    <el-option v-for="o in selectOptions.paramType" :key="o.value" :label="o.label" :value="o.value" />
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
            </template>

            <!-- 响应预览对比 -->
            <el-divider />
            <el-row :gutter="16">
              <el-col :span="12">
                <div class="compare-panel">
                  <div class="compare-title">后端原始响应</div>
                  <JsonPreview :text="testResponseJson" :max-height="360" :notice="responseTruncateNotice" />
                </div>
              </el-col>
              <el-col :span="12">
                <div class="compare-panel">
                  <div class="compare-title">映射后返回给调用方</div>
                  <pre class="json-preview-compare">{{ mappedPreviewText }}</pre>
                </div>
              </el-col>
            </el-row>
          </template>

          <template v-else-if="responseMode === 'visual'">
            <div style="text-align: center; padding: 40px; color: #909399">
              <p>暂无有效的后端响应数据可供映射</p>
            </div>
          </template>
          </div>
          <div v-else class="step-content-anim">
            <StepSkeleton variant="step2" />
          </div>
        </div>

        <!-- 底部操作按钮 -->
        <div class="bottom-actions">
          <el-button v-if="activeStep > 0" @click="activeStep--">上一步</el-button>
          <el-button v-if="activeStep < steps.length - 1" type="primary" :disabled="!canNext" @click="handleNext">
            下一步
          </el-button>
          <el-button v-if="activeStep === steps.length - 1" type="primary" @click="handleSave" :loading="saving">
            保存配置
          </el-button>
        </div>
      </div>
    </div>

      <!-- 右侧：AI 助手弹窗（默认收起，由右上角固定按钮打开、弹窗内 × 关闭；步骤切换时不跟随跳转、不销毁） -->
      <AiDock v-model:visible="aiVisible" title="API 配置 AI 助手" :context-prompt="aiContextPrompt"
        context-prompt-first-only skill-type="API" scope="bridge" persist-key="bridge-api-config-ai"
        @turn-done="onAiTurnDone" />
    </div>
  </div>
</template>

<script setup name="BridgeConfig">
// 显式引入 Vue API：本页体积大，避免依赖 unplugin-auto-import 的注入（注入失效会直接白屏 ref is not defined）
import { ref, reactive, computed, watch, onBeforeUnmount, getCurrentInstance } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { Delete, Plus, CircleCheck, Promotion, InfoFilled, WarningFilled, ArrowDown, ArrowRight } from '@element-plus/icons-vue'
import { getBridgeApiConfig, updateBridgeApiConfig, testBridgeApi, getBridgeApiConfigOptions } from '@csharp/api/connect/bridgeApiConfig'
import { listGlobalProperties } from '@csharp/api/connect/globalProperties'
import BodyParamTree from './components/BodyParamTree.vue'
import JsonPreview from './components/JsonPreview.vue'
import StepSkeleton from './components/StepSkeleton.vue'
import CodeScriptEditor from './components/CodeScriptEditor.vue'
import { runBridgeScriptLocally, disposeBridgeScriptSandbox } from './components/bridgeScriptSandbox'
import { getStructureSignatureCached } from './components/bodyTreeUtils'

import AiDock from '../components/AiDock.vue'
import { useAiConnectorDraft } from './components/useAiConnectorDraft'
import { normalizeApiDraft, mergeDto } from './components/aiDraftNormalize'

const { proxy } = getCurrentInstance()
const router = useRouter()
const route = useRoute()

// ============ 入站接口地址 ============
// 固定前缀：只做输入框前缀展示，不落库；自定义段（含开头 /）存 connect_bridge_info.url
const INBOUND_URL_PREFIX = '/api'

// ============ 全局唯一前端 ID（用于区分同名字段） ============
let _fidSeq = 0
function genFid() { return `fid_${++_fidSeq}` }

// ============ Bridge 信息 ============
const bridgeId = ref(route.query.id || '')
const bridgeName = ref(route.query.name || '')
const bridgeType = ref(route.query.type || '')
const bridgeDesc = ref(route.query.describe || '')

// ============ 全局参数列表（供入参默认值和出站表达式引用） ============
const globalPropertiesList = ref([])
// 全局参数是否已查询返回：未返回前一律不判定 {{global.xxx}} 引用，避免误报"不存在的全局参数"
const globalPropertiesLoaded = ref(false)
const loadGlobalProperties = async () => {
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

// ============ 步骤定义 ============
const steps = [
  { title: '入站接口', desc: '对外暴露的 API' },
  { title: '出站请求', desc: '参数映射 & 后端调用' },
  { title: '响应映射', desc: '后端响应 → 返回体' }
]
const activeStep = ref(0)

// ============ 右侧 AI 助手（默认收起，由页面右上角固定按钮打开、弹窗内 × 关闭；见 ../components/AiDock.vue） ============
const aiVisible = ref(false)

// AI 上下文：**只保留一行**「我要配置的连接器id=…，type=…」。
// 它**并入新对话的第一条用户消息**（不再走 systemPrompt，见 AiChatFloat.doAsk），
// 且只带首句（contextPromptFirstOnly）——写成用户原话才会被模型当成本轮指令。
const aiContextPrompt = computed(() =>
  `我要配置的连接器id=${bridgeId.value}，type=${bridgeType.value}。` +
  '请严格按本类型对应的配置技能走「分段询问」：先读技能文档，然后一次只问页面上当前这一段需要的字段，' +
  '写入后等我确认再问下一段；严禁把多段要素（请求地址、请求方法、请求头、请求入参、响应字段等）列成一张清单一次问完。'
)

// ============ AI 草稿：每轮对话后把 AI 写进会话工作区的配置应用到页面（边聊边填） ============
// AI 在对话里分段询问、每段通过 workspace_put 写进后端会话工作区；前端每轮结束来这里拉一次并应用。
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

/**
 * 应用某一步的 AI 草稿。
 * 草稿的顶层键是 stepN，而 stepN 的内容就是「该步骤保存接口的结构子集」，
 * 所以这里直接复用页面已有的分步回填函数（fillInboundStep / fillOutboundStep / fillMappingStep），
 * 不再另写一套字段映射 —— 契约稳定、也不会出现"AI 改了字段名页面就填不进去"。
 *
 * ⚠️ 配置还没拉回来时必须先缓存，不能直接应用：
 *    下面的底座是 mergeDto(buildConfigDto(), patch)，而 buildConfigDto() 读的是**当前表单**。
 *    配置未就绪时表单是空的 → 底座为空 → 合并后 fillXxxStep 会把库里已有的配置整段抹掉。
 */
let _pendingDraft = null

function applyAiDraftStep(stepIndex, payload) {
  if (!_configReady.value) {
    _pendingDraft = { stepIndex, payload }
    return
  }
  applyAiDraftStepNow(stepIndex, payload)
}

/** 配置就绪后，补应用此前缓存下来的那一轮草稿 */
function flushPendingDraft() {
  const p = _pendingDraft
  if (!p) return
  _pendingDraft = null
  applyAiDraftStepNow(p.stepIndex, p.payload)
}

function applyAiDraftStepNow(stepIndex, payload) {
  try {
    // 新草稿落地 → 撤销上一次还没执行的自动前进（那一跳已经过期了）
    cancelAutoAdvance()

    // ① 宽容解析：AI 写的往往是扁平结构（path/method/headers[]/params[]），
    //    而 fillInboundStep/fillOutboundStep 只认「保存接口同构结构」——
    //    不过这一层就会出现「工作区里明明有草稿，页面却一个字没填」。
    const patch = normalizeApiDraft(stepIndex, payload, {
      // 出站参数写成 source=fromInbound 时，要靠入站 header 名单决定生成 {{header.x}} 还是 {{body.x}}
      inboundHeaderNames: inbound.inputParams
        .filter(p => (p.location || 'header') === 'header')
        .map(p => p.name)
    })

    // ② 以当前表单为底座合并：只覆盖 AI 明确给出的键，其余原样保留（防止半份草稿把已填内容清空）
    const dto = mergeDto(buildConfigDto(), patch)

    if (stepIndex === 0) fillInboundStep(dto)
    else if (stepIndex === 1) fillOutboundStep(dto)
    else if (stepIndex === 2) {
      // 响应映射有两种给法：标准区块走原有回填；扁平的「列名→出参名」列表按列名合并到已有结果列上
      if (patch.responseMappingJson !== undefined) fillMappingStep(dto)
      else applyOutputParamMappings(patch.outputParams)
    }
    else return

    // 先确保目标步骤已挂载，再跳过去
    markStepLoaded(stepIndex)
    activeStep.value = stepIndex

    const title = (steps[stepIndex] || {}).title || ''
    if (needsUserAction(stepIndex)) {
      // 需要用户亲自点「测试 / 保存」的步骤：停在原地，别把按钮翻走
      proxy.$modal.msgSuccess(`AI 已把第 ${stepIndex + 1} 步「${title}」填到页面，请核对后点「${stepIndex === steps.length - 1 ? '保存配置' : '发送测试请求'}」`)
    } else {
      // 其余步骤填完**留 10 秒**让用户先核对刚填的内容，再自动前进（不用手点「下一步」）
      // 用 ensureStepLoaded 而不是 markStepLoaded：下一步的数据来自库里的配置，
      // 直接标记会把它记成"已加载但空白"，之后再也填不上（同一个竞态）。
      ensureStepLoaded(stepIndex + 1)
      scheduleAutoAdvance(stepIndex)
      proxy.$modal.msgSuccess(`AI 已填好第 ${stepIndex + 1} 步「${title}」，${AUTO_ADVANCE_DELAY / 1000} 秒后自动跳到第 ${stepIndex + 2} 步`)
    }
  } catch (e) {
    proxy.$modal.msgWarning('应用 AI 配置失败：' + ((e && e.message) || e))
  }
}

/**
 * 把 AI 给的「列名 → 出参名」列表合并到**已有的结果列**上。
 *
 * 不重建整棵映射树：结果列的类型/样例值是第 2 步真实测试出来的，比 AI 猜的准，
 * 所以这里只填 outputName，其余保留。列名对不上时提示用户而不是静默失败。
 */
function applyOutputParamMappings(list) {
  if (!Array.isArray(list) || !list.length) return

  if (!outputParamRows.value.length) {
    proxy.$modal.msgWarning('AI 已生成出参映射，但页面还没有结果列 —— 请先在第 2 步点「发送测试请求」，再让它填映射')
    return
  }

  const byColumn = {}
  for (const it of list) {
    if (!it || typeof it !== 'object') continue
    const col = String(it.columnName ?? it.field ?? it.name ?? '').trim()
    if (!col) continue
    byColumn[col] = String(it.paramName ?? it.outputName ?? it.mapped ?? '').trim()
  }

  let hit = 0
  outputParamRows.value.forEach(row => {
    const key = String(row.fieldName || '').trim()
    if (byColumn[key] !== undefined) {
      row.outputName = byColumn[key]
      hit++
    }
  })

  if (!hit) {
    proxy.$modal.msgWarning('AI 给的出参映射没有字段能对上当前结果列，请核对字段名后重试')
    return
  }
  refreshPreviewRows(true)
}

/**
 * 该步骤是否必须由用户亲自操作（点「测试」/「保存」）。
 *
 * 三个向导弹页（API / 金蝶 / SQL）的步骤布局是一致的：
 *   · **倒数第 2 步是「测试」步** —— API/金蝶在「出站请求」，SQL 在「SQL 编写」；
 *   · **最后一步是「保存」步** —— 保存按钮 v-if="activeStep === steps.length - 1"。
 * 填完这两类步骤必须停在原地，否则按钮会被翻走，用户就没机会点了（这正是"不动页面"的例外）。
 * 其余步骤（入站 / 数据源 / 入参）填完延迟自动前进，省掉用户手点「下一步」。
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
 * 延迟把页面推到下一步（本页步骤是渐进加载的，所以要先把目标步骤挂载好再跳）。
 * 等待期内用户若已自己翻页（activeStep 不再是 fromStep），就放弃这一跳 ——
 * 否则会把用户已经翻走的页面硬拽回来。
 */
function scheduleAutoAdvance(fromStep) {
  cancelAutoAdvance()
  autoAdvanceTimer = setTimeout(() => {
    autoAdvanceTimer = null
    if (activeStep.value !== fromStep) return
    // 同上：走 ensureStepLoaded，避免把"还没拿到数据的下一步"记成已加载
    ensureStepLoaded(fromStep + 1)
    activeStep.value = fromStep + 1
    proxy.$modal.msgSuccess(`已自动跳到第 ${fromStep + 2} 步「${(steps[fromStep + 1] || {}).title || ''}」`)
  }, AUTO_ADVANCE_DELAY)
}

// 页面卸载时清掉定时器，避免在已销毁的组件上触发跳转与提示
onBeforeUnmount(cancelAutoAdvance)

// ============ 步骤渐进加载：进入页面只挂载步骤1，步骤2/3 后台逐帧预渲染 ============
// 步骤进入 loadedSteps 才真正挂载内容（此前显示"正在加载配置…"占位）；已加载步骤切换时保留 DOM 状态不重建
const loadedSteps = ref(new Set())
function markStepLoaded(step) {
  if (loadedSteps.value.has(step)) return
  const next = new Set(loadedSteps.value)
  next.add(step)
  loadedSteps.value = next
}

// 最近一次加载到的配置 DTO（供后续步骤按需补填数据）
let _configDto = null
// 配置是否已经"拉取结束"（无论最终有没有数据）。
// ⚠️ 必须与 _configDto 分开看：新建连接器时 _configDto 会一直是 null，
//    但那不代表"还没拉回来"；用 _configDto 判空会让新建模式下的步骤2/3 永远挂不上。
const _configReady = ref(false)

// 确保指定步骤已就绪：有配置数据则先填充，再标记挂载。
//
// ⚠️ 这里必须防住一个竞态（就是"切到第二步数据就没了"的根因）：
//    配置是异步拉的，而且是**两次串行往返** —— 先 loadGlobalProperties()，再 getBridgeApiConfig()。
//    在这段窗口里用户完全可能已经点到步骤2/3。如果此时直接 markStepLoaded，
//    该步骤就被记成"已加载"，等配置真回来了，ensureStepLoaded 也会因为
//    loadedSteps.has() 提前 return，**永远填不上** —— 面板一直空着，只能刷新页面才恢复。
//    更糟的是：空着也照样能跳到第3步点保存，一保存就把库里原来的配置整段覆盖掉了。
//    所以：配置未就绪时一律不标记，让面板继续显示加载占位。
function ensureStepLoaded(step) {
  if (loadedSteps.value.has(step)) return
  if (step > 0 && !_configReady.value) return
  if (step === 1 && _configDto) fillOutboundStep(_configDto)
  else if (step === 2 && _configDto) fillMappingStep(_configDto)
  markStepLoaded(step)
}

// 后台逐帧预渲染后续步骤：进入页面后自动执行，用户切换过去时无需再等待渲染
const _bgStepQueue = [1, 2]
let _bgStepTimer = null
function startBackgroundStepLoad() {
  if (_bgStepTimer) return
  const worker = () => {
    const s = _bgStepQueue.shift()
    if (s !== undefined) ensureStepLoaded(s)
    if (_bgStepQueue.length > 0) _bgStepTimer = setTimeout(worker, 120)
    else _bgStepTimer = null
  }
  _bgStepTimer = setTimeout(worker, 100)
}

// 切换步骤时：目标步骤未就绪则立即补填挂载（不等后台队列），未就绪期间显示骨架屏
watch(activeStep, (s) => { ensureStepLoaded(s) })

const canNext = computed(() => {
  if (activeStep.value === 0) return !!inbound.url.trim()
  if (activeStep.value === 1) return !!outbound.url.trim()
  return true
})

function goBack() {
  router.back()
}

// ============ 步骤1：入站接口（外部调用方看到的 API） ============
// url = 自定义入站路径（只存 /api 之后那段，含开头 /，如 /5），保存时作为 pathOrUrl 写入后端 → 连接器主表 url；
// 前端展示的完整地址 = 固定前缀 /api + url
const inbound = reactive({
  url: '',
  method: 'POST',
  contentType: 'application/json',
  inputParams: []
})

// 完整入站地址（展示用）= 固定前缀 /api + 自定义路径
const inboundFullUrl = computed(() => INBOUND_URL_PREFIX + (inbound.url || '').trim())

// 输入未以 / 开头时自动补全（失焦时在输入框内补齐）
function normalizeInboundPath() {
  const v = (inbound.url || '').trim()
  inbound.url = v && !v.startsWith('/') ? '/' + v : v
}

// 回填已保存的入站路径（库里只存 /api 之后的自定义段）；没有保存过则默认 /{连接器ID}
function fillInboundPathFromSaved(saved) {
  const v = (saved || '').trim()
  inbound.url = v || (bridgeId.value ? '/' + bridgeId.value : '')
  normalizeInboundPath()
}

// 必填拦截：路径为空不允许进入下一步
function validateInboundPathSuffix() {
  if (!(inbound.url || '').trim()) {
    proxy.$modal.msgError('请填写入站接口路径')
    return false
  }
  return true
}

function handleNext() {
  if (activeStep.value === 0 && !validateInboundPathSuffix()) return
  activeStep.value++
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

// 默认入站路径 /{连接器ID}（完整地址 = /api + 该段）；用户可自行改成别的路径
function autoFillInboundPath() {
  inbound.url = bridgeId.value ? '/' + bridgeId.value : ''
}

function addStandaloneRow(location = 'query') {
  if (location === 'body') {
    // body 位置通过 BodyParamTree 组件管理，不往 paramMappingRows 里加
    bodyTreeRows.value.push({
      _rowId: genFid(),
      _parentId: null,
      outName: '',
      _prevOutName: '',
      outType: 'string',
      transform: '',
      outDesc: '',
      children: [],
      _insertVar: '',
      _insertGlobal: '',
      _cascaderKey: 0,
      _parseHint: '',
      _parseHintWarn: false
    })
  } else {
    paramMappingRows.value.push({
      _rowId: genFid(),
      outName: '',
      _prevOutName: '',
      outLocation: location,
      outType: 'string',
      transform: '',
      outDesc: '',
      _insertVar: '',
      _cascaderKey: 0,
      _parseHint: '',
      _parseHintWarn: false
    })
  }
}
function removeStandaloneRow(row) {
  const idx = paramMappingRows.value.indexOf(row)
  if (idx >= 0) paramMappingRows.value.splice(idx, 1)
}

const inboundMethodTag = computed(() => {
  const map = { GET: 'success', POST: 'primary', PUT: 'warning', DELETE: 'danger', PATCH: 'info' }
  return map[inbound.method] || 'info'
})

// ============ 步骤2：出站请求（Bridge 调后端） ============
// url = 完整后端接口地址（含协议头），保存时整体作为 goUrlDetails.pathOrUrl
const outbound = reactive({
  url: '',
  method: 'POST',
  contentType: 'application/json'
})

// ============ 步骤2：出站「前置操作」（用户自定义代码） ============
// 结构需与后端 BridgeScriptConfigDto 保持一致：{ enabled, code, timeoutMs }
const preScript = ref({ enabled: false, code: '', timeoutMs: 3000 })

// ============ 步骤3：响应处理方式 + 「后置操作」（用户自定义代码） ============
// postScript: { enabled, code, timeoutMs }；它的 enabled 就是「代码处理」的启用开关
const postScript = ref({ enabled: false, code: '', timeoutMs: 3000 })

// 步骤3看哪套配置：只决定当前在编辑/查看「可视化映射」还是「代码处理」子页面。
// 与「启用」开关完全解耦：点开关不跳页，点这两个单选也不改动启用状态。
const responseMode = ref('visual')

// 「可视化映射」启用开关：与「代码处理」启用开关互斥（你开我关），
// 只影响提交给后端的配置（见 buildConfigDto），不切换子页面
const visualMappingEnabled = computed({
  get: () => !postScript.value.enabled,
  set: (enabled) => {
    const wantEnabled = !enabled
    if (postScript.value.enabled !== wantEnabled) {
      postScript.value = { ...postScript.value, enabled: wantEnabled }
    }
  }
})

// 代码模板与速查说明
const PRE_SCRIPT_TEMPLATE = `// 出站请求发出前执行，可改写最终请求；必须 return 一个对象
// request: { url, method, contentType, headers, body }
// params : 入参实际值，如 params['header.token']
// globals: 全局参数，如 globals.appSecret
return {
  url: request.url,
  method: request.method,
  headers: Object.assign({}, request.headers, {
    'X-Timestamp': String(timestamp()),
    'X-Sign': md5(request.url + globals.appSecret)
  }),
  body: request.body
}`

const POST_SCRIPT_TEMPLATE = `// 拿到后端响应后执行，返回值即最终返回给调用方的结构（必须 return 才生效）
// data: 后端响应 JSON 根对象；非 JSON 响应时为字符串
// raw : 后端响应原始文本；status: HTTP 状态码
// return 数组/标量也可直接用，如 return data.data.list（整体作为返回体，不包一层 {data:...}）
return {
  result: data.code,
  msg: data.message
}`

const PRE_SCRIPT_VARIABLES = [
  { name: 'request.url', desc: '最终请求地址（已替换路径占位符、已拼查询串），可改写' },
  { name: 'request.method', desc: 'HTTP 方法（GET/POST/PUT/DELETE/PATCH），可改写' },
  { name: 'request.contentType', desc: 'Content-Type，可改写' },
  { name: 'request.headers', desc: '请求头对象，整体替换时记得用 Object.assign 带上原请求头' },
  { name: 'request.body', desc: '请求体对象（无请求体时为 null），可改写字段' },
  { name: 'params', desc: "入参实际值，key 为完整路径，如 params['header.token']、params['body.user.id']" },
  { name: 'globals', desc: '全局参数键值，如 globals.appSecret' }
]

const POST_SCRIPT_VARIABLES = [
  { name: 'data', desc: '后端响应 JSON 根对象（响应不是 JSON 时是字符串）' },
  { name: 'raw', desc: '后端响应原始文本' },
  { name: 'status', desc: '后端 HTTP 状态码，如 200' },
  { name: 'responseHeaders', desc: '后端响应头对象，如 responseHeaders["x-token"]' },
  { name: 'params', desc: '入参实际值，key 为完整路径' },
  { name: 'globals', desc: '全局参数键值' }
]

const SCRIPT_HELPERS = [
  { name: 'md5(str) / sha1 / sha256', desc: '计算摘要，返回小写十六进制串' },
  { name: 'hmacSha256(str, key)', desc: 'HMAC-SHA256 签名，返回小写十六进制串' },
  { name: 'base64Encode(str) / base64Decode', desc: 'Base64 编解码' },
  { name: 'urlEncode(str) / urlDecode', desc: 'URL 编解码' },
  { name: 'timestamp() / timestampMs()', desc: '当前 Unix 时间戳（秒 / 毫秒）' },
  { name: 'now() / utcNow()', desc: '当前时间字符串（本地 / UTC）' },
  { name: 'uuid()', desc: '生成 32 位无连字符 UUID' },
  { name: 'log(msg)', desc: '写入平台业务日志，便于排查' }
]

// 出站参数行（不强制绑定入参，通过 {{入参}} 表达式逻辑绑定）
// body 位置单独用树形结构存储，其他位置（path/query/header）保持扁平
const paramMappingRows = ref([])
const bodyTreeRows = ref([])
// 入站 Body 参数也用树形结构
const inboundBodyTreeRows = ref([])

// 出站引用入参时使用的完整入参列表：合并 header/query/path 入参与展平后的 Body 树形入参
// Body 入参以完整路径（如 user.id）作为 name，确保出站表达式中 {{user.id}} 能正确匹配
// Body 入参额外带有 parentId、key、children 信息，用于级联下拉构建树形结构
// 性能优化：structSig 使用 WeakMap 缓存版（body 树编辑时每键触发本 computed 重算，避免重复递归全树）
const allEnterInputParams = computed(() => {
  const bodyRows = inboundBodyTreeRows.value || []

  // body 参数：保留 parentId 结构
  const bodyParams = []
  // 路径拼接与后端一致：父节点为 array 时用 [key]（如 list[0]），否则用 .key
  const walkBodyTree = (rows, parentId = -1, pathPrefix = '', parentType = null) => {
    for (const row of rows) {
      const key = row.outName || ''
      if (!key) continue
      let path
      if (pathPrefix === '') {
        path = key
      } else if (parentType === 'array') {
        path = pathPrefix + '[' + key + ']'
      } else {
        path = pathPrefix + '.' + key
      }
      bodyParams.push({
        _id: row._rowId,
        name: 'body.' + path,
        key: key,
        parentId: parentId,
        type: row.outType || 'string',
        structSig: getStructureSignatureCached(row),
        defaultValue: row.transform || '',
        location: 'body',
        children: row.children ? row.children.length : 0
      })
      if (row.children && row.children.length > 0) {
        walkBodyTree(row.children, row._rowId, path, row.outType)
      }
    }
  }
  walkBodyTree(bodyRows)

  // header/query/path 入参 name 加位置前缀，与 body 统一为 position.path 格式
  const headerEtc = inbound.inputParams.map(p => ({
    ...p,
    name: (p.location || 'header') + '.' + p.name,
    key: p.name,
    parentId: -1,
    children: 0
  }))
  return [...headerEtc, ...bodyParams]
})

// 已命名的入参（模板下拉选项用，computed 缓存替代模板内每行每次渲染 filter）
const namedEnterInputParams = computed(() => allEnterInputParams.value.filter(p => p.name))

// 出站入参变量级联选项：按位置分类 + 树形结构构建层级
// 第一级：header/body/query/path（位置分类）
// body 参数：使用 inboundBodyTreeRows 树形结构构建
// header/query/path 参数：扁平结构
// 重要规则：容器节点（有 children）没有 value，叶子节点（无 children）有 value
const cascaderOptions = computed(() => {
  const inputParams = allEnterInputParams.value || []
  const bodyTreeRows = inboundBodyTreeRows.value || []

  // body 参数：使用树形结构构建级联选项
  // 容器节点（有子节点）：只有 label，没有 value
  // 叶子节点（无子节点）：有 label 和 value
  // 路径拼接与后端一致：父节点为 array 时用 [key]（如 list[0]），否则用 .key
  const buildBodyCascader = (rows, parentPath = '', parentType = null) => {
    const result = []
    for (const row of rows) {
      const key = row.outName || ''
      if (!key) continue
      let fullPath
      if (parentPath === '') {
        fullPath = key
      } else if (parentType === 'array') {
        fullPath = parentPath + '[' + key + ']'
      } else {
        fullPath = parentPath + '.' + key
      }
      const hasChildren = row.children && row.children.length > 0
      const isContainer = row.outType === 'object' || row.outType === 'array'

      if (isContainer && hasChildren) {
        // 容器节点：只有 label，没有 value
        result.push({
          label: key,
          children: buildBodyCascader(row.children, fullPath, row.outType)
        })
      } else {
        // 叶子节点：有 label 和 value
        result.push({
          value: '{{body.' + fullPath + '}}',
          label: key
        })
      }
    }
    return result
  }

  const bodyChildren = buildBodyCascader(bodyTreeRows)

  // header/query/path 参数
  const otherParams = inputParams.filter(p => p.location && p.location !== 'body')
  const byLocation = {}
  for (const p of otherParams) {
    const loc = p.location
    if (!byLocation[loc]) byLocation[loc] = []
    byLocation[loc].push(p)
  }

  const locationLabels = {
    header: 'Header',
    body: 'Body',
    query: 'Query',
    path: 'Path'
  }

  const result = []

  // 添加 body 分类（容器节点，只有 label）
  if (bodyChildren.length > 0) {
    result.push({
      label: locationLabels['body'],
      children: bodyChildren
    })
  }

  // 添加其他位置分类
  for (const [loc, params] of Object.entries(byLocation)) {
    const children = []
    for (const p of params) {
      children.push({
        value: '{{' + p.name + '}}',
        label: p.key || (p.name || '').replace(/^.*\./, '')
      })
    }
    if (children.length > 0) {
      result.push({
        label: locationLabels[loc] || loc,
        children: children
      })
    }
  }

  // 添加系统变量
  const systemVars = selectOptions.value.systemVar || []
  if (systemVars.length > 0) {
    result.push({
      label: '系统变量',
      children: systemVars.map(sv => ({
        value: sv.value,
        label: sv.label
      }))
    })
  }

  return result
})

// el-cascader 配置
const cascaderProps = {
  value: 'value',
  label: 'label',
  children: 'children',
  emitPath: false,
  checkStrictly: true,
  expandOnClickNode: false, // 仅点击右侧箭头或悬停切换展开/收缩
  hoverTrigger: true
}

// 入参按位置分组（避免模板内每次渲染都 .filter()）
const inboundParamsByLocation = computed(() => {
  const map = {}
  for (const p of inbound.inputParams) {
    const loc = p.location || 'header'
    if (!map[loc]) map[loc] = []
    map[loc].push(p)
  }
  return map
})

// 出站参数按位置分组
const paramMappingsByLocation = computed(() => {
  const map = {}
  for (const r of paramMappingRows.value) {
    const loc = r.outLocation || 'header'
    if (!map[loc]) map[loc] = []
    map[loc].push(r)
  }
  return map
})

// 按位置定义示例参数名（入站+出站各一个）
const paramNameExamplesEnter = {
  header: ['Authorization'],
  body: ['userId']
}
const paramNameExamplesGo = {
  query: ['page'],
  path: ['id'],
  header: ['Authorization'],
  body: ['data']
}

// 获取入站参数名的示例placeholder
function getEnterParamNamePlaceholder(row) {
  const examples = paramNameExamplesEnter[row.location] || []
  const emptyRows = inbound.inputParams.filter(p => p.location === row.location && !p.name)
  const idx = emptyRows.findIndex(p => p._id === row._id)
  return examples[idx % examples.length] || '如：paramName'
}

// 获取出站参数名的示例placeholder
function getGoParamNamePlaceholder(row) {
  const examples = paramNameExamplesGo[row.outLocation] || []
  const emptyRows = paramMappingRows.value.filter(p => p.outLocation === row.outLocation && !p.outName)
  const idx = emptyRows.findIndex(p => p._rowId === row._rowId)
  return examples[idx % examples.length] || '如：paramName'
}

// Tab键填充示例到参数名
function fillEnterParamNameOnTab(row) {
  if (row.name) return
  const ph = getEnterParamNamePlaceholder(row)
  if (ph && ph !== '如：paramName') row.name = ph
}
function fillGoParamNameOnTab(row) {
  if (row.outName) return
  const ph = getGoParamNamePlaceholder(row)
  if (ph && ph !== '如：paramName') row.outName = ph
}

// 检测同名参数，生成带位置信息的变量标签
const _duplicateNames = computed(() => {
  const counts = {}
  inbound.inputParams.forEach(p => {
    if (p.name) counts[p.name] = (counts[p.name] || 0) + 1
  })
  return new Set(Object.keys(counts).filter(k => counts[k] > 1))
})
// 入参名是否重复（用于输入框红框高亮）
function isDuplicateInParamName(row) {
  return !!row.name && _duplicateNames.value.has(row.name)
}

// 出站参数名是否重复（仅同组内查重，不同组允许同名；body 树由 BodyParamTree 自身查重）
const _duplicateOutNames = computed(() => {
  const dups = new Set()
  const groups = {}
  paramMappingRows.value.forEach(r => {
    if (!r.outName) return
    const loc = r.outLocation || 'header'
    if (!groups[loc]) groups[loc] = {}
    groups[loc][r.outName] = (groups[loc][r.outName] || 0) + 1
  })
  Object.values(groups).forEach(g => {
    Object.entries(g).forEach(([k, c]) => { if (c > 1) dups.add(k) })
  })
  return dups
})
function isDuplicateOutParamName(row) {
  return !!row.outName && _duplicateOutNames.value.has(row.outName)
}

function buildVarLabel(ip) {
  const base = `{{${ip.name}}}`
  if (_duplicateNames.value.has(ip.name)) {
    const locMap = {}
    selectOptions.value.paramLocationEnter.forEach(o => { locMap[o.value] = o.label })
    const locLabel = locMap[ip.location] || ip.location
    return `${base} (${locLabel})`
  }
  return base
}

function insertVarToTransform(row, varName) {
  if (!varName) return
  const newVal = (row.transform || '') + varName
  row.transform = newVal
  // 清空 cascader 显示 placeholder + 递增 key 强制重建组件
  // 重建后：内部展开列路径、is-active 高亮、radio 实心圆圈全部清除
  row._insertVar = null
  row._cascaderKey = (row._cascaderKey || 0) + 1
  onTransformChange(row, newVal)
}

function insertVarToDefault(row, varName) {
  const newVal = (row.defaultValue || '') + varName
  row.defaultValue = newVal
  row._insertGlobal = ''
  onDefaultValueChange(row, newVal)
}

// ============ 出站表达式实时解析 & 提示 ============
// 出站表达式可引用两类值：
//   · 入参   {{header.xxx}} / {{body.xxx}} —— 由本次调用的入站参数提供
//   · 全局参数 {{global.xxx}} —— 由「全局参数」页维护，后端 ResolveGoParams / ResolveGoUrl 会替换
// 全局参数之所以必须能在出站引用：鉴权 token、后端基地址这类值不属于某次调用的入参，
// 而是环境级配置（例如 U9C 的 {{global.U9C_TOKEN}} / {{global.U9C_BASE_URL}}），
// 只能靠全局参数注入；写死就变成「换环境必须重配每个连接器」。
// 注意：global. 前缀仍然不能被当成入参名 —— 必须命中全局参数表，否则报「不存在的全局参数」。
function parseTransformRefs(transform) {
  const valid = []
  const invalid = []
  const unknownGlobal = []
  if (!transform) return { valid, invalid, unknownGlobal }
  const inputNameSet = new Set(allEnterInputParams.value.filter(p => p.name).map(p => p.name))
  const globalKeySet = new Set(globalPropertiesList.value.map(g => g.key))
  // 仅匹配未转义的 {{xxx}}（\{{xxx}} 为字面量，跳过）
  const matches = [...transform.matchAll(/(?<!\\)\{\{([^}]+)\}\}/g)]
  for (const m of matches) {
    const raw = m[1].trim()
    if (!raw) continue
    if (/^global\./i.test(raw)) {
      const gm = /^global\.([\w-]+)/i.exec(raw)
      const key = gm ? gm[1] : ''
      // 全局参数还没拉回来时不判定，避免一进页面就满屏误报（加载完由 watch 统一复核）
      if (!globalPropertiesLoaded.value || (key && globalKeySet.has(key))) valid.push(raw)
      else unknownGlobal.push(raw)
      continue
    }
    if (inputNameSet.has(raw)) valid.push(raw)
    else invalid.push(raw)
  }
  // 去重（同一表达式多次引用同一参数）
  return {
    valid: [...new Set(valid)],
    invalid: [...new Set(invalid)],
    unknownGlobal: [...new Set(unknownGlobal)]
  }
}

function onTransformChange(row, val) {
  const { valid, invalid, unknownGlobal } = parseTransformRefs(val)
  if (valid.length === 0 && invalid.length === 0 && unknownGlobal.length === 0) {
    row._parseHint = ''
    row._parseHintWarn = false
  } else if (unknownGlobal.length > 0) {
    row._parseHint = `⚠ 引用了不存在的全局参数：${unknownGlobal.join('、')}`
    row._parseHintWarn = true
  } else if (invalid.length > 0) {
    row._parseHint = `⚠ 引用不存在的入参：${invalid.join('、')}`
    row._parseHintWarn = true
  } else {
    row._parseHint = `✓ 已绑定 ${valid.length} 个引用：${valid.join('、')}`
    row._parseHintWarn = false
  }
}

// ============ 入站 Body 树：默认值引用解析 & 提示 ============
// 入站参数树的「默认值」只能引用全局参数（API 配置页写作 {{global.xxx}}），
// 必须与 BodyParamTree（inbound 模式）的判定口径保持一致。
// 注意：这里不能复用 onTransformChange —— 那是出站「入参」校验，
// 会把 {{global.n}} 误报为「引用不存在的入参：global.n」。
const INBOUND_GLOBAL_PREFIX = 'global.'
function onInboundTreeTransformChange(row, val) {
  // 全局参数尚未查询返回：先不判定，避免误报（返回后由 globalPropertiesLoaded 的 watch 统一复核）
  if (!globalPropertiesLoaded.value) {
    row._parseHint = ''
    row._parseHintWarn = false
    return
  }
  const raw = (val || '').trim()
  if (!raw) {
    row._parseHint = ''
    row._parseHintWarn = false
    return
  }
  const globalKeys = new Set(globalPropertiesList.value.map(g => g.key))
  // 仅匹配未转义的 {{xxx}}（\{{xxx}} 为字面量，跳过）
  const matches = [...raw.matchAll(/(?<!\\)\{\{([^}]+)\}\}/g)]
  const valid = []
  const invalid = []
  for (const m of matches) {
    // 注意：变量不能命名为 ref —— 会遮蔽 Vue 的 ref，并被 unplugin-auto-import
    // 判定为"已声明"，导致本文件不再自动注入 ref 而整页白屏
    const refText = (m[1] || '').trim()
    if (!refText) continue
    // 规范写法是 {{global.xxx}}，缺前缀（如写成 {{token}}）视为无效引用
    if (INBOUND_GLOBAL_PREFIX && !refText.startsWith(INBOUND_GLOBAL_PREFIX)) {
      invalid.push(refText)
      continue
    }
    const keyMatch = refText.slice(INBOUND_GLOBAL_PREFIX.length).match(/^([^.[\]]+)/)
    const rootKey = keyMatch ? keyMatch[1] : ''
    if (rootKey && globalKeys.has(rootKey)) valid.push(refText)
    else invalid.push(refText)
  }
  if (valid.length === 0 && invalid.length === 0) {
    row._parseHint = ''
    row._parseHintWarn = false
  } else if (invalid.length > 0) {
    row._parseHint = `⚠ 无效引用：${[...new Set(invalid)].join('、')}`
    row._parseHintWarn = true
  } else {
    row._parseHint = `✓ 已绑定全局参数：${[...new Set(valid)].join('、')}`
    row._parseHintWarn = false
  }
}

function hasInvalidInputRef(row) {
  return !!row._parseHintWarn
}

// ============ 入站默认值实时解析 & 提示 ============
// 解析 defaultValue 中的所有 {{全局参数key}} 或 {{key.path}}，返回 { valid: [...], invalid: [...] }
function parseDefaultValueRefs(defaultValue) {
  const valid = []
  const invalid = []
  if (!defaultValue) return { valid, invalid }
  const globalKeySet = new Set(globalPropertiesList.value.map(g => g.key))
  // 仅匹配未转义的 {{global.key}} 及带路径形式（\{{xxx}} 为字面量，跳过）
  const matches = [...defaultValue.matchAll(/(?<!\\)\{\{\s*global\.([\w-]+)((?:\.[^}\s]+|\[\d+\])*)\s*\}\}/g)]
  for (const m of matches) {
    const key = m[1].trim()
    if (key && globalKeySet.has(key)) valid.push('{{global.' + key + '}}')
    else invalid.push(m[0])
  }
  return {
    valid: [...new Set(valid)],
    invalid: [...new Set(invalid)]
  }
}

function onDefaultValueChange(row, val) {
  // 必填提示由模板 v-if="isRequiredButNoDefault" 直接控制（响应式），这里只处理全局参数解析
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

function hasInvalidGlobalRef(row) {
  return !!row._defaultParseHintWarn
}

// ============ {{}} 映射引用校验（保存 / 测试 通用前端拦截） ============
// 扫描入站默认值中的全局参数 {{global.key}} 引用 与 出站表达式中的引用，
// 任一引用找不到对应映射即收集为错误（空数组表示通过）。
// - 入站默认值 → 只能引用全局参数，且 key 必须存在
// - 出站表达式 → 可引用入参（{{header.xxx}} / {{body.xxx}}）与全局参数（{{global.xxx}}），
//   两者都必须能在各自的清单里找到；后端 ResolveGoParams / ResolveGoUrl 会做同样顺序的替换
function validateMappingRefs() {
  const errors = []
  const globalKeySet = new Set(globalPropertiesList.value.map(g => g.key))
  const inboundNameSet = new Set(allEnterInputParams.value.filter(p => p.name).map(p => p.name))
  // 匹配任意未转义引用，逐个判断归属（global.* / header.* / body.* / 其它非法）
  const anyRe = /(?<!\\)\{\{([^}]+)\}\}/g

  const checkExpr = (expr, displayName, allowEnter) => {
    if (!expr) return
    for (const m of expr.matchAll(anyRe)) {
      const inner = m[1].trim()
      if (/^global\./i.test(inner)) {
        // 入站与出站都允许引用全局参数，只是都要能对上 key
        // 全局参数尚未查询返回：先不判定，避免误报「不存在的全局参数」
        if (!globalPropertiesLoaded.value) continue
        const gm = /^global\.([\w-]+)/i.exec(inner)
        const key = gm ? gm[1] : ''
        if (!key || !globalKeySet.has(key)) {
          errors.push(`${displayName} 引用了不存在的全局参数：${m[0]}`)
        }
      } else if (/^(header|body)\./i.test(inner)) {
        if (!allowEnter) {
          errors.push(`${displayName} 不能引用入参（入站默认值只能用 {{global.xxx}}）：${m[0]}`)
        } else if (!inboundNameSet.has(inner)) {
          errors.push(`${displayName} 引用了不存在的入参映射：${m[0]}`)
        }
      } else {
        errors.push(`${displayName} 存在无法识别的引用（全局参数用 {{global.xxx}}，入参用 {{header.xxx}} / {{body.xxx}}）：${m[0]}`)
      }
    }
  }

  // 1. 入站默认值：只能引用全局参数 {{global.xxx}}
  for (const p of allEnterInputParams.value) {
    if (!p.defaultValue) continue
    checkExpr(p.defaultValue, `入参「${p.name}」默认值`, false)
  }

  // 2. 出站表达式：入参引用 + 全局参数引用都允许（出站鉴权 token / 基地址靠全局参数注入）
  for (const row of paramMappingRows.value) {
    if (row.outName) checkExpr(row.transform, `出站参数「${row.outName}」`, true)
  }
  const walkTree = (rows, prefix = '') => {
    for (const row of (rows || [])) {
      const key = row.outName || ''
      if (!key) continue
      const display = prefix ? `${prefix}.${key}` : key
      checkExpr(row.transform, `出站参数「${display}」`, true)
      if (row.children && row.children.length > 0) walkTree(row.children, display)
    }
  }
  walkTree(bodyTreeRows.value)

  return errors
}

// 必填且无默认值（用于输入框红框高亮）
function isRequiredButNoDefault(row) {
  return !!row.required && !row.defaultValue
}

// 入参名变更时，同步更新出站表达式中 {{oldName}} → {{newName}} 的引用
function onInParamNameChange(row, newName) {
  // el-input @change 触发时 v-model 已更新，无法拿到旧值，用 _prevName 缓存
  const oldName = row._prevName
  // 检测新名是否与其他入参重名（排除自己），重名则换回原名
  if (newName && oldName !== newName) {
    const isDup = inbound.inputParams.some(p => p._id !== row._id && p.name === newName)
    if (isDup) {
      proxy.$modal.msgWarning(`参数名「${newName}」已存在，已换回「${oldName || '原名'}」`)
      row.name = oldName || ''
      return
    }
  }
  row._prevName = newName
  if (!oldName || oldName === newName) return
  // 替换出站表达式中 {{oldName}} → {{newName}}
  const oldPattern = new RegExp(`\\{\\{${escapeRegExp(oldName)}\\}\\}`, 'g')
  paramMappingRows.value.forEach(m => {
    if (m.transform && m.transform.includes(`{{${oldName}}}`)) {
      m.transform = m.transform.replace(oldPattern, `{{${newName}}}`)
    }
    // 替换后重新解析提示（保证绑定关系提示实时更新）
    onTransformChange(m, m.transform)
  })
}

// 出站参数名变更时，检测重名则换回原名（仅同位置组内查重，不同位置允许同名；用 _prevOutName 缓存旧值）
function onOutParamNameChange(row, newName) {
  const oldName = row._prevOutName || ''
  if (newName && oldName !== newName) {
    const isDup = paramMappingRows.value.some(r => r._rowId !== row._rowId && r.outLocation === row.outLocation && r.outName === newName)
    if (isDup) {
      proxy.$modal.msgWarning(`参数名「${newName}」已存在，已换回「${oldName || '原名'}」`)
      row.outName = oldName || ''
      return
    }
  }
  row._prevOutName = newName
}

// 转义正则特殊字符
function escapeRegExp(s) {
  return s.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
}

// 全局参数 key → 当前值（大小写不敏感）。出站 URL / 表达式里的 {{global.xxx}} 用它换算成真实值，
// 让「配置里写的」和「实际会发的」在页面上就能对上，不用等一次真实调用。
const globalValueMap = computed(() => {
  const m = new Map()
  for (const g of globalPropertiesList.value) {
    if (g.key) m.set(String(g.key).toLowerCase(), g.value ?? '')
  }
  return m
})

/** 把 {{global.KEY}} 换成全局参数当前值；查不到时原样保留，方便一眼看出哪个 key 没配 */
function applyGlobalRefs(text) {
  if (!text) return text
  return text.replace(/(?<!\\)\{\{\s*global\.([\w-]+)\s*\}\}/gi, (full, key) => {
    const v = globalValueMap.value.get(String(key).toLowerCase())
    return v === undefined ? full : v
  })
}

const outboundPreviewUrl = computed(() => {
  // 先换全局参数，再替换路径参数：顺序与后端 ResolveGoUrl → 路径参数替换 保持一致
  let url = applyGlobalRefs(outbound.url)
  const pathMappings = paramMappingRows.value.filter(m => m.outLocation === 'path' && m.outName)
  pathMappings.forEach(m => {
    const val = m.transform || ''
    url = url.replace(new RegExp(`\\{${m.outName}\\}`, 'g'), val)
  })
  const queryMappings = paramMappingRows.value.filter(m => m.outLocation === 'query' && m.outName)
  if (queryMappings.length > 0) {
    const qs = queryMappings
      .map(m => `${m.outName}=${m.transform || ''}`)
      .join('&')
    url += (url.includes('?') ? '&' : '?') + qs
  }
  return url
})

const outboundMethodTag = computed(() => {
  const map = { GET: 'success', POST: 'primary', PUT: 'warning', DELETE: 'danger', PATCH: 'info' }
  return map[outbound.method] || 'info'
})

// 出站 Content-Type 是否为 JSON（控制 Body 树形编辑器的 JSON 面板是否显示）
const isOutboundJsonContentType = computed(() => {
  const ct = (outbound.contentType || '').toLowerCase()
  return ct.includes('application/json') || ct.endsWith('+json')
})

// 入站 Content-Type 是否为 JSON
const isInboundJsonContentType = computed(() => {
  const ct = (inbound.contentType || '').toLowerCase()
  return ct.includes('application/json') || ct.endsWith('+json')
})

// 出站参数映射预览（合并 paramMappingRows 和 bodyTreeRows 展平后的行）
const allParamMappingsForPreview = computed(() => {
  const rows = [...paramMappingRows.value]
  // 将 bodyTreeRows 展平后加入预览
  const flat = flattenBodyTree(bodyTreeRows.value || [])
  for (const f of flat) {
    rows.push({
      _rowId: f.row._rowId,
      outName: f.path,
      outLocation: 'body',
      outType: f.row.outType,
      transform: f.row.transform,
      outDesc: f.row.outDesc
    })
  }
  return rows
})

// ============ 测试请求 ============
const executing = ref(false)
const executed = ref(false)
const testSuccess = ref(false)
const testResultMsg = ref('')
const testStatus = ref(0)
const testTime = ref(0)
const testSize = ref('')
const testUrl = ref('')
const testResponseJson = ref('')
// 前置操作改写后的最终请求（测试接口回带，用于核对签名/时间戳等改写结果）
const finalRequest = ref(null)
// 后置操作产出的最终返回体 / 错误（测试接口回带，用于预览代码处理结果）
const postScriptResult = ref(null)
const preScriptError = ref('')
const postScriptError = ref('')

const finalRequestJson = computed(() =>
  finalRequest.value ? JSON.stringify(finalRequest.value, null, 2) : ''
)
const postScriptResultJson = computed(() =>
  postScriptResult.value === null || postScriptResult.value === undefined
    ? ''
    : JSON.stringify(postScriptResult.value, null, 2)
)
let _testResponseBody = null

// ============ 超大响应保护：只展示 data 里的前 N 条 ============
// 后端接口一次性返回几百上千条时，若全量展开成映射行 + 全量 JSON 文本，
// 会把页面直接卡死。这里统一截断到前 N 条（展示与映射共用同一份数据，
// 保证「看到的就是映射用的」），并在界面上红字提示用户去设分页参数。
const RESPONSE_DISPLAY_LIMIT = 10
// 同一条「前 N 条」规则也套用到映射行构建与保存/加载：数组每个层级最多取前 N 条记录。
// 否则几百条记录会被全量展平成上万行 —— 保存时组装映射是 O(n²)，会把界面直接卡死。
const RESPONSE_RECORD_LIMIT = RESPONSE_DISPLAY_LIMIT
// 在 data 对象里优先识别的「数据列表」字段名（按顺序找，找不到则退化为第一个数组型字段）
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
 * 返回 { payload, truncated, total, shown, path }：
 *   payload   —— 截断后的响应体（未截断时原样返回，不做任何深拷贝）
 *   truncated —— 是否真的发生了截断
 *   total     —— 原始条数；shown —— 展示条数；path —— 数据列表位置（如 data.list）
 * 命中规则（依次尝试）：
 *   ① 响应体本身是数组              → 取前 limit 个元素
 *   ② 顶层 data 是数组              → 取前 limit 个元素
 *   ③ 顶层 data 是对象              → 取其数组型字段（优先 list/rows/items/records…）取前 limit 个
 *   ④ 以上都不命中或条数未超限      → 不截断
 */
function limitResponsePayload(payload, limit = RESPONSE_DISPLAY_LIMIT) {
  const none = { payload, truncated: false, total: 0, shown: 0, path: '' }
  if (!payload || typeof payload !== 'object') return none

  // ① 响应体本身是数组
  if (Array.isArray(payload)) {
    if (payload.length <= limit) return none
    return { payload: payload.slice(0, limit), truncated: true, total: payload.length, shown: limit, path: '(root)' }
  }

  if (!Object.prototype.hasOwnProperty.call(payload, 'data')) return none
  const data = payload.data

  // ② data 是数组
  if (Array.isArray(data)) {
    if (data.length <= limit) return none
    return {
      payload: { ...payload, data: data.slice(0, limit) },
      truncated: true, total: data.length, shown: limit, path: 'data'
    }
  }

  // ③ data 是对象：取其中的数组型字段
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

// 根据入参默认值替换URL占位符、拼接查询参数，生成测试用完整URL
function buildTestUrl() {
  let url = outbound.url
  // 路径参数：用出站表达式解析结果替换 {paramName}
  const pathRows = paramMappingRows.value.filter(m => m.outLocation === 'path' && m.outName)
  pathRows.forEach(m => {
    const val = resolveOutboundExpression(m.transform || '') || m.outName || ''
    url = url.replace(new RegExp(`\\{${m.outName}\\}`, 'g'), encodeURIComponent(val))
  })
  // 查询参数
  const queryRows = paramMappingRows.value.filter(m => m.outLocation === 'query' && m.outName)
  if (queryRows.length > 0) {
    const qs = queryRows.map(m => {
      const val = resolveOutboundExpression(m.transform || '') || m.outName || ''
      return `${encodeURIComponent(m.outName)}=${encodeURIComponent(val)}`
    }).join('&')
    url += (url.includes('?') ? '&' : '?') + qs
  }
  return url
}

// 入参默认值解析：{{key}} → 全局参数值（仅入参可用）
function resolveExpressionFrontend(expr) {
  if (!expr) return ''
  // 先保护转义的字面量 \{{xxx}} → 占位符（最终还原为 {{xxx}}，去掉反斜杠）
  const literals = []
  let protectedStr = expr.replace(/\\\{\{([^}]+)\}\}/g, (_, content) => {
    literals.push('{{' + content + '}}')
    return '\x00LIT' + (literals.length - 1) + '\x00'
  })
  // 全局参数 {{key}} 或 {{key.path[0].sub}}
  protectedStr = protectedStr.replace(/\{\{(\w+)((?:\.[^}\s]+|\[\d+\])*)\}\}/g, (_, key, path) => {
    const g = globalPropertiesList.value.find(x => x.key === key)
    if (!g || !g.value) return ''
    if (!path) return g.value
    // 尝试解析 JSON 并按路径取值
    try {
      let parsed = JSON.parse(g.value)
      const segs = []
      const re = /\.([^.\[]+)|\[(\d+)\]/g
      let m
      while ((m = re.exec(path)) !== null) {
        if (m[1] !== undefined) segs.push({ type: 'key', value: m[1] })
        else if (m[2] !== undefined) segs.push({ type: 'index', value: parseInt(m[2], 10) })
      }
      let cur = parsed
      for (const seg of segs) {
        if (cur === null || cur === undefined) return ''
        if (seg.type === 'key') cur = cur[seg.value]
        else cur = Array.isArray(cur) ? cur[seg.value] : undefined
      }
      return cur === null || cur === undefined ? '' : (typeof cur === 'object' ? JSON.stringify(cur) : String(cur))
    } catch {
      return ''
    }
  })
  // 还原字面量（去掉转义反斜杠，保留 {{xxx}} 原文）
  return protectedStr.replace(/\x00LIT(\d+)\x00/g, (_, i) => literals[parseInt(i, 10)])
}

// 出站表达式解析：{{paramKey}} → 入参默认值（出站不直接引用全局参数，全局由入站默认值 {{key}} 解析）
function resolveOutboundExpression(expr) {
  if (!expr) return ''
  const inputs = allEnterInputParams.value
  // 先保护转义字面量 \{{xxx}}
  const literals = []
  let protectedStr = expr.replace(/\\\{\{([^}]+)\}\}/g, (_, content) => {
    literals.push('{{' + content + '}}')
    return '\x00LIT' + (literals.length - 1) + '\x00'
  })
  // 匹配 {{position.path[0].field}}，fullPath=position+path 直接匹配入参 name（含位置前缀）
  // (?!global\.) 排除全局参数：它们已由 applyGlobalRefs 换过；仍残留说明 key 不存在，
  // 不能当成入参名去查（否则会被静默替换成空串，看起来像"配置没生效"）。
  protectedStr = applyGlobalRefs(protectedStr)
  protectedStr = protectedStr.replace(/(?<!\\)\{\{(?!global\.)(\w+)((?:\.[^}\s]+|\[\d+\])*)\}\}/gi, (_, position, path) => {
    const fullPath = position + (path || '')
    const p = inputs.find(ip => ip.name === fullPath)
    return p?.defaultValue ? resolveExpressionFrontend(p.defaultValue) : ''
  })
  // 还原字面量
  return protectedStr.replace(/\x00LIT(\d+)\x00/g, (_, i) => literals[parseInt(i, 10)])
}

// 根据入参 _id 获取默认值（含全局参数解析）
function getParamDefaultValue(_id) {
  const p = inbound.inputParams.find(x => x._id === _id)
  const raw = p?.defaultValue ?? p?.example ?? ''
  return resolveExpressionFrontend(raw)
}

// 根据树形 body 参数递归构建测试请求体的嵌套对象
function buildNestedBodyFromTree(rows) {
  const result = {}
  for (const row of rows) {
    const key = row.outName
    if (!key) continue
    const type = row.outType || 'string'
    if (type === 'object') {
      result[key] = row.children && row.children.length > 0
        ? buildNestedBodyFromTree(row.children)
        : {}
    } else if (type === 'array') {
      result[key] = buildArrayFromTree(row.children || [])
    } else {
      // 叶子类型：先解析表达式，再按类型转换
      let val = resolveOutboundExpression(row.transform || '')
      const t = type
      if (['int', 'byte', 'short'].includes(t)) val = parseInt(val) || 0
      else if (['float', 'double', 'decimal'].includes(t)) val = parseFloat(val) || 0
      else if (t === 'bool') val = val === 'true' || val === true
      else if (t === 'long') val = Number(val) || 0
      result[key] = val
    }
  }
  return result
}
function buildArrayFromTree(children) {
  const arr = []
  const objItems = {}
  for (const child of children) {
    const key = child.outName || ''
    const type = child.outType || 'string'
    // 纯数字 key 视为数组索引
    if (/^\d+$/.test(key)) {
      const idx = parseInt(key)
      let val
      if (type === 'object') {
        val = child.children ? buildNestedBodyFromTree(child.children) : {}
      } else if (type === 'array') {
        val = child.children ? buildArrayFromTree(child.children) : []
      } else {
        let raw = resolveOutboundExpression(child.transform || '')
        if (['int', 'byte', 'short', 'long'].includes(type)) raw = parseInt(raw) || 0
        else if (['float', 'double', 'decimal'].includes(type)) raw = parseFloat(raw) || 0
        else if (type === 'bool') raw = raw === 'true' || raw === true
        val = raw
      }
      while (arr.length <= idx) arr.push(undefined)
      arr[idx] = val
    } else {
      // 非数字 key 作为对象字段，最后组合成一个对象推入数组
      if (type === 'object') objItems[key] = child.children ? buildNestedBodyFromTree(child.children) : {}
      else if (type === 'array') objItems[key] = child.children ? buildArrayFromTree(child.children) : []
      else {
        let raw = resolveOutboundExpression(child.transform || '')
        if (['int', 'byte', 'short', 'long'].includes(type)) raw = parseInt(raw) || 0
        else if (['float', 'double', 'decimal'].includes(type)) raw = parseFloat(raw) || 0
        else if (type === 'bool') raw = raw === 'true' || raw === true
        objItems[key] = raw
      }
    }
  }
  if (Object.keys(objItems).length > 0) arr.push(objItems)
  return arr.filter(x => x !== undefined)
}

// 根据入参映射组装测试请求体（body）
function buildTestBody() {
  // 从树形 bodyTreeRows 构建嵌套对象
  if (!bodyTreeRows.value || bodyTreeRows.value.length === 0) {
    // 兼容：无树形数据时，回退到 paramMappingRows 中的 body 行
    const flatRows = paramMappingRows.value.filter(m => m.outLocation === 'body' && m.outName)
    if (flatRows.length === 0) return ''
    const bodyObj = {}
    flatRows.forEach(m => {
      let val = resolveOutboundExpression(m.transform || '')
      const t = m.outType
      if (['int', 'byte', 'short'].includes(t)) val = parseInt(val) || 0
      else if (['float', 'double', 'decimal'].includes(t)) val = parseFloat(val) || 0
      else if (t === 'bool') val = val === 'true' || val === true
      else if (t === 'long') val = Number(val) || 0
      else if (t === 'object' || t === 'array') { try { val = JSON.parse(val) } catch { /* keep as string */ } }
      bodyObj[m.outName] = val
    })
    return JSON.stringify(bodyObj)
  }
  const nested = buildNestedBodyFromTree(bodyTreeRows.value)
  return JSON.stringify(nested)
}

// ============ Body 树形 <-> 扁平 DTO 互转 ============

// 将树形 body 转换为带 ParentId 的扁平列表（高性能，无路径解析）
// startId：id 起始值（与调用方的全局 idSeq 对齐，保证导出 DTO 的 Id 与 ParentId 在同一 id 空间，
// 否则后端 BuildTreeBodyJson 按 childrenMap[Id] 找不到子行，object/array 会被拼成空 {} / []）
function bodyTreeToParentIdList(rows, startId = 1) {
  const result = []
  let idCounter = startId

  function processNodes(nodes, parentId = -1) {
    for (const node of nodes) {
      const key = node.outName || ''
      if (!key) continue

      const nodeId = idCounter++
      const kind = getNodeKind(node.outType)
      const item = {
        row: node,
        id: nodeId,
        parentId: parentId,
        kind: kind
      }
      result.push(item)

      if (node.children && node.children.length > 0) {
        processNodes(node.children, nodeId)
      }
    }
  }

  processNodes(rows)
  return result
}

// 根据节点类型获取 Kind
function getNodeKind(outType) {
  if (outType === 'object') return 'object'
  if (outType === 'array') return 'array'
  return 'leaf'
}

// 递归展平树形 body 为带路径的扁平列表（兼容旧数据）
// 路径拼接与后端一致：父节点为 array 时用 [key]（如 list[0]），否则用 .key
function flattenBodyTree(rows, prefix = '', out = [], parentType = null) {
  for (const row of rows) {
    const key = row.outName || ''
    if (!key) continue
    let path
    if (prefix === '') {
      path = key
    } else if (parentType === 'array') {
      path = `${prefix}[${key}]`
    } else {
      path = `${prefix}.${key}`
    }
    out.push({ path, row })
    if (row.children && row.children.length > 0) {
      flattenBodyTree(row.children, path, out, row.outType)
    }
  }
  return out
}

// 生成树节点的结构签名：使用共享的 WeakMap 缓存版（见 components/bodyTreeUtils.js）
// 数组有序（按索引），对象无序（排序后比较，因字段名可能不同）

// 根据带路径 ParamKey 的入站 body 扁平列表，重建嵌套树形 inboundBodyTreeRows
// 入站 body 参数有 required 字段，其他与出站 body 类似
function buildInboundBodyTreeFromFlatList(flatList) {
  const allLeafMeta = new Map()

  for (const item of flatList) {
    const p = item.p || {}
    const path = p.paramKey || ''
    if (!path) continue
    allLeafMeta.set(path, {
      dataType: p.dataType || 'string',
      transform: p.paramValue || '',
      desc: p.description || '',
      required: p.isRequired === 1
    })
  }

  const virtualRootChildren = []
  for (const item of flatList) {
    const p = item.p || {}
    const fullPath = p.paramKey || ''
    if (!fullPath) continue
    const segments = fullPath.split('.').filter(Boolean)
    if (segments.length === 0) continue

    let parentList = virtualRootChildren
    for (let i = 0; i < segments.length; i++) {
      const seg = segments[i]
      const isLast = i === segments.length - 1
      let node = parentList.find(c => c.outName === seg)
      if (!node) {
        node = {
          _rowId: genFid(),
          _parentId: null,
          outName: seg,
          _prevOutName: seg,
          outType: 'object',
          transform: '',
          outDesc: '',
          required: false,
          children: [],
          _insertVar: '',
          _insertGlobal: '',
          _cascaderKey: 0,
          _parseHint: '',
          _parseHintWarn: false
        }
        parentList.push(node)
      }
      if (isLast) {
        const meta = allLeafMeta.get(fullPath) || {}
        node.outType = meta.dataType || 'string'
        node.transform = meta.transform || ''
        node.outDesc = meta.desc || ''
        node.required = !!meta.required
        if ((node.outType === 'object' || node.outType === 'array') && !node.children) {
          node.children = []
        }
      }
      if (!node.children) node.children = []
      parentList = node.children
    }
  }

  // 修正容器节点的类型/描述/必填
  for (const [path, meta] of allLeafMeta.entries()) {
    if (meta.dataType !== 'object' && meta.dataType !== 'array') continue
    const segments = path.split('.').filter(Boolean)
    let list = virtualRootChildren
    let target = null
    for (const seg of segments) {
      target = list.find(c => c.outName === seg)
      if (!target) break
      list = target.children || []
    }
    if (target) {
      target.outType = meta.dataType
      if (meta.desc) target.outDesc = meta.desc
      if (meta.transform) target.transform = meta.transform
      target.required = !!meta.required
      if (!target.children) target.children = []
    }
  }

  return virtualRootChildren
}

// 根据带 ParentId 的扁平列表，重建嵌套树形 bodyTreeRows（高性能）
// 支持可选的 required 字段（入站 body 需要）
function buildBodyTreeFromParentIdList(flatList, options = {}) {
  if (!flatList || flatList.length === 0) return []

  const { withRequired = false } = options

  // 构建 id -> node 映射
  const idMap = new Map()
  const rootNodes = []

  // 第一遍：创建节点
  for (const item of flatList) {
    const p = item.p || {}
    const id = p.id
    const node = {
      _rowId: genFid(),
      _parentId: null,
      outName: p.paramKey || '',
      _prevOutName: p.paramKey || '',
      outType: p.dataType || 'string',
      transform: p.paramValue || '',
      outDesc: p.description || '',
      children: [],
      _insertVar: '',
      _insertGlobal: '',
      _cascaderKey: 0,
      _parseHint: '',
      _parseHintWarn: false,
      _savedId: id,
      _savedParentId: p.parentId ?? -1,
      kind: p.kind || 'leaf'
    }
    if (withRequired) {
      node.required = p.isRequired === 1
    }
    idMap.set(id, node)
    onTransformChange(node, node.transform)
    idMap.set(id + '_node', node)  // 存储节点引用
  }

  // 第二遍：按 ParentId 构建树形结构
  for (const item of flatList) {
    const p = item.p || {}
    const id = p.id
    const parentId = p.parentId ?? -1
    const node = idMap.get(id + '_node')

    if (!node) continue

    if (parentId === -1 || parentId === 0) {
      // 根节点
      rootNodes.push(node)
    } else {
      // 子节点
      const parentNode = idMap.get(parentId + '_node')
      if (parentNode) {
        if (!parentNode.children) parentNode.children = []
        parentNode.children.push(node)
      } else {
        // 找不到父节点，作为根节点
        rootNodes.push(node)
      }
    }
  }

  // 清理临时字段
  function cleanNode(node) {
    delete node._savedId
    delete node._savedParentId
    if (node.children && node.children.length > 0) {
      node.children.forEach(cleanNode)
    }
  }
  rootNodes.forEach(cleanNode)

  return rootNodes
}

// 根据带路径 ParamKey 的扁平列表，重建嵌套树形 bodyTreeRows（兼容旧数据）
function buildBodyTreeFromFlatList(flatList) {
  const allLeafMeta = new Map() // path -> { dataType, transform, desc }

  // 先收集所有路径的元数据（类型、值、描述）
  for (const item of flatList) {
    const p = item.p || {}
    const path = p.paramKey || ''
    if (!path) continue
    allLeafMeta.set(path, {
      dataType: p.dataType || 'string',
      transform: p.paramValue || '',
      desc: p.description || ''
    })
  }

  // 用一个虚拟 root 容器按路径段逐段构建树
  const virtualRootChildren = []
  for (const item of flatList) {
    const p = item.p || {}
    const fullPath = p.paramKey || ''
    if (!fullPath) continue
    const segments = fullPath.split('.').filter(Boolean)
    if (segments.length === 0) continue

    let parentList = virtualRootChildren
    for (let i = 0; i < segments.length; i++) {
      const seg = segments[i]
      const isLast = i === segments.length - 1
      let node = parentList.find(c => c.outName === seg)
      if (!node) {
        node = {
          _rowId: genFid(),
          _parentId: null,
          outName: seg,
          _prevOutName: seg,
          outType: 'object', // 中间容器先默认 object，后面元数据再覆盖
          transform: '',
          outDesc: '',
          children: [],
          _insertVar: '',
          _insertGlobal: '',
          _cascaderKey: 0,
          _parseHint: '',
          _parseHintWarn: false
        }
        parentList.push(node)
      }
      if (isLast) {
        const meta = allLeafMeta.get(fullPath) || {}
        node.outType = meta.dataType || 'string'
        node.transform = meta.transform || ''
        node.outDesc = meta.desc || ''
        onTransformChange(node, node.transform)
        if ((node.outType === 'object' || node.outType === 'array') && !node.children) {
          node.children = []
        }
      }
      if (!node.children) node.children = []
      parentList = node.children
    }
  }

  // 修正：如果元数据中某路径本身就是 array/object 容器，覆盖该节点的类型/描述/值
  for (const [path, meta] of allLeafMeta.entries()) {
    if (meta.dataType !== 'object' && meta.dataType !== 'array') continue
    const segments = path.split('.').filter(Boolean)
    let list = virtualRootChildren
    let target = null
    for (const seg of segments) {
      target = list.find(c => c.outName === seg)
      if (!target) break
      list = target.children || []
    }
    if (target) {
      target.outType = meta.dataType
      if (meta.desc) target.outDesc = meta.desc
      if (meta.transform) target.transform = meta.transform
      if (!target.children) target.children = []
    }
  }

  return virtualRootChildren
}

// ============ 区块（{"data":..., "meta":...}）序列化 / 反序列化 ============
// 每个区块一个 jsonString：
//   data：参数名 → 默认值/引用（运行时映射替换）
//   meta：字段路径 → {type, required, description}（供桥接智能体理解字段语义）
function parseBlock(json) {
  try { return JSON.parse(json || '{}') || {} } catch { return {} }
}
function blockData(json) {
  const b = parseBlock(json)
  return b && b.data && typeof b.data === 'object' ? b.data : {}
}
function blockMeta(json) {
  const b = parseBlock(json)
  return b && b.meta && typeof b.meta === 'object' ? b.meta : {}
}
function makeBlock(data, meta) {
  return JSON.stringify({ data: data || {}, meta: meta || {} })
}

// 按声明类型把输入值转成合适的 JSON 值（含 {{}} 引用时保持字符串）
function coerceValue(val, type) {
  if (val === null || val === undefined || val === '') return ''
  if (typeof val !== 'string') return val
  if (val.includes('{{')) return val
  const t = (type || 'string').toLowerCase()
  if (t === 'int' || t === 'long' || t === 'short' || t === 'byte') {
    const n = Number(val); return Number.isFinite(n) ? Math.trunc(n) : val
  }
  if (t === 'float' || t === 'double' || t === 'decimal') {
    const n = Number(val); return Number.isFinite(n) ? n : val
  }
  if (t === 'bool') return val === 'true' ? true : (val === 'false' ? false : val)
  if (t === 'object' || t === 'array') { try { return JSON.parse(val) } catch { return val } }
  return val
}

// 单引用判断：整串就是一个 {{xxx}} 时返回引用内容
function singleRefInner(val) {
  if (typeof val !== 'string') return null
  const m = /^\s*\{\{\s*([^}]+?)\s*\}\}\s*$/.exec(val)
  return m ? m[1] : null
}

// 路径分段：a.b[0].c → ['a','b','0','c']
function pathSegments(path) {
  return String(path || '').split(/\.|\[(\d+)\]/).filter(s => s !== undefined && s !== '')
}

// 按路径在对象上设值，自动创建中间对象/数组
function setByPath(root, path, value) {
  const segs = pathSegments(path)
  if (segs.length === 0) return
  let cur = root
  for (let i = 0; i < segs.length - 1; i++) {
    const seg = segs[i]
    const nextIsIndex = /^\d+$/.test(segs[i + 1])
    if (/^\d+$/.test(seg)) {
      const idx = Number(seg)
      while (cur.length <= idx) cur.push(nextIsIndex ? [] : {})
      if (cur[idx] == null || typeof cur[idx] !== 'object') cur[idx] = nextIsIndex ? [] : {}
      cur = cur[idx]
    } else {
      if (cur[seg] == null || typeof cur[seg] !== 'object') cur[seg] = nextIsIndex ? [] : {}
      cur = cur[seg]
    }
  }
  const last = segs[segs.length - 1]
  if (/^\d+$/.test(last)) {
    const idx = Number(last)
    while (cur.length <= idx) cur.push(null)
    cur[idx] = value
  } else {
    cur[last] = value
  }
}

// 值 → 展示字符串
function valueToText(val) {
  if (val === null || val === undefined) return ''
  return typeof val === 'string' ? val : (typeof val === 'object' ? JSON.stringify(val) : String(val))
}

// 值 → 推测类型
function guessType(val) {
  if (typeof val === 'number') return Number.isInteger(val) ? 'int' : 'double'
  if (typeof val === 'boolean') return 'bool'
  return 'string'
}

// 扁平区块（header/query/path）：行 → {data, meta}
function buildFlatBlock(rows, isEnter) {
  const data = {}
  const meta = {}
  for (const r of rows || []) {
    const key = ((isEnter ? r.name : r.outName) || '').trim()
    if (!key) continue
    const type = (isEnter ? r.type : r.outType) || 'string'
    data[key] = coerceValue(isEnter ? r.defaultValue : r.transform, type)
    meta[key] = {
      type,
      required: isEnter ? !!r.required : false,
      description: (isEnter ? r.desc : r.outDesc) || ''
    }
  }
  return makeBlock(data, meta)
}

// 树形区块（body）：树 → {data, meta}（路径规则与后端一致：父为数组用 [key]）
function buildTreeBlock(rows) {
  const data = {}
  const meta = {}
  for (const { path, row } of flattenBodyTree(rows || [])) {
    if (!path) continue
    const type = row.outType || 'string'
    const isContainer = type === 'object' || type === 'array'
    const hasChildren = !!(row.children && row.children.length > 0)
    meta[path] = { type, required: !!row.required, description: row.outDesc || '' }
    if (!isContainer) setByPath(data, path, coerceValue(row.transform, type))
    else if (!hasChildren) setByPath(data, path, type === 'array' ? [] : {})
  }
  return makeBlock(data, meta)
}

// 取路径最后一段：data.data[0].daytype → daytype
function lastPathSegment(path) {
  const m = /([^.\[\]]+)\s*$/.exec(String(path || ''))
  return m ? m[1] : ''
}

// 响应映射行 → 后端字段完整路径表（uid → a.b[0].c）
// 行的 fieldName 是「所在层级的键名」（数组元素为下标），逐层拼接得到后端可用的完整路径
function mappingRefPathMap(rows) {
  const childrenOf = (uid) => (rows || []).filter(r => (r.parentId ?? null) === uid)
  const map = new Map()
  const walk = (row, parentPath, parentIsArray) => {
    const name = String(row.fieldName || '').trim()
    let fullPath
    if (parentPath === '') fullPath = name
    else if (parentIsArray) fullPath = `${parentPath}[${name || '0'}]`
    else fullPath = name ? `${parentPath}.${name}` : parentPath
    map.set(row._uid, fullPath)
    for (const c of childrenOf(row._uid)) walk(c, fullPath, row.kind === 'array')
  }
  for (const r of childrenOf(null)) walk(r, '', false)
  return map
}

// 去掉路径最后一段：data[0].daytype → data[0]；data[0] → data
function parentPathOf(path) {
  const s = String(path || '')
  const i = Math.max(s.lastIndexOf('.'), s.lastIndexOf('['))
  return i > 0 ? s.slice(0, i) : ''
}

// meta（后端字段完整路径 → 元数据，含未配映射的字段）→ 响应映射行，用于第三页恢复。
// meta 的键是「前序遍历」写入的（父先于子、同级按原字段顺序），直接按它给出的顺序成行即可，
// 这样子行紧跟在父行之后，表格里的展开/缩进才是正常的树形；不要额外排序（会打乱父子相邻关系）。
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

function rowsFromMeta(meta) {
  const rows = []
  const byPath = new Map()
  // 同一条「前 N 条」规则：第 N 条之后的记录（下标 >= N）连同其子字段一律不还原
  const keys = Object.keys(meta || {}).filter(k => k && !pathExceedsRecordLimit(k))
  for (const path of keys) {
    const m = meta[path] || {}
    const kind = m.type === 'array' ? 'array' : (m.type === 'object' ? 'object' : 'leaf')
    const row = {
      _uid: genFid(),
      parentId: null,
      _metaPath: path,
      fieldName: m.field || lastPathSegment(path),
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

// 响应映射：行 → 区块
// data 只放「配了返回字段名」的节点（未配的不进 data，运行时由后端以原始返回为基准原样带出）；
// 数组按元素逐个存（配了的存模板，没配的用 null 占位，尾部 null 去掉），多层 list / list→object→list 同样逐层展开；
// meta 存全部字段（后端完整路径 → 类型/描述/样例，mapped 记录映射后的返回字段名），供第三页恢复完整字段树。
function buildResponseMappingBlock(rows, includeData = true) {
  const list = (rows || []).filter(r => r.fieldName || r.outputName)
  const childrenOf = (uid) => list.filter(r => (r.parentId ?? null) === uid)
  const pathMap = mappingRefPathMap(list)
  const meta = {}

  const buildNode = (row) => {
    const path = pathMap.get(row._uid) || row.fieldName || ''
    const children = childrenOf(row._uid)
    const isArr = row.kind === 'array'
    const isObj = row.kind === 'object'

    // meta：所有节点都写（含未配映射的），key 为后端字段完整路径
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
        const built = buildNode(c)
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
        const built = buildNode(c)
        if (!built.hasMapping) continue           // 未配映射的字段不进 data
        const ck = String(c.outputName || c.fieldName || '').trim() || '0'
        obj[ck] = built.tpl
        hasMapping = true
      }
      return { tpl: hasMapping ? obj : null, hasMapping }
    }

    // 叶子：引用该叶子自身的后端字段名（键名由上层决定 = 返回字段名）。
    // 不拼父级路径：后端是逐层就地改名，每层只认当前层的键名；
    // 且字段名本身可能含点号（平铺键 FMaterialID.FNumber），拼成路径会产生歧义、后端无法还原。
    return {
      tpl: row.outputName ? '{{' + (row.fieldName || path) + '}}' : null,
      hasMapping: !!row.outputName
    }
  }

  const data = {}
  for (const r of childrenOf(null)) {
    const built = buildNode(r)
    if (!built.hasMapping) continue
    const key = String(r.outputName || r.fieldName || '').trim()
    if (!key) continue
    data[key] = built.tpl
  }
  // includeData=false：只提交字段树（meta），data 置空 —— 选了「代码处理」时映射不生效，用这种形态上行
  return makeBlock(includeData ? data : {}, meta)
}

// 构建保存/测试用的配置DTO（区块 jsonString 形式）。
// 两套「响应处理」配置互斥，只提交当前启用的那套，另一套清空（看的子页面不影响这里）：
// - 启用了代码处理：responseMode 提交 code，映射数据 data 置空（meta 保留，字段树与返回字段名仍可还原）；
// - 走可视化映射：responseMode 提交 visual，后置操作置 enabled=false + code 空，避免把不生效的脚本一起提交。
function buildConfigDto() {
  const codeMode = postScript.value.enabled === true
  return {
    connectBridgeInfoId: Number(bridgeId.value) || 0,
    enterApiDetailsAndGoUrlDetails: {
      enterApiDetails: { pathOrUrl: (inbound.url || '').trim(), httpMethod: inbound.method, contentType: inbound.contentType },
      goUrlDetails: { pathOrUrl: (outbound.url || '').trim(), httpMethod: outbound.method, contentType: outbound.contentType }
    },
    // 代码操作：前置（改出站请求，与响应处理方式无关，原样提交）/ 后置（改返回体）
    preScript: { ...preScript.value },
    postScript: codeMode ? { ...postScript.value } : { ...postScript.value, enabled: false, code: '' },
    responseMode: codeMode ? 'code' : 'visual',
    enterHeadersJson: buildFlatBlock(inbound.inputParams.filter(p => p.location === 'header'), true),
    enterBodyJson: buildTreeBlock(inboundBodyTreeRows.value || []),
    goPathJson: buildFlatBlock(paramMappingRows.value.filter(m => m.outLocation === 'path'), false),
    goQueryJson: buildFlatBlock(paramMappingRows.value.filter(m => m.outLocation === 'query'), false),
    goHeadersJson: buildFlatBlock(paramMappingRows.value.filter(m => m.outLocation === 'header'), false),
    goBodyJson: buildTreeBlock(bodyTreeRows.value || []),
    // 响应映射：启用代码处理时只提交字段树（data 置空），否则提交完整映射
    responseMappingJson: codeMode
      ? buildResponseMappingBlock(outputParamRows.value, false)
      : buildResponseMappingBlock(outputParamRows.value)
  }
}

// 测试请求复用同一份配置DTO（后端已合并为同一结构）
function buildTestDto() {
  return buildConfigDto()
}

// ============ 区块 → 行 / 树（加载回显） ============

// 扁平区块 → 行
function flatBlockToRows(json, { isEnter, location }) {
  const data = blockData(json)
  const meta = blockMeta(json)
  const rows = []
  for (const [key, value] of Object.entries(data)) {
    const m = meta[key] || {}
    const type = m.type || guessType(value)
    if (isEnter) {
      const row = {
        _id: genFid(),
        name: key,
        _prevName: key,
        type,
        location,
        required: !!m.required,
        defaultValue: valueToText(value),
        desc: m.description || '',
        _insertGlobal: '',
        _defaultParseHint: '',
        _defaultParseHintWarn: false
      }
      onDefaultValueChange(row, row.defaultValue)
      rows.push(row)
    } else {
      const row = {
        _rowId: genFid(),
        outName: key,
        _prevOutName: key,
        outLocation: location,
        outType: type,
        transform: valueToText(value),
        outDesc: m.description || '',
        _insertVar: '',
        _cascaderKey: 0,
        _parseHint: '',
        _parseHintWarn: false
      }
      onTransformChange(row, row.transform)
      rows.push(row)
    }
  }
  return rows
}

// 树形区块 → 树行
function treeBlockToRows(json, { isEnter }) {
  return nestedToTreeRows(blockData(json), blockMeta(json), '', false, isEnter)
}

function makeTreeRow(key, m, isEnter) {
  return {
    _rowId: genFid(),
    _parentId: null,
    outName: key,
    _prevOutName: key,
    outType: (m && m.type) || 'string',
    transform: '',
    outDesc: (m && m.description) || '',
    required: isEnter ? !!(m && m.required) : false,
    children: [],
    _insertVar: '',
    _insertGlobal: '',
    _cascaderKey: 0,
    _parseHint: '',
    _parseHintWarn: false
  }
}

function nestedToTreeRows(obj, meta, pathPrefix, parentIsArray, isEnter) {
  const rows = []
  if (obj === null || typeof obj !== 'object' || Array.isArray(obj)) return rows
  for (const [key, val] of Object.entries(obj)) {
    const path = pathPrefix === '' ? key : (parentIsArray ? `${pathPrefix}[${key}]` : `${pathPrefix}.${key}`)
    const m = meta[path] || {}
    const node = makeTreeRow(key, m, isEnter)
    if (Array.isArray(val)) {
      node.outType = 'array'
      node.children = arrayBlockToTreeRows(val, meta, path, isEnter)
    } else if (val !== null && typeof val === 'object') {
      node.outType = 'object'
      node.children = nestedToTreeRows(val, meta, path, false, isEnter)
    } else {
      node.outType = m.type || guessType(val)
      node.transform = valueToText(val)
    }
    if (isEnter) onInboundTreeTransformChange(node, node.transform)
    rows.push(node)
  }
  return rows
}

function arrayBlockToTreeRows(arr, meta, path, isEnter) {
  const rows = []
  arr.forEach((item, idx) => {
    const key = String(idx)
    const itemPath = `${path}[${key}]`
    const m = meta[itemPath] || {}
    const node = makeTreeRow(key, m, isEnter)
    if (Array.isArray(item)) {
      node.outType = 'array'
      node.children = arrayBlockToTreeRows(item, meta, itemPath, isEnter)
    } else if (item !== null && typeof item === 'object') {
      node.outType = 'object'
      node.children = nestedToTreeRows(item, meta, itemPath, false, isEnter)
    } else {
      node.outType = m.type || guessType(item)
      node.transform = valueToText(item)
    }
    if (isEnter) onInboundTreeTransformChange(node, node.transform)
    rows.push(node)
  })
  return rows
}

// 响应映射区块 → 行
function responseMappingBlockToRows(json) {
  const data = blockData(json)
  const meta = blockMeta(json)
  const rows = []

  const walkChildren = (obj, parentUid, parentPath, parentIsArray) => {
    for (const [key, val] of Object.entries(obj || {})) {
      const path = parentPath === '' ? key : (parentIsArray ? `${parentPath}[${key}]` : `${parentPath}.${key}`)
      walkNode(val, key, parentUid, path)
    }
  }

  const walkNode = (val, outKey, parentUid, path) => {
    const m = meta[path] || {}
    const uid = genFid()
    const base = {
      _uid: uid,
      parentId: parentUid,
      description: m.description || '',
      sampleValue: m.sample == null ? '' : String(m.sample)
    }
    if (Array.isArray(val)) {
      rows.push({ ...base, fieldName: m.field || '', kind: 'array', outputName: outKey, outputType: 'array', suggestedType: 'array' })
      const elem = val[0]
      if (elem !== undefined) {
        const idxUid = genFid()
        const idxPath = `${path}[0]`
        const idxMeta = meta[idxPath] || {}
        const elemKind = Array.isArray(elem) ? 'array' : (elem !== null && typeof elem === 'object' ? 'object' : 'leaf')
        rows.push({
          _uid: idxUid,
          parentId: uid,
          fieldName: '0',
          kind: elemKind,
          outputName: '0',
          outputType: elemKind,
          suggestedType: elemKind,
          description: idxMeta.description || '',
          sampleValue: idxMeta.sample == null ? '' : String(idxMeta.sample)
        })
        if (elemKind === 'object') walkChildren(elem, idxUid, idxPath, false)
      }
      return
    }
    if (val !== null && typeof val === 'object') {
      rows.push({ ...base, fieldName: m.field || lastPathSegment(path), kind: 'object', outputName: outKey, outputType: 'object', suggestedType: 'object' })
      walkChildren(val, uid, path, false)
      return
    }
    const inner = singleRefInner(val)
    rows.push({
      ...base,
      // 该层键名：优先取保存时的 meta.field；旧数据回退为引用路径的最后一段
      fieldName: m.field || lastPathSegment(inner),
      kind: 'leaf',
      outputName: outKey,
      outputType: m.type || 'string',
      suggestedType: m.type || 'string'
    })
  }

  walkChildren(data, null, '', false)
  return rows
}

// 字节数格式化为带单位字符串（B/KB/MB）
function formatSize(bytes) {
  if (bytes == null || bytes <= 0) return '0 B'
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(2)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(2)} MB`
}

async function handleTestRequest() {
  if (!outbound.url.trim()) {
    proxy.$modal.msgWarning('请先填写后端 URL')
    return
  }
  // 校验：必填参数必须填写默认值（测试请求使用默认值发起，缺失会测试失败）
    const missingRequiredDefault = inbound.inputParams.find(p => p.name && p.required && !p.defaultValue)
    if (missingRequiredDefault) {
      proxy.$modal.msgWarning(`参数「${missingRequiredDefault.name}」已勾选必填，必须填写默认值（测试请求时使用）`)
      return
    }
    // 校验：{{}} 映射引用（入站默认值全局参数 + 出站表达式入参）必须存在对应映射，否则拦截测试
    const mappingErrors = validateMappingRefs()
    if (mappingErrors.length > 0) {
      proxy.$modal.msgWarning(mappingErrors[0])
      return
    }
    executing.value = true
  executed.value = false

  try {
    const dto = buildTestDto()
    const resp = await testBridgeApi(dto)
    // 拦截器返回 {code, data, msg} 信封，取 data 即为 ConnectBridgeApiTestResultDto
    const result = resp.data ?? resp

    executing.value = false
    executed.value = true

    // 测试结果字段与后端 ConnectBridgeApiTestResultDto 对齐（camelCase）
    testSuccess.value = result.success ?? false
    testStatus.value = result.status ?? 0
    testTime.value = result.elapsedMilliseconds ?? 0
    testSize.value = formatSize(result.responseSize ?? 0)
    testUrl.value = result.url ?? ''

    // 前置操作：改写后的最终请求 + 执行错误
    finalRequest.value = result.finalRequest ?? null
    preScriptError.value = result.preScriptError || ''
    // 后置操作：代码处理产出的最终返回体 + 执行错误
    postScriptResult.value = result.finalResponse ?? null
    postScriptError.value = result.postScriptError || ''

    // 解析响应体
    const bodyText = result.bodyText ?? ''
    if (result.success) {
      testResultMsg.value = `请求成功，状态码 ${testStatus.value}`

      try {
        const parsed = JSON.parse(bodyText)
        // 超大响应保护：只保留 data 里的前 N 条（展示与映射共用，避免卡死前端）
        const limited = limitResponsePayload(parsed)
        responseTruncateInfo.value = limited.truncated ? limited : null
        _testResponseBody = limited.payload
        testResponseJson.value = JSON.stringify(limited.payload, null, 2)
      } catch {
        _testResponseBody = null
        responseTruncateInfo.value = null
        testResponseJson.value = bodyText === '' ? '""' : bodyText
      }

      if (_testResponseBody) {
        buildOutputParamRows(_testResponseBody)
      } else if (typeof bodyText === 'string') {
        buildOutputParamRows({ value: bodyText })
      } else {
        outputParamRows.value = []
      }

      // 把测试响应交给 AI（写进会话工作区）—— AI 生成第 3 段响应映射时会用 workspace_get 读取它。
      // 这是"用户点的测试，AI 也能看到结果"的唯一通道，失败不影响本次测试本身。
      aiDraft.uploadTestResult(_testResponseBody ?? { value: bodyText })

      // 记住本次测试对应的脚本状态：没改代码就继续显示后端真实结果，改了代码则自动切回本地预渲染
      _backendTestSignature.value = scriptStateSignature()
    } else {
      // 错误来源标识：upstream=下游HTTP调用错误，local=测试接口自身错误
      const srcTag = result.errorSource === 'upstream' ? '【下游HTTP调用错误】' : '【测试接口自身错误】'
      testResultMsg.value = `${srcTag}${result.errorMessage || `请求失败，状态码 ${testStatus.value}`}`
      testResponseJson.value = bodyText
      _testResponseBody = null
      responseTruncateInfo.value = null
      outputParamRows.value = []
    }
  } catch (err) {
    executing.value = false
    executed.value = true
    testSuccess.value = false
    testStatus.value = 0
    testTime.value = 0
    testSize.value = ''
    testUrl.value = ''
    testResponseJson.value = ''
    _testResponseBody = null
    responseTruncateInfo.value = null
    finalRequest.value = null
    postScriptResult.value = null
    preScriptError.value = ''
    postScriptError.value = ''
    testResultMsg.value = err?.msg || err?.message || err
  }
}

function clearTestResult() {
  executed.value = false
  testSuccess.value = false
  testStatus.value = 0
  testTime.value = 0
  testSize.value = ''
  testUrl.value = ''
  finalRequest.value = null
  postScriptResult.value = null
  preScriptError.value = ''
  postScriptError.value = ''
  // 测试结果已清除：脚本预览改由本地预渲染产出
  _backendTestSignature.value = ''
  // 清除测试结果后，从映射列表重建原始响应体
  responseTruncateInfo.value = null
  _testResponseBody = buildOriginalBodyFromRows(outputParamRows.value)
  testResponseJson.value = _testResponseBody ? JSON.stringify(_testResponseBody, null, 2) : ''
  refreshPreviewRows(true)
}

// ============ 步骤3：响应映射（后端响应 → 入站返回） ============
const outputParamRows = ref([])

// 折叠状态独立管理（不放在 row 对象上，避免 toggleCollapse 触发 outputParamRows 的 deep watch + 全量预览重算）
const collapsedMap = ref({})
function isCollapsed(row) { return !!collapsedMap.value[row._uid] }

// 步骤3是否有映射数据（独立于测试状态，加载配置时也能展示）
const hasMappingData = computed(() => outputParamRows.value.length > 0)

const mappedOutputCount = computed(() => {
  return outputParamRows.value.filter(r => r.outputName).length
})

// 扁平化 JSON 为行列表，直接带 fieldName 和 parentId（不再用路径前缀匹配）
let _flattenUidCounter = 0
// 本次展平被「前 N 条」规则挡掉的记录数（供上层红字提示用）；null = 不统计
let _flattenDropStats = null
// maxArrayItems：每个数组层级最多展开前 N 条（0 / 负数 = 不限制）
function flattenJsonPathsTree(obj, fieldName = '', parentUid = null, depth = 0, maxArrayItems = RESPONSE_RECORD_LIMIT, pathPrefix = '') {
  const paths = []

  if (obj === null || obj === undefined) {
    const uid = ++_flattenUidCounter
    paths.push({ _uid: uid, fieldName: fieldName || '(root)', parentId: parentUid, kind: 'leaf', sampleValue: 'null', suggestedType: 'string' })
    return paths
  }

  // 原始值（非 object / 非 array）
  if (typeof obj !== 'object') {
    let v = String(obj)
    if (obj === '') v = '""'
    const suggestedType = (typeof obj === 'number') ? (Number.isInteger(obj) ? 'int' : 'float') : 'string'
    const uid = ++_flattenUidCounter
    paths.push({ _uid: uid, fieldName: fieldName || '(root)', parentId: parentUid, kind: 'leaf', sampleValue: v.substring(0, 50), suggestedType })
    return paths
  }

  // 数组
  if (Array.isArray(obj)) {
    const uid = ++_flattenUidCounter
    // 最外层为数组时（parentUid 为 null），也必须生成一个根数组节点，
    // 否则数组外层会被直接丢弃，导致响应映射把数组误解析成对象
    const isRoot = parentUid == null
    if (fieldName || isRoot) {
      paths.push({ _uid: uid, fieldName: fieldName || '(root)', parentId: parentUid, kind: 'array', sampleValue: `array(${obj.length})`, suggestedType: 'array' })
    }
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
    const childParent = (fieldName || isRoot) ? uid : parentUid
    for (let i = 0; i < itemCount; i++) {
      const item = obj[i]
      const childPath = pathPrefix ? `${pathPrefix}[${i}]` : String(i)
      paths.push(...flattenJsonPathsTree(item, String(i), childParent, depth + 1, maxArrayItems, childPath))
    }
    return paths
  }

  // 对象
  const keys = Object.keys(obj)
  if (keys.length === 0) {
    const uid = ++_flattenUidCounter
    if (fieldName) {
      paths.push({ _uid: uid, fieldName, parentId: parentUid, kind: 'object', sampleValue: 'empty object', suggestedType: 'object' })
    }
    return paths
  }
  const uid = ++_flattenUidCounter
  if (fieldName) {
    paths.push({ _uid: uid, fieldName, parentId: parentUid, kind: 'object', sampleValue: `object(${keys.length})`, suggestedType: 'object' })
  }
  for (const key of keys) {
    const val = obj[key]
    const childPath = pathPrefix ? `${pathPrefix}.${key}` : key
    paths.push(...flattenJsonPathsTree(val, key, fieldName ? uid : parentUid, depth + 1, maxArrayItems, childPath))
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

// 根据 jsonPath 层级关系计算 parentId
// 规则：找到该 jsonPath 的最长有效前缀（对应数组中存在的另一行 jsonPath）
function computeParentIds(rows) {
  // 建立 jsonPath → row 索引
  const pathMap = new Map()
  for (const r of rows) {
    if (r.jsonPath) pathMap.set(r.jsonPath, r)
  }
  for (const r of rows) {
    const path = r.jsonPath
    if (!path || path === '(root)') { r.parentId = null; continue }
    // 尝试所有可能的父路径：从最长前缀开始查找
    let parentPath = null
    for (let i = path.length - 1; i >= 0; i--) {
      const ch = path[i]
      if (ch === '.' || ch === '[') {
        const candidate = path.substring(0, i)
        if (pathMap.has(candidate)) {
          parentPath = candidate
          break
        }
      }
    }
    r.parentId = parentPath && pathMap.has(parentPath) ? pathMap.get(parentPath)._uid : null
  }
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
// 例：data.items[0].name -> [{name:'data'}, {name:'items'}, {name:'[0]'}, {name:'name'}]
// 结果按 jsonPath 缓存（jsonPath 稳定不变，避免每次渲染重复 split/match）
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

// 解析 jsonPath 为路径段数组，如 "data.list[0].id" → [{type:'key',value:'data'}, {type:'key',value:'list'}, {type:'index',value:0}, {type:'key',value:'id'}]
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
// 仅在步骤3可见时才监听，避免在步骤1/2 造成无谓重算
const _previewRows = ref([])
let _previewTimer = null
function refreshPreviewRows(immediate = false) {
  const run = () => { _previewRows.value = outputParamRows.value.map(r => ({ ...r })) }
  if (immediate) { clearTimeout(_previewTimer); run(); return }
  clearTimeout(_previewTimer)
  _previewTimer = setTimeout(run, 300)
}
// 优化：只在步骤2时才监听 outputParamRows 变化，避免在步骤1/2时触发不必要的重算
watch(activeStep, (step) => {
  if (step === 2) refreshPreviewRows(true)
})
watch(() => outputParamRows.value.length, () => {
  if (activeStep.value === 2) refreshPreviewRows(false)
})
refreshPreviewRows(true)

// 映射后的响应预览：用 ParentId 树形结构构建，不再用路径解析
// 优化：只在步骤2时才计算，有缓存
let _previewCache = null
let _previewCacheKey = ''
let _previewCacheRaw = null

const mappedResponsePreview = computed(() => {
  if (activeStep.value !== 2) return '{}'

  const rows = _previewRows.value
  if (rows.length === 0) return '{}'

  // 原始响应体（含 list 全部元素），预览据此复刻后端实际返回：
  // list[0] 已配置 → 其余元素若未真正配置(无字段改名)且结构与 list[0] 一致则复用 list[0] 模板兜底；
  // 若某元素(如 list[1])至少有一个字段改名配置，则走自身配置，不复用 list[0]；
  // 若 list[i] 是另一种对象(字段结构不同)，结构不匹配，则直接兜底为空。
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

// ============ 步骤3「代码处理」预览：前端本地预渲染 + 响应映射配置留档 ============
// 是否配过「返回字段名」：一个都没配时后端会把原始响应原样带出，预览也照此展示，不再显示空 {}
const hasConfiguredMapping = computed(() => outputParamRows.value.some(r => r.outputName))

// 可视化映射页右侧：
// - 代码处理启用时映射不生效（提交给后端的映射 data 也是空的），这一侧两个面板都原样展示后端响应；
// - 可视化映射启用时按映射表产出；一个返回字段名都没配＝后端原样透传，同样展示后端响应
const mappedPreviewText = computed(() => {
  if (postScript.value.enabled) return testResponseJson.value
  if (!hasConfiguredMapping.value) return testResponseJson.value
  const text = mappedResponsePreview.value
  return text && text !== '{}' ? text : testResponseJson.value
})

// 本地预渲染状态：{ running, ok: false, value, error, logs }
const localScriptPreview = ref({ running: false, ok: false, value: undefined, error: '', logs: [] })

// 最近一次「后端测试请求」对应的脚本状态指纹：脚本或响应变了就说明后端结果已过期，改用本地预渲染
const _backendTestSignature = ref('')
function scriptStateSignature() {
  const code = postScript.value.code || ''
  return [postScript.value.enabled ? 1 : 0, postScript.value.timeoutMs, code.length, code, testResponseJson.value.length].join('\u0000')
}

// 本地预渲染的脚本上下文：params 取入参默认值（其中的 {{global.x}} 已解析），globals 取全局参数，
// 与后端 RunPostScript 注入的变量集合保持一致（request 为 null）
function buildLocalScriptContext(data, raw, status) {
  const params = {}
  for (const p of allEnterInputParams.value) {
    if (!p.name) continue
    params[p.name] = resolveExpressionFrontend(p.defaultValue || '')
  }
  const globals = {}
  for (const g of globalPropertiesList.value) {
    if (g.key) globals[g.key] = g.value
  }
  return { request: null, params, globals, data, raw, status, responseHeaders: null }
}

let _localPreviewTimer = null
function scheduleLocalScriptPreview() {
  clearTimeout(_localPreviewTimer)
  _localPreviewTimer = setTimeout(runLocalScriptPreview, 400)
}

async function runLocalScriptPreview() {
  const code = (postScript.value.code || '').trim()
  // 只在「代码处理启用 + 有代码 + 有后端响应样例」时执行：没有响应数据时脚本必然报错，预览没有意义
  if (!postScript.value.enabled || !code || !testResponseJson.value) {
    localScriptPreview.value = { running: false, ok: false, value: undefined, error: '', logs: [] }
    return
  }
  localScriptPreview.value = { ...localScriptPreview.value, running: true }

  // data 与后端口径一致：JSON 响应给根对象，非 JSON 响应给原始文本
  const raw = testResponseJson.value
  const data = _testResponseBody === null || _testResponseBody === undefined ? raw : _testResponseBody
  const result = await runBridgeScriptLocally({
    code,
    context: buildLocalScriptContext(data, raw, testStatus.value || 200),
    timeoutMs: postScript.value.timeoutMs
  })
  localScriptPreview.value = {
    running: false,
    ok: !!result.ok,
    value: result.value,
    error: result.ok ? '' : (result.error || '本地执行失败'),
    logs: result.logs || []
  }
}

// 编写过程中不跑脚本：编辑器有焦点时一律跳过，失焦时才执行一次
const scriptEditorFocused = ref(false)
function onScriptEditorFocus() {
  scriptEditorFocused.value = true
}
function onScriptEditorBlur() {
  scriptEditorFocused.value = false
  scheduleLocalScriptPreview()
}

// 脚本 / 开关 / 子页面 / 响应样例变化后重算（防抖 400ms）；编辑中（有焦点）不跑
watch(
  [
    () => responseMode.value,
    () => postScript.value.enabled,
    () => postScript.value.code,
    () => postScript.value.timeoutMs,
    () => testResponseJson.value
  ],
  () => {
    if (scriptEditorFocused.value) return
    scheduleLocalScriptPreview()
  }
)

function stringifyPreviewValue(value) {
  if (value === undefined) return ''
  try {
    const text = JSON.stringify(value, null, 2)
    return text === undefined ? String(value) : text
  } catch {
    return String(value)
  }
}

// 代码处理后的返回体：后端测试请求的真实结果优先，其次前端本地预渲染；脚本没生效时原样返回后端响应
const scriptPreview = computed(() => {
  // 代码处理未启用时后端不会执行后置脚本：这一侧两个面板都原样展示后端响应
  if (!postScript.value.enabled) {
    return {
      text: testResponseJson.value,
      error: '',
      logs: [],
      tag: '可视化映射生效中：原样展示后端响应',
      tagType: 'info',
      emptyText: '（当前为可视化映射，未走代码处理；暂无后端响应）'
    }
  }
  const codeReady = postScript.value.enabled && !!(postScript.value.code || '').trim()
  if (!codeReady) {
    return {
      text: testResponseJson.value,
      error: '',
      logs: [],
      tag: '脚本未启用：返回体=后端原始响应',
      tagType: 'info',
      emptyText: '（脚本未启用，返回体即后端原始响应）'
    }
  }
  if (executed.value && postScriptError.value && _backendTestSignature.value === scriptStateSignature()) {
    return { text: '', error: postScriptError.value, logs: [], tag: '后端测试执行失败', tagType: 'danger', emptyText: '' }
  }
  if (executed.value
    && postScriptResult.value !== null && postScriptResult.value !== undefined
    && _backendTestSignature.value === scriptStateSignature()) {
    return {
      text: postScriptResultJson.value,
      error: '',
      logs: [],
      tag: '后端测试结果',
      tagType: 'success',
      emptyText: '（脚本未 return，后端按原始响应返回）'
    }
  }
  const local = localScriptPreview.value
  if (local.running) {
    return { text: '', error: '', logs: [], tag: '本地预渲染中…', tagType: 'info', emptyText: '（本地预渲染中…）' }
  }
  if (local.error) {
    return { text: '', error: local.error, logs: local.logs || [], tag: '本地预渲染失败', tagType: 'danger', emptyText: '' }
  }
  if (local.ok) {
    const value = local.value
    // 与后端口径对齐：脚本未 return（null）→ 回退；代码处理下映射 data 是空的（见 buildConfigDto），
    // 所以回退结果就是原样返回后端响应；return 的对象字段平铺、数组/标量整体作为返回体（不再包一层 { data: 值 }）
    if (value === null || value === undefined) {
      return {
        text: testResponseJson.value,
        error: '',
        logs: local.logs || [],
        tag: '脚本未 return：按响应映射/原样返回',
        tagType: 'info',
        emptyText: '（脚本未 return）'
      }
    }
    const isArray = Array.isArray(value)
    const isPlainObject = typeof value === 'object' && !isArray
    return {
      text: stringifyPreviewValue(value),
      error: '',
      logs: local.logs || [],
      tag: isPlainObject
        ? '本地预渲染（前端沙箱）'
        : (isArray ? '本地预渲染：数组整体作为返回体（不包 data）' : '本地预渲染：标量整体作为返回体（不包 data）'),
      tagType: 'success',
      emptyText: '（脚本未 return，按原始响应返回）'
    }
  }
  if (!testResponseJson.value) {
    return { text: '', error: '', logs: [], tag: '暂无后端响应', tagType: 'info', emptyText: '（暂无后端响应：请先在步骤2发送测试请求）' }
  }
  return { text: testResponseJson.value, error: '', logs: [], tag: '脚本未执行：返回体=后端原始响应', tagType: 'info', emptyText: '' }
})

onBeforeUnmount(() => {
  clearTimeout(_localPreviewTimer)
  disposeBridgeScriptSandbox()
})

// 在 result 中按 segments 路径设置值，自动创建嵌套对象/数组
function setNestedValue(result, outputSegments, value) {
  if (outputSegments.length === 0) return
  let current = result
  for (let i = 0; i < outputSegments.length - 1; i++) {
    const seg = outputSegments[i]
    const nextSeg = outputSegments[i + 1]
    const expectArray = nextSeg.type === 'index'
    if (seg.type === 'key') {
      const existing = current[seg.value]
      if (existing === undefined || existing === null ||
          (expectArray && !Array.isArray(existing)) ||
          (!expectArray && (typeof existing !== 'object' || Array.isArray(existing)))) {
        current[seg.value] = expectArray ? [] : {}
      }
      current = current[seg.value]
    } else {
      while (current.length <= seg.value) {
        current.push(expectArray ? [] : {})
      }
      const existing = current[seg.value]
      if (existing === null || existing === undefined ||
          (expectArray && !Array.isArray(existing)) ||
          (!expectArray && (typeof existing !== 'object' || Array.isArray(existing)))) {
        current[seg.value] = expectArray ? [] : {}
      }
      current = current[seg.value]
    }
  }
  const lastSeg = outputSegments[outputSegments.length - 1]
  if (lastSeg.type === 'key') {
    current[lastSeg.value] = value
  } else {
    while (current.length <= lastSeg.value) {
      current.push(undefined)
    }
    current[lastSeg.value] = value
  }
}

// ============ 保存 ============
const saving = ref(false)

// 前端 type → DTO dataType 映射（DTO 正则: string|int|float|bool|date）
function toDataType(type) {
  return type || 'string'
}
// DTO dataType → 前端 type
function fromDataType(dataType) {
  return dataType || 'string'
}
// 前端 outputType → DTO returnType：直接透传，类型字典由 BridgeSelectOptions.paramType 统一管理
function toReturnType(outputType) {
  return outputType || 'string'
}

// 构建 ConnectBridgeApiParamConfigDto（字段名与后端 DTO 一致，camelCase）
// isRequired / description / kind / parentId / inputIds 都有后端默认值，仅在确有值时才传
function buildParamDto({ id = 0, inputIds, paramKey, paramValue, dataType, isRequired, description, kind, parentId }) {
  const dto = {
    id: Number(id) || 0,
    paramKey: paramKey || '',
    paramValue: paramValue || '',
    dataType: toDataType(dataType)
  }
  if (inputIds) dto.inputIds = inputIds
  if (isRequired != null) dto.isRequired = Number(isRequired) || 0
  if (description) dto.description = description
  if (kind) dto.kind = kind
  if (parentId != null) dto.parentId = Number(parentId) || -1
  return dto
}

// 从映射值/表达式中解析 {{position.path[0].field}} 并提取绑定的入参ID列表
// 入参 name 统一为 position.path（如 body.user.id、header.Content-Type），fullPath 直接匹配
function resolveInputIds(transform, inputParams) {
  if (!transform) return ''
  // 仅匹配未转义的 {{position.path}}（\{{xxx}} 为字面量，跳过）
  const matches = transform.matchAll(/(?<!\\)\{\{(\w+)((?:\.[^}\s]+|\[\d+\])*)\}\}/g)
  const ids = []
  for (const m of matches) {
    const fullPath = m[1] + (m[2] || '')
    const param = inputParams.find(p => p.name === fullPath)
    if (param && param.id) ids.push(param.id)
  }
  return [...new Set(ids)].join(',')
}

// ============ 参数树渐进构建状态（BodyParamTree 大 JSON 逐层加载期间禁止保存，避免提交残缺数据） ============
const _treeBuildingCount = ref(0)
function onTreeBuildStart() {
  _treeBuildingCount.value++
}
function onTreeBuildEnd() {
  _treeBuildingCount.value = Math.max(0, _treeBuildingCount.value - 1)
}

async function handleSave() {
  // 参数树还在渐进构建中（大 JSON 逐层补全），等构建完成再保存，避免提交残缺数据
  if (_treeBuildingCount.value > 0) {
    proxy.$modal.msgWarning('参数树正在构建中，请稍候片刻再保存')
    return
  }
  if (!bridgeId.value) {
    proxy.$modal.msgWarning('缺少 Bridge ID，无法保存')
    return
  }
  if (!validateInboundPathSuffix()) return

  // 校验：参数名不能重复
  const nameSet = new Set()
  const duplicates = []
  for (const p of inbound.inputParams) {
    if (!p.name) continue
    if (nameSet.has(p.name)) duplicates.push(p.name)
    nameSet.add(p.name)
  }
  if (duplicates.length > 0) {
    proxy.$modal.msgWarning(`参数名重复：${[...new Set(duplicates)].join('、')}`)
    return
  }

  // 校验：必填参数必须填写默认值（测试请求时使用默认值发起）
  const missingRequiredDefault = inbound.inputParams.find(p => p.name && p.required && !p.defaultValue)
  if (missingRequiredDefault) {
    proxy.$modal.msgWarning(`参数「${missingRequiredDefault.name}」已勾选必填，必须填写默认值（测试请求时使用）`)
    return
  }
  // 校验入站 body 树形参数的必填项（使用 ParentId 树形结构，不再展平路径）
  const inboundBodyTreeList4Validate = bodyTreeToParentIdList(inboundBodyTreeRows.value || [])
  const missingTreeRequired = inboundBodyTreeList4Validate.find(item =>
    item.row.required && !item.row.transform && item.kind !== 'object' && item.kind !== 'array'
  )
  if (missingTreeRequired) {
    proxy.$modal.msgWarning(`Body 参数「${missingTreeRequired.row.outName}」已勾选必填，必须填写默认值（测试请求时使用）`)
    return
  }

  // 校验：出站参数名不能重复（仅同组内查重，不同组允许同名）
  const outDuplicates = []
  const nonBodyGroups = {}
  paramMappingRows.value.forEach(r => {
    if (!r.outName) return
    const loc = r.outLocation || 'header'
    if (!nonBodyGroups[loc]) nonBodyGroups[loc] = new Set()
    if (nonBodyGroups[loc].has(r.outName)) outDuplicates.push(r.outName)
    nonBodyGroups[loc].add(r.outName)
  })
  // body 树形参数用 ParentId 分组查重（同父下唯一，不同层级允许同名，含容器行）
  const bodyTreeList = bodyTreeToParentIdList(bodyTreeRows.value || [])
  const byParentMap = new Map()
  for (const item of bodyTreeList) {
    if (!item.row.outName) continue
    const pid = item.parentId ?? -1
    if (!byParentMap.has(pid)) byParentMap.set(pid, new Set())
    if (byParentMap.get(pid).has(item.row.outName)) outDuplicates.push(item.row.outName)
    byParentMap.get(pid).add(item.row.outName)
  }
  if (outDuplicates.length > 0) {
    proxy.$modal.msgWarning(`出站参数名重复（同一层级）：${[...new Set(outDuplicates)].join('、')}`)
    return
  }

  // 校验：入站 body 树形参数同父下重名（同层唯一，不同层级允许同名，含容器行）
  const inboundBodyDupNames = []
  const inboundByParentMap = new Map()
  for (const item of bodyTreeToParentIdList(inboundBodyTreeRows.value || [])) {
    if (!item.row.outName) continue
    const pid = item.parentId ?? -1
    if (!inboundByParentMap.has(pid)) inboundByParentMap.set(pid, new Set())
    if (inboundByParentMap.get(pid).has(item.row.outName)) inboundBodyDupNames.push(item.row.outName)
    inboundByParentMap.get(pid).add(item.row.outName)
  }
  if (inboundBodyDupNames.length > 0) {
    proxy.$modal.msgWarning(`Body 参数名重复（同一层级）：${[...new Set(inboundBodyDupNames)].join('、')}`)
    return
  }

  // 校验：{{}} 映射引用（入站默认值全局参数 + 出站表达式入参）必须存在对应映射，否则拦截保存
  const mappingErrors = validateMappingRefs()
  if (mappingErrors.length > 0) {
    proxy.$modal.msgWarning(mappingErrors[0])
    return
  }

  saving.value = true

  // 按区块（data + meta）组装配置DTO
  const dto = buildConfigDto()

  try {
    await updateBridgeApiConfig(dto)
    proxy.$modal.msgSuccess('保存成功')
    // 保存成功：草稿使命完成，清掉会话工作区里的槽位（AI 下次要改会重新生成）
    await aiDraft.clearDraft()
    router.back()
  } catch (e) {
    proxy.$modal.msgError('保存失败：' + (e.message || ''))
  } finally {
    saving.value = false
  }
}

// ============ 加载已有配置 ============
// ============ 加载已有配置（分阶段填充，步骤级渐进渲染） ============
// 步骤1（入站接口）填充：页面进入即执行，保证首屏尽快可用
function fillInboundStep(dto) {
  const enterApi = dto.enterApiDetailsAndGoUrlDetails?.enterApiDetails
  // 回填已保存的入站路径（只存 /api 之后的自定义段）；没有保存过则默认 /{连接器ID}
  fillInboundPathFromSaved(enterApi?.pathOrUrl)
  if (enterApi) {
    inbound.method = enterApi.httpMethod || 'POST'
    inbound.contentType = enterApi.contentType || 'application/json'
  }

  // 回填入参：header 区块 → 扁平行；body 区块 → 树形行
  inbound.inputParams = flatBlockToRows(dto.enterHeadersJson, { isEnter: true, location: 'header' })
  inboundBodyTreeRows.value = treeBlockToRows(dto.enterBodyJson, { isEnter: true })
}

// 步骤2（出站请求）填充：后台预渲染阶段调用
function fillOutboundStep(dto) {
  // 回填步骤2：出站接口
  const goUrl = dto.enterApiDetailsAndGoUrlDetails?.goUrlDetails
  if (goUrl) {
    outbound.url = goUrl.pathOrUrl || ''
    outbound.method = goUrl.httpMethod || 'POST'
    outbound.contentType = goUrl.contentType || 'application/json'
  }

  // 回填出站参数：path/query/header 区块 → 扁平行；body 区块 → 树形行
  paramMappingRows.value = [
    ...flatBlockToRows(dto.goPathJson, { isEnter: false, location: 'path' }),
    ...flatBlockToRows(dto.goQueryJson, { isEnter: false, location: 'query' }),
    ...flatBlockToRows(dto.goHeadersJson, { isEnter: false, location: 'header' })
  ]
  // 回填前置操作（改出站请求）
  preScript.value = normalizeScriptConfig(dto.preScript)
  // 回填后置操作（改返回体）：它的 enabled 即「代码处理」启用开关
  postScript.value = normalizeScriptConfig(dto.postScript)
  // 打开页面时默认落在"实际启用"的那个子页面（之后两者互不影响）
  responseMode.value = postScript.value.enabled ? 'code' : 'visual'
  bodyTreeRows.value = treeBlockToRows(dto.goBodyJson, { isEnter: false })
}

// 步骤3（响应映射）填充：后台预渲染阶段调用
function fillMappingStep(dto) {
  // 从 meta 恢复完整字段树（含未配映射的字段），映射关系由 meta.mapped 还原
  const meta = blockMeta(dto.responseMappingJson)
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

  // 回填后置操作（enabled 即「代码处理」启用开关），并让子页面落在实际启用的那一侧
  postScript.value = normalizeScriptConfig(dto.postScript)
  responseMode.value = postScript.value.enabled ? 'code' : 'visual'
}

// 把后端返回的脚本配置归一化为前端编辑器所需结构，兼容 null/缺失/脏数据
function normalizeScriptConfig(raw) {
  if (!raw) return { enabled: false, code: '', timeoutMs: 3000 }
  return {
    enabled: raw.enabled === true,
    code: typeof raw.code === 'string' ? raw.code : '',
    timeoutMs: Number(raw.timeoutMs) > 0 ? Number(raw.timeoutMs) : 3000
  }
}

// 入口：拉取配置后立即填充步骤1并挂载，步骤2/3 交给后台逐帧预渲染
async function loadExistingConfig() {
  if (!bridgeId.value) {
    _configReady.value = true
    return
  }

  let dto = null
  try {
    const resp = await getBridgeApiConfig(bridgeId.value)
    const d = resp.data?.result ?? resp.data
    if (d && d.enterApiDetailsAndGoUrlDetails) dto = d
  } catch (e) {
    dto = null // 加载失败按新建处理
  }

  if (dto) {
    _configDto = dto
    fillInboundStep(dto)
    markStepLoaded(0)
  } else {
    // 无配置，新建模式：仅挂载步骤1空表单，其余步骤切换时按需挂载
    markStepLoaded(0)
    autoFillInboundPath()
  }

  // 顺序很重要：先置"已就绪"，再补挂载。
  // 用户在配置回来之前可能已经翻到后面步骤了 —— 那时 ensureStepLoaded 会拒绝标记（见上面的竞态说明），
  // 这里立刻补一次，让用户当前停留的那一步马上拿到数据。
  _configReady.value = true
  ensureStepLoaded(activeStep.value)

  if (dto) {
    // 步骤2/3 后台逐帧预渲染，用户切换过去时无需再等待
    startBackgroundStepLoad()
  }
  // 配置就绪前收到的 AI 草稿，现在底座才是完整的，可以安全合并了
  flushPendingDraft()
}

// ============ 下拉框选项（由后端配置，页面加载时拉取一次） ============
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
const _STANDALONE_PARAM_TYPE = _DEFAULT_PARAM_TYPE.filter(o => o.value !== 'object' && o.value !== 'array')

const selectOptions = ref({
  httpMethodEnter: [],
  httpMethodGo: [],
  contentTypeEnter: [],
  contentTypeGo: [],
  paramType: [..._DEFAULT_PARAM_TYPE],
  // Body（含 object/array）与非Body（仅标量）两套类型下拉，由后端 BridgeSelectOptions.bodyParamType/standaloneParamType 下发
  bodyParamType: [..._DEFAULT_PARAM_TYPE],
  standaloneParamType: [..._STANDALONE_PARAM_TYPE],
  paramLocationEnter: [],
  paramLocationGo: [],
  systemVar: []
})
async function loadSelectOptions() {
  try {
    const resp = await getBridgeApiConfigOptions()
    const data = resp.data ?? resp
    if (data && typeof data === 'object') {
      // 后端下发的完整字典直接覆盖；若后端旧版本缺少 bodyParamType/standaloneParamType，则用默认值兜底
      selectOptions.value = {
        ...selectOptions.value,
        ...data,
        bodyParamType: data.bodyParamType && data.bodyParamType.length > 0 ? data.bodyParamType : selectOptions.value.bodyParamType,
        standaloneParamType: data.standaloneParamType && data.standaloneParamType.length > 0 ? data.standaloneParamType : selectOptions.value.standaloneParamType
      }
    }
  } catch (e) {
    // 加载失败保留默认空数组，下拉框为空
  }
}

// ============ 初始化 ============
// 先加载全局参数列表，再加载配置回填：避免配置回填时全局参数未就绪，
// 把 defaultValue 里的 {{key}} 误判为"不存在的全局参数"
loadGlobalProperties().finally(() => {
  loadExistingConfig()
})
loadSelectOptions()

// 兜底：全局参数查询返回后，重新解析所有已回填行的引用提示，
// 纠正"全局参数未就绪"窗口期内产生的误报（含入站 body 树行此前未触发解析的情况）
watch(globalPropertiesLoaded, (ready) => {
  if (!ready) return
  const walkRows = (rows, fn) => {
    if (!rows || rows.length === 0) return
    rows.forEach(row => {
      fn(row)
      walkRows(row.children, fn)
    })
  }
  // 入站：header/query 扁平行 + body 树，两者默认值都只引用全局参数 {{global.xxx}}
  inbound.inputParams.forEach(row => onDefaultValueChange(row, row.defaultValue))
  walkRows(inboundBodyTreeRows.value, row => onInboundTreeTransformChange(row, row.transform))
  // 出站：扁平映射行 + body 树
  paramMappingRows.value.forEach(row => onTransformChange(row, row.transform))
  walkRows(bodyTreeRows.value, row => onTransformChange(row, row.transform))
})
</script>

<style scoped>
/* ============ 输入框错误高亮 & 解析提示 ============ */
:deep(.input-error .el-input__wrapper) {
  box-shadow: 0 0 0 1px #f56c6c inset !important;
}
:deep(.input-error.is-focus .el-input__wrapper) {
  box-shadow: 0 0 0 1px #f56c6c inset, 0 0 0 2px rgba(245, 108, 108, 0.2) !important;
}
.parse-hint {
  margin-top: 4px;
  font-size: 12px;
  line-height: 1.4;
  color: #67c23a;
  white-space: nowrap;
  overflow: hidden;
  text-overflow: ellipsis;
}
.parse-hint.warn {
  color: #f56c6c;
}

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

/* 步骤内容挂载/切换时的淡入动画 */
.step-content-anim {
  animation: stepContentFadeIn 0.25s ease-out;
}
@keyframes stepContentFadeIn {
  from { opacity: 0; transform: translateY(6px); }
  to { opacity: 1; transform: translateY(0); }
}

/* 配置未就绪时的占位。必须有 —— 否则面板是纯空白，用户会以为"数据没了" */
.step-loading {
  padding: 48px 0;
  text-align: center;
  font-size: 13px;
  color: var(--el-text-color-secondary, #909399);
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

/* ============ Header ============ */
.header-list { width: 100%; }
.header-row {
  display: flex; align-items: center; gap: 10px; margin-bottom: 10px;
}

/* ============ 入站接口预览卡片 ============ */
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

/* ============ 请求预览 ============ */
.param-preview {
  background: #f5f7fa;
  border: 1px solid #e4e7ed;
  border-radius: 6px;
  padding: 10px 14px;
  display: flex; flex-wrap: wrap; gap: 8px;
}

.param-preview-item {
  display: flex; align-items: center; gap: 4px; font-size: 13px;
}

.param-key { color: #409eff; font-weight: 500; font-family: monospace; }
.param-arrow { color: #c0c4cc; }
.param-value { color: #e6a23c; font-family: monospace; }
.param-type { color: #909399; font-size: 12px; }
.param-passby { color: #67c23a; font-size: 11px; background: #ecf5ff; padding: 0 4px; border-radius: 3px; }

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

/* ============ el-cascader 自定义样式 ============ */
/* ============ 彻底隐藏 el-cascader 所有选中视觉（小圆圈+路径高亮+实心圆点） ============ */
:deep(.el-cascader-node__label) {
  display: block;
  width: 100%;
}
/* 隐藏单选/多选圆圈外层容器 */
:deep(.el-cascader-node__check) {
  display: none !important;
}
:deep(.el-cascader-node .el-radio) {
  display: none !important;
}
:deep(.el-cascader-node .el-radio__input) {
  display: none !important;
}
/* 隐藏 radio 内部实心/空心圆圈（关键：选中态后再次打开出现的小实心圆点） */
:deep(.el-cascader-node .el-radio__inner) {
  display: none !important;
}
:deep(.el-cascader-node .el-checkbox) {
  display: none !important;
}
:deep(.el-cascader-node .el-checkbox__inner) {
  display: none !important;
}
/* 清除节点选中和激活路径高亮背景色、文字色 */
:deep(.el-cascader-node.is-active),
:deep(.el-cascader-node.in-active-path) {
  background-color: transparent !important;
  color: inherit !important;
  font-weight: inherit !important;
}
/* 清除节点悬停背景与选中背景冲突 */
:deep(.el-cascader-node.is-active:hover),
:deep(.el-cascader-node.in-active-path:hover) {
  background-color: var(--el-fill-color-light) !important;
}
/* 让整个节点可点击 */
:deep(.el-cascader-node) {
  cursor: pointer;
}
</style>
