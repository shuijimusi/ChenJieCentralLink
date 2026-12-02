<template>
  <PageShell
    title="应用下载管理"
    subtitle="维护电脑端 / 安卓端安装包，发布后出现在公开下载页"
  >
    <template #actions>
      <a-space>
        <a-tag :color="isAdmin ? 'success' : 'default'" style="margin-inline-end: 0">
          {{ userName ? `当前用户：${userName}${isAdmin ? '（管理员）' : ''}` : '未识别用户（UserName）' }}
        </a-tag>
        <template v-if="isAdmin">
          <a-button @click="openAdmins">
            <template #icon><SafetyCertificateOutlined /></template>
            管理员设置
          </a-button>
          <a-button @click="openSettings">
            <template #icon><SettingOutlined /></template>
            下载页设置
          </a-button>
        </template>
        <a-button :href="appDownloadApi.portalUrl" target="_blank" rel="noreferrer">
          <template #icon><DownloadOutlined /></template>
          打开下载页
        </a-button>
        <a-button @click="refresh">
          <template #icon><ReloadOutlined /></template>
          刷新
        </a-button>
      </a-space>
    </template>

    <div v-if="!isAdmin" style="padding-bottom: 12px">
      <a-alert
        type="info"
        show-icon
        message="当前账号不是平台管理员，仅可查看下载应用；设置与编辑入口已隐藏。"
        description="内置管理员为 admin；其他账号在「用户管理」中授予「管理员」角色后即可维护，管理员也可在「管理员设置」中直接升降。"
      />
    </div>

    <FilterBar>
      <span class="lp-filterLabel">应用名称:</span>
      <a-input
        :value="keyword"
        placeholder="请输入"
        allow-clear
        style="width: 200px"
        @update:value="onKeywordChange"
      />
      <span class="lp-filterLabel">平台:</span>
      <a-select :value="kindFilter" style="width: 120px" :options="KIND_OPTIONS" @change="onKindChange" />
      <span class="lp-filterLabel">范围:</span>
      <a-select :value="scopeFilter" style="width: 110px" :options="SCOPE_OPTIONS" @change="onScopeChange" />
      <span class="lp-filterLabel">状态:</span>
      <a-select :value="statusFilter" style="width: 120px" :options="STATUS_OPTIONS" @change="onStatusChange" />
      <div class="lp-spacer" />
      <a-button v-if="isAdmin" type="primary" @click="openCreate">
        <template #icon><PlusOutlined /></template>
        新建应用
      </a-button>
      <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="onQuery">查询</a-button>
      <a-button type="text" style="padding-inline: 8px" @click="onReset">重置</a-button>
    </FilterBar>

    <div class="lp-tableWrap" style="padding-top: 12px">
      <a-table
        class="lp-table"
        row-key="id"
        size="middle"
        :loading="loading"
        :columns="columns"
        :data-source="rows"
        :pagination="false"
        :scroll="{ x: 1450, y: 'calc(100vh - 360px)' }"
      >
        <template #emptyText><EmptyBlock text="暂无下载应用" /></template>
      </a-table>
    </div>
    <TableFooter
      :page="page"
      :page-size="pageSize"
      :total="total"
      :total-text="`共 ${total} 项数据`"
      @update:page="applyPage"
      @update:page-size="applyPageSize"
    />

    <!-- 新建 / 编辑 -->
    <a-modal
      :title="isNew ? '新建下载应用' : `编辑「${editing?.name || ''}」`"
      :open="Boolean(editing)"
      ok-text="保存"
      cancel-text="取消"
      :width="640"
      :confirm-loading="saving"
      destroy-on-close
      @cancel="cancelEdit"
      @ok="saveEditing"
    >
      <div v-if="editing" style="display: grid; grid-template-columns: 1fr 1fr; gap: 14px; padding-top: 8px">
        <div style="grid-column: span 2">
          <div class="lp-filterLabel">应用名称</div>
          <a-input
            :value="editing.name"
            placeholder="例如：沃维AIWAY安卓外网版"
            :maxlength="40"
            @update:value="(value) => patch({ name: String(value) })"
          />
        </div>
        <div>
          <div class="lp-filterLabel">平台</div>
          <a-select
            style="width: 100%"
            :value="editing.kind"
            :options="KIND_EDIT_OPTIONS"
            @change="(value) => patch({ kind: String(value) })"
          />
        </div>
        <div>
          <div class="lp-filterLabel">网络范围</div>
          <a-select
            style="width: 100%"
            :value="editing.scope"
            :options="SCOPE_EDIT_OPTIONS"
            @change="(value) => patch({ scope: String(value) })"
          />
        </div>
        <div>
          <div class="lp-filterLabel">版本号</div>
          <a-input
            :value="editing.version"
            placeholder="例如：1.2.0"
            @update:value="(value) => patch({ version: String(value) })"
          />
        </div>
        <div>
          <div class="lp-filterLabel">应用内地址（未上传安装包时跳转，修改需管理密码）</div>
          <a-input
            :value="editing.url"
            placeholder="https://..."
            @update:value="(value) => patch({ url: String(value) })"
          />
        </div>
        <div style="grid-column: span 2">
          <div class="lp-filterLabel">安装包</div>
          <a-space wrap>
            <a-upload :before-upload="beforeUpload" :show-upload-list="false" :max-count="1">
              <a-button>
                <template #icon><UploadOutlined /></template>
                选择安装包
              </a-button>
            </a-upload>
            <span style="color: rgba(26, 26, 26, 0.55)">
              {{
                pendingFile
                  ? `${pendingFile.name} · ${formatSize(pendingFile.size)}（保存后上传）`
                  : editing.fileName
                    ? `当前：${editing.fileName} · ${formatSize(editing.fileSize)}`
                    : '未上传安装包'
              }}
            </span>
            <a-button v-if="!isNew && editing.fileName" size="small" danger @click="removeFile">
              <template #icon><DeleteOutlined /></template>
              移除
            </a-button>
          </a-space>
        </div>
        <div style="grid-column: span 2">
          <div class="lp-filterLabel">描述</div>
          <a-textarea
            :rows="3"
            :value="editing.description"
            placeholder="安装说明或备注"
            @update:value="(value) => patch({ description: String(value) })"
          />
        </div>
      </div>
    </a-modal>

    <!-- 下载页设置 -->
    <a-modal
      v-model:open="settingsOpen"
      title="下载页设置"
      ok-text="保存"
      cancel-text="取消"
      :width="460"
      :confirm-loading="settingsSaving"
      destroy-on-close
      @ok="saveSettings"
    >
      <div style="padding-top: 8px">
        <div class="lp-filterLabel">应用名字</div>
        <a-input v-model:value="portalTitle" :maxlength="40" placeholder="应用下载" />
        <div class="lp-filterLabel" style="margin-top: 14px">页面显示范围</div>
        <a-select v-model:value="portalScope" style="width: 100%" :options="PORTAL_SCOPE_OPTIONS" />
        <div style="margin-top: 14px; color: rgba(26, 26, 26, 0.45); font-size: 12px">
          修改后刷新下载页
          <a :href="appDownloadApi.portalUrl" target="_blank" rel="noreferrer">/download</a>
          即可看到效果。
        </div>
      </div>
    </a-modal>

    <!-- 管理员设置 -->
    <a-modal v-model:open="adminsOpen" title="平台管理员设置" :footer="null" :width="520" destroy-on-close>
      <div style="display: flex; gap: 8px; margin-bottom: 12px">
        <a-select
          show-search
          style="flex: 1"
          :value="adminDraft || undefined"
          placeholder="从用户管理中选择要提升的账号"
          option-filter-prop="label"
          :options="userOptions"
          @change="(value) => (adminDraft = String(value))"
        />
        <a-button type="primary" :loading="adminBusy" @click="addAdmin">设为管理员</a-button>
      </div>
      <a-table
        row-key="username"
        size="small"
        :pagination="false"
        :data-source="admins"
        :scroll="{ x: 'max-content' }"
        :columns="adminColumns"
      >
        <template #emptyText><a-empty description="暂无管理员" /></template>
      </a-table>
    </a-modal>

    <!-- 修改应用内地址：需要管理密码 -->
    <a-modal
      v-model:open="passwordOpen"
      title="修改应用内地址"
      ok-text="确认修改"
      cancel-text="取消"
      :width="420"
      :confirm-loading="saving"
      destroy-on-close
      @cancel="onPasswordCancel"
      @ok="submitPassword"
    >
      <div style="padding-top: 8px">
        <div style="color: rgba(26, 26, 26, 0.65); margin-bottom: 10px">
          应用内地址仅管理员可修改，请输入管理密码后保存。
        </div>
        <a-input-password
          v-model:value="addressPassword"
          placeholder="请输入管理密码"
          @press-enter="submitPassword"
        />
      </div>
    </a-modal>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, h, onMounted, ref, watch } from 'vue';
import { Modal, Tag, Tooltip, message } from 'ant-design-vue';
import {
  CloudDownloadOutlined,
  CopyOutlined,
  DeleteOutlined,
  DownloadOutlined,
  GlobalOutlined,
  MobileOutlined,
  PlusOutlined,
  ReloadOutlined,
  SafetyCertificateOutlined,
  SettingOutlined,
  UploadOutlined,
} from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import {
  appDownloadApi,
  platformAdminApi,
  userApi,
  type AppDownloadItem,
  type PlatformAdminItem,
  type UserItem,
} from '../../api';

const USER_KEY = 'anyvcentrallink-userName';

const STATUS_META: Record<string, { text: string; color: string }> = {
  draft: { text: '草稿', color: 'default' },
  published: { text: '已发布', color: 'success' },
  offline: { text: '已下线', color: 'warning' },
};

const KIND_META: Record<string, { text: string; icon: any }> = {
  pc: { text: '电脑端', icon: GlobalOutlined },
  phone: { text: '安卓端', icon: MobileOutlined },
};

const SCOPE_META: Record<string, { text: string; color: string }> = {
  lan: { text: '内网', color: 'green' },
  wan: { text: '外网', color: 'blue' },
};

const KIND_OPTIONS = [
  { label: '全部', value: 'all' },
  { label: '电脑端', value: 'pc' },
  { label: '安卓端', value: 'phone' },
];

const SCOPE_OPTIONS = [
  { label: '全部', value: 'all' },
  { label: '内网', value: 'lan' },
  { label: '外网', value: 'wan' },
];

const STATUS_OPTIONS = [
  { label: '全部', value: 'all' },
  { label: '已发布', value: 'published' },
  { label: '草稿', value: 'draft' },
  { label: '已下线', value: 'offline' },
];

const KIND_EDIT_OPTIONS = [
  { label: '电脑端', value: 'pc' },
  { label: '安卓端', value: 'phone' },
];

const SCOPE_EDIT_OPTIONS = [
  { label: '内网', value: 'lan' },
  { label: '外网', value: 'wan' },
];

const PORTAL_SCOPE_OPTIONS = [
  { label: '仅内网', value: 'lan' },
  { label: '全部（内网 + 外网）', value: 'all' },
];

const emptyItem = (): AppDownloadItem => ({
  id: '',
  name: '',
  kind: 'pc',
  scope: 'lan',
  version: '',
  description: '',
  url: '',
  status: 'draft',
  owner: '',
  createdAt: '',
  updatedAt: '',
});

function resolveUserName(): string {
  const fromUrl = new URLSearchParams(window.location.search).get('UserName');
  if (fromUrl) {
    localStorage.setItem(USER_KEY, fromUrl);
    return fromUrl;
  }
  return localStorage.getItem(USER_KEY) || '';
}

function formatSize(size?: number): string {
  if (!size || size <= 0) return '-';
  if (size < 1024 * 1024) return `${(size / 1024).toFixed(1)} KB`;
  return `${(size / 1024 / 1024).toFixed(2)} MB`;
}

const userName = resolveUserName();
const isAdmin = ref(false);

const rows = ref<AppDownloadItem[]>([]);
const total = ref(0);
const loading = ref(false);
const keyword = ref('');
const kindFilter = ref('all');
const scopeFilter = ref('all');
const statusFilter = ref('all');
const page = ref(1);
const pageSize = ref(20);
const reloadKey = ref(0);

const editing = ref<AppDownloadItem | null>(null);
const isNew = ref(false);
const saving = ref(false);
const pendingFile = ref<File | null>(null);
const originalUrl = ref('');
const pendingPayload = ref<Partial<AppDownloadItem> | null>(null);
const addressPassword = ref('');
const passwordOpen = ref(false);

const settingsOpen = ref(false);
const portalTitle = ref('');
const portalScope = ref('lan');
const settingsSaving = ref(false);

const adminsOpen = ref(false);
const admins = ref<PlatformAdminItem[]>([]);
const users = ref<UserItem[]>([]);
const adminDraft = ref('');
const adminBusy = ref(false);

const refresh = () => (reloadKey.value += 1);

// 平台权限：UserName 为管理员时才展示设置与编辑入口
const checkAdmin = () => {
  if (!userName) {
    isAdmin.value = false;
    return;
  }
  platformAdminApi
    .check(userName)
    .then((result) => (isAdmin.value = Boolean(result.admin)))
    .catch(() => (isAdmin.value = false));
};

const load = async () => {
  loading.value = true;
  try {
    const result = await appDownloadApi.list({
      page: page.value,
      pageSize: pageSize.value,
      keyword: keyword.value || undefined,
      kind: kindFilter.value === 'all' ? undefined : kindFilter.value,
      scope: scopeFilter.value === 'all' ? undefined : scopeFilter.value,
      status: statusFilter.value === 'all' ? undefined : statusFilter.value,
    });
    rows.value = result.list;
    total.value = result.total;
  } catch (error) {
    message.error(`下载应用加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

onMounted(() => {
  checkAdmin();
  load();
});
watch(reloadKey, load);

const onKeywordChange = (value: any) => {
  keyword.value = String(value);
  page.value = 1;
  load();
};

const onKindChange = (value: any) => {
  kindFilter.value = String(value);
  page.value = 1;
  load();
};

const onScopeChange = (value: any) => {
  scopeFilter.value = String(value);
  page.value = 1;
  load();
};

const onStatusChange = (value: any) => {
  statusFilter.value = String(value);
  page.value = 1;
  load();
};

const onQuery = () => {
  page.value = 1;
  load();
};

const onReset = () => {
  keyword.value = '';
  kindFilter.value = 'all';
  scopeFilter.value = 'all';
  statusFilter.value = 'all';
  page.value = 1;
  load();
};

const openCreate = () => {
  if (!isAdmin.value) return;
  editing.value = emptyItem();
  isNew.value = true;
  pendingFile.value = null;
  originalUrl.value = '';
};

const openEdit = (record: AppDownloadItem) => {
  if (!isAdmin.value) return;
  editing.value = { ...record };
  isNew.value = false;
  pendingFile.value = null;
  originalUrl.value = record.url || '';
};

const patch = (value: Partial<AppDownloadItem>) => {
  if (editing.value) editing.value = { ...editing.value, ...value };
};

const cancelEdit = () => {
  editing.value = null;
  pendingFile.value = null;
};

const beforeUpload = (file: any) => {
  pendingFile.value = file as File;
  return false;
};

const applySave = async (payload: Partial<AppDownloadItem>, password?: string) => {
  if (!editing.value || !isAdmin.value) return;
  saving.value = true;
  try {
    let saved: AppDownloadItem;
    if (isNew.value) {
      saved = await appDownloadApi.create(payload, userName);
    } else {
      saved = await appDownloadApi.update(editing.value.id, payload, userName, password);
    }
    if (pendingFile.value) {
      saved = await appDownloadApi.upload(saved.id, pendingFile.value, userName);
    }
    message.success(isNew.value ? '下载应用已创建' : '已保存');
    editing.value = null;
    pendingFile.value = null;
    passwordOpen.value = false;
    addressPassword.value = '';
    refresh();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  } finally {
    saving.value = false;
  }
};

const saveEditing = async () => {
  if (!editing.value || !isAdmin.value) return;
  if (!editing.value.name.trim()) {
    message.warning('请输入应用名称');
    return;
  }
  const payload: Partial<AppDownloadItem> = {
    name: editing.value.name.trim(),
    kind: editing.value.kind,
    scope: editing.value.scope,
    version: editing.value.version || '',
    description: editing.value.description || '',
    url: editing.value.url || '',
  };
  // 应用内地址变更需要管理员输入管理密码
  if (!isNew.value && (payload.url || '') !== originalUrl.value) {
    pendingPayload.value = payload;
    addressPassword.value = '';
    passwordOpen.value = true;
    return;
  }
  await applySave(payload);
};

const submitPassword = () => {
  if (!pendingPayload.value) return;
  if (!addressPassword.value.trim()) {
    message.warning('请输入管理密码');
    return;
  }
  applySave(pendingPayload.value, addressPassword.value.trim());
};

const onPasswordCancel = () => {
  passwordOpen.value = false;
  addressPassword.value = '';
};

const publish = async (record: AppDownloadItem) => {
  try {
    await appDownloadApi.publish(record.id, userName);
    message.success('已发布到下载页');
    refresh();
  } catch (error) {
    message.error(`发布失败：${(error as Error).message}`);
  }
};

const unpublish = async (record: AppDownloadItem) => {
  try {
    await appDownloadApi.unpublish(record.id, userName);
    message.success('已下线');
    refresh();
  } catch (error) {
    message.error(`下线失败：${(error as Error).message}`);
  }
};

const remove = (record: AppDownloadItem) => {
  Modal.confirm({
    title: '删除下载应用',
    content: `确定删除「${record.name}」及其安装包吗？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await appDownloadApi.remove(record.id, userName);
        message.success('已删除');
        refresh();
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
      }
    },
  });
};

const removeFile = async () => {
  if (!editing.value) return;
  try {
    const saved = await appDownloadApi.removeFile(editing.value.id, userName);
    editing.value = saved;
    pendingFile.value = null;
    message.success('安装包已移除');
    refresh();
  } catch (error) {
    message.error(`移除失败：${(error as Error).message}`);
  }
};

const copyLink = async (text?: string) => {
  if (!text) return;
  const absolute = `${window.location.origin}${text}`;
  try {
    await navigator.clipboard.writeText(absolute);
    message.success('下载地址已复制');
  } catch {
    message.info(absolute);
  }
};

const openSettings = () => {
  if (!isAdmin.value) {
    message.warning('仅平台管理员可修改下载页设置');
    return;
  }
  appDownloadApi
    .portal()
    .then((config) => {
      portalTitle.value = config.title || '应用下载';
      portalScope.value = config.showScope === 'all' ? 'all' : 'lan';
      settingsOpen.value = true;
    })
    .catch((error) => message.error(`读取设置失败：${(error as Error).message}`));
};

const saveSettings = async () => {
  settingsSaving.value = true;
  try {
    await appDownloadApi.savePortal({ title: portalTitle.value, showScope: portalScope.value }, userName);
    message.success('下载页设置已保存');
    settingsOpen.value = false;
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  } finally {
    settingsSaving.value = false;
  }
};

const openAdmins = async () => {
  if (!isAdmin.value) return;
  adminsOpen.value = true;
  adminDraft.value = '';
  try {
    const [adminList, userPage] = await Promise.all([
      platformAdminApi.list(userName),
      userApi.list({ page: 1, pageSize: 500 }),
    ]);
    admins.value = adminList;
    users.value = userPage.list;
  } catch (error) {
    message.error(`管理员列表加载失败：${(error as Error).message}`);
  }
};

const addAdmin = async () => {
  const target = adminDraft.value.trim();
  if (!target) {
    message.warning('请输入用户账号');
    return;
  }
  adminBusy.value = true;
  try {
    admins.value = await platformAdminApi.add(target, userName);
    adminDraft.value = '';
    message.success(`已将「${target}」设为管理员`);
  } catch (error) {
    message.error(`设置失败：${(error as Error).message}`);
  } finally {
    adminBusy.value = false;
  }
};

const removeAdmin = async (target: string) => {
  adminBusy.value = true;
  try {
    admins.value = await platformAdminApi.remove(target, userName);
    message.success(`已取消「${target}」的管理员权限`);
  } catch (error) {
    message.error(`取消失败：${(error as Error).message}`);
  } finally {
    adminBusy.value = false;
  }
};

const userOptions = computed(() =>
  users.value.map((user) => ({
    label: user.realname ? `${user.username} · ${user.realname}` : user.username,
    value: user.username,
  })),
);

const adminColumns = computed(() => [
  { title: '账号', dataIndex: 'username', width: 180 },
  {
    title: '来源',
    dataIndex: 'createdBy',
    customRender: ({ text, record }: any) =>
      record.builtin ? h(Tag, { color: 'blue' }, () => '系统内置') : text || '-',
  },
  { title: '添加时间', dataIndex: 'createdAt', width: 160 },
  {
    title: '操作',
    key: 'action',
    width: 90,
    customRender: ({ record }: any) =>
      record.builtin
        ? h('span', { style: 'color: rgba(26,26,26,.3)' }, '不可移除')
        : h('span', { class: 'lp-link-danger', onClick: () => removeAdmin(record.username) }, '移除'),
  },
]);

const columns = computed(() => [
  {
    title: '应用名称',
    dataIndex: 'name',
    width: 240,
    customRender: ({ text, record }: any) =>
      h('span', { class: 'lp-tableName', onClick: () => openEdit(record) }, text),
  },
  {
    title: '平台',
    dataIndex: 'kind',
    width: 110,
    customRender: ({ text }: any) =>
      h('span', { style: 'display: inline-flex; align-items: center; gap: 6px' }, [
        KIND_META[text]?.icon ? h(KIND_META[text].icon) : null,
        KIND_META[text]?.text || text,
      ]),
  },
  {
    title: '范围',
    dataIndex: 'scope',
    width: 90,
    customRender: ({ text }: any) =>
      h(Tag, { color: SCOPE_META[text]?.color }, () => SCOPE_META[text]?.text || text),
  },
  {
    title: '版本号',
    dataIndex: 'version',
    width: 120,
    customRender: ({ text }: any) =>
      text || h('span', { style: 'color: rgba(26,26,26,.3)' }, '-'),
  },
  {
    title: '安装包',
    dataIndex: 'fileName',
    width: 240,
    customRender: ({ text, record }: any) =>
      text
        ? h(Tooltip, { title: `${text} · ${formatSize(record.fileSize)}` }, {
            default: () =>
              h('span', { style: 'display: inline-flex; align-items: center; gap: 6px; max-width: 220px' }, [
                h(CloudDownloadOutlined, { style: 'color: #0070f3' }),
                h('span', { style: 'overflow: hidden; text-overflow: ellipsis; white-space: nowrap' }, text),
                h('span', { style: 'color: rgba(26,26,26,.4); flex: none' }, formatSize(record.fileSize)),
              ]),
          })
        : h('span', { style: 'color: rgba(26,26,26,.3)' }, '未上传'),
  },
  {
    title: '状态',
    dataIndex: 'status',
    width: 100,
    customRender: ({ text }: any) =>
      h(Tag, { color: STATUS_META[text]?.color }, () => STATUS_META[text]?.text || text),
  },
  {
    title: '应用内地址',
    dataIndex: 'downloadUrl',
    width: 220,
    customRender: ({ text, record }: any) =>
      record.status === 'published' && text
        ? h('span', { style: 'display: inline-flex; align-items: center; gap: 6px' }, [
            h('span', { style: 'color: rgba(0,112,243,.9)' }, text),
            h(CopyOutlined, { style: 'color: #0070f3; cursor: pointer', onClick: () => copyLink(text) }),
          ])
        : h('span', { style: 'color: rgba(26,26,26,.3)' }, '-'),
  },
  { title: '更新时间', dataIndex: 'updatedAt', width: 170 },
  {
    title: '操作',
    key: 'action',
    width: 190,
    fixed: 'right',
    customRender: ({ record }: any) => {
      if (!isAdmin.value) return h('span', { style: 'color: rgba(26,26,26,.3)' }, '仅管理员可操作');
      return h('span', [
        h('span', { class: 'lp-link', onClick: () => openEdit(record) }, '编辑'),
        h('span', { class: 'lp-opDivider' }),
        record.status === 'published'
          ? h('span', { class: 'lp-link', onClick: () => unpublish(record) }, '下线')
          : h('span', { class: 'lp-link', onClick: () => publish(record) }, '发布'),
        h('span', { class: 'lp-opDivider' }),
        h('span', { class: 'lp-link-danger', onClick: () => remove(record) }, '删除'),
      ]);
    },
  },
]);

/** 页码变化后重新加载（与 React useEffect 依赖 page/pageSize/reloadKey 一致） */
const applyPage = (value: number) => {
  page.value = value;
  load();
};
const applyPageSize = (value: number) => {
  pageSize.value = value;
  page.value = 1;
  load();
};
</script>
