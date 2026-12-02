<template>
  <PageShell title="执行日志">
    <FilterBar>
      <a-select placeholder="按任务筛选" style="width: 150px" :options="[]" />
      <a-select placeholder="按任务类型筛选" style="width: 160px" :options="[]" />
      <a-select placeholder="按状态筛选" style="width: 140px" :options="[]" />
      <a-select placeholder="按触发方式筛选" style="width: 160px" :options="[]" />
      <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
    </FilterBar>

    <div class="lp-tableWrap">
      <a-table
        class="lp-table"
        row-key="id"
        size="middle"
        :columns="columns"
        :data-source="rows"
        :pagination="false"
        :scroll="{ y: 'calc(100vh - 250px)' }"
      >
        <template #emptyText><EmptyBlock text="暂无数据" /></template>
      </a-table>
    </div>
    <TableFooter v-model:page="page" :page-size="20" :total="0" total-text="共 0 次运行" />
  </PageShell>
</template>

<script setup lang="ts">
import { ref } from 'vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import type { CrudColumn } from '../../components/live/types';

interface Run {
  id: string;
  task: string;
  type: string;
  status: string;
  reason: string;
  trigger: string;
  startAt: string;
}

const page = ref(1);
const rows: Run[] = [];

const columns: CrudColumn[] = [
  { title: '任务名称', dataIndex: 'task' },
  { title: '任务类型', dataIndex: 'type', width: 140 },
  { title: '状态', dataIndex: 'status', width: 110 },
  { title: '失败原因', dataIndex: 'reason', width: 240 },
  { title: '触发方式', dataIndex: 'trigger', width: 130 },
  { title: '开始时间', dataIndex: 'startAt', width: 180 },
  { title: '操作', key: 'action', width: 120, render: () => '-' },
];
</script>
