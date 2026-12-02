<template>
  <SimpleCrudPage
    title="任务"
    row-key="jobId"
    perm="system:job:list"
    :columns="columns"
    :keyword-fields="['jobName', 'jobGroup', 'invokeTarget']"
    :load="sysApi.jobs"
    :create="sysApi.createJob"
    :update="sysApi.updateJob"
    :remove="sysApi.removeJob"
    :row-actions="rowActions"
    :fields="fields"
  />

  <a-modal v-model:open="logsOpen" title="调度日志" :width="900" :footer="null" destroy-on-close>
    <a-table row-key="jobLogId" size="small" :data-source="logs" :columns="logColumns" :pagination="{ pageSize: 10 }" />
  </a-modal>
</template>

<script setup lang="ts">
import { h, ref } from 'vue';
import { Button, Tag, message } from 'ant-design-vue';
import SimpleCrudPage from '../../components/live/SimpleCrudPage.vue';
import { sysApi, type SysJobLogItem } from '../../api';
import type { CrudColumn, CrudField } from '../../components/live/types';

const logsOpen = ref(false);
const logs = ref<SysJobLogItem[]>([]);

const columns: CrudColumn[] = [
  { title: '任务名称', dataIndex: 'jobName', width: 180 },
  { title: '任务分组', dataIndex: 'jobGroup', width: 130, render: (v: string) => v || '-' },
  { title: '调用目标', dataIndex: 'invokeTarget', width: 260, ellipsis: true, render: (v: string) => v || '-' },
  { title: 'cron 表达式', dataIndex: 'cronExpression', width: 180, render: (v: string) => v || '-' },
  {
    title: '状态',
    dataIndex: 'status',
    width: 110,
    render: (v: string) => h(Tag, { color: v === '0' ? 'success' : undefined }, () => (v === '0' ? '运行中' : '暂停')),
  },
  { title: '备注', dataIndex: 'remark', ellipsis: true, render: (v: string) => v || '-' },
];

const logColumns: CrudColumn[] = [
  { title: '任务名称', dataIndex: 'jobName', width: 180 },
  { title: '调用目标', dataIndex: 'invokeTarget', ellipsis: true },
  {
    title: '结果',
    dataIndex: 'status',
    width: 100,
    render: (v: string) => h(Tag, { color: v === '0' ? 'success' : 'error' }, () => (v === '0' ? '成功' : '失败')),
  },
  { title: '信息', dataIndex: 'jobMessage', width: 160 },
  { title: '执行时间', dataIndex: 'createTime', width: 190 },
];

const rowActions = (record: Record<string, any>, reload: () => void) => [
  h(
    Button,
    {
      type: 'link',
      size: 'small',
      onClick: async () => {
        try {
          await sysApi.runJob(record.jobId);
          message.success('已执行一次');
          reload();
        } catch (error) {
          message.error((error as Error).message);
        }
      },
    },
    () => '执行一次',
  ),
  h(
    Button,
    {
      type: 'link',
      size: 'small',
      onClick: async () => {
        logs.value = await sysApi.jobLogs();
        logsOpen.value = true;
      },
    },
    () => '日志',
  ),
];

const fields: CrudField[] = [
  { name: 'jobName', label: '任务名称', required: true },
  {
    name: 'jobGroup',
    label: '任务分组',
    type: 'select',
    options: [
      { label: '默认', value: 'DEFAULT' },
      { label: '系统', value: 'SYSTEM' },
    ],
  },
  { name: 'invokeTarget', label: '调用目标', required: true, placeholder: 'beanName.method' },
  { name: 'cronExpression', label: 'cron 表达式', placeholder: '0 0/5 * * * ?' },
  {
    name: 'status',
    label: '状态',
    type: 'select',
    options: [
      { label: '暂停', value: '1' },
      { label: '运行中', value: '0' },
    ],
  },
  { name: 'remark', label: '备注', type: 'textarea' },
];
</script>
