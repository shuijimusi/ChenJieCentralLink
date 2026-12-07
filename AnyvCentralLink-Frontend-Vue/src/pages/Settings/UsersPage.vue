<template>
  <PageShell title="用户管理">
    <template #actions>
      <a-button v-if="tab !== 'authorized'" type="primary" @click="handleAdd">
        <template #icon><PlusOutlined /></template>
        添加
      </a-button>
    </template>

    <div class="lp-tabs">
      <button
        v-for="item in tabs"
        :key="item.key"
        type="button"
        :class="item.key === tab ? 'lp-tab active' : 'lp-tab'"
        @click="switchTab(item.key)"
      >
        {{ item.label }}
      </button>
    </div>

    <template v-if="tab === 'authorized'">
      <div style="display: flex; align-items: center; padding: 12px 24px 0; gap: 12px">
        <span style="color: rgba(26, 26, 26, 0.8); font-size: 13px">
          授权许可：&nbsp;
          <span class="lp-link">工作用户 {{ total }}</span>
        </span>
        <div class="lp-spacer" />
        <button type="button" class="lp-iconBtn" @click="loadUsers">⟳ 刷新</button>
        <DensitySeg v-model:value="density" />
        <ColumnSetting v-model="columnVisible" :options="COLUMN_OPTIONS" />
        <a-button type="primary" @click="openCreate">
          <template #icon><PlusOutlined /></template>
          新增
        </a-button>
      </div>

      <FilterBar>
        <span class="lp-filterLabel">用户名:</span>
        <a-input
          :value="keyword"
          placeholder="请输入"
          allow-clear
          style="width: 190px"
          @update:value="onKeywordChange"
        />
        <span class="lp-filterLabel">授权类型:</span>
        <a-select
          :value="authType"
          style="width: 150px"
          :options="authTypeOptions"
          @change="onAuthTypeChange"
        />
        <span class="lp-filterLabel">启用状态:</span>
        <a-select
          :value="statusFilter"
          style="width: 150px"
          :options="statusOptions"
          @change="onStatusChange"
        />
        <a-button type="primary" style="min-width: 58px; padding-inline: 10px" @click="page = 1">查询</a-button>
        <a-button type="text" style="padding-inline: 8px" @click="resetFilters">重置</a-button>
      </FilterBar>

      <div class="lp-tableWrap">
        <a-table
          class="lp-table"
          row-key="id"
          :size="size"
          :loading="loading"
          :columns="visibleUserColumns"
          :data-source="users"
          :pagination="false"
          :scroll="{ y: 'calc(100vh - 330px)' }"
          :row-selection="{ selectedRowKeys, onChange: onSelectChange, columnWidth: 40 }"
        >
          <template #emptyText><EmptyBlock text="暂无数据" /></template>
          <template #bodyCell="{ column, record }">
            <template v-if="column.key === 'roles'">
              <span v-if="displayRoles(record).length">{{ displayRoles(record).join('、') }}</span>
              <span v-else>-</span>
            </template>
            <template v-else-if="column.key === 'action'">
              <span>
                <span class="lp-link" @click="openEdit(record)">编辑</span>
                <!-- spec182：自己账号那一行不给「⋯ 更多」，避免误操作/自删 -->
                <template v-if="!isSelf(record)">
                  <span class="lp-opDivider" />
                  <a-dropdown :trigger="['click']">
                    <span class="lp-link"><MoreOutlined /> 更多</span>
                    <template #overlay>
                      <a-menu @click="(info: any) => onMoreClick(info.key, record)">
                        <a-menu-item v-if="record.status === 'pending'" key="approve">通过申请</a-menu-item>
                        <a-menu-item key="reset">重置密码</a-menu-item>
                        <a-menu-item key="auth">{{ record.admin ? '取消授权' : '授权' }}</a-menu-item>
                        <a-menu-item key="delete" danger>移除</a-menu-item>
                      </a-menu>
                    </template>
                  </a-dropdown>
                </template>
              </span>
            </template>
          </template>
        </a-table>
      </div>
      <TableFooter
        v-model:page="page"
        v-model:page-size="pageSize"
        :total="total"
        :total-text="`共 ${total} 项数据`"
      />
    </template>

    <template v-if="tab === 'dept'">
      <div class="lp-tableWrap" style="padding-top: 12px">
        <a-table
          class="lp-table"
          row-key="id"
          size="middle"
          :columns="deptColumns"
          :data-source="departments"
          :pagination="false"
          :scroll="{ x: 'max-content' }"
        >
          <template #emptyText><EmptyBlock text="暂无部门" /></template>
          <template #bodyCell="{ column, record, text }">
            <template v-if="column.key === 'leader'">{{ text || '-' }}</template>
            <template v-else-if="column.key === 'memberCount'">{{ text ?? 0 }}</template>
            <template v-else-if="column.key === 'createdAt'">{{ text || '-' }}</template>
            <template v-else-if="column.key === 'action'">
              <span>
                <span class="lp-link" @click="openDeptEdit(record)">编辑</span>
                <span class="lp-opDivider" />
                <span class="lp-link-danger" @click="removeDept(record)">删除</span>
              </span>
            </template>
          </template>
        </a-table>
      </div>
    </template>

    <template v-if="tab === 'posts'">
      <div class="lp-tableWrap" style="padding-top: 12px">
        <a-table
          class="lp-table"
          row-key="postId"
          size="middle"
          :columns="postColumns"
          :data-source="posts"
          :pagination="false"
          :scroll="{ x: 'max-content' }"
        >
          <template #emptyText><EmptyBlock text="暂无岗位" /></template>
          <template #bodyCell="{ column, record, text }">
            <template v-if="column.key === 'postCode'">{{ text || '-' }}</template>
            <template v-else-if="column.key === 'postSort'">{{ text ?? 0 }}</template>
            <template v-else-if="column.key === 'status'">
              <a-tag v-if="text === '1'">停用</a-tag>
              <a-tag v-else color="success">正常</a-tag>
            </template>
            <template v-else-if="column.key === 'remark'">{{ text || '-' }}</template>
            <template v-else-if="column.key === 'action'">
              <span>
                <span class="lp-link" @click="openPostEdit(record)">编辑</span>
                <span class="lp-opDivider" />
                <span class="lp-link" style="color: #e5484d" @click="removePost(record)">删除</span>
              </span>
            </template>
          </template>
        </a-table>
      </div>
    </template>

    <template v-if="tab === 'roles'">
      <div class="lp-tableWrap" style="padding-top: 12px">
        <a-table
          class="lp-table"
          row-key="id"
          size="middle"
          :columns="roleColumns"
          :data-source="roles"
          :pagination="false"
          :scroll="{ x: 'max-content' }"
        >
          <template #emptyText><EmptyBlock text="暂无角色" /></template>
          <template #bodyCell="{ column, record, text }">
            <template v-if="column.key === 'code'">{{ text || '-' }}</template>
            <template v-else-if="column.key === 'memberCount'">{{ text ?? 0 }}</template>
            <template v-else-if="column.key === 'permissionCount'">
              <a-tag color="geekblue">{{ roleMenuCounts[record.id] ?? record.permissionCount ?? 0 }} 个</a-tag>
            </template>
            <template v-else-if="column.key === 'description'">{{ text || '-' }}</template>
            <template v-else-if="column.key === 'action'">
              <span>
                <span class="lp-link" @click="openRoleEdit(record)">编辑</span>
                <span class="lp-opDivider" />
                <span class="lp-link" @click="openRoleGrant(record)">菜单权限</span>
              </span>
            </template>
          </template>
        </a-table>
      </div>
    </template>

    <template v-if="tab === 'attrs'">
      <div style="flex: 1; display: flex; align-items: center; justify-content: center">
        <EmptyBlock text="暂无扩展属性，点击右上角「添加」创建" />
      </div>
    </template>

    <a-modal
      v-model:open="userModal"
      :title="editing ? '编辑' : '添加'"
      ok-text="确定"
      cancel-text="取消"
      :width="560"
      :body-style="{ maxHeight: 'calc(100vh - 220px)', overflowY: 'auto', paddingRight: '8px' }"
      @ok="submitUser"
    >
      <a-form ref="userFormRef" :model="userForm" layout="vertical" style="margin-top: 12px">
        <a-form-item label="用户名" name="username" :rules="[{ required: true, message: '请输入用户名' }]">
          <a-input v-model:value="userForm.username" placeholder="请输入用户名" :disabled="Boolean(editing)" />
        </a-form-item>
        <a-form-item label="姓名" name="realname">
          <a-input v-model:value="userForm.realname" placeholder="请输入姓名" />
        </a-form-item>
        <template v-if="!editing">
          <a-form-item label="密码" name="password" :rules="[{ required: true, message: '请输入密码' }]">
            <a-input-password v-model:value="userForm.password" placeholder="请输入密码" />
          </a-form-item>
          <a-form-item label="确认密码" name="confirmPassword" :rules="confirmPasswordRules">
            <a-input-password v-model:value="userForm.confirmPassword" placeholder="请再次输入密码" />
          </a-form-item>
        </template>
        <a-form-item label="手机" name="mobile">
          <a-input v-model:value="userForm.mobile" placeholder="请输入手机号" />
        </a-form-item>
        <a-form-item label="邮箱" name="email">
          <a-input v-model:value="userForm.email" placeholder="请输入邮箱" />
        </a-form-item>
        <a-form-item label="部门" name="department">
          <a-auto-complete
            v-model:value="userForm.department"
            allow-clear
            placeholder="选择或输入部门，不存在会自动新建"
            :options="departmentOptions"
            :filter-option="filterOption"
          />
        </a-form-item>
        <a-form-item label="角色" name="roles">
          <a-select
            v-model:value="userForm.roles"
            mode="tags"
            placeholder="选择或输入角色，不存在会自动新建"
            :options="roleNameOptions"
          />
        </a-form-item>
        <a-form-item label="授权为" name="authorize">
          <a-radio-group v-model:value="userForm.authorize">
            <a-radio value="work">工作用户</a-radio>
            <a-radio value="none">不授权</a-radio>
          </a-radio-group>
        </a-form-item>
        <a-form-item label="权限范围" name="scope">
          <a-checkbox-group v-model:value="userForm.scope" :options="scopeOptions" />
        </a-form-item>
        <a-form-item label="状态" name="status" style="display: none">
          <a-input v-model:value="userForm.status" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal
      v-model:open="deptModal"
      :title="editingDept ? '编辑部门' : '新建部门'"
      ok-text="确定"
      cancel-text="取消"
      @ok="submitDept"
    >
      <a-form ref="deptFormRef" :model="deptForm" layout="vertical" style="margin-top: 12px">
        <a-form-item label="部门名称" name="name" :rules="[{ required: true, message: '请输入部门名称' }]">
          <a-input v-model:value="deptForm.name" placeholder="请输入部门名称" />
        </a-form-item>
        <a-form-item label="负责人" name="leader">
          <a-input v-model:value="deptForm.leader" placeholder="请输入负责人" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal
      v-model:open="roleModal"
      :title="editingRole ? '编辑角色' : '新建角色'"
      ok-text="确定"
      cancel-text="取消"
      @ok="submitRole"
    >
      <a-form ref="roleFormRef" :model="roleForm" layout="vertical" style="margin-top: 12px">
        <a-form-item label="角色名称" name="name" :rules="[{ required: true, message: '请输入角色名称' }]">
          <a-input v-model:value="roleForm.name" placeholder="请输入角色名称" />
        </a-form-item>
        <a-form-item label="角色编码" name="code">
          <a-input v-model:value="roleForm.code" placeholder="请输入角色编码" :disabled="Boolean(editingRole?.builtin)" />
        </a-form-item>
        <a-form-item label="描述" name="description">
          <a-textarea v-model:value="roleForm.description" :rows="3" placeholder="请输入角色描述" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal
      v-model:open="postModal"
      :title="editingPost ? '编辑岗位' : '新建岗位'"
      ok-text="确定"
      cancel-text="取消"
      @ok="submitPost"
    >
      <a-form ref="postFormRef" :model="postForm" layout="vertical" style="margin-top: 12px">
        <a-form-item label="岗位编码" name="postCode" :rules="[{ required: true, message: '请输入岗位编码' }]">
          <a-input v-model:value="postForm.postCode" placeholder="例如：ceo" />
        </a-form-item>
        <a-form-item label="岗位名称" name="postName" :rules="[{ required: true, message: '请输入岗位名称' }]">
          <a-input v-model:value="postForm.postName" placeholder="例如：董事长" />
        </a-form-item>
        <a-form-item label="显示排序" name="postSort">
          <a-input v-model:value="postForm.postSort" type="number" />
        </a-form-item>
        <a-form-item label="状态" name="status">
          <a-select v-model:value="postForm.status" :options="postStatusOptions" />
        </a-form-item>
        <a-form-item label="备注" name="remark">
          <a-textarea v-model:value="postForm.remark" :rows="3" placeholder="请输入备注" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal
      v-model:open="roleMenuOpen"
      :title="`分配菜单权限：${grantingRole?.name || ''}`"
      :width="640"
      ok-text="保存"
      destroy-on-close
      @ok="submitRoleGrant"
    >
      <div style="max-height: 460px; overflow: auto; margin-top: 8px">
        <a-tree
          checkable
          default-expand-all
          :tree-data="grantTree"
          :checked-keys="checkedMenus"
          @check="onMenuCheck"
        />
      </div>
    </a-modal>
  </PageShell>
</template>

<script setup lang="ts">
import { computed, nextTick, onMounted, reactive, ref, watch } from 'vue';
import { Modal, message } from 'ant-design-vue';
import { MoreOutlined, PlusOutlined } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import FilterBar from '../../components/live/FilterBar.vue';
import DensitySeg from '../../components/live/DensitySeg.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import EmptyBlock from '../../components/live/EmptyBlock.vue';
import ColumnSetting, { type ColumnSettingOption } from '../../components/live/ColumnSetting.vue';
import {
  departmentApi,
  grantApi,
  roleApi,
  sysApi,
  userApi,
  type DepartmentItem,
  type RoleItem,
  type SysMenuNode,
  type SysPostItem,
  type UserItem,
} from '../../api';

const tabs = [
  { key: 'authorized', label: '授权用户' },
  { key: 'dept', label: '部门管理' },
  { key: 'posts', label: '岗位管理' },
  { key: 'roles', label: '角色管理' },
  { key: 'attrs', label: '扩展属性' },
];

const authTypeOptions = [
  { label: '全部', value: 'all' },
  { label: '工作用户', value: 'work' },
  { label: '协作用户', value: 'guest' },
];
const statusOptions = [
  { label: '全部', value: 'all' },
  { label: '启用', value: 'active' },
  { label: '禁用', value: 'disabled' },
];
const postStatusOptions = [
  { label: '正常', value: '0' },
  { label: '停用', value: '1' },
];
const scopeOptions = [
  { label: '企业门户', value: '企业门户' },
  { label: 'AI小智', value: 'AI小智' },
  { label: '我的数据', value: '我的数据' },
  { label: '我的知识', value: '我的知识' },
];

const users = ref<UserItem[]>([]);
const total = ref(0);
const loading = ref(false);
const departments = ref<DepartmentItem[]>([]);
const roles = ref<RoleItem[]>([]);
const posts = ref<SysPostItem[]>([]);
const roleMenuCounts = ref<Record<string, number>>({});

const tab = ref('authorized');
const keyword = ref('');
const authType = ref('all');
const statusFilter = ref('all');
const density = ref('standard');
const page = ref(1);
const pageSize = ref(20);
const selectedRowKeys = ref<(string | number)[]>([]);

const userModal = ref(false);
const editing = ref<UserItem | null>(null);
const deptModal = ref(false);
const editingDept = ref<DepartmentItem | null>(null);
const roleModal = ref(false);
const editingRole = ref<RoleItem | null>(null);
const postModal = ref(false);
const editingPost = ref<SysPostItem | null>(null);
const roleMenuOpen = ref(false);
const grantingRole = ref<RoleItem | null>(null);
const checkedMenus = ref<number[]>([]);
const menuTree = ref<SysMenuNode[]>([]);

const userForm = reactive<Record<string, any>>({});
const deptForm = reactive<Record<string, any>>({});
const roleForm = reactive<Record<string, any>>({});
const postForm = reactive<Record<string, any>>({});
const userFormRef = ref<any>(null);
const deptFormRef = ref<any>(null);
const roleFormRef = ref<any>(null);
const postFormRef = ref<any>(null);

const apiStatus = computed(() =>
  statusFilter.value !== 'all' ? statusFilter.value : authType.value === 'work' ? 'active' : undefined,
);
const size = computed(() => (density.value === 'compact' ? 'small' : density.value === 'loose' ? 'large' : 'middle'));
const departmentOptions = computed(() => departments.value.map((d) => ({ label: d.name, value: d.name })));
/** 部门可输入新名称：下拉按输入内容过滤，保留自由输入（spec177 不存在则后端自动新建）。 */
const filterOption = (input: string, option: any) =>
  String(option?.value ?? option?.label ?? '').toLowerCase().includes(String(input || '').toLowerCase());
// spec177：角色不再承载管理员身份，下拉里不出现「管理员」
const assignableRoles = computed(() => roles.value.filter((r) => r.name !== '管理员'));
const roleNameOptions = computed(() => assignableRoles.value.map((r) => ({ label: r.name, value: r.name })));
const grantTree = computed(() => toGrantTree(menuTree.value));

const confirmPasswordRules = [
  { required: true, message: '请再次输入密码' },
  {
    validator: (_rule: unknown, value: string) => {
      if (!value || userForm.password === value) return Promise.resolve();
      return Promise.reject(new Error('两次输入的密码不一致'));
    },
  },
];

function toGrantTree(nodes: SysMenuNode[]): any[] {
  return nodes.map((node) => ({
    key: node.menuId,
    title: `${node.menuName}${node.menuType === 'M' ? '' : '（页面）'}`,
    children: node.children?.length ? toGrantTree(node.children) : undefined,
  }));
}

const resetObj = (obj: Record<string, any>) => Object.keys(obj).forEach((key) => delete obj[key]);
const clearValidate = (target: any) => nextTick(() => target.value?.clearValidate?.());

const loadUsers = async () => {
  loading.value = true;
  try {
    const result = await userApi.list({
      page: page.value,
      pageSize: pageSize.value,
      keyword: keyword.value.trim() || undefined,
      status: apiStatus.value,
    });
    users.value = result.list;
    total.value = result.total;
  } catch (error) {
    message.error(`用户加载失败：${(error as Error).message}`);
  } finally {
    loading.value = false;
  }
};

const loadDepartments = async () => {
  try {
    departments.value = await departmentApi.list();
  } catch (error) {
    message.error(`部门加载失败：${(error as Error).message}`);
  }
};

const loadRoles = async () => {
  try {
    const [list, grants] = await Promise.all([roleApi.list(), grantApi.roles()]);
    roles.value = list.filter((role) => role.name !== '管理员');
    const counts: Record<string, number> = {};
    grants.forEach((item) => {
      counts[item.id] = item.menuIds?.length || 0;
    });
    roleMenuCounts.value = counts;
  } catch (error) {
    message.error(`角色加载失败：${(error as Error).message}`);
  }
};

const loadPosts = async () => {
  try {
    posts.value = await sysApi.posts();
  } catch (error) {
    message.error(`岗位加载失败：${(error as Error).message}`);
  }
};

onMounted(() => {
  loadUsers();
  loadDepartments();
  loadRoles();
  loadPosts();
});

watch([page, pageSize, keyword, apiStatus], loadUsers);

const switchTab = (key: string) => {
  tab.value = key;
  page.value = 1;
};
const onKeywordChange = (value: string) => {
  keyword.value = value;
  page.value = 1;
};
const onAuthTypeChange = (value: string) => {
  authType.value = value;
  page.value = 1;
};
const onStatusChange = (value: string) => {
  statusFilter.value = value;
  page.value = 1;
};
const resetFilters = () => {
  keyword.value = '';
  authType.value = 'all';
  statusFilter.value = 'all';
  page.value = 1;
};
const onSelectChange = (keys: (string | number)[]) => {
  selectedRowKeys.value = keys;
};

const openCreate = () => {
  editing.value = null;
  resetObj(userForm);
  Object.assign(userForm, { status: 'active', roles: [], authorize: 'work', scope: [] });
  clearValidate(userFormRef);
  userModal.value = true;
};

const openEdit = (record: UserItem) => {
  editing.value = record;
  resetObj(userForm);
  Object.assign(userForm, record, { roles: record.roles });
  clearValidate(userFormRef);
  userModal.value = true;
};

const submitUser = async () => {
  try {
    await userFormRef.value?.validate();
  } catch {
    return;
  }
  const payload: Record<string, any> = { ...userForm };
  delete payload.password;
  delete payload.confirmPassword;
  delete payload.authorize;
  delete payload.scope;
  // spec179：编辑只管资料（姓名/部门/角色等），管理员身份只在「更多 → 授权/取消授权」切换
  delete payload.admin;
  try {
    if (editing.value) {
      await userApi.update(editing.value.id, payload as Partial<UserItem>);
    } else {
      await userApi.create(payload as Partial<UserItem>);
    }
    userModal.value = false;
    message.success(editing.value ? '用户已更新' : '创建成功');
    await loadUsers();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  }
};

/** spec177：管理员是独立开关，不再通过「管理员」角色授予。 */
const setAdminFlag = async (record: UserItem, admin: boolean) => {
  try {
    await userApi.update(record.id, { admin });
    message.success(admin ? `已将「${record.username}」设为管理员` : `已取消「${record.username}」的管理员身份`);
    await loadUsers();
  } catch (error) {
    message.error(`设置失败：${(error as Error).message}`);
  }
};

/** 角色列只展示业务角色，历史残留的「管理员」不显示。 */
const displayRoles = (record: UserItem) => (record.roles || []).filter((role) => role !== '管理员');

/** spec182：判断是否为当前登录账号自己的行 */
const currentUserName = () => (localStorage.getItem('anyvcentrallink-userName') || '').trim().toLowerCase();
const isSelf = (record: UserItem) => Boolean(record.username) && record.username.trim().toLowerCase() === currentUserName();

const onMoreClick = async (key: string, record: UserItem) => {
  if (key === 'approve') {
    try {
      await userApi.approve(record.id);
      message.success(`已通过「${record.username}」的加入申请`);
      await loadUsers();
    } catch (error) {
      message.error(`审批失败：${(error as Error).message}`);
    }
  }
  if (key === 'reset') {
    message.success(`已重置「${record.username}」的密码`);
  }
  if (key === 'auth') {
    // spec178：授权/取消授权是管理员设置，只做二次确认，不选角色/岗位（角色、部门在「编辑」里改）
    const next = !record.admin;
    Modal.confirm({
      title: next ? '授权为管理员' : '取消管理员授权',
      content: next
        ? `确定将「${record.username}」授权为管理员？管理员拥有全部权限。`
        : `确定取消「${record.username}」的管理员授权？`,
      okText: '确定',
      cancelText: '取消',
      onOk: () => setAdminFlag(record, next),
    });
  }
  if (key === 'delete') {
    Modal.confirm({
      title: '移除用户',
      content: '此操作将永久移除选中用户，是否继续？',
      okText: '确认删除',
      okButtonProps: { danger: true },
      cancelText: '取消',
      onOk: async () => {
        try {
          await userApi.remove(record.id);
          message.success('移除成功');
          await loadUsers();
        } catch (error) {
          message.error(`移除失败：${(error as Error).message}`);
        }
      },
    });
  }
};

const openDeptCreate = () => {
  editingDept.value = null;
  resetObj(deptForm);
  clearValidate(deptFormRef);
  deptModal.value = true;
};

const openDeptEdit = (record: DepartmentItem) => {
  editingDept.value = record;
  resetObj(deptForm);
  Object.assign(deptForm, record);
  clearValidate(deptFormRef);
  deptModal.value = true;
};

const submitDept = async () => {
  try {
    await deptFormRef.value?.validate();
  } catch {
    return;
  }
  try {
    if (editingDept.value) {
      await departmentApi.update(editingDept.value.id, { ...deptForm });
    } else {
      await departmentApi.create({ ...deptForm });
    }
    deptModal.value = false;
    message.success(editingDept.value ? '部门已更新' : '部门创建成功');
    await loadDepartments();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  }
};

const removeDept = (record: DepartmentItem) => {
  Modal.confirm({
    title: '删除部门',
    content: `确定删除「${record.name}」吗？`,
    okText: '确认删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await departmentApi.remove(record.id);
        message.success('部门已删除');
        await loadDepartments();
      } catch (error) {
        message.error(`删除失败：${(error as Error).message}`);
      }
    },
  });
};

const openRoleCreate = () => {
  editingRole.value = null;
  resetObj(roleForm);
  clearValidate(roleFormRef);
  roleModal.value = true;
};

const openRoleEdit = (record: RoleItem) => {
  editingRole.value = record;
  resetObj(roleForm);
  Object.assign(roleForm, record);
  clearValidate(roleFormRef);
  roleModal.value = true;
};

const submitRole = async () => {
  try {
    await roleFormRef.value?.validate();
  } catch {
    return;
  }
  try {
    if (editingRole.value) {
      await roleApi.update(editingRole.value.id, { ...roleForm });
    } else {
      await roleApi.create({ ...roleForm });
    }
    roleModal.value = false;
    message.success(editingRole.value ? '角色已更新' : '角色创建成功');
    await loadRoles();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  }
};

const openRoleGrant = async (record: RoleItem) => {
  try {
    const [grants, menuList] = await Promise.all([grantApi.roles(), sysApi.menus()]);
    const grant = grants.find((item) => item.id === record.id);
    grantingRole.value = record;
    checkedMenus.value = grant?.menuIds || [];
    menuTree.value = menuList;
    roleMenuOpen.value = true;
  } catch (error) {
    message.error(`菜单权限加载失败：${(error as Error).message}`);
  }
};

const onMenuCheck = (keys: any) => {
  checkedMenus.value = (Array.isArray(keys) ? keys : keys.checked) as number[];
};

const submitRoleGrant = async () => {
  if (!grantingRole.value) return;
  try {
    await grantApi.saveRole(grantingRole.value.id, { menuIds: checkedMenus.value });
    message.success('已保存角色菜单权限');
    roleMenuOpen.value = false;
    await loadRoles();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  }
};

const openPostCreate = () => {
  editingPost.value = null;
  resetObj(postForm);
  Object.assign(postForm, { status: '0', postSort: 0 });
  clearValidate(postFormRef);
  postModal.value = true;
};

const openPostEdit = (record: SysPostItem) => {
  editingPost.value = record;
  resetObj(postForm);
  Object.assign(postForm, record);
  clearValidate(postFormRef);
  postModal.value = true;
};

const submitPost = async () => {
  try {
    await postFormRef.value?.validate();
  } catch {
    return;
  }
  try {
    if (editingPost.value) {
      await sysApi.updatePost(editingPost.value.postId, { ...postForm });
    } else {
      await sysApi.createPost({ ...postForm });
    }
    postModal.value = false;
    message.success(editingPost.value ? '岗位已更新' : '岗位创建成功');
    await loadPosts();
  } catch (error) {
    message.error(`保存失败：${(error as Error).message}`);
  }
};

const removePost = (record: SysPostItem) => {
  Modal.confirm({
    title: '删除岗位',
    content: `确认删除岗位「${record.postName}」？`,
    okText: '删除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      await sysApi.removePost(record.postId);
      message.success('已删除');
      await loadPosts();
    },
  });
};

const handleAdd = () => {
  if (tab.value === 'dept') {
    openDeptCreate();
    return;
  }
  if (tab.value === 'posts') {
    openPostCreate();
    return;
  }
  if (tab.value === 'roles') {
    openRoleCreate();
    return;
  }
  message.info('扩展属性暂未开放');
};

/** spec176：列设置（用户名与操作列固定显示）。 */
const COLUMN_OPTIONS: ColumnSettingOption[] = [
  { key: 'username', label: '用户名', fixed: true },
  { key: 'realname', label: '姓名' },
  { key: 'department', label: '部门' },
  { key: 'roles', label: '角色' },
  { key: 'email', label: '邮箱' },
  { key: 'mobile', label: '手机' },
  { key: 'action', label: '操作', fixed: true },
];
const columnVisible = ref<Record<string, boolean>>({});

const userColumns = [
  {
    title: '用户名',
    dataIndex: 'username',
    width: 160,
    sorter: (a: UserItem, b: UserItem) => a.username.localeCompare(b.username),
  },
  { title: '姓名', dataIndex: 'realname', width: 130 },
  { title: '部门', dataIndex: 'department', width: 130 },
  { title: '角色', dataIndex: 'roles', key: 'roles', width: 150 },
  { title: '邮箱', dataIndex: 'email', width: 180 },
  { title: '手机', dataIndex: 'mobile', width: 150 },
  { title: '操作', key: 'action', width: 200 },
];

const visibleUserColumns = computed(() =>
  userColumns.filter((item: any) => columnVisible.value[item.key || item.dataIndex] !== false),
);

const deptColumns = [
  { title: '部门名称', dataIndex: 'name' },
  { title: '负责人', dataIndex: 'leader', key: 'leader' },
  { title: '成员数', dataIndex: 'memberCount', key: 'memberCount', width: 120 },
  { title: '创建时间', dataIndex: 'createdAt', key: 'createdAt', width: 180 },
  { title: '操作', key: 'action', width: 160 },
];

const roleColumns = [
  { title: '角色名称', dataIndex: 'name' },
  { title: '角色编码', dataIndex: 'code', key: 'code' },
  { title: '成员数', dataIndex: 'memberCount', key: 'memberCount', width: 100 },
  { title: '菜单权限', dataIndex: 'permissionCount', key: 'permissionCount', width: 110 },
  { title: '描述', dataIndex: 'description', key: 'description' },
  { title: '操作', key: 'action', width: 150 },
];

const postColumns = [
  { title: '岗位编码', dataIndex: 'postCode', key: 'postCode', width: 160 },
  { title: '岗位名称', dataIndex: 'postName', width: 200 },
  { title: '排序', dataIndex: 'postSort', key: 'postSort', width: 90 },
  { title: '状态', dataIndex: 'status', key: 'status', width: 100 },
  { title: '备注', dataIndex: 'remark', key: 'remark' },
  { title: '操作', key: 'action', width: 140 },
];
</script>
