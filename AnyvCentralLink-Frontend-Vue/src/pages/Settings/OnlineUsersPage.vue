<template>
  <PageShell title="在线用户">
    <FilterBar>
      <span class="lp-filterLabel">登录名称:</span>
      <a-input v-model:value="keyword" allow-clear placeholder="请输入" style="width: 220px" @press-enter="applied = keyword" />
      <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="applied = keyword">查询</a-button>
      <button type="button" class="lp-iconBtn" @click="reset">重置</button>
      <div class="lp-spacer" />
      <a-tag color="success">在线 {{ rows.length }} 人</a-tag>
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
        :scroll="{ x: 'max-content', y: 'calc(100vh - 250px)' }"
      >
        <template #emptyText><EmptyBlock text="暂无在线用户" /></template>
      </a-table>
    </div>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, onMounted, ref, watch } from 'vue';
import { message, Popconfirm } from 'ant-design-vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import { sysApi, type LoginLogItem } from '../../api';
import type { CrudColumn } from '../../components/live/types';

const rows = ref<LoginLogItem[]>([]);
const loading = ref(false);
const keyword = ref('');
const applied = ref('');
const density = ref('standard');

const size = computed(() => (density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle'));

const load = () => {
  loading.value = true;
  sysApi
    .onlineUsers(applied.value || undefined)
    .then((list) => (rows.value = list))
    .catch((error) => message.error((error as Error).message))
    .finally(() => (loading.value = false));
};

const reset = () => {
  keyword.value = '';
  applied.value = '';
};

const forceLogout = async (id: string) => {
  await sysApi.forceLogout(id);
  message.success('已强制下线');
  load();
};

const columns: CrudColumn[] = [
  { title: '会话编号', dataIndex: 'id', width: 200 },
  { title: '登录名称', dataIndex: 'user', width: 150 },
  { title: '真实姓名', dataIndex: 'realName', width: 130, render: (v: string) => v || '-' },
  { title: '登录 IP', dataIndex: 'ip', width: 160, render: (v: string) => v || '-' },
  { title: '登录地点', dataIndex: 'location', width: 140, render: (v: string) => v || '-' },
  { title: '浏览器', dataIndex: 'device', ellipsis: true, render: (v: string) => v || '-' },
  { title: '登录时间', dataIndex: 'time', width: 190 },
  {
    title: '操作',
    key: 'actions',
    width: 120,
    render: (_: unknown, record: Record<string, any>) =>
      h(
        Popconfirm,
        {
          title: '强制下线该会话？',
          okText: '下线',
          cancelText: '取消',
          okButtonProps: { danger: true },
          onConfirm: () => forceLogout(record.id),
        },
        { default: () => h('a', { class: 'lp-link-danger' }, '强制下线') },
      ),
  },
];

onMounted(load);
watch(applied, load);
</script>
