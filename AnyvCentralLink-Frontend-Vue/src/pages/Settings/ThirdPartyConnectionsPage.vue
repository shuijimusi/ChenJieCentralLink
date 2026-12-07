<template>
  <PageShell title="第三方数据连接">
    <div class="tp-resource">
      <div class="tp-resourceLeft">
        <a-button type="primary" block style="height: 32px; margin-bottom: 12px" @click="openCreate">
          <template #icon><PlusOutlined /></template>
          新增第三方连接
        </a-button>
        <div class="tp-searchBox">
          <SearchOutlined class="tp-searchIcon" />
          <a-input :value="keyword" placeholder="搜索连接名称" allow-clear @update:value="(v: string) => (keyword = v)" />
        </div>
        <div class="tp-tree">
          <div :class="selected === 'all' ? 'tp-treeItem tp-treeItemActive' : 'tp-treeItem'" @click="selected = 'all'">
            <span class="tp-treeItemIcon"><HomeFilled class="tp-homeIcon" /></span>
            所有第三方连接
          </div>
          <div
            v-for="connection in connections"
            :key="connection.id"
            :class="selected === connection.name ? 'tp-treeItem tp-treeItemActive' : 'tp-treeItem'"
            @click="selected = connection.name"
          >
            <span class="tp-treeItemIcon">
              <ApiOutlined :style="{ color: selected === connection.name ? '#0070f3' : '#3b82f6' }" />
            </span>
            {{ connection.name }}
          </div>
        </div>
      </div>

      <div class="tp-resourceRight">
        <div class="tp-crumb">{{ selected === 'all' ? titleText : selected }}</div>
        <div class="tp-resTitleRow">
          <span class="tp-resTitle">
            <ApiOutlined style="color: #1f1f1f" />
            {{ selected === 'all' ? titleText : selected }}
          </span>
          <span class="tp-pillTab">
            连接列表 <span class="tp-pillCount">{{ filtered.length }}</span>
          </span>
          <span class="tp-resMeta">取数走 WebAPI，不同步物理表；表单 FormId 直接作为表名</span>
        </div>

        <FilterBar>
          <span class="tp-filterLabel">产品版本:</span>
          <a-select :value="versionFilter" style="width: 200px" :options="versionFilterOptions" @change="(v: string) => (versionFilter = v)" />
          <span class="tp-filterLabel">连接名称:</span>
          <a-input :value="keyword" placeholder="请输入" allow-clear style="width: 200px" @update:value="(v: string) => (keyword = v)" />
          <div class="tp-spacer" />
          <button type="button" class="tp-iconBtn" @click="load">⟳ 刷新</button>
          <DensitySeg v-model:value="density" />
        </FilterBar>

        <div class="tp-tableWrap">
          <a-table
            class="tp-table"
            row-key="id"
            :size="size"
            :loading="loading"
            :columns="columns"
            :data-source="pageRows"
            :pagination="false"
            :scroll="{ y: 'calc(100vh - 330px)' }"
          >
            <template #emptyText><EmptyBlock text="暂无第三方数据连接" /></template>
            <template #bodyCell="{ column, record, text }">
              <template v-if="column.key === 'name'">
                <span class="tp-tableName" @click="openEdit(record)">{{ text }}</span>
              </template>
              <template v-else-if="column.key === 'serverUrl'">{{ text || '-' }}</template>
              <template v-else-if="column.key === 'accountSet'">
                {{ record.accountSetCode ? `${record.accountSetCode}${record.accountSetName ? ` · ${record.accountSetName}` : ''}` : '-' }}
              </template>
              <template v-else-if="column.key === 'status'">
                <a-tag :color="text === 'ok' ? 'success' : text === 'error' ? 'error' : 'default'">
                  {{ text === 'ok' ? '正常' : text === 'error' ? '异常' : '未测试' }}
                </a-tag>
              </template>
              <template v-else-if="column.key === 'action'">
                <span>
                  <span class="tp-link" @click="testConnection(record)">连接测试</span>
                  <span class="tp-opDivider" />
                  <span class="tp-link" @click="syncForms(record)">同步表单目录</span>
                  <span class="tp-opDivider" />
                  <span class="tp-link" @click="openEdit(record)">编辑</span>
                  <span class="tp-opDivider" />
                  <span class="tp-link-danger" @click="removeConnection(record)">删除</span>
                </span>
              </template>
            </template>
          </a-table>
        </div>
        <TableFooter v-model:page="page" v-model:page-size="pageSize" :total="filtered.length" />
      </div>
    </div>

    <a-modal
      v-model:open="modalOpen"
      wrap-class-name="tp-edit-dialog"
      :title="editing ? '编辑第三方数据连接' : '新增第三方数据连接'"
      :width="720"
      :body-style="{ maxHeight: 'calc(100vh - 190px)', overflowY: 'auto', padding: '14px 20px 2px' }"
      :mask-closable="false"
    >
      <a-form
        ref="formRef"
        class="tp-edit-form"
        :model="form"
        layout="horizontal"
        :label-col="{ style: { width: '118px' } }"
        :wrapper-col="{ style: { flex: '1', minWidth: '0' } }"
      >
        <a-form-item label="连接名称" name="name" :rules="[uniqueNameRule]">
          <a-input v-model:value="form.name" placeholder="请输入连接名称（用于区分账套，不能重名）" />
        </a-form-item>
        <a-form-item label="产品版本" name="product" :rules="[{ required: true, message: '请选择产品版本' }]">
          <a-select v-model:value="form.product" :options="productOptions" style="width: 100%" />
          <div class="tp-tip">{{ productTip }}</div>
        </a-form-item>
        <a-form-item label="服务地址" name="serverUrl" :rules="[{ required: true, message: '请输入服务地址' }]">
          <a-input v-model:value="form.serverUrl" placeholder="例如：https://your-erp.ik3cloud.com" />
        </a-form-item>
        <a-form-item label="账套ID" name="acctId" :rules="[{ required: true, message: '请输入账套ID' }]">
          <a-input v-model:value="form.acctId" placeholder="金蝶账套 ID（acctId）" />
        </a-form-item>
        <a-form-item label="集成用户" name="username" :rules="[{ required: true, message: '请输入集成用户' }]">
          <a-input v-model:value="form.username" placeholder="第三方系统集成的用户名" />
        </a-form-item>
        <a-form-item label="应用ID" name="appId" :rules="[{ required: true, message: '请输入应用ID' }]">
          <a-input v-model:value="form.appId" placeholder="WebAPI 应用 ID" />
        </a-form-item>
        <a-form-item label="应用密钥" name="appSecret" :rules="editing ? [] : [{ required: true, message: '请输入应用密钥' }]">
          <a-input-password
            v-model:value="form.appSecret"
            :visibility-toggle="false"
            allow-clear
            :placeholder="editing && mask ? '留空不修改（已保存）' : '请输入应用密钥'"
          />
        </a-form-item>
        <a-form-item label="账套名称" name="accountSetName">
          <a-input v-model:value="form.accountSetName" placeholder="例如：金华亚虎（仅用于展示与区分）" />
        </a-form-item>
        <a-form-item label="数据源目录" name="database" extra="数据源数据左栏的库名；留空默认取账套ID">
          <a-input v-model:value="form.database" placeholder="留空自动使用账套ID" />
        </a-form-item>
      </a-form>
      <template #footer>
        <div class="tp-modal-footer">
          <a-button type="link" html-type="button" class="tp-testBtn" :loading="testing" @click="testDraft">
            <template #icon><ApiOutlined /></template>
            连接测试
          </a-button>
          <div class="tp-modal-footerRight">
            <a-button html-type="button" @click="modalOpen = false">取消</a-button>
            <a-button type="primary" html-type="button" :loading="submitting" @click="submit">确定</a-button>
          </div>
        </div>
      </template>
    </a-modal>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref } from 'vue';
import { Modal, message } from 'ant-design-vue';
import { ApiOutlined, HomeFilled, PlusOutlined, SearchOutlined } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import { connectionApi, kingdeeApi, type ConnectionItem, type KingdeeVersion } from '../../api';

const titleText = '第三方数据连接';
const connections = ref<ConnectionItem[]>([]);
const versions = ref<KingdeeVersion[]>([]);
const loading = ref(false);
const selected = ref('all');
const keyword = ref('');
const versionFilter = ref('all');
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);
const modalOpen = ref(false);
const editing = ref<ConnectionItem | null>(null);
const formRef = ref<any>(null);
const testing = ref(false);
const submitting = ref(false);
const mask = ref('');
const form = reactive<Record<string, any>>({});

const productOptions = computed(() =>
  versions.value.map((item) => ({
    label: item.supported ? item.label : `${item.label}（暂不支持）`,
    value: item.code,
    disabled: !item.supported,
  })),
);
const versionFilterOptions = computed(() => [
  { label: '全部', value: 'all' },
  ...versions.value.map((item) => ({ label: item.label, value: item.code })),
]);
const productTip = computed(() => versions.value.find((item) => item.code === form.product)?.note || '');

const uniqueNameRule = {
  required: true,
  validator: (_rule: unknown, value: string) => {
    const name = String(value ?? '').trim();
    if (!name) return Promise.reject('请输入连接名称');
    const duplicated = connections.value.some(
      (item) => item.id !== editing.value?.id && item.name.trim().toLowerCase() === name.toLowerCase(),
    );
    return duplicated ? Promise.reject('连接名称已存在，请更换名称') : Promise.resolve();
  },
};

const filtered = computed(() =>
  connections.value.filter((item) => {
    const matchSelected = selected.value === 'all' || item.name === selected.value;
    const versionLabel = versions.value.find((entry) => entry.code === versionFilter.value)?.label || '';
    // 连接类型固定写产品名（金蝶云星空等），按产品名过滤即可
    const matchVersion = versionFilter.value === 'all' || item.type.includes(versionLabel.replace(/（.*）/, ''));
    const key = keyword.value.trim().toLowerCase();
    const matchKeyword =
      !key ||
      item.name.toLowerCase().includes(key) ||
      (item.host || '').toLowerCase().includes(key) ||
      (item.accountSetCode || '').toLowerCase().includes(key) ||
      (item.database || '').toLowerCase().includes(key);
    return matchSelected && matchVersion && matchKeyword;
  }),
);
const pageRows = computed(() => filtered.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value));
const size = computed(() => (density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle'));

const load = async () => {
  loading.value = true;
  try {
    const result = await connectionApi.list({ page: 1, pageSize: 500, category: 'kingdee' });
    connections.value = result.list;
  } catch (error) {
    message.error(`第三方连接加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const loadVersions = async () => {
  try {
    versions.value = await kingdeeApi.versions();
  } catch {
    versions.value = [
      { code: 'k3cloud', label: '金蝶云星空（V7/V8/V9）', supported: true, note: '同一套 WebAPI，可直接接入业务表单' },
    ];
  }
};

onMounted(() => {
  loadVersions();
  load();
});

const resetForm = (values: Record<string, any>) => {
  Object.keys(form).forEach((key) => delete form[key]);
  Object.assign(form, values);
  nextTick(() => formRef.value?.clearValidate?.());
};

const openCreate = () => {
  editing.value = null;
  mask.value = '';
  resetForm({ product: 'k3cloud', serverUrl: '', acctId: '', username: '', appId: '', appSecret: '', accountSetName: '', database: '' });
  modalOpen.value = true;
};

const openEdit = async (record: ConnectionItem) => {
  editing.value = record;
  resetForm({
    product: 'k3cloud',
    serverUrl: record.host || '',
    acctId: record.accountSetCode || '',
    username: record.username || '',
    appId: '',
    appSecret: '',
    accountSetName: record.accountSetName || '',
    database: record.database || '',
  });
  modalOpen.value = true;
  try {
    const config = await kingdeeApi.config(record.id);
    mask.value = config.appSecretMask || '';
    resetForm({
      product: config.product || 'k3cloud',
      serverUrl: config.serverUrl || record.host || '',
      acctId: config.acctId || record.accountSetCode || '',
      username: config.username || record.username || '',
      appId: config.appId || '',
      appSecret: '',
      accountSetName: config.accountSetName || record.accountSetName || '',
      database: config.database || record.database || '',
    });
  } catch (error) {
    message.warning(`连接配置读取失败：${(error as Error).message}`);
  }
};

/** 落库：先保存连接基础字段，再写金蝶专属配置（密钥只在填写时更新）。 */
const persist = async (): Promise<ConnectionItem | null> => {
  const base: Partial<ConnectionItem> = {
    name: String(form.name || '').trim(),
    type: '金蝶云星空',
    category: 'kingdee',
    host: form.serverUrl,
    port: '',
    username: form.username,
    database: form.database || form.acctId,
    accountSetCode: form.acctId,
    accountSetName: form.accountSetName,
    status: 'ok',
  };
  let saved: ConnectionItem;
  if (editing.value) {
    saved = await connectionApi.update(editing.value.id, base);
  } else {
    saved = await connectionApi.create(base);
  }
  await kingdeeApi.saveConfig(saved.id, {
    product: form.product,
    serverUrl: form.serverUrl,
    acctId: form.acctId,
    username: form.username,
    appId: form.appId,
    appSecret: form.appSecret,
  });
  return saved;
};

const submit = async () => {
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  submitting.value = true;
  try {
    await persist();
    modalOpen.value = false;
    message.success(editing.value ? '连接已更新' : '创建成功，可在「数据源数据」中接入业务表单');
    editing.value = null;
    mask.value = '';
    await load();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  } finally {
    submitting.value = false;
  }
};

/** 连接测试：未保存的新连接先落库再测，避免表单丢失。 */
const testDraft = async () => {
  testing.value = true;
  try {
    const saved = await persist();
    if (!saved) return;
    const result = await kingdeeApi.test(saved.id);
    if (result.ok) message.success(result.message);
    else message.error(result.message);
    await load();
  } catch (error) {
    message.error(`连接测试失败：${(error as Error).message}`);
  } finally {
    testing.value = false;
  }
};

const testConnection = async (record: ConnectionItem) => {
  try {
    const result = await kingdeeApi.test(record.id);
    if (result.ok) message.success(`「${record.name}」${result.message}`);
    else message.error(`「${record.name}」${result.message}`);
    await load();
  } catch (error) {
    message.error(`连接测试失败：${(error as Error).message}`);
  }
};

const syncForms = async (record: ConnectionItem) => {
  const hide = message.loading('正在读取金蝶业务表单目录…', 0);
  try {
    const result = await kingdeeApi.syncForms(record.id);
    hide();
    message.success(`表单目录已同步：新增 ${result.added ?? 0} 个，更新 ${result.updated ?? 0} 个`);
  } catch (error) {
    hide();
    message.error(`表单目录同步失败：${(error as Error).message}`);
  }
};

const removeConnection = (record: ConnectionItem) => {
  Modal.confirm({
    title: '删除第三方连接',
    content: `确定删除「${record.name}」吗？已接入的表单数据不会自动删除。`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await connectionApi.remove(record.id);
        if (selected.value === record.name) selected.value = 'all';
        message.success('已删除');
        await load();
      } catch (error) {
        message.error((error as Error).message);
      }
    },
  });
};

const columns = [
  { title: '连接名称', dataIndex: 'name', key: 'name', width: 180 },
  { title: '产品版本', dataIndex: 'type', width: 160 },
  { title: '服务地址', dataIndex: 'host', key: 'serverUrl', width: 260 },
  { title: '账套', key: 'accountSet', width: 200 },
  { title: '数据源目录', dataIndex: 'database', key: 'database', width: 160 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 110 },
  { title: '最后编辑时间', dataIndex: 'updatedAt', width: 175 },
  { title: '操作', key: 'action', width: 300 },
];
</script>

<style>
body:has(.tp-edit-dialog) {
  overflow: hidden !important;
}

.tp-resource {
  display: flex;
  gap: 12px;
  height: 100%;
  min-height: 0;
}

.tp-resourceLeft {
  width: 240px;
  flex: 0 0 240px;
  padding: 12px;
  background: #fff;
  border-radius: 8px;
  border: 1px solid #f0f0f0;
}

.tp-searchBox {
  position: relative;
  margin-bottom: 10px;
}

.tp-searchIcon {
  position: absolute;
  left: 9px;
  top: 9px;
  color: rgba(0, 0, 0, 0.35);
  z-index: 1;
}

.tp-searchBox .ant-input {
  padding-left: 28px;
}

.tp-tree {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.tp-treeItem {
  display: flex;
  align-items: center;
  gap: 6px;
  height: 32px;
  padding: 0 8px;
  border-radius: 6px;
  font-size: 13px;
  color: #1f1f1f;
  cursor: pointer;
}

.tp-treeItem:hover {
  background: #f5f5f5;
}

.tp-treeItemActive {
  background: #e6f4ff;
  color: #0070f3;
}

.tp-treeItemIcon {
  display: inline-flex;
}

.tp-homeIcon {
  color: #0070f3;
}

.tp-resourceRight {
  flex: 1;
  min-width: 0;
  display: flex;
  flex-direction: column;
  padding: 12px 14px;
  background: #fff;
  border-radius: 8px;
  border: 1px solid #f0f0f0;
}

.tp-crumb {
  font-size: 12px;
  color: rgba(0, 0, 0, 0.45);
  margin-bottom: 6px;
}

.tp-resTitleRow {
  display: flex;
  align-items: center;
  gap: 10px;
  margin-bottom: 12px;
}

.tp-resTitle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 15px;
  font-weight: 600;
}

.tp-pillTab {
  font-size: 13px;
  color: #0070f3;
  background: #e6f4ff;
  border-radius: 12px;
  padding: 1px 10px;
}

.tp-pillCount {
  font-weight: 600;
}

.tp-resMeta {
  margin-left: auto;
  font-size: 12px;
  color: rgba(0, 0, 0, 0.45);
}

.tp-filterLabel {
  font-size: 13px;
  color: rgba(0, 0, 0, 0.65);
}

.tp-spacer {
  flex: 1;
}

.tp-iconBtn {
  border: none;
  background: transparent;
  font-size: 13px;
  color: #0070f3;
  cursor: pointer;
}

.tp-tableWrap {
  flex: 1;
  min-height: 0;
  margin-top: 10px;
}

.tp-tableName {
  color: #0070f3;
  cursor: pointer;
}

.tp-link {
  color: #0070f3;
  cursor: pointer;
}

.tp-link-danger {
  color: #ff4d4f;
  cursor: pointer;
}

.tp-opDivider {
  display: inline-block;
  width: 1px;
  height: 12px;
  background: #e5e5e5;
  margin: 0 8px;
  vertical-align: middle;
}

.tp-edit-dialog .ant-modal {
  top: 48px;
}

.tp-edit-form .ant-form-item {
  margin-bottom: 10px;
}

.tp-edit-form .ant-form-item-label > label {
  height: 30px;
  font-size: 13px;
  color: #1a1a1a;
}

.tp-edit-form .ant-form-item-extra {
  margin-top: 2px;
  font-size: 11px;
  line-height: 16px;
}

.tp-tip {
  margin-top: 2px;
  font-size: 11px;
  line-height: 16px;
  color: rgba(26, 26, 26, 0.45);
}

.tp-modal-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.tp-modal-footerRight {
  display: flex;
  gap: 8px;
}

.tp-testBtn {
  padding-inline: 0;
}
</style>
