<template>
  <PageShell title="同步增量日志">
    <template #actions>
      <a-button @click="loadAll">刷新</a-button>
    </template>

    <div class="lp-resource">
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
                  :class="['lp-searchScopeItem', searchField === option.value ? 'is-active' : '']"
                  @click="searchField = option.value"
                >
                  {{ option.label }}
                </div>
              </div>
            </template>
          </a-dropdown>
          <a-input v-model:value="treeKeyword" placeholder="搜索连接 / 库 / 表" allow-clear />
          <a-dropdown v-model:open="filterOpen" trigger="click" placement="bottomLeft" :overlay-style="{ zIndex: 2100 }">
            <FilterOutlined
              :class="['lp-searchSuffix', statusFilter !== 'all' || typeFilter !== 'all' ? 'is-active' : '']"
            />
            <template #overlay>
              <div class="lp-filterPanel">
                <div
                  v-for="option in STATUS_OPTIONS"
                  :key="option.value"
                  :class="['lp-filterOption', statusFilter === option.value ? 'is-active' : '']"
                  @click="setStatusFilter(option.value)"
                >
                  <span class="lp-filterDot" />{{ option.label }}
                </div>
                <div class="lp-filterDivider" />
                <div
                  v-for="option in TYPE_OPTIONS"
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
              class="lp-searchResult is-plain"
              @click="onSearchResultClick(item)"
            >
              <span class="lp-searchResultIcon">
                <FolderFilled v-if="item.type === 'folder'" style="color: #f7b500; font-size: 14px" />
                <TableOutlined v-else-if="item.type === 'table'" style="color: #247fff; font-size: 15px" />
                <DatabaseOutlined v-else style="color: #247fff; font-size: 14px" />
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
            @select="onSelect"
          >
            <template #title="node">
              <span class="lp-treeNode">
                <span class="lp-treeIconSlot">
                  <HomeFilled v-if="node.type === 'root'" class="lp-homeIcon" style="font-size: 14px" />
                  <FolderFilled v-else-if="node.type === 'folder'" style="color: #f7b500; font-size: 14px" />
                  <TableOutlined v-else-if="node.type === 'table'" style="color: #247fff; font-size: 15px" />
                  <DatabaseOutlined v-else style="color: #247fff; font-size: 14px" />
                </span>
                <span class="lp-treeTextWrap">
                  <span class="lp-treeNodeLabel" :title="String(node.title)">{{ node.title }}</span>
                </span>
              </span>
            </template>
          </a-tree>
          <div v-if="!sourceTables.length && !customTables.length" class="lp-treeEmptyTip">
            还没有数据表，请先在「数据源数据」或「自建数据」接入。
          </div>
        </div>
      </div>

      <div class="lp-resourceRight">
        <div class="lp-crumb">
          <span class="lp-link" @click="selectAll">全部日志</span>
          <span v-if="selectionLabel">
            <span style="margin: 0 4px">/</span>
            <span>{{ selectionLabel }}</span>
          </span>
        </div>
        <div class="lp-rightHeader">
          <div class="lp-resTitleRow">
            <span class="lp-resTitle">
              <FileTextOutlined style="color: #247fff" />
              同步增量日志
            </span>
          </div>
          <span class="lp-resMeta lp-resMetaBelow">
            <span>日志 {{ filteredLogs.length }} 条</span>
            <span>数据表 {{ sourceTables.length + customTables.length }} 张</span>
          </span>
        </div>

        <FilterBar>
          <span class="lp-filterLabel">关键词:</span>
          <a-input v-model:value="keyword" placeholder="表名 / 连接 / 说明" allow-clear style="width: 220px" />
          <span class="lp-filterLabel">状态:</span>
          <a-select v-model:value="statusFilter" style="width: 120px" :options="STATUS_OPTIONS" />
          <span class="lp-filterLabel">类型:</span>
          <a-select v-model:value="typeFilter" style="width: 120px" :options="TYPE_OPTIONS" />
          <div class="lp-spacer" />
          <button type="button" class="lp-iconBtn" @click="loadAll">⟳ 刷新</button>
          <DensitySeg v-model:value="density" />
        </FilterBar>

        <div class="lp-tableWrap">
          <a-table
            class="lp-table"
            row-key="id"
            :size="tableSize"
            :loading="loading"
            :columns="columns"
            :data-source="pagedLogs"
            :pagination="false"
            :scroll="{ x: 1200, y: 'calc(100vh - 360px)' }"
          >
            <template #bodyCell="{ column, record }">
              <template v-if="column.key === 'table'">
                <div class="sl-tableCell">
                  <span class="sl-tableName">{{ record.displayName || record.tableName || '-' }}</span>
                  <span v-if="record.displayName && record.displayName !== record.tableName" class="sl-tableRaw">
                    {{ record.tableName }}
                  </span>
                </div>
              </template>
              <template v-else-if="column.key === 'status'">
                <a-tag :color="statusColor(record.status)">{{ statusText(record.status) }}</a-tag>
              </template>
              <template v-else-if="column.key === 'jobType'">
                {{ typeText(record.jobType) }}
              </template>
              <template v-else-if="column.key === 'duration'">
                {{ durationText(record) }}
              </template>
              <template v-else-if="column.key === 'message'">
                <span :title="record.message" class="sl-message">{{ record.message || '-' }}</span>
              </template>
            </template>
            <template #emptyText><EmptyBlock text="暂无同步增量日志" /></template>
          </a-table>
        </div>
        <TableFooter
          v-model:page="page"
          v-model:page-size="pageSize"
          :total="filteredLogs.length"
          :total-text="`共 ${filteredLogs.length} 条日志`"
        />
      </div>
    </div>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, ref } from 'vue';
import { message } from 'ant-design-vue';
import {
  DatabaseOutlined,
  DownOutlined,
  FileTextOutlined,
  FilterOutlined,
  FolderFilled,
  HomeFilled,
  SearchOutlined,
  TableOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import LeftCollapseToggle from '../../components/live/LeftCollapseToggle.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import {
  customTableApi,
  dataSourceApi,
  dataSourceFolderApi,
  syncLogApi,
  type CustomTableItem,
  type DataSourceTable,
  type SyncLogItem,
} from '../../api';

type Filter = {
  tableId?: string;
  tableKind?: 'source' | 'custom';
  connectionName?: string;
  databaseName?: string;
  folderPath?: string;
};

type FolderItem = { id: string; name: string; folder: string };

const sourceTables = ref<DataSourceTable[]>([]);
const customTables = ref<CustomTableItem[]>([]);
const customFolders = ref<string[]>([]);
const sourceFolders = ref<{ databaseName: string; path: string }[]>([]);
const logs = ref<SyncLogItem[]>([]);
const loading = ref(false);
const treeKeyword = ref('');
const keyword = ref('');
const statusFilter = ref('all');
const typeFilter = ref('all');
const selectedKey = ref('all');
const selectedLabel = ref('');
const activeFilter = ref<Filter>({});
const expandedKeys = ref<string[]>([]);
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);
const tableSize = computed<'small' | 'middle' | 'large'>(() =>
  density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle',
);

const STATUS_OPTIONS = [
  { label: '全部', value: 'all' },
  { label: '成功', value: 'success' },
  { label: '失败', value: 'error' },
  { label: '进行中', value: 'running' },
];
const TYPE_OPTIONS = [
  { label: '全部', value: 'all' },
  { label: '全量', value: 'FULL' },
  { label: '增量', value: 'INCR' },
  { label: '订阅', value: 'SUB' },
];

const filterMap = new Map<string, Filter>();

const SEARCH_FIELD_OPTIONS = [
  { value: 'all', label: '全部' },
  { value: 'name', label: '按名称' },
  { value: 'desc', label: '按描述' },
] as const;
const searchField = ref<'all' | 'name' | 'desc'>('all');
const filterOpen = ref(false);
const searchMode = computed(() => treeKeyword.value.trim().length > 0);
const setStatusFilter = (value: string) => {
  statusFilter.value = value;
  page.value = 1;
  filterOpen.value = false;
};
const setTypeFilter = (value: string) => {
  typeFilter.value = value;
  page.value = 1;
  filterOpen.value = false;
};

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
  return parts.length ? parts : [{ text, match: false }];
};

const matchesKeyword = (text: string, kw: string) => !kw || text.toLowerCase().includes(kw);

/** 把扁平表按 folder 路径还原成文件夹树 + 表叶子。 */
const renderTables = (
  items: FolderItem[],
  kind: 'source' | 'custom',
  scope: string,
  rawKw: string,
  folderPaths: string[] = [],
): any[] => {
  interface FolderNode {
    name: string;
    path: string;
    children: Map<string, FolderNode>;
    tables: FolderItem[];
  }
  const root: FolderNode = { name: '', path: '', children: new Map(), tables: [] };
  const ensureFolder = (path: string) => {
    const parts = path.split('/').map((part) => part.trim()).filter(Boolean);
    let node = root;
    parts.forEach((part) => {
      if (!node.children.has(part)) {
        node.children.set(part, {
          name: part,
          path: node.path ? `${node.path}/${part}` : part,
          children: new Map(),
          tables: [],
        });
      }
      node = node.children.get(part)!;
    });
  };
  folderPaths.forEach(ensureFolder);
  items.forEach((item) => {
    const parts = String(item.folder || '')
      .split('/')
      .map((part) => part.trim())
      .filter(Boolean);
    let node = root;
    parts.forEach((part) => {
      if (!node.children.has(part)) {
        node.children.set(part, {
          name: part,
          path: node.path ? `${node.path}/${part}` : part,
          children: new Map(),
          tables: [],
        });
      }
      node = node.children.get(part)!;
    });
    node.tables.push(item);
  });
  const walk = (node: FolderNode): any[] => {
    const folders = Array.from(node.children.values())
      .filter((child) => matchesKeyword(child.name, rawKw) || hasMatchingTable(child))
      .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'))
      .map((child) => {
        const key = `folder:${scope}:${child.path}`;
        const ids = collectTableIds(child);
        filterMap.set(key, {
          tableKind: kind,
          folderPath: child.path,
          ...(kind === 'source' ? parseScope(scope) : {}),
          tableId: ids.length === 1 ? ids[0] : undefined,
        } as Filter);
        return {
          key,
          title: child.name,
          type: 'folder',
          children: walk(child),
        };
      });
    const leaves = node.tables
      .filter((item) => matchesKeyword(item.name, rawKw))
      .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'))
      .map((item) => {
        const key = `table:${kind}:${item.id}`;
        filterMap.set(key, { tableId: item.id, tableKind: kind });
        return { key, title: item.name, type: 'table', isLeaf: true };
      });
    return [...folders, ...leaves];
  };
  const hasMatchingTable = (node: FolderNode): boolean =>
    node.tables.some((item) => matchesKeyword(item.name, rawKw)) ||
    Array.from(node.children.values()).some(hasMatchingTable);
  const collectTableIds = (node: FolderNode): string[] => [
    ...node.tables.map((item) => item.id),
    ...Array.from(node.children.values()).flatMap(collectTableIds),
  ];
  return walk(root);
};

const parseScope = (scope: string): Filter => {
  const [connectionName, databaseName] = scope.split('||');
  return { connectionName, databaseName };
};

const buildSyncTree = (rawKw: string) => {
  filterMap.clear();
  const customNode = {
    key: 'custom',
    title: '自建数据库',
    type: 'db',
    children: renderTables(
      customTables.value.map((item) => ({ id: item.id, name: item.name, folder: item.folder })),
      'custom',
      'custom||',
      rawKw,
      customFolders.value,
    ),
  };
  filterMap.set('custom', { tableKind: 'custom' });

  const groups = new Map<string, { id: string; name: string; databases: Map<string, DataSourceTable[]> }>();
  sourceTables.value.forEach((table) => {
    const connectionKey = table.connectionId || table.connectionName || 'unknown';
    if (!groups.has(connectionKey)) {
      groups.set(connectionKey, {
        id: connectionKey,
        name: table.connectionName || table.databaseName || connectionKey,
        databases: new Map(),
      });
    }
    const group = groups.get(connectionKey)!;
    const database = table.databaseName || '默认库';
    if (!group.databases.has(database)) group.databases.set(database, []);
    group.databases.get(database)!.push(table);
  });

  const connectionNodes = Array.from(groups.values())
    .sort((a, b) => a.name.localeCompare(b.name, 'zh-CN'))
    .map((group) => {
      const connectionKey = `conn:${group.id}`;
      filterMap.set(connectionKey, { connectionName: group.name });
      const databaseNodes = Array.from(group.databases.entries())
        .sort((a, b) => a[0].localeCompare(b[0], 'zh-CN'))
        .map(([database, tables]) => {
          const databaseKey = `db:${group.id}:${database}`;
          filterMap.set(databaseKey, { connectionName: group.name, databaseName: database });
          return {
            key: databaseKey,
            title: database,
            type: 'db',
            children: renderTables(
              tables.map((table) => ({
                id: table.id,
                name: table.displayName || table.tableName,
                folder: table.folder,
              })),
              'source',
              `${group.name}||${database}`,
              rawKw,
              sourceFolders.value.filter((folder) => folder.databaseName === database).map((folder) => folder.path),
            ),
          };
        });
      return {
        key: connectionKey,
        title: group.name,
        type: 'conn',
        children: databaseNodes,
      };
    });

  return [{ key: 'all', title: '全部日志', type: 'root', children: [customNode, ...connectionNodes] }];
};

const treeData = computed(() => buildSyncTree(treeKeyword.value));

const collectExpandableKeys = (nodes: any[]): string[] =>
  nodes.flatMap((node) =>
    Array.isArray(node.children) && node.children.length
      ? [String(node.key), ...collectExpandableKeys(node.children)]
      : [],
  );

/** 只读页：搜索时展示扁平结果（名称 + 路径），不提供行操作 */
const searchResults = computed<any[]>(() => {
  const kw = treeKeyword.value.trim().toLowerCase();
  if (!kw) return [];
  const field = searchField.value;
  const hit = (title: string, subtitle: string) => {
    const name = title.toLowerCase();
    const path = subtitle.toLowerCase();
    if (field === 'name') return name.includes(kw);
    if (field === 'desc') return path.includes(kw);
    return name.includes(kw) || path.includes(kw);
  };
  const out: any[] = [];
  const walk = (nodes: any[], parents: string[]) => {
    nodes.forEach((node) => {
      const subtitle = ['全部日志', ...parents].join(' / ');
      if (node.type !== 'root' && hit(String(node.title ?? ''), subtitle)) {
        out.push({ ...node, subtitle });
      }
      if (Array.isArray(node.children)) walk(node.children, [...parents, String(node.title ?? '')]);
    });
  };
  walk(buildSyncTree(''), []);
  return out;
});

const filteredLogs = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  const filter = activeFilter.value;
  return logs.value.filter((log) => {
    if (statusFilter.value !== 'all' && log.status !== statusFilter.value) return false;
    if (typeFilter.value !== 'all' && log.jobType !== typeFilter.value) return false;
    if (filter.tableId && log.tableId !== filter.tableId && log.customTableId !== filter.tableId) return false;
    if (filter.tableKind && log.tableKind && log.tableKind !== filter.tableKind) return false;
    if (filter.connectionName && log.connectionName !== filter.connectionName) return false;
    if (filter.databaseName && log.databaseName !== filter.databaseName) return false;
    if (filter.folderPath) {
      const inFolder = (folder: string) =>
        folder === filter.folderPath || folder.startsWith(`${filter.folderPath}/`);
      const ids = new Set<string>([
        ...sourceTables.value.filter((table) => inFolder(table.folder || '')).map((table) => table.id),
        ...customTables.value.filter((table) => inFolder(table.folder || '')).map((table) => table.id),
      ]);
      if (!ids.has(log.tableId) && !ids.has(log.customTableId || '')) return false;
    }
    if (!kw) return true;
    return `${log.displayName} ${log.tableName} ${log.connectionName} ${log.databaseName} ${log.message || ''}`
      .toLowerCase()
      .includes(kw);
  });
});
const pagedLogs = computed(() => {
  const start = (page.value - 1) * pageSize.value;
  return filteredLogs.value.slice(start, start + pageSize.value);
});
const selectionLabel = computed(() => selectedLabel.value);

const columns = [
  { title: '开始时间', dataIndex: 'startAt', key: 'startAt', width: 170 },
  { title: '数据表', dataIndex: 'displayName', key: 'table', width: 240 },
  { title: '连接', dataIndex: 'connectionName', key: 'connectionName', width: 160 },
  { title: '数据库', dataIndex: 'databaseName', key: 'databaseName', width: 150 },
  { title: '类型', dataIndex: 'jobType', key: 'jobType', width: 90 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '影响行数', dataIndex: 'rowsAffected', key: 'rowsAffected', width: 100 },
  { title: '耗时', key: 'duration', width: 100 },
  { title: '说明', dataIndex: 'message', key: 'message' },
];

const statusColor = (status: string) =>
  status === 'success' ? 'green' : status === 'error' || status === 'failed' ? 'red' : 'blue';
const statusText = (status: string) =>
  status === 'success'
    ? '成功'
    : status === 'error' || status === 'failed'
      ? '失败'
      : status === 'running'
        ? '进行中'
        : status || '-';
const typeText = (type: string) =>
  type === 'FULL' ? '全量' : type === 'INCR' ? '增量' : type === 'SUB' ? '订阅' : type || '-';
const durationText = (log: SyncLogItem) => {
  if (!log.startAt || !log.endAt) return '-';
  const start = new Date(log.startAt.replace(/-/g, '/')).getTime();
  const end = new Date(log.endAt.replace(/-/g, '/')).getTime();
  if (!Number.isFinite(start) || !Number.isFinite(end) || end < start) return '-';
  const seconds = Math.max(0, Math.round((end - start) / 1000));
  return seconds < 60 ? `${seconds} 秒` : `${Math.floor(seconds / 60)} 分 ${seconds % 60} 秒`;
};

const loadTables = async () => {
  try {
    const [source, custom, customFoldersRes, sourceFoldersRes] = await Promise.all([
      dataSourceApi.list({ page: 1, pageSize: 1000 }),
      customTableApi.list({ page: 1, pageSize: 1000 }),
      customTableApi.folders(),
      dataSourceFolderApi.list(),
    ]);
    sourceTables.value = source.list || [];
    customTables.value = custom.list || [];
    customFolders.value = (customFoldersRes || []).map((folder) => folder.path);
    sourceFolders.value = sourceFoldersRes || [];
    expandedKeys.value = ['all', ...collectExpandableKeys(treeData.value)];
  } catch (error) {
    message.error(`数据表加载失败：${(error as Error).message}`);
  }
};

const loadLogs = async () => {
  loading.value = true;
  try {
    logs.value = await syncLogApi.list({ limit: 1000 });
    page.value = 1;
  } catch (error) {
    message.error(`同步日志加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const loadAll = async () => {
  await loadTables();
  await loadLogs();
};

const updateSelection = (key: string, label = '') => {
  selectedKey.value = key;
  selectedLabel.value = label;
  activeFilter.value = filterMap.get(key) || {};
  page.value = 1;
};

const onExpand = (keys: any[]) => {
  expandedKeys.value = keys.map((key) => String(key));
};
const onSelect = (keys: any[], info: any) => {
  if (!keys.length) return;
  const key = String(keys[0]);
  const node = info?.node?.dataRef ?? info?.node ?? {};
  if (node.type === 'table') {
    updateSelection(key, String(info?.node?.title || ''));
    return;
  }
  const wasSelected = selectedKey.value === key;
  const isExpanded = expandedKeys.value.includes(key);
  updateSelection(key, String(info?.node?.title || ''));
  if (key === 'all') {
    expandedKeys.value = ['all'];
    return;
  }
  if (wasSelected && isExpanded) {
    expandedKeys.value = expandedKeys.value.filter((item) => String(item) !== key);
  } else {
    expandedKeys.value = Array.from(new Set([...expandedKeys.value, key]));
  }
};
const selectAll = () => {
  updateSelection('all', '');
};

/** 点击扁平搜索结果 —— 清空搜索并切换到对应节点 */
const onSearchResultClick = (item: any) => {
  const key = String(item.key ?? '');
  if (!key) return;
  treeKeyword.value = '';
  nextTick(() => updateSelection(key, String(item.title ?? '')));
};

onMounted(loadAll);
</script>

<style scoped>
.sl-tableCell {
  display: flex;
  flex-direction: column;
  line-height: 18px;
}
.sl-tableName {
  color: rgba(26, 26, 26, 0.88);
}
.sl-tableRaw {
  font-size: 12px;
  color: rgba(26, 26, 26, 0.4);
}
.sl-message {
  display: inline-block;
  max-width: 420px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  vertical-align: middle;
}
</style>
