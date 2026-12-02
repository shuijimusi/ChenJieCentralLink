<template>
  <PageShell :title="title">
    <FilterBar>
      <template v-if="keywordFields.length">
        <span class="lp-filterLabel">关键字:</span>
        <a-input
          allow-clear
          placeholder="请输入"
          :value="keyword"
          style="width: 220px"
          @update:value="(v) => (keyword = String(v))"
          @press-enter="applyKeyword"
        />
        <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="applyKeyword">查询</a-button>
        <a-button type="text" style="padding-inline: 8px" @click="resetKeyword">重置</a-button>
      </template>
      <button type="button" class="lp-iconBtn" @click="reload">⟳ 刷新</button>
      <div class="lp-spacer" />
      <DensitySeg v-model:value="density" />
      <a-button v-if="create && allowed" type="primary" @click="openModal()">
        <template #icon><PlusOutlined /></template>
        新增
      </a-button>
    </FilterBar>

    <div class="lp-tableWrap">
      <a-table
        class="lp-table"
        :row-key="rowKey"
        :size="size"
        :loading="loading"
        :columns="tableColumns"
        :data-source="paged"
        :pagination="false"
        :scroll="{ x: 'max-content', y: 'calc(100vh - 250px)' }"
      >
        <template #emptyText>
          <EmptyBlock :text="`暂无${title}`" />
        </template>
      </a-table>
    </div>
    <TableFooter
      v-model:page="page"
      v-model:page-size="pageSize"
      :total="filtered.length"
      :total-text="`共 ${filtered.length} 项数据`"
    />

    <a-modal
      :open="open"
      :title="editing ? `编辑${title}` : `新增${title}`"
      ok-text="保存"
      destroy-on-close
      @cancel="open = false"
      @ok="submit"
    >
      <a-form layout="vertical" style="margin-top: 12px">
        <a-form-item v-for="field in fields" :key="field.name" :label="field.label" :required="field.required">
          <a-input-number
            v-if="field.type === 'number'"
            v-model:value="formState[field.name]"
            style="width: 100%"
            :placeholder="field.placeholder"
          />
          <a-textarea
            v-else-if="field.type === 'textarea'"
            v-model:value="formState[field.name]"
            :rows="4"
            :placeholder="field.placeholder"
          />
          <a-select
            v-else-if="field.type === 'select'"
            v-model:value="formState[field.name]"
            :options="field.options"
            :placeholder="field.placeholder"
          />
          <a-input v-else v-model:value="formState[field.name]" :placeholder="field.placeholder" />
        </a-form-item>
      </a-form>
    </a-modal>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, type VNode } from 'vue';
import { message, Popconfirm } from 'ant-design-vue';
import { PlusOutlined } from '@ant-design/icons-vue';
import PageShell from './PageShell.vue';
import FilterBar from './FilterBar.vue';
import DensitySeg from './DensitySeg.vue';
import TableFooter from './TableFooter.vue';
import EmptyBlock from './EmptyBlock.vue';
import type { CrudColumn, CrudField } from './types';
import { useCan } from '../../composables/useCan';

/**
 * 系统管理基础模块通用 CRUD 页（列表 + 筛选 + 分页 + 新建/编辑弹窗），
 * 与 React 版 SimpleCrudPage 行为、类名保持一致。
 */
const props = withDefaults(
  defineProps<{
    title: string;
    rowKey: string;
    columns: CrudColumn[];
    fields: CrudField[];
    load: () => Promise<any[]>;
    create?: (body: Record<string, any>) => Promise<any>;
    update?: (id: number, body: Record<string, any>) => Promise<any>;
    remove?: (id: number) => Promise<void>;
    keywordFields?: string[];
    canEdit?: boolean;
    perm?: string;
    rowActions?: (record: Record<string, any>, reload: () => void) => VNode[];
  }>(),
  { keywordFields: () => [], canEdit: true },
);

const can = useCan();
const allowed = computed(() => props.canEdit && can(props.perm));

const rows = ref<Record<string, any>[]>([]);
const loading = ref(false);
const keyword = ref('');
const appliedKeyword = ref('');
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);
const open = ref(false);
const editing = ref<Record<string, any> | null>(null);
const formState = reactive<Record<string, any>>({});

const size = computed(() => (density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle'));

const reload = () => {
  loading.value = true;
  props
    .load()
    .then((list) => (rows.value = list || []))
    .catch((error) => message.error((error as Error).message))
    .finally(() => (loading.value = false));
};

onMounted(reload);

const filtered = computed(() => {
  if (!appliedKeyword.value) return rows.value;
  const kw = appliedKeyword.value.toLowerCase();
  return rows.value.filter((row) =>
    props.keywordFields.some((field) => String(row[field] ?? '').toLowerCase().includes(kw)),
  );
});

const paged = computed(() => filtered.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value));

const idOf = (record: Record<string, any>) => Number(record[props.rowKey]);

const openModal = (record?: Record<string, any>) => {
  editing.value = record ?? null;
  Object.keys(formState).forEach((key) => delete formState[key]);
  if (record) Object.assign(formState, record);
  open.value = true;
};

const submit = async () => {
  const missing = props.fields.find((field) => field.required && (formState[field.name] === undefined || formState[field.name] === ''));
  if (missing) {
    message.warning(`请输入${missing.label}`);
    return;
  }
  try {
    if (editing.value) {
      await props.update?.(idOf(editing.value), { ...formState });
    } else {
      await props.create?.({ ...formState });
    }
    message.success(editing.value ? '已更新' : '已创建');
    open.value = false;
    reload();
  } catch (error) {
    message.error((error as Error).message);
  }
};

const applyKeyword = () => {
  appliedKeyword.value = keyword.value;
  page.value = 1;
};

const resetKeyword = () => {
  keyword.value = '';
  appliedKeyword.value = '';
  page.value = 1;
};

const confirmRemove = async (record: Record<string, any>) => {
  try {
    await props.remove?.(idOf(record));
    message.success('已删除');
    reload();
  } catch (error) {
    message.error((error as Error).message);
  }
};

const actionColumn = {
  title: '操作',
  key: '__actions',
  width: 180,
  customRender: ({ record }: { record: Record<string, any> }) =>
    h('div', { style: 'display:inline-flex;gap:8px;align-items:center' }, [
      allowed.value && props.update
        ? h(
            'a',
            { class: 'lp-link', onClick: () => openModal(record) },
            '编辑',
          )
        : null,
      ...(props.rowActions?.(record, reload) ?? []),
      props.remove && allowed.value
        ? h(
            Popconfirm,
            {
              title: '确认删除？',
              okText: '删除',
              cancelText: '取消',
              okButtonProps: { danger: true },
              onConfirm: () => confirmRemove(record),
            },
            { default: () => h('a', { class: 'lp-link-danger' }, '删除') },
          )
        : null,
    ]),
};

const tableColumns = computed(() => [
  ...props.columns.map((column) => ({
    title: column.title,
    dataIndex: column.dataIndex,
    key: column.key ?? column.dataIndex,
    width: column.width,
    ellipsis: column.ellipsis,
    fixed: column.fixed,
    sorter: column.sorter,
    customRender: column.render
      ? ({ text, record }: { text: any; record: Record<string, any> }) => column.render?.(text, record)
      : undefined,
  })),
  actionColumn,
]);
</script>
