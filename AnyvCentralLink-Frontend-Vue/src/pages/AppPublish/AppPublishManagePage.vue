<template>
  <!-- spec168：应用编辑器复用 SQL 数据表编辑页模板，占满除最左导航外的整块内容区 -->
  <div v-if="editing" class="lp-editor">
    <header class="lp-editorHeader">
      <div class="lp-editorTitleWrap">
        <span class="lp-editorTitle">{{ isNew ? '新建应用' : editing.name }}</span>
        <span class="lp-editorTag">{{ STATUS_META[editing.status]?.text || '草稿' }}</span>
      </div>
      <div class="lp-editorActions">
        <a-button @click="closeEditor">返回</a-button>
        <a-button :loading="saving" @click="saveEditing()">保存</a-button>
        <a-button :disabled="!editing.id" @click="openManifest">数据配置</a-button>
        <a-button :disabled="!editing.id" @click="openAi">AI 生成</a-button>
        <a-button v-if="editing.status === 'published'" @click="unpublish(editing)">取消发布</a-button>
        <a-button v-else type="primary" @click="publish(editing)">发布</a-button>
      </div>
    </header>

    <div class="lp-editorBody">
      <aside class="lp-editorLeft lp-sqlForm">
        <label class="lp-formLabel"><span class="lp-required">*</span>应用名称</label>
        <a-input
          :value="editing.name"
          placeholder="新建应用"
          @update:value="(value) => patch({ name: String(value) })"
        />

        <label class="lp-formLabel"><span class="lp-required">*</span>来源数据库</label>
        <a-select
          style="width: 100%"
          :value="editingConnectionId"
          placeholder="请选择数据库连接"
          :options="databaseOptions"
          @change="onDatabaseChange"
        >
          <template #notFoundContent>
            <div style="padding: 6px 4px; font-size: 12px; color: rgba(26, 26, 26, 0.55)">
              暂无数据库连接，请先到「系统管理 → 数据库连接」添加
            </div>
          </template>
        </a-select>

        <label class="lp-formLabel">描述</label>
        <a-textarea
          :value="editing.description"
          :rows="3"
          :maxlength="255"
          show-count
          placeholder="可选"
          @update:value="(value) => patch({ description: String(value ?? '') })"
        />

      </aside>

      <section class="lp-editorMain lp-sqlMain">
        <div class="lp-previewPanel" :style="editPreviewPanelStyle">
          <div class="lp-previewHeader">
            <span>页面预览</span>
            <a-tooltip title="全屏预览">
              <span class="lp-sqlIconBtn" @click="editPreviewFullscreen = true">
                <FullscreenOutlined :style="{ fontSize: '14px' }" />
              </span>
            </a-tooltip>
          </div>
          <div class="lp-previewBody lp-appPreviewBody">
            <iframe
              v-if="previewHtml"
              title="应用预览"
              :srcdoc="previewHtml"
              sandbox="allow-scripts allow-same-origin allow-forms"
              class="lp-appEditFrame"
            />
            <a-empty v-else :description="previewing ? '正在渲染…' : '点击「预运行HTML」查看页面效果'" />
          </div>
        </div>

        <div class="lp-splitBar" title="拖动调整页面预览与页面代码的高度" @pointerdown="onEditSplitDown">
          <span class="lp-splitBarGrip" />
        </div>

        <div class="lp-sqlPanel">
          <div class="lp-sqlHeader">
            <span>页面代码</span>
            <div class="lp-sqlButtons">
              <span class="lp-sqlHint">支持 {database}、{appId}、{appName} 占位符</span>
              <a-button type="primary" :loading="previewing" @click="refreshPreview()">预运行HTML</a-button>
            </div>
          </div>
          <div class="lp-sqlEditor">
            <div class="lp-sqlLineNo">1</div>
            <textarea
              class="lp-sqlTextarea"
              spellcheck="false"
              :value="editing.htmlContent || ''"
              @input="(event: any) => patch({ htmlContent: event.target.value })"
            />
          </div>
        </div>
      </section>
    </div>

    <div v-if="editPreviewFullscreen" class="lp-editFullscreen">
      <div class="lp-editFullscreenBar">
        <span>页面预览</span>
        <a-button size="small" @click="editPreviewFullscreen = false">退出全屏</a-button>
      </div>
      <iframe
        v-if="previewHtml"
        title="应用全屏预览"
        :srcdoc="previewHtml"
        sandbox="allow-scripts allow-same-origin allow-forms"
        class="lp-editFullscreenFrame"
      />
      <a-empty v-else description="暂无页面内容" />
    </div>

    <a-modal v-model:open="manifestOpen" title="数据配置（不写代码，全部在这里配）" :width="960" :footer="null">
      <div style="display: flex; gap: 8px; align-items: center; margin-bottom: 8px; flex-wrap: wrap">
        <a-select
          v-model:value="manifestTable"
          style="width: 280px"
          placeholder="选择自建数据表"
          :options="manifestTableOptions"
        />
        <a-button @click="generateManifest">从自建表生成配置</a-button>
        <a-button type="primary" :loading="manifestSaving" @click="saveManifest">校验并保存</a-button>
        <span style="font-size: 12px; color: rgba(26, 26, 26, 0.45)">
          资源 / 字段 / 动作权限 / 数据范围 / 字段脱敏 / 自定义查询都在这里
        </span>
      </div>
      <a-textarea
        v-model:value="manifestText"
        :rows="18"
        spellcheck="false"
        style="font-family: ui-monospace, Consolas, monospace; font-size: 12px"
        placeholder='{"resources":{...},"queries":{...}}'
      />
      <div style="margin-top: 8px; font-size: 12px; color: rgba(26, 26, 26, 0.55); line-height: 20px">
        <div>HTML 文本占位符：{appId}、{appName}、{database}、{apiBase}、{pageSizeMax}、{userName}、{name}、{department}、{role}、{serverTime}</div>
        <div>SQL 模板参数：:page、:pageSize、:offset、:keyword、:userName、:name、:dept、:roles、:appId、:scope</div>
        <div>JS 上下文：ANYV.user、ANYV.permissions、ANYV.scope、ANYV.resources、ANYV.api</div>
      </div>
    </a-modal>

    <a-modal v-model:open="aiOpen" title="AI 一键生成（MCP 工具 app_page_builder 同源）" :width="1000" :footer="null">
      <div style="display: flex; gap: 8px; align-items: center; margin-bottom: 8px; flex-wrap: wrap">
        <a-button @click="copyAiPrompt">复制 AI 提示词</a-button>
        <a-button :loading="aiBuilding" @click="buildAiHtml">校验并改造</a-button>
        <a-button type="primary" @click="applyAiHtml">应用到页面代码</a-button>
        <span style="font-size: 12px; color: rgba(26, 26, 26, 0.45)">
          粘贴 AI 生成的标准数据 HTML（数据内嵌），改造后发布版自动剥离样例数据
        </span>
      </div>
      <a-textarea
        v-model:value="aiHtml"
        :rows="14"
        spellcheck="false"
        style="font-family: ui-monospace, Consolas, monospace; font-size: 12px"
        placeholder="粘贴 AI 生成的标准数据 HTML 单文件"
      />
      <div v-if="aiResult" style="margin-top: 8px; font-size: 12px; line-height: 20px">
        <div v-if="aiResult.errors?.length" style="color: #d4380d">错误：{{ aiResult.errors.join('；') }}</div>
        <div v-if="aiResult.warnings?.length" style="color: #d48806">提示：{{ aiResult.warnings.join('；') }}</div>
        <div v-if="aiResult.placeholderCoverage" style="color: rgba(26, 26, 26, 0.55)">
          占位符覆盖：{{ aiResult.placeholderCoverage }}；权限标记：{{ (aiResult.usedPermissions || []).join('、') || '无' }}
        </div>
      </div>
    </a-modal>
  </div>

  <PageShell v-else title="应用管理">
    <template #actions>
      <a-button @click="docOpen = true">
        <template #icon><FileTextOutlined /></template>
        技术文档
      </a-button>
      <a-button @click="refresh">
        <template #icon><ReloadOutlined /></template>
        刷新
      </a-button>
      <a-button :href="appApi.templateUrl" target="_blank" rel="noreferrer">
        <template #icon><DownloadOutlined /></template>
        下载模板
      </a-button>
    </template>

    <div class="lp-resource">
      <LeftCollapseToggle />
      <div class="lp-resourceLeft">
        <div class="lp-leftBtns">
          <a-button class="lp-btnFolder" @click="createFolderInline()">
            <template #icon><FolderFilled style="color: #fab007" /></template>
            新建文件夹
          </a-button>
          <a-button type="primary" class="lp-btnDataset lp-btnAdd" @click="openCreate">
            <template #icon><PlusOutlined /></template>
            新增应用
          </a-button>
        </div>
        <div class="lp-searchBox">
          <a-dropdown trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
            <span class="lp-searchLead">
              <SearchOutlined class="lp-searchIcon" />
              <DownOutlined class="lp-searchCaret" />
            </span>
            <template #overlay>
              <div class="lp-searchScopeMenu">
                <div
                  v-for="option in SEARCH_FIELD_OPTIONS"
                  :key="option.value"
                  :class="['lp-searchScopeItem', searchField === option.value ? 'is-active' : '']"
                  @click="setSearchField(option.value)"
                >
                  {{ option.label }}
                </div>
              </div>
            </template>
          </a-dropdown>
          <a-input
            :value="treeKeyword"
            placeholder="搜索全部"
            allow-clear
            @update:value="(value) => (treeKeyword = String(value))"
          />
          <a-dropdown v-model:open="filterOpen" trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
            <FilterOutlined :class="['lp-searchSuffix', sortMode !== 'default' || statusFilter !== 'all' ? 'is-active' : '']" />
            <template #overlay>
              <div class="lp-filterPanel">
                <div
                  v-for="option in SORT_OPTIONS"
                  :key="option.value"
                  :class="['lp-filterOption', sortMode === option.value ? 'is-active' : '']"
                  @click="((sortMode = option.value), (filterOpen = false))"
                >
                  <span class="lp-filterDot" />{{ option.label }}
                </div>
                <div class="lp-filterDivider" />
                <div
                  v-for="option in STATUS_OPTIONS"
                  :key="option.value"
                  :class="['lp-filterOption', statusFilter === option.value ? 'is-active' : '']"
                  @click="setStatusFilter(option.value)"
                >
                  <span class="lp-filterDot" />{{ option.label }}
                </div>
              </div>
            </template>
          </a-dropdown>
        </div>
        <div :class="['lp-tree', 'lp-treeBox', 'lp-treeHideSwitcher', searchMode ? 'is-searching' : '']">
          <div v-if="searchMode" class="lp-searchResults">
            <div
              v-for="item in searchResults"
              :key="item.key"
              class="lp-searchResult"
              @click="onSearchResultClick(item)"
            >
              <span class="lp-searchResultIcon">
                <AppstoreOutlined
                  v-if="item.type === 'app'"
                  style="color: #247fff; font-size: 14px"
                />
                <FolderFilled v-else style="color: #fab007; font-size: 15px" />
              </span>
              <span class="lp-searchResultText">
                <span class="lp-searchResultName" :title="item.title">
                  <span
                    v-for="(part, index) in highlightParts(String(item.title))"
                    :key="index"
                    :class="part.match ? 'lp-kw' : ''"
                    >{{ part.text }}</span
                  >
                </span>
                <span class="lp-searchResultPath" :title="item.subtitle">{{ item.subtitle }}</span>
              </span>
              <span class="lp-treeActions" @click.stop>
                <a-dropdown v-if="item.type === 'folder'" trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
                  <span class="lp-treeAction" title="新建"><PlusOutlined style="font-size: 11px" /></span>
                  <template #overlay>
                    <a-menu @click="(info) => onPlusMenu(info, item)">
                      <a-menu-item key="folder">新建文件夹</a-menu-item>
                      <a-menu-item key="app">新建应用</a-menu-item>
                    </a-menu>
                  </template>
                </a-dropdown>
                <a-dropdown trigger="click" placement="bottomRight" :overlay-style="{ zIndex: 2100 }">
                  <span class="lp-treeAction"><MoreOutlined style="font-size: 12px" /></span>
                  <template #overlay>
                    <a-menu
                      @click="
                        (info: any) =>
                          item.type === 'app'
                            ? onAppMenu(info, String(item.appId))
                            : onFolderMenu(info, String(item.key))
                      "
                    >
                      <a-menu-item key="rename">
                        <template #icon><EditOutlined style="font-size: 16px" /></template>
                        重命名
                      </a-menu-item>
                      <a-menu-item key="move">
                        <template #icon><FolderOpenOutlined style="font-size: 16px" /></template>
                        移动到
                      </a-menu-item>
                      <a-menu-item key="delete" danger>
                        <template #icon><DeleteOutlined style="font-size: 16px" /></template>
                        删除
                      </a-menu-item>
                    </a-menu>
                  </template>
                </a-dropdown>
              </span>
            </div>
            <div v-if="!searchResults.length" class="lp-searchEmpty">没有匹配的数据</div>
          </div>
          <a-tree
            v-else
            block-node
            :tree-data="treeData"
            :selected-keys="treeSelectedKeys"
            v-model:expanded-keys="expandedKeys"
            @select="onTreeSelect"
          >
            <template #title="node">
              <span :class="['lp-treeNode', node.type === 'app' ? 'lp-treeNodeLeaf' : '']">
                <span class="lp-treeIconSlot">
                  <HomeFilled v-if="node.type === 'root'" class="lp-homeIcon" :style="{ fontSize: '14px' }" />
                  <AppstoreOutlined
                    v-else-if="node.type === 'app'"
                    :style="{ color: '#247fff', fontSize: '14px' }"
                  />
                  <FolderFilled v-else :style="{ color: '#fab007', fontSize: '15px' }" />
                </span>
                <span class="lp-treeTextWrap">
                  <a-input
                    v-if="renamingPath === String(node.key)"
                    ref="renameInput"
                    v-model:value="renameText"
                    class="lp-renameInput"
                    size="small"
                    :bordered="false"
                    @click.stop
                    @keydown.stop
                    @press-enter="finishRename(String(node.key), true)"
                    @blur="finishRename(String(node.key), true)"
                    @keydown.esc="finishRename(String(node.key), false)"
                  />
                  <template v-else>
                    <span class="lp-treeNodeLabel" :title="String(node.title)">
                      <template v-if="searchMode">
                        <span
                          v-for="(part, index) in highlightParts(String(node.title))"
                          :key="index"
                          :class="part.match ? 'lp-kw' : ''"
                          >{{ part.text }}</span
                        >
                      </template>
                      <template v-else>{{ node.title }}</template>
                    </span>
                    <span v-if="searchMode && node.subtitle" class="lp-treeNodeSub" :title="String(node.subtitle)">
                      {{ node.subtitle }}
                    </span>
                  </template>
                </span>
                <template v-if="renamingPath !== String(node.key)">
                  <span class="lp-treeActions" @click.stop>
                    <a-dropdown v-if="node.type !== 'app'" trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
                      <span class="lp-treeAction" title="新建"><PlusOutlined style="font-size: 11px" /></span>
                      <template #overlay>
                        <a-menu @click="(info) => onPlusMenu(info, node)">
                          <a-menu-item key="folder">新建文件夹</a-menu-item>
                          <a-menu-item key="app">新建应用</a-menu-item>
                        </a-menu>
                      </template>
                    </a-dropdown>
                    <a-dropdown
                      v-if="node.type !== 'root'"
                      trigger="click"
                      placement="bottomRight"
                      :overlay-style="{ zIndex: 2100 }"
                    >
                      <span class="lp-treeAction"><MoreOutlined :style="{ fontSize: '12px' }" /></span>
                      <template #overlay>
                        <a-menu
                          @click="
                            (info: any) =>
                              node.type === 'app'
                                ? onAppMenu(info, String(node.appId))
                                : onFolderMenu(info, String(node.key))
                          "
                        >
                          <a-menu-item key="rename">
                            <template #icon><EditOutlined :style="{ fontSize: '16px' }" /></template>
                            重命名
                          </a-menu-item>
                          <a-menu-item key="move">
                            <template #icon><FolderOpenOutlined style="font-size: 16px" /></template>
                            移动到
                          </a-menu-item>
                          <a-menu-item key="delete" danger>
                            <template #icon><DeleteOutlined :style="{ fontSize: '16px' }" /></template>
                            删除
                          </a-menu-item>
                        </a-menu>
                      </template>
                    </a-dropdown>
                  </span>
                </template>
              </span>
            </template>
          </a-tree>
        </div>
      </div>

      <div class="lp-resourceRight">
        <template v-if="detailApp">
          <!-- spec153：应用预览铺满右窗口，只保留悬浮的返回/全屏，页面可上下滚动 -->
          <div
            v-if="previewMode"
            class="lp-previewPage"
            :class="{ 'is-fullscreen': previewFullscreen }"
          >
            <div class="lp-previewHotzone is-left">
              <span class="lp-previewHint"><LeftOutlined /></span>
              <a-button type="text" class="lp-previewFloatBtn" @click="exitAppPreview">
                <template #icon><ArrowLeftOutlined /></template>
                返回
              </a-button>
            </div>
            <div class="lp-previewHotzone is-right">
              <span class="lp-previewHint"><RightOutlined /></span>
              <a-button type="text" class="lp-previewFloatBtn" @click="togglePreviewFullscreen">
                <template #icon>
                  <FullscreenExitOutlined v-if="previewFullscreen" />
                  <FullscreenOutlined v-else />
                </template>
                {{ previewFullscreen ? '退出全屏' : '全屏' }}
              </a-button>
            </div>
            <iframe
              v-if="previewHtml"
              title="应用预览"
              :srcdoc="previewHtml"
              sandbox="allow-scripts allow-same-origin allow-forms"
              class="lp-appPreviewFrame"
            />
            <div v-else class="lp-appPreviewEmpty">
              <a-empty :description="previewing ? '正在渲染…' : '暂无页面内容'" />
            </div>
          </div>
          <template v-else>
          <div class="lp-crumb">
            <span class="lp-link" @click="closeDetail">全部应用</span>
            <template v-if="detailApp.folder">
              <span style="margin: 0 4px">/</span>
              <span style="color: var(--lp-text-secondary)">{{ detailApp.folder }}</span>
            </template>
            <span style="margin: 0 4px">/</span>
            <span>{{ detailApp.name }}</span>
          </div>
          <div class="lp-rightHeader">
            <div class="lp-resTitleRow">
              <span class="lp-resTitle">
                <AppstoreOutlined :style="{ color: '#247fff', fontSize: '16px' }" />
                {{ detailApp.name }}
              </span>
            </div>
            <div class="lp-rightHeaderRight">
              <a-button v-if="detailApp.status === 'published'" @click="unpublishFromDetail">取消发布</a-button>
              <a-button v-else type="primary" @click="publishFromDetail">发布</a-button>
              <a-button
                :type="detailApp.status === 'published' ? 'default' : 'primary'"
                :class="['lp-editBtn', detailApp.status === 'published' ? 'is-locked' : '']"
                @click="editFromDetail"
              >
                编辑
              </a-button>
              <a-button danger @click="removeFromDetail">删除</a-button>
            </div>
          </div>
          <div class="lp-detailBody">
            <div class="lp-detailGrid">
              <div class="lp-detailCell">
                <span class="lp-detailLabel">应用名称</span>
                <span class="lp-detailValue">{{ detailApp.name }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">应用编码</span>
                <span class="lp-detailValue">{{ appCodeOf(detailApp.id) }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">发布路由</span>
                <span class="lp-detailValue">{{ detailApp.id }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">绑定数据库</span>
                <span class="lp-detailValue">{{ connectionNameOf(detailApp) || '-' }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">所属目录</span>
                <span class="lp-detailValue">{{ detailApp.folder || '全部应用' }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">负责人</span>
                <span class="lp-detailValue">{{ detailApp.owner || '-' }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">状态</span>
                <span class="lp-detailValue">
                  <a-tag :color="STATUS_META[detailApp.status]?.color">
                    {{ STATUS_META[detailApp.status]?.text || detailApp.status }}
                  </a-tag>
                </span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">修改人</span>
                <span class="lp-detailValue">{{ detailApp.owner || '-' }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">创建时间</span>
                <span class="lp-detailValue">{{ detailApp.createdAt || '-' }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">更新时间</span>
                <span class="lp-detailValue">{{ detailApp.updatedAt || '-' }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">发布时间</span>
                <span class="lp-detailValue">{{ detailApp.publishedAt || '-' }}</span>
              </div>
              <div class="lp-detailCell">
                <span class="lp-detailLabel">ApiKey</span>
                <span class="lp-detailValue lp-noSelect">
                  <span v-if="detailPublished">{{ detailApp.apiKey || '-' }}</span>
                  <span v-else class="lp-publishUrlEmpty">未发布</span>
                </span>
              </div>
              <div class="lp-detailCell is-full">
                <span class="lp-detailLabel">对外地址</span>
                <span class="lp-detailValue">
                  <span v-if="detailPublishUrl" class="lp-publishUrlText">{{ detailPublishUrl }}</span>
                  <span v-else class="lp-publishUrlEmpty">未发布</span>
                </span>
              </div>
              <div class="lp-detailCell is-full">
                <span class="lp-detailLabel">描述</span>
                <span class="lp-detailValue">{{ detailApp.description || '-' }}</span>
              </div>
            </div>
            <!-- spec151：原「详情」弹窗内容改为同页展示 -->
            <div class="lp-publishPanel">
              <div class="lp-publishPanelField">
                <span class="lp-detailLabel">外部链接</span>
                <div class="lp-detailValue lp-publishPanelValue">
                  <div class="lp-publishPrefixInput">
                    <span v-if="detailPublished && detailPublishPrefix" class="lp-publishPrefixText" :title="detailPublishPrefix">
                      {{ detailPublishPrefix }}
                    </span>
                    <span v-else class="lp-publishUrlEmpty">未发布</span>
                    <CopyOutlined
                      v-if="detailPublished && detailPublishPrefix"
                      class="lp-copyIcon"
                      @click="copyParamText(detailPublishPrefix)"
                    />
                  </div>
                  <a class="lp-link lp-publishPanelLink" @click="enterAppPreview">内容预览</a>
                </div>
              </div>
              <a-table
                class="lp-table lp-publishParamTable"
                size="middle"
                bordered
                row-key="key"
                :pagination="false"
                :columns="publishParamColumns"
                :data-source="publishParamRows"
              />
            </div>
          </div>
          </template>
        </template>
        <template v-else>
        <div class="lp-crumb">
          <span class="lp-link" @click="selectFolder('all')">全部应用</span>
          <span v-for="(seg, index) in breadcrumb" :key="breadcrumb.slice(0, index + 1).join('/')">
            <span style="margin: 0 4px">/</span>
            <span class="lp-link" @click="selectFolder(breadcrumb.slice(0, index + 1).join('/'))">{{ seg }}</span>
          </span>
        </div>
        <div class="lp-rightHeader">
          <div class="lp-resTitleRow">
            <span class="lp-resTitle">
              <HomeFilled v-if="isRoot" class="lp-homeIcon" />
              <FolderFilled v-else class="lp-folderIcon" />
              {{ currentName }}
            </span>
          </div>
          <span class="lp-resMeta lp-resMetaBelow">
            <span>共 {{ meta.total }} 项</span>
            <span>文件夹 {{ meta.folders }} 个</span>
            <span>应用 {{ meta.apps }} 个</span>
          </span>
          <div v-if="!isRoot" class="lp-rightHeaderRight">
            <div class="lp-leftBtns lp-rightBtns">
              <a-button class="lp-btnFolder" @click="createFolderInline()">
                <template #icon><FolderFilled style="color: #fab007" /></template>
                新建文件夹
              </a-button>
              <a-button type="primary" class="lp-btnDataset lp-btnAdd" @click="openCreate">
                <template #icon><PlusOutlined /></template>
                新增应用
              </a-button>
            </div>
          </div>
        </div>

        <div style="display: flex; flex-direction: column; height: 100%; min-height: 0">
          <FilterBar>
            <span class="lp-filterLabel">应用名称:</span>
            <a-input
              :value="keyword"
              placeholder="请输入"
              allow-clear
              style="width: 150px"
              @update:value="onKeywordChange"
            />
            <span class="lp-filterLabel">状态:</span>
            <a-select
              :value="statusFilter"
              style="width: 150px"
              :options="STATUS_OPTIONS"
              @change="onStatusChange"
            />
            <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="onQuery">查询</a-button>
            <a-button type="text" style="padding-inline: 8px" @click="onReset">重置</a-button>
            <button type="button" class="lp-iconBtn" @click="refresh">⟳ 刷新</button>
            <div class="lp-spacer" />
            <DensitySeg v-model:value="density" />
          </FilterBar>
          <div class="lp-tableWrap" style="padding-top: 12px">
            <a-table
              class="lp-table"
              row-key="id"
              :size="tableSize"
              :loading="loading"
              :columns="columns"
              :data-source="sortedRows"
              :pagination="false"
              :custom-row="rowClick"
              :scroll="{ x: 1400, y: 'calc(100vh - 330px)' }"
            >
              <template #emptyText><EmptyBlock text="暂无应用，点击「新建应用」创建" /></template>
            </a-table>
          </div>
          <TableFooter
            v-model:page="page"
            v-model:page-size="pageSize"
            :total="total"
            :total-text="`共 ${total} 项数据`"
          />
        </div>
        </template>
      </div>
    </div>

    <a-modal
      class="lp-moveModal"
      :width="540"
      :title="
        moveApp
          ? `将应用【${moveApp.name}】移动到`
          : moveTarget
            ? `将文件夹【${leafName(moveTarget)}】移动到`
            : '移动到'
      "
      :open="Boolean(moveTarget || moveApp)"
      ok-text="确定"
      cancel-text="取消"
      @cancel="
        () => {
          moveTarget = null;
          moveApp = null;
        }
      "
      @ok="submitMove"
    >
      <a-input
        class="lp-moveSearch"
        placeholder="搜索"
        :value="moveKeyword"
        allow-clear
        style="margin-top: 4px; margin-bottom: 8px"
        @update:value="(value) => (moveKeyword = String(value))"
      >
        <template #prefix><SearchOutlined style="color: rgba(26, 26, 26, 0.45)" /></template>
      </a-input>
      <div class="lp-moveList">
        <div :class="['lp-moveItem', moveTo === '' ? 'is-active' : '']" @click="moveTo = ''">
          <HomeFilled class="lp-moveHome" />
          <span class="lp-moveName">全部应用</span>
        </div>
        <div
          v-for="path in moveFolderOptions"
          :key="path"
          :class="['lp-moveItem', moveTo === path ? 'is-active' : '']"
          @click="moveTo = path"
        >
          <FolderFilled :style="{ color: '#fab007', fontSize: '14px' }" />
          <span class="lp-moveName" :title="path">{{ leafName(path) }}</span>
        </div>
      </div>
    </a-modal>

    <TechDocDrawer :open="docOpen" doc-id="app-html" @close="docOpen = false" />
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { Modal, Table, Tag, Tooltip, message } from 'ant-design-vue';
import {
  AppstoreOutlined,
  ArrowLeftOutlined,
  CloudUploadOutlined,
  CopyOutlined,
  DeleteOutlined,
  DownloadOutlined,
  DownOutlined,
  EditOutlined,
  FileTextOutlined,
  FilterOutlined,
  FolderFilled,
  FolderOpenOutlined,
  FullscreenExitOutlined,
  FullscreenOutlined,
  HomeFilled,
  LeftOutlined,
  MoreOutlined,
  PlusOutlined,
  ReloadOutlined,
  RightOutlined,
  SearchOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import LeftCollapseToggle from '../../components/live/LeftCollapseToggle.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import TechDocDrawer from '../../components/TechDocDrawer.vue';
import { DEFAULT_HTML } from './appPublishDefaults';
import {
  appApi,
  appConfigApi,
  appFolderApi,
  roleApi,
  type AppItem,
  type FolderItem,
} from '../../api';

const STATUS_META: Record<string, { text: string; color: string }> = {
  draft: { text: '草稿', color: 'default' },
  published: { text: '已发布', color: 'success' },
  offline: { text: '已下线', color: 'warning' },
};

const STATUS_OPTIONS = [
  { label: '全部', value: 'all' },
  { label: '已发布', value: 'published' },
  { label: '草稿', value: 'draft' },
  { label: '已下线', value: 'offline' },
];

const SORT_OPTIONS = [
  { label: '默认排序', value: 'default' },
  { label: '按创建时间排序', value: 'created' },
  { label: '按编辑时间排序', value: 'updated' },
  { label: '按名称排序', value: 'name' },
];

const emptyApp = (): AppItem => ({
  id: '',
  name: '',
  code: '',
  description: '',
  routeName: '',
  connectionId: '',
  connectionName: '',
  databaseName: '',
  folder: '',
  htmlContent: DEFAULT_HTML,
  previewRows: 100,
  status: 'draft',
  owner: 'admin',
  createdAt: '',
  updatedAt: '',
});

interface FolderTreeNode {
  path: string;
  name: string;
  children: FolderTreeNode[];
}

/** 把 "a/b/c" 形式的目录展开成树 */
function buildFolderTree(paths: string[]): FolderTreeNode[] {
  const sorted = [...paths].sort((a, b) => a.split('/').length - b.split('/').length);
  const nodes = new Map<string, FolderTreeNode>();
  const roots: FolderTreeNode[] = [];
  sorted.forEach((path) => {
    const parts = path.split('/').filter(Boolean);
    parts.forEach((part, index) => {
      const current = parts.slice(0, index + 1).join('/');
      if (nodes.has(current)) return;
      const node: FolderTreeNode = { path: current, name: part, children: [] };
      nodes.set(current, node);
      const parentPath = parts.slice(0, index).join('/');
      const parent = parentPath ? nodes.get(parentPath) : undefined;
      if (parent) parent.children.push(node);
      else roots.push(node);
    });
  });
  return roots;
}

const parentPathOf = (path: string) => (path.includes('/') ? path.slice(0, path.lastIndexOf('/')) : '');
const leafName = (path: string) => path.split('/').pop() || path;
const byText = (a?: string, b?: string) => String(a ?? '').localeCompare(String(b ?? ''), 'zh-CN');
const highlightParts = (text: string) => {
  const key = treeKeyword.value.trim();
  if (!key) return [{ text, match: false }];
  const parts: { text: string; match: boolean }[] = [];
  const lower = text.toLowerCase();
  const lowerKey = key.toLowerCase();
  let cursor = 0;
  let found = lower.indexOf(lowerKey, cursor);
  while (found >= 0) {
    if (found > cursor) parts.push({ text: text.slice(cursor, found), match: false });
    parts.push({ text: text.slice(found, found + key.length), match: true });
    cursor = found + key.length;
    found = lower.indexOf(lowerKey, cursor);
  }
  if (cursor < text.length) parts.push({ text: text.slice(cursor), match: false });
  return parts.length ? parts : [{ text, match: false }];
};

const rows = ref<AppItem[]>([]);
const total = ref(0);
const allApps = ref<AppItem[]>([]);
const allTotal = ref(0);
const folderItems = ref<FolderItem[]>([]);
const loading = ref(false);
const keyword = ref('');
const treeKeyword = ref('');
const treeSearch = ref('');

const SEARCH_FIELD_OPTIONS = [
  { value: 'all', label: '全部' },
  { value: 'name', label: '按名称' },
  { value: 'desc', label: '按描述' },
] as const;

const searchField = ref<'all' | 'name' | 'desc'>('all');
const setSearchField = (field: 'all' | 'name' | 'desc') => {
  searchField.value = field;
};
const filterOpen = ref(false);
const sortMode = ref('default');
const statusFilter = ref('all');
const page = ref(1);
const pageSize = ref(20);
const density = ref('standard');
const docOpen = ref(false);
const reloadKey = ref(0);
const roles = ref<string[]>([]);
/** spec181：来源数据库=数据库连接（存连接ID，界面只显示连接名称，连接改名自动跟着变） */
const connections = ref<{ id: string; name: string; database: string }[]>([]);

const selectedFolder = ref('all');
const selectedAppKey = ref<string | null>(null);
const expandedKeys = ref<(string | number)[]>(['all']);
const renamingPath = ref<string | null>(null);
const renameText = ref('');
const renameDone = ref(false);
const renameInput = ref<any>(null);
const moveTarget = ref<string | null>(null);
const moveApp = ref<AppItem | null>(null);
const moveTo = ref('');
const moveKeyword = ref('');

const editing = ref<AppItem | null>(null);
const detailApp = ref<AppItem | null>(null);
/** spec153：预览铺满右侧窗口，仅保留悬浮返回/全屏 */
const previewMode = ref(false);
const previewFullscreen = ref(false);
const isNew = ref(false);
const saving = ref(false);
const previewHtml = ref('');
const previewing = ref(false);

/** spec168：应用编辑器「页面预览 / 页面代码」分界线与全屏预览 */
const editPreviewFullscreen = ref(false);
const editPreviewHeight = ref<number | null>(null);
const editPreviewPanelStyle = computed(() =>
  editPreviewHeight.value ? { height: `${editPreviewHeight.value}px` } : {},
);

const onEditSplitDown = (event: PointerEvent) => {
  const bar = event.currentTarget as HTMLElement | null;
  const container = bar?.parentElement;
  if (!bar || !container) return;
  event.preventDefault();
  // spec170：拖拽期间由分界线捕获指针，并屏蔽预览区（iframe）的鼠标事件，避免拖动被 iframe 吞掉
  try {
    bar.setPointerCapture(event.pointerId);
  } catch {
    /* 合成事件或浏览器不支持时忽略 */
  }
  document.body.classList.add('lp-panelResizing');
  document.body.style.cursor = 'row-resize';
  document.body.style.userSelect = 'none';
  const bounds = container.getBoundingClientRect();
  const move = (moveEvent: PointerEvent) => {
    const next = moveEvent.clientY - bounds.top;
    const max = Math.max(220, bounds.height - 260);
    editPreviewHeight.value = Math.min(Math.max(next, 160), max);
  };
  const up = (upEvent: PointerEvent) => {
    window.removeEventListener('pointermove', move);
    window.removeEventListener('pointerup', up);
    window.removeEventListener('pointercancel', up);
    try {
      bar.releasePointerCapture(upEvent.pointerId);
    } catch {
      /* 未捕获时忽略 */
    }
    document.body.classList.remove('lp-panelResizing');
    document.body.style.cursor = '';
    document.body.style.userSelect = '';
  };
  window.addEventListener('pointermove', move);
  window.addEventListener('pointerup', up);
  window.addEventListener('pointercancel', up);
};

const tableSize = computed(() =>
  density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle',
);
const searchMode = computed(() => treeKeyword.value.trim().length > 0);
/** 重命名时把选中态落到当前行，便于看清正在编辑哪一行 */
const treeSelectedKeys = computed(() =>
  renamingPath.value ? [renamingPath.value] : selectedAppKey.value ? [selectedAppKey.value] : [selectedFolder.value],
);
const sortedRows = computed(() => {
  const list = [...rows.value];
  if (sortMode.value === 'created') return list.sort((a, b) => byText(b.createdAt, a.createdAt));
  if (sortMode.value === 'updated') return list.sort((a, b) => byText(b.updatedAt, a.updatedAt));
  if (sortMode.value === 'name') return list.sort((a, b) => byText(a.name, b.name));
  return list;
});
/** spec181：只显示数据库连接名称；值用连接ID，连接改名后引用自动跟着变 */
const databaseOptions = computed(() => connections.value.map((item) => ({ label: item.name, value: item.id })));
/** 连接名称：优先用后端解析的 connectionName，其次按连接ID本地解析，最后退回库名（历史数据） */
const connectionNameOf = (record: any) => {
  if (record?.connectionName) return record.connectionName;
  if (record?.connectionId) {
    const conn = connections.value.find((item) => item.id === record.connectionId);
    if (conn) return conn.name;
  }
  return record?.databaseName || '';
};
/** 应用编码只显示应用ID：去掉后端生成的前缀 app（app1796275471146 → 1796275471146） */
const appCodeOf = (id?: string) => String(id || '').replace(/^app(?=\d)/i, '') || '-';
/** spec151：外部链接只到 /app-publish/app+应用ID；对外地址为完整 URL（含 ApiKey 占位） */
const publishPrefixOf = (app: AppItem) =>
  app.publishUrl?.split('?')[0] || `${window.location.origin}/app-publish/${app.id}`;
const publishUrlOf = (app: AppItem) =>
  app.status !== 'published'
    ? ''
    : app.publishUrl ||
      `${publishPrefixOf(app)}?UserName={UserName}&Name={Name}&Department={Department}&Role={Role}&ApiKey={ApiKey}`;
/** spec167：外部链接、ApiKey、对外地址统一跟随发布状态——未发布一律显示「未发布」且不给复制 */
const detailPublished = computed(() => detailApp.value?.status === 'published');
const detailPublishPrefix = computed(() =>
  detailApp.value && detailPublished.value ? publishPrefixOf(detailApp.value) : '',
);
const detailPublishUrl = computed(() => (detailApp.value ? publishUrlOf(detailApp.value) : ''));

/** spec147：发布详情弹窗——外部链接 + 接收参数表（写死，仅接收参数与 ApiKey 可复制） */
const publishParamRowsOf = (app: AppItem) => {
  const published = app.status === 'published';
  return [
    { key: 'UserName', mode: '动态值', value: '系统用户名', copyValue: false },
    { key: 'Name', mode: '动态值', value: '系统姓名', copyValue: false },
    { key: 'Department', mode: '动态值', value: '系统部门', copyValue: false },
    { key: 'Role', mode: '动态值', value: '系统角色', copyValue: false },
    {
      key: 'ApiKey',
      mode: '固定值',
      value: published ? app.apiKey || '-' : '未发布',
      copyValue: published && Boolean(app.apiKey),
    },
  ];
};
const publishParamRows = computed(() =>
  detailApp.value ? publishParamRowsOf(detailApp.value) : publishParamRowsOf({} as AppItem),
);

const publishParamColumns = [
  {
    title: '接收参数',
    dataIndex: 'key',
    width: 150,
    customRender: ({ text }: any) =>
      h('span', { style: 'display: inline-flex; align-items: center; gap: 8px' }, [
        h('span', String(text)),
        h(CopyOutlined, {
          style: 'color: #0070f3; cursor: pointer',
          onClick: () => copyParamText(String(text)),
        }),
      ]),
  },
  { title: '传参方式', dataIndex: 'mode', width: 110 },
  {
    title: '传递值',
    dataIndex: 'value',
    customRender: ({ text, record }: any) =>
      record.copyValue
        ? h('span', { style: 'display: inline-flex; align-items: center; gap: 8px' }, [
            h('span', String(text)),
            h(CopyOutlined, {
              style: 'color: #0070f3; cursor: pointer',
              onClick: () => copyParamText(String(text)),
            }),
          ])
        : h('span', String(text)),
  },
];

const refreshDetailPreview = () => {
  if (detailApp.value) refreshPreview(detailApp.value);
};

/** spec153：预览替代右侧窗口，不缩放、铺满，可上下滚动；全屏用固定浮层 */
const enterAppPreview = () => {
  if (!detailApp.value) return;
  previewMode.value = true;
  if (!previewHtml.value) refreshDetailPreview();
};

const exitAppPreview = () => {
  previewMode.value = false;
  previewFullscreen.value = false;
};

/** 全屏用固定定位浮层实现：浏览器内核/内嵌 webview 里 requestFullscreen 可能被拦截，浮层更稳 */
const togglePreviewFullscreen = () => {
  previewFullscreen.value = !previewFullscreen.value;
};

const onPreviewFullscreenKeydown = (event: KeyboardEvent) => {
  if (event.key === 'Escape' && previewFullscreen.value) {
    previewFullscreen.value = false;
  }
};

/** spec152：内容预览右键入口已移除，统一由「内容预览」进入内嵌预览 */

const copyParamText = async (text?: string) => {
  if (!text) return;
  try {
    await navigator.clipboard.writeText(text);
    message.success('已复制');
  } catch {
    message.info(text);
  }
};

const refresh = () => (reloadKey.value += 1);

const load = async () => {
  loading.value = true;
  try {
    const result = await appApi.list({
      page: page.value,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      status: statusFilter.value === 'all' ? undefined : statusFilter.value,
      folder: selectedFolder.value === 'all' ? undefined : selectedFolder.value,
    });
    rows.value = result.list;
    total.value = result.total;
  } catch (error) {
    message.error(`应用列表加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

/** 目录与全量应用（用于目录计数） */
const loadFolderData = async () => {
  try {
    const [folders, all] = await Promise.all([appFolderApi.list(), appApi.list({ page: 1, pageSize: 500 })]);
    folderItems.value = folders;
    allApps.value = all.list;
    allTotal.value = all.total;
  } catch (error) {
    message.error(`应用目录加载失败：${(error as Error).message}`);
  }
};

onMounted(() => {
  load();
  loadFolderData();
  document.addEventListener('keydown', onPreviewFullscreenKeydown);
  // spec181：来源数据库=数据库连接，只显示连接名称，引用记连接ID
  appApi
    .connections()
    .then((list) => (connections.value = list))
    .catch(() => (connections.value = []));
  roleApi
    .list()
    .then((list) => (roles.value = list.map((role) => role.name)))
    .catch(() => (roles.value = []));
});

let loadQueued = false;
/** 与 React 版一致：编辑态不查列表，退出编辑或筛选变化时刷新（同一 tick 只发一次请求） */
const scheduleLoad = () => {
  if (editing.value || loadQueued) return;
  loadQueued = true;
  nextTick(() => {
    loadQueued = false;
    if (!editing.value) load();
  });
};

watch([page, pageSize, statusFilter, selectedFolder, reloadKey], scheduleLoad);
watch(editing, scheduleLoad);
watch(reloadKey, loadFolderData);

let keywordTimer: number | undefined;
watch(keyword, (value) => {
  window.clearTimeout(keywordTimer);
  keywordTimer = window.setTimeout(() => {
    page.value = 1;
    scheduleLoad();
  }, 300);
});

let treeKeywordTimer: number | undefined;
watch(treeKeyword, (value) => {
  window.clearTimeout(treeKeywordTimer);
  treeKeywordTimer = window.setTimeout(() => {
    treeSearch.value = String(value).trim();
  }, 300);
});

const folderPaths = computed(() => {
  const paths = new Set<string>();
  const addPath = (path: string) => {
    const parts = path.split('/').filter(Boolean);
    parts.forEach((_, index) => paths.add(parts.slice(0, index + 1).join('/')));
  };
  folderItems.value.forEach((item) => addPath(item.path));
  return Array.from(paths);
});

const folderTree = computed(() => buildFolderTree(folderPaths.value));

/** 每个文件夹（含子文件夹）内的应用数量 */
const folderCounts = computed(() => {
  const map: Record<string, number> = {};
  allApps.value.forEach((app) => {
    const folder = (app.folder || '').replace(/^\/+|\/+$/g, '');
    if (!folder) return;
    const parts = folder.split('/').filter(Boolean);
    parts.forEach((_, index) => {
      const path = parts.slice(0, index + 1).join('/');
      map[path] = (map[path] || 0) + 1;
    });
  });
  return map;
});

const subFolderPaths = computed(() => {
  if (selectedFolder.value === 'all') return [];
  return folderPaths.value.filter((path) => parentPathOf(path) === selectedFolder.value);
});

const isRoot = computed(() => selectedFolder.value === 'all');
const currentName = computed(() => (isRoot.value ? '全部应用' : leafName(selectedFolder.value)));
const breadcrumb = computed(() => (isRoot.value ? [] : selectedFolder.value.split('/')));
const meta = computed(() =>
  isRoot.value
    ? { total: allTotal.value + folderPaths.value.length, folders: folderPaths.value.length, apps: allTotal.value }
    : { total: subFolderPaths.value.length + total.value, folders: subFolderPaths.value.length, apps: total.value },
);

const selectFolder = (path: string) => {
  selectedAppKey.value = null;
  selectedFolder.value = path;
  page.value = 1;
  editing.value = null;
  detailApp.value = null;
  isNew.value = false;
  previewHtml.value = '';
  if (path !== 'all') {
    const ancestors: string[] = ['all'];
    let cursor = path;
    while (cursor.includes('/')) {
      cursor = parentPathOf(cursor);
      ancestors.push(cursor);
    }
    expandedKeys.value = Array.from(new Set([...expandedKeys.value, ...ancestors, path]));
  } else {
    expandedKeys.value = ['all'];
  }
};

/** 与企业数据一致：再次点击已选中的文件夹时收缩。 */
const toggleFolder = (path: string) => {
  if (path === 'all') {
    selectFolder(path);
    return;
  }
  const wasSelected = selectedFolder.value === path;
  const isExpanded = expandedKeys.value.includes(path);
  selectFolder(path);
  if (wasSelected && isExpanded) {
    expandedKeys.value = expandedKeys.value.filter((key) => String(key) !== path);
  }
};

/** 点击即建：在当前选中目录下新建文件夹，随后内联重命名（对齐企业数据页） */
const createFolderInline = async (parentPath?: string) => {
  // 搜索态下先退出搜索，保证新建后的目录树与重命名输入框能立即渲染
  if (searchMode.value) {
    treeKeyword.value = '';
    treeSearch.value = '';
  }
  const parent = parentPath ?? (selectedFolder.value === 'all' ? '' : selectedFolder.value);
  const suffix = Math.random().toString(36).slice(2, 7).toUpperCase();
  const path = parent ? `${parent}/新建文件夹_${suffix}` : `新建文件夹_${suffix}`;
  try {
    await appFolderApi.add(path);
  } catch (error) {
    message.error(`新建文件夹失败：${(error as Error).message}`);
    return;
  }
  expandedKeys.value = Array.from(new Set([...expandedKeys.value, 'all', ...(parent ? [parent] : []), path]));
  selectFolder(path);
  await loadFolderData();
  await nextTick();
  startRename(path);
};

const beginRename = (key: string, text: string) => {
  renameDone.value = false;
  renameText.value = text;
  renamingPath.value = key;
  document.removeEventListener('mousedown', onRenameOutside, true);
  window.setTimeout(() => document.addEventListener('mousedown', onRenameOutside, true), 0);
  nextTick(() => focusRenameInput());
};

const startRename = (path: string) => beginRename(path, leafName(path));

/** 应用行重命名：先退出搜索并选中该行，再进入编辑态 */
const startAppRename = (app: AppItem) => {
  if (searchMode.value) {
    treeKeyword.value = '';
    treeSearch.value = '';
  }
  // 选中并展开所在目录，确保应用行可见后再进入编辑态
  selectFolder(app.folder || 'all');
  beginRename(`app:${app.id}`, app.name);
};

/** 点击重命名输入框以外的任何地方：立即退出编辑态（不依赖组件 blur） */
const onRenameOutside = (event: MouseEvent) => {
  const target = event.target as HTMLElement | null;
  if (target?.closest?.('input.lp-renameInput')) return;
  if (renamingPath.value) finishRename(renamingPath.value, true);
};

const unbindRenameOutside = () => document.removeEventListener('mousedown', onRenameOutside, true);

/** 树节点里的重命名输入框：等节点渲染出来后真正聚焦并全选默认名 */
const focusRenameInput = (attempt = 0) => {
  if (!renamingPath.value) return;
  const raw: any = renameInput.value;
  const inst = Array.isArray(raw) ? raw[0] : raw;
  const input: HTMLInputElement | null =
    inst instanceof HTMLInputElement
      ? inst
      : inst?.$el instanceof HTMLInputElement
        ? inst.$el
        : document.querySelector<HTMLInputElement>('input.lp-renameInput');
  if (input) {
    input.focus();
    input.select();
    return;
  }
  if (attempt < 15) window.setTimeout(() => focusRenameInput(attempt + 1), 60);
};

const finishRename = (path: string, commit: boolean) => {
  if (renameDone.value) return;
  renameDone.value = true;
  if (commit) commitRename(path, renameText.value);
  else renamingPath.value = null;
};

/** 点击别处或按 Esc：立即取消编辑态，不保留输入框 */
const cancelRename = () => {
  if (!renamingPath.value) return;
  renameDone.value = true;
  renamingPath.value = null;
  unbindRenameOutside();
};

const commitRename = async (path: string, rawName: string) => {
  const name = rawName.trim();
  renamingPath.value = null;
  unbindRenameOutside();
  // 应用行重命名
  if (path.startsWith('app:')) {
    const app = allApps.value.find((item) => item.id === path.slice(4));
    if (!app || !name || name === app.name) return;
    try {
      await appApi.update(app.id, { name });
    } catch (error) {
      message.error(`重命名失败：${(error as Error).message}`);
      return;
    }
    refresh();
    message.success('应用已重命名');
    return;
  }
  if (!name || name === leafName(path)) return;
  try {
    await appFolderApi.rename(path, name);
  } catch (error) {
    message.error(`重命名失败：${(error as Error).message}`);
    return;
  }
  const parentPath = parentPathOf(path);
  const newPath = parentPath ? `${parentPath}/${name}` : name;
  if (selectedFolder.value === path || selectedFolder.value.startsWith(`${path}/`)) {
    selectedFolder.value = `${newPath}${selectedFolder.value.slice(path.length)}`;
  }
  refresh();
  message.success('文件夹已重命名');
};

const submitMove = async () => {
  // 应用移动到目标文件夹
  if (moveApp.value) {
    const app = moveApp.value;
    if (moveTo.value === (app.folder || '')) {
      moveApp.value = null;
      message.info('该应用已在目标位置');
      return;
    }
    try {
      await appApi.update(app.id, { folder: moveTo.value });
    } catch (error) {
      message.error(`移动失败：${(error as Error).message}`);
      return;
    }
    moveApp.value = null;
    refresh();
    message.success('应用已移动');
    return;
  }
  if (!moveTarget.value) return;
  if (moveTo.value === parentPathOf(moveTarget.value)) {
    moveTarget.value = null;
    message.info('该文件夹已在目标位置');
    return;
  }
  try {
    await appFolderApi.move(moveTarget.value, moveTo.value);
  } catch (error) {
    message.error(`移动失败：${(error as Error).message}`);
    return;
  }
  moveTarget.value = null;
  refresh();
  message.success('文件夹已移动');
};

/** 「+」下拉：新建文件夹或新建应用 */
const onPlusMenu = (info: any, node: any) => {
  info?.domEvent?.stopPropagation?.();
  const key = String(node?.key ?? '');
  const parentPath = key === 'all' ? '' : key;
  if (info.key === 'folder') {
    createFolderInline(parentPath);
    return;
  }
  if (searchMode.value) {
    treeKeyword.value = '';
    treeSearch.value = '';
  }
  selectFolder(key || 'all');
  nextTick(() => openCreate());
};

const onFolderMenu = (info: any, path: string) => {
  info?.domEvent?.stopPropagation?.();
  if (info?.key === 'rename') {
    // 搜索态下先退出搜索、选中该行，再进入编辑态
    if (searchMode.value) {
      treeKeyword.value = '';
      treeSearch.value = '';
    }
    selectFolder(path);
    nextTick(() => startRename(path));
  } else if (info.key === 'move') {
    moveApp.value = null;
    moveTarget.value = path;
    moveTo.value = '';
    moveKeyword.value = '';
  } else if (info.key === 'delete') {
    removeFolder(path);
  }
};

/** 应用行三点菜单：重命名 / 移动到 / 删除 */
const onAppMenu = (info: any, appId: string) => {
  info?.domEvent?.stopPropagation?.();
  const app = allApps.value.find((item) => item.id === appId);
  if (!app) return;
  if (info.key === 'rename') {
    startAppRename(app);
  } else if (info.key === 'move') {
    moveTarget.value = null;
    moveApp.value = app;
    moveTo.value = app.folder || '';
    moveKeyword.value = '';
  } else if (info.key === 'delete') {
    Modal.confirm({
      title: '删除应用',
      content: `确定删除应用「${app.name}」吗？`,
      okText: '删除',
      okButtonProps: { danger: true },
      cancelText: '取消',
      onOk: async () => {
        const ok = await remove(app);
        if (ok && detailApp.value?.id === app.id) closeDetail();
      },
    });
  }
};

const removeFolder = (path: string) => {
  Modal.confirm({
    title: '删除文件夹',
    content: `确定删除文件夹「${leafName(path)}」及其中的子文件夹、应用吗？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await appFolderApi.remove(path);
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
        return;
      }
      if (selectedFolder.value === path || selectedFolder.value.startsWith(`${path}/`)) {
        selectFolder(parentPathOf(path) || 'all');
      }
      refresh();
      message.success('已删除');
    },
  });
};

const openCreate = () => {
  editing.value = { ...emptyApp(), folder: selectedFolder.value === 'all' ? '' : selectedFolder.value };
  isNew.value = true;
  previewHtml.value = '';
  editPreviewFullscreen.value = false;
  editPreviewHeight.value = null;
};

const openEditor = async (record: AppItem) => {
  try {
    const detail = await appApi.get(record.id);
    editing.value = detail;
    isNew.value = false;
    previewHtml.value = '';
    editPreviewFullscreen.value = false;
    editPreviewHeight.value = null;
    refreshPreview(detail);
  } catch (error) {
    message.error(`打开应用失败：${(error as Error).message}`);
  }
};

const closeEditor = () => {
  editing.value = null;
  isNew.value = false;
  previewHtml.value = '';
  editPreviewFullscreen.value = false;
  editPreviewHeight.value = null;
};

/** 打开应用详情（只读），列表与详情二选一，不加载编辑表单 */
const openDetail = async (record: AppItem) => {
  editing.value = null;
  isNew.value = false;
  previewHtml.value = '';
  previewMode.value = false;
  previewFullscreen.value = false;
  detailApp.value = record;
  selectedAppKey.value = `app:${record.id}`;
  expandToFolder(record.folder);
  try {
    detailApp.value = await appApi.get(record.id);
  } catch (error) {
    message.error(`加载应用详情失败：${(error as Error).message}`);
  }
  refreshPreview(detailApp.value || record);
};

/** spec168：整行点击 = 点击左栏对应行（详情 + 左栏选中/展开） */
const rowClick = (record: AppItem) => ({
  onClick: (event: MouseEvent) => {
    const target = event.target as HTMLElement | null;
    if (
      target?.closest(
        'a,button,input,label,.ant-checkbox-wrapper,.ant-dropdown,.ant-tag,.lp-link,.lp-link-danger,.lp-opDivider,.lp-tableName',
      )
    ) {
      return;
    }
    void openDetail(record);
  },
});

/** 左栏展开到应用所在目录，保证选中态可见 */
const expandToFolder = (folder?: string) => {
  const clean = (folder || '').replace(/^\/+|\/+$/g, '');
  const keys: string[] = ['all'];
  if (clean) {
    keys.push(clean);
    let cursor = clean;
    while (cursor.includes('/')) {
      cursor = parentPathOf(cursor);
      keys.push(cursor);
    }
  }
  expandedKeys.value = Array.from(new Set([...expandedKeys.value, ...keys]));
  // spec170：选中节点可能被折叠面板挡住，展开后滚动到可视区域
  nextTick(() => {
    document
      .querySelector('.lp-resourceLeft .ant-tree-treenode-selected')
      ?.scrollIntoView?.({ block: 'nearest' });
  });
};

const closeDetail = () => {
  detailApp.value = null;
  selectedAppKey.value = null;
  previewMode.value = false;
  previewFullscreen.value = false;
  previewHtml.value = '';
};

/** spec147：已发布应用不可编辑，点击只提示，不离开详情页 */
const editFromDetail = () => {
  const app = detailApp.value;
  if (!app) return;
  if (app.status === 'published') {
    message.warning('请取消发布后再进行编辑');
    return;
  }
  detailApp.value = null;
  openEditor(app);
};

const reloadDetail = async () => {
  if (!detailApp.value) return;
  try {
    detailApp.value = await appApi.get(detailApp.value.id);
  } catch {
    /* 刷新详情失败时保留当前数据 */
  }
};

const publishFromDetail = async () => {
  if (!detailApp.value) return;
  await publish(detailApp.value);
  await reloadDetail();
};

const unpublishFromDetail = async () => {
  if (!detailApp.value) return;
  await unpublish(detailApp.value);
  await reloadDetail();
};

const removeFromDetail = async () => {
  if (!detailApp.value) return;
  if (await remove(detailApp.value)) detailApp.value = null;
};

/** 编辑态选中的连接ID：历史应用只有库名时按库名匹配一次 */
const editingConnectionId = computed(() => {
  const app = editing.value;
  if (!app) return undefined;
  if (app.connectionId) return app.connectionId;
  const database = app.databaseName;
  return connections.value.find((item) => item.database === database)?.id;
});

const patch = (value: Partial<AppItem>) => {
  if (editing.value) editing.value = { ...editing.value, ...value };
};

const onDatabaseChange = (value: any) => {
  const id = value == null ? '' : String(value);
  const conn = connections.value.find((item) => item.id === id);
  // spec181：记住连接ID；库名同时带上，供预览/运行时读 pkl 使用
  patch({ connectionId: id, connectionName: conn?.name || '', databaseName: conn?.database || '' });
};

/* ------------------------------ 数据配置（manifest） ------------------------------ */
const manifestOpen = ref(false);
const manifestTable = ref<string | undefined>();
const manifestText = ref('');
const manifestSaving = ref(false);
const manifestTables = ref<{ id: string; name: string; description?: string; fields: { name: string; label: string; type: string }[] }[]>([]);
const manifestTableOptions = computed(() =>
  manifestTables.value.map((table) => ({ label: table.name, value: table.name })),
);

const openManifest = async () => {
  if (!editing.value?.id) return;
  manifestOpen.value = true;
  try {
    const data = await appConfigApi.get(editing.value.id);
    manifestTables.value = data.tables || [];
    manifestText.value = JSON.stringify(data.manifest || {}, null, 2);
    if (!manifestTable.value) manifestTable.value = manifestTables.value[0]?.name;
  } catch (error) {
    message.error(`读取配置失败：${(error as Error).message}`);
  }
};

/** 从自建表一键生成配置初稿：资源、字段、动作、范围、脱敏都带默认值。 */
const generateManifest = () => {
  const table = manifestTables.value.find((item) => item.name === manifestTable.value);
  if (!table) {
    message.warning('请先选择自建表');
    return;
  }
  const key = String(table.name).replace(/[^A-Za-z0-9_]/g, '_').toLowerCase() || 'resource';
  const fields = table.fields.map((field) => field.name);
  const systemFields = ['id', 'created_at', 'updated_at', 'created_by', 'version', 'deleted', 'dept'];
  const editFields = fields.filter((field) => !systemFields.includes(field));
  const manifest = {
    resources: {
      [key]: {
        label: table.description || table.name,
        table: table.name,
        storage: 'custom',
        primaryKey: 'id',
        softDelete: 'deleted',
        versionField: 'version',
        ownerField: 'created_by',
        deptField: 'dept',
        listFields: fields,
        editFields,
        searchFields: fields.slice(0, Math.min(3, fields.length)),
        sortFields: ['created_at', 'id'].filter((field) => fields.includes(field)),
        fields: table.fields.map((field) => ({ name: field.name, label: field.label || field.name, type: field.type || 'string' })),
        actions: {
          list: ['*'],
          detail: ['*'],
          create: ['管理员'],
          update: ['管理员'],
          delete: ['管理员'],
          export: ['管理员'],
        },
        scope: { '*': 'self' },
        fieldRules: {
          phone: { visible: ['*'], unmask: ['管理员'], writable: ['管理员'], mask: 'phone' },
        },
      },
    },
    queries: {},
  };
  manifestText.value = JSON.stringify(manifest, null, 2);
  message.success('已生成配置初稿，可按角色调整后保存');
};

const saveManifest = async () => {
  if (!editing.value?.id) return;
  let parsed: unknown;
  try {
    parsed = JSON.parse(manifestText.value);
  } catch {
    message.error('配置不是合法 JSON');
    return;
  }
  manifestSaving.value = true;
  try {
    await appConfigApi.save(editing.value.id, parsed);
    message.success('配置已保存');
    manifestOpen.value = false;
  } catch (error) {
    message.error(`保存配置失败：${(error as Error).message}`);
  } finally {
    manifestSaving.value = false;
  }
};

/* ------------------------------ AI 页面生成 ------------------------------ */
const aiOpen = ref(false);
const aiHtml = ref('');
const aiBuilding = ref(false);
const aiResult = ref<any>(null);

const openAi = () => {
  if (!editing.value?.id) return;
  aiOpen.value = true;
  aiResult.value = null;
  if (!aiHtml.value) aiHtml.value = editing.value.htmlContent || '';
};

const copyAiPrompt = async () => {
  if (!editing.value?.id) return;
  try {
    const context = await appConfigApi.context(editing.value.id);
    const prompt = [
      '你是数据中台应用页面生成器，只输出一个单文件 HTML，不要解释。',
      '在下面的标准数据 HTML 骨架基础上改造成当前业务页面，保留 #anyv-data 数据块和 ANYV.api 调用。',
      '必须遵守：不允许 SQL/表名/账号/ApiKey；按钮加 data-perm="create|update|delete|export"；',
      '文本占位符只允许 {appId}、{appName}、{database}、{apiBase}、{pageSizeMax}、{userName}、{name}、{department}、{role}、{serverTime}。',
      '下面是应用上下文（含骨架、资源、字段、样例数据、规则）：',
      JSON.stringify(context, null, 2),
    ].join('\n');
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(prompt);
    } else {
      const area = document.createElement('textarea');
      area.value = prompt;
      document.body.appendChild(area);
      area.select();
      document.execCommand('copy');
      area.remove();
    }
    message.success('提示词已复制，粘贴给 AI 即可');
  } catch (error) {
    message.error(`生成提示词失败：${(error as Error).message}`);
  }
};

const buildAiHtml = async () => {
  if (!editing.value?.id || !aiHtml.value.trim()) {
    message.warning('请先粘贴 AI 生成的 HTML');
    return;
  }
  aiBuilding.value = true;
  try {
    const result = await appConfigApi.build(editing.value.id, aiHtml.value);
    aiResult.value = result;
    if (result.html) aiHtml.value = result.html;
    if (result.errors?.length) message.error('存在阻断项，请先修复');
    else message.success('校验通过，已注入 SDK 与占位符');
  } catch (error) {
    message.error(`改造失败：${(error as Error).message}`);
  } finally {
    aiBuilding.value = false;
  }
};

const applyAiHtml = () => {
  if (!editing.value) return;
  if (aiResult.value?.errors?.length) {
    message.error('请先修复阻断项再应用');
    return;
  }
  const html = aiResult.value?.html || aiHtml.value;
  if (!html.trim()) {
    message.warning('没有可应用的 HTML');
    return;
  }
  patch({ htmlContent: html });
  aiOpen.value = false;
  message.success('已写入页面代码，记得保存并发布');
};

const saveEditing = async (silent = false): Promise<AppItem | null> => {
  if (!editing.value) return null;
  if (!editing.value.name.trim()) {
    message.warning('请输入应用名称');
    return null;
  }
  saving.value = true;
  try {
    let saved: AppItem;
    if (isNew.value) {
      saved = await appApi.create({
        name: editing.value.name,
        code: editing.value.code || editing.value.name,
        description: editing.value.description,
        connectionId: editing.value.connectionId,
        databaseName: editing.value.databaseName,
        folder: editing.value.folder || (selectedFolder.value === 'all' ? '' : selectedFolder.value),
        htmlContent: editing.value.htmlContent,
        previewRows: editing.value.previewRows,
      });
      isNew.value = false;
      message.success('应用已创建');
    } else {
      saved = await appApi.update(editing.value.id, {
        name: editing.value.name,
        description: editing.value.description,
        connectionId: editing.value.connectionId,
        databaseName: editing.value.databaseName,
        htmlContent: editing.value.htmlContent,
        previewRows: editing.value.previewRows,
      });
      if (!silent) message.success('已保存');
    }
    editing.value = saved;
    refresh();
    return saved;
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
    return null;
  } finally {
    saving.value = false;
  }
};

const refreshPreview = async (target?: AppItem) => {
  const app = target || editing.value;
  if (!app) return;
  previewing.value = true;
  try {
    previewHtml.value = await appApi.preview({
      appId: isNew.value ? undefined : app.id,
      name: app.name,
      databaseName: app.databaseName,
      htmlContent: app.htmlContent,
      previewRows: app.previewRows,
    });
  } catch (error) {
    message.error(`预览失败：${(error as Error).message}`);
  } finally {
    previewing.value = false;
  }
};

const publish = async (record: AppItem) => {
  let target = record;
  if (isNew.value) {
    const saved = await saveEditing(true);
    if (!saved) return;
    target = saved;
  }
  try {
    const result = await appApi.publish(target.id);
    if (editing.value && editing.value.id === result.id) editing.value = result;
    message.success('应用已发布');
    refresh();
    showApiKey(result);
  } catch (error) {
    message.error(`发布失败：${(error as Error).message}`);
  }
};

/** spec158/173：发布成功弹窗——绿勾 + 最新 ApiKey 提示 + 外部链接（整段显示）+ 接收参数表 */
const showApiKey = (app: AppItem) => {
  if (!app.apiKey) return;
  let modalRef: { destroy: () => void } | null = null;
  const prefix = publishPrefixOf(app);
  // spec173：按外部链接实际文字宽度撑开弹窗，保证不出现省略号
  const textWidth = (() => {
    try {
      const ctx = document.createElement('canvas').getContext('2d');
      if (!ctx) return 0;
      ctx.font = '14px "PingFang SC", "Microsoft YaHei", system-ui, sans-serif';
      return Math.ceil(ctx.measureText(prefix || '未发布').width);
    } catch {
      return 0;
    }
  })();
  const modalWidth = Math.min(Math.max(640, textWidth + 360), 1040);
  modalRef = Modal.success({
    title: '应用已发布请用最新ApiKey访问',
    width: modalWidth,
    content: () =>
      h('div', { class: 'lp-publishSuccess' }, [
        h('div', { class: 'lp-detailGrid lp-publishSuccessGrid' }, [
          h('div', { class: 'lp-detailCell is-full' }, [
            h('span', { class: 'lp-detailLabel' }, '外部链接'),
            h('div', { class: 'lp-detailValue lp-publishPanelValue' }, [
              h('div', { class: 'lp-publishPrefixInput' }, [
                h('span', { class: 'lp-publishPrefixText', title: prefix }, prefix || '未发布'),
                h(CopyOutlined, {
                  class: ['lp-copyIcon', { 'is-disabled': !prefix }],
                  onClick: () => copyParamText(prefix),
                }),
              ]),
              h(
                'a',
                {
                  class: 'lp-link lp-publishPanelLink',
                  onClick: () => {
                    modalRef?.destroy();
                    detailApp.value = app;
                    previewMode.value = true;
                    if (!previewHtml.value) refreshPreview(app);
                  },
                },
                '内容预览',
              ),
            ]),
          ]),
        ]),
        h('div', { class: 'lp-publishPanel' }, [
          h(Table, {
            class: 'lp-table lp-publishParamTable',
            size: 'middle',
            bordered: true,
            rowKey: 'key',
            pagination: false,
            columns: publishParamColumns,
            dataSource: publishParamRowsOf(app),
          }),
        ]),
      ]),
    okText: '我知道了',
  });
};

const unpublish = async (record: AppItem) => {
  try {
    const result = await appApi.unpublish(record.id);
    if (editing.value && editing.value.id === result.id) editing.value = result;
    message.success('应用已取消发布');
    refresh();
  } catch (error) {
    message.error(`取消发布失败：${(error as Error).message}`);
  }
};

const remove = async (record: AppItem) => {
  try {
    await appApi.remove(record.id);
    message.success('已删除');
    refresh();
    return true;
  } catch (error) {
    message.error((error as Error).message);
    return false;
  }
};

const copyText = async (text?: string) => {
  if (!text) return;
  try {
    await navigator.clipboard.writeText(text);
    message.success('发布地址已复制');
  } catch {
    message.info(text);
  }
};

const onKeywordChange = (value: any) => {
  keyword.value = String(value);
  page.value = 1;
};

const onStatusChange = (value: any) => {
  statusFilter.value = String(value);
  page.value = 1;
};

const setStatusFilter = (value: string) => {
  statusFilter.value = value;
  filterOpen.value = false;
  page.value = 1;
};

const onQuery = () => {
  page.value = 1;
  refresh();
};

const onReset = () => {
  keyword.value = '';
  statusFilter.value = 'all';
  page.value = 1;
  refresh();
};

const columns = [
  {
    title: '应用名称',
    dataIndex: 'name',
    width: 260,
    customRender: ({ record }: any) =>
      h('span', { class: 'lp-tableName', title: record.name, onClick: () => openDetail(record) }, record.name),
  },
  {
    title: '发布路由',
    dataIndex: 'routeName',
    width: 150,
    ellipsis: true,
    customRender: ({ record }: any) => record.id || record.routeName || '-',
  },
  {
    title: '绑定数据库',
    dataIndex: 'connectionName',
    width: 170,
    customRender: ({ record }: any) => {
      const name = connectionNameOf(record);
      return name || h('span', { style: 'color: rgba(26,26,26,.3)' }, '未选择');
    },
  },
  {
    title: '状态',
    dataIndex: 'status',
    width: 110,
    customRender: ({ text }: any) =>
      h(Tag, { color: STATUS_META[text]?.color }, () => STATUS_META[text]?.text || text),
  },
  {
    title: '发布地址',
    dataIndex: 'publishUrl',
    customRender: ({ text, record }: any) =>
      record.status === 'published' && text
        ? h('span', { style: 'display: inline-flex; align-items: center; gap: 6px; min-width: 0' }, [
            h(Tooltip, { title: text }, { default: () => h('span', {
              style:
                'overflow: hidden; text-overflow: ellipsis; white-space: nowrap; max-width: 340px; color: rgba(0,112,243,.9)',
            }, `/app-publish/${record.id}`) }),
            h(CopyOutlined, { style: 'color: #0070f3; cursor: pointer', onClick: () => copyText(text) }),
          ])
        : h('span', { style: 'color: rgba(26,26,26,.3)' }, '-'),
  },
  { title: '更新时间', dataIndex: 'updatedAt', width: 175 },
  {
    title: '操作',
    key: 'action',
    width: 200,
    fixed: 'right',
    customRender: ({ record }: any) =>
      h('span', [
        h(
          'span',
          {
            class: 'lp-link',
            onClick: () =>
              record.status === 'published'
                ? message.warning('请取消发布后再进行编辑')
                : openEditor(record),
          },
          '编辑',
        ),
        h('span', { class: 'lp-opDivider' }),
        record.status === 'published'
          ? h('span', { class: 'lp-link', onClick: () => unpublish(record) }, '取消发布')
          : h('span', { class: 'lp-link', onClick: () => publish(record) }, '发布'),
        h('span', { class: 'lp-opDivider' }),
        h('span', { class: 'lp-link-danger', onClick: () => remove(record) }, '删除'),
      ]),
  },
];

const buildTree = (kw: string) => {
  const matches = (name: string) => !kw || name.includes(kw);
  const appNodes = (folder: string) =>
    allApps.value
      .filter((app) => (app.folder || '').replace(/^\/+|\/+$/g, '') === folder && matches(app.name))
      .map((app) => ({
        key: `app:${app.id}`,
        title: app.name,
        isLeaf: true,
        type: 'app',
        appId: app.id,
        subtitle: app.folder ? `全部应用/${app.folder}` : '全部应用',
      }));
  const convert = (nodes: FolderTreeNode[]): any[] =>
    nodes
      .map((node) => ({ node, merged: [...convert(node.children), ...appNodes(node.path)] }))
      .filter(({ node, merged }) => matches(node.name) || merged.length > 0)
      .map(({ node, merged }) => ({
        key: node.path,
        title: node.name,
        type: 'folder',
        subtitle: ['全部应用', parentPathOf(node.path)].filter(Boolean).join('/'),
        children: merged.length ? merged : undefined,
      }));
  const children = [...convert(folderTree.value), ...appNodes('')];
  return [
    {
      key: 'all',
      title: '全部应用',
      type: 'root',
      subtitle: '全部应用',
      children: children.length ? children : undefined,
    },
  ];
};

const treeData = computed(() => buildTree(treeSearch.value));

/** spec137：搜索时使用扁平结果（名称 + 路径），按字段过滤 */
const searchResults = computed<any[]>(() => {
  const kw = treeKeyword.value.trim();
  if (!kw) return [];
  const field = searchField.value;
  const hit = (title: string, subtitle: string) => {
    if (field === 'name') return title.includes(kw);
    if (field === 'desc') return subtitle.includes(kw);
    return title.includes(kw) || subtitle.includes(kw);
  };
  const out: any[] = [];
  const walk = (nodes: any[]) => {
    nodes.forEach((node) => {
      if (node.type !== 'root' && hit(String(node.title ?? ''), String(node.subtitle ?? ''))) {
        out.push(node);
      }
      if (Array.isArray(node.children)) walk(node.children);
    });
  };
  walk(buildTree(''));
  return out;
});

/** 目录树刷新会重建节点，重命名期间把焦点补回输入框 */
watch(treeData, () => {
  if (!renamingPath.value) return;
  nextTick(() => {
    const input = document.querySelector<HTMLInputElement>('input.lp-renameInput');
    if (input && document.activeElement !== input) {
      input.focus();
      input.select();
    }
  });
});

onUnmounted(() => {
  unbindRenameOutside();
  document.removeEventListener('keydown', onPreviewFullscreenKeydown);
});

const onTreeSelect = (_keys: (string | number)[], info: any) => {
  const node = info?.node?.dataRef ?? info?.node ?? {};
  if (node.type === 'app' && node.appId) {
    selectedAppKey.value = String(node.key ?? `app:${node.appId}`);
    const app = allApps.value.find((item) => item.id === node.appId);
    if (app) openDetail(app);
    return;
  }
  const key = String(node.key ?? '');
  if (key) toggleFolder(key);
};

/** 点击扁平搜索结果 —— 应用打开详情，文件夹清空搜索后进入 */
const onSearchResultClick = (item: any) => {
  if (item.type === 'app') {
    selectedAppKey.value = String(item.key ?? `app:${item.appId}`);
    const app = allApps.value.find((row) => row.id === item.appId);
    if (app) openDetail(app);
    return;
  }
  const path = String(item.key ?? '');
  if (!path) return;
  treeKeyword.value = '';
  nextTick(() => selectFolder(path));
};

const moveFolderOptions = computed(() => {
  const keywordValue = moveKeyword.value.trim().toLowerCase();
  return folderPaths.value
    .filter(
      (path) =>
        (!moveTarget.value || (path !== moveTarget.value && !path.startsWith(`${moveTarget.value}/`))) &&
        (!keywordValue || leafName(path).toLowerCase().includes(keywordValue)),
    )
    .sort((a, b) => a.localeCompare(b));
});
</script>

<style scoped>
/* spec168：应用编辑器（复用 SQL 数据表编辑页模板） */
.lp-previewBody.lp-appPreviewBody {
  padding: 0;
}

.lp-appEditFrame {
  width: 100%;
  height: 100%;
  border: 0;
  background: #fff;
}

.lp-editFullscreen {
  position: fixed;
  inset: 0;
  z-index: 3000;
  display: flex;
  flex-direction: column;
  background: #fff;
}

.lp-editFullscreenBar {
  height: 44px;
  flex-shrink: 0;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 16px;
  border-bottom: 1px solid #f0f0f0;
  font-size: 13px;
  font-weight: 600;
  color: rgba(26, 26, 26, 0.88);
  background: #fff;
}

.lp-editFullscreenFrame {
  flex: 1;
  min-height: 0;
  width: 100%;
  border: 0;
  background: #fff;
}

.lp-sqlHint {
  font-size: 12px;
  color: rgba(26, 26, 26, 0.45);
  margin-right: 4px;
}

/* spec147：详情面板按钮联动——已发布时编辑置灰但可点击提示 */
.lp-editBtn.is-locked,
.lp-editBtn.is-locked:hover,
.lp-editBtn.is-locked:focus {
  background: #f5f5f5;
  border-color: #e5e6eb;
  color: rgba(26, 26, 26, 0.25);
  cursor: not-allowed;
}

.lp-detailBody {
  flex-shrink: 1;
  min-height: 120px;
  padding: 12px 24px 0;
  overflow-y: auto;
}

/* spec147：自适应网格，窄面板单列、宽面板多列，避免长值把表格撑出横向滚动 */
.lp-detailGrid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(300px, 1fr));
  border: 1px solid #f0f0f0;
  border-radius: 8px;
  overflow: hidden;
  background: #fff;
}

.lp-detailCell {
  display: flex;
  min-width: 0;
  border-right: 1px solid #f0f0f0;
  border-bottom: 1px solid #f0f0f0;
}

.lp-detailCell.is-full {
  grid-column: 1 / -1;
}

.lp-detailLabel {
  flex: none;
  width: 92px;
  padding: 9px 12px;
  background: #fafafa;
  color: rgba(26, 26, 26, 0.6);
  font-size: 13px;
  white-space: nowrap;
}

.lp-detailValue {
  flex: 1;
  min-width: 0;
  padding: 9px 12px;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.88);
  word-break: break-all;
}

/* spec152：ApiKey 只做展示，不可选中、不可复制 */
.lp-noSelect {
  pointer-events: none;
  user-select: none;
  -webkit-user-select: none;
}

.lp-publishUrlText {
  color: rgba(26, 26, 26, 0.88);
  word-break: break-all;
}

.lp-publishUrlEmpty {
  color: rgba(26, 26, 26, 0.3);
  font-size: 13px;
}

/* spec153：外部链接沿用只读框外观；复制图标紧跟在值后面，而不是框的最右边 */
.lp-publishPrefixInput {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  padding: 0 11px;
  border: 1px solid #d9d9d9;
  border-radius: 6px;
  background: #fff;
  font-size: 14px;
  color: rgba(26, 26, 26, 0.88);
  cursor: default;
  user-select: none;
  -webkit-user-select: none;
}

.lp-publishPrefixText {
  flex: 0 1 auto;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

/* 复制图标与接收参数列一致 */
.lp-copyIcon {
  flex: none;
  color: #0070f3;
  cursor: pointer;
}

.lp-copyIcon.is-disabled {
  color: rgba(26, 26, 26, 0.25);
  cursor: not-allowed;
}

/* spec153：预览铺满右窗口、不缩放，页面自身可上下滚动，只留悬浮返回/全屏 */
.lp-previewPage {
  position: relative;
  flex: 1;
  min-height: 0;
  display: flex;
  overflow: hidden;
  background: #fff;
}

/* 左上/右上热区：鼠标靠近才从两侧滑出按钮，平时只留角落的蓝色小提示 */
.lp-previewHotzone {
  position: absolute;
  top: 0;
  z-index: 2;
  display: flex;
  align-items: flex-start;
  width: 148px;
  height: 72px;
  padding-top: 10px;
  overflow: hidden;
}

.lp-previewHotzone.is-left {
  left: 0;
  justify-content: flex-start;
  padding-left: 10px;
}

.lp-previewHotzone.is-right {
  right: 0;
  justify-content: flex-end;
  padding-right: 10px;
}

/* 左右边缘的蓝色小卡片：贴着边、带方向箭头，提示这里有可滑出的按钮 */
.lp-previewHint {
  position: absolute;
  top: 10px;
  z-index: 3;
  display: flex;
  align-items: center;
  justify-content: center;
  width: 18px;
  height: 30px;
  border: 1px solid #0070f3;
  background: #0070f3;
  box-shadow: 0 2px 8px rgba(0, 112, 243, 0.35);
  color: #fff;
  font-size: 12px;
  opacity: 0.8;
  transition: opacity 0.25s ease;
}

.lp-previewHotzone.is-left .lp-previewHint {
  left: 0;
  border-radius: 0 6px 6px 0;
}

.lp-previewHotzone.is-right .lp-previewHint {
  right: 0;
  border-radius: 6px 0 0 6px;
}

.lp-previewHotzone:hover .lp-previewHint {
  opacity: 0;
  pointer-events: none;
}

/* 蓝色按钮从左边/右边滑出，离开时反向滑回，避免突然出现/消失 */
.lp-previewPage .lp-previewFloatBtn {
  height: 30px;
  padding: 0 10px;
  border: 1px solid #0070f3;
  border-radius: 6px;
  background: #0070f3;
  box-shadow: 0 2px 8px rgba(0, 112, 243, 0.35);
  color: #fff;
  opacity: 0;
  pointer-events: none;
  transition: opacity 0.25s ease, transform 0.3s ease;
}

.lp-previewPage .lp-previewHotzone .lp-previewFloatBtn:hover {
  background: #0060d3;
  border-color: #0060d3;
  color: #fff;
}

.lp-previewHotzone.is-left .lp-previewFloatBtn {
  transform: translateX(-120%);
}

.lp-previewHotzone.is-right .lp-previewFloatBtn {
  transform: translateX(120%);
}

.lp-previewHotzone:hover .lp-previewFloatBtn,
.lp-previewHotzone:focus-within .lp-previewFloatBtn {
  opacity: 1;
  transform: translateX(0);
  pointer-events: auto;
}

/* 全屏浮层：不走浏览器 Fullscreen API，避免被内嵌 webview 拦截 */
.lp-previewPage.is-fullscreen {
  position: fixed;
  inset: 0;
  z-index: 2200;
}

.lp-appPreviewFrame {
  flex: 1;
  width: 100%;
  height: 100%;
  border: 0;
  background: #fff;
}

.lp-appPreviewEmpty {
  flex: 1;
  display: flex;
  align-items: center;
  justify-content: center;
}

/* spec151：对外地址下方同页展示的外部链接 + 接收参数表 */
.lp-publishPanel {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin-top: 12px;
  padding-top: 12px;
  border-top: 1px dashed #e5e6eb;
}

.lp-publishPanelField {
  display: flex;
  align-items: flex-start;
  min-width: 0;
  border: 1px solid #f0f0f0;
  border-radius: 8px;
  overflow: hidden;
  background: #fff;
}

.lp-publishPanelValue {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px;
}

/* spec152：复制图标紧跟链接值，内容预览单独靠右 */
.lp-publishPanelLink {
  flex-shrink: 0;
  margin-left: 8px;
}

/* spec172：弹窗内的详情样式在下方非 scoped 样式块中定义（Modal 内容挂到 body） */

.lp-publishSuccessUrl {
  flex: 1 1 auto;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.88);
}
</style>

<style>
/* spec172：发布成功弹窗由 Modal 挂载到 body，scoped 样式不生效，这里复刻详情页两行样式 */
.lp-publishSuccess .lp-detailGrid {
  display: grid;
  grid-template-columns: 1fr;
  margin-bottom: 12px;
  border: 1px solid #f0f0f0;
  border-radius: 8px;
  overflow: hidden;
  background: #fff;
}

.lp-publishSuccess .lp-detailCell {
  display: flex;
  min-width: 0;
  border-bottom: 1px solid #f0f0f0;
}

.lp-publishSuccess .lp-detailCell:last-child {
  border-bottom: none;
}

.lp-publishSuccess .lp-detailLabel {
  flex: none;
  width: 92px;
  padding: 9px 12px;
  background: #fafafa;
  color: rgba(26, 26, 26, 0.6);
  font-size: 13px;
  white-space: nowrap;
}

.lp-publishSuccess .lp-detailValue {
  flex: 1;
  min-width: 0;
  padding: 9px 12px;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.88);
}

.lp-publishSuccess .lp-publishPanel {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.lp-publishSuccess .lp-publishPanelValue {
  display: flex;
  align-items: center;
  gap: 6px;
  padding: 8px 12px;
}

.lp-publishSuccess .lp-publishPrefixInput {
  flex: 1 1 auto;
  min-width: 0;
  display: flex;
  align-items: center;
  gap: 8px;
  height: 32px;
  padding: 0 11px;
  border: 1px solid #d9d9d9;
  border-radius: 6px;
  background: #fff;
  font-size: 14px;
  color: rgba(26, 26, 26, 0.88);
  cursor: default;
  user-select: none;
  -webkit-user-select: none;
}

.lp-publishSuccess .lp-publishPrefixText {
  flex: 0 1 auto;
  min-width: 0;
  overflow: hidden;
  white-space: nowrap;
  text-overflow: ellipsis;
}

.lp-publishSuccess .lp-copyIcon {
  flex: none;
  color: #0070f3;
  cursor: pointer;
}

.lp-publishSuccess .lp-publishPanelLink {
  flex-shrink: 0;
  margin-left: 8px;
  color: #0070f3;
  cursor: pointer;
}
</style>
