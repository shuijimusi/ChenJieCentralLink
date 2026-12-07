<template>
  <!-- 表结构编辑器 -->
  <div v-if="view.kind === 'editor'" class="lp-editor">
    <header class="lp-editorHeader">
      <div class="lp-editorTitleWrap">
        <span class="lp-editorTitle">{{ view.tableId ? `编辑自建表 · ${name || ''}` : '新建自建表' }}</span>
        <span class="lp-editorTag">{{ SYNC_LABEL }}</span>
      </div>
      <div class="lp-editorActions">
        <a-button @click="closeEditor">取消</a-button>
        <a-button type="primary" :loading="saving" @click="save">保存</a-button>
      </div>
    </header>

    <div class="lp-editorBody">
      <aside class="lp-editorLeft lp-sqlForm">
        <label class="lp-formLabel"><span class="lp-required">*</span>表名</label>
        <a-input v-model:value="name" placeholder="请输入表名" />

        <label class="lp-formLabel">所属目录</label>
        <a-select
          :value="folderValue || undefined"
          style="width: 100%"
          placeholder="根目录"
          allow-clear
          :options="folderOptionsMap"
          @change="(value) => (folderValue = value ? String(value) : '')"
        />

        <label class="lp-formLabel">表说明</label>
        <a-textarea v-model:value="description" :rows="3" placeholder="可选" />

        <div style="margin-top: 16px; font-size: 12px; line-height: 20px; color: rgba(26, 26, 26, 0.55)">
          表结构与字段别名为真实数据库操作；数据行请在数据库连接中维护，平台只做只读预览并自动同步为 pkl。
        </div>
        <div style="margin-top: 8px; font-size: 12px; line-height: 20px; color: rgba(26, 26, 26, 0.55)">
          保存后自动开启「{{ SYNC_LABEL }}」增量同步，部署即生效。
        </div>
      </aside>

      <section class="lp-editorMain lp-sqlMain">
        <div class="lp-previewPanel">
          <div class="lp-previewHeader">
            <span>字段定义</span>
            <a-button size="small" @click="addField">
              <template #icon><PlusOutlined /></template>
              添加字段
            </a-button>
          </div>
          <div style="padding: 8px 0">
            <a-table
              class="lp-table"
              size="small"
              row-key="key"
              :columns="fieldColumns"
              :data-source="fields"
              :pagination="false"
              :loading="editorLoading"
            >
              <template #emptyText><EmptyBlock text="请添加字段" /></template>
              <template #bodyCell="{ column, record }">
                <a-input v-if="column.key === 'name'" v-model:value="record.name" />
                <a-input v-else-if="column.key === 'alias'" v-model:value="record.alias" />
                <a-select
                  v-else-if="column.key === 'type'"
                  v-model:value="record.type"
                  style="width: 100%"
                  :options="TYPE_OPTIONS"
                />
                <span v-else-if="column.key === 'action'" class="lp-link-danger" @click="removeField(record.key)">
                  删除
                </span>
              </template>
            </a-table>
          </div>
        </div>

        <div v-if="view.tableId" class="lp-previewPanel" style="margin-top: 12px">
          <div class="lp-previewHeader">
            <span>数据预览（只读）</span>
            <span style="font-size: 12px; color: rgba(26, 26, 26, 0.45)">共 {{ preview?.total ?? 0 }} 行</span>
          </div>
          <div class="lp-previewBody">
            <a-table
              v-if="preview && preview.columns.length > 0"
              class="lp-table"
              size="small"
              row-key="__key"
              :columns="previewColumns"
              :data-source="previewRows"
              :pagination="false"
              :scroll="{ x: 'max-content', y: 240 }"
            />
            <EmptyBlock v-else text="暂无数据行，可通过数据库连接写入" />
          </div>
        </div>
      </section>
    </div>
  </div>

  <!-- 列表 -->
  <PageShell v-else title="自建数据">
    <template #actions>
      <a-button @click="docOpen = true">
        <template #icon><FileTextOutlined /></template>
        技术文档
      </a-button>
      <a-button @click="reload">
        <template #icon><ReloadOutlined /></template>
        刷新
      </a-button>
    </template>

    <div class="lp-resource">
      <LeftCollapseToggle />
      <div class="lp-resourceLeft">
        <div class="lp-leftBtns">
          <a-button class="lp-btnFolder" @click="createFolder()">
            <template #icon><FolderFilled style="color: #fab007" /></template>
            新建文件夹
          </a-button>
          <a-button type="primary" class="lp-btnDataset lp-btnAdd" @click="openEditor()">
            <template #icon><PlusOutlined /></template>
            <span>新增数据表</span>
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
            @update:value="(v) => (treeKeyword = String(v))"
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
                  v-for="option in statusOptions"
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
                <TableOutlined v-if="item.type === 'table'" style="color: #247fff; font-size: 14px" />
                <FolderFilled v-else style="color: #fec833; font-size: 16px" />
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
                  v-if="item.type === 'folder'"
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
                  v-if="item.type !== 'root'"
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
            :selected-keys="treeSelectedKeys"
            :expanded-keys="expandedKeys"
            @expand="onExpand"
            @select="onTreeSelect"
          >
            <template #title="node">
              <span :class="['lp-treeNode', node.type === 'table' ? 'lp-treeNodeLeaf' : '']">
                <span class="lp-treeIconSlot">
                  <HomeFilled v-if="node.type === 'root'" class="lp-homeIcon" style="font-size: 14px" />
                  <TableOutlined v-else-if="node.type === 'table'" style="color: #247fff; font-size: 14px" />
                  <FolderFilled v-else style="color: #fec833; font-size: 16px" />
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
                  <a-dropdown
                    v-if="node.type !== 'table'"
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
                    v-if="node.type !== 'root'"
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
        </div>
      </div>

      <div class="lp-resourceRight">
        <!-- 详情视图：点击最后一层进入，编辑需点「编辑」 -->
        <template v-if="detailTable">
          <div class="lp-crumb">
            <span class="lp-link" @click="closeDetail">全部自建数据</span>
            <span style="margin: 0 4px">/</span>
            <span style="color: var(--lp-text-secondary)">{{ detailTable.folder || '根目录' }}</span>
            <span style="margin: 0 4px">/</span>
            <span>{{ detailTable.name }}</span>
          </div>
          <div class="lp-rightHeader">
            <div class="lp-resTitleRow">
              <span class="lp-resTitle">
                <TableOutlined style="color: #247fff" />
                {{ detailTable.name }}
              </span>
              <span class="lp-resMeta">
                <span>自建数据表</span>
                <span v-if="detailTable.description">{{ detailTable.description }}</span>
                <span>字段 {{ detailPreview?.columns.length ?? detailTable.fieldCount }} 个</span>
                <span>数据 {{ detailPreview?.total ?? detailTable.rowCount }} 行</span>
                <span>创建人 {{ detailTable.owner || '-' }}</span>
                <span>更新于 {{ detailTable.updatedAt || '-' }}</span>
              </span>
            </div>
            <div class="lp-rightHeaderRight">
              <a-button @click="closeDetail">返回列表</a-button>
              <a-button danger @click="removeDetailTable">删除</a-button>
              <a-button type="primary" @click="editDetailTable">编辑</a-button>
            </div>
          </div>
          <a-tabs class="lp-previewTabs" :active-key="detailTab" @change="(key) => (detailTab = String(key))">
            <a-tab-pane key="preview" tab="数据预览" />
            <a-tab-pane key="fields" tab="数据字段" />
          </a-tabs>
          <div class="lp-tableWrap">
            <template v-if="detailTab === 'preview'">
              <EmptyBlock v-if="detailError" :text="`数据加载失败：${detailError}`" />
              <a-table
                v-else
                class="lp-table"
                size="small"
                :row-key="(_record, index) => String(index)"
                :loading="detailLoading"
                :columns="detailPreviewColumns"
                :data-source="detailPreviewRows"
                :pagination="false"
                :scroll="{ x: 'max-content', y: 'calc(100vh - 330px)' }"
              >
                <template #emptyText><EmptyBlock text="暂无数据行，可通过数据库连接写入" /></template>
              </a-table>
            </template>

            <a-table
              v-if="detailTab === 'fields'"
              class="lp-table"
              size="small"
              row-key="fieldName"
              :loading="detailLoading"
              :columns="detailFieldColumns"
              :data-source="detailFields"
              :pagination="false"
              :scroll="{ y: 'calc(100vh - 330px)' }"
            >
              <template #emptyText><EmptyBlock text="暂无字段信息" /></template>
            </a-table>
          </div>
        </template>

        <template v-else>
        <div class="lp-crumb">
          <span class="lp-link" @click="selectFolder('all')">全部自建数据</span>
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
          <div v-if="!isRoot" class="lp-rightHeaderRight">
            <a-button @click="createFolder(selectedFolder)">
              <template #icon><FolderFilled style="color: #fab007" /></template>
              新建文件夹
            </a-button>
            <a-button type="primary" class="lp-btnAdd" @click="openEditor()">
              <template #icon><PlusOutlined /></template>
              新增数据表
            </a-button>
          </div>
          <span class="lp-resMeta lp-resMetaBelow">
            <span>共 {{ meta.total }} 项</span>
            <span>文件夹 {{ meta.folders }} 个</span>
            <span>数据表 {{ meta.tables }} 个</span>
          </span>
        </div>

        <FilterBar>
          <span class="lp-filterLabel">表名:</span>
          <a-input v-model:value="keyword" placeholder="请输入表名" allow-clear style="width: 150px" @change="page = 1" />
          <span class="lp-filterLabel">同步状态:</span>
          <a-select v-model:value="statusFilter" style="width: 150px" :options="statusOptions" @change="page = 1" />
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
          <button type="button" class="lp-iconBtn" @click="reload">⟳ 刷新</button>
          <div class="lp-spacer" />
          <DensitySeg v-model:value="density" />
        </FilterBar>

        <div class="lp-tableWrap">
          <a-table
            class="lp-table"
            row-key="id"
            :size="size"
            :loading="loading"
            :columns="columns"
            :data-source="pageRows"
            :pagination="false"
            :custom-row="rowClick"
            :scroll="{ x: 1260, y: 'calc(100vh - 330px)' }"
          >
            <template #emptyText><EmptyBlock text="暂无自建表，点击「新建数据表」创建" /></template>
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
  </PageShell>

  <a-modal
    class="lp-moveModal"
    :width="540"
    :title="moveTable ? `将数据表【${moveTable.name}】移动到` : '移动到'"
    :open="Boolean(moveTable)"
    ok-text="确定"
    cancel-text="取消"
    @cancel="moveTable = null"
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
        <span class="lp-moveName">全部自建数据</span>
      </div>
      <div
        v-for="path in moveFolderOptions"
        :key="path"
        :class="['lp-moveItem', moveTo === path ? 'is-active' : '']"
        @click="moveTo = path"
      >
        <FolderFilled :style="{ color: '#fec833', fontSize: '14px' }" />
        <span class="lp-moveName" :title="path">{{ leafName(path) }}</span>
      </div>
    </div>
  </a-modal>

  <TechDocDrawer :open="docOpen" doc-id="data-flow" @close="docOpen = false" />
</template>

<script setup lang="ts">
import { computed, h, nextTick, onMounted, onUnmounted, ref, watch } from 'vue';
import { Modal, Tag, message } from 'ant-design-vue';
import {
  DeleteOutlined,
  EditOutlined,
  FileTextOutlined,
  FilterOutlined,
  FolderFilled,
  FolderOpenOutlined,
  HomeFilled,
  MoreOutlined,
  PlusOutlined,
  ReloadOutlined,
  SearchOutlined,
  DownOutlined,
  TableOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import LeftCollapseToggle from '../../components/live/LeftCollapseToggle.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import TechDocDrawer from '../../components/TechDocDrawer.vue';
import {
  customTableApi,
  type CustomTableField,
  type CustomTableItem,
  type CustomTablePreview,
  type DataFolderItem,
} from '../../api';

const SYNC_LABEL = '订阅发布（触发器）';

const STATUS_META: Record<string, { text: string; color: string }> = {
  success: { text: '已同步', color: 'success' },
  pending: { text: '待同步', color: 'processing' },
  running: { text: '同步中', color: 'processing' },
  failed: { text: '同步失败', color: 'error' },
};

const TYPE_OPTIONS = [
  { label: '文本', value: 'text' },
  { label: '整数', value: 'int' },
  { label: '小数', value: 'decimal' },
  { label: '日期', value: 'date' },
  { label: '日期时间', value: 'datetime' },
  { label: '布尔', value: 'bool' },
];

/** 左栏筛选漏斗：排序方式（对齐企业数据页） */
const SORT_OPTIONS = [
  { label: '默认', value: 'default' },
  { label: '按创建时间排序', value: 'created' },
  { label: '按编辑时间排序', value: 'updated' },
  { label: '按名称排序', value: 'name' },
];

interface FolderTreeNode {
  path: string;
  name: string;
  children: FolderTreeNode[];
}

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

interface FieldRow {
  key: string;
  id?: string;
  name: string;
  alias: string;
  type: string;
}

const folders = ref<DataFolderItem[]>([]);
const tables = ref<CustomTableItem[]>([]);
const rows = ref<CustomTableItem[]>([]);
const total = ref(0);
const loading = ref(false);
const reloadKey = ref(0);

const view = ref<{ kind: 'list' | 'editor'; tableId?: string }>({ kind: 'list' });
const docOpen = ref(false);
const selectedFolder = ref('all');
const selectedLeafKey = ref<string | null>(null);
const moveTable = ref<CustomTableItem | null>(null);
const moveTo = ref('');
const moveKeyword = ref('');
/** 文件夹选中态；重命名或点选表时高亮对应行 */
const treeSelectedKeys = computed(() => (renamingPath.value ? [renamingPath.value] : selectedLeafKey.value ? [selectedLeafKey.value] : [selectedFolder.value]));
const expandedKeys = ref<(string | number)[]>(['all']);
const treeKeyword = ref('');

const SEARCH_FIELD_OPTIONS = [
  { value: 'all', label: '全部' },
  { value: 'name', label: '按名称' },
  { value: 'desc', label: '按描述' },
] as const;

const searchField = ref<'all' | 'name' | 'desc'>('all');
const setSearchField = (field: 'all' | 'name' | 'desc') => {
  searchField.value = field;
};
const keyword = ref('');
const statusFilter = ref('all');
const sortMode = ref('default');
const filterOpen = ref(false);
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);
const renamingPath = ref<string | null>(null);
const renameValue = ref('');
const renameDone = ref(false);
const renameInputRef = ref<any>(null);

const reload = () => (reloadKey.value += 1);

/** 目录树与统计所需的全量数据（仅数据变更时拉取，翻页/筛选不再重复拉） */
const fetchTree = async () => {
  const [folderResult, allResult] = await Promise.all([
    customTableApi.folders(),
    customTableApi.list({ page: 1, pageSize: 1000 }),
  ]);
  folders.value = folderResult;
  tables.value = allResult.list;
};

/** 右侧列表数据（翻页、关键词、目录变化时拉取） */
const fetchList = () =>
  customTableApi.list({
    page: page.value,
    pageSize: pageSize.value,
    keyword: keyword.value || undefined,
    folder: selectedFolder.value === 'all' ? undefined : selectedFolder.value,
  });

const load = async () => {
  loading.value = true;
  try {
    const [, listResult] = await Promise.all([fetchTree(), fetchList()]);
    rows.value = listResult.list;
    total.value = listResult.total;
  } catch (error) {
    message.error(`自建数据加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const loadList = async () => {
  loading.value = true;
  try {
    const listResult = await fetchList();
    rows.value = listResult.list;
    total.value = listResult.total;
  } catch (error) {
    message.error(`自建数据加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

onMounted(load);
watch(reloadKey, load);
watch([page, pageSize, selectedFolder], loadList);

/** 关键词防抖，避免每次按键都触发接口请求 */
let keywordTimer: number | undefined;
watch(keyword, () => {
  window.clearTimeout(keywordTimer);
  keywordTimer = window.setTimeout(() => {
    if (page.value !== 1) page.value = 1;
    else void loadList();
  }, 300);
});

const folderPaths = computed(() => {
  const paths = new Set<string>();
  const addPath = (path: string) => {
    const parts = path.split('/').filter(Boolean);
    parts.forEach((_, index) => paths.add(parts.slice(0, index + 1).join('/')));
  };
  folders.value.forEach((item) => addPath(item.path));
  tables.value.forEach((table) => addPath(table.folder || ''));
  return Array.from(paths);
});

const folderTree = computed(() => buildFolderTree(folderPaths.value));

const tablesByFolder = computed(() => {
  const map = new Map<string, CustomTableItem[]>();
  tables.value.forEach((table) => {
    const folder = table.folder || '';
    if (!map.has(folder)) map.set(folder, []);
    map.get(folder)!.push(table);
  });
  return map;
});

const pageRows = computed(() => {
  const filtered = rows.value.filter((row) => statusFilter.value === 'all' || row.syncStatus === statusFilter.value);
  const byText = (a?: string, b?: string) => String(a ?? '').localeCompare(String(b ?? ''));
  if (sortMode.value === 'created') return [...filtered].sort((a, b) => byText(b.createdAt, a.createdAt));
  if (sortMode.value === 'updated') return [...filtered].sort((a, b) => byText(b.updatedAt, a.updatedAt));
  if (sortMode.value === 'name') return [...filtered].sort((a, b) => byText(a.name, b.name));
  return filtered;
});

const size = computed<'small' | 'middle' | 'large'>(() =>
  density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle',
);
const isRoot = computed(() => selectedFolder.value === 'all');
const currentName = computed(() => (isRoot.value ? '全部自建数据' : leafName(selectedFolder.value)));
const breadcrumb = computed(() => (isRoot.value ? [] : selectedFolder.value.split('/')));
const meta = computed(() =>
  isRoot.value
    ? { total: tables.value.length + folderPaths.value.length, folders: folderPaths.value.length, tables: tables.value.length }
    : {
        total:
          tables.value.filter((t) => t.folder === selectedFolder.value).length +
          folderPaths.value.filter((p) => parentPathOf(p) === selectedFolder.value).length,
        folders: folderPaths.value.filter((p) => parentPathOf(p) === selectedFolder.value).length,
        tables: tables.value.filter((t) => t.folder === selectedFolder.value).length,
      },
);

const statusOptions = [
  { label: '全部', value: 'all' },
  { label: '已同步', value: 'success' },
  { label: '待同步', value: 'pending' },
  { label: '同步失败', value: 'failed' },
];

/** 左栏筛选漏斗切换类型（与右侧同步状态下拉共用同一状态） */
const setStatusFilter = (value: string) => {
  statusFilter.value = value;
  page.value = 1;
  filterOpen.value = false;
};

/* ------------------------------ 目录操作 ------------------------------ */

const selectFolder = (path: string) => {
  selectedLeafKey.value = null;
  closeDetail();
  selectedFolder.value = path;
  page.value = 1;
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

const onExpand = (keys: (string | number)[]) => {
  expandedKeys.value = keys;
};

/** 根节点下新建时不传父目录 */
const createSubFolder = (node: any) => {
  // 搜索态下先退出搜索，保证新建后的目录树与重命名输入框能立即渲染
  if (searchMode.value) treeKeyword.value = '';
  void createFolder(node?.type === 'root' ? undefined : String(node?.key ?? ''));
};

/** 表叶子节点内联重命名 */
const startTableRename = (row: CustomTableItem) => {
  renamingPath.value = `table:${row.id}`;
  renameValue.value = row.name;
  renameDone.value = false;
  document.removeEventListener('mousedown', onRenameOutside, true);
  window.setTimeout(() => document.addEventListener('mousedown', onRenameOutside, true), 0);
  nextTick(() => focusRenameInput());
};

/** 自建表改名/移动需要带完整字段，先取详情再提交 */
const updateCustomTableMeta = async (id: string, patch: { name?: string; folder?: string }) => {
  const detail = await customTableApi.detail(id);
  await customTableApi.update(id, {
    name: patch.name ?? detail.table.name,
    folder: patch.folder !== undefined ? patch.folder : detail.table.folder,
    description: detail.table.description,
    fields: detail.fields.map((field) => ({
      id: field.id,
      name: field.name,
      alias: field.alias,
      type: field.type,
    })),
  });
};

const startRename = (path: string) => {
  renamingPath.value = path;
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

/** 点击别处或按 Esc：立即取消编辑态，不保留输入框 */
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

const createFolder = async (parent?: string) => {
  const parentPath = parent ?? (selectedFolder.value === 'all' ? '' : selectedFolder.value);
  const suffix = Math.random().toString(36).slice(2, 7).toUpperCase();
  const path = parentPath ? `${parentPath}/新建文件夹_${suffix}` : `新建文件夹_${suffix}`;
  try {
    await customTableApi.addFolder(path);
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

const commitRename = async (path: string) => {
  if (renameDone.value) return;
  renameDone.value = true;
  const name = renameValue.value.trim();
  renamingPath.value = null;
  unbindRenameOutside();
  // 表节点重命名
  if (path.startsWith('table:')) {
    const row = tables.value.find((item) => item.id === path.slice(6));
    if (!row || !name || name === row.name) return;
    try {
      await updateCustomTableMeta(row.id, { name });
    } catch (error) {
      message.error(`重命名失败：${(error as Error).message}`);
      return;
    }
    reload();
    if (detailTable.value?.id === row.id) detailTable.value = { ...detailTable.value, name };
    message.success('数据表已重命名');
    return;
  }
  if (!name || name === leafName(path)) return;
  try {
    await customTableApi.renameFolder(path, name);
  } catch (error) {
    message.error(`重命名失败：${(error as Error).message}`);
    return;
  }
  const newPath = parentPathOf(path) ? `${parentPathOf(path)}/${name}` : name;
  if (selectedFolder.value === path || selectedFolder.value.startsWith(`${path}/`)) selectedFolder.value = newPath;
  reload();
  message.success('文件夹已重命名');
};

const removeFolder = (path: string) => {
  Modal.confirm({
    title: '删除文件夹',
    content: `确定删除文件夹「${leafName(path)}」吗？其中的自建表会移动到上级目录。`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await customTableApi.removeFolder(path);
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

const deleteTable = (record: CustomTableItem) => {
  Modal.confirm({
    title: '删除自建表',
    content: `确定删除「${record.name}」吗？该操作会真实删除数据库中的表结构与数据。`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await customTableApi.remove(record.id);
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
        return;
      }
      if (detailTable.value?.id === record.id) closeDetail();
      reload();
      message.success('已删除');
    },
  });
};

const syncTable = async (record: CustomTableItem) => {
  try {
    await customTableApi.sync(record.id);
    message.success('已提交同步');
    reload();
  } catch (error) {
    message.error(`同步失败：${(error as Error).message}`);
  }
};

/* ------------------------------ 表格列 ------------------------------ */

const columns: any[] = [
  {
    title: '表名',
    dataIndex: 'name',
    width: 220,
    sorter: (a: any, b: any) => String(a.name).localeCompare(String(b.name)),
    customRender: ({ text, record }: any) =>
      h(
        'span',
        {
          class: 'lp-tableName lp-namePrimary',
          title: text,
          onClick: () => openDetail(record),
        },
        text,
      ),
  },
  {
    title: '目录',
    dataIndex: 'folder',
    width: 180,
    ellipsis: true,
    customRender: ({ text }: any) => text || '根目录',
  },
  { title: '字段数', dataIndex: 'fieldCount', width: 90, align: 'right' },
  { title: '数据行数', dataIndex: 'rowCount', width: 110, align: 'right' },
  { title: '同步方式', width: 190, customRender: () => SYNC_LABEL },
  {
    title: '同步状态',
    dataIndex: 'syncStatus',
    width: 120,
    customRender: ({ text }: any) =>
      h(Tag, { color: STATUS_META[text]?.color || 'default' }, () => STATUS_META[text]?.text || text || '-'),
  },
  { title: '更新时间', dataIndex: 'updatedAt', width: 175 },
  { title: '创建人', dataIndex: 'owner', width: 110, ellipsis: true },
  {
    title: '操作',
    key: 'action',
    width: 180,
    fixed: 'right',
    customRender: ({ record }: any) =>
      h('span', { class: 'lp-opGroup' }, [
        h('span', { class: 'lp-link', onClick: () => openEditor(record.id) }, '编辑'),
        h('span', { class: 'lp-link', onClick: () => syncTable(record) }, '同步'),
        h('span', { class: 'lp-link-danger', onClick: () => deleteTable(record) }, '删除'),
      ]),
  },
];

/* ------------------------------ 目录树 ------------------------------ */

const searchMode = computed(() => treeKeyword.value.trim().length > 0);

/** 搜索结果里把命中的关键词高亮 */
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

const buildTree = (kw: string) => {
  const matches = (name: string) => !kw || name.includes(kw);
  const convert = (nodes: FolderTreeNode[]): any[] =>
    nodes
      .filter((node) => {
        const childFolders = node.children.filter((child) => matches(child.name));
        const childTables = (tablesByFolder.value.get(node.path) ?? []).filter((table) => matches(table.name));
        return matches(node.name) || childFolders.length > 0 || childTables.length > 0;
      })
      .map((node) => {
        const leafTables = (tablesByFolder.value.get(node.path) ?? [])
          .filter((table) => matches(table.name))
          .map((table) => ({
            key: `table:${table.id}`,
            title: table.name,
            isLeaf: true,
            type: 'table',
            tableId: table.id,
            subtitle: table.folder ? `全部自建数据/${table.folder}` : '全部自建数据',
          }));
        const children = [...convert(node.children), ...leafTables];
        return {
          key: node.path,
          title: node.name,
          type: 'folder',
          subtitle: ['全部自建数据', parentPathOf(node.path)].filter(Boolean).join('/'),
          children: children.length ? children : undefined,
        };
      });
  // 根目录（folder 为空）的表也要挂在「全部自建数据」下，否则新增后左侧看不到
  const rootTables = (tablesByFolder.value.get('') ?? [])
    .filter((table) => matches(table.name))
    .map((table) => ({
      key: `table:${table.id}`,
      title: table.name,
      isLeaf: true,
      type: 'table',
      tableId: table.id,
      subtitle: '全部自建数据',
    }));
  return [{ key: 'all', title: '全部自建数据', type: 'root', children: [...rootTables, ...convert(folderTree.value)] }];
};

const treeData = computed<any[]>(() => buildTree(treeKeyword.value.trim()));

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

onUnmounted(() => unbindRenameOutside());

/** spec137：点击扁平搜索结果 —— 表打开详情，文件夹清空搜索后进入 */
const onSearchResultClick = (item: any) => {
  if (item.type === 'table' && item.tableId) {
    selectedLeafKey.value = String(item.key ?? `table:${item.tableId}`);
    openDetail(String(item.tableId));
    return;
  }
  treeKeyword.value = '';
  nextTick(() => selectFolder(String(item.key ?? '')));
};

const onTreeSelect = (_keys: (string | number)[], info: any) => {
  const raw = info?.node ?? {};
  const node = raw.dataRef ?? raw;
  if (node.type === 'table' && node.tableId) {
    selectedLeafKey.value = String(node.key ?? `table:${node.tableId}`);
    openDetail(String(node.tableId));
    return;
  }
  const key = String(node.key ?? '');
  if (key) toggleFolder(key);
};

const onTreeMenu = (info: any, node: any) => {
  info?.domEvent?.stopPropagation?.();
  const key = String(node.key);
  const table = node.type === 'table' ? tables.value.find((t) => t.id === node.tableId) : undefined;
  if (table) {
    if (info.key === 'edit') openEditor(table.id);
    else if (info.key === 'delete') deleteTable(table);
    else if (info.key === 'rename') {
      if (searchMode.value) treeKeyword.value = '';
      selectFolder(table.folder || 'all');
      nextTick(() => startTableRename(table));
    } else if (info.key === 'move') {
      moveTable.value = table;
      moveTo.value = table.folder || '';
      moveKeyword.value = '';
    }
    return;
  }
  if (info.key === 'rename') {
    // 搜索态下先退出搜索、选中该行，再进入编辑态
    if (searchMode.value) treeKeyword.value = '';
    selectFolder(key);
    nextTick(() => startRename(key));
  } else if (info.key === 'delete') removeFolder(key);
};

/** 「+」下拉：新建文件夹或新建数据表 */
const onPlusMenu = (info: any, node: any) => {
  info?.domEvent?.stopPropagation?.();
  const key = String(node?.key ?? '');
  if (info.key === 'folder') {
    createSubFolder(node);
    return;
  }
  if (searchMode.value) treeKeyword.value = '';
  selectFolder(key);
  nextTick(() => openEditor());
};

/** 移动弹窗可选的目录 */
const moveFolderOptions = computed(() => {
  const kw = moveKeyword.value.trim().toLowerCase();
  return folderPaths.value.filter((path) => !kw || path.toLowerCase().includes(kw));
});

const submitMove = async () => {
  if (!moveTable.value) return;
  const row = moveTable.value;
  if (moveTo.value === (row.folder || '')) {
    moveTable.value = null;
    message.info('该数据表已在目标位置');
    return;
  }
  try {
    await updateCustomTableMeta(row.id, { folder: moveTo.value });
  } catch (error) {
    message.error(`移动失败：${(error as Error).message}`);
    return;
  }
  moveTable.value = null;
  reload();
  message.success('数据表已移动');
};

/* ------------------------------ 数据表详情 ------------------------------ */

const detailTable = ref<CustomTableItem | null>(null);
const detailFields = ref<CustomTableField[]>([]);
const detailPreview = ref<CustomTablePreview | null>(null);
const detailLoading = ref(false);
const detailError = ref('');
const detailTab = ref('preview');
let detailRequestId = '';

const detailPreviewColumns = computed<any[]>(() =>
  (detailPreview.value?.columns ?? []).map((column) => ({
    title: h('span', [
      column.alias || column.name,
      h('span', { style: 'color: rgba(26,26,26,.35); font-size: 12px; margin-left: 6px' }, column.name),
    ]),
    dataIndex: column.name,
    width: 180,
    ellipsis: true,
    customRender: ({ text }: { text: unknown }) =>
      text === null || text === undefined || text === '' ? '-' : String(text),
  })),
);

const detailPreviewRows = computed(() => detailPreview.value?.rows ?? []);

const detailFieldColumns: any[] = [
  { title: '序号', width: 70, customRender: ({ index }: { index: number }) => index + 1 },
  { title: '字段名', dataIndex: 'fieldName', width: 220, ellipsis: true },
  { title: '字段别名', dataIndex: 'fieldAlias', width: 220, ellipsis: true },
  { title: '数据类型', dataIndex: 'dataType', width: 140 },
];

/** spec168：整行点击 = 点击左栏对应行（详情 + 左栏选中） */
const rowClick = (record: CustomTableItem) => ({
  onClick: (event: MouseEvent) => {
    const target = event.target as HTMLElement | null;
    if (target?.closest('a,button,input,label,.ant-checkbox-wrapper,.ant-dropdown,.ant-tag,.lp-link,.lp-tableName')) {
      return;
    }
    void openDetail(record);
  },
});

/** 打开详情：树节点 / 表名点击进入，只读；编辑走 openEditor */
const openDetail = async (target: CustomTableItem | string) => {
  const id = typeof target === 'string' ? target : target.id;
  const known = typeof target === 'string' ? tables.value.find((item) => item.id === id) : target;
  detailRequestId = id;
  detailTable.value = known ?? null;
  selectedLeafKey.value = `table:${id}`;
  detailFields.value = [];
  detailPreview.value = null;
  detailError.value = '';
  detailTab.value = 'preview';
  detailLoading.value = true;
  try {
    const [detail, data] = await Promise.all([customTableApi.detail(id), customTableApi.preview(id, 50)]);
    if (detailRequestId !== id) return;
    detailTable.value = detail.table;
    detailFields.value = detail.fields;
    detailPreview.value = data;
  } catch (error) {
    if (detailRequestId !== id) return;
    detailError.value = (error as Error).message;
    message.error(`详情加载失败：${(error as Error).message}`);
  } finally {
    if (detailRequestId === id) detailLoading.value = false;
  }
};

const closeDetail = () => {
  detailRequestId = '';
  detailTable.value = null;
  selectedLeafKey.value = null;
  detailFields.value = [];
  detailPreview.value = null;
  detailError.value = '';
  detailLoading.value = false;
};

const removeDetailTable = () => {
  if (detailTable.value) deleteTable(detailTable.value);
};

const editDetailTable = () => {
  if (!detailTable.value) return;
  const id = detailTable.value.id;
  closeDetail();
  openEditor(id);
};

/* ------------------------------ 表结构编辑器 ------------------------------ */

const name = ref('');
const folderValue = ref('');
const description = ref('');
const fields = ref<FieldRow[]>([]);
const saving = ref(false);
const editorLoading = ref(false);
const preview = ref<CustomTablePreview | null>(null);

const folderOptionsMap = computed(() => folderPaths.value.map((path) => ({ label: path, value: path })));

const fieldColumns: any[] = [
  { title: '字段名', key: 'name', dataIndex: 'name', width: 200 },
  { title: '字段别名', key: 'alias', dataIndex: 'alias', width: 200 },
  { title: '类型', key: 'type', dataIndex: 'type', width: 160 },
  { title: '操作', key: 'action', width: 90 },
];

const previewColumns = computed<any[]>(() =>
  (preview.value?.columns || []).map((column) => ({
    title: h('span', [
      column.alias,
      h('span', { style: 'color: rgba(26,26,26,.35); font-size: 12px; margin-left: 6px' }, column.name),
    ]),
    dataIndex: column.name,
    ellipsis: true,
  })),
);

const previewRows = computed(() => (preview.value?.rows ?? []).map((row, index) => ({ ...row, __key: index })));

const addField = () => {
  const count = fields.value.length + 1;
  fields.value = [...fields.value, { key: `f${Date.now()}`, name: `field_${count}`, alias: `字段${count}`, type: 'text' }];
};

const removeField = (key: string) => {
  fields.value = fields.value.filter((item) => item.key !== key);
};

const initEditor = (tableId?: string) => {
  name.value = '';
  folderValue.value = selectedFolder.value === 'all' ? '' : selectedFolder.value;
  description.value = '';
  fields.value = [
    { key: 'f1', name: 'code', alias: '编号', type: 'text' },
    { key: 'f2', name: 'name', alias: '名称', type: 'text' },
  ];
  saving.value = false;
  preview.value = null;
  editorLoading.value = false;
  if (!tableId) return;
  editorLoading.value = true;
  Promise.all([customTableApi.detail(tableId), customTableApi.preview(tableId, 20)])
    .then(([detail, data]) => {
      if (view.value.tableId !== tableId) return;
      name.value = detail.table.name;
      folderValue.value = detail.table.folder || '';
      description.value = detail.table.description || '';
      fields.value = detail.fields.map((field: CustomTableField, index: number) => ({
        key: field.id || `f${index}`,
        id: field.id,
        name: field.fieldName,
        alias: field.fieldAlias,
        type: field.dataType || 'text',
      }));
      preview.value = data;
    })
    .catch((error) => message.error(`加载表结构失败：${(error as Error).message}`))
    .finally(() => {
      if (view.value.tableId === tableId) editorLoading.value = false;
    });
};

const openEditor = (tableId?: string) => {
  view.value = { kind: 'editor', tableId };
  initEditor(tableId);
};

const closeEditor = () => {
  view.value = { kind: 'list' };
};

const save = async () => {
  if (!name.value.trim()) {
    message.warning('请输入表名');
    return;
  }
  if (fields.value.length === 0) {
    message.warning('请至少定义一个字段');
    return;
  }
  const payload = {
    name: name.value.trim(),
    folder: folderValue.value,
    description: description.value,
    fields: fields.value.map((field) => ({
      id: field.id,
      name: field.name.trim(),
      alias: field.alias.trim(),
      type: field.type,
    })),
  };
  saving.value = true;
  try {
    if (view.value.tableId) await customTableApi.update(view.value.tableId, payload);
    else await customTableApi.create(payload);
    message.success(view.value.tableId ? '表结构已更新，并已重新开启同步' : '自建表已创建，并已开启同步');
    closeEditor();
    reload();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  } finally {
    saving.value = false;
  }
};
</script>
