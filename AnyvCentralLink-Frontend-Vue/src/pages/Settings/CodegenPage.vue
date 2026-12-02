<template>
  <PageShell title="代码生成">
    <template #actions>
      <a-button v-if="files" @click="downloadAll">
        <template #icon><DownloadOutlined /></template>
        下载全部
      </a-button>
    </template>

    <div style="display: flex; gap: 10px; flex-wrap: wrap; margin-bottom: 14px">
      <a-select v-model:value="database" style="width: 240px" placeholder="选择数据库" :options="databaseOptions" />
      <a-select
        v-model:value="table"
        style="width: 280px"
        placeholder="选择表"
        show-search
        :options="tableOptions"
      />
      <a-input v-model:value="moduleName" style="width: 180px" placeholder="模块名" />
      <a-input v-model:value="businessName" style="width: 180px" placeholder="业务名称（可选）" />
      <a-button type="primary" :loading="loading" @click="generate">生成代码</a-button>
    </div>

    <a-tabs v-if="files" :items="tabItems" />
    <a-space v-else direction="vertical" style="width: 100%; margin-top: 40px">
      <EmptyBlock text="先选择数据库与表，再点击「生成代码」" />
    </a-space>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, onMounted, ref, watch } from 'vue';
import { Button, message } from 'ant-design-vue';
import { DownloadOutlined } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import { codegenApi, type CodegenTableItem } from '../../api';

const databases = ref<string[]>([]);
const database = ref<string>();
const tables = ref<CodegenTableItem[]>([]);
const table = ref<string>();
const moduleName = ref('generated');
const businessName = ref('');
const files = ref<Record<string, string> | null>(null);
const loading = ref(false);

const databaseOptions = computed(() => databases.value.map((item) => ({ label: item, value: item })));
const tableOptions = computed(() =>
  tables.value.map((item) => ({ label: `${item.schema}.${item.table}`, value: item.table })),
);

const loadTables = (db: string) => {
  codegenApi
    .tables(db)
    .then((list) => {
      tables.value = list;
      table.value = list[0]?.table;
    })
    .catch((error) => message.error((error as Error).message));
};

onMounted(() => {
  codegenApi
    .databases()
    .then((list) => {
      databases.value = list;
      if (list.length) database.value = list[0];
    })
    .catch((error) => message.error((error as Error).message));
});

watch(database, (db) => {
  if (db) loadTables(db);
});

const generate = async () => {
  if (!database.value || !table.value) {
    message.warning('请先选择库和表');
    return;
  }
  const current = tables.value.find((item) => item.table === table.value);
  loading.value = true;
  try {
    const result = await codegenApi.preview({
      database: database.value,
      schema: current?.schema,
      table: table.value,
      moduleName: moduleName.value,
      businessName: businessName.value || undefined,
    });
    files.value = result;
    message.success(`已生成 ${Object.keys(result).length} 个文件`);
  } catch (error) {
    message.error((error as Error).message);
  } finally {
    loading.value = false;
  }
};

const download = (path: string, content: string) => {
  const blob = new Blob([content], { type: 'text/plain;charset=utf-8' });
  const url = URL.createObjectURL(blob);
  const link = document.createElement('a');
  link.href = url;
  link.download = path.split('/').pop() || 'generated.txt';
  link.click();
  URL.revokeObjectURL(url);
};

const downloadAll = () => {
  if (!files.value) return;
  Object.entries(files.value).forEach(([path, content]) => download(path, content));
};

const tabItems = computed(() =>
  Object.entries(files.value ?? {}).map(([path, content]) => ({
    key: path,
    label: path.split('/').pop(),
    children: h('div', null, [
      h('div', { style: 'margin-bottom:8px;display:flex;gap:10px;align-items:center' }, [
        h('span', { style: 'color:#888' }, path),
        h(
          Button,
          { size: 'small', onClick: () => download(path, content) },
          { icon: () => h(DownloadOutlined), default: () => '下载' },
        ),
      ]),
      h(
        'pre',
        {
          style:
            'max-height:calc(100vh - 320px);overflow:auto;background:#0f172a;color:#e2e8f0;padding:14px;border-radius:8px;font-size:12px;line-height:1.6',
        },
        content,
      ),
    ]),
  })),
);
</script>
