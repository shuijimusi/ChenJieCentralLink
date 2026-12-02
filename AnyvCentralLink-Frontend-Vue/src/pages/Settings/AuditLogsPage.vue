<template>
  <PageShell title="审计日志">
    <FilterBar>
      <span class="lp-filterLabel">结果:</span>
      <a-select v-model:value="result" style="width: 170px" :options="resultOptions" @change="page = 1" />
      <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
      <a-button type="text" style="padding-inline: 8px" @click="reset">重置</a-button>
      <button type="button" class="lp-iconBtn" @click="load">⟳ 刷新</button>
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
        :data-source="rows"
        :pagination="false"
        :scroll="{ y: 'calc(100vh - 250px)' }"
      >
        <template #emptyText><EmptyBlock text="暂无审计日志" /></template>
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
import { logApi, type AuditLogItem } from '../../api';
import type { CrudColumn } from '../../components/live/types';

const rows = ref<AuditLogItem[]>([]);
const total = ref(0);
const loading = ref(false);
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
    .audit({ page: page.value, pageSize: pageSize.value, result: result.value === 'all' ? undefined : result.value })
    .then((data) => {
      rows.value = data.list;
      total.value = data.total;
    })
    .catch((error) => message.error((error as Error).message))
    .finally(() => (loading.value = false));
};

const reset = () => {
  result.value = 'all';
  page.value = 1;
};

const columns: CrudColumn[] = [
  { title: '操作用户', dataIndex: 'user', width: 140, sorter: (a, b) => String(a.user).localeCompare(String(b.user)) },
  { title: '操作时间', dataIndex: 'time', width: 190 },
  { title: '模块', dataIndex: 'module', width: 160, render: (v: string) => v || '-' },
  { title: '操作', dataIndex: 'action', width: 160, render: (v: string) => v || '-' },
  { title: '操作对象', dataIndex: 'target', width: 220, render: (v: string) => v || '-' },
  {
    title: '结果',
    dataIndex: 'result',
    width: 110,
    render: (v: string) => h(Tag, { color: v === 'success' ? 'success' : 'error' }, () => (v === 'success' ? '成功' : '失败')),
  },
  { title: '耗时(ms)', dataIndex: 'duration', width: 110, render: (v: number) => (v == null ? '-' : v) },
];

onMounted(load);
watch([page, pageSize], load);
</script>
