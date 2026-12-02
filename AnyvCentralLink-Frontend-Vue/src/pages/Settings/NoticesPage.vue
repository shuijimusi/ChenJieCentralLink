<template>
  <SimpleCrudPage
    title="公告"
    row-key="noticeId"
    perm="system:notice:list"
    :columns="columns"
    :keyword-fields="['noticeTitle', 'noticeContent']"
    :load="sysApi.notices"
    :create="sysApi.createNotice"
    :update="sysApi.updateNotice"
    :remove="sysApi.removeNotice"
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
  { title: '公告标题', dataIndex: 'noticeTitle', width: 300 },
  {
    title: '类型',
    dataIndex: 'noticeType',
    width: 120,
    render: (v: string) => h(Tag, { color: v === '2' ? 'orange' : 'blue' }, () => (v === '2' ? '通知' : '公告')),
  },
  {
    title: '状态',
    dataIndex: 'status',
    width: 110,
    render: (v: string) =>
      v === '1' ? h(Tag, { color: 'default' }, () => '关闭') : h(Tag, { color: 'success' }, () => '正常'),
  },
  { title: '内容', dataIndex: 'noticeContent', ellipsis: true, render: (v: string) => v || '-' },
  { title: '创建时间', dataIndex: 'createTime', width: 190, render: (v: string) => v || '-' },
];

const fields: CrudField[] = [
  { name: 'noticeTitle', label: '公告标题', required: true },
  {
    name: 'noticeType',
    label: '公告类型',
    type: 'select',
    options: [
      { label: '通知', value: '2' },
      { label: '公告', value: '1' },
    ],
  },
  {
    name: 'status',
    label: '状态',
    type: 'select',
    options: [
      { label: '正常', value: '0' },
      { label: '关闭', value: '1' },
    ],
  },
  { name: 'noticeContent', label: '公告内容', type: 'textarea' },
];
</script>
