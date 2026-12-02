<template>
  <PageShell v-if="!config" title="中控连接">
    <EmptyBlock text="页面不存在" />
  </PageShell>

  <template v-else>
    <SimpleCrudPage
      :title="config.title"
      row-key="id"
      :columns="config.columns"
      :fields="config.fields"
      :keyword-fields="config.keywordFields"
      :load="loadRows"
      :create="createRow"
      :update="updateRow"
      :remove="removeRow"
      :row-actions="rowActions"
    />

    <a-modal
      v-if="config.logModule"
      :open="logOpen"
      :title="config.logTitle"
      :width="900"
      :footer="null"
      destroy-on-close
      @cancel="logOpen = false"
    >
      <a-table
        row-key="id"
        size="small"
        :loading="logLoading"
        :data-source="logRows"
        :columns="logColumns"
        :pagination="{ pageSize: 10 }"
      >
        <template #emptyText><EmptyBlock text="暂无日志" /></template>
      </a-table>
    </a-modal>

    <a-modal
      :title="execKind === 'stream' ? '执行连接流' : '测试消息触发'"
      :open="execKind !== null"
      :width="760"
      ok-text="执行"
      :confirm-loading="execRunning"
      destroy-on-close
      @ok="runExec"
      @cancel="execKind = null"
    >
      <a-textarea v-model:value="execValue" :rows="6" :placeholder="execPlaceholder" />
      <pre v-if="execResult" :style="resultStyle">{{ execResult }}</pre>
    </a-modal>
  </template>
</template>

<script setup lang="ts">
import { computed, h, ref, type VNode } from 'vue';
import { useRoute } from 'vue-router';
import { Button, Tag, message } from 'ant-design-vue';
import SimpleCrudPage from '../../components/live/SimpleCrudPage.vue';
import PageShell from '../../components/live/PageShell.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import type { CrudColumn, CrudField } from '../../components/live/types';
import { connectApi, type ConnectRow } from '../../api';

const flag = (value: unknown, on = '启用', off = '停用') =>
  Number(value) === 1 ? h(Tag, { color: 'success' }, () => on) : h(Tag, {}, () => off);

const text = (value: unknown) => (value === null || value === undefined || value === '' ? '-' : String(value));

const logColumns = [
  {
    title: '时间',
    dataIndex: 'create_time',
    width: 190,
    customRender: ({ text: value }: { text: unknown }) => text(value),
  },
  {
    title: '结果',
    dataIndex: 'status',
    width: 100,
    customRender: ({ text: value }: { text: unknown }) =>
      String(value) === '1' || String(value) === 'success'
        ? h(Tag, { color: 'success' }, () => '成功')
        : h(Tag, { color: 'error' }, () => '失败'),
  },
  {
    title: '信息',
    dataIndex: 'message',
    ellipsis: true,
    customRender: ({ text: value }: { text: unknown }) => text(value),
  },
];

const STATUS_OPTIONS = [
  { label: '启用', value: 1 },
  { label: '停用', value: 0 },
];

interface ModuleConfig {
  module: string;
  title: string;
  columns: CrudColumn[];
  fields: CrudField[];
  keywordFields: string[];
  readOnly?: boolean;
  run?: boolean;
  push?: boolean;
  logModule?: string;
  logFilterKey?: string;
  logTitle?: string;
}

const configs: Record<string, ModuleConfig> = {
  '/mcp-connect/connections': {
    module: 'connections',
    title: '数据连接',
    keywordFields: ['name', 'db_type', 'host'],
    columns: [
      { title: '连接名称', dataIndex: 'name', width: 180, render: text },
      { title: '类型', dataIndex: 'db_type', width: 120, render: text },
      { title: '主机', dataIndex: 'host', width: 160, render: text },
      { title: '端口', dataIndex: 'port', width: 90, render: text },
      { title: '数据库', dataIndex: 'database', width: 160, render: text },
      { title: '用户名', dataIndex: 'username', width: 120, render: text },
      { title: '状态', dataIndex: 'status', width: 100, render: (value) => flag(value, '已连接', '未连接') },
      { title: '更新时间', dataIndex: 'update_time', width: 180, render: text },
    ],
    fields: [
      { name: 'name', label: '连接名称', required: true },
      { name: 'db_type', label: '数据库类型', type: 'select', options: [{ label: 'SQL Server', value: 'sqlserver' }, { label: 'MySQL', value: 'mysql' }] },
      { name: 'host', label: '主机地址', required: true, placeholder: '127.0.0.1' },
      { name: 'port', label: '端口', type: 'number', placeholder: '1433' },
      { name: 'database', label: '数据库名称' },
      { name: 'username', label: '用户名' },
      { name: 'password', label: '密码' },
      { name: 'auth_type', label: '认证方式', type: 'select', options: [{ label: 'SQL Server 认证', value: 'sql' }, { label: 'Windows 认证', value: 'windows' }] },
      { name: 'instance', label: '实例名' },
      { name: 'charset', label: '字符集' },
      { name: 'max_pool_size', label: '最大连接数', type: 'number' },
      { name: 'timeout', label: '超时时间(秒)', type: 'number' },
      { name: 'status', label: '状态', type: 'select', options: [{ label: '已连接', value: 1 }, { label: '未连接', value: 0 }] },
      { name: 'description', label: '描述', type: 'textarea' },
    ],
  },
  '/mcp-connect/jobs': {
    module: 'jobs',
    title: '定时任务',
    run: true,
    keywordFields: ['name', 'type', 'http_url'],
    logModule: 'job-logs',
    logFilterKey: 'jobId',
    logTitle: '作业执行日志',
    columns: [
      { title: '作业名称', dataIndex: 'name', width: 200, render: text },
      { title: '类型', dataIndex: 'type', width: 100, render: text },
      { title: 'Cron', dataIndex: 'cron_expr', width: 170, render: text },
      { title: '请求地址', dataIndex: 'http_url', ellipsis: true, render: text },
      { title: '上线', dataIndex: 'is_online', width: 90, render: (value) => flag(value, '已上线', '未上线') },
      { title: '更新时间', dataIndex: 'update_time', width: 180, render: text },
    ],
    fields: [
      { name: 'name', label: '作业名称', required: true },
      { name: 'type', label: '类型', type: 'select', options: [{ label: 'HTTP', value: 'HTTP' }, { label: '连接流', value: 'FLOW' }] },
      { name: 'describe', label: '描述', type: 'textarea' },
      { name: 'cron_expr', label: 'Cron 表达式', placeholder: '0 0/5 * * * ?' },
      { name: 'flow_id', label: '连接流 ID', type: 'number' },
      { name: 'http_url', label: 'HTTP 地址' },
      { name: 'http_method', label: 'HTTP 方法', type: 'select', options: [{ label: 'POST', value: 'POST' }, { label: 'GET', value: 'GET' }, { label: 'PUT', value: 'PUT' }, { label: 'DELETE', value: 'DELETE' }] },
      { name: 'http_headers', label: '请求头(JSON)', type: 'textarea' },
      { name: 'input_params', label: '入参配置(JSON)', type: 'textarea' },
      { name: 'output_params', label: '出参配置(JSON)', type: 'textarea' },
      { name: 'global_properties_id', label: '存储到全局参数 ID', type: 'number' },
      { name: 'is_online', label: '上线状态', type: 'select', options: [{ label: '已上线', value: 1 }, { label: '未上线', value: 0 }] },
      { name: 'remark', label: '备注', type: 'textarea' },
    ],
  },
  '/mcp-connect/streams': {
    module: 'streams',
    title: '连接流',
    keywordFields: ['name', 'type', 'protocol'],
    logModule: 'stream-logs',
    logFilterKey: 'streamId',
    logTitle: '连接流执行日志',
    columns: [
      { title: '连接流名称', dataIndex: 'name', width: 200, render: text },
      { title: '类型', dataIndex: 'type', width: 110, render: text },
      { title: '协议', dataIndex: 'protocol', width: 110, render: text },
      { title: '描述', dataIndex: 'describe', ellipsis: true, render: text },
      { title: '上线', dataIndex: 'is_online', width: 90, render: (value) => flag(value, '已上线', '未上线') },
      { title: '更新时间', dataIndex: 'update_time', width: 180, render: text },
    ],
    fields: [
      { name: 'name', label: '连接流名称', required: true },
      { name: 'type', label: '类型' },
      { name: 'protocol', label: '协议', placeholder: 'HTTP / MQ / 自定义' },
      { name: 'describe', label: '描述', type: 'textarea' },
      { name: 'chart_data', label: '画布配置(JSON)', type: 'textarea' },
      { name: 'is_online', label: '上线状态', type: 'select', options: [{ label: '已上线', value: 1 }, { label: '未上线', value: 0 }] },
    ],
  },
  '/mcp-connect/properties': {
    module: 'properties',
    title: '全局参数',
    keywordFields: ['name', 'prop_key'],
    columns: [
      { title: '参数名称', dataIndex: 'name', width: 200, render: text },
      { title: 'Key', dataIndex: 'prop_key', width: 200, render: text },
      { title: '类型', dataIndex: 'type', width: 120, render: text },
      { title: '值', dataIndex: 'value', ellipsis: true, render: text },
      { title: '更新时间', dataIndex: 'update_time', width: 180, render: text },
    ],
    fields: [
      { name: 'name', label: '参数名称', required: true },
      { name: 'prop_key', label: '参数 Key', required: true },
      { name: 'type', label: '类型', type: 'select', options: [{ label: '文本', value: 'string' }, { label: '数字', value: 'number' }, { label: 'JSON', value: 'json' }] },
      { name: 'value', label: '参数值', type: 'textarea' },
    ],
  },
  '/mcp-connect/triggers': {
    module: 'triggers',
    title: '消息触发',
    keywordFields: ['name', 'keywords', 'remark'],
    logModule: 'trigger-logs',
    logFilterKey: 'triggerId',
    logTitle: '消息触发日志',
    columns: [
      { title: '触发名称', dataIndex: 'name', width: 200, render: text },
      { title: '匹配方式', dataIndex: 'match_type', width: 110, render: text },
      { title: '关键词', dataIndex: 'keywords', ellipsis: true, render: text },
      { title: '目标连接流', dataIndex: 'stream_id', width: 120, render: text },
      { title: '目标连接器', dataIndex: 'target_bridge_id', width: 120, render: text },
      { title: '状态', dataIndex: 'status', width: 90, render: (value) => flag(value) },
      { title: '更新时间', dataIndex: 'update_time', width: 180, render: text },
    ],
    fields: [
      { name: 'name', label: '触发名称', required: true },
      { name: 'match_type', label: '匹配方式', type: 'select', options: [{ label: '关键词', value: 'keyword' }, { label: '正则', value: 'regex' }] },
      { name: 'keywords', label: '关键词/正则', type: 'textarea', placeholder: '多个用逗号或换行分隔；正则模式每行一条' },
      { name: 'bot_id', label: '机器人 ID', type: 'number' },
      { name: 'stream_id', label: '目标连接流 ID', type: 'number' },
      { name: 'target_bridge_id', label: '目标连接器 ID', type: 'number' },
      { name: 'status', label: '状态', type: 'select', options: STATUS_OPTIONS },
      { name: 'remark', label: '备注', type: 'textarea' },
    ],
  },
  '/mcp-connect/bots': {
    module: 'bots',
    title: '机器人配置',
    push: true,
    keywordFields: ['name', 'bot_type', 'webhook'],
    logModule: 'push-logs',
    logFilterKey: 'botId',
    logTitle: '推送日志',
    columns: [
      { title: '机器人名称', dataIndex: 'name', width: 200, render: text },
      { title: '类型', dataIndex: 'bot_type', width: 120, render: text },
      { title: 'Webhook', dataIndex: 'webhook', ellipsis: true, render: text },
      { title: '启用', dataIndex: 'enabled', width: 90, render: (value) => flag(value) },
      { title: '更新时间', dataIndex: 'update_time', width: 180, render: text },
    ],
    fields: [
      { name: 'name', label: '机器人名称', required: true },
      { name: 'bot_type', label: '类型', type: 'select', options: [{ label: '钉钉', value: 'dingtalk' }, { label: '企业微信', value: 'wecom' }] },
      { name: 'webhook', label: 'Webhook 地址' },
      { name: 'secret', label: '签名密钥' },
      { name: 'enabled', label: '启用', type: 'select', options: STATUS_OPTIONS },
      { name: 'remark', label: '备注', type: 'textarea' },
    ],
  },
  '/mcp-connect/platform': {
    module: 'platform-apps',
    title: '开放平台',
    keywordFields: ['name', 'app_key'],
    columns: [
      { title: '应用名称', dataIndex: 'name', width: 200, render: text },
      { title: 'AppKey', dataIndex: 'app_key', width: 200, render: text },
      { title: '回调地址', dataIndex: 'callback_url', ellipsis: true, render: text },
      { title: '状态', dataIndex: 'status', width: 90, render: (value) => flag(value) },
      { title: '更新时间', dataIndex: 'update_time', width: 180, render: text },
    ],
    fields: [
      { name: 'name', label: '应用名称', required: true },
      { name: 'app_key', label: 'AppKey', required: true },
      { name: 'app_secret', label: 'AppSecret' },
      { name: 'callback_url', label: '回调地址' },
      { name: 'status', label: '状态', type: 'select', options: STATUS_OPTIONS },
      { name: 'remark', label: '备注', type: 'textarea' },
    ],
  },
  '/mcp-connect/oa-etl': {
    module: 'oa-etl',
    title: 'OA ETL',
    keywordFields: ['name', 'target_table', 'remark'],
    columns: [
      { title: '任务名称', dataIndex: 'name', width: 200, render: text },
      { title: '数据连接 ID', dataIndex: 'connection_id', width: 120, render: text },
      { title: '目标表', dataIndex: 'target_table', width: 180, render: text },
      { title: 'Cron', dataIndex: 'cron_expr', width: 170, render: text },
      { title: '状态', dataIndex: 'status', width: 90, render: (value) => flag(value) },
      { title: '最近执行', dataIndex: 'last_run_time', width: 180, render: text },
    ],
    fields: [
      { name: 'name', label: '任务名称', required: true },
      { name: 'connection_id', label: '数据连接 ID', type: 'number' },
      { name: 'source_sql', label: '源 SQL', type: 'textarea' },
      { name: 'target_table', label: '目标表', required: true },
      { name: 'cron_expr', label: 'Cron 表达式' },
      { name: 'status', label: '状态', type: 'select', options: STATUS_OPTIONS },
      { name: 'remark', label: '备注', type: 'textarea' },
    ],
  },
};

/** 中控连接通用模块页：路径 → 配置 → SimpleCrudPage，保持与企业数据页同构的 LiveUI 外壳。 */
const route = useRoute();
const config = computed<ModuleConfig | undefined>(() => configs[route.path]);

const logOpen = ref(false);
const logRows = ref<ConnectRow[]>([]);
const logLoading = ref(false);
const execKind = ref<'stream' | 'trigger' | null>(null);
const execId = ref(0);
const execValue = ref('{}');
const execResult = ref('');
const execRunning = ref(false);

const resultStyle = {
  maxHeight: '380px',
  overflow: 'auto',
  background: '#0f172a',
  color: '#e2e8f0',
  padding: '12px',
  borderRadius: '8px',
  fontSize: '12px',
  marginTop: '12px',
};

const loadRows = () => connectApi.list(config.value!.module, { pageSize: 500 });

const createRow = computed(() => {
  const cfg = config.value;
  return cfg?.readOnly ? undefined : (body: Record<string, unknown>) => connectApi.create(cfg!.module, body);
});

const updateRow = computed(() => {
  const cfg = config.value;
  return cfg?.readOnly ? undefined : (id: number, body: Record<string, unknown>) => connectApi.update(cfg!.module, id, body);
});

const removeRow = computed(() => {
  const cfg = config.value;
  return cfg?.readOnly ? undefined : (id: number) => connectApi.remove(cfg!.module, id);
});

const openLog = async (record: ConnectRow) => {
  if (!config.value?.logModule || !config.value.logFilterKey) return;
  logOpen.value = true;
  logLoading.value = true;
  try {
    logRows.value = await connectApi.list(config.value.logModule, {
      [config.value.logFilterKey]: record.id,
      pageSize: 200,
    });
  } catch (error) {
    message.error((error as Error).message);
  } finally {
    logLoading.value = false;
  }
};

const openExec = (kind: 'stream' | 'trigger', record: ConnectRow, defaultValue: string) => {
  execKind.value = kind;
  execId.value = record.id;
  execValue.value = defaultValue;
  execResult.value = '';
};

const runExec = async () => {
  if (!execKind.value) return;
  execRunning.value = true;
  execResult.value = '执行中…';
  try {
    let result: Record<string, unknown>;
    if (execKind.value === 'trigger') {
      result = await connectApi.dispatchTrigger({ message: execValue.value });
    } else {
      const input = execValue.value.trim() ? JSON.parse(execValue.value) : {};
      result = await connectApi.runStream(execId.value, input);
    }
    execResult.value = JSON.stringify(result, null, 2);
  } catch (error) {
    execResult.value = `执行失败：${(error as Error).message}`;
  } finally {
    execRunning.value = false;
  }
};

const execEnabled = computed(
  () => config.value?.module === 'streams' || config.value?.module === 'triggers',
);

const execPlaceholder = computed(() =>
  execKind.value === 'trigger' ? '输入要匹配的消息正文' : '入参 JSON，例如 {"orderId":"123"}',
);

const rowActions = computed<((record: Record<string, any>) => VNode[]) | undefined>(() => {
  const cfg = config.value;
  if (!cfg) return undefined;
  const enabled = !!cfg.logModule || !!cfg.run || !!cfg.push || execEnabled.value;
  if (!enabled) return undefined;

  return (record: Record<string, any>) => {
    const nodes: VNode[] = [];
    if (cfg.run) {
      nodes.push(
        h(
          Button,
          {
            type: 'link',
            size: 'small',
            onClick: async () => {
              try {
                const result = await connectApi.runJob(record.id);
                if (result.ok) {
                  message.success('执行成功');
                } else {
                  message.error(String(result.message || '执行失败'));
                }
              } catch (error) {
                message.error((error as Error).message);
              }
            },
          },
          () => '执行一次',
        ),
      );
    }
    if (cfg.push) {
      nodes.push(
        h(
          Button,
          {
            type: 'link',
            size: 'small',
            onClick: async () => {
              try {
                const result = await connectApi.testBot(record.id);
                if (result.ok) {
                  message.success('已推送测试消息');
                } else {
                  message.error(String(result.message || '推送失败'));
                }
              } catch (error) {
                message.error((error as Error).message);
              }
            },
          },
          () => '测试推送',
        ),
      );
    }
    if (cfg.module === 'streams') {
      nodes.push(
        h(Button, { type: 'link', size: 'small', onClick: () => openExec('stream', record as ConnectRow, '{}') }, () => '执行'),
      );
    }
    if (cfg.module === 'triggers') {
      nodes.push(
        h(Button, { type: 'link', size: 'small', onClick: () => openExec('trigger', record as ConnectRow, '') }, () => '测试匹配'),
      );
    }
    if (cfg.logModule) {
      nodes.push(
        h(Button, { type: 'link', size: 'small', onClick: () => openLog(record as ConnectRow) }, () => '日志'),
      );
    }
    return nodes;
  };
});
</script>
