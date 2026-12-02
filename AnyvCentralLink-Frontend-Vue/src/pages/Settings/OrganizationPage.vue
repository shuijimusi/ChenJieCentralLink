<template>
  <PageShell title="企业设置">
    <div class="lp-tabs">
      <button
        v-for="item in tabs"
        :key="item.key"
        type="button"
        :class="item.key === tab ? 'lp-tab active' : 'lp-tab'"
        @click="tab = item.key"
      >
        {{ item.label }}
      </button>
    </div>

    <div v-if="tab === 'org'" class="lp-bodyScroll" style="max-width: 960px">
      <div class="lp-infoBlock">
        <div class="lp-infoTitle">企业信息</div>
        <div v-for="row in orgRows" :key="row.label" class="lp-infoRow">
          <span class="lp-infoLabel">{{ row.label }}</span>
          <span class="lp-infoValue">
            <template v-if="row.admin">
              <span style="display: inline-flex; gap: 8px; align-items: center">
                {{ adminText }}
                <EditOutlined class="lp-editIcon" @click="openAdminManage" />
              </span>
            </template>
            <template v-else-if="editingField === row.field">
              <span style="display: inline-flex; align-items: center; gap: 8px">
                <a-input
                  size="small"
                  :value="editingValue"
                  autofocus
                  style="width: 320px"
                  @update:value="(v: string) => (editingValue = v)"
                  @press-enter="saveField(row.field, editingValue)"
                />
                <a-button size="small" type="text" @click="saveField(row.field, editingValue)">
                  <template #icon><CheckOutlined style="color: #0070f3; font-size: 15px" /></template>
                </a-button>
              </span>
            </template>
            <template v-else>
              {{ org[row.field] || '未设置' }}
              <EditOutlined
                class="lp-editIcon"
                @click="editField(row.field)"
              />
            </template>
          </span>
        </div>
      </div>

      <div class="lp-infoBlock">
        <div class="lp-infoTitle">创建信息</div>
        <div class="lp-infoRow">
          <span class="lp-infoLabel">创建时间</span>
          <span class="lp-infoValue">{{ org.createdAt || '未记录' }}</span>
        </div>
        <div class="lp-infoRow">
          <span class="lp-infoLabel">最后编辑时间</span>
          <span class="lp-infoValue">{{ org.updatedAt || '未记录' }}</span>
        </div>
      </div>

      <div class="lp-infoBlock">
        <div class="lp-infoTitle">版本信息</div>
        <div class="lp-infoRow">
          <span class="lp-infoLabel">产品名称</span>
          <span class="lp-infoValue">AnyvCentralLink 数据中台</span>
        </div>
        <div class="lp-infoRow">
          <span class="lp-infoLabel">版本号</span>
          <span class="lp-infoValue">1.0.0</span>
        </div>
      </div>
    </div>

    <div v-else class="lp-bodyScroll" style="max-width: 620px">
      <div class="lp-infoBlock">
        <div class="lp-infoTitle">偏好设置</div>
        <div style="display: flex; flex-direction: column; gap: 14px">
          <div style="display: flex; align-items: center; gap: 12px">
            <span style="width: 110px; color: rgba(26, 26, 26, 0.6)">系统语言</span>
            <a-select
              :value="org.language || 'zh'"
              style="width: 240px"
              :options="languageOptions"
              @change="(v: string) => saveField('language', v)"
            />
          </div>
          <div style="display: flex; align-items: center; gap: 12px">
            <span style="width: 110px; color: rgba(26, 26, 26, 0.6)">时区</span>
            <a-select
              :value="org.timezone || 'asia'"
              style="width: 240px"
              :options="timezoneOptions"
              @change="(v: string) => saveField('timezone', v)"
            />
          </div>
          <div style="display: flex; align-items: center; gap: 12px">
            <span style="width: 110px; color: rgba(26, 26, 26, 0.6)">日期格式</span>
            <a-select
              :value="org.dateFormat || 'ymd'"
              style="width: 240px"
              :options="dateFormatOptions"
              @change="(v: string) => saveField('dateFormat', v)"
            />
          </div>
        </div>
      </div>
    </div>

    <a-modal
      v-model:open="adminOpen"
      title="组织管理员设置"
      :footer="null"
      :width="520"
      destroy-on-close
    >
      <div style="display: flex; gap: 8px; margin: 8px 0 14px">
        <a-select
          show-search
          style="flex: 1"
          :value="adminDraft || undefined"
          placeholder="从用户管理中选择要设为管理员的账号"
          option-filter-prop="label"
          :options="userOptions"
          @change="(v: string) => (adminDraft = v)"
        />
        <a-button type="primary" :loading="adminBusy" @click="addAdmin">
          <template #icon><PlusOutlined /></template>
          设为管理员
        </a-button>
      </div>
      <div style="border: 1px solid #f0f0f0; border-radius: 6px">
        <div
          v-for="(admin, index) in admins"
          :key="admin.username"
          :style="{
            display: 'flex',
            alignItems: 'center',
            justifyContent: 'space-between',
            padding: '9px 12px',
            borderTop: index === 0 ? 'none' : '1px solid #f5f5f5',
          }"
        >
          <span style="display: inline-flex; align-items: center; gap: 8px">
            <span>{{ admin.username }}</span>
            <a-tag v-if="admin.builtin" color="blue">系统内置</a-tag>
            <a-tag v-else>用户管理</a-tag>
          </span>
          <span v-if="admin.builtin" style="color: rgba(26, 26, 26, 0.3); font-size: 12px">不可移除</span>
          <span v-else class="lp-link-danger" @click="removeAdmin(admin.username)">移除</span>
        </div>
        <div v-if="!admins.length" style="padding: 14px 12px; color: rgba(26, 26, 26, 0.45); font-size: 12px">
          仅平台管理员可查看与设置
        </div>
      </div>
      <div style="margin-top: 10px; color: rgba(26, 26, 26, 0.45); font-size: 12px">
        内置 admin 不可移除；其他账号设置为管理员后立即生效。
      </div>
    </a-modal>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { message } from 'ant-design-vue';
import { CheckOutlined, EditOutlined, PlusOutlined } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import { organizationApi, platformAdminApi, userApi, type PlatformAdminItem, type UserItem } from '../../api';

type OrgInfo = Record<string, string>;

const tabs = [
  { key: 'org', label: '我的企业' },
  { key: 'pref', label: '偏好设置' },
];

const languageOptions = [
  { label: '简体中文', value: 'zh' },
  { label: 'English', value: 'en' },
];
const timezoneOptions = [{ label: '(UTC+08:00) 北京', value: 'asia' }];
const dateFormatOptions = [
  { label: 'YYYY-MM-DD', value: 'ymd' },
  { label: 'YYYY/MM/DD', value: 'slash' },
];

const orgRows = [
  { label: '组织名称', field: 'name', admin: false },
  { label: '组织编码', field: 'code', admin: false },
  { label: '组织管理员', field: '', admin: true },
  { label: '联系电话', field: 'phone', admin: false },
  { label: '联系地址', field: 'address', admin: false },
];

const tab = ref('org');
const org = ref<OrgInfo>({});
const editingField = ref<string | null>(null);
const editingValue = ref('');
const userName = localStorage.getItem('anyvcentrallink-userName') || '';

const admins = ref<PlatformAdminItem[]>([]);
const users = ref<UserItem[]>([]);
const adminOpen = ref(false);
const adminDraft = ref('');
const adminBusy = ref(false);

const adminText = computed(() =>
  admins.value.length ? admins.value.map((admin) => admin.username).join('、') : userName || '未设置',
);
const userOptions = computed(() =>
  users.value.map((user) => ({
    label: user.realname ? `${user.username} · ${user.realname}` : user.username,
    value: user.username,
  })),
);

const loadAdmins = () => {
  if (!userName) return;
  platformAdminApi
    .list(userName)
    .then((list) => (admins.value = list))
    .catch(() => (admins.value = []));
};

onMounted(() => {
  organizationApi
    .get()
    .then((data) => (org.value = data))
    .catch((error) => message.error((error as Error).message));
  loadAdmins();
});

const openAdminManage = async () => {
  adminOpen.value = true;
  adminDraft.value = '';
  try {
    const result = await userApi.list({ page: 1, pageSize: 500 });
    users.value = result.list;
    loadAdmins();
  } catch (error) {
    message.error(`用户列表加载失败：${(error as Error).message}`);
  }
};

const addAdmin = async () => {
  const target = adminDraft.value.trim();
  if (!target) {
    message.warning('请选择要设为管理员的账号');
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

const editField = (field: string) => {
  editingField.value = field;
  editingValue.value = org.value[field] || '';
};

const saveField = async (field: string, value: string) => {
  if (!value.trim()) {
    message.warning('请输入内容');
    return;
  }
  try {
    const saved = await organizationApi.save({ [field]: value.trim() });
    org.value = saved;
    editingField.value = null;
    message.success('已保存');
  } catch (error) {
    message.error((error as Error).message);
  }
};
</script>
