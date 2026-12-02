<template>
  <SimpleCrudPage
    title="参数"
    row-key="configId"
    perm="system:config:list"
    :columns="columns"
    :keyword-fields="['configName', 'configKey', 'configValue']"
    :load="sysApi.configs"
    :create="sysApi.createConfig"
    :update="sysApi.updateConfig"
    :remove="sysApi.removeConfig"
    :fields="fields"
  />
</template>

<script setup lang="ts">
import { h } from 'vue';
import { Tag } from 'ant-design-vue';
import SimpleCrudPage from '../../components/live/SimpleCrudPage.vue';
import { sysApi } from '../../api';
import type { CrudColumn, CrudField } from '../../components/live/types';

const columns: CrudColumn[] = [
  { title: '参数名称', dataIndex: 'configName', width: 220 },
  { title: '参数键名', dataIndex: 'configKey', width: 260 },
  { title: '参数键值', dataIndex: 'configValue', ellipsis: true, render: (v: string) => v || '-' },
  {
    title: '系统内置',
    dataIndex: 'configType',
    width: 120,
    render: (v: string) => h(Tag, { color: v === 'Y' ? 'blue' : undefined }, () => (v === 'Y' ? '是' : '否')),
  },
  { title: '备注', dataIndex: 'remark', ellipsis: true, render: (v: string) => v || '-' },
  { title: '更新时间', dataIndex: 'updateTime', width: 190, render: (v: string) => v || '-' },
];

const fields: CrudField[] = [
  { name: 'configName', label: '参数名称', required: true },
  { name: 'configKey', label: '参数键名', required: true, placeholder: '例如：sys.user.initPassword' },
  { name: 'configValue', label: '参数键值', type: 'textarea' },
  {
    name: 'configType',
    label: '系统内置',
    type: 'select',
    options: [
      { label: '是', value: 'Y' },
      { label: '否', value: 'N' },
    ],
  },
  { name: 'remark', label: '备注', type: 'textarea' },
];
</script>
