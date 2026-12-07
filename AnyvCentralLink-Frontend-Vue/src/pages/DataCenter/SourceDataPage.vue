<template>
  <PageShell title="数据源数据">
    <template v-if="!createOpen" #actions>
      <a-button @click="refreshAll">
        <template #icon><ReloadOutlined /></template>
        刷新
      </a-button>
    </template>

    <div v-if="!createOpen" class="lp-resource">
      <LeftCollapseToggle />
      <div class="lp-resourceLeft">
        <div class="lp-leftBtns">
          <a-button class="lp-btnFolder" @click="createFolder(selectedPath)">
            <template #icon><FolderFilled style="color: #fab007" /></template>
            新建文件夹
          </a-button>
          <a-button type="primary" class="lp-btnDataset lp-btnAdd" @click="openCreate">
            <template #icon><PlusOutlined /></template>
            新增数据表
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
            :value="folderKeyword"
            placeholder="搜索全部"
            allow-clear
            @update:value="(v) => (folderKeyword = String(v))"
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
                <TableOutlined v-if="item.type === 'table'" style="color: #247fff; font-size: 15px" />
                <DatabaseOutlined
                  v-else-if="item.type === 'conn'"
                  style="color: #247fff; font-size: 14px"
                />
                <FolderFilled v-else style="color: #fab007; font-size: 15px" />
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
                <a-dropdown
                  v-if="item.type === 'conn' || item.type === 'folder'"
                  trigger="click"
                  placement="bottomLeft"
                  :overlay-style="{ zIndex: 2100 }"
                >
                  <span class="lp-treeAction" title="新建"><PlusOutlined style="font-size: 11px" /></span>
                  <template #overlay>
                    <a-menu @click="(info) => onPlusMenu(info, item)">
                      <a-menu-item key="folder">新建文件夹</a-menu-item>
                      <a-menu-item key="table">新建数据表</a-menu-item>
                    </a-menu>
                  </template>
                </a-dropdown>
                <a-dropdown
                  v-if="item.type !== 'conn'"
                  trigger="click"
                  placement="bottomRight"
                  :overlay-style="{ zIndex: 2100 }"
                >
                  <span class="lp-treeAction"><MoreOutlined style="font-size: 12px" /></span>
                  <template #overlay>
                    <a-menu @click="(info) => onTreeMenu(info, item)">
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
            :selected-keys="[selectedKey]"
            :expanded-keys="expandedKeys"
            @expand="onExpand"
            @select="onTreeSelect"
          >
            <template #title="node">
              <span :class="['lp-treeNode', node.type === 'table' ? 'lp-treeNodeLeaf' : '']">
                <span class="lp-treeIconSlot">
                  <HomeFilled v-if="node.type === 'root'" class="lp-homeIcon" style="font-size: 14px" />
                  <TableOutlined v-else-if="node.type === 'table'" style="color: #247fff; font-size: 15px" />
                  <DatabaseOutlined v-else-if="node.type === 'conn'" style="color: #247fff; font-size: 14px" />
                  <FolderFilled v-else style="color: #fab007; font-size: 15px" />
                </span>
                <span class="lp-treeTextWrap">
                  <a-input
                    v-if="node.type === 'table' && renamingTableId === String(node.tableId)"
                    ref="renameInputRef"
                    v-model:value="tableRenameValue"
                    class="lp-renameInput"
                    size="small"
                    :bordered="false"
                    @click.stop
                    @press-enter="commitTableRename(node)"
                    @blur="commitTableRename(node)"
                    @keydown.stop
                    @keydown.esc.prevent="cancelTableRename"
                  />
                  <a-input
                    v-else-if="String(node.key) === renamingKey"
                    ref="renameInputRef"
                    v-model:value="renameValue"
                    class="lp-renameInput"
                    size="small"
                    :bordered="false"
                    @click.stop
                    @press-enter="
                      commitRename(
                        String(node.connectionId ?? ''),
                        String(node.database ?? ''),
                        String(node.path ?? ''),
                      )
                    "
                    @blur="
                      commitRename(
                        String(node.connectionId ?? ''),
                        String(node.database ?? ''),
                        String(node.path ?? ''),
                      )
                    "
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
                <span
                  v-if="String(node.key) !== renamingKey && renamingTableId !== String(node.tableId ?? '') && node.type !== 'root'"
                  class="lp-treeActions"
                  @click.stop
                >
                  <a-dropdown
                    v-if="node.type === 'conn' || node.type === 'folder'"
                    trigger="click"
                    placement="bottomLeft"
                    :overlay-style="{ zIndex: 2100 }"
                  >
                    <span class="lp-treeAction" title="新建"><PlusOutlined style="font-size: 11px" /></span>
                    <template #overlay>
                      <a-menu @click="(info) => onPlusMenu(info, node)">
                        <a-menu-item key="folder">新建文件夹</a-menu-item>
                        <a-menu-item key="table">新建数据表</a-menu-item>
                      </a-menu>
                    </template>
                  </a-dropdown>
                  <a-dropdown
                    v-if="node.type !== 'conn'"
                    trigger="click"
                    placement="bottomRight"
                    :overlay-style="{ zIndex: 2100 }"
                  >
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
          <div v-if="!connectionNodes.length" class="lp-treeEmptyTip">
            还没有数据库连接，目录会自动跟随连接生成；请先到「数据库连接」添加。
          </div>
        </div>
      </div>

      <div class="lp-resourceRight">
        <!-- 数据表详情 -->
        <template v-if="detailTable">
          <div class="lp-crumb">
            <span class="lp-link" @click="backToList()">所有数据源</span>
            <span style="margin: 0 4px">/</span>
            <span class="lp-link" @click="backToList(detailTable)">{{ detailTable.connectionName || detailTable.databaseName }}</span>
            <template v-if="detailTable.folder">
              <span style="margin: 0 4px">/</span>
              <span class="lp-link" @click="backToList(detailTable, detailTable.folder)">
                {{ detailTable.folder }}
              </span>
            </template>
            <span style="margin: 0 4px">/</span>
            <span>{{ tableDisplayName(detailTable) }}</span>
          </div>
          <div class="lp-rightHeader">
            <div class="lp-resTitleRow">
              <span class="lp-resTitle">
                <TableOutlined style="color: #247fff" />
                {{ tableDisplayName(detailTable) }}
              </span>
              <span class="lp-resMeta">
                <span>连接 {{ detailTable.connectionName || '-' }}</span>
                <span>数据库 {{ detailTable.databaseName }}</span>
                <span>目录 {{ detailTable.folder || '根目录' }}</span>
                <span>同步状态 {{ STATUS_META[detailTable.syncStatus]?.text || detailTable.syncStatus }}</span>
                <span>字段 {{ detailPreviewColumns.length || detailTable.fieldCount }} 个</span>
                <span>数据 {{ detailPreviewRows.length || detailTable.rowCount }} 行</span>
              </span>
            </div>
            <div class="lp-rightHeaderRight">
              <a-button @click="detailTable = null">返回列表</a-button>
              <a-button @click="openDictionary(detailTable)">数据字典</a-button>
              <a-button @click="openMove(detailTable)">移动到</a-button>
            </div>
          </div>
          <a-tabs class="lp-previewTabs" :active-key="detailTab" @change="(key) => (detailTab = String(key))">
            <a-tab-pane key="preview" tab="数据预览" />
            <a-tab-pane key="fields" tab="数据字段" />
          </a-tabs>
          <div class="lp-tableWrap">
            <template v-if="detailTab === 'preview'">
              <EmptyBlock v-if="detailPreviewMissing" text="pkl 尚未生成，首次全量同步完成后可预览" />
              <EmptyBlock v-else-if="detailError" :text="`数据加载失败：${detailError}`" />
              <a-table
                v-else
                class="lp-table"
                size="small"
                :row-key="(_record, index) => String(index)"
                :loading="detailLoading"
                :columns="detailPreviewColumnsRender"
                :data-source="detailPreviewRows"
                :pagination="false"
                :scroll="{ x: 'max-content', y: 'calc(100vh - 330px)' }"
              >
                <template #emptyText>
                  <EmptyBlock text="暂无数据（SQL 数据表请先执行一次查询）" />
                </template>
              </a-table>
              <div v-if="!detailPreviewMissing" style="margin-top: 8px; font-size: 12px; color: rgba(26, 26, 26, 0.45)">
                预览最多展示 50 行，数据来自落盘 pkl。
              </div>
            </template>
            <a-table
              v-if="detailTab === 'fields'"
              class="lp-table"
              size="small"
              row-key="fieldName"
              :loading="detailLoading"
              :columns="detailFieldColumns"
              :data-source="detailFieldRows"
              :pagination="false"
              :scroll="{ y: 'calc(100vh - 330px)' }"
            >
              <template #emptyText><EmptyBlock text="暂无字段信息" /></template>
            </a-table>
          </div>
        </template>

        <!-- 数据库 / 文件夹列表 -->
        <template v-else>
          <div class="lp-crumb">
            <span class="lp-link" @click="selectConnection('')">所有数据源</span>
            <span v-if="selectedConnectionId">
              <span style="margin: 0 4px">/</span>
              <span class="lp-link" @click="selectDatabasePath('')">
                {{ selectedConnection?.name || selectedDatabase }}
              </span>
              <span v-if="selectedDatabase" class="lp-resMeta" style="margin-left: 6px">
                {{ selectedDatabase }}
              </span>
            </span>
            <span v-for="(segment, index) in pathSegments" :key="pathSegments.slice(0, index + 1).join('/')">
              <span style="margin: 0 4px">/</span>
              <span class="lp-link" @click="selectDatabasePath(pathSegments.slice(0, index + 1).join('/'))">
                {{ segment }}
              </span>
            </span>
          </div>
          <div class="lp-rightHeader">
            <div class="lp-resTitleRow">
              <span class="lp-resTitle">
                <FolderFilled v-if="selectedConnectionId" class="lp-folderIcon" />
                <HomeFilled v-else class="lp-homeIcon" />
                {{ currentName }}
              </span>
            </div>
            <div v-if="selectedConnectionId" style="margin-left: auto; display: flex; gap: 8px; align-items: center">
              <a-button @click="erOpen = true">
                <template #icon><ApartmentOutlined /></template>
                ER 图
              </a-button>
            </div>
            <span class="lp-resMeta lp-resMetaBelow">
              <template v-if="selectedConnectionId">
                <span>数据库 {{ selectedDatabase || '-' }}</span>
                <span>文件夹 {{ subFolderCount }} 个</span>
                <span>数据表 {{ total }} 张</span>
              </template>
              <template v-else>
                <span>数据库连接 {{ connectionNodes.length }} 个</span>
                <span>数据表 {{ totalTables }} 张</span>
              </template>
            </span>
          </div>

          <FilterBar>
            <span class="lp-filterLabel">表名:</span>
            <a-input v-model:value="keyword" placeholder="请输入" allow-clear style="width: 200px" @change="page = 1" />
            <span class="lp-filterLabel">同步状态:</span>
            <a-select v-model:value="statusFilter" style="width: 140px" :options="statusOptions" @change="page = 1" />
            <div class="lp-spacer" />
            <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
            <a-button
              type="text"
              style="padding-inline: 8px"
              @click="
                () => {
                  keyword = '';
                  statusFilter = 'all';
                  page = 1;
                }
              "
            >
              重置
            </a-button>
            <button type="button" class="lp-iconBtn" @click="refreshAll">⟳ 刷新</button>
            <DensitySeg v-model:value="density" />
          </FilterBar>

          <div class="lp-tableWrap">
            <a-table
              class="lp-table"
              row-key="id"
              :size="size"
              :loading="loading"
              :columns="columns"
              :data-source="filteredRows"
              :pagination="false"
              :custom-row="rowClick"
              :scroll="{ x: 1680, y: 'calc(100vh - 340px)' }"
            >
              <template #emptyText><EmptyBlock text="暂无数据源表，点击「新建数据表」从数据库连接接入" /></template>
            </a-table>
          </div>
          <TableFooter
            v-model:page="page"
            v-model:page-size="pageSize"
            :total="total"
            :total-text="`共 ${total} 项数据`"
          />
        </template>
      </div>
    </div>

    <!-- 新建数据表（右侧整页内嵌） -->
    <div v-if="createOpen" class="scPage">
      <div class="scHeader">
        <span class="scTitle">新建数据库表</span>
        <div class="scHeaderRight">
          <span class="scSelected">已选择 {{ selectedCount }} 张表</span>
          <a-button @click="createOpen = false">取消</a-button>
          <a-button type="primary" :loading="creating" @click="submitCreate">确定</a-button>
        </div>
      </div>
      <div class="scBody">
        <aside class="scSide">
          <div class="scSideTitle">选择数据连接</div>
          <div class="scConnList">
            <div
              v-for="conn in connectionNodes"
              :key="conn.id"
              :class="['scConnItem', conn.id === createForm.connectionId ? 'is-active' : '']"
              @click="selectCreateConnection(conn.id)"
            >
              {{ conn.name }}
            </div>
          </div>
        </aside>
        <section class="scMain">
          <div class="scToolbar">
            <span class="scMainTitle">选择数据表</span>
            <div class="scSearch">
              <ReloadOutlined class="scRefresh" title="重新读取" @click="reloadSourceTables" />
              <a-input v-model:value="createKeyword" placeholder="搜索表名" allow-clear>
                <template #prefix><SearchOutlined /></template>
              </a-input>
            </div>
          </div>
          <div class="scChips">
            <div v-if="sourceLoading" class="scEmpty">正在读取源库表…</div>
            <div v-else-if="sourceError" class="scEmpty is-error">
              读取源库表失败：{{ sourceError }}
              <a class="lp-link" style="margin-left: 6px" @click="reloadSourceTables">重试</a>
            </div>
            <div v-else-if="!filteredSourceTables.length" class="scEmpty">没有匹配的表</div>
            <template v-else>
              <button
                v-for="item in pagedSourceTables"
                :key="item.value"
                type="button"
                :class="['scChip', item.added ? 'is-added' : item.selected ? 'is-selected' : '']"
                :disabled="item.added"
                :title="item.added ? '已接入数据源数据' : item.label"
                @click="toggleSourceTable(item)"
              >
                <TableOutlined class="scChipIcon" />
                <span>{{ item.label }}</span>
              </button>
            </template>
          </div>
          <div class="scPager">
            <div class="scPagerLeft">
              <a-button size="small" :disabled="creating || !currentPageUnadded.length" @click="confirmSyncScope('page')">
                本页同步（{{ currentPageUnadded.length }}）
              </a-button>
              <a-button size="small" :disabled="creating || !allUnadded.length" @click="confirmSyncScope('db')">
                全库同步（{{ allUnadded.length }}）
              </a-button>
            </div>
            <a-pagination
              v-model:current="createPage"
              :page-size="createPageSize"
              :total="filteredSourceTables.length"
              :show-size-changer="false"
              size="small"
            />
          </div>
        </section>
      </div>
    </div>

    <!-- 移动到文件夹 -->
    <a-modal
      title="移动数据表"
      :open="moveOpen"
      ok-text="移动"
      cancel-text="取消"
      :width="520"
      @cancel="moveOpen = false"
      @ok="submitMove"
    >
      <div class="moveHint">数据表：{{ moveTarget?.databaseName }}.{{ moveTarget?.tableName }}</div>
      <a-select v-model:value="moveFolder" style="width: 100%" :options="moveOptions" />
      <div class="moveTip">仅支持在同一数据库范围内移动到已有文件夹或根目录。</div>
    </a-modal>

    <!-- 数据字典 -->
    <a-modal
      :title="`数据字典 · ${dictTarget?.databaseName}.${dictTarget?.tableName}`"
      :open="dictOpen"
      ok-text="保存"
      cancel-text="取消"
      :width="760"
      @cancel="dictOpen = false"
      @ok="saveDictionary"
    >
      <div class="lp-tableWrap" style="margin-top: 12px">
        <a-table
          class="lp-table"
          row-key="fieldName"
          size="small"
          :pagination="false"
          :scroll="{ y: 420 }"
          :data-source="dictRows"
          :columns="dictColumns"
        >
          <template #bodyCell="{ column, record }">
            <a-input
              v-if="column.key === 'chineseName'"
              v-model:value="record.chineseName"
              size="small"
              placeholder="请输入中文名"
            />
            <a-input
              v-else-if="column.key === 'description'"
              v-model:value="record.description"
              size="small"
              placeholder="字段说明"
            />
          </template>
        </a-table>
      </div>
    </a-modal>

    <!-- 库数据字典（整库维护，入口已迁到数据库连接编辑页） -->
    <a-modal
      :title="`库数据字典 · ${dictLibDatabase}`"
      :open="dictLibOpen"
      :confirm-loading="dictLibSaving"
      ok-text="保存"
      cancel-text="取消"
      :width="980"
      @cancel="dictLibOpen = false"
      @ok="saveLibraryDictionary"
    >
      <div style="margin: 12px 0 8px; font-size: 12px; color: rgba(26, 26, 26, 0.5)">
        整库维护：表的中文别名直接在列表里改，展开某张表可维护字段中文名与说明；未展开的表不会改动已有字典。
      </div>
      <a-table
        class="lp-table"
        row-key="key"
        size="small"
        :loading="dictLibLoading"
        :data-source="dictLibRows"
        :pagination="{ pageSize: 10, size: 'small' }"
        :scroll="{ y: 420 }"
        :columns="dictLibColumns"
        @expand="onLibraryExpand"
      >
        <template #bodyCell="{ column, record }">
          <a-input v-if="column.key === 'alias'" v-model:value="record.alias" size="small" :placeholder="record.table.tableName" @update:value="record.aliasDirty = true" />
          <span v-else-if="column.key === 'fieldCount'">{{ record.loaded ? record.fields.length : '-' }}</span>
          <span v-else-if="column.key === 'schema'">{{ record.table.schemaName || 'dbo' }}</span>
          <span v-else-if="column.key === 'tableName'">{{ record.table.tableName }}</span>
        </template>
        <template #expandedRowRender="{ record }">
          <a-table
            class="lp-table"
            row-key="fieldName"
            size="small"
            :pagination="false"
            :data-source="record.fields"
            :columns="libraryFieldColumns"
          >
            <template #emptyText>展开后加载字段</template>
            <template #bodyCell="{ column, record: field }">
              <a-input
                v-if="column.key === 'chineseName'"
                :value="field.chineseName"
                size="small"
                placeholder="请输入中文名"
                @update:value="(v) => updateLibraryField(record.key, field.fieldName, { chineseName: String(v) })"
              />
              <a-input
                v-else-if="column.key === 'description'"
                :value="field.description"
                size="small"
                placeholder="字段说明"
                @update:value="(v) => updateLibraryField(record.key, field.fieldName, { description: String(v) })"
              />
            </template>
          </a-table>
        </template>
      </a-table>
    </a-modal>

    <!-- 字段权限（入口已迁到数据库连接编辑页） -->
    <a-modal
      :title="`字段权限 · ${permTarget?.databaseName}.${permTarget?.tableName}`"
      :open="permOpen"
      ok-text="保存"
      cancel-text="取消"
      :width="760"
      @cancel="permOpen = false"
      @ok="savePermissions"
    >
      <div style="margin-bottom: 10px; font-size: 12px; color: rgba(26, 26, 26, 0.55)">
        允许角色的字段才会被 MCP 查询与加工表权限继承；留空表示不限制。
      </div>
      <div class="lp-tableWrap">
        <a-table
          class="lp-table"
          row-key="fieldName"
          size="small"
          :pagination="false"
          :scroll="{ y: 400 }"
          :data-source="permRows"
          :columns="permColumns"
        >
          <template #bodyCell="{ column, record }">
            <a-select
              v-if="column.key === 'allowedRoles'"
              mode="tags"
              size="small"
              style="width: 100%"
              placeholder="留空表示不限制"
              :value="record.allowedRoles ? record.allowedRoles.split(',').filter(Boolean) : []"
              :options="roleOptions"
              @change="(list) => (record.allowedRoles = (list as string[]).join(','))"
            />
            <a-input v-else-if="column.key === 'note'" v-model:value="record.note" size="small" placeholder="备注" />
          </template>
        </a-table>
      </div>
    </a-modal>

    <!-- 同步记录 -->
    <a-modal :title="`同步记录 · ${jobsTitle}`" :open="jobsOpen" :footer="null" :width="760" @cancel="jobsOpen = false">
      <div class="lp-tableWrap" style="margin-top: 12px">
        <a-table
          class="lp-table"
          row-key="id"
          size="small"
          :pagination="false"
          :scroll="{ y: 420 }"
          :data-source="jobs"
          :columns="jobColumns"
        >
          <template #emptyText><EmptyBlock text="暂无同步记录" /></template>
        </a-table>
      </div>
    </a-modal>

    <ErDiagramModal
      :open="erOpen"
      :database="selectedDatabase"
      :connection-id="currentDatabaseConnectionId"
      @close="erOpen = false"
    />
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, nextTick, onMounted, onUnmounted, reactive, ref, watch } from 'vue';
import { Dropdown, Menu, MenuDivider, MenuItem, Modal, Tag, Tooltip, message } from 'ant-design-vue';
import {
  ApartmentOutlined,
  DatabaseOutlined,
  DeleteOutlined,
  DownOutlined,
  EditOutlined,
  EyeOutlined,
  FilterOutlined,
  FolderFilled,
  FolderOpenOutlined,
  HomeFilled,
  MoreOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  TableOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import LeftCollapseToggle from '../../components/live/LeftCollapseToggle.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import ErDiagramModal from './ErDiagramModal.vue';
import {
  connectionApi,
  dataSourceApi,
  dataSourceFolderApi,
  roleApi,
  type ConnectionItem,
  type DatabaseFolder,
  type DataSourceFolderItem,
  type DataSourceTable,
  type DictionaryItem,
  type FieldPermission,
  type PklColumn,
  type SourceTableOption,
  type SyncJobItem,
} from '../../api';

const STATUS_META: Record<string, { text: string; color: string }> = {
  pending: { text: '等待同步', color: 'default' },
  running: { text: '同步中', color: 'processing' },
  success: { text: '已同步', color: 'success' },
  failed: { text: '同步失败', color: 'error' },
};

const SYNC_MODE_LABEL: Record<string, string> = {
  CDC: 'CDC',
  SUB_TRIGGER: '订阅发布·触发器',
  SUB_REPLICATION: '订阅发布·触发器',
  WATERMARK: '主键水位',
};

/** 表上实际生效的增量方式（历史数据回退到 CDC / 主键水位）。 */
const syncModeOf = (row: DataSourceTable) =>
  row.syncMode && SYNC_MODE_LABEL[row.syncMode] ? row.syncMode : row.cdcEnabled ? 'CDC' : 'WATERMARK';

/** 连接上配置的增量方式。 */
const connectionSyncModeOf = (record?: ConnectionItem) => {
  if (!record) return '';
  return record.syncMode === 'PUBSUB' ? record.pubsubType || 'SUB_TRIGGER' : 'CDC';
};

/** 增量订阅是否已启用（CDC 看 cdcEnabled，订阅发布看 syncState.enabled）。 */
const subscriptionEnabled = (row: DataSourceTable) => {
  if (row.cdcEnabled) return true;
  if (!row.syncState) return false;
  try {
    return (JSON.parse(row.syncState) as { enabled?: boolean }).enabled === true;
  } catch {
    return false;
  }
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
const folderKey = (connectionId: string, path: string) => `folder:${connectionId}:${path}`;
const connKey = (connectionId: string) => `conn:${connectionId}`;

interface LibraryDictField {
  fieldName: string;
  dataType: string;
  chineseName: string;
  description: string;
}

interface LibraryDictRow {
  key: string;
  table: DataSourceTable;
  alias: string;
  aliasDirty: boolean;
  loaded: boolean;
  fields: LibraryDictField[];
  fieldsDirty: boolean;
}

const folders = ref<DatabaseFolder[]>([]);
const folderItems = ref<DataSourceFolderItem[]>([]);
const treeTables = ref<DataSourceTable[]>([]);
const rows = ref<DataSourceTable[]>([]);
const total = ref(0);
const selectedConnectionId = ref('');
const selectedDatabase = ref('');
const selectedPath = ref('');
const selectedLeafKey = ref<string | null>(null);
const expandedKeys = ref<(string | number)[]>(['all']);
const renamingKey = ref<string | null>(null);
const renamingTableId = ref<string | null>(null);
const tableRenameValue = ref('');
const tableRenameDone = ref(false);
const renameConnectionId = ref('');
const renameDatabase = ref('');
const renamePath = ref('');
const renameValue = ref('');
const renameDone = ref(false);
const renameInputRef = ref<any>(null);
const keyword = ref('');
const statusFilter = ref('all');
const sortMode = ref('default');
const typeFilter = ref('all');
const filterOpen = ref(false);
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);
const loading = ref(false);
const folderKeyword = ref('');

const SEARCH_FIELD_OPTIONS = [
  { value: 'all', label: '全部' },
  { value: 'name', label: '按名称' },
  { value: 'desc', label: '按描述' },
] as const;

const searchField = ref<'all' | 'name' | 'desc'>('all');
const setSearchField = (field: 'all' | 'name' | 'desc') => {
  searchField.value = field;
};

const connections = ref<ConnectionItem[]>([]);
const roles = ref<string[]>([]);

const createOpen = ref(false);
const creating = ref(false);
const sourceTables = ref<SourceTableOption[]>([]);
const sourceLoading = ref(false);
const sourceError = ref('');
const createForm = reactive<{ connectionId: string }>({ connectionId: '' });
const createSelected = ref<string[]>([]);
const createKeyword = ref('');
const createPage = ref(1);
const createPageSize = 72;
const createConnection = computed(() => connections.value.find((item) => item.id === createForm.connectionId));
const createDatabase = computed(() => createConnection.value?.database || '');
const selectedCount = computed(() => createSelected.value.length);
/** 已加入数据源数据的源表（按连接 + 库 + 表判断），用于置灰禁用 */
const addedSourceTableKeys = computed(() => {
  const set = new Set<string>();
  treeTables.value
    .filter((row) => row.connectionId === createForm.connectionId)
    .forEach((row) =>
      set.add(
        `${row.databaseName || ''}.${row.schemaName || 'dbo'}.${row.tableName}`.toLowerCase(),
      ),
    );
  return set;
});

const sourceTableOptions = computed(() =>
  sourceTables.value
    .map((item) => {
      const key = `${createDatabase.value}.${item.schema}.${item.table}`.toLowerCase();
      const value = `${item.schema}.${item.table}`;
      const added = addedSourceTableKeys.value.has(key);
      return {
        label: value,
        value,
        schema: item.schema,
        table: item.table,
        added,
        selected: createSelected.value.includes(value),
      };
    })
    // 已接入（已同步/实时增量）的表统一排到最后，未接入的优先展示
    .sort((a, b) => (a.added === b.added ? a.label.localeCompare(b.label) : a.added ? 1 : -1)),
);

const filteredSourceTables = computed(() => {
  const kw = createKeyword.value.trim().toLowerCase();
  if (!kw) return sourceTableOptions.value;
  return sourceTableOptions.value.filter((item) => item.label.toLowerCase().includes(kw));
});

const pagedSourceTables = computed(() => {
  const start = (createPage.value - 1) * createPageSize;
  return filteredSourceTables.value.slice(start, start + createPageSize);
});

watch(createKeyword, () => {
  createPage.value = 1;
});

watch(
  () => filteredSourceTables.value.length,
  (total) => {
    const maxPage = Math.max(1, Math.ceil(total / createPageSize));
    if (createPage.value > maxPage) createPage.value = maxPage;
  },
);

const detailTable = ref<DataSourceTable | null>(null);
const detailTab = ref('preview');
const detailPreviewColumns = ref<PklColumn[]>([]);
const detailPreviewRows = ref<Record<string, unknown>[]>([]);
const detailPreviewAliases = ref<Record<string, string>>({});
const detailPreviewMissing = ref(false);
const detailLoading = ref(false);
const detailError = ref('');

const dictOpen = ref(false);
const dictRows = ref<DictionaryItem[]>([]);
const dictTarget = ref<DataSourceTable | null>(null);

const dictLibOpen = ref(false);
const dictLibDatabase = ref('');
const dictLibLoading = ref(false);
const dictLibSaving = ref(false);
const dictLibRows = ref<LibraryDictRow[]>([]);

const erOpen = ref(false);

const permOpen = ref(false);
const permRows = ref<FieldPermission[]>([]);
const permTarget = ref<DataSourceTable | null>(null);

const jobsOpen = ref(false);
const jobs = ref<SyncJobItem[]>([]);
const jobsTitle = ref('');

const size = computed<'small' | 'middle' | 'large'>(() =>
  density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle',
);

const statusOptions = [
  { label: '全部', value: 'all' },
  { label: '等待同步', value: 'pending' },
  { label: '同步中', value: 'running' },
  { label: '已同步', value: 'success' },
  { label: '同步失败', value: 'failed' },
];

/** 左栏筛选漏斗：排序方式 */
const SORT_OPTIONS = [
  { label: '默认', value: 'default' },
  { label: '按创建时间排序', value: 'created' },
  { label: '按编辑时间排序', value: 'updated' },
  { label: '按名称排序', value: 'name' },
];

/** 本页数据均来自数据库连接接入，真实类型只有「数据库表」 */
const typeOptions = [
  { label: '全部', value: 'all' },
  { label: '数据库表', value: '数据库表' },
];

const roleOptions = computed(() => roles.value.map((role) => ({ label: role, value: role })));

const loadFolders = async () => {
  try {
    const [databases, items] = await Promise.all([dataSourceApi.databases(), dataSourceFolderApi.list()]);
    folders.value = databases;
    folderItems.value = items;
  } catch (error) {
    message.error(`数据库目录加载失败：${(error as Error).message}`);
  }
};

/** 目录树所需的全量数据表（仅在数据变更时拉取，翻页/筛选不重复拉） */
const loadTree = async () => {
  await loadFolders();
  try {
    const result = await dataSourceApi.list({ page: 1, pageSize: 1000 });
    treeTables.value = result.list;
  } catch (error) {
    message.error(`数据库目录加载失败：${(error as Error).message}`);
  }
};

const loadRows = async () => {
  loading.value = true;
  try {
    const result = await dataSourceApi.list({
      page: page.value,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      connectionId: selectedConnectionId.value || undefined,
      database: selectedDatabase.value || undefined,
      folder: selectedPath.value || undefined,
    });
    rows.value = result.list;
    total.value = result.total;
  } catch (error) {
    message.error(`数据表加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const refreshAll = () => Promise.all([loadTree(), loadRows()]);

onMounted(() => {
  void loadTree();
  connectionApi
    .list({ page: 1, pageSize: 200 })
    .then((result) => (connections.value = result.list.filter((item) => item.category !== 'internal')))
    .catch(() => (connections.value = []));
  roleApi
    .list()
    .then((list) => (roles.value = list.map((role) => role.name)))
    .catch(() => (roles.value = []));
});

watch([page, pageSize, selectedConnectionId, selectedPath], loadRows, { immediate: true });

/** 右侧关键词防抖，避免每次按键都请求列表 */
let keywordTimer: number | undefined;
watch(keyword, () => {
  window.clearTimeout(keywordTimer);
  keywordTimer = window.setTimeout(() => {
    if (page.value !== 1) page.value = 1;
    else void loadRows();
  }, 300);
});

// 全量同步为异步任务，列表里存在进行中的任务时轮询刷新
let pollTimer: number | undefined;
const schedulePoll = () => {
  if (pollTimer !== undefined) {
    window.clearTimeout(pollTimer);
    pollTimer = undefined;
  }
  const pending = rows.value.some((row) => row.syncStatus === 'pending' || row.syncStatus === 'running');
  if (!pending) return;
  pollTimer = window.setTimeout(() => {
    void loadRows();
    void loadFolders();
  }, 3000);
};
watch(rows, schedulePoll);

/** 列表刷新后同步详情里的表数据（同步状态、行数等） */
watch(rows, (list) => {
  const current = detailTable.value;
  if (!current) return;
  const latest = list.find((item) => item.id === current.id);
  if (latest) detailTable.value = latest;
});
onUnmounted(() => {
  if (pollTimer !== undefined) window.clearTimeout(pollTimer);
  if (keywordTimer !== undefined) window.clearTimeout(keywordTimer);
});

/** 目录树第一层跟随数据库连接：显示连接名称，用它区分不同库、不同连接（连接名称全局唯一） */
const connectionNodes = computed(() =>
  connections.value
    .filter((item) => item.database && item.database.trim())
    .slice()
    .sort((a, b) => a.name.localeCompare(b.name)),
);

const selectedConnection = computed(() =>
  connections.value.find((item) => item.id === selectedConnectionId.value),
);

const tableCountByConnection = computed(() => {
  const map = new Map<string, number>();
  treeTables.value.forEach((row) => map.set(row.connectionId, (map.get(row.connectionId) ?? 0) + 1));
  return map;
});

const folderPathsByConnection = computed(() => {
  const map = new Map<string, Set<string>>();
  const addPath = (connectionId: string, path: string) => {
    if (!connectionId) return;
    if (!map.has(connectionId)) map.set(connectionId, new Set());
    const parts = path.split('/').filter(Boolean);
    parts.forEach((_, index) => map.get(connectionId)!.add(parts.slice(0, index + 1).join('/')));
  };
  // 目录表按库名存储：同一库名对应多个连接时，各连接下都展示该目录
  folderItems.value.forEach((item) =>
    connections.value
      .filter((conn) => conn.database === item.databaseName)
      .forEach((conn) => addPath(conn.id, item.path)),
  );
  treeTables.value.forEach((row) => addPath(row.connectionId, row.folder || ''));
  return map;
});

const searchMode = computed(() => folderKeyword.value.trim().length > 0);

/** 搜索结果里把命中的关键词高亮 */
const highlightParts = (text: string) => {
  const kw = folderKeyword.value.trim();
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

const tableDisplayName = (row: DataSourceTable) => row.aliasName || row.displayName || row.tableName;

/** 按「连接 + 目录」归类数据表，用于目录树叶子节点 */
const tablesByConnectionFolder = computed(() => {
  const map = new Map<string, DataSourceTable[]>();
  treeTables.value.forEach((row) => {
    const key = `${row.connectionId}\u0000${row.folder || ''}`;
    if (!map.has(key)) map.set(key, []);
    map.get(key)!.push(row);
  });
  return map;
});

const buildTree = (kw: string) => {
  const matches = (name: string) => !kw || name.includes(kw);
  const tablesOf = (connectionId: string, folder: string) =>
    (tablesByConnectionFolder.value.get(`${connectionId}\u0000${folder}`) ?? []).filter((row) =>
      matches(tableDisplayName(row)),
    );
  const tableNode = (row: DataSourceTable) => ({
    key: `table:${row.id}`,
    title: tableDisplayName(row),
    isLeaf: true,
    type: 'table',
    tableId: row.id,
    connectionId: row.connectionId,
    database: row.databaseName,
    path: row.folder || '',
    subtitle: ['所有数据源', row.connectionName || row.databaseName, row.folder].filter(Boolean).join('/'),
  });
  const convert = (
    nodes: FolderTreeNode[],
    connectionId: string,
    connectionName: string,
    database: string,
  ): any[] =>
    nodes
      .map((node) => ({
        node,
        children: [
          ...convert(node.children, connectionId, connectionName, database),
          ...tablesOf(connectionId, node.path).map(tableNode),
        ],
      }))
      .filter(({ node, children }) => matches(node.name) || children.length > 0)
      .map(({ node, children }) => ({
        key: folderKey(connectionId, node.path),
        title: node.name,
        type: 'folder',
        connectionId,
        connectionName,
        database,
        path: node.path,
        subtitle: ['所有数据源', connectionName, parentPathOf(node.path)].filter(Boolean).join('/'),
        children: children.length ? children : undefined,
      }));

  const connectionTree = connectionNodes.value
    .map((conn) => {
      const paths = Array.from(folderPathsByConnection.value.get(conn.id) ?? []);
      const children = [
        ...convert(buildFolderTree(paths), conn.id, conn.name, conn.database),
        ...tablesOf(conn.id, '').map(tableNode),
      ];
      return { conn, children };
    })
    .filter(
      (item) =>
        !kw || matches(item.conn.name) || matches(item.conn.database || '') || item.children.length > 0,
    )
    .map((item) => ({
      key: connKey(item.conn.id),
      title: item.conn.name,
      type: 'conn',
      connectionId: item.conn.id,
      database: item.conn.database,
      tableCount: tableCountByConnection.value.get(item.conn.id) ?? 0,
      subtitle: item.conn.database || '所有数据源',
      children: item.children.length ? item.children : undefined,
    }));

  return [{ key: 'all', title: '所有数据源', type: 'root', children: connectionTree.length ? connectionTree : undefined }];
};

const treeData = computed<any[]>(() => buildTree(folderKeyword.value.trim()));

/** spec137：搜索时使用扁平结果（名称 + 路径），按字段过滤 */
const searchResults = computed<any[]>(() => {
  const kw = folderKeyword.value.trim();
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
  if (!renamingKey.value) return;
  nextTick(() => {
    const input = document.querySelector<HTMLInputElement>('input.lp-renameInput');
    if (input && document.activeElement !== input) {
      input.focus();
      input.select();
    }
  });
});

onUnmounted(() => unbindRenameOutside());

const selectedKey = computed(() =>
  selectedLeafKey.value
    ? selectedLeafKey.value
    : !selectedConnectionId.value
      ? 'all'
      : selectedPath.value
        ? folderKey(selectedConnectionId.value, selectedPath.value)
        : connKey(selectedConnectionId.value),
);
const currentName = computed(() =>
  !selectedConnectionId.value
    ? '所有数据源'
    : selectedPath.value
      ? leafName(selectedPath.value)
      : selectedConnection.value?.name || selectedDatabase.value,
);
const pathSegments = computed(() => selectedPath.value.split('/').filter(Boolean));
const totalTables = computed(() => folders.value.reduce((sum, item) => sum + item.tableCount, 0));
const subFolderCount = computed(() => {
  if (!selectedConnectionId.value) return 0;
  const paths = folderPathsByConnection.value.get(selectedConnectionId.value) ?? new Set<string>();
  return Array.from(paths).filter((path) => parentPathOf(path) === selectedPath.value).length;
});
const currentDatabaseConnectionId = computed(() => selectedConnectionId.value || undefined);

/** 排序与类型筛选实际作用到右侧列表（该页数据均为数据库表） */
const filteredRows = computed(() => {
  const result = rows.value.filter((row) => {
    const matchStatus = statusFilter.value === 'all' || row.syncStatus === statusFilter.value;
    const matchType = typeFilter.value === 'all' || typeFilter.value === '数据库表';
    return matchStatus && matchType;
  });
  const byText = (a?: string, b?: string) => String(a ?? '').localeCompare(String(b ?? ''));
  if (sortMode.value === 'created')
    return [...result].sort((a, b) =>
      byText(
        b.createdAt || b.updatedAt || tableDisplayName(b),
        a.createdAt || a.updatedAt || tableDisplayName(a),
      ),
    );
  if (sortMode.value === 'updated')
    return [...result].sort((a, b) =>
      byText(
        b.updatedAt || b.createdAt || tableDisplayName(b),
        a.updatedAt || a.createdAt || tableDisplayName(a),
      ),
    );
  if (sortMode.value === 'name') return [...result].sort((a, b) => byText(tableDisplayName(a), tableDisplayName(b)));
  return result;
});

const setTypeFilter = (value: string) => {
  typeFilter.value = value;
  page.value = 1;
  filterOpen.value = false;
};

/* ------------------------------ 目录操作 ------------------------------ */

const selectConnection = (connectionId: string) => {
  selectedLeafKey.value = null;
  selectedConnectionId.value = connectionId;
  selectedDatabase.value = connections.value.find((item) => item.id === connectionId)?.database || '';
  selectedPath.value = '';
  page.value = 1;
};

const selectDatabasePath = (path: string) => {
  selectedLeafKey.value = null;
  selectedPath.value = path;
  page.value = 1;
};

const onExpand = (keys: (string | number)[]) => {
  expandedKeys.value = keys;
};

/** spec137：点击扁平搜索结果 —— 表预览，连接/文件夹清空搜索后进入 */
const onSearchResultClick = (item: any) => {
  if (item.type === 'table' && item.tableId) {
    selectedLeafKey.value = String(item.key ?? `table:${item.tableId}`);
    const row = treeTables.value.find((entry) => entry.id === item.tableId);
    if (row) void openPreview(row);
    return;
  }
  folderKeyword.value = '';
  nextTick(() => onTreeSelect([item.key], { node: item }));
};

const onTreeSelect = (_keys: (string | number)[], info: any) => {
  const raw = info?.node ?? {};
  const node = raw.dataRef ?? raw;
  if (node.type === 'table' && node.tableId) {
    selectedLeafKey.value = String(node.key ?? `table:${node.tableId}`);
    const row = treeTables.value.find((item) => item.id === node.tableId);
    if (row) void openPreview(row);
    return;
  }
  // 点击连接 / 文件夹节点时退出详情，回到列表
  selectedLeafKey.value = null;
  detailTable.value = null;
  if (node.type === 'root') {
    selectConnection('');
    expandedKeys.value = ['all'];
    return;
  }
  if (node.type === 'conn' && node.connectionId) {
    const connId = String(node.connectionId);
    const key = connKey(connId);
    const wasSelected = selectedConnectionId.value === connId && !selectedPath.value;
    const isExpanded = expandedKeys.value.includes(key);
    selectConnection(connId);
    if (wasSelected && isExpanded) {
      expandedKeys.value = expandedKeys.value.filter((item) => String(item) !== key);
    } else {
      expandedKeys.value = Array.from(new Set([...expandedKeys.value, 'all', key]));
    }
    return;
  }
  if (node.type === 'folder' && node.connectionId && node.path) {
    const connectionId = String(node.connectionId);
    const nodeKey = folderKey(connectionId, node.path);
    const wasSelected =
      selectedConnectionId.value === connectionId && selectedPath.value === node.path;
    const isExpanded = expandedKeys.value.includes(nodeKey);
    selectedConnectionId.value = connectionId;
    selectedDatabase.value = String(node.database ?? '');
    selectedPath.value = node.path;
    page.value = 1;
    const ancestors: (string | number)[] = ['all', connKey(connectionId)];
    const parts = node.path.split('/').filter(Boolean);
    parts.forEach((_: string, index: number) =>
      ancestors.push(folderKey(connectionId, parts.slice(0, index + 1).join('/'))),
    );
    if (wasSelected && isExpanded) {
      expandedKeys.value = expandedKeys.value.filter((key) => String(key) !== nodeKey);
    } else {
      expandedKeys.value = Array.from(new Set([...expandedKeys.value, ...ancestors]));
    }
  }
};

const startRename = (connectionId: string, database: string, path: string) => {
  renamingKey.value = folderKey(connectionId, path);
  renameConnectionId.value = connectionId;
  renameDatabase.value = database;
  renamePath.value = path;
  renameValue.value = leafName(path);
  renameDone.value = false;
  document.removeEventListener('mousedown', onRenameOutside, true);
  window.setTimeout(() => document.addEventListener('mousedown', onRenameOutside, true), 0);
  nextTick(() => focusRenameInput());
};

/** 点击重命名输入框以外的任何地方：立即退出编辑态（不依赖组件 blur） */
const onRenameOutside = (event: MouseEvent) => {
  const target = event.target as HTMLElement | null;
  if (target?.closest?.('input.lp-renameInput')) return;
  // 失焦即触发重命名提交，与输入框 blur 行为一致
  if (renamingTableId.value) void commitTableRename({ tableId: renamingTableId.value });
  else if (renamingKey.value) void commitRename(renameConnectionId.value, renameDatabase.value, renamePath.value);
};

const unbindRenameOutside = () => document.removeEventListener('mousedown', onRenameOutside, true);

/** 树节点里的重命名输入框：等节点渲染出来后真正聚焦并全选默认名 */
const focusRenameInput = (attempt = 0) => {
  if (!renamingKey.value && !renamingTableId.value) return;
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

/** 点击别处或按 Esc：立即取消编辑态，不保留输入框 */
const cancelRename = () => {
  if (!renamingKey.value) return;
  renameDone.value = true;
  renamingKey.value = null;
  unbindRenameOutside();
};

/** 表叶子节点重命名 */
const startTableRename = (row: DataSourceTable) => {
  renamingTableId.value = row.id;
  tableRenameValue.value = row.displayName || row.tableName;
  tableRenameDone.value = false;
  nextTick(() => focusRenameInput());
};

const cancelTableRename = () => {
  if (!renamingTableId.value) return;
  tableRenameDone.value = true;
  renamingTableId.value = null;
};

const commitTableRename = async (node: any) => {
  if (tableRenameDone.value) return;
  tableRenameDone.value = true;
  const id = String(node?.tableId ?? '');
  const name = tableRenameValue.value.trim();
  renamingTableId.value = null;
  const row = treeTables.value.find((item) => item.id === id);
  if (!id || !name || name === (row?.displayName || row?.tableName)) return;
  try {
    await dataSourceApi.update(id, { displayName: name });
  } catch (error) {
    message.error(`重命名失败：${(error as Error).message}`);
    return;
  }
  await refreshAll();
  message.success('数据表已重命名');
};

/** 只在数据库名文件夹（含其子文件夹）下新建，第一层数据库节点不允许手动创建（spec82） */
const createFolder = async (parentPath: string) => {
  if (!selectedConnectionId.value || !selectedDatabase.value) {
    message.warning(
      connectionNodes.value.length
        ? '请先选择左侧的数据库连接，再新建文件夹'
        : '还没有数据库连接，请先到「数据库连接」添加',
    );
    return;
  }
  const suffix = Math.random().toString(36).slice(2, 7).toUpperCase();
  const path = parentPath ? `${parentPath}/新建文件夹_${suffix}` : `新建文件夹_${suffix}`;
  try {
    await dataSourceFolderApi.add(selectedDatabase.value, path);
  } catch (error) {
    message.error(`新建文件夹失败：${(error as Error).message}`);
    return;
  }
  const ancestors: (string | number)[] = ['all', connKey(selectedConnectionId.value)];
  const parts = path.split('/').filter(Boolean);
  parts.slice(0, -1).forEach((_: string, index: number) =>
    ancestors.push(folderKey(selectedConnectionId.value, parts.slice(0, index + 1).join('/'))),
  );
  expandedKeys.value = Array.from(
    new Set([...expandedKeys.value, ...ancestors, folderKey(selectedConnectionId.value, path)]),
  );
  selectedPath.value = path;
  page.value = 1;
  await loadFolders();
  await nextTick();
  startRename(selectedConnectionId.value, selectedDatabase.value, path);
};

/** 树行上的加号：连接节点下建一级文件夹，文件夹节点下建子文件夹 */
const createSubFolder = (node: any) => {
  // 搜索态下先退出搜索，保证新建后的目录树与重命名输入框能立即渲染
  if (searchMode.value) folderKeyword.value = '';
  const connectionId = String(node?.connectionId ?? '');
  const database = String(node?.database ?? '');
  if (connectionId) {
    selectedConnectionId.value = connectionId;
    selectedDatabase.value = database;
  }
  createFolder(node?.type === 'conn' ? '' : String(node?.path ?? ''));
};

const onRenameKeydown = (event: KeyboardEvent) => {
  event.stopPropagation();
  if (event.key === 'Escape') cancelRename();
};

const commitRename = async (connectionId: string, database: string, path: string) => {
  if (renameDone.value) return;
  renameDone.value = true;
  const name = renameValue.value.trim();
  renamingKey.value = null;
  unbindRenameOutside();
  if (!database || !path || !name || name === leafName(path)) return;
  try {
    await dataSourceFolderApi.rename(database, path, name);
  } catch (error) {
    message.error(`重命名失败：${(error as Error).message}`);
    return;
  }
  if (
    selectedConnectionId.value === connectionId &&
    (selectedPath.value === path || selectedPath.value.startsWith(`${path}/`))
  ) {
    const newPath = parentPathOf(path) ? `${parentPathOf(path)}/${name}` : name;
    selectedPath.value = newPath + selectedPath.value.slice(path.length);
  }
  await loadTree();
  message.success('文件夹已重命名');
};

const removeFolder = (connectionId: string, database: string, path: string) => {
  Modal.confirm({
    title: '删除文件夹',
    content: `确定删除文件夹「${leafName(path)}」及其中的子文件夹、数据表吗？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await dataSourceFolderApi.remove(database, path);
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
        return;
      }
      if (
        selectedConnectionId.value === connectionId &&
        (selectedPath.value === path || selectedPath.value.startsWith(`${path}/`))
      ) {
        selectedPath.value = parentPathOf(path);
      }
      await Promise.all([loadRows(), loadTree()]);
      message.success('已删除');
    },
  });
};

/** 「+」下拉：新建文件夹或新建数据表 */
const onPlusMenu = (info: any, node: any) => {
  info?.domEvent?.stopPropagation?.();
  if (searchMode.value) folderKeyword.value = '';
  const connectionId = String(node?.connectionId ?? selectedConnectionId.value);
  const database = String(node?.database ?? selectedDatabase.value);
  const path = node?.type === 'conn' ? '' : String(node?.path ?? '');
  if (connectionId) {
    selectedLeafKey.value = null;
    selectedConnectionId.value = connectionId;
    selectedDatabase.value = database;
    selectedPath.value = path;
  }
  if (info.key === 'folder') {
    createSubFolder({ ...node, path, type: node?.type });
    return;
  }
  nextTick(() => openCreate());
};

const onTreeMenu = (info: any, node: any) => {
  info?.domEvent?.stopPropagation?.();
  if (node.type === 'table') {
    const row = treeTables.value.find((item) => item.id === node.tableId);
    if (!row) return;
    if (info.key === 'preview') void openPreview(row);
    else if (info.key === 'dict') void openDictionary(row);
    else if (info.key === 'move') openMove(row);
    else if (info.key === 'delete') removeRow(row);
    else if (info.key === 'rename') {
      if (searchMode.value) folderKeyword.value = '';
      selectedConnectionId.value = String(node.connectionId ?? '');
      selectedDatabase.value = String(node.database ?? '');
      selectedPath.value = String(node.path ?? '');
      selectedLeafKey.value = String(node.key ?? `table:${row.id}`);
      nextTick(() => startTableRename(row));
    }
    return;
  }
  const connectionId = String(node.connectionId ?? '');
  const database = String(node.database ?? '');
  const path = String(node.path ?? '');
  if (info.key === 'rename') {
    // 搜索态下先退出搜索、选中该行，再进入编辑态
    if (searchMode.value) folderKeyword.value = '';
    selectedConnectionId.value = connectionId;
    selectedDatabase.value = database;
    selectedPath.value = path;
    nextTick(() => startRename(connectionId, database, path));
  } else if (info.key === 'delete') {
    removeFolder(connectionId, database, path);
  }
};

/* ------------------------------ 新建数据表 ------------------------------ */

const onConnectionChange = async (connectionId: string) => {
  createSelected.value = [];
  createKeyword.value = '';
  createPage.value = 1;
  sourceTables.value = [];
  sourceError.value = '';
  if (!connectionId) return;
  sourceLoading.value = true;
  try {
    sourceTables.value = await dataSourceApi.sourceTables(connectionId);
  } catch (error) {
    sourceError.value = (error as Error).message;
    message.error(`读取源库表失败：${sourceError.value}`);
  } finally {
    sourceLoading.value = false;
  }
};

/** 读取失败后手动重试，避免用户以为「源库一张表都没有」 */
const reloadSourceTables = () => {
  if (createForm.connectionId) void onConnectionChange(createForm.connectionId);
};

/** 弹窗内切换数据连接 */
const selectCreateConnection = (connectionId: string) => {
  if (createForm.connectionId === connectionId) return;
  createForm.connectionId = connectionId;
  void onConnectionChange(connectionId);
};

/** 点选/取消一张未接入的表 */
const toggleSourceTable = (item: { value: string; added: boolean }) => {
  if (item.added) return;
  if (createSelected.value.includes(item.value)) {
    createSelected.value = createSelected.value.filter((value) => value !== item.value);
  } else {
    createSelected.value = [...createSelected.value, item.value];
  }
};

const openCreate = () => {
  const connection = selectedConnection.value || connectionNodes.value[0];
  if (!connection) {
    message.warning('还没有数据库连接，请先到「数据库连接」添加');
    return;
  }
  createForm.connectionId = connection.id;
  createSelected.value = [];
  createKeyword.value = '';
  createPage.value = 1;
  sourceTables.value = [];
  sourceError.value = '';
  void onConnectionChange(connection.id);
  createOpen.value = true;
};

const currentPageUnadded = computed(() => pagedSourceTables.value.filter((item) => !item.added));
const allUnadded = computed(() => sourceTableOptions.value.filter((item) => !item.added));

const createTables = async (chosen: typeof sourceTableOptions.value) => {
  if (!chosen.length) {
    message.warning('没有需要接入的表');
    return;
  }
  creating.value = true;
  let ok = 0;
  const failures: string[] = [];
  const folder = createForm.connectionId === selectedConnectionId.value ? selectedPath.value : '';
  for (const item of chosen) {
    try {
      await dataSourceApi.create({
        connectionId: createForm.connectionId,
        databaseName: createDatabase.value || undefined,
        tableName: item.table,
        schemaName: item.schema || 'dbo',
        folder: folder || undefined,
      });
      ok += 1;
      createSelected.value = createSelected.value.filter((value) => value !== item.value);
    } catch (error) {
      failures.push(`${item.label}：${(error as Error).message}`);
    }
  }
  creating.value = false;
  if (ok > 0) {
    message.success(`已接入 ${ok} 张表，正在分批执行首次全量并开启增量`);
    page.value = 1;
    await Promise.all([loadRows(), loadTree()]);
  }
  if (failures.length) {
    message.error(`有 ${failures.length} 张表接入失败：${failures.slice(0, 3).join('；')}`);
  }
};

const submitCreate = async () => {
  const chosen = sourceTableOptions.value.filter(
    (item) => !item.added && createSelected.value.includes(item.value),
  );
  if (!chosen.length) {
    message.warning('请至少选择一张尚未接入的表');
    return;
  }
  await createTables(chosen);
  createOpen.value = false;
};

/** 本页 / 全库同步：二次确认后批量接入并平滑全量 */
const confirmSyncScope = (scope: 'page' | 'db') => {
  const list = scope === 'page' ? currentPageUnadded.value : allUnadded.value;
  const title = scope === 'page' ? '本页同步' : '全库同步';
  if (!list.length) {
    message.warning(scope === 'page' ? '本页没有未接入的表' : '该库没有未接入的表');
    return;
  }
  Modal.confirm({
    title,
    content: `将接入 ${list.length} 张未接入的表，并按每批 5000 行、批间停顿的平滑方式执行首次全量。确定开始吗？`,
    okText: '开始同步',
    cancelText: '取消',
    onOk: () => createTables(list),
  });
};

/* ------------------------------ 字典 / 预览 / 权限 / 任务 ------------------------------ */

const loadColumns = async (row: DataSourceTable): Promise<PklColumn[]> => {
  try {
    const preview = await dataSourceApi.preview(row.id, 1);
    if (preview.columns.length) return preview.columns;
  } catch {
    /* pkl 尚未生成时回退到源表结构 */
  }
  const columns = await dataSourceApi.sourceColumns(row.connectionId, row.tableName, row.schemaName);
  return columns.map((item) => ({ name: item.name, type: item.type }));
};

const openLibraryDictionary = async () => {
  if (!selectedDatabase.value) {
    message.warning('请先在左侧选择一个数据库');
    return;
  }
  dictLibDatabase.value = selectedDatabase.value;
  dictLibOpen.value = true;
  dictLibLoading.value = true;
  try {
    const result = await dataSourceApi.list({ page: 1, pageSize: 1000, database: selectedDatabase.value });
    dictLibRows.value = result.list.map((table) => ({
      key: table.id,
      table,
      alias: table.displayName || table.tableName,
      aliasDirty: false,
      loaded: false,
      fields: [],
      fieldsDirty: false,
    }));
  } catch (error) {
    message.error(`库字典加载失败：${(error as Error).message}`);
  } finally {
    dictLibLoading.value = false;
  }
};

const onLibraryExpand = (expanded: boolean, record: LibraryDictRow) => {
  if (expanded) void loadLibraryFields(record);
};

const loadLibraryFields = async (row: LibraryDictRow) => {
  if (row.loaded) return;
  try {
    const [saved, columns] = await Promise.all([
      dataSourceApi.dictionary(row.table.id).catch(() => [] as DictionaryItem[]),
      loadColumns(row.table),
    ]);
    const savedMap = new Map(saved.map((item) => [item.fieldName, item]));
    const fields = columns.map((column) => ({
      fieldName: column.name,
      dataType: column.type || '',
      chineseName: savedMap.get(column.name)?.chineseName || '',
      description: savedMap.get(column.name)?.description || '',
    }));
    dictLibRows.value = dictLibRows.value.map((item) =>
      item.key === row.key ? { ...item, fields, loaded: true } : item,
    );
  } catch (error) {
    message.error(`字段加载失败：${(error as Error).message}`);
  }
};

const updateLibraryField = (key: string, fieldName: string, patch: Partial<LibraryDictField>) => {
  dictLibRows.value = dictLibRows.value.map((row) =>
    row.key === key
      ? {
          ...row,
          fieldsDirty: true,
          fields: row.fields.map((field) => (field.fieldName === fieldName ? { ...field, ...patch } : field)),
        }
      : row,
  );
};

const saveLibraryDictionary = async () => {
  dictLibSaving.value = true;
  try {
    for (const row of dictLibRows.value) {
      if (row.aliasDirty) {
        await dataSourceApi.update(row.table.id, { displayName: row.alias.trim() || row.table.tableName });
      }
      if (row.fieldsDirty) {
        await dataSourceApi.saveDictionary(
          row.table.id,
          row.fields.filter((field) => field.chineseName || field.description),
        );
      }
    }
    message.success('库字典已保存');
    dictLibOpen.value = false;
    void loadRows();
  } catch (error) {
    message.error((error as Error).message);
  } finally {
    dictLibSaving.value = false;
  }
};

/** 从详情返回列表，可指定要定位到的数据库 / 目录 */
const backToList = (row?: DataSourceTable, path?: string) => {
  detailTable.value = null;
  selectedLeafKey.value = null;
  if (row) {
    selectedConnectionId.value = row.connectionId;
    selectedDatabase.value = row.databaseName;
    selectedPath.value = path ?? '';
    page.value = 1;
  }
};

/** spec168：整行点击 = 点击左栏对应行（预览详情 + 左栏选中/展开） */
const rowClick = (record: DataSourceTable) => ({
  onClick: (event: MouseEvent) => {
    const target = event.target as HTMLElement | null;
    if (target?.closest('a,button,input,label,.ant-checkbox-wrapper,.ant-dropdown,.ant-tag,.lp-link,.lp-tableName')) {
      return;
    }
    void openPreview(record);
  },
});

/** 左栏展开到数据表所在连接 / 目录，保证选中态可见 */
const expandToSourceRow = (row: DataSourceTable) => {
  const keys: (string | number)[] = ['all'];
  if (row.connectionId) keys.push(connKey(row.connectionId));
  const parts = (row.folder || '').split('/').filter(Boolean);
  parts.forEach((_: string, index: number) => {
    keys.push(folderKey(row.connectionId, parts.slice(0, index + 1).join('/')));
  });
  expandedKeys.value = Array.from(new Set([...expandedKeys.value, ...keys]));
};

const openPreview = async (row: DataSourceTable) => {
  detailTable.value = row;
  selectedLeafKey.value = `table:${row.id}`;
  expandToSourceRow(row);
  detailTab.value = 'preview';
  detailPreviewColumns.value = [];
  detailPreviewRows.value = [];
  detailPreviewAliases.value = {};
  detailPreviewMissing.value = false;
  detailError.value = '';
  detailLoading.value = true;
  try {
    const data = await dataSourceApi.preview(row.id, 50);
    if (detailTable.value?.id !== row.id) return;
    detailPreviewRows.value = data.rows;
    detailPreviewAliases.value = data.aliases || {};
    detailPreviewMissing.value = data.missing;
    // pkl 未生成时 preview 不给列信息，回退到源表结构，保证「数据字段」页签可用
    detailPreviewColumns.value = data.columns.length
      ? data.columns
      : await dataSourceApi
          .sourceColumns(row.connectionId, row.tableName, row.schemaName)
          .then((list) => list.map((item) => ({ name: item.name, type: item.type })))
          .catch(() => [] as PklColumn[]);
  } catch (error) {
    if (detailTable.value?.id === row.id) detailError.value = (error as Error).message;
    message.error(`预览失败：${(error as Error).message}`);
  } finally {
    if (detailTable.value?.id === row.id) detailLoading.value = false;
  }
};

const openDictionary = async (row: DataSourceTable) => {
  dictTarget.value = row;
  try {
    const [saved, columns] = await Promise.all([dataSourceApi.dictionary(row.id), loadColumns(row)]);
    const savedMap = new Map(saved.map((item) => [item.fieldName, item]));
    dictRows.value = columns.map((column) => ({
      fieldName: column.name,
      chineseName: savedMap.get(column.name)?.chineseName || '',
      dataType: column.type || savedMap.get(column.name)?.dataType || '',
      description: savedMap.get(column.name)?.description || '',
    }));
    dictOpen.value = true;
  } catch (error) {
    message.error(`数据字典加载失败：${(error as Error).message}`);
  }
};

const saveDictionary = async () => {
  if (!dictTarget.value) return;
  try {
    await dataSourceApi.saveDictionary(
      dictTarget.value.id,
      dictRows.value.filter((item) => item.chineseName || item.description),
    );
    message.success('数据字典已保存');
    dictOpen.value = false;
  } catch (error) {
    message.error((error as Error).message);
  }
};

const openPermissions = async (row: DataSourceTable) => {
  permTarget.value = row;
  try {
    const [saved, columns] = await Promise.all([dataSourceApi.fieldPermissions(row.id), loadColumns(row)]);
    const savedMap = new Map(saved.map((item) => [item.fieldName, item]));
    permRows.value = columns.map((column) => ({
      fieldName: column.name,
      allowedRoles: savedMap.get(column.name)?.allowedRoles || '',
      note: savedMap.get(column.name)?.note || '',
    }));
    permOpen.value = true;
  } catch (error) {
    message.error(`字段权限加载失败：${(error as Error).message}`);
  }
};

const savePermissions = async () => {
  if (!permTarget.value) return;
  try {
    await dataSourceApi.saveFieldPermissions(
      permTarget.value.id,
      permRows.value.filter((item) => item.allowedRoles),
    );
    message.success('字段权限已保存');
    permOpen.value = false;
  } catch (error) {
    message.error((error as Error).message);
  }
};

const openJobs = async (row: DataSourceTable) => {
  jobsTitle.value = `${row.databaseName}.${row.tableName}`;
  try {
    jobs.value = await dataSourceApi.jobs(row.id);
    jobsOpen.value = true;
  } catch (error) {
    message.error(`同步记录加载失败：${(error as Error).message}`);
  }
};

/* ------------------------------ 移动到文件夹 ------------------------------ */

const moveOpen = ref(false);
const moveTarget = ref<DataSourceTable | null>(null);
const moveFolder = ref('');

const moveOptions = computed(() => {
  const connId = moveTarget.value?.connectionId || '';
  const paths = Array.from(folderPathsByConnection.value.get(connId) || []).sort();
  return [
    { label: '数据库根目录', value: '' },
    ...paths.map((path) => ({ label: path, value: path })),
  ];
});

const openMove = (row: DataSourceTable) => {
  moveTarget.value = row;
  moveFolder.value = row.folder || '';
  moveOpen.value = true;
};

const submitMove = async () => {
  const row = moveTarget.value;
  if (!row) return;
  if ((row.folder || '') === moveFolder.value) {
    moveOpen.value = false;
    return;
  }
  try {
    await dataSourceApi.update(row.id, { folder: moveFolder.value });
    message.success('已移动');
    moveOpen.value = false;
    await Promise.all([loadRows(), loadTree()]);
  } catch (error) {
    message.error(`移动失败：${(error as Error).message}`);
  }
};

const runAction = async (action: () => Promise<unknown>, text: string) => {
  try {
    await action();
    message.success(text);
    await Promise.all([loadRows(), loadTree()]);
  } catch (error) {
    message.error((error as Error).message);
  }
};

const removeRow = (row: DataSourceTable) => {
  Modal.confirm({
    title: '删除数据表',
    content: `确定删除「${row.databaseName}.${row.tableName}」吗？对应的 pkl 文件会一并删除。`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      await runAction(() => dataSourceApi.remove(row.id), '已删除');
      if (detailTable.value?.id === row.id) detailTable.value = null;
    },
  });
};

/* ------------------------------ 表格列 ------------------------------ */

const moreMenu = (row: DataSourceTable) =>
  h(
    Menu,
    {
      onClick: ({ key, domEvent }: any) => {
        domEvent?.stopPropagation?.();
        if (key === 'move') openMove(row);
        if (key === 'jobs') void openJobs(row);
      },
    },
    { default: () => [
      h(MenuItem, { key: 'move' }, () => '移动到'),
      h(MenuItem, { key: 'jobs' }, () => '同步记录'),
    ] },
  );

const columns: any[] = [
  {
    title: '数据表',
    dataIndex: 'displayName',
    width: 260,
    customRender: ({ text: value, record: row }: any) => {
      const record = row as DataSourceTable;
      const label = record.aliasName || value || record.tableName;
      return h('span', { style: 'display:inline-flex;align-items:center;gap:8px;min-width:0' }, [
        h(TableOutlined, { style: 'color:#247fff' }),
        h('span', { class: 'lp-tableName', onClick: () => openPreview(record), title: label }, label),
      ]);
    },
  },
  { title: '所属库', dataIndex: 'databaseName', width: 160, ellipsis: true },
  { title: '数据连接', dataIndex: 'connectionName', width: 160, ellipsis: true },
  {
    title: '主键',
    dataIndex: 'pkField',
    width: 120,
    customRender: ({ text }: any) => text || h('span', { style: 'color: rgba(26,26,26,.3)' }, '-'),
  },
  {
    title: '行数',
    dataIndex: 'rowCount',
    width: 100,
    align: 'right',
    customRender: ({ text }: any) => (text ?? 0).toLocaleString(),
  },
  { title: '字段数', dataIndex: 'fieldCount', width: 90, align: 'right' },
  {
    title: '存储文件',
    dataIndex: 'pklPath',
    width: 240,
    ellipsis: true,
    customRender: ({ text }: any) =>
      h(Tooltip, { title: text }, () =>
        h('span', { style: 'font-family: Consolas, monospace; font-size: 12px; color: rgba(26,26,26,.65)' }, text),
      ),
  },
  {
    title: '增量模式',
    key: 'syncMode',
    width: 160,
    customRender: ({ record }: any) => {
      const mode = syncModeOf(record as DataSourceTable);
      return h(
        Tag,
        { color: mode === 'CDC' ? 'processing' : mode === 'WATERMARK' ? 'default' : 'purple' },
        () => SYNC_MODE_LABEL[mode] || mode,
      );
    },
  },
  {
    title: '同步状态',
    dataIndex: 'syncStatus',
    width: 120,
    customRender: ({ text, record }: any) =>
      h(Tooltip, { title: (record as DataSourceTable).lastError || '' }, () =>
        h(Tag, { color: STATUS_META[text]?.color }, () => STATUS_META[text]?.text || text),
      ),
  },
  {
    title: '最后同步',
    dataIndex: 'lastSyncAt',
    width: 175,
    customRender: ({ text }: any) => text || h('span', { style: 'color: rgba(26,26,26,.3)' }, '-'),
  },
  {
    title: '操作',
    key: 'action',
    width: 200,
    fixed: 'right',
    customRender: ({ record }: any) => {
      const row = record as DataSourceTable;
      return h('span', [
        h('span', { class: 'lp-link', onClick: () => openPreview(row) }, '预览'),
        h('span', { class: 'lp-opDivider' }),
        h('span', { class: 'lp-link', onClick: () => openDictionary(row) }, '字典'),
        h('span', { class: 'lp-opDivider' }),
        h(
          Dropdown,
          { trigger: ['click'], overlay: moreMenu(row) },
          () => h('span', { class: 'lp-link' }, [h(MoreOutlined), ' 更多']),
        ),
      ]);
    },
  },
];

const dictColumns: any[] = [
  { title: '字段名', dataIndex: 'fieldName', width: 200 },
  { title: '类型', dataIndex: 'dataType', width: 130 },
  { title: '中文名', key: 'chineseName', dataIndex: 'chineseName' },
  { title: '说明', key: 'description', dataIndex: 'description' },
];

const dictLibColumns: any[] = [
  { title: '表名', key: 'tableName', width: 220 },
  { title: '架构', key: 'schema', width: 110 },
  { title: '中文别名', key: 'alias' },
  { title: '字段数', key: 'fieldCount', width: 90 },
];

const libraryFieldColumns: any[] = [
  { title: '字段名', dataIndex: 'fieldName', width: 200 },
  { title: '类型', dataIndex: 'dataType', width: 130 },
  { title: '中文名', key: 'chineseName', dataIndex: 'chineseName' },
  { title: '说明', key: 'description', dataIndex: 'description' },
];

const permColumns: any[] = [
  { title: '字段名', dataIndex: 'fieldName', width: 200 },
  { title: '允许角色', key: 'allowedRoles', dataIndex: 'allowedRoles' },
  { title: '备注', key: 'note', dataIndex: 'note', width: 200 },
];

const jobColumns: any[] = [
  { title: '任务类型', dataIndex: 'jobType', width: 110 },
  {
    title: '状态',
    dataIndex: 'status',
    width: 110,
    customRender: ({ text }: any) =>
      h(Tag, { color: text === 'success' ? 'success' : text === 'failed' ? 'error' : 'processing' }, () => text),
  },
  { title: '影响行数', dataIndex: 'rowsAffected', width: 110, align: 'right' },
  { title: '开始时间', dataIndex: 'startAt', width: 175 },
  { title: '结束时间', dataIndex: 'endAt', width: 175 },
  { title: '信息', dataIndex: 'message', ellipsis: true },
];

const detailPreviewColumnsRender = computed<any[]>(() =>
  detailPreviewColumns.value.map((column) => ({
    title: detailPreviewAliases.value[column.name] || column.name,
    dataIndex: column.name,
    ellipsis: true,
    width: 160,
    customRender: ({ text }: any) => (text === null || text === undefined ? '-' : String(text)),
  })),
);

const detailFieldRows = computed(() =>
  detailPreviewColumns.value.map((column, index) => ({
    fieldName: column.name,
    displayName: detailPreviewAliases.value[column.name] || column.name,
    index: index + 1,
    dataType: column.type || '',
  })),
);

const detailFieldColumns: any[] = [
  { title: '序号', dataIndex: 'index', width: 70 },
  { title: '字段别名', dataIndex: 'displayName', width: 220, ellipsis: true },
  { title: '原字段名', dataIndex: 'fieldName', width: 220, ellipsis: true },
  {
    title: '字段类型',
    dataIndex: 'dataType',
    width: 160,
    customRender: ({ text }: any) => text || '-',
  },
];

// 字典/权限维护入口已迁到「数据库连接」编辑页；原面板保留供历史数据查看，入口不再展示
void openLibraryDictionary;
void openPermissions;
</script>

<style>
.scPage {
  display: flex;
  flex-direction: column;
  height: calc(100vh - 150px);
  min-height: 480px;
  background: #fff;
  border-radius: 6px;
  overflow: hidden;
}

.scHeader {
  height: 56px;
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 0 20px;
  border-bottom: 1px solid #f0f0f0;
}
.scTitle {
  font-size: 17px;
  font-weight: 600;
  color: rgba(26, 26, 26, 0.88);
}
.scHeaderRight {
  display: flex;
  align-items: center;
  gap: 10px;
}
.scSelected {
  margin-right: 6px;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.55);
}

.scBody {
  display: flex;
  flex: 1;
  min-height: 0;
  overflow: hidden;
}
.scSide {
  width: 160px;
  flex: 0 0 160px;
  display: flex;
  flex-direction: column;
  padding: 12px 0;
  border-right: 1px solid #f0f0f0;
}
.scSideTitle {
  padding: 0 16px 8px;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.45);
}
.scConnList {
  flex: 1;
  overflow-y: auto;
  scrollbar-width: none;
}
.scConnList::-webkit-scrollbar {
  display: none;
}
.scConnItem {
  padding: 8px 14px;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.75);
  cursor: pointer;
  border-left: 2px solid transparent;
}
.scConnItem:hover {
  background: #f7faff;
}
.scConnItem.is-active {
  background: #eaf3ff;
  color: #247fff;
  border-left-color: #247fff;
  font-weight: 500;
}
.scConnMeta {
  padding: 10px 16px 0;
  font-size: 12px;
  line-height: 20px;
  color: rgba(26, 26, 26, 0.4);
  border-top: 1px solid #f5f5f5;
}

.scMain {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  padding: 10px 14px 0;
  overflow: hidden;
}
.scToolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding-bottom: 10px;
}
.scMainTitle {
  font-size: 13px;
  color: rgba(26, 26, 26, 0.45);
}
.scSearch {
  display: flex;
  align-items: center;
  gap: 10px;
}
.scRefresh {
  font-size: 15px;
  color: rgba(26, 26, 26, 0.55);
  cursor: pointer;
}
.scRefresh:hover {
  color: #247fff;
}
.scSearch .ant-input-affix-wrapper {
  width: 220px;
}

.scChips {
  flex: 1;
  display: grid;
  grid-template-columns: repeat(6, minmax(0, 1fr));
  grid-auto-rows: minmax(30px, auto);
  grid-auto-flow: row;
  gap: 6px;
  align-content: start;
  overflow: hidden;
  padding: 2px 2px 8px;
  scrollbar-width: none;
}
.scChips::-webkit-scrollbar {
  display: none;
}
.scChip {
  display: flex;
  align-items: flex-start;
  gap: 5px;
  width: 100%;
  min-width: 0;
  height: auto;
  min-height: 30px;
  padding: 5px 7px;
  border: 1px solid #e6f4fc;
  border-radius: 4px;
  background: #e6f4fc;
  color: rgba(26, 26, 26, 0.82);
  font-size: 12px;
  line-height: 15px;
  text-align: left;
  cursor: pointer;
  transition: background 0.15s, border-color 0.15s;
}
.scChip span {
  overflow: visible;
  text-overflow: clip;
  white-space: normal;
  word-break: break-all;
}
.scChip:hover {
  background: #d8eefe;
  border-color: #b9ddf8;
}
.scChip.is-selected {
  background: #cfe8ff;
  border-color: #247fff;
  color: #1668dc;
}
.scChip.is-added,
.scChip.is-added:hover {
  background: #f2f2f2;
  border-color: #f2f2f2;
  color: #bfbfbf;
  cursor: not-allowed;
}
.scChipIcon {
  color: #247fff;
  font-size: 13px;
}
.scChip.is-added .scChipIcon {
  color: #c8c8c8;
}

.scEmpty {
  width: 100%;
  padding: 48px 0;
  text-align: center;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.4);
}
.scEmpty.is-error {
  color: #ff4d4f;
}

.scPager {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 0 14px;
  border-top: 1px solid #f5f5f5;
}
.scPagerLeft {
  display: flex;
  gap: 8px;
}

.moveHint {
  margin-bottom: 10px;
  font-size: 13px;
  color: rgba(26, 26, 26, 0.75);
}

.moveTip {
  margin-top: 8px;
  font-size: 12px;
  color: rgba(26, 26, 26, 0.45);
}
</style>
