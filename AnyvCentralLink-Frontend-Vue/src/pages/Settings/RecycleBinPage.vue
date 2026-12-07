<template>
  <PageShell title="回收站">
    <template #actions>
      <a-button @click="clearAll">
        <template #icon><DeleteOutlined /></template>
        清空回收站
      </a-button>
    </template>

    <FilterBar>
      <span class="lp-filterLabel">名称:</span>
      <a-input v-model:value="keyword" placeholder="请输入" allow-clear style="width: 150px" @change="page = 1" />
      <span class="lp-filterLabel">创建用户:</span>
      <a-select v-model:value="creator" placeholder="全部" style="width: 150px" :options="creatorOptions" @change="page = 1" />
      <span class="lp-filterLabel">删除用户:</span>
      <a-select v-model:value="deleter" placeholder="全部" style="width: 150px" :options="deleterOptions" @change="page = 1" />
      <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
      <a-button type="text" style="padding-inline: 8px" @click="reset">重置</a-button>
      <button type="button" class="lp-iconBtn" @click="reload">⟳ 刷新</button>
      <div class="lp-spacer" />
      <DensitySeg v-model:value="density" />
      <ColumnSetting v-model="columnVisible" :options="COLUMN_OPTIONS" />
    </FilterBar>

    <div v-if="selectedRowKeys.length > 0" style="display: flex; gap: 12px; align-items: center; padding: 0 24px 8px; font-size: 12px">
      <span style="color: rgba(26, 26, 26, 0.6)">已选择 {{ selectedRowKeys.length }} 项</span>
      <span class="lp-link" @click="handleRestore(selectedRowKeys as string[])">恢复</span>
      <span class="lp-link-danger" @click="handlePurge(selectedRowKeys as string[])">彻底删除</span>
    </div>

    <div class="lp-tableWrap">
      <a-table
        class="lp-table"
        row-key="id"
        :size="size"
        :loading="loading"
        :columns="visibleColumns"
        :data-source="pageRows"
        :pagination="false"
        :scroll="{ x: 1050, y: 'calc(100vh - 262px)' }"
        :row-selection="{ selectedRowKeys, onChange: onSelectChange, columnWidth: 40 }"
      >
        <template #emptyText><EmptyBlock text="回收站为空" /></template>
      </a-table>
    </div>
    <TableFooter v-model:page="page" v-model:page-size="pageSize" :total="total" :total-text="`共 ${total} 项数据`" />
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, onMounted, ref, watch } from 'vue';
import { Modal, message } from 'ant-design-vue';
import { DeleteOutlined, FolderOpenFilled } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import ColumnSetting, { type ColumnSettingOption } from '../../components/live/ColumnSetting.vue';
import { recycleApi, type RecycleItem } from '../../api';
import type { CrudColumn } from '../../components/live/types';

const items = ref<RecycleItem[]>([]);
const total = ref(0);
const loading = ref(false);
const refreshKey = ref(0);
const keyword = ref('');
const creator = ref('');
const deleter = ref('');
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);
const selectedRowKeys = ref<(string | number)[]>([]);

const size = computed(() => (density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle'));
const creators = computed(() => Array.from(new Set(items.value.map((i) => i.creator || '-'))));
const deleters = computed(() => Array.from(new Set(items.value.map((i) => i.deletedBy))));
const creatorOptions = computed(() => [{ label: '全部', value: 'all' }, ...creators.value.map((c) => ({ label: c, value: c }))]);
const deleterOptions = computed(() => [{ label: '全部', value: 'all' }, ...deleters.value.map((c) => ({ label: c, value: c }))]);

const pageRows = computed(() =>
  items.value.filter((i) => {
    const matchCreator = !creator.value || (i.creator || '-') === creator.value;
    const matchDeleter = !deleter.value || i.deletedBy === deleter.value;
    return matchCreator && matchDeleter;
  }),
);

const load = () => {
  loading.value = true;
  recycleApi
    .list({ page: page.value, pageSize: pageSize.value, keyword: keyword.value })
    .then((result) => {
      items.value = result.list;
      total.value = result.total;
    })
    .catch((error) => message.error(`回收站加载失败：${(error as Error).message}`))
    .finally(() => (loading.value = false));
};

onMounted(load);
watch([page, pageSize, keyword, refreshKey], load);

const reload = () => (refreshKey.value += 1);
const onSelectChange = (keys: (string | number)[]) => (selectedRowKeys.value = keys);

const handleRestore = async (ids: string[]) => {
  try {
    await recycleApi.restore(ids);
    selectedRowKeys.value = selectedRowKeys.value.filter((key) => !ids.includes(String(key)));
    message.success(ids.length > 1 ? '已批量恢复' : '已恢复');
    reload();
  } catch (error) {
    message.error(`恢复失败：${(error as Error).message}`);
  }
};

const handlePurge = async (ids: string[]) => {
  try {
    await recycleApi.purge(ids);
    selectedRowKeys.value = selectedRowKeys.value.filter((key) => !ids.includes(String(key)));
    message.success(ids.length > 1 ? '已批量删除' : '已彻底删除');
    reload();
  } catch (error) {
    message.error(`删除失败：${(error as Error).message}`);
  }
};

const clearAll = () => {
  Modal.confirm({
    title: '清空回收站',
    content: '清空后所有内容将无法恢复，确定继续吗？',
    okText: '清空',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        const ids: string[] = [];
        let current = 1;
        let totalCount = Number.POSITIVE_INFINITY;
        while (ids.length < totalCount) {
          const result = await recycleApi.list({ page: current, pageSize: 500, keyword: '' });
          totalCount = result.total;
          if (!result.list.length) break;
          ids.push(...result.list.map((item) => item.id));
          current += 1;
        }
        if (ids.length) await recycleApi.purge(ids);
        selectedRowKeys.value = [];
        if (page.value !== 1) page.value = 1;
        else reload();
        message.success('回收站已清空');
      } catch (error) {
        message.error(`清空回收站失败：${(error as Error).message}`);
      }
    },
  });
};

/** spec176：列设置（名称固定显示，操作列始终保留）。 */
const COLUMN_OPTIONS: ColumnSettingOption[] = [
  { key: 'name', label: '名称', fixed: true },
  { key: 'creator', label: '创建用户' },
  { key: 'deletedBy', label: '删除用户' },
  { key: 'path', label: '路径' },
  { key: 'deletedAt', label: '删除时间' },
  { key: 'action', label: '操作', fixed: true },
];
const columnVisible = ref<Record<string, boolean>>({});

const columns: CrudColumn[] = [
  {
    title: '名称',
    dataIndex: 'name',
    width: 200,
    sorter: (a, b) => String(a.name).localeCompare(String(b.name)),
    render: (v: string) =>
      h('span', { style: 'display:inline-flex;align-items:center;gap:8px;min-width:0' }, [
        h(FolderOpenFilled, { style: 'color:#ffb020;flex-shrink:0' }),
        h('span', { class: 'lp-tableName' }, v),
      ]),
  },
  {
    title: '创建用户',
    dataIndex: 'creator',
    width: 130,
    sorter: (a, b) => String(a.creator || '').localeCompare(String(b.creator || '')),
    render: (v: string) => v || '-',
  },
  { title: '删除用户', dataIndex: 'deletedBy', width: 130 },
  {
    title: '路径',
    dataIndex: 'path',
    width: 230,
    sorter: (a, b) => String(a.path || '').localeCompare(String(b.path || '')),
    render: (v: string) => v || '-',
  },
  {
    title: '删除时间',
    dataIndex: 'deletedAt',
    width: 180,
    sorter: (a, b) => String(a.deletedAt || '').localeCompare(String(b.deletedAt || '')),
  },
  {
    title: '操作',
    key: 'action',
    width: 140,
    fixed: 'right',
    render: (_: unknown, record: Record<string, any>) =>
      h('span', { class: 'lp-opGroup' }, [
        h('span', { class: 'lp-link', onClick: () => handleRestore([record.id]) }, '恢复'),
        h(
          'span',
          {
            class: 'lp-link-danger',
            onClick: () =>
              Modal.confirm({
                title: '彻底删除',
                content: `删除后不可恢复，确定删除「${record.name}」吗？`,
                okText: '彻底删除',
                okButtonProps: { danger: true },
                cancelText: '取消',
                onOk: () => handlePurge([record.id]),
              }),
          },
          '彻底删除',
        ),
      ]),
  },
];
const visibleColumns = computed(() =>
  columns.filter((item) => columnVisible.value[(item as any).key || (item as any).dataIndex] !== false),
);

</script>
