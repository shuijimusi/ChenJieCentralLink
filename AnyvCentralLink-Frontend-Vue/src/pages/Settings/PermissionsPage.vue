<template>
  <PageShell title="权限管理">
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
      <div class="lp-tabs-extra">
        <span>
          当前配置视角：按用户组视角&nbsp;&nbsp;
          <span class="lp-link" @click="targetTab = targetTab === 'dept' ? 'role' : 'dept'">切换</span>
        </span>
      </div>
    </div>

    <div v-if="tab === 'quick'" class="lp-permLayout">
      <div class="lp-permLeft">
        <div class="lp-miniSeg">
          <button type="button" :class="targetTab === 'dept' ? 'active' : ''" @click="targetTab = 'dept'">
            <ApartmentOutlined /> 部门
          </button>
          <button type="button" :class="targetTab === 'role' ? 'active' : ''" @click="targetTab = 'role'">
            <TeamOutlined /> 角色
          </button>
        </div>
        <a-input
          :value="deptKeyword"
          placeholder="搜索"
          allow-clear
          :style="{ marginBottom: '10px', background: '#fafafa', borderColor: 'transparent' }"
          @update:value="(v: string) => (deptKeyword = v)"
        >
          <template #prefix><span style="color: rgba(26, 26, 26, 0.35)">⌕</span></template>
        </a-input>
        <div class="lp-tree">
          <template v-if="targetTab === 'dept'">
            <div
              v-for="dept in filteredDepartments"
              :key="dept.id"
              :class="selectedDeptId === dept.id ? 'lp-treeItem lp-treeItemActive' : 'lp-treeItem'"
              @click="selectedDeptId = dept.id"
            >
              <span class="lp-treeItemIcon">
                <ApartmentOutlined
                  :style="{ color: selectedDeptId === dept.id ? 'var(--lp-primary)' : '#3b82f6' }"
                />
              </span>
              {{ dept.name }}
            </div>
          </template>
          <template v-else>
            <div
              v-for="r in roles"
              :key="r.id"
              :class="selectedRoleId === r.id ? 'lp-treeItem lp-treeItemActive' : 'lp-treeItem'"
              @click="selectedRoleId = r.id"
            >
              <span class="lp-treeItemIcon">
                <SafetyOutlined :style="{ color: selectedRoleId === r.id ? 'var(--lp-primary)' : '#3b82f6' }" />
              </span>
              {{ r.name }}
            </div>
          </template>
        </div>
      </div>

      <div class="lp-permRight">
        <div class="lp-permCard">
          <div class="lp-permTabs">
            <span class="lp-permTab active">{{ targetTab === 'role' ? '角色权限' : '部门权限' }}</span>
            <span style="margin-left: auto; font-size: 12px; color: rgba(26, 26, 26, 0.45)">
              {{
                targetTab === 'role'
                  ? `${selectedRole?.name ?? ''} · 勾选后自动保存`
                  : `${selectedDept?.name ?? ''} · 部门权限请通过角色授权`
              }}
            </span>
          </div>
          <div class="lp-permTable" style="padding: 12px 16px">
            <a-tree
              v-if="treeData.length"
              :key="permissionTree.length"
              :checkable="targetTab === 'role'"
              :selectable="false"
              default-expand-all
              :checked-keys="checkedKeys"
              :tree-data="treeData"
              @check="handleCheck"
            />
            <span v-else style="color: rgba(26, 26, 26, 0.45); font-size: 12px">暂无权限数据</span>
          </div>
        </div>
      </div>
    </div>

    <div v-else-if="tab === 'final'" class="lp-tableWrap" style="padding-top: 12px">
      <a-table
        class="lp-table"
        row-key="id"
        size="middle"
        :pagination="false"
        :data-source="users"
        :columns="finalColumns"
      >
        <template #bodyCell="{ column, record, text }">
          <template v-if="column.key === 'roles'">{{ record.roles?.length ? record.roles.join('、') : '-' }}</template>
          <template v-else-if="column.key === 'permCount'">{{ finalPermissionCount(record) }}</template>
        </template>
      </a-table>
      <div style="height: 8px" />
      <TableFooter
        v-model:page="page"
        :total="userTotal"
        :total-text="`共 ${userTotal} 项数据`"
        :page-size="20"
      />
    </div>

    <div v-else class="lp-tableWrap" style="padding-top: 12px">
      <div style="display: flex; align-items: center; gap: 8px; margin-bottom: 10px">
        <span class="lp-filterLabel">字段 / 角色:</span>
        <a-input
          :value="erpKeyword"
          placeholder="请输入字段标识、业务对象或角色名"
          allow-clear
          style="width: 280px"
          @update:value="(v: string) => (erpKeyword = v)"
          @press-enter="onErpSearch"
        />
        <span style="font-size: 12px; color: rgba(26, 26, 26, 0.45)">
          只读 ERP：{{ erpConnection || '未配置金蝶连接' }} · T_SEC_FIELDPERMISSION / T_SEC_FIELDPERMISSIONENTRY
          <template v-if="erpSource === 'mirror'">
            · 已同步镜像{{ erpSyncedAt ? `（${erpSyncedAt}）` : '' }}
          </template>
          <template v-else-if="erpSource === 'live'">· 实时直连</template>
        </span>
        <div style="margin-left: auto">
          <a-button :loading="erpSyncing" @click="syncErpPermissions">增量同步 ERP 权限</a-button>
        </div>
      </div>
      <a-table
        class="lp-table"
        :row-key="(row: any) => `${row.number}-${row.fieldKey}`"
        size="middle"
        :loading="erpLoading"
        :pagination="false"
        :data-source="erpRows"
        :columns="erpColumns"
      >
        <template #bodyCell="{ column, text }">
          <template v-if="column.key === 'view'">{{ text === '1' ? '是' : '否' }}</template>
          <template v-else-if="column.key === 'edit'">{{ text === '1' ? '是' : '否' }}</template>
        </template>
      </a-table>
      <div style="height: 8px" />
      <TableFooter
        v-model:page="erpPage"
        :total="erpTotal"
        :total-text="`共 ${erpTotal} 项数据`"
        :page-size="20"
      />
    </div>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, onMounted, ref, watch } from 'vue';
import { message } from 'ant-design-vue';
import { ApartmentOutlined, SafetyOutlined, TeamOutlined } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import {
  departmentApi,
  erpPermissionApi,
  permissionApi,
  roleApi,
  userApi,
  type DepartmentItem,
  type ErpFieldPermission,
  type PermissionNode,
  type RoleItem,
  type UserItem,
} from '../../api';

const tabs = [
  { key: 'quick', label: '权限快捷配置' },
  { key: 'final', label: '用户最终权限' },
  { key: 'erp', label: 'ERP 字段权限' },
];

const roles = ref<RoleItem[]>([]);
const departments = ref<DepartmentItem[]>([]);
const permissionTree = ref<PermissionNode[]>([]);
const users = ref<UserItem[]>([]);
const userTotal = ref(0);
const tab = ref('quick');
const targetTab = ref('dept');
const selectedDeptId = ref('');
const selectedRoleId = ref('');
const deptKeyword = ref('');
const checkedKeys = ref<string[]>([]);
const page = ref(1);

const erpRows = ref<ErpFieldPermission[]>([]);
const erpTotal = ref(0);
const erpConnection = ref('');
const erpKeyword = ref('');
const erpPage = ref(1);
const erpLoading = ref(false);
const erpSyncing = ref(false);
const erpSource = ref('');
const erpSyncedAt = ref('');

onMounted(() => {
  Promise.all([roleApi.list(), departmentApi.list(), permissionApi.tree()])
    .then(([roleList, deptList, tree]) => {
      roles.value = roleList;
      departments.value = deptList;
      permissionTree.value = tree;
      selectedDeptId.value = selectedDeptId.value || deptList[0]?.id || '';
      selectedRoleId.value = selectedRoleId.value || roleList[0]?.id || '';
    })
    .catch((error) => {
      message.error(`权限数据加载失败：${(error as Error).message}`);
    });
});

watch([targetTab, selectedRoleId], () => {
  if (targetTab.value !== 'role' || !selectedRoleId.value) {
    checkedKeys.value = [];
    return;
  }
  roleApi
    .permissions(selectedRoleId.value)
    .then((keys) => (checkedKeys.value = keys))
    .catch((error) => {
      message.error(`角色权限加载失败：${(error as Error).message}`);
    });
});

const loadUsers = async () => {
  try {
    const result = await userApi.list({ page: page.value, pageSize: 20 });
    users.value = result.list;
    userTotal.value = result.total;
  } catch (error) {
    message.error(`用户加载失败：${(error as Error).message}`);
  }
};

const loadErpPermissions = async () => {
  erpLoading.value = true;
  try {
    const result = await erpPermissionApi.list({
      page: erpPage.value,
      pageSize: 20,
      keyword: erpKeyword.value || undefined,
    });
    erpRows.value = result.list;
    erpTotal.value = result.total;
    erpConnection.value = result.connectionName || '';
    erpSource.value = result.source || '';
    erpSyncedAt.value = result.syncedAt || '';
    if (result.error) {
      message.error(result.error);
    }
  } catch (error) {
    message.error(`ERP 权限加载失败：${(error as Error).message}`);
  } finally {
    erpLoading.value = false;
  }
};

watch([tab, erpPage, erpKeyword], () => {
  if (tab.value === 'erp') void loadErpPermissions();
});
watch([tab, page], () => {
  if (tab.value === 'final') void loadUsers();
});

const onErpSearch = () => {
  if (erpPage.value === 1) {
    void loadErpPermissions();
  } else {
    erpPage.value = 1;
  }
};

const syncErpPermissions = async () => {
  erpSyncing.value = true;
  try {
    const result = await erpPermissionApi.sync();
    message.success(
      `ERP 权限已增量同步：共 ${result.total} 条（新增 ${result.added}，更新 ${result.updated}，删除 ${result.removed}）`,
    );
    erpPage.value = 1;
    await loadErpPermissions();
  } catch (error) {
    message.error(`ERP 权限同步失败：${(error as Error).message}`);
  } finally {
    erpSyncing.value = false;
  }
};

const treeData = computed(() =>
  permissionTree.value.map((module) => ({
    key: module.key,
    title: module.name,
    children: (module.children ?? []).map((item) => ({ key: item.key, title: item.name })),
  })),
);

const roleByName = computed(() => new Map(roles.value.map((role) => [role.name, role])));
const selectedDept = computed(() => departments.value.find((dept) => dept.id === selectedDeptId.value));
const selectedRole = computed(() => roles.value.find((role) => role.id === selectedRoleId.value));
const filteredDepartments = computed(() =>
  departments.value.filter((dept) => !deptKeyword.value || dept.name.includes(deptKeyword.value)),
);

const finalPermissionCount = (record: UserItem) =>
  (record.roles ?? []).reduce((sum, name) => sum + (roleByName.value.get(name)?.permissionCount ?? 0), 0);

const handleCheck = (keys: any) => {
  const list = (Array.isArray(keys) ? keys : keys.checked).map(String);
  checkedKeys.value = list;
  if (targetTab.value !== 'role' || !selectedRoleId.value) {
    return;
  }
  roleApi
    .savePermissions(selectedRoleId.value, list)
    .then(async () => {
      message.success('权限已更新');
      try {
        const [roleList, nextKeys] = await Promise.all([
          roleApi.list(),
          roleApi.permissions(selectedRoleId.value),
        ]);
        roles.value = roleList;
        checkedKeys.value = nextKeys;
      } catch {
        roles.value = roles.value.map((role) =>
          role.id === selectedRoleId.value ? { ...role, permissionCount: list.length } : role,
        );
      }
    })
    .catch((error) => {
      message.error(`权限保存失败：${(error as Error).message}`);
    });
};

const finalColumns = [
  { title: '用户名', dataIndex: 'username', width: 180 },
  { title: '姓名', dataIndex: 'realname', width: 160 },
  { title: '部门', dataIndex: 'department', width: 160 },
  { title: '角色', dataIndex: 'roles', key: 'roles', width: 200 },
  { title: '最终权限数', key: 'permCount' },
];

const erpColumns = [
  { title: '方案号', dataIndex: 'number', width: 140 },
  { title: '方案名称', dataIndex: 'planName', width: 180 },
  { title: '角色', dataIndex: 'roleName', width: 160 },
  { title: '业务对象', dataIndex: 'objectType', width: 180 },
  { title: '字段', dataIndex: 'fieldKey', width: 200 },
  { title: '可见', dataIndex: 'view', key: 'view', width: 80 },
  { title: '可编辑', dataIndex: 'edit', key: 'edit', width: 90 },
  { title: '状态', dataIndex: 'forbidStatus', width: 80 },
];
</script>
