<template>
  <PageShell title="登录日志">
    <FilterBar>
      <span class="lp-filterLabel">用户名:</span>
      <a-input v-model:value="keyword" placeholder="请输入" allow-clear style="width: 200px" @change="page = 1" />
      <span class="lp-filterLabel">登录结果:</span>
      <a-select v-model:value="result" style="width: 170px" :options="resultOptions" @change="page = 1" />
      <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
      <a-button type="text" style="padding-inline: 8px" @click="reset">重置</a-button>
      <button type="button" class="lp-iconBtn" @click="load">⟳ 刷新</button>
      <div class="lp-spacer" />
      <DensitySeg v-model:value="density" />
      <ColumnSetting v-model="columnVisible" :options="COLUMN_OPTIONS" />
    </FilterBar>

    <div class="lp-tableWrap">
      <a-table
        class="lp-table"
        row-key="id"
        :size="size"
        :loading="loading"
        :columns="visibleColumns"
        :data-source="rows"
        :pagination="false"
        :scroll="{ y: 'calc(100vh - 250px)' }"
      >
        <template #emptyText><EmptyBlock text="暂无登录日志" /></template>
      </a-table>
    </div>
    <TableFooter v-model:page="page" v-model:page-size="pageSize" :total="total" :total-text="`共 ${total} 项数据`" />
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, onMounted, ref, watch } from 'vue';
import { message, Tag } from 'ant-design-vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import ColumnSetting, { type ColumnSettingOption } from '../../components/live/ColumnSetting.vue';
import { logApi, type LoginLogItem } from '../../api';
import type { CrudColumn } from '../../components/live/types';

const rows = ref<LoginLogItem[]>([]);
const total = ref(0);
const loading = ref(false);
const keyword = ref('');
const result = ref('all');
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);

const resultOptions = [
  { label: '全部', value: 'all' },
  { label: '成功', value: 'success' },
  { label: '失败', value: 'fail' },
];

const size = computed(() => (density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle'));

const load = () => {
  loading.value = true;
  logApi
    .login({
      page: page.value,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      result: result.value === 'all' ? undefined : result.value,
    })
    .then((data) => {
      rows.value = data.list;
      total.value = data.total;
    })
    .catch((error) => message.error((error as Error).message))
    .finally(() => (loading.value = false));
};

const reset = () => {
  keyword.value = '';
  result.value = 'all';
  page.value = 1;
};

/** spec176：列设置（与表格列一一对应，用户名固定显示）。 */
const COLUMN_OPTIONS: ColumnSettingOption[] = [
  { key: 'user', label: '用户名', fixed: true },
  { key: 'realName', label: '真实姓名' },
  { key: 'loginType', label: '登录方式' },
  { key: 'ip', label: '登录IP' },
  { key: 'result', label: '登录结果' },
  { key: 'time', label: '登录时间' },
  { key: 'exitTime', label: '退出时间' },
];
const columnVisible = ref<Record<string, boolean>>({});

const columns: CrudColumn[] = [
  { title: '用户名', dataIndex: 'user', width: 150 },
  { title: '真实姓名', dataIndex: 'realName', width: 130, render: (v: string) => v || '-' },
  { title: '登录方式', dataIndex: 'loginType', width: 130, render: (v: string) => v || '-' },
  { title: '登录IP', dataIndex: 'ip', width: 170, render: (v: string) => v || '-' },
  {
    title: '登录结果',
    dataIndex: 'result',
    width: 120,
    render: (v: string) => h(Tag, { color: v === 'success' ? 'success' : 'error' }, () => (v === 'success' ? '成功' : '失败')),
  },
  { title: '登录时间', dataIndex: 'time', width: 190 },
  { title: '退出时间', dataIndex: 'exitTime', width: 190, render: (v: string) => v || '-' },
];

const visibleColumns = computed(() =>
  columns.filter((item) => columnVisible.value[(item as any).key || (item as any).dataIndex] !== false),
);

onMounted(load);
watch([page, pageSize], load);
</script>
