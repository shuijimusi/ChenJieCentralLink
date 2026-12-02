<template>
  <PageShell title="字典管理">
    <template #actions>
      <a-button v-if="allowed" type="primary" @click="openType()">
        <template #icon><PlusOutlined /></template>
        新增字典类型
      </a-button>
    </template>

    <div style="display: flex; gap: 14px; align-items: flex-start">
      <div style="width: 380px; flex-shrink: 0">
        <a-table
          class="lp-table"
          row-key="dictId"
          size="small"
          :columns="typeColumns"
          :data-source="types"
          :pagination="false"
          :scroll="{ x: 'max-content', y: 'calc(100vh - 250px)' }"
          :row-class-name="typeRowClass"
          :custom-row="typeRow"
        >
          <template #emptyText><EmptyBlock text="暂无字典类型" /></template>
        </a-table>
      </div>
      <div style="flex: 1; min-width: 0">
        <div style="margin-bottom: 10px; display: flex; align-items: center; gap: 10px">
          <span style="font-weight: 600">{{ selectedType || '请选择字典类型' }}</span>
          <div style="flex: 1" />
          <a-button v-if="selectedType && allowed" @click="openData()">
            <template #icon><PlusOutlined /></template>
            新增字典数据
          </a-button>
        </div>
        <a-table
          class="lp-table"
          row-key="dictCode"
          size="small"
          :columns="dataColumns"
          :data-source="dictData"
          :pagination="false"
          :scroll="{ x: 'max-content', y: 'calc(100vh - 300px)' }"
        >
          <template #emptyText><EmptyBlock text="暂无字典数据" /></template>
        </a-table>
      </div>
    </div>

    <a-modal v-model:open="typeOpen" :title="editingType ? '编辑字典类型' : '新增字典类型'" ok-text="保存" destroy-on-close @ok="submitType">
      <a-form layout="vertical" style="margin-top: 12px">
        <a-form-item label="字典名称" required>
          <a-input v-model:value="typeForm.dictName" placeholder="例如：用户性别" />
        </a-form-item>
        <a-form-item label="字典类型" required>
          <a-input v-model:value="typeForm.dictType" placeholder="例如：sys_user_sex" />
        </a-form-item>
        <a-form-item label="状态">
          <a-select v-model:value="typeForm.status" :options="statusOptions" />
        </a-form-item>
        <a-form-item label="备注">
          <a-textarea v-model:value="typeForm.remark" :rows="3" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal v-model:open="dataOpen" :title="editingData ? '编辑字典数据' : '新增字典数据'" ok-text="保存" destroy-on-close @ok="submitData">
      <a-form layout="vertical" style="margin-top: 12px">
        <a-form-item label="字典标签" required>
          <a-input v-model:value="dataForm.dictLabel" placeholder="例如：男" />
        </a-form-item>
        <a-form-item label="字典键值" required>
          <a-input v-model:value="dataForm.dictValue" placeholder="例如：0" />
        </a-form-item>
        <a-form-item label="排序">
          <a-input-number v-model:value="dataForm.dictSort" style="width: 100%" />
        </a-form-item>
        <a-form-item label="状态">
          <a-select v-model:value="dataForm.status" :options="statusOptions" />
        </a-form-item>
        <a-form-item label="备注">
          <a-textarea v-model:value="dataForm.remark" :rows="3" />
        </a-form-item>
      </a-form>
    </a-modal>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, onMounted, reactive, ref } from 'vue';
import { message, Popconfirm, Tag } from 'ant-design-vue';
import { PlusOutlined } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import { sysApi, type SysDictDataItem, type SysDictTypeItem } from '../../api';
import { useCan } from '../../composables/useCan';
import type { CrudColumn } from '../../components/live/types';

const can = useCan();
const allowed = computed(() => can('system:dict:list'));

const types = ref<SysDictTypeItem[]>([]);
const selectedType = ref('');
const dictData = ref<SysDictDataItem[]>([]);
const typeOpen = ref(false);
const dataOpen = ref(false);
const editingType = ref<SysDictTypeItem | null>(null);
const editingData = ref<SysDictDataItem | null>(null);
const typeForm = reactive<Record<string, any>>({});
const dataForm = reactive<Record<string, any>>({});

const statusOptions = [
  { label: '正常', value: '0' },
  { label: '停用', value: '1' },
];

const typeRowClass = (record: SysDictTypeItem) => (record.dictType === selectedType.value ? 'ant-table-row-selected' : '');
const typeRow = (record: SysDictTypeItem) => ({ onClick: () => (selectedType.value = record.dictType) });

const loadTypes = () => {
  sysApi
    .dictTypes()
    .then((list) => {
      types.value = list;
      if (!selectedType.value && list.length) selectedType.value = list[0].dictType;
    })
    .catch((error) => message.error((error as Error).message));
};

const loadData = () => {
  if (!selectedType.value) {
    dictData.value = [];
    return;
  }
  sysApi
    .dictData(selectedType.value)
    .then((list) => (dictData.value = list))
    .catch((error) => message.error((error as Error).message));
};

onMounted(() => {
  loadTypes();
  loadData();
});

const openType = (record?: SysDictTypeItem) => {
  editingType.value = record ?? null;
  Object.keys(typeForm).forEach((key) => delete typeForm[key]);
  Object.assign(typeForm, record ?? { status: '0' });
  typeOpen.value = true;
};

const openData = (record?: SysDictDataItem) => {
  editingData.value = record ?? null;
  Object.keys(dataForm).forEach((key) => delete dataForm[key]);
  Object.assign(dataForm, record ?? { status: '0' });
  dataOpen.value = true;
};

const submitType = async () => {
  if (!typeForm.dictName || !typeForm.dictType) {
    message.warning('请输入字典名称与字典类型');
    return;
  }
  try {
    if (editingType.value) {
      await sysApi.updateDictType(editingType.value.dictId, { ...typeForm });
    } else {
      await sysApi.createDictType({ ...typeForm });
    }
    message.success('已保存');
    typeOpen.value = false;
    loadTypes();
  } catch (error) {
    message.error((error as Error).message);
  }
};

const submitData = async () => {
  if (!dataForm.dictLabel || !dataForm.dictValue) {
    message.warning('请输入字典标签与字典键值');
    return;
  }
  try {
    if (editingData.value) {
      await sysApi.updateDictData(editingData.value.dictCode, { ...dataForm });
    } else {
      await sysApi.createDictData({ ...dataForm, dictType: selectedType.value });
    }
    message.success('已保存');
    dataOpen.value = false;
    loadData();
  } catch (error) {
    message.error((error as Error).message);
  }
};

const removeType = async (record: SysDictTypeItem) => {
  await sysApi.removeDictType(record.dictId);
  if (selectedType.value === record.dictType) selectedType.value = '';
  loadTypes();
};

const removeData = async (record: SysDictDataItem) => {
  await sysApi.removeDictData(record.dictCode);
  loadData();
};

const typeColumns = computed(() => [
  { title: '字典名称', dataIndex: 'dictName', ellipsis: true },
  {
    title: '类型',
    dataIndex: 'dictType',
    width: 150,
    ellipsis: true,
    customRender: ({ text }: { text: string }) => h(Tag, { color: 'blue' }, () => text),
  },
  {
    title: '操作',
    key: 'actions',
    width: 110,
    customRender: ({ record }: { record: SysDictTypeItem }) =>
      !allowed.value
        ? h('span', '-')
        : h('div', { style: 'display:inline-flex;gap:4px;align-items:center' }, [
            h('a', { class: 'lp-link', onClick: () => openType(record) }, '编辑'),
            h(
              Popconfirm,
              {
                title: '删除字典及其数据？',
                okText: '删除',
                cancelText: '取消',
                okButtonProps: { danger: true },
                onConfirm: () => removeType(record),
              },
              { default: () => h('a', { class: 'lp-link-danger' }, '删除') },
            ),
          ]),
  },
]);

const dataColumns = computed(() => [
  { title: '字典标签', dataIndex: 'dictLabel', width: 180 },
  { title: '字典键值', dataIndex: 'dictValue', width: 160 },
  { title: '排序', dataIndex: 'dictSort', width: 90 },
  {
    title: '状态',
    dataIndex: 'status',
    width: 100,
    customRender: ({ text }: { text: string }) =>
      text === '1' ? h(Tag, () => '停用') : h(Tag, { color: 'success' }, () => '正常'),
  },
  { title: '备注', dataIndex: 'remark', ellipsis: true, customRender: ({ text }: { text: string }) => text || '-' },
  {
    title: '操作',
    key: 'actions',
    width: 110,
    customRender: ({ record }: { record: SysDictDataItem }) =>
      !allowed.value
        ? h('span', '-')
        : h('div', { style: 'display:inline-flex;gap:4px;align-items:center' }, [
            h('a', { class: 'lp-link', onClick: () => openData(record) }, '编辑'),
            h(
              Popconfirm,
              {
                title: '确认删除？',
                okText: '删除',
                cancelText: '取消',
                okButtonProps: { danger: true },
                onConfirm: () => removeData(record),
              },
              { default: () => h('a', { class: 'lp-link-danger' }, '删除') },
            ),
          ]),
  },
]);
</script>
