<template>
  <PageShell title="数据库连接">
    <template #actions>
      <a-button @click="docOpen = true">
        <template #icon><FileTextOutlined /></template>
        同步配置指导
      </a-button>
    </template>

    <div class="lp-resource">
      <div class="lp-resourceLeft">
        <a-button type="primary" block style="height: 32px; margin-bottom: 12px" @click="openCreate">
          <template #icon><PlusOutlined /></template>
          新建连接
        </a-button>
        <div class="lp-searchBox">
          <SearchOutlined class="lp-searchIcon" />
          <a-input
            :value="keyword"
            placeholder="搜索连接名称"
            allow-clear
            @update:value="(v: string) => (keyword = v)"
          />
          <FilterOutlined class="lp-searchSuffix" />
        </div>
        <div class="lp-tree">
          <div
            :class="selected === 'all' ? 'lp-treeItem lp-treeItemActive' : 'lp-treeItem'"
            @click="selected = 'all'"
          >
            <span class="lp-treeItemIcon"><HomeFilled class="lp-homeIcon" /></span>
            所有数据库连接
          </div>
          <div
            v-for="connection in connections"
            :key="connection.id"
            :class="selected === connection.name ? 'lp-treeItem lp-treeItemActive' : 'lp-treeItem'"
            @click="selected = connection.name"
          >
            <span class="lp-treeItemIcon">
              <DatabaseOutlined :style="{ color: selected === connection.name ? '#0070f3' : '#3b82f6' }" />
            </span>
            {{ connection.name }}
          </div>
        </div>
      </div>

      <div class="lp-resourceRight">
        <div class="lp-crumb">{{ selected === 'all' ? titleText : selected }}</div>
        <div class="lp-resTitleRow">
          <span class="lp-resTitle">
            <DatabaseOutlined style="color: #1f1f1f" />
            {{ selected === 'all' ? titleText : selected }}
          </span>
          <span class="lp-pillTab">
            连接列表 <span class="lp-pillCount">{{ connections.length }}</span>
          </span>
          <span class="lp-resMeta">
            {{ connections.length }} 个连接 · {{ typeCount }} 种类型
          </span>
        </div>

        <FilterBar>
          <span class="lp-filterLabel">连接类型:</span>
          <a-select
            :value="typeFilter"
            style="width: 200px"
            :options="typeFilterOptions"
            @change="(v: string) => onTypeFilterChange(v)"
          />
          <span class="lp-filterLabel">连接名称:</span>
          <a-input
            :value="keyword"
            placeholder="请输入"
            allow-clear
            style="width: 200px"
            @update:value="onKeywordChange"
          />
          <div class="lp-spacer" />
          <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
          <a-button type="text" style="padding-inline: 8px" @click="resetFilters">重置</a-button>
          <button type="button" class="lp-iconBtn" @click="load">⟳ 刷新</button>
          <DensitySeg v-model:value="density" />
        </FilterBar>

        <div class="lp-tableWrap">
          <a-table
            class="lp-table"
            row-key="id"
            :size="size"
            :loading="loading"
            :columns="columns"
            :data-source="pageRows"
            :pagination="false"
            :scroll="{ y: 'calc(100vh - 330px)' }"
          >
            <template #emptyText><EmptyBlock text="暂无数据库连接" /></template>
            <template #bodyCell="{ column, record, text }">
              <template v-if="column.key === 'name'">
                <span class="lp-tableName" @click="openEdit(record)">{{ text }}</span>
              </template>
              <template v-else-if="column.key === 'address'">
                {{ record.host || '-' }}{{ record.port ? `:${record.port}` : '' }}
              </template>
              <template v-else-if="column.key === 'database'">{{ text || '-' }}</template>
              <template v-else-if="column.key === 'status'">
                <a-tag :color="text === 'ok' ? 'success' : text === 'error' ? 'error' : 'default'">
                  {{ text === 'ok' ? '正常' : text === 'error' ? '异常' : text }}
                </a-tag>
              </template>
              <template v-else-if="column.key === 'syncMode'">
                <a-tag :color="connectionSyncMode(record) === 'CDC' ? 'processing' : 'purple'">
                  {{ SYNC_MODE_LABEL[connectionSyncMode(record)] || connectionSyncMode(record) }}
                </a-tag>
              </template>
              <template v-else-if="column.key === 'accountSet'">
                {{
                  record.accountSetCode || record.accountSetName
                    ? `${record.accountSetCode || '-'}${record.accountSetName ? ` · ${record.accountSetName}` : ''}`
                    : '-'
                }}
              </template>
              <template v-else-if="column.key === 'action'">
                <span>
                  <span class="lp-link" @click="testConnection(record)">测试连接</span>
                  <span class="lp-opDivider" />
                  <span class="lp-link" @click="openEdit(record)">编辑</span>
                  <span class="lp-opDivider" />
                  <span class="lp-link-danger" @click="removeConnection(record)">删除</span>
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
      wrap-class-name="conn-edit-dialog"
      :title="editing ? '编辑数据库连接' : '新建数据库连接'"
      :width="720"
      :style="{ transform: `translate(${dragOffset.x}px, ${dragOffset.y}px)` }"
      :body-style="{ maxHeight: 'calc(100vh - 190px)', overflowY: 'auto', padding: '14px 20px 2px' }"
      :mask-closable="false"
    >
      <a-form
        ref="formRef"
        class="conn-edit-form"
        :model="form"
        layout="horizontal"
        :label-col="{ style: { width: '108px' } }"
        :wrapper-col="{ style: { flex: '1', minWidth: '0' } }"
      >
        <a-form-item label="连接名称" name="name" :rules="[uniqueNameRule]">
          <a-input v-model:value="form.name" placeholder="请输入连接名称（用于区分数据库与表，不能重名）" />
        </a-form-item>
        <a-form-item label="连接类型" name="type" :rules="[{ required: true, message: '请选择连接类型' }]">
          <a-radio-group v-model:value="form.type" class="conn-typeGrid">
            <a-radio v-for="type in DB_TYPES" :key="type" :value="type">{{ type }}</a-radio>
          </a-radio-group>
          <div class="conn-typeSubLabel">金蝶第三方应用</div>
          <a-radio-group v-model:value="form.type" class="conn-typeGrid">
            <a-radio v-for="type in KINGDEE_TYPES" :key="type" :value="type">{{ type }}</a-radio>
          </a-radio-group>
        </a-form-item>
        <a-form-item label="服务器地址" name="host" :rules="[{ required: true, message: '请输入地址' }]">
          <a-input v-model:value="form.host" placeholder="例如：127.0.0.1" />
        </a-form-item>
        <a-form-item label="端口" name="port" :rules="[{ required: true, message: '请输入端口' }]">
          <a-input v-model:value="form.port" placeholder="1433" />
        </a-form-item>
        <a-form-item label="用户名" name="username">
          <a-input v-model:value="form.username" placeholder="请输入用户名" />
        </a-form-item>
        <a-form-item label="密码" name="password">
          <a-input-password
            v-model:value="form.password"
            :placeholder="editing ? '不修改请留空' : '请输入密码'"
          />
        </a-form-item>
        <a-form-item label="数据库名称" name="database" :rules="[{ required: true, message: '请输入数据库名称' }]">
          <div class="conn-inline">
            <a-auto-complete
              v-model:value="form.database"
              v-model:open="databaseOpen"
              class="conn-inline-grow"
              placeholder="请输入或从列表选择数据库名称"
              :options="databaseOptions"
              popup-class-name="database-select-dropdown"
              :filter-option="false"
              :default-active-first-option="false"
              @search="onDatabaseSearch"
              @focus="onDatabaseFocus"
              @blur="closeDatabaseOptions"
              @select="closeDatabaseOptions"
            />
            <a-button html-type="button" :loading="databaseLoading" @click="fetchDatabases">获取列表</a-button>
          </div>
        </a-form-item>
        <a-form-item v-if="editing?.id" label="数据字典">
          <div class="conn-dict">
            <span class="conn-dictStats">
              {{ dictStats ? `${dictStats.tables} 张表 / ${dictStats.fields} 个字段` : '未导入' }}
            </span>
            <a-upload accept=".xlsx,.xls,.csv" :show-upload-list="false" :before-upload="uploadDictionary">
              <a-button size="small" :loading="dictUploading">
                <template #icon><CloudUploadOutlined /></template>
                上传字典
              </a-button>
            </a-upload>
            <a-button size="small" danger @click="clearDictionary">清空字典</a-button>
          </div>
          <div class="conn-dictTip">
            文件首行需包含：表名、字段名、中文名（可选：字段说明）；字典按该连接所属数据库生效
          </div>
        </a-form-item>
        <template v-if="isKingdee">
          <a-form-item
            label="账套编码"
            name="accountSetCode"
            :rules="[{ required: true, message: '请输入账套编码，如 JHYH' }]"
            extra="MCP 询数用它区分账套，同公司多账套必须唯一"
          >
            <a-input v-model:value="form.accountSetCode" placeholder="如 JHYH / LST / THYH" />
          </a-form-item>
          <a-form-item label="账套名称" name="accountSetName">
            <a-input v-model:value="form.accountSetName" placeholder="如 金华亚虎 / 罗赛特 / 泰国亚虎" />
          </a-form-item>
        </template>
        <a-form-item
          label="增量同步方式"
          name="syncMode"
          extra="CDC 与订阅发布二选一；订阅发布走同库触发器 + 变更表，不建副本库。"
        >
          <a-radio-group v-model:value="form.syncMode" @change="syncTestResult = null">
            <a-radio-button value="CDC">CDC 变更捕获</a-radio-button>
            <a-radio-button value="PUBSUB">订阅发布</a-radio-button>
          </a-radio-group>
          <div v-if="syncTestResult" :class="['conn-syncState', syncTestResult.ok ? 'is-ok' : 'is-fail']">
            {{ syncTestResult.message }}
          </div>
        </a-form-item>
        <template v-if="syncModeValue === 'PUBSUB'">
          <a-form-item
            label="发布方式"
            extra="订阅发布固定使用同库触发器：在源表上建变更触发器、写同库变更表，由系统自动逐表启用，不创建副本库与分发库。"
          >
            <span>同库触发器（无需从库）</span>

          </a-form-item>
          <a-form-item label="采集间隔（秒）" name="intervalSeconds">
            <a-input v-model:value="form.intervalSeconds" type="number" :min="1" placeholder="15" />
          </a-form-item>
          <a-form-item label="变更表保留天数" name="retentionDays">
            <a-input v-model:value="form.retentionDays" type="number" :min="1" placeholder="7" />
          </a-form-item>
        </template>
        <a-form-item
          label="扩展配置"
          name="configJson"
          extra='可选，例如 {"jdbcUrl":"jdbc:sqlserver://127.0.0.1:1433;databaseName=K3DB"}，配置后优先使用。'
        >
          <a-textarea v-model:value="form.configJson" :rows="2" placeholder='{"jdbcUrl":"..."}' />
        </a-form-item>
      </a-form>
      <template #footer>
        <div class="conn-modal-footer">
          <a-button type="link" html-type="button" class="conn-testBtn" :loading="testing" @click="testDraft">
            <template #icon><ApiOutlined /></template>
            连接测试
          </a-button>
          <a-button type="link" html-type="button" :loading="syncTesting" @click="runSyncTest">
            同步方式测试
          </a-button>
          <div class="conn-modal-footerRight">
            <a-button html-type="button" @click="modalOpen = false">取消</a-button>
            <a-button type="primary" html-type="button" :loading="submitting" @click="submit">确定</a-button>
          </div>
        </div>
      </template>
    </a-modal>

    <TechDocDrawer :open="docOpen" doc-id="db-sync" @close="docOpen = false" />
  </PageShell>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref, watch } from 'vue';
import { Modal, message } from 'ant-design-vue';
import {
  ApiOutlined,
  CloudUploadOutlined,
  DatabaseOutlined,
  FileTextOutlined,
  FilterOutlined,
  HomeFilled,
  PlusOutlined,
  SearchOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import TechDocDrawer from '../../components/TechDocDrawer.vue';
import { connectionApi, dataSourceApi, type ConnectionItem } from '../../api';

/** 连接类型：按附图顺序展示为 4 列单选按钮 */
const DB_TYPES = [
  'SQL Server',
  'MySQL',
  'Oracle',
  'SQLite',
  'MariaDB',
  'PostgreSQL',
  '人大金仓',
  '达梦',
  'DB2',
  'DB2/AS400',
  'SSAS',
  'MongoDB',
  'XZAPI',
  'ODBC',
  'InfluxDB',
  'ElasticSearch',
  'SAP HANA',
  '瀚高',
];

const KINGDEE_TYPES = ['金蝶K3(SQL Server)', '金蝶云星空(SQL Server)', '金蝶EAS(Oracle)'];

const SYNC_MODE_LABEL: Record<string, string> = {
  CDC: 'CDC 变更捕获',
  SUB_TRIGGER: '订阅发布 · 触发器',
};

/** 连接上实际生效的增量方式：PUBSUB 时固定走同库触发器（事务复制已下架）。 */
const connectionSyncMode = (record: ConnectionItem) =>
  record.syncMode === 'PUBSUB' ? 'SUB_TRIGGER' : 'CDC';

const parseSyncOptions = (record: ConnectionItem): Record<string, unknown> => {
  if (!record.syncOptions) return {};
  try {
    return JSON.parse(record.syncOptions) as Record<string, unknown>;
  } catch {
    return {};
  }
};

const titleText = '数据库连接';

const connections = ref<ConnectionItem[]>([]);
const loading = ref(false);

/** 连接名称全局唯一：它直接作为数据源数据的表别名，重名会导致库/表无法区分 */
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

const selected = ref('all');
const keyword = ref('');
const typeFilter = ref('all');
const density = ref('standard');
const docOpen = ref(false);
const page = ref(1);
const pageSize = ref(20);
const modalOpen = ref(false);
const editing = ref<ConnectionItem | null>(null);
const form = reactive<Record<string, any>>({});
const formRef = ref<any>(null);
const dragOffset = reactive({ x: 0, y: 0 });
const testing = ref(false);
const submitting = ref(false);
const syncTesting = ref(false);
const syncTestResult = ref<{ ok: boolean; message: string } | null>(null);
const databaseLoading = ref(false);
const fetchedDatabases = ref<string[]>([]);
const databaseOpen = ref(false);
const databaseQuery = ref('');

/** 输入即打开候选并过滤，不再延迟 1 秒。 */
const onDatabaseSearch = (value: string) => {
  databaseQuery.value = value;
  databaseOpen.value = true;
  return true;
};

const onDatabaseFocus = () => {
  databaseQuery.value = '';
  databaseOpen.value = true;
};

const closeDatabaseOptions = () => {
  databaseOpen.value = false;
};

const dictStats = ref<{ tables: number; fields: number } | null>(null);
const dictUploading = ref(false);

const load = async () => {
  loading.value = true;
  try {
    // 数据库与金蝶第三方应用连接统一在数据库连接页维护
    const result = await connectionApi.list({ page: 1, pageSize: 500 });
    connections.value = result.list;
  } catch (error) {
    message.error(`连接加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

onMounted(() => {
  load();
  selected.value = 'all';
  page.value = 1;
});

const filtered = computed(() =>
  connections.value.filter((c) => {
    const matchSelected = selected.value === 'all' || c.name === selected.value;
    const matchType = typeFilter.value === 'all' || c.type === typeFilter.value;
    const key = keyword.value.toLowerCase();
    const matchKeyword =
      !key ||
      c.name.toLowerCase().includes(key) ||
      (c.database || '').toLowerCase().includes(key) ||
      (c.host || '').toLowerCase().includes(key);
    return matchSelected && matchType && matchKeyword;
  }),
);

const pageRows = computed(() =>
  filtered.value.slice((page.value - 1) * pageSize.value, page.value * pageSize.value),
);
const size = computed(() => (density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle'));
const selectedType = computed(() => form.type || '');
const isKingdee = computed(() => String(selectedType.value).startsWith('金蝶'));
const syncModeValue = computed(() => form.syncMode || 'CDC');
const typeCount = computed(() => new Set(connections.value.map((c) => c.type)).size);
const databaseOptions = computed(() => {
  const all = Array.from(
    new Set([
      ...fetchedDatabases.value,
      ...connections.value.map((c) => c.database).filter(Boolean),
    ]),
  );
  const key = databaseQuery.value.trim().toLowerCase();
  return all
    .filter((value) => !key || value.toLowerCase().includes(key))
    .map((value) => ({ label: value, value }));
});

const typeFilterOptions = [
  { label: '全部', value: 'all' },
  ...[...DB_TYPES, ...KINGDEE_TYPES].map((type) => ({ label: type, value: type })),
];

const filterDatabase = (input: string, option: any) =>
  String(option?.value || '').toLowerCase().includes(input.toLowerCase());

watch(
  [modalOpen, () => editing.value?.id],
  () => {
    if (!modalOpen.value || !editing.value?.id) {
      dictStats.value = null;
      return;
    }
    const id = editing.value.id;
    dataSourceApi
      .dictionaryStats(id)
      .then((stats) => (dictStats.value = stats))
      .catch(() => (dictStats.value = null));
  },
);

const onKeywordChange = (value: string) => {
  keyword.value = value;
  page.value = 1;
};
const onTypeFilterChange = (value: string) => {
  typeFilter.value = value;
  page.value = 1;
};
const resetFilters = () => {
  keyword.value = '';
  typeFilter.value = 'all';
  page.value = 1;
};

const importDictionary = async (file: File) => {
  if (!editing.value?.id) return;
  dictUploading.value = true;
  try {
    const result = await dataSourceApi.importDictionary(editing.value.id, file);
    dictStats.value = result;
    message.success(`字典已导入：${result.tables} 张表 / ${result.fields} 个字段`);
  } catch (error) {
    message.error(`字典导入失败：${(error as Error).message}`);
  } finally {
    dictUploading.value = false;
  }
};

const uploadDictionary = (file: File) => {
  if (!editing.value?.id) {
    message.warning('请先保存连接，再上传字典');
    return false;
  }
  void importDictionary(file);
  return false;
};

const clearDictionary = () => {
  if (!editing.value?.id) return;
  const id = editing.value.id;
  Modal.confirm({
    title: '清空数据字典',
    content: '将删除该数据库下全部字典别名，是否继续？',
    okText: '清空',
    okButtonProps: { danger: true },
    onOk: async () => {
      try {
        await dataSourceApi.clearDictionary(id);
        dictStats.value = { tables: 0, fields: 0 };
        message.success('字典已清空');
      } catch (error) {
        message.error(`清空失败：${(error as Error).message}`);
      }
    },
  });
};

const resetForm = (values: Record<string, any>) => {
  Object.keys(form).forEach((key) => delete form[key]);
  Object.assign(form, values);
  nextTick(() => formRef.value?.clearValidate?.());
};

const openCreate = () => {
  editing.value = null;
  syncTestResult.value = null;
  resetDrag();
  resetForm({
    type: 'SQL Server',
    port: '1433',
    syncMode: 'CDC',
    pubsubType: 'SUB_TRIGGER',
    intervalSeconds: 15,
    retentionDays: 7,
  });
  modalOpen.value = true;
};

const openEdit = (record: ConnectionItem) => {
  editing.value = record;
  syncTestResult.value = null;
  resetDrag();
  resetForm({
    ...record,
    ...parseSyncOptions(record),
    syncMode: record.syncMode || 'CDC',
    // 历史事务复制连接统一回落为同库触发器
    pubsubType: 'SUB_TRIGGER',
  });
  modalOpen.value = true;
};

const resetDrag = () => {
  dragOffset.x = 0;
  dragOffset.y = 0;
  fetchedDatabases.value = [];
  closeDatabaseOptions();
  databaseQuery.value = '';
};

/** 表单直测 / 获取数据库列表共用的临时连接配置（不落库）。 */
const draftPayload = (): Partial<ConnectionItem> => ({
  name: form.name,
  type: form.type,
  host: form.host,
  port: form.port,
  username: form.username,
  password: form.password,
  database: form.database,
  configJson: form.configJson,
});

const fetchDatabases = async () => {
  if (!form.host || !form.port) {
    message.warning('请先填写服务器地址与端口');
    return;
  }
  databaseLoading.value = true;
  try {
    const list = await connectionApi.databases(draftPayload());
    fetchedDatabases.value = list;
    if (list.length) message.success(`已获取 ${list.length} 个数据库，可在下拉中选择`);
    else message.warning('未获取到数据库，请检查账号是否有权限');
  } catch (error) {
    message.error(`获取数据库列表失败：${(error as Error).message}`);
  } finally {
    databaseLoading.value = false;
  }
};

const testDraft = async () => {
  if (!form.host || !form.port) {
    message.warning('请先填写服务器地址与端口');
    return;
  }
  testing.value = true;
  try {
    const ok = await connectionApi.testDraft(draftPayload());
    if (ok) message.success('连接成功');
    else message.error('连接失败，请检查地址、端口、账号与密码');
  } catch (error) {
    message.error(`连接测试失败：${(error as Error).message}`);
  } finally {
    testing.value = false;
  }
};

/** 测试当前表单所选增量同步方式；新建连接不通过则不允许保存。 */
const runSyncTest = async (silent = false) => {
  if (!form.host || !form.port) {
    if (!silent) message.warning('请先填写服务器地址与端口');
    return null;
  }
  syncTesting.value = true;
  try {
    const result = await connectionApi.testSync({ ...draftPayload(), syncMode: form.syncMode });
    syncTestResult.value = { ok: result.ok, message: result.message };
    if (!silent) {
      if (result.ok) message.success(result.message);
      else message.error(result.message);
    }
    return result;
  } catch (error) {
    const text = `同步方式测试失败：${(error as Error).message}`;
    syncTestResult.value = { ok: false, message: text };
    if (!silent) message.error(text);
    return null;
  } finally {
    syncTesting.value = false;
  }
};

let dragState: { startX: number; startY: number; originX: number; originY: number } | null = null;

const onDragMove = (event: MouseEvent) => {
  if (!dragState) return;
  dragOffset.x = dragState.originX + (event.clientX - dragState.startX);
  dragOffset.y = dragState.originY + (event.clientY - dragState.startY);
};

const onDragEnd = () => {
  dragState = null;
  document.removeEventListener('mousemove', onDragMove);
  document.removeEventListener('mouseup', onDragEnd);
  document.body.style.userSelect = '';
};

const onDragStart = (event: MouseEvent) => {
  const target = event.target as HTMLElement | null;
  if (!target?.closest('.conn-edit-dialog .ant-modal-header') || target.closest('.ant-modal-close')) return;
  dragState = { startX: event.clientX, startY: event.clientY, originX: dragOffset.x, originY: dragOffset.y };
  document.addEventListener('mousemove', onDragMove);
  document.addEventListener('mouseup', onDragEnd);
  document.body.style.userSelect = 'none';
  event.preventDefault();
};

onMounted(() => document.addEventListener('mousedown', onDragStart));
onBeforeUnmount(() => {
  document.removeEventListener('mousedown', onDragStart);
  onDragEnd();
});

const submit = async () => {
  try {
    await formRef.value?.validate();
  } catch {
    return;
  }
  const values: Record<string, any> = { ...form };
  const { intervalSeconds, retentionDays } = values;
  delete values.intervalSeconds;
  delete values.retentionDays;
  delete values.tablePrefix;
  delete values.replicaDatabase;
  delete values.distributionDatabase;
  delete values.publicationName;
  const isPubsub = values.syncMode === 'PUBSUB';
  // 事务复制已下架：订阅发布一律按同库触发器保存
  if (isPubsub) values.pubsubType = 'SUB_TRIGGER';
  else delete values.pubsubType;
  const syncOptions = {
    intervalSeconds,
    ...(isPubsub ? { retentionDays } : {}),
  };
  const connectionCategory = String(values.type || '').startsWith('金蝶') ? 'kingdee' : 'database';
  const payload = { ...values, category: connectionCategory, syncOptions: JSON.stringify(syncOptions) } as Partial<ConnectionItem>;

  // 保存前强制测试所选同步方式：新建连接不通过不允许新增；已有连接才允许回退同库触发器
  let syncResult = await runSyncTest(true);
  if (!syncResult?.ok) {
    if (editing.value && values.syncMode !== 'PUBSUB') {
      const fallback = await new Promise<boolean>((resolve) => {
        Modal.confirm({
          title: '当前同步方式不可用',
          content: `${syncResult?.message || '同步方式测试未通过'}。是否回退为「订阅发布（同库触发器）」并重新测试？`,
          okText: '回退并测试',
          cancelText: '取消',
          onOk: () => resolve(true),
          onCancel: () => resolve(false),
        });
      });
      if (!fallback) {
        message.error('同步方式测试未通过，未保存');
        return;
      }
      values.syncMode = 'PUBSUB';
      values.pubsubType = 'SUB_TRIGGER';
      form.syncMode = 'PUBSUB';
      form.pubsubType = 'SUB_TRIGGER';
      payload.syncMode = 'PUBSUB';
      payload.pubsubType = 'SUB_TRIGGER';
      syncResult = await runSyncTest(true);
      if (!syncResult?.ok) {
        message.error(`回退触发器后仍不可用：${syncResult?.message || '未知原因'}`);
        return;
      }
    } else {
      message.error(`同步方式测试不通过，无法保存：${syncResult?.message || '未知原因'}`);
      return;
    }
  }

  submitting.value = true;
  try {
    if (editing.value) {
      await connectionApi.update(editing.value.id, payload);
    } else {
      await connectionApi.create(payload);
    }
    modalOpen.value = false;
    message.success(editing.value ? '连接已更新' : '创建成功');
    await load();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  } finally {
    submitting.value = false;
  }
};

const testConnection = async (record: ConnectionItem) => {
  try {
    const ok = await connectionApi.test(record.id);
    if (ok) message.success(`「${record.name}」连接成功`);
    else message.error(`「${record.name}」连接失败，请检查地址与账号`);
    await load();
  } catch (error) {
    message.error(`连接测试失败：${(error as Error).message}`);
  }
};

const removeConnection = (record: ConnectionItem) => {
  Modal.confirm({
    title: '删除连接',
    content: `确定删除「${record.name}」吗？已接入的数据源表不会自动删除。`,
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
  {
    title: '连接名称',
    dataIndex: 'name',
    key: 'name',
    width: 180,
    sorter: (a: ConnectionItem, b: ConnectionItem) => a.name.localeCompare(b.name),
  },
  {
    title: '连接类型',
    dataIndex: 'type',
    width: 190,
    sorter: (a: ConnectionItem, b: ConnectionItem) => a.type.localeCompare(b.type),
  },
  {
    title: '服务器地址',
    key: 'address',
    width: 180,
    sorter: (a: ConnectionItem, b: ConnectionItem) =>
      `${a.host}:${a.port}`.localeCompare(`${b.host}:${b.port}`),
  },
  { title: '数据库名称', dataIndex: 'database', key: 'database', width: 180 },
  { title: '账套', key: 'accountSet', width: 180 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 110 },
  { title: '增量同步', key: 'syncMode', width: 190 },
  { title: '最后编辑用户', dataIndex: 'creator', width: 140 },
  { title: '最后编辑时间', dataIndex: 'updatedAt', width: 175 },
  { title: '操作', key: 'action', width: 200 },
];
</script>

<style>
/* 弹窗打开时锁定背景滚动，滚动只发生在弹窗内容区 */
body:has(.conn-edit-dialog) {
  overflow: hidden !important;
}

body:has(.conn-edit-dialog) .ant-layout-content,
body:has(.conn-edit-dialog) .lp-pageShell,
body:has(.conn-edit-dialog) .lp-body,
body:has(.conn-edit-dialog) .lp-resource,
body:has(.conn-edit-dialog) .lp-resourceRight,
body:has(.conn-edit-dialog) .lp-tableWrap {
  overflow: hidden !important;
}

.conn-edit-dialog .ant-modal {
  top: 48px;
  padding-bottom: 0;
}

.conn-edit-dialog .ant-modal-header {
  cursor: move;
  user-select: none;
}

.conn-edit-dialog .ant-modal-body {
  overscroll-behavior: contain;
}

/* 表单按参考图左置标签 + 紧凑行距 */
.conn-edit-form .ant-form-item {
  margin-bottom: 10px;
}

.conn-edit-form .ant-form-item-label {
  padding-right: 10px;
}

.conn-edit-form .ant-form-item-label > label {
  height: 30px;
  font-size: 13px;
  color: #1a1a1a;
}

.conn-edit-form .ant-form-item-extra {
  margin-top: 2px;
  font-size: 11px;
  line-height: 16px;
}

/* 连接类型：4 列单选按钮组 */
.conn-typeGrid {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 6px 12px;
  width: 100%;
}

.conn-typeGrid .ant-radio-wrapper {
  margin-inline-end: 0;
  font-size: 13px;
  white-space: nowrap;
}

.conn-typeSubLabel {
  margin: 8px 0 6px;
  font-size: 12px;
  color: rgba(26, 26, 26, 0.45);
}

.conn-inline {
  display: flex;
  align-items: flex-start;
  gap: 8px;
}

.conn-inline-grow {
  flex: 1;
  min-width: 0;
}

.conn-dict {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.conn-dictStats {
  font-size: 13px;
  color: rgba(26, 26, 26, 0.65);
}

.conn-dictTip {
  margin-top: 2px;
  font-size: 12px;
  line-height: 18px;
  color: rgba(26, 26, 26, 0.45);
}

.conn-modal-footer {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.conn-modal-footerRight {
  display: flex;
  gap: 8px;
}

.conn-testBtn {
  padding-inline: 0;
}

.conn-syncState {
  margin-top: 6px;
  font-size: 12px;
  line-height: 18px;
}
.conn-syncState.is-ok {
  color: #389e0d;
}
.conn-syncState.is-fail {
  color: #ff4d4f;
}
</style>
