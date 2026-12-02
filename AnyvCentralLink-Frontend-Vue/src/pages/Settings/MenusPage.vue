<template>
  <PageShell title="菜单管理">
    <template #actions>
      <a-button v-if="allowed" type="primary" @click="openModal()">
        <template #icon><PlusOutlined /></template>
        新增菜单
      </a-button>
    </template>

    <div class="lp-tableWrap">
      <a-table
        class="lp-table"
        row-key="menuId"
        size="small"
        :loading="loading"
        :columns="tableColumns"
        :data-source="rows"
        :pagination="false"
        :default-expand-all-rows="true"
        :scroll="{ x: 'max-content', y: 'calc(100vh - 250px)' }"
      >
        <template #emptyText><EmptyBlock text="暂无菜单" /></template>
      </a-table>
    </div>

    <a-modal
      v-model:open="open"
      :title="editing ? '编辑菜单' : '新增菜单'"
      ok-text="保存"
      destroy-on-close
      @ok="submit"
    >
      <a-form layout="vertical" style="margin-top: 12px">
        <a-form-item label="上级菜单">
          <a-select v-model:value="formState.parentId" :options="parentOptions" />
        </a-form-item>
        <a-form-item label="菜单名称" required>
          <a-input v-model:value="formState.menuName" />
        </a-form-item>
        <a-form-item label="菜单类型">
          <a-select v-model:value="formState.menuType" :options="typeOptions" />
        </a-form-item>
        <a-form-item label="路由地址">
          <a-input v-model:value="formState.path" placeholder="/settings/xxx" />
        </a-form-item>
        <a-form-item label="组件路径">
          <a-input v-model:value="formState.component" placeholder="与路由地址一致即可" />
        </a-form-item>
        <a-form-item label="图标">
          <a-input v-model:value="formState.icon" placeholder="例如：SettingOutlined" />
        </a-form-item>
        <a-form-item label="权限标识">
          <a-input v-model:value="formState.perms" placeholder="例如：system:user:list" />
        </a-form-item>
        <a-form-item label="显示排序">
          <a-input-number v-model:value="formState.orderNum" style="width: 100%" />
        </a-form-item>
        <a-form-item label="显示状态">
          <a-select v-model:value="formState.visible" :options="visibleOptions" />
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
import { sysApi, type SysMenuNode } from '../../api';
import { useCan } from '../../composables/useCan';
import type { CrudColumn } from '../../components/live/types';

const can = useCan();
const allowed = computed(() => can('system:menu:list'));

const rows = ref<SysMenuNode[]>([]);
const flat = ref<SysMenuNode[]>([]);
const loading = ref(false);
const open = ref(false);
const editing = ref<SysMenuNode | null>(null);
const formState = reactive<Record<string, any>>({});

const typeOptions = [
  { label: '目录', value: 'M' },
  { label: '菜单', value: 'C' },
  { label: '按钮', value: 'F' },
];
const visibleOptions = [
  { label: '显示', value: '0' },
  { label: '隐藏', value: '1' },
];

const parentOptions = computed(() => [
  { label: '顶级菜单', value: 0 },
  ...flat.value.filter((item) => item.menuType !== 'F').map((item) => ({ label: item.menuName, value: item.menuId })),
]);

const buildTree = (list: SysMenuNode[]): SysMenuNode[] => {
  const map = new Map<number, SysMenuNode>();
  list.forEach((item) => map.set(item.menuId, { ...item, children: [] }));
  const roots: SysMenuNode[] = [];
  map.forEach((node) => {
    const parent = node.parentId ? map.get(node.parentId) : undefined;
    if (parent) {
      parent.children = parent.children || [];
      parent.children.push(node);
    } else {
      roots.push(node);
    }
  });
  const prune = (nodes: SysMenuNode[]) =>
    nodes.forEach((node) => {
      if (node.children && node.children.length) prune(node.children);
      else delete node.children;
    });
  prune(roots);
  return roots;
};

const load = () => {
  loading.value = true;
  sysApi
    .menus()
    .then((list) => {
      flat.value = list;
      rows.value = buildTree(list);
    })
    .catch((error) => message.error((error as Error).message))
    .finally(() => (loading.value = false));
};

onMounted(load);

const openModal = (record?: SysMenuNode) => {
  editing.value = record ?? null;
  Object.keys(formState).forEach((key) => delete formState[key]);
  Object.assign(
    formState,
    record ?? { parentId: 0, menuType: 'C', visible: '0', status: '0', orderNum: 1 },
  );
  open.value = true;
};

const submit = async () => {
  if (!formState.menuName) {
    message.warning('请输入菜单名称');
    return;
  }
  try {
    if (editing.value) {
      await sysApi.updateMenu(editing.value.menuId, { ...formState });
    } else {
      await sysApi.createMenu({ ...formState });
    }
    message.success('已保存');
    open.value = false;
    load();
  } catch (error) {
    message.error((error as Error).message);
  }
};

const removeMenu = async (record: SysMenuNode) => {
  await sysApi.removeMenu(record.menuId);
  message.success('已删除');
  load();
};

const typeTag = (type: string) =>
  type === 'M'
    ? h(Tag, { color: 'blue' }, () => '目录')
    : type === 'F'
      ? h(Tag, { color: 'orange' }, () => '按钮')
      : h(Tag, { color: 'green' }, () => '菜单');

const columns: CrudColumn[] = [
  { title: '菜单名称', dataIndex: 'menuName', width: 240 },
  { title: '类型', dataIndex: 'menuType', width: 100, render: (v: string) => typeTag(v) },
  { title: '路由地址', dataIndex: 'path', width: 280, render: (v: string) => v || '-' },
  { title: '权限标识', dataIndex: 'perms', width: 200, render: (v: string) => v || '-' },
  { title: '排序', dataIndex: 'orderNum', width: 90 },
  {
    title: '显示',
    dataIndex: 'visible',
    width: 90,
    render: (v: string) =>
      v === '1' ? h(Tag, () => '隐藏') : h(Tag, { color: 'success' }, () => '显示'),
  },
];

const tableColumns = computed(() => [
  ...columns,
  {
    title: '操作',
    key: 'actions',
    width: 140,
    customRender: ({ record }: { record: SysMenuNode }) =>
      !allowed.value
        ? h('span', '-')
        : h('div', { style: 'display:inline-flex;gap:4px;align-items:center' }, [
            h('a', { class: 'lp-link', onClick: () => openModal(record) }, '编辑'),
            h(
              Popconfirm,
              {
                title: '确认删除该菜单？',
                okText: '删除',
                cancelText: '取消',
                okButtonProps: { danger: true },
                onConfirm: () => removeMenu(record),
              },
              { default: () => h('a', { class: 'lp-link-danger' }, '删除') },
            ),
          ]),
  },
]);
</script>
