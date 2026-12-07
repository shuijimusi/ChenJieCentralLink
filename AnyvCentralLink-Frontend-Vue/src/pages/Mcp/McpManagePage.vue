<template>
  <!-- spec168：MCP 工具编辑页套用 SQL 数据表编辑页模板，占满除最左导航外的整块内容区 -->
  <div v-if="editing" class="lp-editor">
    <header class="lp-editorHeader">
      <div class="lp-editorTitleWrap">
        <span class="lp-editorTitle">{{ isNew ? '新建 MCP 工具' : editing.name }}</span>
        <span class="lp-editorTag">{{ editing.systemTool ? '系统工具' : '自定义工具' }}</span>
      </div>
      <div class="lp-editorActions">
        <a-button @click="closeEditor">返回</a-button>
        <template v-if="!editing.systemTool">
          <a-button :loading="saving" @click="saveEditing()">保存</a-button>
          <template v-if="!isNew">
            <a-button v-if="editing.status === 'published'" @click="unpublish(editing)">下线</a-button>
            <a-button v-else type="primary" @click="publish(editing)">发布</a-button>
          </template>
        </template>
        <span v-else class="lp-editorTag">只读</span>
      </div>
    </header>

    <div class="lp-editorBody">
      <aside class="lp-editorLeft lp-sqlForm">
        <label class="lp-formLabel">工具名称</label>
        <a-input
          :value="editing.name"
          :disabled="Boolean(editing.systemTool)"
          @update:value="(value) => setField('name', String(value))"
        />

        <label class="lp-formLabel">工具标识</label>
        <a-input
          :value="editing.toolName"
          :disabled="Boolean(editing.systemTool)"
          @update:value="(value) => setField('toolName', String(value))"
        />

        <label class="lp-formLabel">工具描述</label>
        <a-textarea
          :rows="3"
          :value="editing.description"
          :disabled="Boolean(editing.systemTool)"
          @update:value="(value) => setField('description', String(value))"
        />

        <label class="lp-formLabel">入参定义（JSON Schema）</label>
        <a-textarea
          :rows="6"
          :value="editing.inputSchema"
          :disabled="Boolean(editing.systemTool)"
          spellcheck="false"
          style="font-family: Consolas, monospace; font-size: 13px"
          @update:value="(value) => setField('inputSchema', String(value))"
        />

        <label class="lp-formLabel">出参说明</label>
        <a-textarea
          :rows="2"
          :value="editing.outputDesc"
          :disabled="Boolean(editing.systemTool)"
          @update:value="(value) => setField('outputDesc', String(value))"
        />

        <label class="lp-formLabel">测试入参（JSON）</label>
        <a-textarea v-model:value="testParams" :rows="3" spellcheck="false" style="font-family: Consolas, monospace; font-size: 12px" />

        <label class="lp-formLabel">单元格字符上限</label>
        <a-input-number
          style="width: 100%"
          :min="10"
          :disabled="Boolean(editing.systemTool)"
          :value="editing.cellMaxChars"
          @change="(value: any) => setField('cellMaxChars', value || 100)"
        />

        <label class="lp-formLabel">超时（秒）</label>
        <a-input-number
          style="width: 100%"
          :min="1"
          :disabled="Boolean(editing.systemTool)"
          :value="editing.timeoutSeconds"
          @change="(value: any) => setField('timeoutSeconds', value || 60)"
        />

        <label class="lp-formLabel">会话时长（分钟）</label>
        <a-input-number
          style="width: 100%"
          :min="1"
          :disabled="Boolean(editing.systemTool)"
          :value="editing.sessionTtlMinutes"
          @change="(value: any) => setField('sessionTtlMinutes', value || 60)"
        />

        <label class="lp-formLabel">调用地址</label>
        <div class="lp-mcpEndpoint">{{ endpointOf(editing.toolName || '{toolName}') }}</div>
        <a-button size="small" style="margin-top: 8px" @click="copy(endpointOf(editing.toolName || '{toolName}'))">
          <template #icon><CopyOutlined /></template>
          复制地址
        </a-button>
      </aside>

      <section class="lp-editorMain lp-sqlMain">
        <div class="lp-previewPanel" :style="editPreviewPanelStyle">
          <div class="lp-previewHeader">
            <span>运行结果</span>
            <a-tooltip title="全屏查看结果">
              <span class="lp-sqlIconBtn" @click="mcpFullscreen = true">
                <FullscreenOutlined :style="{ fontSize: '14px' }" />
              </span>
            </a-tooltip>
          </div>
          <div class="lp-previewBody">
            <pre v-if="testResult" class="lp-mcpResult">{{ testResult }}</pre>
            <a-empty v-else :description="isNew ? '保存工具后可运行测试' : '点击「运行测试」查看工具返回结果'" />
          </div>
        </div>

        <div class="lp-splitBar" title="拖动调整运行结果与 Python 脚本的高度" @pointerdown="onEditSplitDown">
          <span class="lp-splitBarGrip" />
        </div>

        <div class="lp-sqlPanel">
          <div class="lp-sqlHeader">
            <span>Python 脚本</span>
            <div class="lp-sqlButtons">
              <a-button type="primary" :loading="testing" :disabled="isNew || Boolean(editing.systemTool)" @click="runInlineTest">
                运行测试
              </a-button>
            </div>
          </div>
          <div class="lp-sqlEditor">
            <div class="lp-sqlLineNo">1</div>
            <textarea
              v-if="!editing.systemTool"
              class="lp-sqlTextarea"
              spellcheck="false"
              :value="editing.scriptContent || ''"
              @input="(event: any) => setField('scriptContent', event.target.value)"
            />
            <div v-else class="lp-mcpSystemTip">系统工具脚本由平台内置，不支持编辑。</div>
          </div>
        </div>
      </section>
    </div>

    <div v-if="mcpFullscreen" class="lp-editFullscreen">
      <div class="lp-editFullscreenBar">
        <span>运行结果</span>
        <a-button size="small" @click="mcpFullscreen = false">退出全屏</a-button>
      </div>
      <pre class="lp-mcpFullscreenResult">{{ testResult || '暂无结果' }}</pre>
    </div>
  </div>

  <PageShell v-else :title="pageTitle">
    <template #actions>
      <a-button v-if="view === 'tools'" @click="openApiKey">
        <template #icon><CopyOutlined /></template>
        MCP ApiKey
      </a-button>
      <a-button @click="docOpen = true">
        <template #icon><FileTextOutlined /></template>
        技术文档
      </a-button>
      <a-button @click="refreshCurrent">
        <template #icon><ReloadOutlined /></template>
        刷新
      </a-button>
    </template>

    <template v-if="view === 'tools'">
      <div class="lp-resource">
        <LeftCollapseToggle />
        <div class="lp-resourceLeft">
          <div class="lp-leftBtns">
            <a-button class="lp-btnFolder" @click="createFolderInline()">
              <template #icon><FolderFilled style="color: #fab007" /></template>
              新建文件夹
            </a-button>
            <a-button type="primary" class="lp-btnDataset lp-btnAdd" @click="openCreate">
              <PlusOutlined />
              <span>新增工具</span>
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
                    :class="['lp-searchScopeItem', toolsSearchField === option.value ? 'is-active' : '']"
                    @click="toolsSearchField = option.value"
                  >
                    {{ option.label }}
                  </div>
                </div>
              </template>
            </a-dropdown>
            <a-input
              :value="keyword"
              placeholder="搜索全部"
              allow-clear
              @update:value="onToolSearch"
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
          <div :class="['lp-tree', 'lp-treeBox', 'lp-treeHideSwitcher', toolsSearchMode ? 'is-searching' : '']">
            <div v-if="toolsSearchMode" class="lp-searchResults">
              <div
                v-for="item in toolsSearchResults"
                :key="item.key"
                class="lp-searchResult"
                @click="onToolSearchResultClick(item)"
              >
                <span class="lp-searchResultIcon">
                  <ApiOutlined v-if="item.type === 'tool'" style="font-size: 14px; color: #3b82f6" />
                  <FolderFilled v-else style="color: #fab007; font-size: 15px" />
                </span>
                <span class="lp-searchResultText">
                  <span class="lp-searchResultName" :title="item.title">
                    <span
                      v-for="(part, index) in highlightParts(String(item.title), keyword)"
                      :key="index"
                      :class="part.match ? 'lp-kw' : ''"
                      >{{ part.text }}</span
                    >
                  </span>
                  <span class="lp-searchResultPath" :title="item.subtitle">{{ item.subtitle }}</span>
                </span>
                <span class="lp-treeActions" @click.stop>
                  <a-dropdown
                    v-if="item.type === 'folder'"
                    trigger="click"
                    placement="bottomLeft"
                    :overlay-style="{ zIndex: 2100 }"
                  >
                    <span class="lp-treeAction" title="新建"><PlusOutlined style="font-size: 11px" /></span>
                    <template #overlay>
                      <a-menu @click="(info) => onPlusMenu(info, item)">
                        <a-menu-item key="folder">新建文件夹</a-menu-item>
                        <a-menu-item key="tool">新建工具</a-menu-item>
                      </a-menu>
                    </template>
                  </a-dropdown>
                  <a-dropdown trigger="click" placement="bottomRight" :overlay-style="{ zIndex: 2100 }">
                    <span class="lp-treeAction"><MoreOutlined style="font-size: 12px" /></span>
                    <template #overlay>
                      <a-menu
                        @click="
                          (info: any) =>
                            item.type === 'tool'
                              ? onToolMenu(info, String(item.toolId))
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
              <div v-if="!toolsSearchResults.length" class="lp-searchEmpty">没有匹配的数据</div>
            </div>
            <a-tree
              v-else
              block-node
              :tree-data="toolsTreeData"
              :selected-keys="toolsSelectedKeys"
              v-model:expanded-keys="expandedKeys"
              @select="onToolTreeSelect"
            >
              <template #title="node">
                <span :class="['lp-treeNode', node.type === 'tool' ? 'lp-treeNodeLeaf' : '']">
                  <span class="lp-treeIconSlot">
                    <HomeFilled v-if="node.type === 'root'" class="lp-homeIcon" :style="{ fontSize: '14px' }" />
                    <ApiOutlined
                      v-else-if="node.type === 'tool'"
                      :style="{ fontSize: '14px', color: '#3b82f6' }"
                    />
                    <FolderFilled v-else :style="{ color: '#fab007', fontSize: '16px' }" />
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
                        <template v-if="toolsSearchMode">
                          <span
                            v-for="(part, index) in highlightParts(String(node.title), keyword)"
                            :key="index"
                            :class="part.match ? 'lp-kw' : ''"
                            >{{ part.text }}</span
                          >
                        </template>
                        <template v-else>{{ node.title }}</template>
                      </span>
                      <span v-if="toolsSearchMode && node.subtitle" class="lp-treeNodeSub" :title="String(node.subtitle)">
                        {{ node.subtitle }}
                      </span>
                    </template>
                  </span>
                  <template v-if="renamingPath !== String(node.key)">
                    <span class="lp-treeActions" @click.stop>
                      <a-dropdown
                        v-if="node.type !== 'tool'"
                        trigger="click"
                        placement="bottomLeft"
                        :overlay-style="{ zIndex: 2100 }"
                      >
                        <span class="lp-treeAction" title="新建"><PlusOutlined :style="{ fontSize: '11px' }" /></span>
                        <template #overlay>
                          <a-menu @click="(info) => onPlusMenu(info, node)">
                            <a-menu-item key="folder">新建文件夹</a-menu-item>
                            <a-menu-item key="tool">新建工具</a-menu-item>
                          </a-menu>
                        </template>
                      </a-dropdown>
                      <a-dropdown
                        v-if="node.type !== 'root'"
                        :trigger="['click']"
                        placement="bottomRight"
                        :overlay-style="{ zIndex: 2100 }"
                      >
                        <span class="lp-treeAction"><MoreOutlined :style="{ fontSize: '12px' }" /></span>
                        <template #overlay>
                          <a-menu
                            @click="
                              (info: any) =>
                                node.type === 'tool'
                                  ? onToolMenu(info, String(node.toolId))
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
          <template v-if="detailTool">
            <div class="lp-crumb">
              <span class="lp-link" @click="closeDetail">全部工具</span>
              <span style="margin: 0 4px">/</span>
              <span v-if="detailTool.folder" class="lp-link" @click="openFolderFromDetail(detailTool.folder)">
                {{ detailTool.folder }}
              </span>
              <span v-else style="color: var(--lp-text-secondary)">根目录</span>
              <span style="margin: 0 4px">/</span>
              <span>{{ detailTool.name }}</span>
            </div>
            <div class="lp-rightHeader">
              <div class="lp-resTitleRow">
                <span class="lp-resTitle">
                  <ApiOutlined :style="{ color: '#3b82f6', fontSize: '18px' }" />
                  {{ detailTool.name }}
                </span>
                <span class="lp-resMeta">
                  <span>{{ detailTool.toolName }}</span>
                  <span>{{ isSystemTool(detailTool) ? '系统工具' : '自定义' }}</span>
                  <span>{{ statusTextOf(detailTool) }}</span>
                  <span>会话 {{ detailTool.sessionTtlMinutes ?? '-' }} 分钟</span>
                </span>
              </div>
              <div class="lp-rightHeaderRight">
                <a-button @click="closeDetail">返回列表</a-button>
                <a-button type="primary" @click="openEdit(detailTool)">
                  <template #icon><EditOutlined /></template>
                  编辑
                </a-button>
                <template v-if="detailTool.permanent">
                  <a-button disabled>永久发布</a-button>
                </template>
                <template v-else>
                  <a-button v-if="detailTool.status === 'published'" @click="unpublish(detailTool)">下线</a-button>
                  <a-button v-else type="primary" ghost @click="publish(detailTool)">
                    <template #icon><CloudUploadOutlined /></template>
                    发布
                  </a-button>
                </template>
                <a-button v-if="!detailTool.systemTool" danger @click="remove(detailTool)">删除</a-button>
              </div>
            </div>
            <div class="lp-tableWrap" style="padding-top: 16px; overflow: auto">
              <a-descriptions bordered :column="2" size="middle" :label-style="{ width: '160px' }">
                <a-descriptions-item label="工具名称">{{ detailTool.name }}</a-descriptions-item>
                <a-descriptions-item label="工具标识">{{ detailTool.toolName }}</a-descriptions-item>
                <a-descriptions-item label="类型">{{ isSystemTool(detailTool) ? '系统工具' : '自定义工具' }}</a-descriptions-item>
                <a-descriptions-item label="所属目录">{{ detailTool.folder || '根目录' }}</a-descriptions-item>
                <a-descriptions-item label="状态">
                  <a-tag :color="statusColorOf(detailTool)">{{ statusTextOf(detailTool) }}</a-tag>
                </a-descriptions-item>
                <a-descriptions-item label="版本">{{ detailTool.version }}</a-descriptions-item>
                <a-descriptions-item label="超时（秒）">{{ detailTool.timeoutSeconds ?? '-' }}</a-descriptions-item>
                <a-descriptions-item label="会话有效期（分钟）">{{ detailTool.sessionTtlMinutes ?? '-' }}</a-descriptions-item>
                <a-descriptions-item label="预览行数">{{ detailTool.previewRows ?? '-' }}</a-descriptions-item>
                <a-descriptions-item label="单元格字符上限">{{ detailTool.cellMaxChars ?? '-' }}</a-descriptions-item>
                <a-descriptions-item label="调用自进化">{{ detailTool.selfEvolution ? '已开启' : '未开启' }}</a-descriptions-item>
                <a-descriptions-item label="负责人">{{ detailTool.owner || '-' }}</a-descriptions-item>
                <a-descriptions-item label="创建时间">{{ detailTool.createdAt || '-' }}</a-descriptions-item>
                <a-descriptions-item label="更新时间">{{ detailTool.updatedAt || '-' }}</a-descriptions-item>
                <a-descriptions-item label="说明" :span="2">{{ detailTool.description || '-' }}</a-descriptions-item>
                <a-descriptions-item label="出参说明" :span="2">{{ detailTool.outputDesc || '-' }}</a-descriptions-item>
                <a-descriptions-item label="参数 Schema（JSON）" :span="2">
                  <pre
                    style="margin: 0; max-height: 320px; overflow: auto; font-family: Consolas, monospace; font-size: 12px; white-space: pre-wrap; word-break: break-all"
                  >{{ schemaTextOf(detailTool) || '（未定义）' }}</pre>
                </a-descriptions-item>
                <a-descriptions-item v-if="!detailTool.systemTool" label="工具脚本" :span="2">
                  <a-space>
                    <a-button size="small" @click="openScript(detailTool)">查看脚本</a-button>
                    <span style="color: var(--lp-text-secondary); font-size: 12px">
                      {{ detailTool.scriptContent?.trim() ? '脚本内容只读展示，不可在此执行' : '该工具暂无脚本内容' }}
                    </span>
                  </a-space>
                </a-descriptions-item>
              </a-descriptions>
            </div>
          </template>

          <template v-else>
            <div class="lp-crumb">
              <span class="lp-link" @click="selectFolder('all')">全部工具</span>
              <template v-if="selectedFolder !== 'all'">
                <span v-for="(seg, index) in selectedFolder.split('/')" :key="selectedFolder.split('/').slice(0, index + 1).join('/')">
                  <span style="margin: 0 4px">/</span>
                  <span
                    class="lp-link"
                    @click="selectFolder(selectedFolder.split('/').slice(0, index + 1).join('/'))"
                  >
                    {{ seg }}
                  </span>
                </span>
              </template>
            </div>
            <div class="lp-rightHeader">
              <div class="lp-resTitleRow">
                <span class="lp-resTitle">
                  <HomeFilled v-if="selectedFolder === 'all'" class="lp-homeIcon" />
                  <FolderFilled v-else class="lp-folderIcon" />
                  {{ selectedFolder === 'all' ? '全部工具' : leafName(selectedFolder) }}
                </span>
              </div>
              <div v-if="selectedFolder !== 'all'" class="lp-rightHeaderRight">
                <div class="lp-leftBtns lp-rightBtns">
                  <a-button class="lp-btnFolder" @click="createFolderInline()">
                    <template #icon><FolderFilled :style="{ color: '#fab007' }" /></template>
                    新建文件夹
                  </a-button>
                  <a-button type="primary" class="lp-btnDataset lp-btnAdd" @click="openCreate">
                    <template #icon><PlusOutlined /></template>
                    新增工具
                  </a-button>
                </div>
              </div>
              <span class="lp-resMeta lp-resMetaBelow">
                <span>文件夹 {{ folderPaths.length }} 个</span>
                <span>工具 {{ currentToolCount }} 个</span>
              </span>
            </div>
            <FilterBar>
              <span class="lp-filterLabel">状态:</span>
              <a-select
                :value="statusFilter"
                style="width: 150px"
                :options="STATUS_OPTIONS"
                @change="onStatusChange"
              />
              <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
              <a-button type="text" style="padding-inline: 8px" @click="onToolReset">重置</a-button>
              <button type="button" class="lp-iconBtn" @click="load">⟳ 刷新</button>
              <div class="lp-spacer" />
              <DensitySeg v-model:value="density" />
            </FilterBar>
            <div class="lp-tableWrap">
              <a-table
                class="lp-table"
                row-key="id"
                :size="tableSize"
                :loading="loading"
                :columns="columns"
                :data-source="sortedRows"
                :pagination="false"
                :custom-row="rowClick"
                :scroll="{ x: 1280, y: 'calc(100vh - 330px)' }"
              >
                <template #emptyText><EmptyBlock text="暂无 MCP 工具" /></template>
              </a-table>
            </div>
            <TableFooter
              :page="page"
              :page-size="pageSize"
              :total="total"
              @update:page="onPageChange"
              @update:page-size="onPageSizeChange"
            />
          </template>
        </div>
      </div>
    </template>

    <div v-if="view === 'logs'" class="lp-resource">
      <LeftCollapseToggle />
      <div class="lp-resourceLeft">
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
                  :class="['lp-searchScopeItem', logSearchField === option.value ? 'is-active' : '']"
                  @click="logSearchField = option.value"
                >
                  {{ option.label }}
                </div>
              </div>
            </template>
          </a-dropdown>
          <a-input
            :value="logKeyword"
            placeholder="搜索全部"
            allow-clear
            @update:value="(value) => (logKeyword = String(value))"
          />
          <a-dropdown v-model:open="logFilterOpen" trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
            <FilterOutlined :class="['lp-searchSuffix', logSortMode !== 'default' || logStatusFilter !== 'all' ? 'is-active' : '']" />
            <template #overlay>
              <div class="lp-filterPanel">
                <div
                  v-for="option in LOG_SORT_OPTIONS"
                  :key="option.value"
                  :class="['lp-filterOption', logSortMode === option.value ? 'is-active' : '']"
                  @click="((logSortMode = option.value), (logFilterOpen = false))"
                >
                  <span class="lp-filterDot" />{{ option.label }}
                </div>
                <div class="lp-filterDivider" />
                <div
                  v-for="option in LOG_STATUS_OPTIONS"
                  :key="option.value"
                  :class="['lp-filterOption', logStatusFilter === option.value ? 'is-active' : '']"
                  @click="setLogStatusFilter(option.value)"
                >
                  <span class="lp-filterDot" />{{ option.label }}
                </div>
              </div>
            </template>
          </a-dropdown>
        </div>
        <div :class="['lp-tree', 'lp-treeBox', 'lp-treeHideSwitcher', logsSearchMode ? 'is-searching' : '']">
          <div v-if="logsSearchMode" class="lp-searchResults">
            <div
              v-for="item in logsSearchResults"
              :key="item.key"
              class="lp-searchResult is-plain"
              @click="onLogSearchResultClick(item)"
            >
              <span class="lp-searchResultIcon">
                <ApiOutlined v-if="item.type === 'tool'" style="font-size: 14px; color: #3b82f6" />
                <FolderFilled v-else style="color: #fab007; font-size: 15px" />
              </span>
              <span class="lp-searchResultText">
                <span class="lp-searchResultName" :title="item.title">
                  <span
                    v-for="(part, index) in highlightParts(String(item.title), logKeyword)"
                    :key="index"
                    :class="part.match ? 'lp-kw' : ''"
                    >{{ part.text }}</span
                  >
                </span>
                <span class="lp-searchResultPath" :title="item.subtitle">{{ item.subtitle }}</span>
              </span>
            </div>
            <div v-if="!logsSearchResults.length" class="lp-searchEmpty">没有匹配的数据</div>
          </div>
          <a-tree
            v-else
            block-node
            :tree-data="logsTreeData"
            :selected-keys="[logSelection.key]"
            v-model:expanded-keys="logExpandedKeys"
            @select="onLogTreeSelect"
          >
            <template #title="node">
              <span :class="['lp-treeNode', node.type === 'tool' ? 'lp-treeNodeLeaf' : '']">
                <span class="lp-treeIconSlot">
                  <HomeFilled v-if="node.type === 'root'" class="lp-homeIcon" :style="{ fontSize: '14px' }" />
                  <ApiOutlined
                    v-else-if="node.type === 'tool'"
                    :style="{ fontSize: '14px', color: '#3b82f6' }"
                  />
                  <FolderFilled v-else :style="{ color: '#fab007', fontSize: '16px' }" />
                </span>
                <span class="lp-treeTextWrap">
                  <span class="lp-treeNodeLabel" :title="String(node.title)">
                    <template v-if="logsSearchMode">
                      <span
                        v-for="(part, index) in highlightParts(String(node.title), logKeyword)"
                        :key="index"
                        :class="part.match ? 'lp-kw' : ''"
                        >{{ part.text }}</span
                      >
                    </template>
                    <template v-else>{{ node.title }}</template>
                  </span>
                  <span v-if="logsSearchMode && node.subtitle" class="lp-treeNodeSub" :title="String(node.subtitle)">
                    {{ node.subtitle }}
                  </span>
                </span>
              </span>
            </template>
          </a-tree>
        </div>
      </div>

      <div class="lp-resourceRight">
        <div class="lp-crumb">
          <span class="lp-link" @click="selectAllLogs">全部调用</span>
          <span v-if="logSelection.kind !== 'all' && logSelection.key !== 'all'">
            <span style="margin: 0 4px">/</span>
            <span class="lp-link">{{ leafName(logSelection.key) }}</span>
          </span>
        </div>
        <div class="lp-rightHeader">
          <div class="lp-resTitleRow">
            <span class="lp-resTitle">
              <HomeFilled class="lp-homeIcon" />
              调用日志
            </span>
          </div>
          <span class="lp-resMeta lp-resMetaBelow">
            <span>日志 {{ filteredLogs.length }} 条</span>
          </span>
        </div>
        <FilterBar>
          <div class="lp-spacer" />
          <button type="button" class="lp-iconBtn" @click="refreshLogs">⟳ 刷新</button>
          <DensitySeg v-model:value="density" />
        </FilterBar>
        <div class="lp-tableWrap">
          <a-table
            class="lp-table"
            row-key="id"
            :size="tableSize"
            :columns="logColumns"
            :data-source="filteredLogs"
            :pagination="false"
            :scroll="{ x: 1200, y: 'calc(100vh - 360px)' }"
          >
            <template #emptyText>
              <EmptyBlock :text="logSelection.kind === 'all' ? '暂无调用日志' : '该分类暂无调用日志'" />
            </template>
          </a-table>
        </div>
      </div>
    </div>

    <div v-if="view === 'suggestions'" class="lp-resourceRight">
      <div class="lp-crumb">自进化监控</div>
      <div class="lp-rightHeader">
        <div class="lp-resTitleRow">
          <span class="lp-resTitle">自进化监控</span>
          <span class="lp-resMeta">
            <span>建议 {{ suggestions.length }} 条</span>
          </span>
        </div>
      </div>
      <div class="lp-tableWrap" style="padding-top: 12px">
        <a-table
          class="lp-table"
          :row-key="(row: any) => `${row.skillName}-${row.database}-${row.table}`"
          size="middle"
          :data-source="suggestions"
          :pagination="false"
          :scroll="{ y: 'calc(100vh - 330px)' }"
          :columns="suggestionColumns"
        >
          <template #emptyText><EmptyBlock text="暂无技能表沉淀，工具一命中后会自动记录" /></template>
        </a-table>
      </div>
    </div>

    <div v-if="view === 'settings'" class="lp-resourceRight">
      <div class="lp-crumb">MCP参数配置</div>
      <div class="lp-rightHeader">
        <div class="lp-resTitleRow">
          <span class="lp-resTitle">MCP参数配置</span>
          <span class="lp-resMeta">
            <span>参数 {{ settings.length }} 项</span>
          </span>
        </div>
      </div>
      <div class="lp-tableWrap" style="padding-top: 12px">
        <a-table
          class="lp-table"
          row-key="key"
          size="middle"
          :data-source="settings"
          :pagination="false"
          :scroll="{ y: 'calc(100vh - 330px)' }"
          :columns="settingColumns"
        >
          <template #emptyText><EmptyBlock text="暂无全局参数" /></template>
        </a-table>
      </div>
    </div>

    <a-modal
      class="lp-moveModal"
      :width="540"
      :title="
        moveTool
          ? `将工具【${moveTool.name}】移动到`
          : moveTarget
            ? `将文件夹【${leafName(moveTarget)}】移动到`
            : '移动到'
      "
      :open="Boolean(moveTarget || moveTool)"
      ok-text="确定"
      cancel-text="取消"
      @cancel="
        () => {
          moveTarget = null;
          moveTool = null;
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
          <span class="lp-moveName">全部工具</span>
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

    <a-modal
      :title="testTarget ? `测试调用 · ${testTarget.name}` : '测试调用'"
      :open="Boolean(testTarget)"
      :width="720"
      @cancel="testTarget = null"
    >
      <template #footer>
        <a-space>
          <a-button @click="testTarget = null">关闭</a-button>
          <a-button type="primary" :loading="testing" @click="runTest">发起调用</a-button>
        </a-space>
      </template>
      <div style="margin-top: 8px">
        <div class="lp-filterLabel">入参 JSON</div>
        <a-textarea
          :rows="5"
          :value="testParams"
          spellcheck="false"
          style="font-family: Consolas, monospace; font-size: 13px"
          @update:value="(value) => (testParams = String(value))"
        />
      </div>
      <div style="margin-top: 12px">
        <div class="lp-filterLabel">返回结果</div>
        <a-textarea
          :rows="10"
          read-only
          :value="testResult"
          placeholder="点击「发起调用」查看返回"
          style="font-family: Consolas, monospace; font-size: 13px; background: #fafafa"
        />
      </div>
    </a-modal>

    <a-modal v-model:open="scriptOpen" :title="scriptTarget ? `工具脚本 · ${scriptTarget.name}` : '工具脚本'" :width="820" :footer="null">
      <pre
        style="margin: 0; max-height: 60vh; overflow: auto; padding: 12px; background: #f7f8fa; border-radius: 6px; font-family: Consolas, monospace; font-size: 12px; white-space: pre-wrap; word-break: break-all"
      >{{ scriptTarget?.scriptContent?.trim() || '（该工具暂无脚本内容）' }}</pre>
    </a-modal>

    <a-modal v-model:open="apiKeyOpen" title="MCP ApiKey" :width="560" :footer="null">
      <div
        style="
          margin: 8px 0 10px;
          padding: 10px 12px;
          background: #f5f7fa;
          border-radius: 6px;
          font-family: Consolas, monospace;
          font-size: 13px;
          word-break: break-all;
        "
      >
        {{ apiKeyValue || '加载中…' }}
      </div>
      <div style="color: rgba(26, 26, 26, 0.6); line-height: 22px">
        连接 MCP 服务时需在请求头携带 ApiKey；任一工具新增、修改、发布或下线都会刷新该 Key。
      </div>
      <a-space style="margin-top: 14px">
        <a-button :disabled="!apiKeyValue" @click="copyApiKey">复制</a-button>
        <a-button danger @click="refreshApiKey">重置 Key</a-button>
      </a-space>
    </a-modal>

    <TechDocDrawer :open="docOpen" doc-id="mcp-tool" @close="docOpen = false" />
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, nextTick, onUnmounted, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { Input, Modal, Tag, message } from 'ant-design-vue';
import {
  ApiOutlined,
  CloudUploadOutlined,
  CopyOutlined,
  DeleteOutlined,
  DownOutlined,
  EditOutlined,
  FileTextOutlined,
  FilterOutlined,
  FolderFilled,
  FolderOpenOutlined,
  FullscreenOutlined,
  HomeFilled,
  MoreOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import LeftCollapseToggle from '../../components/live/LeftCollapseToggle.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import TechDocDrawer from '../../components/TechDocDrawer.vue';
import {
  mcpApi,
  mcpFolderApi,
  mcpKeyApi,
  type FolderItem,
  type McpCallLog,
  type McpSuggestion,
  type McpTool,
  type SystemSetting,
} from '../../api';

const STATUS_META: Record<string, { text: string; color: string }> = {
  draft: { text: '草稿', color: 'default' },
  published: { text: '已发布', color: 'success' },
  offline: { text: '已下线', color: 'warning' },
};

const SETTING_LABELS: Record<string, string> = {
  'mcp.preview_rows': '默认预览行数（fetch_table_data 返回预览）',
  'mcp.cell_max_chars': '单元格最大字符数',
  'mcp.script_dir': '脚本目录',
  'mcp.script_root': '自定义脚本根目录（scriptDir 必须在其下）',
  'mcp.cleanup_minutes': '定时清理间隔（分钟）',
  'mcp.session_ttl_minutes': '会话有效时长（分钟）',
  'mcp.timeout_seconds': '工具执行超时（秒）',
  'mcp.portal.base_url': '企业门户地址（IP:端口）',
  'mcp.portal.username': '企业门户登录账号',
  'mcp.portal.password': '企业门户登录密码',
  'mcp.portal.publish_base_url': '应用发布外网地址',
  'mcp.portal.folder_id': '门户外链默认目录ID',
  'mcp.portal.timeout_seconds': '门户接口超时（秒）',
};

/** 只写不读的参数：后端只回传固定掩码，前端用密码框，留空表示不修改。 */
const SECRET_SETTING_KEYS = new Set(['mcp.portal.password']);
const SECRET_MASK = '********';

const DEFAULT_SCRIPT = `# -*- coding: utf-8 -*-
"""MCP 工具脚本示例：入参通过 argv[1] 传入 JSON。"""
import json
import sys

params = json.loads(sys.argv[1]) if len(sys.argv) > 1 else {}
session_id = params.get("sessionId", "")

print(json.dumps({"ok": True, "sessionId": session_id}, ensure_ascii=False))
`;

const STATUS_OPTIONS = [
  { label: '全部', value: 'all' },
  { label: '已发布', value: 'published' },
  { label: '已下线', value: 'offline' },
  { label: '草稿', value: 'draft' },
];

/** 左栏筛选漏斗：排序方式（与企业数据一致） */
const SORT_OPTIONS = [
  { label: '默认', value: 'default' },
  { label: '按创建时间排序', value: 'created' },
  { label: '按编辑时间排序', value: 'updated' },
  { label: '按名称排序', value: 'name' },
];

/** 调用日志排序：日志仅存在调用时间（createdAt）字段，按真实语义给出标签 */
const LOG_SORT_OPTIONS = [
  { label: '默认', value: 'default' },
  { label: '按调用时间排序', value: 'created' },
  { label: '按名称排序', value: 'name' },
];

/** 调用日志状态：取表格中真实使用的 success / error */
const LOG_STATUS_OPTIONS = [
  { label: '全部', value: 'all' },
  { label: '成功', value: 'success' },
  { label: '失败', value: 'error' },
];

const emptyTool = (): McpTool => ({
  id: '',
  name: '',
  toolName: '',
  description: '',
  inputSchema: '[{"name":"sessionId","type":"string","required":true,"description":"会话 id"}]',
  outputDesc: '',
  scriptContent: DEFAULT_SCRIPT,
  toolType: 'python',
  status: 'draft',
  systemTool: false,
  permanent: false,
  version: 'v1.0.0',
  previewRows: 3,
  cellMaxChars: 100,
  timeoutSeconds: 60,
  sessionTtlMinutes: 60,
  selfEvolution: true,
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

type LogSelection =
  | { key: string; kind: 'all' }
  | { key: string; kind: 'folder'; path: string }
  | { key: string; kind: 'tool'; toolName: string };

/** 页签由左侧系统菜单驱动（工具管理 / 调用日志 / 自进化监控 / MCP参数配置） */
const route = useRoute();
const view = computed(() => {
  const path = route.path;
  if (path.endsWith('/logs')) return 'logs';
  if (path.endsWith('/suggestions')) return 'suggestions';
  if (path.endsWith('/settings')) return 'settings';
  return 'tools';
});

/** spec108：四个页面左上角标题各自用自己的名字，不再统一显示「MCP管理」。 */
const PAGE_TITLE: Record<string, string> = {
  tools: '工具管理',
  logs: '调用日志',
  suggestions: '自进化监控',
  settings: 'MCP参数配置',
};
const pageTitle = computed(() => PAGE_TITLE[view.value] ?? '工具管理');

const rows = ref<McpTool[]>([]);
const total = ref(0);
const loading = ref(false);
const keyword = ref('');
const SEARCH_FIELD_OPTIONS = [
  { value: 'all', label: '全部' },
  { value: 'name', label: '按名称' },
  { value: 'desc', label: '按描述' },
] as const;
const toolsSearchField = ref<'all' | 'name' | 'desc'>('all');
const logSearchField = ref<'all' | 'name' | 'desc'>('all');
const statusFilter = ref('all');
const sortMode = ref('default');
const filterOpen = ref(false);
const page = ref(1);
const pageSize = ref(20);
const density = ref('standard');
const docOpen = ref(false);

const folderItems = ref<FolderItem[]>([]);
const allTools = ref<McpTool[]>([]);
const selectedFolder = ref('all');
const selectedToolKey = ref<string | null>(null);
const expandedKeys = ref<(string | number)[]>(['all']);
const renamingPath = ref<string | null>(null);
const moveTool = ref<McpTool | null>(null);
const moveTarget = ref<string | null>(null);
const moveTo = ref('');
const moveKeyword = ref('');
const renameText = ref('');
const renameDone = ref(false);
const renameInput = ref<any>(null);

const editing = ref<McpTool | null>(null);
const isNew = ref(false);
const saving = ref(false);

/** 工具详情态：点击工具树/名称进入详情，只有「编辑」才进编辑页 */
const detailTool = ref<McpTool | null>(null);
const scriptOpen = ref(false);
const scriptTarget = ref<McpTool | null>(null);

const testTarget = ref<McpTool | null>(null);
const testParams = ref('{\n  "sessionId": "demo-session"\n}');
const testResult = ref('');
const testing = ref(false);

/** spec168：工具编辑器「运行结果 / Python 脚本」分界线与全屏结果 */
const mcpFullscreen = ref(false);
const editPreviewHeight = ref<number | null>(null);
const editPreviewPanelStyle = computed(() =>
  editPreviewHeight.value ? { height: `${editPreviewHeight.value}px` } : {},
);

const onEditSplitDown = (event: PointerEvent) => {
  const bar = event.currentTarget as HTMLElement | null;
  const container = bar?.parentElement;
  if (!bar || !container) return;
  event.preventDefault();
  // spec170：拖拽期间由分界线捕获指针并屏蔽预览区鼠标事件，避免 iframe 吞掉 pointermove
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

/** 在编辑页直接运行工具，结果落到上方「运行结果」面板 */
const runInlineTest = async () => {
  if (!editing.value || isNew.value) {
    message.warning('请先保存工具后再测试');
    return;
  }
  let params: Record<string, unknown> = {};
  try {
    params = testParams.value.trim() ? JSON.parse(testParams.value) : {};
  } catch {
    message.error('入参必须是合法 JSON');
    return;
  }
  testing.value = true;
  try {
    const result = await mcpApi.test(editing.value.id, params);
    testResult.value = typeof result === 'string' ? result : JSON.stringify(result, null, 2);
  } catch (error) {
    testResult.value = `调用失败：${(error as Error).message}`;
  } finally {
    testing.value = false;
  }
};

const logs = ref<McpCallLog[]>([]);
const logKeyword = ref('');
const logSortMode = ref('default');
const logFilterOpen = ref(false);
const logStatusFilter = ref('all');
const logSelection = ref<LogSelection>({ key: 'all', kind: 'all' });
const logExpandedKeys = ref<(string | number)[]>(['all']);
const suggestions = ref<McpSuggestion[]>([]);
const settings = ref<SystemSetting[]>([]);
const settingDraft = ref<Record<string, string>>({});

const tableSize = computed(() =>
  density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle',
);
const mcpEndpoint = `${window.location.origin}/mcp`;

/** spec109：MCP ApiKey 从参数配置移到工具管理页，可查看、复制、重置。 */
const apiKeyOpen = ref(false);
const apiKeyValue = ref('');

const loadApiKey = async () => {
  try {
    const data = await mcpKeyApi.get();
    apiKeyValue.value = data.apiKey || '';
  } catch (error) {
    apiKeyValue.value = '';
    message.error(`ApiKey 获取失败：${(error as Error).message}`);
  }
};

const openApiKey = async () => {
  apiKeyOpen.value = true;
  if (!apiKeyValue.value) {
    await loadApiKey();
  }
};

const copyApiKey = async () => {
  if (!apiKeyValue.value) return;
  try {
    await navigator.clipboard.writeText(apiKeyValue.value);
    message.success('已复制 ApiKey');
  } catch {
    message.warning('浏览器不允许自动复制，请手动选中文本复制');
  }
};

const refreshApiKey = async () => {
  try {
    const data = await mcpKeyApi.refresh();
    apiKeyValue.value = data.apiKey || '';
    message.success('ApiKey 已重置，请同步更新智能体侧配置');
  } catch (error) {
    message.error(`重置失败：${(error as Error).message}`);
  }
};

/** 工具发生任何变化后 MCP ApiKey 会被刷新，直接弹窗告知新 Key。 */
const notifyMcpApiKey = async (action: string) => {
  try {
    const data = await mcpKeyApi.get();
    Modal.success({
      title: `${action}，MCP ApiKey 已刷新`,
      width: 520,
      content: () =>
        h('div', { style: 'line-height: 24px; margin-top: 8px' }, [
          h('div', '连接 MCP 服务时必须在请求头携带：'),
          h(
            'div',
            {
              style:
                'margin: 10px 0; padding: 8px 10px; background: #f5f7fa; border-radius: 6px; font-family: monospace; word-break: break-all',
            },
            `ApiKey: ${data.apiKey}`,
          ),
          h(
            'div',
            { style: 'color: rgba(26,26,26,.6)' },
            '任一工具新增、修改、发布或下线都会刷新该 Key，请同步更新智能体侧配置。',
          ),
        ]),
      okText: '我已保存',
    });
  } catch {
    // Key 拉取失败不阻塞工具操作
  }
};

/** 目录树与统计所需的全量数据（仅数据变更时拉取，翻页/筛选不再重复拉） */
const fetchTree = async () => {
  const [folderResult, allResult] = await Promise.all([
    mcpFolderApi.list(),
    mcpApi.list({ page: 1, pageSize: 500 }),
  ]);
  folderItems.value = folderResult;
  allTools.value = allResult.list;
};

/** 右侧工具列表数据（翻页、关键词、状态、目录变化时拉取） */
const fetchList = () =>
  mcpApi.list({
    page: page.value,
    pageSize: pageSize.value,
    keyword: keyword.value || undefined,
    status: statusFilter.value === 'all' ? undefined : statusFilter.value,
    folder: selectedFolder.value === 'all' ? undefined : selectedFolder.value,
  });

const applyListResult = (listResult: { list: McpTool[]; total: number }) => {
  rows.value = listResult.list;
  total.value = listResult.total;
};

/** 数据刷新后把详情态同步为最新（发布/下线/编辑保存后状态与字段保持一致） */
const syncDetailTool = () => {
  if (!detailTool.value) return;
  const id = detailTool.value.id;
  const latest =
    rows.value.find((item) => item.id === id) ?? allTools.value.find((item) => item.id === id);
  if (latest) detailTool.value = latest;
};

const load = async () => {
  loading.value = true;
  try {
    const [, listResult] = await Promise.all([fetchTree(), fetchList()]);
    applyListResult(listResult);
    syncDetailTool();
  } catch (error) {
    message.error(`MCP 工具加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const loadList = async () => {
  loading.value = true;
  try {
    applyListResult(await fetchList());
  } catch (error) {
    message.error(`MCP 工具加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const loadFolderData = async () => {
  try {
    await fetchTree();
  } catch (error) {
    message.error(`目录加载失败：${(error as Error).message}`);
  }
};

const loadLogs = async () => {
  try {
    logs.value = await mcpApi.logs();
  } catch (error) {
    message.error(`调用日志加载失败：${(error as Error).message}`);
  }
};

const loadSuggestions = async () => {
  try {
    suggestions.value = await mcpApi.suggestions();
  } catch (error) {
    message.error(`自进化监控加载失败：${(error as Error).message}`);
  }
};

const loadSettings = async () => {
  try {
    const list = await mcpApi.settings();
    settings.value = list;
    settingDraft.value = Object.fromEntries(list.map((item) => [item.key, item.value]));
  } catch (error) {
    message.error(`全局参数加载失败：${(error as Error).message}`);
  }
};

const refreshCurrent = () => {
  if (view.value === 'tools') load();
  if (view.value === 'logs') {
    loadFolderData();
    loadLogs();
  }
  if (view.value === 'suggestions') loadSuggestions();
  if (view.value === 'settings') loadSettings();
};

const refreshLogs = () => {
  loadFolderData();
  loadLogs();
};

watch(
  view,
  (value) => {
    if (value === 'tools') load();
    if (value === 'logs') refreshLogs();
    if (value === 'suggestions') loadSuggestions();
    if (value === 'settings') loadSettings();
  },
  { immediate: true },
);

watch([page, pageSize, statusFilter, selectedFolder], () => {
  if (view.value === 'tools') loadList();
});

/** 关键词防抖，避免每次按键都触发多接口请求与整棵树重算 */
let keywordTimer: number | undefined;
watch(keyword, () => {
  window.clearTimeout(keywordTimer);
  keywordTimer = window.setTimeout(() => {
    if (page.value !== 1) page.value = 1;
    else void loadList();
  }, 300);
});

/** 文件夹路径 = 文件夹接口路径 ∪ 工具所在路径 */
const folderPaths = computed(() => {
  const paths = new Set<string>();
  const addPath = (path: string) => {
    const parts = path.split('/').filter(Boolean);
    parts.forEach((_, index) => paths.add(parts.slice(0, index + 1).join('/')));
  };
  folderItems.value.forEach((item) => addPath(item.path));
  allTools.value.forEach((tool) => addPath(tool.folder || ''));
  return Array.from(paths);
});

const folderTree = computed(() => buildFolderTree(folderPaths.value));

const folderCounts = computed(() => {
  const map: Record<string, number> = {};
  folderPaths.value.forEach((path) => {
    map[path] = allTools.value.filter(
      (tool) => tool.folder === path || (tool.folder || '').startsWith(`${path}/`),
    ).length;
  });
  return map;
});

const currentToolCount = computed(() =>
  selectedFolder.value === 'all' ? allTools.value.length : folderCounts.value[selectedFolder.value] ?? 0,
);

const byText = (a?: string, b?: string) => String(a ?? '').localeCompare(String(b ?? ''));

/** 左栏筛选漏斗的排序作用到工具列表 */
const sortedRows = computed(() => {
  if (sortMode.value === 'created') return [...rows.value].sort((a, b) => byText(b.createdAt, a.createdAt));
  if (sortMode.value === 'updated') return [...rows.value].sort((a, b) => byText(b.updatedAt, a.updatedAt));
  if (sortMode.value === 'name') return [...rows.value].sort((a, b) => byText(a.name, b.name));
  return rows.value;
});

const toolsSearchMode = computed(() => keyword.value.trim().length > 0);
const logsSearchMode = computed(() => logKeyword.value.trim().length > 0);
/** 重命名时把选中态落到当前行，便于看清正在编辑哪一行 */
const toolsSelectedKeys = computed(() =>
  renamingPath.value ? [renamingPath.value] : selectedToolKey.value ? [selectedToolKey.value] : [selectedFolder.value],
);

/** 搜索结果里把命中的关键词高亮 */
const highlightParts = (text: string, rawKeyword: string) => {
  const kw = rawKeyword.trim();
  if (!kw) return [{ text, match: false }];
  const parts: { text: string; match: boolean }[] = [];
  let rest = text;
  let index = rest.indexOf(kw);
  while (index >= 0) {
    if (index > 0) parts.push({ text: rest.slice(0, index), match: false });
    parts.push({ text: kw, match: true });
    rest = rest.slice(index + kw.length);
    index = rest.indexOf(kw);
  }
  if (rest) parts.push({ text: rest, match: false });
  return parts;
};

const selectFolder = (path: string) => {
  selectedToolKey.value = null;
  detailTool.value = null;
  selectedFolder.value = path;
  page.value = 1;
  if (path === 'all') {
    expandedKeys.value = ['all'];
    return;
  }
  const keys: string[] = [path];
  let cursor = path;
  while (cursor.includes('/')) {
    cursor = parentPathOf(cursor);
    keys.push(cursor);
  }
  expandedKeys.value = Array.from(new Set([...expandedKeys.value, 'all', ...keys]));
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
const createFolderInline = async (parent?: string) => {
  // 搜索态下先退出搜索，保证新建后的目录树与重命名输入框能立即渲染
  if (toolsSearchMode.value) keyword.value = '';
  const safeParent = typeof parent === 'string' ? parent : undefined;
  const parentPath = safeParent !== undefined ? safeParent : selectedFolder.value === 'all' ? '' : selectedFolder.value;
  const suffix = Math.random().toString(36).slice(2, 7).toUpperCase();
  const path = parentPath ? `${parentPath}/新建文件夹_${suffix}` : `新建文件夹_${suffix}`;
  try {
    await mcpFolderApi.add(path);
  } catch (error) {
    message.error(`新建文件夹失败：${(error as Error).message}`);
    return;
  }
  const ancestors: string[] = ['all'];
  let cursor = path;
  while (cursor.includes('/')) {
    cursor = parentPathOf(cursor);
    ancestors.push(cursor);
  }
  expandedKeys.value = Array.from(new Set([...expandedKeys.value, ...ancestors, path]));
  selectFolder(path);
  await load();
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

/** 工具行重命名：先退出搜索并选中所在目录，再进入编辑态 */
const startToolRename = (tool: McpTool) => {
  if (toolsSearchMode.value) keyword.value = '';
  selectFolder(tool.folder || 'all');
  beginRename(`tool:${tool.id}`, tool.name);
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
  // 工具行重命名
  if (path.startsWith('tool:')) {
    const tool = allTools.value.find((item) => item.id === path.slice(5));
    if (!tool || !name || name === tool.name) return;
    try {
      await mcpApi.update(tool.id, { name });
    } catch (error) {
      message.error(`重命名失败：${(error as Error).message}`);
      return;
    }
    await load();
    if (detailTool.value?.id === tool.id) detailTool.value = { ...detailTool.value, name };
    message.success('工具已重命名');
    return;
  }
  if (!name || name === leafName(path)) return;
  try {
    await mcpFolderApi.rename(path, name);
  } catch (error) {
    message.error(`重命名失败：${(error as Error).message}`);
    return;
  }
  const newPath = parentPathOf(path) ? `${parentPathOf(path)}/${name}` : name;
  if (selectedFolder.value === path || selectedFolder.value.startsWith(`${path}/`)) {
    selectedFolder.value = newPath;
  }
  await load();
  message.success('文件夹已重命名');
};

/** 「+」下拉：新建文件夹或新建工具 */
const onPlusMenu = (info: any, node: any) => {
  info?.domEvent?.stopPropagation?.();
  const key = String(node?.key ?? '');
  const parentPath = key === 'all' ? '' : key;
  if (info.key === 'folder') {
    createFolderInline(parentPath);
    return;
  }
  if (toolsSearchMode.value) keyword.value = '';
  selectFolder(key || 'all');
  nextTick(() => openCreate());
};

const onFolderMenu = (info: any, path: string) => {
  info?.domEvent?.stopPropagation?.();
  if (info?.key === 'rename') {
    // 搜索态下先退出搜索、选中该行，再进入编辑态
    if (toolsSearchMode.value) keyword.value = '';
    selectFolder(path);
    nextTick(() => startRename(path));
  } else if (info?.key === 'move') {
    moveTool.value = null;
    moveTarget.value = path;
    moveTo.value = '';
    moveKeyword.value = '';
  } else if (info?.key === 'delete') {
    removeFolder(path);
  }
};

/** 工具行三点菜单：重命名 / 移动到 / 删除 */
const onToolMenu = (info: any, toolId: string) => {
  info?.domEvent?.stopPropagation?.();
  const tool = allTools.value.find((item) => item.id === toolId);
  if (!tool) return;
  if (info.key === 'rename') {
    startToolRename(tool);
  } else if (info.key === 'move') {
    moveTarget.value = null;
    moveTool.value = tool;
    moveTo.value = tool.folder || '';
    moveKeyword.value = '';
  } else if (info.key === 'delete') {
    remove(tool);
  }
};

const submitMove = async () => {
  if (moveTool.value) {
    const tool = moveTool.value;
    if (moveTo.value === (tool.folder || '')) {
      moveTool.value = null;
      message.info('该工具已在目标位置');
      return;
    }
    try {
      await mcpApi.update(tool.id, { folder: moveTo.value });
    } catch (error) {
      message.error(`移动失败：${(error as Error).message}`);
      return;
    }
    moveTool.value = null;
    await load();
    message.success('工具已移动');
    return;
  }
  if (!moveTarget.value) return;
  if (moveTo.value === parentPathOf(moveTarget.value)) {
    moveTarget.value = null;
    message.info('该文件夹已在目标位置');
    return;
  }
  try {
    await mcpFolderApi.move(moveTarget.value, moveTo.value);
  } catch (error) {
    message.error(`移动失败：${(error as Error).message}`);
    return;
  }
  moveTarget.value = null;
  await load();
  message.success('文件夹已移动');
};

/** 移动弹窗的可选目录（排除被移动文件夹自身及其子目录） */
const moveFolderOptions = computed(() => {
  const kw = moveKeyword.value.trim().toLowerCase();
  return folderPaths.value.filter(
    (path) =>
      (!moveTarget.value || (path !== moveTarget.value && !path.startsWith(`${moveTarget.value}/`))) &&
      (!kw || path.toLowerCase().includes(kw)),
  );
});

const removeFolder = (path: string) => {
  Modal.confirm({
    title: '删除文件夹',
    content: `确定删除文件夹「${leafName(path)}」及其中的子文件夹、工具吗？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await mcpFolderApi.remove(path);
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
        return;
      }
      if (selectedFolder.value === path || selectedFolder.value.startsWith(`${path}/`)) {
        selectFolder(parentPathOf(path) || 'all');
      }
      await load();
      message.success('已删除');
    },
  });
};

const openCreate = () => {
  detailTool.value = null;
  editing.value = { ...emptyTool(), folder: selectedFolder.value === 'all' ? '' : selectedFolder.value };
  isNew.value = true;
  testResult.value = '';
  mcpFullscreen.value = false;
  editPreviewHeight.value = null;
};

const openEdit = (record: McpTool) => {
  editing.value = { ...record };
  isNew.value = false;
  testResult.value = '';
  mcpFullscreen.value = false;
  editPreviewHeight.value = null;
};

const closeEditor = () => {
  editing.value = null;
  isNew.value = false;
  testResult.value = '';
  mcpFullscreen.value = false;
  editPreviewHeight.value = null;
};

const openDetail = (record: McpTool) => {
  detailTool.value = record;
  selectedToolKey.value = `tool:${record.id}`;
  expandToFolder(record.folder);
};

/** spec168：整行点击 = 点击左栏对应行（详情 + 左栏选中/展开） */
const rowClick = (record: McpTool) => ({
  onClick: (event: MouseEvent) => {
    const target = event.target as HTMLElement | null;
    if (
      target?.closest(
        'a,button,input,label,.ant-checkbox-wrapper,.ant-dropdown,.ant-tag,.lp-link,.lp-link-danger,.lp-opDivider,.lp-tableName',
      )
    ) {
      return;
    }
    openDetail(record);
  },
});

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
  // spec170：展开后把选中的工具节点滚动到可视区域
  nextTick(() => {
    document
      .querySelector('.lp-resourceLeft .ant-tree-treenode-selected')
      ?.scrollIntoView?.({ block: 'nearest' });
  });
};

const closeDetail = () => {
  detailTool.value = null;
  selectedToolKey.value = null;
};

const openFolderFromDetail = (folder: string) => {
  detailTool.value = null;
  selectFolder(folder);
};

const isSystemTool = (tool: McpTool) => Boolean(tool.systemTool || tool.toolType === 'system');

const statusTextOf = (tool: McpTool) =>
  tool.permanent ? '永久发布' : STATUS_META[tool.status]?.text || tool.status;

const statusColorOf = (tool: McpTool) =>
  tool.permanent ? 'success' : STATUS_META[tool.status]?.color;

const schemaTextOf = (tool: McpTool) => {
  const raw = tool.inputSchema;
  if (!raw) return '';
  try {
    return JSON.stringify(JSON.parse(raw), null, 2);
  } catch {
    return raw;
  }
};

const openScript = (record: McpTool) => {
  scriptTarget.value = record;
  scriptOpen.value = true;
};

const setField = (key: keyof McpTool, value: any) => {
  if (editing.value) editing.value = { ...editing.value, [key]: value };
};

const saveEditing = async (): Promise<McpTool | null> => {
  if (!editing.value) return null;
  if (editing.value.systemTool) {
    message.warning('系统工具为平台内置，只读不可保存');
    return null;
  }
  if (!editing.value.name.trim() || !editing.value.toolName.trim()) {
    message.warning('请填写工具名称和工具标识');
    return null;
  }
  saving.value = true;
  try {
    let saved: McpTool;
    if (isNew.value) {
      saved = await mcpApi.create({
        name: editing.value.name,
        toolName: editing.value.toolName,
        folder: editing.value.folder || undefined,
        description: editing.value.description,
        inputSchema: editing.value.inputSchema,
        outputDesc: editing.value.outputDesc,
        scriptContent: editing.value.scriptContent,
        toolType: 'python',
        previewRows: editing.value.previewRows,
        cellMaxChars: editing.value.cellMaxChars,
        timeoutSeconds: editing.value.timeoutSeconds,
        sessionTtlMinutes: editing.value.sessionTtlMinutes,
        selfEvolution: editing.value.selfEvolution,
      });
      isNew.value = false;
      message.success('工具已创建');
      await notifyMcpApiKey('工具已创建');
    } else {
      saved = await mcpApi.update(editing.value.id, {
        name: editing.value.name,
        toolName: editing.value.systemTool ? undefined : editing.value.toolName,
        folder: editing.value.folder || undefined,
        description: editing.value.description,
        inputSchema: editing.value.inputSchema,
        outputDesc: editing.value.outputDesc,
        scriptContent: editing.value.systemTool ? undefined : editing.value.scriptContent,
        previewRows: editing.value.previewRows,
        cellMaxChars: editing.value.cellMaxChars,
        timeoutSeconds: editing.value.timeoutSeconds,
        sessionTtlMinutes: editing.value.sessionTtlMinutes,
        selfEvolution: editing.value.selfEvolution,
      });
      message.success('已保存');
      await notifyMcpApiKey('工具已更新');
    }
    editing.value = saved;
    await load();
    return saved;
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
    return null;
  } finally {
    saving.value = false;
  }
};

const publish = async (record: McpTool) => {
  try {
    await mcpApi.publish(record.id);
    message.success('已发布为 MCP 工具');
    await load();
    await notifyMcpApiKey('工具已发布');
    if (editing.value && editing.value.id === record.id) {
      editing.value = { ...editing.value, status: 'published' };
    }
  } catch (error) {
    message.error((error as Error).message);
  }
};

const unpublish = async (record: McpTool) => {
  try {
    await mcpApi.unpublish(record.id);
    message.success('已下线');
    await load();
    await notifyMcpApiKey('工具已下线');
    if (editing.value && editing.value.id === record.id) {
      editing.value = { ...editing.value, status: 'offline' };
    }
  } catch (error) {
    message.error((error as Error).message);
  }
};

const remove = (record: McpTool) => {
  Modal.confirm({
    title: '删除 MCP 工具',
    content: `确定删除「${record.name}」吗？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await mcpApi.remove(record.id);
        message.success('已删除');
        if (detailTool.value?.id === record.id) detailTool.value = null;
        await load();
        await notifyMcpApiKey('工具已删除');
      } catch (error) {
        message.error((error as Error).message);
      }
    },
  });
};

const openTest = (record: McpTool) => {
  testTarget.value = record;
  testResult.value = '';
};

const runTest = async () => {
  if (!testTarget.value) return;
  let params: Record<string, unknown> = {};
  try {
    params = testParams.value.trim() ? JSON.parse(testParams.value) : {};
  } catch {
    message.error('入参必须是合法 JSON');
    return;
  }
  testing.value = true;
  try {
    const result = await mcpApi.test(testTarget.value.id, params);
    testResult.value = typeof result === 'string' ? result : JSON.stringify(result, null, 2);
  } catch (error) {
    testResult.value = `调用失败：${(error as Error).message}`;
  } finally {
    testing.value = false;
  }
};

const copy = async (text?: string) => {
  if (!text) return;
  try {
    await navigator.clipboard.writeText(text);
    message.success('已复制');
  } catch {
    message.info(text);
  }
};

const endpointOf = (toolName: string) => `${window.location.origin}/mcp?UserName={UserName}&Name={Name}`;

const onToolSearch = (value: any) => {
  keyword.value = String(value);
};

/** 左栏筛选漏斗切换状态（与右侧状态下拉共用同一状态） */
const setStatusFilter = (value: string) => {
  statusFilter.value = value;
  page.value = 1;
  filterOpen.value = false;
};

const setLogStatusFilter = (value: string) => {
  logStatusFilter.value = value;
  logFilterOpen.value = false;
};

const onStatusChange = (value: any) => {
  setStatusFilter(String(value));
};

const onToolReset = () => {
  keyword.value = '';
  statusFilter.value = 'all';
  page.value = 1;
};

const onPageChange = (value: number) => {
  page.value = value;
};

const onPageSizeChange = (value: number) => {
  pageSize.value = value;
  page.value = 1;
};

const columns = [
  {
    title: '工具名称',
    dataIndex: 'name',
    width: 240,
    customRender: ({ text, record }: any) =>
      h('span', { style: 'display: inline-flex; align-items: center; gap: 8px' }, [
        h('span', { class: 'lp-tableName', onClick: () => openDetail(record) }, text),
        h('span', { style: 'color: rgba(26,26,26,.35); font-size: 12px' }, record.toolName),
      ]),
  },
  {
    title: '类型',
    dataIndex: 'toolType',
    width: 120,
    customRender: ({ text, record }: any) =>
      record.systemTool || text === 'system'
        ? h(Tag, { color: 'blue' }, () => '系统工具')
        : h(Tag, () => '自定义'),
  },
  {
    title: '状态',
    dataIndex: 'status',
    width: 120,
    customRender: ({ text, record }: any) =>
      record.permanent
        ? h(Tag, { color: 'success' }, () => '永久发布')
        : h(Tag, { color: STATUS_META[text]?.color }, () => STATUS_META[text]?.text || text),
  },
  { title: '版本', dataIndex: 'version', width: 100 },
  { title: '描述', dataIndex: 'description', ellipsis: true },
  { title: '更新时间', dataIndex: 'updatedAt', width: 175 },
  {
    title: '操作',
    key: 'action',
    width: 220,
    fixed: 'right',
    customRender: ({ record }: any) =>
      h('span', [
        h('span', { class: 'lp-link', onClick: () => openEdit(record) }, '编辑'),
        h('span', { class: 'lp-opDivider' }),
        h('span', { class: 'lp-link', onClick: () => openTest(record) }, '测试'),
        h('span', { class: 'lp-opDivider' }),
        record.permanent
          ? h('span', { style: 'color: rgba(26,26,26,.3)' }, '永久发布')
          : record.status === 'published'
            ? h('span', { class: 'lp-link', onClick: () => unpublish(record) }, '下线')
            : h('span', { class: 'lp-link', onClick: () => publish(record) }, '发布'),
        ...(!record.systemTool
          ? [h('span', { class: 'lp-opDivider' }), h('span', { class: 'lp-link-danger', onClick: () => remove(record) }, '删除')]
          : []),
      ]),
  },
];

const logColumns = [
  { title: '工具', dataIndex: 'toolName', width: 180 },
  {
    title: '状态',
    dataIndex: 'status',
    width: 110,
    customRender: ({ text }: any) => h(Tag, { color: text === 'success' ? 'success' : 'error' }, () => text),
  },
  { title: '调用用户', dataIndex: 'userName', width: 140 },
  { title: '耗时(ms)', dataIndex: 'costMs', width: 110, align: 'right' },
  { title: '入参', dataIndex: 'paramsJson', ellipsis: true },
  { title: '返回信息', dataIndex: 'message', ellipsis: true },
  { title: '调用时间', dataIndex: 'createdAt', width: 175 },
];

const suggestionColumns = [
  { title: '技能名', dataIndex: 'skillName', width: 200 },
  { title: '数据库', dataIndex: 'database', width: 160 },
  { title: '数据表', dataIndex: 'table', width: 180 },
  {
    title: '来源',
    dataIndex: 'source',
    width: 110,
    customRender: ({ text }: any) =>
      text === 'correction' ? '修正' : text === 'keyword' ? '关键词' : '技能命中',
  },
  { title: '命中次数', dataIndex: 'hitCount', width: 110, align: 'right' },
  { title: '修正原因', dataIndex: 'reason', ellipsis: true },
  { title: '最近更新', dataIndex: 'updatedAt', width: 180 },
];

const settingColumns = [
  {
    title: '参数',
    dataIndex: 'key',
    width: 280,
    customRender: ({ text }: any) =>
      h('span', [
        h('div', { style: 'color: rgba(26,26,26,.88)' }, SETTING_LABELS[text] || text),
        h('div', { style: 'font-size: 12px; color: rgba(26,26,26,.45); font-family: Consolas, monospace' }, text),
      ]),
  },
  { title: '说明', dataIndex: 'description', ellipsis: true },
  {
    title: '值',
    dataIndex: 'value',
    width: 360,
    customRender: ({ text, record }: any) => {
      const secret = SECRET_SETTING_KEYS.has(record.key);
      const configured = secret && text === SECRET_MASK;
      const props = {
        value: settingDraft.value[record.key] ?? text,
        placeholder: secret ? (configured ? '留空表示不修改' : '请输入密码') : '',
        onFocus: () => {
          if (secret && settingDraft.value[record.key] === undefined) {
            settingDraft.value = { ...settingDraft.value, [record.key]: '' };
          }
        },
        'onUpdate:value': (value: string) => {
          settingDraft.value = { ...settingDraft.value, [record.key]: String(value) };
        },
      };
      return secret
        ? h(Input.Password, { ...props, visibilityToggle: false, allowClear: true })
        : h(Input, props);
    },
  },
  {
    title: '操作',
    key: 'action',
    width: 110,
    customRender: ({ record }: any) =>
      h(
        'span',
        {
          class: 'lp-link',
          onClick: async () => {
            const secret = SECRET_SETTING_KEYS.has(record.key);
            const draft = settingDraft.value[record.key] ?? '';
            const untouched = secret
              && (!String(draft).trim() || String(draft) === SECRET_MASK || String(draft) === record.value);
            if (untouched) {
              message.info('留空表示不修改，密码未变更');
              return;
            }
            try {
              await mcpApi.saveSetting(record.key, secret ? draft : (settingDraft.value[record.key] ?? record.value));
              if (secret) {
                const nextDraft = { ...settingDraft.value };
                delete nextDraft[record.key];
                settingDraft.value = nextDraft;
              }
              message.success('已保存');
              await loadSettings();
            } catch (error) {
              message.error((error as Error).message);
            }
          },
        },
        '保存',
      ),
  },
];

const buildToolsTree = (rawKw: string) => {
  const kw = rawKw.trim().toLowerCase();
  const matches = (name: string) => !kw || name.toLowerCase().includes(kw);
  const toolNodes = (folder: string) =>
    allTools.value
      .filter((tool) => (tool.folder || '') === folder && matches(tool.name))
      .map((tool) => ({
        key: `tool:${tool.id}`,
        title: tool.name,
        isLeaf: true,
        type: 'tool',
        toolId: tool.id,
        subtitle: tool.folder ? `全部工具/${tool.folder}` : '全部工具',
      }));
  const convert = (nodes: FolderTreeNode[]): any[] =>
    nodes
      .map((node) => ({ node, merged: [...convert(node.children), ...toolNodes(node.path)] }))
      .filter(({ node, merged }) => matches(node.name) || merged.length > 0)
      .map(({ node, merged }) => ({
        key: node.path,
        title: node.name,
        type: 'folder',
        subtitle: ['全部工具', parentPathOf(node.path)].filter(Boolean).join('/'),
        children: merged.length ? merged : undefined,
      }));
  const children = [...convert(folderTree.value), ...toolNodes('')];
  return [{ key: 'all', title: '全部工具', type: 'root', children: children.length ? children : undefined }];
};

const toolsTreeData = computed(() => buildToolsTree(keyword.value));

/** 搜索时使用扁平结果（名称 + 路径），按字段过滤 */
const toolsSearchResults = computed<any[]>(() => {
  const kw = keyword.value.trim().toLowerCase();
  if (!kw) return [];
  const field = toolsSearchField.value;
  const hit = (title: string, subtitle: string) => {
    const name = title.toLowerCase();
    const path = subtitle.toLowerCase();
    if (field === 'name') return name.includes(kw);
    if (field === 'desc') return path.includes(kw);
    return name.includes(kw) || path.includes(kw);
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
  walk(buildToolsTree(''));
  return out;
});

/** 目录树刷新会重建节点，重命名期间把焦点补回输入框 */
watch(toolsTreeData, () => {
  if (!renamingPath.value) return;
  nextTick(() => {
    const input = document.querySelector<HTMLInputElement>('input.lp-renameInput');
    if (input && document.activeElement !== input) {
      input.focus();
      input.select();
    }
  });
});

onUnmounted(() => unbindRenameOutside());

const buildLogsTree = (rawKw: string) => {
  const kw = rawKw.trim().toLowerCase();
  const toolMatches = (tool: McpTool) =>
    !kw || tool.name.toLowerCase().includes(kw) || tool.toolName.toLowerCase().includes(kw);
  const convert = (nodes: FolderTreeNode[]): any[] => {
    const result: any[] = [];
    nodes.forEach((node) => {
      const leafTools = allTools.value
        .filter((tool) => (tool.folder || '') === node.path && toolMatches(tool))
        .map((tool) => ({
          key: `tool:${tool.id}`,
          title: tool.name,
          isLeaf: true,
          type: 'tool',
          toolName: tool.toolName,
          subtitle: tool.folder ? `全部工具/${tool.folder}` : '全部工具',
        }));
      const childFolders = convert(node.children);
      const nameMatch = !kw || node.name.toLowerCase().includes(kw);
      if (!nameMatch && childFolders.length === 0 && leafTools.length === 0) return;
      const merged = [...childFolders, ...leafTools];
      result.push({
        key: node.path,
        title: node.name,
        type: 'folder',
        subtitle: ['全部工具', parentPathOf(node.path)].filter(Boolean).join('/'),
        children: merged.length ? merged : undefined,
      });
    });
    return result;
  };
  const looseTools = allTools.value
    .filter((tool) => !tool.folder && toolMatches(tool))
    .map((tool) => ({
      key: `tool:${tool.id}`,
      title: tool.name,
      isLeaf: true,
      type: 'tool',
      toolName: tool.toolName,
      subtitle: '全部工具',
    }));
  const children = [...convert(folderTree.value), ...looseTools];
  return [{ key: 'all', title: '全部调用', type: 'root', children: children.length ? children : undefined }];
};

const logsTreeData = computed(() => buildLogsTree(logKeyword.value));

/** 调用日志为只读页：搜索时只做扁平结果展示，不提供行操作 */
const logsSearchResults = computed<any[]>(() => {
  const kw = logKeyword.value.trim().toLowerCase();
  if (!kw) return [];
  const field = logSearchField.value;
  const hit = (title: string, subtitle: string) => {
    const name = title.toLowerCase();
    const path = subtitle.toLowerCase();
    if (field === 'name') return name.includes(kw);
    if (field === 'desc') return path.includes(kw);
    return name.includes(kw) || path.includes(kw);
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
  walk(buildLogsTree(''));
  return out;
});

const onToolTreeSelect = (_keys: (string | number)[], info: any) => {
  const node = info?.node?.dataRef ?? info?.node ?? {};
  if (node.type === 'tool' && node.toolId) {
    selectedToolKey.value = String(node.key ?? `tool:${node.toolId}`);
    const tool = allTools.value.find((item) => item.id === node.toolId);
    if (tool) openDetail(tool);
    return;
  }
  const key = String(node.key ?? '');
  if (key) toggleFolder(key);
};

const onLogTreeSelect = (_keys: (string | number)[], info: any) => {
  const node = info?.node?.dataRef ?? info?.node ?? {};
  const key = String(node.key ?? '');
  if (node.type === 'tool' && node.toolName) {
    logSelection.value = { key, kind: 'tool', toolName: node.toolName };
    return;
  }
  if (key === 'all') {
    logSelection.value = { key: 'all', kind: 'all' };
    logExpandedKeys.value = ['all'];
    return;
  }
  const wasSelected = logSelection.value?.kind === 'folder' && logSelection.value.path === key;
  const isExpanded = logExpandedKeys.value.includes(key);
  logSelection.value = { key, kind: 'folder', path: key };
  if (wasSelected && isExpanded) {
    logExpandedKeys.value = logExpandedKeys.value.filter((item) => String(item) !== key);
    return;
  }
  const keys: string[] = [];
  let cursor = key;
  while (cursor.includes('/')) {
    cursor = parentPathOf(cursor);
    keys.push(cursor);
  }
  logExpandedKeys.value = Array.from(new Set([...logExpandedKeys.value, 'all', key, ...keys]));
};

/** 点击扁平搜索结果 —— 工具直接查看日志，文件夹清空搜索后进入 */
const onToolSearchResultClick = (item: any) => {
  if (item.type === 'tool') {
    selectedToolKey.value = String(item.key ?? `tool:${item.toolId}`);
    const tool = allTools.value.find((row) => row.id === item.toolId);
    if (tool) openDetail(tool);
    return;
  }
  const path = String(item.key ?? '');
  if (!path) return;
  keyword.value = '';
  nextTick(() => selectFolder(path));
};

const onLogSearchResultClick = (item: any) => {
  const key = String(item.key ?? '');
  if (item.type === 'tool') {
    logSelection.value = { key, kind: 'tool', toolName: item.toolName };
    return;
  }
  if (!key) return;
  logKeyword.value = '';
  nextTick(() => {
    logSelection.value = { key, kind: 'folder', path: key };
    const keys: string[] = [];
    let cursor = key;
    while (cursor.includes('/')) {
      cursor = parentPathOf(cursor);
      keys.push(cursor);
    }
    logExpandedKeys.value = Array.from(new Set([...logExpandedKeys.value, 'all', key, ...keys]));
  });
};

const selectAllLogs = () => {
  logSelection.value = { key: 'all', kind: 'all' };
  logExpandedKeys.value = ['all'];
};

const filteredLogs = computed(() => {
  const selection = logSelection.value;
  const names =
    selection.kind === 'all'
      ? null
      : selection.kind === 'tool'
        ? new Set([selection.toolName])
        : new Set(
            allTools.value
              .filter(
                (tool) => tool.folder === selection.path || (tool.folder || '').startsWith(`${selection.path}/`),
              )
              .map((tool) => tool.toolName),
          );
  const result = logs.value.filter(
    (log) =>
      (!names || names.has(log.toolName)) &&
      (logStatusFilter.value === 'all' || log.status === logStatusFilter.value),
  );
  if (logSortMode.value === 'created') return [...result].sort((a, b) => byText(b.createdAt, a.createdAt));
  if (logSortMode.value === 'name') return [...result].sort((a, b) => byText(a.toolName, b.toolName));
  return result;
});
</script>

<style scoped>
/* spec168：工具编辑器（复用 SQL 数据表编辑页模板） */
.lp-mcpSwitchRow {
  display: flex;
  align-items: center;
  gap: 10px;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.75);
}

.lp-mcpEndpoint {
  padding: 8px;
  background: #fafbfc;
  border: 1px solid #eee;
  border-radius: 6px;
  font-family: Consolas, monospace;
  font-size: 12px;
  color: rgba(26, 26, 26, 0.75);
  word-break: break-all;
}

.lp-mcpResult {
  flex: 1;
  min-height: 0;
  margin: 0;
  padding: 12px 16px;
  overflow: auto;
  font-family: Consolas, monospace;
  font-size: 12px;
  line-height: 1.6;
  color: rgba(26, 26, 26, 0.85);
  white-space: pre-wrap;
  word-break: break-word;
}

.lp-mcpSystemTip {
  padding: 16px;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.45);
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
}

.lp-mcpFullscreenResult {
  flex: 1;
  min-height: 0;
  margin: 0;
  padding: 16px;
  overflow: auto;
  font-family: Consolas, monospace;
  font-size: 13px;
  line-height: 1.7;
  color: rgba(26, 26, 26, 0.85);
  white-space: pre-wrap;
  word-break: break-word;
}
</style>
