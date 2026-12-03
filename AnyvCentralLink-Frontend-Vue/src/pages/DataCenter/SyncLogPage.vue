<template>
  <PageShell title="同步增量日志">
    <template #actions>
      <a-button @click="loadAll">刷新</a-button>
    </template>

    <div class="lp-resource">
      <div class="lp-resourceLeft">
        <div class="lp-searchBox">
          <SearchOutlined class="lp-searchIcon" />
          <a-input v-model:value="treeKeyword" placeholder="搜索连接 / 数据表" allow-clear />
        </div>
        <div class="lp-tree lp-treeBox lp-treeHideSwitcher">
          <a-tree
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
                  <TableOutlined v-else-if="node.type === 'table'" style="color: #247fff; font-size: 15px" />
                  <DatabaseOutlined v-else style="color: #247fff; font-size: 14px" />
                </span>
                <span class="lp-treeTextWrap">
                  <span class="lp-treeNodeLabel" :title="String(node.title)">{{ node.title }}</span>
                </span>
              </span>
            </template>
          </a-tree>
          <div v-if="!tables.length" class="lp-treeEmptyTip">还没有数据源表，请先在「数据源数据」接入。</div>
        </div>
      </div>

      <div class="lp-resourceRight">
        <div class="lp-crumb">
          <span class="lp-link" @click="selectAll">全部同步</span>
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
            <span>数据表 {{ tables.length }} 张</span>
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
import { computed, onMounted, ref } from 'vue';
import { message } from 'ant-design-vue';
import { DatabaseOutlined, FileTextOutlined, HomeFilled, SearchOutlined, TableOutlined } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import { dataSourceApi, syncLogApi, type DataSourceTable, type SyncLogItem } from '../../api';

const tables = ref<DataSourceTable[]>([]);
const logs = ref<SyncLogItem[]>([]);
const loading = ref(false);
const treeKeyword = ref('');
const keyword = ref('');
const statusFilter = ref('all');
const typeFilter = ref('all');
const selectedKey = ref('all');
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

const treeData = computed(() => {
  const kw = treeKeyword.value.trim().toLowerCase();
  const groups = new Map<string, { key: string; title: string; type: string; children: any[] }>();
  tables.value
    .filter((table) => {
      if (!kw) return true;
      return `${table.tableName} ${table.displayName || ''} ${table.connectionName || ''}`
        .toLowerCase()
        .includes(kw);
    })
    .forEach((table) => {
      const connKey = table.connectionId || table.connectionName || 'unknown';
      if (!groups.has(connKey)) {
        groups.set(connKey, {
          key: `conn:${connKey}`,
          title: table.connectionName || table.databaseName || connKey,
          type: 'conn',
          children: [],
        });
      }
      groups.get(connKey)!.children.push({
        key: `table:${table.id}`,
        title: table.displayName || table.tableName,
        type: 'table',
      });
    });
  const children = Array.from(groups.values());
  return [{ key: 'all', title: '全部同步', type: 'root', children }];
});

const selectedTableId = computed(() =>
  selectedKey.value.startsWith('table:') ? selectedKey.value.slice('table:'.length) : '',
);
const selectedConnectionName = computed(() => {
  if (!selectedKey.value.startsWith('conn:')) return '';
  const key = selectedKey.value.slice('conn:'.length);
  return tables.value.find((table) => (table.connectionId || table.connectionName) === key)?.connectionName || '';
});
const selectionLabel = computed(() => {
  if (selectedTableId.value) {
    const table = tables.value.find((item) => item.id === selectedTableId.value);
    return table ? table.displayName || table.tableName : '';
  }
  return selectedConnectionName.value;
});

const filteredLogs = computed(() => {
  const kw = keyword.value.trim().toLowerCase();
  return logs.value.filter((log) => {
    if (statusFilter.value !== 'all' && log.status !== statusFilter.value) return false;
    if (typeFilter.value !== 'all' && log.jobType !== typeFilter.value) return false;
    if (selectedConnectionName.value && log.connectionName !== selectedConnectionName.value) return false;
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
  status === 'success' ? 'green' : status === 'error' ? 'red' : 'blue';
const statusText = (status: string) =>
  status === 'success' ? '成功' : status === 'error' ? '失败' : status === 'running' ? '进行中' : status || '-';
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
    const result = await dataSourceApi.list({ page: 1, pageSize: 500 });
    tables.value = result.list || [];
    if (!expandedKeys.value.length) {
      expandedKeys.value = treeData.value[0]?.children?.map((node: any) => node.key) || [];
    }
  } catch (error) {
    message.error(`数据表加载失败：${(error as Error).message}`);
  }
};

const loadLogs = async () => {
  loading.value = true;
  try {
    logs.value = await syncLogApi.list({
      tableId: selectedTableId.value || undefined,
      limit: 1000,
    });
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

const onExpand = (keys: any[]) => {
  expandedKeys.value = keys.map((key) => String(key));
};
const onSelect = (keys: any[]) => {
  if (!keys.length) return;
  selectedKey.value = String(keys[0]);
  void loadLogs();
};
const selectAll = () => {
  selectedKey.value = 'all';
  void loadLogs();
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
