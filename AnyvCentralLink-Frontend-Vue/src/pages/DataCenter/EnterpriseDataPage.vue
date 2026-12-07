<template>
  <!-- 数据集编辑器 -->
  <div v-if="view.kind === 'editor'" class="lp-editor">
    <header class="lp-editorHeader">
      <div class="lp-editorTitleWrap">
        <span class="lp-editorTitle">{{ editorTitle }}</span>
        <span class="lp-editorTag">{{ editing ? '已保存' : '待保存' }}</span>
        <span class="lp-editorHistory" title="历史记录"><HistoryOutlined /></span>
      </div>
      <div class="lp-editorActions">
        <a-button @click="closeEditor">关闭</a-button>
        <a-button type="primary" :loading="saving" @click="save">保存</a-button>
      </div>
    </header>

    <div v-if="view.type === 'sql'" class="lp-editorBody">
      <aside class="lp-editorLeft lp-sqlForm">
        <label class="lp-formLabel"><span class="lp-required">*</span>数据表名</label>
        <a-input v-model:value="name" placeholder="新建数据表" />

        <label class="lp-formLabel"><span class="lp-required">*</span>来源数据库</label>
        <a-select
          :value="connectionId || undefined"
          style="width: 100%"
          placeholder="请选择数据库"
          :options="connectionOptions"
          @change="(value) => (connectionId = String(value))"
        />
      </aside>

      <section class="lp-editorMain lp-sqlMain">
        <div class="lp-previewPanel" :style="previewPanelStyle">
          <div class="lp-previewHeader">
            <span>数据预览</span>
            <span class="lp-previewEye" title="执行SQL" @click="runSql"><EyeOutlined /></span>
          </div>
          <div class="lp-previewBody">
            <EmptyBlock v-if="previewError" :text="`查询失败：${previewError}`" />
            <a-table
              v-else
              class="lp-table"
              size="small"
              :row-key="(_record, index) => String(index)"
              :loading="running || uploading"
              :columns="editorPreviewColumns"
              :data-source="preview?.rows ?? []"
              :pagination="false"
              :scroll="{ x: 'max-content', y: 150 }"
            >
              <template #emptyText><EmptyBlock text="暂无数据" /></template>
            </a-table>
          </div>
        </div>

        <div class="lp-splitBar" title="拖动调整数据预览与 SQL 语句的高度" @pointerdown="onSplitDown">
          <span class="lp-splitBarGrip" />
        </div>

        <div class="lp-sqlPanel">
          <div class="lp-sqlHeader">
            <span>SQL语句</span>
            <div class="lp-sqlButtons">
              <span class="lp-sqlIconBtn" title="SQL 设置"><SettingOutlined style="font-size: 13px" /></span>
              <a-button type="primary" :loading="running" @click="runSql">执行SQL</a-button>
              <span class="lp-sqlIconBtn lp-sqlReload" title="重新执行" @click="runSql">
                <RobotOutlined style="font-size: 14px" />
              </span>
            </div>
          </div>
          <div class="lp-sqlEditor">
            <span class="lp-sqlDrag" title="拖动调整高度">⠿</span>
            <div class="lp-sqlLineNo">1</div>
            <textarea v-model="sqlText" class="lp-sqlTextarea" spellcheck="false" />
          </div>
        </div>
      </section>
    </div>

    <div v-if="view.type === 'excel'" class="lp-editorBody">
      <aside class="lp-editorLeft lp-excelLeft">
        <label class="lp-formLabel"><span class="lp-required">*</span>数据表名</label>
        <a-input v-model:value="name" placeholder="默认与文件名一致" />

        <label class="lp-formLabel"><span class="lp-required">*</span>来源文件</label>
        <a-upload accept=".xlsx,.xls,.csv" :show-upload-list="false" :before-upload="beforeExcelUpload">
          <a-button type="primary" style="width: 100%">
            <template #icon><CloudUploadOutlined /></template>
            {{ excel || editing?.storagePath ? '重新上传数据' : '上传数据' }}
          </a-button>
        </a-upload>
        <div class="lp-excelFileList">
          <div v-if="excel || editing?.storagePath" class="lp-excelFileItem">
            <FileExcelOutlined style="color: #52c41a" />
            <span :title="excel?.storagePath || editing?.name">{{ excel?.storagePath || editing?.name }}</span>
          </div>
          <div v-else class="lp-excelEmpty">
            <CloudUploadOutlined style="font-size: 28px; color: rgba(26, 26, 26, 0.2)" />
            <span>支持 xlsx / xls / csv</span>
          </div>
        </div>
      </aside>

      <section class="lp-editorMain lp-excelMain">
        <div class="lp-previewPanel lp-excelPreviewPanel">
          <div class="lp-previewHeader">
            <span>数据预览</span>
            <span v-if="preview" class="lp-previewMeta">共 {{ preview.total ?? 0 }} 行</span>
          </div>
          <div class="lp-previewBody">
            <EmptyBlock v-if="previewError" :text="`读取失败：${previewError}`" />
            <a-table
              v-else
              class="lp-table"
              size="small"
              :row-key="(_record, index) => String(index)"
              :loading="running || uploading"
              :columns="editorPreviewColumns"
              :data-source="preview?.rows ?? []"
              :pagination="false"
              :scroll="{ x: 'max-content', y: 'calc(100% - 20px)' }"
            >
              <template #emptyText><EmptyBlock text="暂无数据，请上传 Excel 文件后预览" /></template>
            </a-table>
          </div>
        </div>
      </section>
    </div>
  </div>

  <!-- 列表 -->
  <PageShell v-else title="企业数据">
    <template #actions>
      <a-button @click="openEditor('excel')">
        <template #icon><CloudUploadOutlined /></template>
        导入 Excel
      </a-button>
    </template>

    <div class="lp-resource">
      <LeftCollapseToggle />
      <!-- 左侧目录树 -->
      <div class="lp-resourceLeft">
        <div class="lp-leftBtns">
          <a-button class="lp-btnFolder" @click="createFolder()">
            <template #icon><FolderFilled style="color: #fab007" /></template>
            新建文件夹
          </a-button>
          <a-dropdown trigger="click">
            <a-button type="primary" class="lp-btnDataset">
              <DatasetCubeIcon />
              <span>新建数据集</span>
              <DownOutlined style="margin-left: auto; font-size: 10px" />
            </a-button>
            <template #overlay>
              <a-menu @click="(info) => openCreate(String(info.key))">
                <a-menu-item v-for="item in DATASET_TYPES" :key="item.value">
                  <template #icon>
                    <DatasetTypeIcon :color="DATASET_MENU_META[item.value].color" :label="DATASET_MENU_META[item.value].label" />
                  </template>
                  {{ item.label }}
                </a-menu-item>
              </a-menu>
            </template>
          </a-dropdown>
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
            class="lp-searchInput"
            :value="treeKeyword"
            placeholder="搜索全部"
            allow-clear
            @update:value="(v) => (treeKeyword = String(v))"
          />
          <a-dropdown v-model:open="filterOpen" trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
            <FilterOutlined :class="['lp-searchSuffix', sortMode !== 'default' || typeFilter !== 'all' ? 'is-active' : '']" />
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
                  v-for="option in typeOptions"
                  :key="option.value"
                  :class="['lp-filterOption', typeFilter === option.value ? 'is-active' : '']"
                  @click="setTypeFilter(option.value)"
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
                <HomeFilled v-if="item.type === 'root'" class="lp-homeIcon" style="font-size: 14px" />
                <FolderFilled v-else-if="item.type === 'folder'" style="color: #fab007; font-size: 15px" />
                <DatasetTypeIcon
                  v-else-if="item.dataType === 'EXCEL数据表'"
                  color="#42BB49"
                  label="XL"
                />
                <TableTreeIcon v-else />
              </span>
              <span class="lp-searchResultText">
                <span class="lp-searchResultName" :title="item.title">
                  <span
                    v-for="(part, index) in highlightParts(item.title)"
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
                      <a-menu-item v-for="type in DATASET_TYPES" :key="type.value">{{ type.label }}</a-menu-item>
                    </a-menu>
                  </template>
                </a-dropdown>
                <a-dropdown trigger="click" placement="bottomRight" :overlay-style="{ zIndex: 2100 }">
                  <span class="lp-treeAction"><MoreOutlined style="font-size: 12px" /></span>
                  <template #overlay>
                    <a-menu @click="(info) => onSearchMenu(info, item)">
                      <template v-if="item.type === 'table'">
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
                      </template>
                      <template v-else>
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
                      </template>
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
            :selected-keys="selectedTreeKeys"
            :expanded-keys="expandedKeys"
            @expand="onExpand"
            @select="onTreeSelect"
          >
            <template #title="node">
              <span :class="['lp-treeNode', node.type === 'table' ? 'lp-treeNodeLeaf' : '']">
                <span class="lp-treeIconSlot">
                  <HomeFilled v-if="node.type === 'root'" class="lp-homeIcon" style="font-size: 14px" />
                  <TableTreeIcon v-else-if="node.type === 'table' && node.dataType !== 'EXCEL数据表'" />
                  <DatasetTypeIcon v-else-if="node.type === 'table'" color="#42BB49" label="XL" />
                  <FolderTreeIcon v-else />
                </span>
                <span class="lp-treeTextWrap">
                  <a-input
                    v-if="String(node.key) === renamingPath"
                    ref="renameInputRef"
                    v-model:value="renameValue"
                    class="lp-renameInput"
                    size="small"
                    :bordered="false"
                    @click.stop
                    @press-enter="commitRename(String(node.key))"
                    @blur="commitRename(String(node.key))"
                    @keydown="onRenameKeydown"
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
                <span v-if="String(node.key) !== renamingPath" class="lp-treeActions" @click.stop>
                  <a-dropdown v-if="node.type !== 'table'" trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
                    <span class="lp-treeAction" title="新建"><PlusOutlined style="font-size: 11px" /></span>
                    <template #overlay>
                      <a-menu @click="(info) => onPlusMenu(info, node)">
                        <a-menu-item key="folder">新建文件夹</a-menu-item>
                        <a-menu-item v-for="type in DATASET_TYPES" :key="type.value">{{ type.label }}</a-menu-item>
                      </a-menu>
                    </template>
                  </a-dropdown>
                  <a-dropdown v-if="node.type !== 'root'" trigger="click" placement="bottomRight" :overlay-style="{ zIndex: 2100 }">
                    <span class="lp-treeAction"><MoreOutlined style="font-size: 12px" /></span>
                    <template #overlay>
                      <a-menu @click="(info) => onTreeMenu(info, node)">
                        <template v-if="node.type === 'table'">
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
                        </template>
                        <template v-else>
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
                        </template>
                      </a-menu>
                    </template>
                  </a-dropdown>
                </span>
              </span>
            </template>
          </a-tree>
        </div>
      </div>

      <!-- 右侧列表 -->
      <div class="lp-resourceRight">
        <template v-if="previewTable">
          <div class="lp-crumb">
            <span class="lp-link" @click="previewTable = null">全部企业数据</span>
            <span style="margin: 0 4px">/</span>
            <span style="color: var(--lp-text-secondary)">{{ previewTable.folder || '根目录' }}</span>
            <span style="margin: 0 4px">/</span>
            <span>{{ previewTable.name }}</span>
          </div>
          <div class="lp-rightHeader">
            <div class="lp-resTitleRow">
              <span class="lp-resTitle">
                <TableTreeIcon />
                {{ previewTable.name }}
              </span>
              <span class="lp-resMeta">
                <span>{{ previewTable.dataType }}</span>
                <span>字段 {{ previewData?.columns.length ?? previewTable.fieldCount }} 个</span>
                <span>数据 {{ previewData?.total ?? previewTable.rowCount }} 行</span>
              </span>
            </div>
            <div class="lp-rightHeaderRight">
              <a-button @click="previewTable = null">返回列表</a-button>
              <a-button type="primary" @click="openEditor(editorTypeOf(previewTable), previewTable)">编辑</a-button>
            </div>
          </div>
          <a-tabs class="lp-previewTabs" :active-key="previewTab" @change="(key) => (previewTab = String(key))">
            <a-tab-pane key="preview" tab="数据预览" />
            <a-tab-pane key="fields" tab="数据字段" />
            <a-tab-pane key="update" tab="数据更新" />
          </a-tabs>
          <div class="lp-tableWrap">
            <template v-if="previewTab === 'preview'">
              <EmptyBlock v-if="previewError" :text="`数据加载失败：${previewError}`" />
              <a-table
                v-else
                class="lp-table"
                size="small"
                :row-key="(_record, index) => String(index)"
                :loading="previewLoading"
                :columns="previewColumns"
                :data-source="previewData?.rows ?? []"
                :pagination="false"
                :scroll="{ x: 'max-content', y: 'calc(100vh - 330px)' }"
              >
                <template #emptyText>
                  <EmptyBlock
                    :text="previewData?.message || '暂无数据（SQL 数据表请先执行一次查询，EXCEL 数据表请重新上传文件）'"
                  />
                </template>
              </a-table>
            </template>

            <a-table
              v-if="previewTab === 'fields'"
              class="lp-table"
              size="small"
              row-key="name"
              :loading="previewLoading"
              :columns="fieldColumns"
              :data-source="previewData?.columns ?? []"
              :pagination="false"
              :scroll="{ y: 'calc(100vh - 330px)' }"
            >
              <template #emptyText><EmptyBlock text="暂无字段信息" /></template>
            </a-table>

            <div
              v-if="previewTab === 'update'"
              style="display: flex; align-items: center; gap: 12px; padding: 16px 4px"
            >
              <span style="color: var(--lp-text-secondary); font-size: 13px">
                同步方式：同步增量（统一规则，无需选择）
              </span>
              <a-button :loading="previewLoading" @click="previewReloadKey += 1">更新数据</a-button>
              <a-button @click="openEditor(editorTypeOf(previewTable), previewTable)">修改</a-button>
            </div>
          </div>
        </template>

        <template v-else>
          <div class="lp-crumb">
            <span class="lp-link" @click="selectFolder('all')">全部企业数据</span>
            <span v-for="(seg, index) in breadcrumb" :key="breadcrumbPath(index)">
              <span style="margin: 0 4px">/</span>
              <span class="lp-link" @click="selectFolder(breadcrumbPath(index))">{{ seg }}</span>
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
              <span>数据表 {{ meta.tables }} 个</span>
            </span>
            <div v-if="!isRoot" class="lp-rightHeaderRight">
              <!-- spec112：与左栏「新建文件夹 / 新建数据集」保持同样的样式与事件 -->
              <div class="lp-leftBtns lp-rightBtns">
                <a-button class="lp-btnFolder" @click="createFolder(selectedFolder)">
                  <template #icon><FolderFilled style="color: #fab007" /></template>
                  新建文件夹
                </a-button>
                <a-dropdown trigger="click">
                  <a-button type="primary" class="lp-btnDataset">
                    <DatasetCubeIcon />
                    <span>新建数据集</span>
                    <DownOutlined style="margin-left: auto; font-size: 10px" />
                  </a-button>
                  <template #overlay>
                    <a-menu @click="(info) => openCreate(String(info.key))">
                      <a-menu-item v-for="item in DATASET_TYPES" :key="item.value">
                        <template #icon>
                          <DatasetTypeIcon
                            :color="DATASET_MENU_META[item.value].color"
                            :label="DATASET_MENU_META[item.value].label"
                          />
                        </template>
                        {{ item.label }}
                      </a-menu-item>
                    </a-menu>
                  </template>
                </a-dropdown>
              </div>
            </div>
          </div>

          <template v-if="isRoot">
            <FilterBar>
              <span class="lp-filterLabel">名称:</span>
              <a-input
                v-model:value="keyword"
                placeholder="请输入名称"
                allow-clear
                style="width: 124px"
                @change="page = 1"
              />
              <span class="lp-filterLabel">类型:</span>
              <a-select v-model:value="typeFilter" style="width: 150px" :options="typeOptions" @change="page = 1" />
              <span class="lp-filterLabel">创建用户:</span>
              <a-select v-model:value="creatorFilter" style="width: 150px" :options="creatorOptions" @change="page = 1" />
              <!-- spec112：从「查询」开始整体靠右（整组包在右对齐容器里，窄屏也不会拆散） -->
              <div class="lp-filterActions">
                <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
                <a-button type="text" style="padding-inline: 8px" @click="resetFilters">重置</a-button>
                <button type="button" class="lp-iconBtn" @click="reload">⟳ 刷新</button>
                <DensitySeg v-model:value="density" />
                <ColumnSetting v-model="columnVisible" :options="COLUMN_OPTIONS" />
              </div>
            </FilterBar>

            <div v-if="selectedRowKeys.length > 0" class="lp-batchBar">
              <span>已选 {{ selectedRowKeys.length }} 项</span>
              <a-button size="small" danger @click="batchDelete">批量删除</a-button>
              <a-button size="small" @click="selectedRowKeys = []">取消</a-button>
            </div>

            <div ref="tableWrapRef" class="lp-tableWrap">
              <a-table
                class="lp-table"
                row-key="id"
                :size="size"
                :columns="visibleColumns"
                :data-source="pageRows"
                :pagination="false"
                :loading="loading"
                :custom-row="rowClick"
                :scroll="{ x: tableScrollX, y: tableBodyHeight }"
                :row-selection="rowSelection"
              >
                <template #emptyText><EmptyBlock text="暂无数据" /></template>
              </a-table>
            </div>
            <TableFooter v-model:page="page" v-model:page-size="pageSize" :total="listTotal" />
          </template>

          <div v-else class="lp-folderBody">
            <div v-if="subFolderPaths.length > 0 || scopedTables.length > 0" class="lp-reportGrid">
              <div
                v-for="path in subFolderPaths"
                :key="path"
                class="lp-reportItemWrapper"
                :title="leafName(path)"
                @click="selectFolder(path)"
              >
                <div class="lp-reportItem">
                  <img class="lp-reportIcon" src="/live/folder.png" alt="folder" />
                  <div class="lp-reportName">{{ leafName(path) }}</div>
                </div>
                <span class="lp-reportDots" @click.stop>
                  <a-dropdown trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
                    <MoreOutlined style="font-size: 16px" />
                    <template #overlay>
                      <a-menu @click="(info) => onReportFolderMenu(info, path)">
                        <a-menu-item key="rename">
                          <template #icon><EditOutlined style="font-size: 16px" /></template>
                          重命名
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

              <a-divider
                v-if="subFolderPaths.length > 0 && scopedTables.length > 0"
                class="lp-reportDivider"
                style="grid-column: 1 / -1"
              />

              <div
                v-for="record in scopedTables"
                :key="record.id"
                class="lp-reportItemWrapper"
                :title="record.name"
                @click="openPreview(record)"
              >
                <div class="lp-reportItem">
                  <TableCardIcon :type="record.dataType" />
                  <div class="lp-reportName">{{ record.name }}</div>
                </div>
                <span class="lp-reportDots" @click.stop>
                  <a-dropdown trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
                    <MoreOutlined style="font-size: 16px" />
                    <template #overlay>
                      <a-menu @click="(info) => onReportTableMenu(info, record)">
                        <a-menu-item key="delete" danger>删除</a-menu-item>
                      </a-menu>
                    </template>
                  </a-dropdown>
                </span>
              </div>
            </div>
            <EmptyBlock v-if="subFolderPaths.length === 0 && scopedTables.length === 0" text="暂无数据" />
          </div>
        </template>
      </div>
    </div>

    <!-- 移动文件夹（对齐线上） -->
    <a-modal
      class="lp-moveModal"
      :width="540"
      :title="moveTable ? `将数据表【${moveTable.name}】移动到` : moveTarget ? `将文件夹【${leafName(moveTarget)}】移动到` : '移动到'"
      :open="Boolean(moveTarget || moveTable)"
      ok-text="确定"
      cancel-text="取消"
      @cancel="
        () => {
          moveTarget = null;
          moveTable = null;
        }
      "
      @ok="submitMove"
    >
      <a-input
        v-model:value="moveKeyword"
        class="lp-moveSearch"
        placeholder="搜索"
        allow-clear
        style="margin-top: 4px; margin-bottom: 8px"
      >
        <template #prefix><SearchOutlined style="color: rgba(26, 26, 26, 0.45)" /></template>
      </a-input>
      <div class="lp-moveList">
        <div :class="['lp-moveItem', moveTo === '' ? 'is-active' : '']" @click="moveTo = ''">
          <HomeFilled class="lp-moveHome" />
          <span class="lp-moveName">全部企业数据</span>
        </div>
        <div
          v-for="path in moveFolderOptions"
          :key="path"
          :class="['lp-moveItem', moveTo === path ? 'is-active' : '']"
          @click="moveTo = path"
        >
          <FolderTreeIcon :size="14" />
          <span class="lp-moveName" :title="path">{{ leafName(path) }}</span>
        </div>
      </div>
    </a-modal>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { Modal, message } from 'ant-design-vue';
import {
  CloudUploadOutlined,
  DatabaseOutlined,
  DeleteOutlined,
  DownOutlined,
  EditOutlined,
  EyeOutlined,
  FileExcelOutlined,
  FilterOutlined,
  FolderFilled,
  FolderOpenOutlined,
  HomeFilled,
  HistoryOutlined,
  MoreOutlined,
  PlusOutlined,
  ReloadOutlined,
  RobotOutlined,
  SearchOutlined,
  SettingOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import LeftCollapseToggle from '../../components/live/LeftCollapseToggle.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import ColumnSetting, { type ColumnSettingOption } from '../../components/live/ColumnSetting.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import {
  connectionApi,
  folderApi,
  tableApi,
  type DataFolderItem,
  type DataTableItem,
  type ExcelImportResult,
  type TablePreview,
} from '../../api';

/** 企业数据只承载 SQL / EXCEL 数据表；数据库表统一在「数据源数据」接入 */
const DATASET_TYPES = [
  { label: 'SQL数据表', value: 'SQL数据表' },
  { label: 'EXCEL数据表', value: 'EXCEL数据表' },
];

const TYPE_OPTIONS = [
  // spec112：企业数据页不承载「数据库表」（那类统一在「数据源数据」接入），类型筛选里不出现该选项
  { label: 'SQL数据表', value: 'SQL数据表' },
  { label: 'EXCEL数据表', value: 'EXCEL数据表' },
];

/** 左栏筛选漏斗：排序方式（spec73） */
const SORT_OPTIONS = [
  { label: '默认', value: 'default' },
  { label: '按创建时间排序', value: 'created' },
  { label: '按编辑时间排序', value: 'updated' },
  { label: '按名称排序', value: 'name' },
];

const DATASET_MENU_META: Record<string, { color: string; label: string }> = {
  数据库表: { color: '#13A8A8', label: 'DB' },
  SQL数据表: { color: '#247FFF', label: 'SQL' },
  EXCEL数据表: { color: '#42BB49', label: 'XL' },
};

const TYPE_BASE_PATH =
  'M13.1465 4.48104H10.094V1.42847L13.1465 4.48104ZM9.71054 4.85704V1.42847H2.84597V7.43018H13.1391V4.85704H9.71054ZM1.14282 8.29304V14.2948H14.8571V8.29304H1.14282Z';

/** 线上「新建数据集」按钮左侧方块图标 */
const CUBE_PATH = 'M12.6875 3.56104C13.497 3.09374 14.503 3.09366 15.3125 3.56104L22.3838 7.64404C23.1934 8.11148 23.6963 8.98268 23.6963 9.91748V18.0825C23.6963 19.0173 23.1934 19.8885 22.3838 20.356L15.3125 24.439C14.9078 24.6726 14.4538 24.7895 14 24.7896C13.5462 24.7896 13.0923 24.6726 12.6875 24.439L5.61523 20.356C4.80593 19.8885 4.30371 19.0172 4.30371 18.0825V9.91748C4.30371 8.98281 4.80591 8.11154 5.61523 7.64404L12.6875 3.56104ZM20.9902 10.104C20.6428 9.50271 19.8739 9.29677 19.2725 9.64404C18.8792 9.87114 18.6546 10.2787 18.6436 10.7017L14 13.3823L9.35645 10.7017C9.34537 10.2787 9.12085 9.87113 8.72754 9.64404C8.12605 9.29696 7.35709 9.50266 7.00977 10.104C6.66246 10.7055 6.86828 11.4754 7.46973 11.8228C7.86297 12.0498 8.32835 12.0402 8.7002 11.8384L13.3438 14.519V19.5894C12.983 19.8104 12.7422 20.2085 12.7422 20.6626C12.7422 21.3572 13.3054 21.9203 14 21.9204C14.6947 21.9204 15.2578 21.3573 15.2578 20.6626C15.2578 20.2085 15.017 19.8104 14.6562 19.5894V14.519L19.2998 11.8384C19.6717 12.0403 20.137 12.0498 20.5303 11.8228C21.1319 11.4754 21.3376 10.7056 20.9902 10.104Z';

/** 线上目录树中的数据表图标（蓝底 SQL）里的白色 SQL 字样 */
const SQL_TEXT_PATH = 'M8.44238 9.77783C8.89038 9.77785 9.24396 9.9321 9.50293 10.2452C9.74958 10.5407 9.87271 10.9336 9.87272 11.4188C9.87272 11.8908 9.75397 12.2749 9.52376 12.566C9.63059 12.7159 9.74116 12.8749 9.84798 13.0424L9.53613 13.3334C9.42514 13.1613 9.31815 12.998 9.21126 12.848C8.99751 12.9803 8.73834 13.0507 8.44238 13.0507C7.9902 13.0507 7.63671 12.8921 7.38184 12.5834C7.13518 12.2834 7.01595 11.8952 7.01595 11.4188C7.01596 10.938 7.1352 10.55 7.38184 10.2501C7.63672 9.93244 7.99017 9.77783 8.44238 9.77783ZM5.57389 9.77783C5.89864 9.77787 6.15388 9.85181 6.33561 10.0042C6.52894 10.1654 6.64118 10.418 6.66829 10.7577H6.21973C6.18104 10.5661 6.10735 10.4265 6.00684 10.3438C5.90628 10.2568 5.75147 10.2181 5.55046 10.2181C5.37642 10.2181 5.24484 10.2441 5.15202 10.3007C5.03608 10.3661 4.9821 10.4749 4.9821 10.623C4.98211 10.7536 5.04397 10.8626 5.17546 10.941C5.23359 10.9759 5.39242 11.0413 5.64746 11.1327C6.02222 11.2633 6.26177 11.3679 6.37012 11.4376C6.6099 11.5987 6.73014 11.8209 6.73014 12.1084C6.73014 12.3872 6.63316 12.6097 6.43978 12.7709C6.24643 12.9276 5.97187 13.0105 5.62012 13.0105C5.2798 13.0105 5.01275 12.9363 4.82324 12.7882C4.59119 12.6053 4.46367 12.3173 4.44434 11.9209H4.8929C4.92384 12.1561 4.99762 12.3262 5.11751 12.4264C5.22581 12.5135 5.39204 12.5612 5.62012 12.5612C5.82121 12.5612 5.98392 12.522 6.09994 12.448C6.21575 12.3696 6.27766 12.2695 6.27767 12.1389C6.27767 11.9734 6.18873 11.8424 6.01855 11.7466C5.96441 11.7161 5.7863 11.647 5.48079 11.5424C5.1405 11.4205 4.92793 11.3329 4.84668 11.2806C4.63399 11.1369 4.52965 10.9279 4.52962 10.6535C4.52962 10.3791 4.63002 10.161 4.83887 10.0042C5.03223 9.8518 5.27614 9.77783 5.57389 9.77783ZM10.9066 12.5577H12.4443V13.0105H10.4443V9.77783H10.9066V12.5577ZM8.44238 10.232C8.13817 10.232 7.9039 10.3427 7.73535 10.5632C7.57505 10.775 7.49708 11.0571 7.49707 11.4188C7.49707 11.7761 7.57502 12.0584 7.73535 12.2702C7.89979 12.4863 8.13819 12.5966 8.44238 12.5966C8.63557 12.5966 8.80002 12.5526 8.93978 12.4688C8.79179 12.2747 8.65226 12.1024 8.5166 11.948L8.7959 11.657C8.93978 11.8202 9.08386 11.9923 9.22363 12.1688C9.33048 11.9747 9.3877 11.7231 9.3877 11.4188C9.38769 10.5483 9.30583 10.2569 9.14551 10.5452C8.98108 10.3335 8.74655 10.232 8.44238 10.232Z';

const DatasetTypeIcon = (props: { color: string; label: string }) =>
  h(
    'svg',
    {
      width: 16,
      height: 16,
      viewBox: '0 0 16 16',
      fill: 'none',
      xmlns: 'http://www.w3.org/2000/svg',
      style: { width: '16px', height: '16px' },
    },
    [
      h('path', { d: TYPE_BASE_PATH, fill: props.color }),
      h(
        'text',
        {
          x: 8,
          y: 12.4,
          fill: '#fff',
          'font-family': 'Arial, sans-serif',
          'font-size': 3.2,
          'font-weight': 700,
          'text-anchor': 'middle',
        },
        props.label,
      ),
    ],
  );

const DatasetCubeIcon = () =>
  h(
    'svg',
    {
      width: 14,
      height: 14,
      viewBox: '0 0 28 28',
      fill: 'none',
      xmlns: 'http://www.w3.org/2000/svg',
      style: { opacity: 0.5 },
    },
    [h('path', { d: CUBE_PATH, fill: 'currentColor' })],
  );

/** 线上目录树中的文件夹图标（两段黄色） */
const FolderTreeIcon = (props: { size?: number }) =>
  h(
    'svg',
    {
      width: props.size ?? 16,
      height: props.size ?? 16,
      viewBox: '0 0 16 16',
      fill: 'none',
      xmlns: 'http://www.w3.org/2000/svg',
    },
    [
      h('path', {
        d: 'M12.6687 4.00313H7.86562L7.28125 2.54375C7.1875 2.30938 6.96094 2.15625 6.70937 2.15625H3.43281C2.4125 2.15625 1.58594 2.98281 1.58594 4.00313V8.3125C1.58594 8.39375 1.61875 8.47188 1.67656 8.52969C1.73438 8.5875 1.8125 8.62031 1.89375 8.62031H14.2078C14.2891 8.62031 14.3672 8.5875 14.425 8.52969C14.4828 8.47188 14.5156 8.39375 14.5156 8.3125V5.85C14.5156 4.82969 13.6891 4.00313 12.6687 4.00313ZM13.0156 6.56562C13.0156 7.0375 12.6297 7.42187 12.1594 7.42187H3.87188C3.4 7.42187 3.01562 7.03594 3.01562 6.56562V6.06094C3.01562 5.58906 3.40156 5.20469 3.87188 5.20469H12.1578C12.6297 5.20469 13.0141 5.59062 13.0141 6.06094V6.56562H13.0156Z',
        fill: '#FEC833',
      }),
      h('path', {
        d: 'M2.81719 6.4126H13.2844C13.6109 6.4126 13.9234 6.54229 14.1547 6.77354C14.3859 7.00479 14.5156 7.31729 14.5156 7.64385V11.9532C14.5156 12.9735 13.6891 13.8001 12.6687 13.8001H3.43281C2.4125 13.8001 1.58594 12.9735 1.58594 11.9532V7.64385C1.58594 6.96416 2.1375 6.4126 2.81719 6.4126Z',
        fill: '#FAB007',
      }),
    ],
  );

/** 线上目录树中的数据表图标（蓝底 SQL） */
const TableTreeIcon = () =>
  h(
    'svg',
    { width: 16, height: 16, viewBox: '0 0 16 16', fill: 'none', xmlns: 'http://www.w3.org/2000/svg' },
    [
      h('path', { d: TYPE_BASE_PATH, fill: '#247FFF' }),
      h('path', { d: SQL_TEXT_PATH, fill: 'white', stroke: 'white', 'stroke-width': 0.2 }),
    ],
  );

/** 表格卡片图标 */
const TableCardIcon = (props: { type?: string }) => {
  if (props.type === 'SQL数据表' || !props.type) {
    return h('img', { class: 'lp-reportIcon', src: '/live/table-sql.png', alt: '' });
  }
  if (props.type === 'EXCEL数据表') {
    return h('span', { class: 'lp-reportIcon lp-reportIconExcel' }, [h(FileExcelOutlined)]);
  }
  return h('span', { class: 'lp-reportIcon lp-reportIconDb' }, [h(DatabaseOutlined)]);
};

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

/** 预览数据统一走后端真实接口，前端不再构造假数据 */
type EditorType = 'sql' | 'excel';

const folderItems = ref<DataFolderItem[]>([]);
const tables = ref<DataTableItem[]>([]);
const listRows = ref<DataTableItem[]>([]);
const listTotal = ref(0);
const loading = ref(false);
const reloadKey = ref(0);

const view = ref<{ kind: 'list' | 'editor'; type?: EditorType; tableId?: string }>({ kind: 'list' });
const previewTable = ref<DataTableItem | null>(null);
const selectedFolder = ref('all');
const expandedKeys = ref<(string | number)[]>(['all']);
const treeKeyword = ref('');
const keyword = ref('');
const typeFilter = ref('all');
const sortMode = ref('default');
const filterOpen = ref(false);
const creatorFilter = ref('all');
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);
const selectedRowKeys = ref<(string | number)[]>([]);

const renamingPath = ref<string | null>(null);
const renameValue = ref('');
const renameDone = ref(false);
const renameInputRef = ref<any>(null);
const moveTarget = ref<string | null>(null);
const moveTable = ref<DataTableItem | null>(null);
const moveTo = ref('');
const moveKeyword = ref('');

/* ---------------- 表格高度测量（分页条固定在底部、滚动条加粗） ---------------- */

/** 表格容器：用于测量可视高度，让表格 body 高度自适应，滚动条落在分页条正上方 */
const tableWrapRef = ref<HTMLElement | null>(null);
const tableBodyHeight = ref(360);

/** 横向滚动条预留高度（滚动条加粗后约 14px） */
const TABLE_SCROLLBAR = 16;

const measureTableHeight = () => {
  const wrap = tableWrapRef.value;
  if (!wrap) return;
  const header = wrap.querySelector<HTMLElement>('.ant-table-header');
  const headerHeight = header ? header.offsetHeight : 40;
  const available = wrap.clientHeight - headerHeight - TABLE_SCROLLBAR;
  tableBodyHeight.value = Math.max(120, available);
};

let tableResizeObserver: ResizeObserver | null = null;

/** 表格容器出现/消失（根目录 ↔ 子目录 ↔ 编辑页）时重新绑定观察 */
watch(tableWrapRef, (el) => {
  tableResizeObserver?.disconnect();
  tableResizeObserver = null;
  if (el && typeof ResizeObserver !== 'undefined') {
    tableResizeObserver = new ResizeObserver(() => measureTableHeight());
    tableResizeObserver.observe(el);
    nextTick(() => measureTableHeight());
  } else {
    tableBodyHeight.value = 360;
  }
});

onUnmounted(() => {
  tableResizeObserver?.disconnect();
  tableResizeObserver = null;
});

/** 密度切换会改变表头高度，需要重新测量 */
watch(density, () => nextTick(() => measureTableHeight()));

/* ------------------------------ 列表数据 ------------------------------ */

/** 目录树与统计所需的全量数据（仅数据变更时拉取，翻页/筛选不再重复拉） */
const fetchTree = async () => {
  const [folderResult, allResult] = await Promise.all([
    folderApi.list(),
    tableApi.list({ page: 1, pageSize: 1000 }),
  ]);
  folderItems.value = folderResult;
  tables.value = allResult.list;
};

/** 右侧列表数据（翻页、关键词、目录变化时拉取） */
const fetchList = () =>
  selectedFolder.value === 'all'
    ? tableApi.list({ page: page.value, pageSize: pageSize.value, keyword: keyword.value || undefined })
    : tableApi.list({ page: 1, pageSize: 1000, folder: selectedFolder.value });

const load = async () => {
  loading.value = true;
  try {
    const [, listResult] = await Promise.all([fetchTree(), fetchList()]);
    listRows.value = listResult.list;
    listTotal.value = listResult.total;
  } catch (error) {
    message.error(`企业数据加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const loadList = async () => {
  loading.value = true;
  try {
    const listResult = await fetchList();
    listRows.value = listResult.list;
    listTotal.value = listResult.total;
  } catch (error) {
    message.error(`企业数据加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const reload = () => (reloadKey.value += 1);

onMounted(load);
watch(reloadKey, load);
watch([page, pageSize, selectedFolder], loadList);

/** 关键词防抖，避免每次按键都触发多接口请求与整棵树重算（spec73 卡顿优化） */
let keywordTimer: number | undefined;
watch(keyword, () => {
  window.clearTimeout(keywordTimer);
  keywordTimer = window.setTimeout(() => {
    if (page.value !== 1) page.value = 1;
    else void loadList();
  }, 300);
});

/** 文件夹路径 = 文件夹接口路径 ∪ 数据表所在路径（逐级补齐父目录） */
const folderPaths = computed(() => {
  const paths = new Set<string>();
  const addPath = (path: string) => {
    const parts = path.split('/').filter(Boolean);
    parts.forEach((_, index) => paths.add(parts.slice(0, index + 1).join('/')));
  };
  folderItems.value.forEach((item) => addPath(item.path));
  tables.value.forEach((table) => addPath(table.folder || ''));
  return Array.from(paths);
});
const folderTree = computed(() => buildFolderTree(folderPaths.value));

const creators = computed(() => Array.from(new Set(tables.value.map((t) => t.creatorLabel || 'admin'))));

const subFolderPaths = computed(() =>
  selectedFolder.value === 'all' ? [] : folderPaths.value.filter((p) => parentPathOf(p) === selectedFolder.value),
);

const scopedTables = computed(() => (selectedFolder.value === 'all' ? tables.value : listRows.value));

/** 按目录归类数据表（用于目录树叶子节点） */
const tablesByFolder = computed(() => {
  const map = new Map<string, DataTableItem[]>();
  tables.value.forEach((t) => {
    if (!map.has(t.folder)) map.set(t.folder, []);
    map.get(t.folder)!.push(t);
  });
  return map;
});

const pageRows = computed(() => {
  const rows = listRows.value.filter((t) => {
    const matchType = typeFilter.value === 'all' || t.dataType === typeFilter.value;
    const matchCreator = creatorFilter.value === 'all' || t.creatorLabel === creatorFilter.value;
    return matchType && matchCreator;
  });
  const byText = (a?: string, b?: string) => String(a ?? '').localeCompare(String(b ?? ''));
  if (sortMode.value === 'created') return [...rows].sort((a, b) => byText(b.createdAt, a.createdAt));
  if (sortMode.value === 'updated') return [...rows].sort((a, b) => byText(b.updatedAt, a.updatedAt));
  if (sortMode.value === 'name') return [...rows].sort((a, b) => byText(a.name, b.name));
  return rows;
});

const size = computed<'small' | 'middle' | 'large'>(() =>
  density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle',
);
const isRoot = computed(() => selectedFolder.value === 'all');
const currentName = computed(() => (isRoot.value ? '全部企业数据' : leafName(selectedFolder.value)));
const breadcrumb = computed(() => (isRoot.value ? [] : selectedFolder.value.split('/')));
const currentFolder = computed(() => (isRoot.value ? folderPaths.value[0] ?? '' : selectedFolder.value));

const meta = computed(() =>
  isRoot.value
    ? { total: tables.value.length + folderPaths.value.length, folders: folderPaths.value.length, tables: tables.value.length }
    : { total: subFolderPaths.value.length + listTotal.value, folders: subFolderPaths.value.length, tables: listTotal.value },
);

const typeOptions = computed(() => [{ label: '全部', value: 'all' }, ...TYPE_OPTIONS]);
const creatorOptions = computed(() => [
  { label: '全部', value: 'all' },
  ...creators.value.map((c) => ({ label: c, value: c })),
]);

const selectedTreeKeys = computed(() =>
  renamingPath.value
    ? [renamingPath.value]
    : previewTable.value
      ? [`table:${previewTable.value.id}`]
      : [selectedFolder.value],
);

const rowSelection = computed(() => ({
  selectedRowKeys: selectedRowKeys.value,
  onChange: (keys: (string | number)[]) => (selectedRowKeys.value = keys),
  columnWidth: 48,
}));

const breadcrumbPath = (index: number) => breadcrumb.value.slice(0, index + 1).join('/');

const resetFilters = () => {
  keyword.value = '';
  typeFilter.value = 'all';
  creatorFilter.value = 'all';
  page.value = 1;
};

/** 左栏筛选漏斗切换类型（与右侧类型下拉共用同一状态） */
const setTypeFilter = (value: string) => {
  typeFilter.value = value;
  page.value = 1;
  filterOpen.value = false;
};

/* spec135：左栏搜索框放大镜旁的下拉 —— 搜索字段（全部 / 按名称 / 按描述） */
const SEARCH_FIELD_OPTIONS = [
  { value: 'all', label: '全部' },
  { value: 'name', label: '按名称' },
  { value: 'desc', label: '按描述' },
] as const;

const searchField = ref<'all' | 'name' | 'desc'>('all');

const setSearchField = (field: 'all' | 'name' | 'desc') => {
  searchField.value = field;
};

const searchScope = ref<'all' | 'current'>('all');

/** 限定搜索范围时，目录树只保留选中目录这一支 */
const treeScopeRoot = computed(() =>
  searchScope.value === 'current' && !isRoot.value ? selectedFolder.value : '',
);

const inTreeScope = (path: string) =>
  !treeScopeRoot.value || path === treeScopeRoot.value || path.startsWith(`${treeScopeRoot.value}/`);

/* ------------------------------ 目录操作 ------------------------------ */

/** 表节点内联重命名 */
const startTableTreeRename = (row: DataTableItem) => {
  renamingPath.value = `table:${row.id}`;
  renameValue.value = row.name;
  renameDone.value = false;
  document.removeEventListener('mousedown', onRenameOutside, true);
  window.setTimeout(() => document.addEventListener('mousedown', onRenameOutside, true), 0);
  nextTick(() => focusRenameInput());
};

const startRename = (path: string) => {
  renamingPath.value = path;
  renameValue.value = leafName(path);
  renameDone.value = false;
  document.removeEventListener('mousedown', onRenameOutside, true);
  window.setTimeout(() => document.addEventListener('mousedown', onRenameOutside, true), 0);
  nextTick(() => focusRenameInput());
};

/**
 * spec112：点击重命名输入框以外的任何地方 —— 失焦即提交重命名
 * （原来是直接取消，现在与输入框失焦行为一致：提交）。
 */
const onRenameOutside = (event: MouseEvent) => {
  const target = event.target as HTMLElement | null;
  if (target?.closest?.('input.lp-renameInput')) return;
  if (renamingPath.value) void commitRename(renamingPath.value);
};

const unbindRenameOutside = () => document.removeEventListener('mousedown', onRenameOutside, true);

/** 树节点里的重命名输入框：等节点渲染出来后真正聚焦并全选默认名 */
const focusRenameInput = (attempt = 0) => {
  if (!renamingPath.value) return;
  const raw: any = renameInputRef.value;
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

/** 点击别处或按 Esc：立即取消重命名，不保留编辑态 */
const cancelRename = () => {
  if (!renamingPath.value) return;
  renameDone.value = true;
  renamingPath.value = null;
  unbindRenameOutside();
};

const onRenameKeydown = (event: KeyboardEvent) => {
  event.stopPropagation();
  if (event.key === 'Escape') cancelRename();
};

const selectFolder = (path: string) => {
  previewTable.value = null;
  selectedFolder.value = path;
  page.value = 1;
  selectedRowKeys.value = [];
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

const createFolder = async (parent?: string) => {
  const parentPath = parent ?? currentFolder.value;
  const suffix = Math.random().toString(36).slice(2, 7).toUpperCase();
  const path = parentPath ? `${parentPath}/新建文件夹_${suffix}` : `新建文件夹_${suffix}`;
  try {
    await folderApi.add(path);
  } catch (error) {
    message.error(`新建文件夹失败：${(error as Error).message}`);
    return;
  }
  expandedKeys.value = Array.from(new Set([...expandedKeys.value, 'all', ...(parentPath ? [parentPath] : [])]));
  selectFolder(path);
  reload();
  await nextTick();
  startRename(path);
};

const commitRename = async (path: string, cancel = false) => {
  if (renameDone.value) return;
  renameDone.value = true;
  const name = renameValue.value.trim();
  renamingPath.value = null;
  unbindRenameOutside();
  // 表节点重命名
  if (path.startsWith('table:')) {
    const row = tables.value.find((item) => item.id === path.slice(6));
    if (cancel || !row || !name || name === row.name) return;
    try {
      await tableApi.update(row.id, { name });
    } catch (error) {
      message.error(`重命名失败：${(error as Error).message}`);
      return;
    }
    reload();
    message.success('数据表已重命名');
    return;
  }
  if (cancel || !name || name === leafName(path)) return;
  try {
    await folderApi.rename(path, name);
  } catch (error) {
    message.error(`重命名失败：${(error as Error).message}`);
    return;
  }
  const newPath = parentPathOf(path) ? `${parentPathOf(path)}/${name}` : name;
  if (selectedFolder.value === path || selectedFolder.value.startsWith(`${path}/`)) selectedFolder.value = newPath;
  reload();
  message.success('文件夹已重命名');
};

const onExpand = (keys: (string | number)[]) => {
  expandedKeys.value = keys;
};

/** 根节点下新建时不传父目录 */
const createSubFolder = (node: any) => {
  // 搜索态下先退出搜索，保证新建后的目录树与重命名输入框能立即渲染
  if (searchMode.value) treeKeyword.value = '';
  void createFolder(node?.type === 'root' ? undefined : String(node?.key ?? ''));
};

/** 「+」下拉：新建文件夹或该页面支持的各类数据集 */
const onPlusMenu = (info: any, node: any) => {
  info?.domEvent?.stopPropagation?.();
  const path = String(node?.path ?? (node?.type === 'root' ? '' : node?.key ?? ''));
  if (searchMode.value) treeKeyword.value = '';
  selectFolder(path || 'all');
  if (info.key === 'folder') {
    createSubFolder({ key: path, type: 'folder' });
    return;
  }
  nextTick(() => openCreate(String(info.key)));
};

const toggleFolder = (path: string) => {
  const wasSelected = selectedFolder.value === path;
  const isExpanded = expandedKeys.value.includes(path);
  selectFolder(path);
  if (wasSelected && isExpanded) {
    expandedKeys.value = expandedKeys.value.filter((k) => String(k) !== path);
  }
};

const submitMove = async () => {
  if (moveTable.value) {
    const row = moveTable.value;
    if (moveTo.value === (row.folder || '')) {
      moveTable.value = null;
      message.info('该数据表已在目标位置');
      return;
    }
    try {
      await tableApi.update(row.id, { folder: moveTo.value });
    } catch (error) {
      message.error(`移动失败：${(error as Error).message}`);
      return;
    }
    moveTable.value = null;
    reload();
    message.success('数据表已移动');
    return;
  }
  if (!moveTarget.value) return;
  if (moveTo.value === parentPathOf(moveTarget.value)) {
    moveTarget.value = null;
    message.info('该文件夹已在目标位置');
    return;
  }
  try {
    await folderApi.move(moveTarget.value, moveTo.value);
  } catch (error) {
    message.error(`移动失败：${(error as Error).message}`);
    return;
  }
  moveTarget.value = null;
  reload();
  message.success('文件夹已移动');
};

const removeFolder = (path: string) => {
  Modal.confirm({
    title: '删除文件夹',
    content: `确定删除文件夹「${leafName(path)}」及其中的子文件夹、数据表吗？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await folderApi.remove(path);
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
        return;
      }
      if (selectedFolder.value === path || selectedFolder.value.startsWith(`${path}/`))
        selectFolder(parentPathOf(path) || 'all');
      reload();
      message.success('已删除');
    },
  });
};

const deleteTable = (record: DataTableItem) => {
  Modal.confirm({
    title: '删除数据表',
    content: `确定删除「${record.name}」吗？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await tableApi.remove(record.id);
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
        return;
      }
      reload();
      message.success('已删除');
    },
  });
};

/**
 * spec112：操作列「重命名」。
 * 先把该行当作被选中行（触发选择事件），再进入重命名编辑态。
 */
const startTableRename = (record: DataTableItem) => {
  const keys = selectedRowKeys.value.includes(record.id)
    ? [...selectedRowKeys.value]
    : [...selectedRowKeys.value, record.id];
  selectedRowKeys.value = keys;
  // 与手动勾选走同一个选择事件
  rowSelection.value.onChange?.(keys);
  renamingTableId.value = record.id;
  tableRenameValue.value = record.name;
  nextTick(() => {
    const input = document.querySelector<HTMLInputElement>('input.lp-renameTableInput');
    input?.focus();
    input?.select();
  });
};

/** spec112：失焦 / 回车即提交重命名（Esc 取消）。 */
const commitTableRename = async (record: DataTableItem) => {
  const id = renamingTableId.value;
  if (!id) return;
  renamingTableId.value = null;
  const name = tableRenameValue.value.trim();
  if (!name || name === record.name) return;
  try {
    await tableApi.update(id, { name });
  } catch (error) {
    message.error(`重命名失败：${(error as Error).message}`);
    return;
  }
  reload();
  message.success('已重命名');
};

const batchDelete = () => {
  Modal.confirm({
    title: '批量删除',
    content: `确定删除已选中的 ${selectedRowKeys.value.length} 张数据表吗？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await Promise.all(selectedRowKeys.value.map((id) => tableApi.remove(String(id))));
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
        return;
      }
      selectedRowKeys.value = [];
      reload();
      message.success('已删除');
    },
  });
};

/* ------------------------------ 目录树 ------------------------------ */

const searchMode = computed(() => treeKeyword.value.trim().length > 0);

/** 搜索结果里把命中的关键词高亮（spec73） */
const highlightParts = (text: string) => {
  const kw = treeKeyword.value.trim();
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

const treeData = computed<any[]>(() => {
  const matches = (name: string) => !treeKeyword.value || name.includes(treeKeyword.value);
  const convert = (nodes: FolderTreeNode[]): any[] =>
    nodes
      .filter((node) => {
        if (!inTreeScope(node.path)) return false;
        const childFolders = node.children.filter((c) => matches(c.name));
        const childTables = (tablesByFolder.value.get(node.path) ?? []).filter((t) => matches(t.name));
        return matches(node.name) || childFolders.length > 0 || childTables.length > 0;
      })
      .map((node) => {
        const leafTables = (tablesByFolder.value.get(node.path) ?? [])
          .filter((t) => matches(t.name))
          .map((t) => ({
            key: `table:${t.id}`,
            title: t.name,
            isLeaf: true,
            type: 'table',
            tableId: t.id,
            dataType: t.dataType,
            subtitle: t.location || (t.folder ? `全部企业数据/${t.folder}` : '全部企业数据'),
          }));
        const children = [...convert(node.children), ...leafTables];
        return {
          key: node.path,
          title: node.name,
          type: 'folder',
          subtitle: ['全部企业数据', parentPathOf(node.path)].filter(Boolean).join('/'),
          children: children.length ? children : undefined,
        };
      });
  return [{ key: 'all', title: '全部企业数据', type: 'root', children: convert(folderTree.value) }];
});

/** spec135：搜索时改为扁平结果列表（名称 + 路径），按“全部/名称/描述”过滤 */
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
  const walk = (nodes: FolderTreeNode[], parentPath: string) => {
    for (const node of nodes) {
      const path = node.path;
      const subtitle = ['全部企业数据', parentPath].filter(Boolean).join('/');
      if (hit(node.name, subtitle)) {
        out.push({ key: `folder:${path}`, title: node.name, subtitle, type: 'folder', path });
      }
      for (const table of tablesByFolder.value.get(path) ?? []) {
        const tableSubtitle = table.location || `全部企业数据/${path}`;
        if (hit(table.name, tableSubtitle)) {
          out.push({
            key: `table:${table.id}`,
            title: table.name,
            subtitle: tableSubtitle,
            type: 'table',
            tableId: table.id,
            dataType: table.dataType,
          });
        }
      }
      walk(node.children, path);
    }
  };
  walk(folderTree.value, '');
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

onUnmounted(() => unbindRenameOutside());

const onTreeSelect = (keys: (string | number)[], info: any) => {
  const raw = info?.node ?? {};
  const node = raw.dataRef ?? raw;
  const key = String(node.key ?? keys[0] ?? '');
  if (node.type === 'table' && node.tableId) {
    const table = tables.value.find((t) => t.id === node.tableId);
    if (table) openPreview(table);
    return;
  }
  if (key) toggleFolder(key);
};

/** spec135：点击扁平搜索结果 —— 表直接预览，文件夹清空搜索后进入 */
const onSearchResultClick = (item: any) => {
  if (item.type === 'table') {
    const table = tables.value.find((t) => t.id === item.tableId);
    if (table) openPreview(table);
    return;
  }
  if (item.type === 'folder' && item.path) {
    const path = String(item.path);
    treeKeyword.value = '';
    nextTick(() => onTreeSelect([path], { node: { key: path, type: 'folder' } }));
  }
};

/** spec136：搜索结果行与普通树行共用同一套 +/⋯ 操作 */
const onSearchMenu = (info: any, item: any) => {
  info?.domEvent?.stopPropagation?.();
  if (item.type === 'table') {
    const table = tables.value.find((t) => t.id === item.tableId);
    if (!table) return;
    if (info.key === 'delete') {
      deleteTable(table);
    } else if (info.key === 'rename') {
      treeKeyword.value = '';
      selectFolder(table.folder || 'all');
      nextTick(() => startTableTreeRename(table));
    } else if (info.key === 'move') {
      moveTarget.value = null;
      moveTable.value = table;
      moveTo.value = table.folder || '';
      moveKeyword.value = '';
    }
    return;
  }
  const path = String(item.path ?? '');
  if (info.key === 'rename') {
    // 先退出搜索、选中该行，再进入编辑态
    treeKeyword.value = '';
    selectFolder(path);
    nextTick(() => startRename(path));
  } else if (info.key === 'move') {
    moveTarget.value = path;
    moveTo.value = '';
    moveKeyword.value = '';
  } else if (info.key === 'delete') removeFolder(path);
};

const onTreeMenu = (info: any, node: any) => {
  info?.domEvent?.stopPropagation?.();
  const key = String(node.key);
  const table = node.type === 'table' ? tables.value.find((t) => t.id === node.tableId) : undefined;
  if (table) {
    if (info.key === 'edit') openPreview(table);
    else if (info.key === 'rename') startTableTreeRename(table);
    else if (info.key === 'move') {
      moveTarget.value = null;
      moveTable.value = table;
      moveTo.value = table.folder || '';
      moveKeyword.value = '';
    } else if (info.key === 'delete') deleteTable(table);
    return;
  }
  if (info.key === 'rename') {
    // spec112：先选中该节点（触发选择事件），再触发重命名
    selectFolder(key);
    startRename(key);
  } else if (info.key === 'move') {
    moveTarget.value = key;
    moveTo.value = '';
    moveKeyword.value = '';
  } else if (info.key === 'delete') {
    removeFolder(key);
  }
};

const onReportFolderMenu = (info: any, path: string) => {
  info?.domEvent?.stopPropagation?.();
  if (info.key === 'open') selectFolder(path);
  else if (info.key === 'rename') {
    selectFolder(path);
    startRename(path);
  } else if (info.key === 'delete') removeFolder(path);
};

const onReportTableMenu = (info: any, record: DataTableItem) => {
  info?.domEvent?.stopPropagation?.();
  if (info.key === 'edit') openEditor(editorTypeOf(record), record);
  else deleteTable(record);
};

const moveFolderOptions = computed(() => {
  const topFolders = folderPaths.value.filter((p) => !parentPathOf(p));
  const kw = moveKeyword.value.trim().toLowerCase();
  return topFolders.filter(
    (p) =>
      (!moveTarget.value || (p !== moveTarget.value && !p.startsWith(`${moveTarget.value}/`))) &&
      (!kw || leafName(p).toLowerCase().includes(kw)),
  );
});

/* ------------------------------ 表格列 ------------------------------ */

/** spec112：列设置面板里的列（与表格列 key 一致）；「名称」是固定列，不可隐藏。 */
const COLUMN_OPTIONS: ColumnSettingOption[] = [
  { key: 'name', label: '名称', fixed: true },
  { key: 'dataType', label: '类型' },
  { key: 'location', label: '位置' },
  { key: 'updateMode', label: '数据更新方式' },
  { key: 'creatorLabel', label: '创建用户' },
  { key: 'createdAt', label: '创建时间' },
];

const columnVisible = ref<Record<string, boolean>>({
  name: true,
  dataType: true,
  location: true,
  updateMode: true,
  creatorLabel: true,
  createdAt: true,
});

/** spec112：数据表行内重命名（操作列「重命名」进入，失焦即提交）。 */
const renamingTableId = ref<string | null>(null);
const tableRenameValue = ref('');

const ALL_COLUMNS: any[] = [
  {
    key: 'name',
    title: '名称',
    dataIndex: 'name',
    width: 224,
    sorter: (a, b) => String(a.name).localeCompare(String(b.name)),
    customRender: ({ text: value, record }: any) => {
      const item = record as DataTableItem;
      if (renamingTableId.value === item.id) {
        return h('input', {
          class: 'lp-renameTableInput',
          value: tableRenameValue.value,
          onClick: (e: any) => e.stopPropagation(),
          onInput: (e: any) => (tableRenameValue.value = e.target.value),
          onKeydown: (e: any) => {
            e.stopPropagation();
            if (e.key === 'Enter') {
              e.preventDefault();
              void commitTableRename(item);
            } else if (e.key === 'Escape') {
              e.preventDefault();
              renamingTableId.value = null;
            }
          },
          onBlur: () => void commitTableRename(item),
        });
      }
      return h(
        'span',
        { class: 'lp-tableName lp-namePrimary', title: value, onClick: () => openPreview(item) },
        value,
      );
    },
  },
  {
    key: 'dataType',
    title: '类型',
    dataIndex: 'dataType',
    width: 130,
    sorter: (a, b) => String(a.dataType || '').localeCompare(String(b.dataType || '')),
  },
  {
    key: 'location',
    title: '位置',
    dataIndex: 'location',
    width: 220,
    sorter: (a, b) => String(a.location || '').localeCompare(String(b.location || '')),
    customRender: ({ text: value }: any) =>
      h(
        'span',
        {
          style: 'display:block;overflow:hidden;text-overflow:ellipsis;white-space:nowrap',
          title: value,
        },
        value,
      ),
  },
  { key: 'updateMode', title: '数据更新方式', dataIndex: 'updateMode', width: 200 },
  { key: 'creatorLabel', title: '创建用户', dataIndex: 'creatorLabel', width: 110, ellipsis: true },
  { key: 'createdAt', title: '创建时间', dataIndex: 'createdAt', width: 150, ellipsis: true },
  {
    key: 'action',
    title: '操作',
    width: 190,
    fixed: 'right',
    customRender: ({ record }: any) =>
      h('span', { class: 'lp-opGroup' }, [
        h('span', { class: 'lp-link', onClick: () => openEditor(editorTypeOf(record as DataTableItem), record as DataTableItem) }, '编辑'),
        h('span', { class: 'lp-link', onClick: () => startTableRename(record as DataTableItem) }, '重命名'),
        h('span', { class: 'lp-link-danger', onClick: () => deleteTable(record as DataTableItem) }, '删除'),
      ]),
  },
];

/** 按「列设置」过滤列；「操作」列始终保留。 */
const visibleColumns = computed(() =>
  ALL_COLUMNS.filter((column) => column.key === 'action' || columnVisible.value[column.key] !== false),
);

/** 横向滚动宽度 = 可见列宽之和 + 选择列宽（保证横向滚动条位置稳定） */
const tableScrollX = computed(() =>
  visibleColumns.value.reduce((sum, column) => sum + (Number(column.width) || 120), 0) + 48,
);

const renderCell = (text: unknown) => (text === null || text === undefined || text === '' ? '-' : String(text));

const fieldColumns: any[] = [
  { title: '序号', width: 70, customRender: ({ index }: any) => index + 1 },
  { title: '原始名称', dataIndex: 'name', width: 220, ellipsis: true },
  { title: '显示名称', dataIndex: 'alias', width: 220, ellipsis: true },
  { title: '字段类型', dataIndex: 'type', width: 140 },
  { title: '字段类别', width: 120, customRender: () => '数据列' },
  { title: '字段说明', width: 200, customRender: () => '-' },
];

/* ------------------------------ 数据表预览 ------------------------------ */

const previewData = ref<TablePreview | null>(null);
const previewLoading = ref(false);
const previewError = ref('');
const previewTab = ref('preview');
const previewReloadKey = ref(0);

const loadTablePreview = async () => {
  const table = previewTable.value;
  if (!table) return;
  previewLoading.value = true;
  previewError.value = '';
  try {
    previewData.value = await tableApi.preview(table.id, 100);
  } catch (error) {
    previewData.value = null;
    previewError.value = (error as Error).message;
  } finally {
    previewLoading.value = false;
  }
};

watch(previewTable, (table) => {
  if (!table) {
    previewData.value = null;
    previewError.value = '';
    return;
  }
  previewTab.value = 'preview';
  void loadTablePreview();
});
watch(previewReloadKey, () => void loadTablePreview());

const previewColumns = computed<any[]>(() =>
  (previewData.value?.columns ?? []).map((column) => ({
    title: h('span', [
      column.alias || column.name,
      h('span', { style: 'color: rgba(26,26,26,.35); font-size: 12px; margin-left: 6px' }, column.name),
    ]),
    dataIndex: column.name,
    width: 180,
    ellipsis: true,
    customRender: ({ text }: any) => renderCell(text),
  })),
);

/* ------------------------------ 数据集编辑器 ------------------------------ */

const name = ref('');
const connectionId = ref('');
const sqlText = ref('');
const saving = ref(false);
const connections = ref<{ id: string; name: string; database: string }[]>([]);
const preview = ref<TablePreview | null>(null);
const previewErrorText = ref('');
const running = ref(false);
const excel = ref<ExcelImportResult | null>(null);
const uploading = ref(false);

/** 编辑器「数据预览 / SQL 语句」分界线：拖动后记录像素高度，未拖动时沿用样式里的 46%。 */
const previewPanelHeight = ref<number | null>(null);
const previewPanelStyle = computed(() =>
  previewPanelHeight.value ? { height: `${previewPanelHeight.value}px` } : {},
);

const onSplitDown = (event: PointerEvent) => {
  const bar = event.currentTarget as HTMLElement | null;
  const container = bar?.parentElement;
  if (!bar || !container) return;
  event.preventDefault();
  // spec170：分界线捕获指针并屏蔽预览区鼠标事件，避免拖拽被表格/iframe 吞掉
  try {
    bar.setPointerCapture(event.pointerId);
  } catch {
    /* 合成事件或浏览器不支持时忽略 */
  }
  document.body.classList.add('lp-panelResizing');
  const startTop = container.getBoundingClientRect().top;
  const total = container.getBoundingClientRect().height;
  const move = (moveEvent: PointerEvent) => {
    const next = moveEvent.clientY - startTop;
    const max = Math.max(220, total - 260);
    previewPanelHeight.value = Math.min(Math.max(next, 160), max);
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
  document.body.style.cursor = 'row-resize';
  document.body.style.userSelect = 'none';
  window.addEventListener('pointermove', move);
  window.addEventListener('pointerup', up);
  window.addEventListener('pointercancel', up);
};

const connectionOptions = computed(() =>
  // spec181：只显示数据库连接名称（不显示原库名），引用仍是连接ID
  connections.value.map((item) => ({ label: item.name, value: item.id })),
);

const editing = computed<DataTableItem | undefined>(() =>
  view.value.tableId ? tables.value.find((t) => t.id === view.value.tableId) : undefined,
);

const editorTitle = computed(() => {
  if (view.value.type === 'sql') return editing.value ? '编辑SQL数据表' : '新建SQL数据表';
  return editing.value ? '编辑EXCEL数据表' : '新建EXCEL数据表';
});

const editorPreviewColumns = computed<any[]>(() =>
  (preview.value?.columns ?? []).map((column) => ({
    title: h('span', [
      column.alias || column.name,
      h('span', { style: 'color: rgba(26,26,26,.35); font-size: 12px; margin-left: 6px' }, column.name),
    ]),
    dataIndex: column.name,
    ellipsis: true,
    width: 160,
    customRender: ({ text }: any) => renderCell(text),
  })),
);

const loadConnections = async (table?: DataTableItem) => {
  try {
    const result = await connectionApi.list({ page: 1, pageSize: 200 });
    const items = result.list
      .filter((item) => item.category !== 'internal')
      .map((item) => ({ id: item.id, name: item.name, database: item.database || '' }));
    connections.value = items;
    connectionId.value = connectionId.value || table?.connectionId || items[0]?.id || '';
  } catch (error) {
    message.error(`数据库连接加载失败：${(error as Error).message}`);
  }
};

const initEditor = (table?: DataTableItem) => {
  name.value = table?.name ?? '';
  connectionId.value = table?.connectionId ?? '';
  sqlText.value = table?.sqlText ?? '';
  previewPanelHeight.value = null;
  saving.value = false;
  preview.value = null;
  previewErrorText.value = '';
  running.value = false;
  excel.value = null;
  uploading.value = false;
  connections.value = [];
  void loadConnections(table);
  /** 编辑已有数据表：直接拉真实数据预览 */
  if (table?.id) {
    tableApi
      .preview(table.id, 100)
      .then((result) => {
        if (view.value.tableId === table.id) preview.value = result;
      })
      .catch(() => {
        // 尚未执行过 SQL / 未上传文件时无数据，保持空预览
      });
  }
};

const openEditor = (type: EditorType, table?: DataTableItem) => {
  previewTable.value = null;
  view.value = { kind: 'editor', type, tableId: table?.id };
  keyword.value = '';
  typeFilter.value = 'all';
  creatorFilter.value = 'all';
  page.value = 1;
  selectedRowKeys.value = [];
  initEditor(table);
};

const closeEditor = () => {
  view.value = { kind: 'list' };
};

const editorTypeOf = (table: DataTableItem): EditorType => (table.dataType === 'EXCEL数据表' ? 'excel' : 'sql');

const openPreview = (table: DataTableItem) => {
  previewTable.value = table;
  selectedRowKeys.value = [];
  expandToTable(table);
};

/** spec168：整行点击 = 点击左栏对应行（预览详情 + 左栏选中/展开） */
const rowClick = (record: DataTableItem) => ({
  onClick: (event: MouseEvent) => {
    const target = event.target as HTMLElement | null;
    if (target?.closest('a,button,input,label,.ant-checkbox-wrapper,.ant-dropdown,.ant-tag,.lp-link,.lp-tableName')) {
      return;
    }
    openPreview(record);
  },
});

/** 左栏展开到数据表所在目录，保证选中态可见 */
const expandToTable = (table: DataTableItem) => {
  const clean = (table.folder || '').replace(/^\/+|\/+$/g, '');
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
};

const openCreate = (dataType: string) => {
  openEditor(dataType === 'EXCEL数据表' ? 'excel' : 'sql');
};

const runSql = async () => {
  if (!connectionId.value) {
    message.warning('请选择来源数据库');
    return;
  }
  if (!sqlText.value.trim()) {
    message.warning('请填写 SQL 语句');
    return;
  }
  running.value = true;
  previewErrorText.value = '';
  try {
    preview.value = await tableApi.previewSql({ connectionId: connectionId.value, sql: sqlText.value.trim(), limit: 100 });
  } catch (error) {
    preview.value = null;
    previewErrorText.value = (error as Error).message;
  } finally {
    running.value = false;
  }
};

const beforeExcelUpload = (file: any) => {
  void uploadExcel(file as File);
  return false;
};

const uploadExcel = async (file: File) => {
  uploading.value = true;
  try {
    const result = await tableApi.importExcel(file);
    excel.value = result;
    preview.value = { columns: result.columns, rows: result.rows, total: result.total };
    if (!name.value.trim()) name.value = result.name;
    message.success(`已解析 ${result.total} 行，保存后即可预览`);
  } catch (error) {
    message.error(`Excel 解析失败：${(error as Error).message}`);
  } finally {
    uploading.value = false;
  }
};

const save = async () => {
  const type = view.value.type as EditorType;
  if (type === 'sql') {
    if (!name.value.trim()) {
      message.warning('请输入数据表名称');
      return;
    }
    if (!connectionId.value) {
      message.warning('请选择来源数据库');
      return;
    }
    if (!sqlText.value.trim()) {
      message.warning('请填写 SQL 语句');
      return;
    }
  }
  if (type === 'excel' && !excel.value && !editing.value?.storagePath) {
    message.warning('请上传 Excel 文件');
    return;
  }
  saving.value = true;
  try {
    const dataType = type === 'sql' ? 'SQL数据表' : 'EXCEL数据表';
    const finalName = type === 'excel' ? name.value.trim() || excel.value?.name || 'EXCEL数据表' : name.value.trim();
    // spec168/S651：数据更新方式与策略统一为同步增量，不再由用户选择
    const mode = '同步增量';
    const body: Partial<DataTableItem> = {
      name: finalName,
      folder: editing.value?.folder || currentFolder.value,
      dataType,
      location: `全部企业数据/${editing.value?.folder || currentFolder.value}`,
      updateMode: mode,
      creatorLabel: editing.value?.creatorLabel || localStorage.getItem('anyvcentrallink-userName') || '-',
      connectionId: type === 'sql' ? connectionId.value : undefined,
      sqlText: type === 'sql' ? sqlText.value.trim() : undefined,
      storagePath: type === 'excel' ? excel.value?.storagePath ?? editing.value?.storagePath : undefined,
      fieldCount:
        type === 'excel'
          ? excel.value?.columns.length ?? editing.value?.fieldCount
          : preview.value?.columns.length ?? editing.value?.fieldCount,
      rowCount: type === 'excel' ? excel.value?.total ?? editing.value?.rowCount : preview.value?.total ?? editing.value?.rowCount,
    };
    if (editing.value) await tableApi.update(editing.value.id, body);
    else await tableApi.create(body);
    message.success(editing.value ? '数据表已更新' : '数据表已创建');
    closeEditor();
    reload();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  } finally {
    saving.value = false;
  }
};
</script>
