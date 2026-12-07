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

    <div v-else-if="tab === 'field'" class="lp-fieldPerm">
      <div class="lp-fieldPermBar">
        <span class="lp-filterLabel">数据源:</span>
        <a-select
          v-model:value="fpConnectionId"
          style="width: 260px"
          :options="fpConnectionOptions"
          placeholder="请选择数据源"
          @change="loadFieldOverview"
        />
        <a-tag :color="fpMode === 'external' ? 'orange' : 'blue'">
          {{ fpMode === 'external' ? '外部权限表（只读）' : '平台本地配置（可编辑）' }}
        </a-tag>
        <span class="lp-fieldPermHint">
          <template v-if="fpMode === 'external'">
            检测到权限表：{{ fpTables.map((item) => item.table).join('、') || '-' }}
            <template v-if="fpSyncedAt"> · 最近同步 {{ fpSyncedAt }}</template>
          </template>
          <template v-else>未检测到权限表，权限保存在平台库，不回写业务库</template>
        </span>
        <div style="margin-left: auto; display: flex; gap: 8px">
          <a-button v-if="fpMode === 'external'" :loading="fpSyncing" @click="syncFieldPermissions">增量同步</a-button>
          <a-button v-else type="primary" :loading="fpSaving" :disabled="!fpRows.length" @click="saveFieldPermissions">
            保存字段权限
          </a-button>
        </div>
      </div>

      <div v-if="fpMode === 'external'" class="lp-fieldPermBody">
        <div class="lp-fieldPermSide">
          <a-input v-model:value="fpKeyword" placeholder="搜索角色 / 对象 / 字段" allow-clear @press-enter="loadExternal()" />
          <div class="lp-fieldPermTables">
            <div
              v-for="item in fpTables"
              :key="item.table"
              :class="['lp-treeItem', fpActiveTable === item.table ? 'lp-treeItemActive' : '']"
              @click="selectExternalTable(item.table)"
            >
              <span class="lp-treeItemIcon">🔒</span>
              {{ item.table }}
            </div>
            <div v-if="!fpTables.length" class="lp-fieldPermHint" style="padding: 8px 4px">未检测到权限表</div>
          </div>
        </div>
        <div class="lp-fieldPermMain">
          <a-table
            class="lp-table"
            size="middle"
            row-key="key"
            :loading="fpLoading"
            :pagination="false"
            :data-source="fpRows"
            :columns="fpExternalColumns"
            :scroll="{ x: 860, y: 'calc(100vh - 380px)' }"
          >
            <template #bodyCell="{ column, text }">
              <template v-if="column.key === 'view'">{{ isYesFlag(text) ? '是' : '否' }}</template>
              <template v-else-if="column.key === 'edit'">{{ isYesFlag(text) ? '是' : '否' }}</template>
            </template>
            <template #emptyText>权限表暂无数据，点右上角「增量同步」拉取</template>
          </a-table>
        </div>
      </div>

      <div v-else class="lp-fieldPermBody">
        <div class="lp-fieldPermSide">
          <div class="lp-filterLabel">数据库</div>
          <a-input :value="fpDatabase" disabled />
          <div class="lp-filterLabel" style="margin-top: 12px">业务表</div>
          <a-select
            v-model:value="fpLocalTable"
            style="width: 100%"
            :options="fpLocalTableOptions"
            placeholder="选择业务表"
            show-search
            option-filter-prop="label"
            @change="loadLocalPermissions"
          />
          <div class="lp-fieldPermHint" style="margin-top: 12px">
            角色留空表示不限制；保存只写入平台库，作为应用运行时的字段可见性控制。
          </div>
        </div>
        <div class="lp-fieldPermMain">
          <a-table
            class="lp-table"
            size="middle"
            row-key="fieldName"
            :loading="fpLoading"
            :pagination="false"
            :data-source="fpRows"
            :columns="fpLocalColumns"
            :scroll="{ x: 700, y: 'calc(100vh - 380px)' }"
          >
            <template #emptyText>请选择业务表后配置字段权限</template>
          </a-table>
        </div>
      </div>
    </div>

    <div v-else-if="tab === 'table'" class="lp-fieldPerm">
      <div class="lp-fieldPermBar">
        <span class="lp-filterLabel">库:</span>
        <a-select
          v-model:value="tpDatabase"
          :options="tpDatabaseOptions"
          style="width: 200px"
          placeholder="全部库"
          allow-clear
          @change="onTpFilter"
        />
        <a-input
          :value="tpKeyword"
          placeholder="表名 / 角色"
          allow-clear
          style="width: 200px"
          @update:value="(v: string) => (tpKeyword = v)"
          @press-enter="onTpFilter"
        />
        <a-select
          v-model:value="tpSource"
          :options="tpSourceOptions"
          style="width: 140px"
          placeholder="全部来源"
          allow-clear
          @change="onTpFilter"
        />
        <a-button size="small" @click="onTpFilter">查询</a-button>
        <a-tag>{{ tpTotal }} 条规则</a-tag>
        <div style="margin-left: auto; display: flex; gap: 8px">
          <a-button size="small" @click="openTpCreate">新增表权限</a-button>
          <a-button size="small" :loading="tpDetecting" @click="openProfile">权限来源探测</a-button>
          <a-button size="small" type="primary" :loading="tpSyncing" @click="syncKingdee">同步金蝶</a-button>
          <a-button size="small" :loading="tpSyncing" @click="syncGaoge">同步高格/MES</a-button>
        </div>
      </div>

      <div class="lp-fieldPermBar">
        <span class="lp-fieldPermHint">
          表无规则 = 全开放（无来源品牌默认如此）；LOCAL 可编辑、只存本平台；MIRRORED 来自 ERP，只读镜像，同步单向、绝不回写。
        </span>
        <span style="margin-left: auto; display: flex; align-items: center; gap: 8px">
          <span class="lp-filterLabel">身份校验:</span>
          <a-input v-model:value="tpIdentityInput" size="small" style="width: 140px" placeholder="如 0000_2" />
          <a-button size="small" @click="checkIdentity">解析角色</a-button>
          <span v-if="tpIdentityText" class="lp-fieldPermHint">{{ tpIdentityText }}</span>
        </span>
      </div>

      <a-table
        class="lp-table"
        row-key="id"
        size="middle"
        :loading="tpLoading"
        :pagination="false"
        :data-source="tpRows"
        :columns="tpColumns"
        :scroll="{ x: 1180 }"
      >
        <template #bodyCell="{ column, record }">
          <template v-if="column.key === 'mode'">
            <a-tag :color="record.mode === 'MIRRORED' ? 'orange' : record.mode === 'LOCAL' ? 'blue' : 'default'">
              {{ record.mode }}
            </a-tag>
          </template>
          <template v-else-if="column.key === 'flag'">
            <span :class="record[column.dataIndex] === 'Y' ? '' : 'lp-muted'">
              {{ record[column.dataIndex] === 'Y' ? '是' : '否' }}
            </span>
          </template>
          <template v-else-if="column.key === 'roles'">
            {{ record.allowedRoles || '所有人' }}
          </template>
          <template v-else-if="column.key === 'action'">
            <a-button type="link" size="small" :disabled="!record.editable" @click="openTpEdit(record)">编辑</a-button>
            <a-button type="link" size="small" danger :disabled="!record.editable" @click="removeTpRule(record)">
              删除
            </a-button>
          </template>
        </template>
        <template #emptyText>暂无表级规则：未配置的表按全开放处理</template>
      </a-table>
      <div style="height: 8px" />
      <TableFooter
        v-model:page="tpPage"
        :total="tpTotal"
        :total-text="`共 ${tpTotal} 项数据`"
        :page-size="20"
      />

      <a-modal
        v-model:open="tpEditOpen"
        :title="`表权限 · ${tpEditDatabase || '未命名'}.${tpEditTable || '未命名'}`"
        width="820px"
        :confirm-loading="tpSaving"
        @ok="saveTpRules"
      >
        <div class="lp-fieldPermBar" style="margin-bottom: 10px">
          <span class="lp-filterLabel">数据库</span>
          <a-input v-model:value="tpEditDatabase" size="small" style="width: 190px" :disabled="!tpCreating" />
          <span class="lp-filterLabel">表名</span>
          <a-input v-model:value="tpEditTable" size="small" style="width: 190px" :disabled="!tpCreating" />
        </div>
        <div
          v-for="(row, idx) in tpEditRows"
          :key="idx"
          style="display: flex; align-items: center; gap: 8px; margin-bottom: 6px"
        >
          <a-select
            mode="tags"
            :value="roleList(row.allowedRoles)"
            :options="fpRoleOptions"
            style="flex: 1"
            placeholder="角色（留空 = 所有人）"
            @update:value="(v: string[]) => (row.allowedRoles = v.join(','))"
          />
          <a-checkbox :checked="row.canView === 'Y'" @change="(e: any) => (row.canView = e.target.checked ? 'Y' : 'N')">
            查看
          </a-checkbox>
          <a-checkbox :checked="row.canCreate === 'Y'" @change="(e: any) => (row.canCreate = e.target.checked ? 'Y' : 'N')">
            新增
          </a-checkbox>
          <a-checkbox :checked="row.canUpdate === 'Y'" @change="(e: any) => (row.canUpdate = e.target.checked ? 'Y' : 'N')">
            修改
          </a-checkbox>
          <a-checkbox :checked="row.canDelete === 'Y'" @change="(e: any) => (row.canDelete = e.target.checked ? 'Y' : 'N')">
            删除
          </a-checkbox>
          <a-button type="link" size="small" danger @click="tpEditRows.splice(idx, 1)">移除</a-button>
        </div>
        <a-button type="dashed" block @click="addTpRow">添加角色规则</a-button>
        <div class="lp-fieldPermHint" style="margin-top: 10px">
          同一张表的多行按「并集」生效；表有任何规则后，不在规则里的角色会被拒绝。ERP 同步的行不能在这里改。
        </div>
      </a-modal>

      <a-modal v-model:open="tpProfileOpen" title="权限来源探测（品牌模板）" width="860px" :footer="null">
        <div class="lp-fieldPermBar">
          <a-select
            v-model:value="tpProfileConnection"
            :options="fpConnectionOptions"
            style="width: 280px"
            placeholder="选择连接"
          />
          <a-button type="primary" :loading="tpDetecting" @click="detectProfile">开始探测</a-button>
          <a-button :loading="tpProfileSaving" :disabled="!tpProfileMapping" @click="confirmProfile">
            保存并确认模板
          </a-button>
        </div>
        <div v-if="tpFindings.length" class="lp-fieldPermHint" style="margin-top: 10px">
          <div v-for="(item, i) in tpFindings" :key="i">· {{ item }}</div>
        </div>
        <div v-if="tpDetectNote" class="lp-fieldPermHint" style="margin-top: 6px">{{ tpDetectNote }}</div>
        <a-textarea
          v-if="tpProfileMapping"
          v-model:value="tpProfileMapping"
          :rows="14"
          style="margin-top: 10px; font-family: monospace; font-size: 12px"
        />
        <div class="lp-fieldPermHint" style="margin-top: 8px">
          确认前核对：角色列、对象列（高格是操作代号 PROCID）、值语义 DENY/ALLOW；在 objectMap
          里把操作代号指向表名后重新同步即可落表级规则。确认结果按「品牌 + 库」保存，同系列产品可直接复用。
        </div>
      </a-modal>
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
import { computed, h, onMounted, ref, watch } from 'vue';
import { Select, message } from 'ant-design-vue';
import { ApartmentOutlined, SafetyOutlined, TeamOutlined } from '@ant-design/icons-vue';
import PageShell from '../../components/live/PageShell.vue';
import TableFooter from '../../components/live/TableFooter.vue';
import {
  connectionApi,
  dataSourceApi,
  departmentApi,
  erpPermissionApi,
  fieldPermissionApi,
  permissionApi,
  permissionProfileApi,
  roleApi,
  tablePermissionApi,
  userApi,
  type ConnectionItem,
  type DepartmentItem,
  type ErpFieldPermission,
  type FieldPermissionTableInfo,
  type PermissionNode,
  type RoleItem,
  type SourceTableOption,
  type TablePermission,
  type UserItem,
} from '../../api';

const tabs = [
  { key: 'quick', label: '权限快捷配置' },
  { key: 'final', label: '用户最终权限' },
  { key: 'table', label: '表权限' },
  { key: 'field', label: '字段权限' },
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

/* ------------------------------ 字段权限（spec168） ------------------------------ */

const fpConnections = ref<ConnectionItem[]>([]);
const fpConnectionId = ref('');
const fpMode = ref<'external' | 'local'>('local');
const fpTables = ref<FieldPermissionTableInfo[]>([]);
const fpSyncedAt = ref('');
const fpActiveTable = ref('');
const fpDatabase = ref('');
const fpLocalTables = ref<SourceTableOption[]>([]);
const fpLocalTable = ref('');
const fpRows = ref<any[]>([]);
const fpKeyword = ref('');
const fpLoading = ref(false);
const fpSyncing = ref(false);
const fpSaving = ref(false);

const fpConnectionOptions = computed(() =>
  // spec181：只显示数据库连接名称，引用用连接ID
  fpConnections.value.map((item) => ({ label: item.name, value: item.id })),
);
const fpLocalTableOptions = computed(() => fpLocalTables.value.map((item) => ({ label: item.table, value: item.table })));
const fpLocalSchema = computed(
  () => fpLocalTables.value.find((item) => item.table === fpLocalTable.value)?.schema || undefined,
);
const fpRoleOptions = computed(() => roles.value.map((item) => ({ label: item.name, value: item.name })));

const fpExternalColumns = [
  { title: '角色', dataIndex: 'roleName', width: 160 },
  { title: '业务对象', dataIndex: 'objectType', width: 200 },
  { title: '字段', dataIndex: 'fieldKey', width: 200 },
  { title: '可见', dataIndex: 'view', key: 'view', width: 80 },
  { title: '可编辑', dataIndex: 'edit', key: 'edit', width: 90 },
];

const fpLocalColumns = [
  { title: '字段名', dataIndex: 'fieldName', width: 240 },
  {
    title: '允许角色（留空=不限制）',
    dataIndex: 'allowedRoles',
    customRender: ({ text, record }: any) =>
      h(Select, {
        mode: 'tags',
        size: 'small',
        style: { width: '100%' },
        value: text ? String(text).split(',').filter(Boolean) : [],
        options: fpRoleOptions.value,
        'onUpdate:value': (list: string[]) => {
          record.allowedRoles = list.join(',');
          fpRows.value = [...fpRows.value];
        },
      }),
  },
  {
    title: '可编辑',
    dataIndex: 'canEdit',
    width: 110,
    customRender: ({ text, record }: any) =>
      h(Select, {
        size: 'small',
        style: { width: '100%' },
        value: text || 'N',
        options: [
          { label: '否（只读）', value: 'N' },
          { label: '是', value: 'Y' },
        ],
        'onUpdate:value': (value: string) => {
          record.canEdit = value;
          fpRows.value = [...fpRows.value];
        },
      }),
  },
];

const isYesFlag = (text: any) =>
  ['1', 'Y', 'YES', 'TRUE', '是', '可'].includes(String(text ?? '').trim().toUpperCase());

const loadFieldTab = async () => {
  if (!fpConnections.value.length) {
    try {
      const result = await connectionApi.list({ page: 1, pageSize: 100 });
      fpConnections.value = result.list.filter((item) => item.category !== 'internal');
      fpConnectionId.value = fpConnectionId.value || fpConnections.value[0]?.id || '';
    } catch (error) {
      message.error(`数据源加载失败：${(error as Error).message}`);
      return;
    }
  }
  if (fpConnectionId.value) await loadFieldOverview();
};

const loadFieldOverview = async () => {
  if (!fpConnectionId.value) return;
  fpLoading.value = true;
  try {
    const data = await fieldPermissionApi.overview(fpConnectionId.value);
    fpMode.value = data.mode === 'external' ? 'external' : 'local';
    fpTables.value = data.tables || [];
    fpSyncedAt.value = data.syncedAt || '';
    fpDatabase.value = data.database || '';
    fpRows.value = [];
    if (fpMode.value === 'external') {
      const current = fpTables.value.some((item) => item.table === fpActiveTable.value);
      fpActiveTable.value = current ? fpActiveTable.value : fpTables.value[0]?.table || '';
      await loadExternal();
    } else {
      await loadLocalTables();
    }
  } catch (error) {
    message.error(`字段权限检测失败：${(error as Error).message}`);
  } finally {
    fpLoading.value = false;
  }
};

const loadExternal = async () => {
  if (!fpActiveTable.value) {
    fpRows.value = [];
    return;
  }
  fpLoading.value = true;
  try {
    const data = await fieldPermissionApi.external({
      connectionId: fpConnectionId.value,
      table: fpActiveTable.value,
      keyword: fpKeyword.value || undefined,
      pageSize: 500,
    });
    fpRows.value = data.list.map((item) => ({
      ...item,
      key: `${item.roleName}-${item.objectType}-${item.fieldKey}`,
    }));
    fpSyncedAt.value = data.syncedAt || fpSyncedAt.value;
  } catch (error) {
    message.error(`权限数据加载失败：${(error as Error).message}`);
  } finally {
    fpLoading.value = false;
  }
};

const selectExternalTable = (table: string) => {
  fpActiveTable.value = table;
  void loadExternal();
};

const loadLocalTables = async () => {
  fpLoading.value = true;
  try {
    fpLocalTables.value = await dataSourceApi.sourceTables(fpConnectionId.value);
    if (fpLocalTable.value && !fpLocalTables.value.some((item) => item.table === fpLocalTable.value)) {
      fpLocalTable.value = '';
    }
    if (!fpLocalTable.value && fpLocalTables.value.length) {
      fpLocalTable.value = fpLocalTables.value[0].table;
    }
    if (fpLocalTable.value) {
      await loadLocalPermissions();
    } else {
      fpRows.value = [];
    }
  } catch (error) {
    message.error(`业务表加载失败：${(error as Error).message}`);
  } finally {
    fpLoading.value = false;
  }
};

const loadLocalPermissions = async () => {
  if (!fpLocalTable.value || !fpDatabase.value) {
    fpRows.value = [];
    return;
  }
  fpLoading.value = true;
  try {
    const [columns, saved] = await Promise.all([
      dataSourceApi.sourceColumns(fpConnectionId.value, fpLocalTable.value, fpLocalSchema.value),
      fieldPermissionApi.local(fpDatabase.value, fpLocalTable.value),
    ]);
    const savedMap = new Map(saved.map((item) => [item.fieldName, item]));
    fpRows.value = columns.map((column) => ({
      fieldName: column.name,
      allowedRoles: savedMap.get(column.name)?.allowedRoles || '',
      canEdit: savedMap.get(column.name)?.canEdit || 'N',
      note: savedMap.get(column.name)?.note || '',
    }));
  } catch (error) {
    message.error(`字段加载失败：${(error as Error).message}`);
  } finally {
    fpLoading.value = false;
  }
};

const syncFieldPermissions = async () => {
  if (!fpConnectionId.value) return;
  fpSyncing.value = true;
  try {
    const result = await fieldPermissionApi.sync(fpConnectionId.value);
    message.success(
      `权限表已增量同步：共 ${result.total} 条（新增 ${result.added}，更新 ${result.updated}，删除 ${result.removed}）`,
    );
    await loadFieldOverview();
  } catch (error) {
    message.error(`权限表同步失败：${(error as Error).message}`);
  } finally {
    fpSyncing.value = false;
  }
};

const saveFieldPermissions = async () => {
  if (!fpLocalTable.value || !fpDatabase.value) return;
  fpSaving.value = true;
  try {
    await fieldPermissionApi.saveLocal(
      fpDatabase.value,
      fpLocalTable.value,
      fpRows.value.map((item) => ({
        fieldName: item.fieldName,
        allowedRoles: item.allowedRoles,
        canView: 'Y',
        canEdit: item.canEdit || 'N',
        note: item.note,
      })),
    );
    message.success('字段权限已保存（仅保存在平台库）');
  } catch (error) {
    message.error(`字段权限保存失败：${(error as Error).message}`);
  } finally {
    fpSaving.value = false;
  }
};

watch(tab, () => {
  if (tab.value === 'field') void loadFieldTab();
  if (tab.value === 'table') void loadTableTab();
});

/* ------------------------------ 表级权限 / 权限来源（spec190） ------------------------------ */

const tpDatabase = ref('');
const tpKeyword = ref('');
const tpSource = ref<string | undefined>(undefined);
const tpRows = ref<TablePermission[]>([]);
const tpTotal = ref(0);
const tpPage = ref(1);
const tpLoading = ref(false);
const tpSyncing = ref(false);
const tpDetecting = ref(false);
const tpSaving = ref(false);
const tpIdentityInput = ref('');
const tpIdentityText = ref('');
const tpEditOpen = ref(false);
const tpEditDatabase = ref('');
const tpEditTable = ref('');
const tpEditRows = ref<TablePermission[]>([]);
const tpCreating = ref(false);
const tpProfileOpen = ref(false);
const tpProfileConnection = ref('');
const tpProfileMapping = ref('');
const tpProfileSaving = ref(false);
const tpFindings = ref<string[]>([]);
const tpDetectNote = ref('');
const tpBrand = ref('');
const tpProfileDatabase = ref('');

const tpDatabaseOptions = computed(() => {
  const values = new Set<string>(['custom']);
  fpConnections.value.forEach((item) => {
    if (item.database) values.add(item.database);
  });
  return [...values].map((value) => ({ label: value, value }));
});

const tpSourceOptions = [
  { label: '平台自建 (MANUAL)', value: 'MANUAL' },
  { label: '金蝶 (KINGDEE)', value: 'KINGDEE' },
  { label: '高格/MES (GAOGE)', value: 'GAOGE' },
];

const tpColumns = [
  { title: '数据库', dataIndex: 'databaseName', width: 150 },
  { title: '表名', dataIndex: 'tableName', width: 220 },
  { title: '模式', key: 'mode', width: 110 },
  { title: '角色', key: 'roles', width: 200 },
  { title: '查看', dataIndex: 'canView', key: 'flag', width: 70 },
  { title: '新增', dataIndex: 'canCreate', key: 'flag', width: 70 },
  { title: '修改', dataIndex: 'canUpdate', key: 'flag', width: 70 },
  { title: '删除', dataIndex: 'canDelete', key: 'flag', width: 70 },
  { title: '来源', dataIndex: 'source', width: 110 },
  { title: '更新时间', dataIndex: 'updatedAt', width: 170 },
  { title: '操作', key: 'action', width: 130, fixed: 'right' as const },
];

const roleList = (text?: string) => (text ? text.split(',').filter(Boolean) : []);

const blankRule = (): TablePermission => ({
  allowedRoles: '',
  canView: 'Y',
  canCreate: 'N',
  canUpdate: 'N',
  canDelete: 'N',
});

const loadTableTab = async () => {
  if (!fpConnections.value.length) {
    try {
      const result = await connectionApi.list({ page: 1, pageSize: 100 });
      fpConnections.value = result.list.filter((item) => item.category !== 'internal');
      fpConnectionId.value = fpConnectionId.value || fpConnections.value[0]?.id || '';
    } catch (error) {
      message.error(`数据源加载失败：${(error as Error).message}`);
    }
  }
  await loadTablePermissions();
};

const loadTablePermissions = async () => {
  tpLoading.value = true;
  try {
    const data = await tablePermissionApi.list({
      database: tpDatabase.value || undefined,
      keyword: tpKeyword.value || undefined,
      source: tpSource.value || undefined,
      page: tpPage.value,
      pageSize: 20,
    });
    tpRows.value = data.rows;
    tpTotal.value = data.total;
  } catch (error) {
    message.error(`表权限加载失败：${(error as Error).message}`);
  } finally {
    tpLoading.value = false;
  }
};

const onTpFilter = () => {
  if (tpPage.value === 1) {
    void loadTablePermissions();
  } else {
    tpPage.value = 1;
  }
};

const openTpCreate = () => {
  tpCreating.value = true;
  tpEditDatabase.value = tpDatabase.value || 'custom';
  tpEditTable.value = '';
  tpEditRows.value = [blankRule()];
  tpEditOpen.value = true;
};

const openTpEdit = async (record: TablePermission) => {
  tpCreating.value = false;
  tpEditDatabase.value = record.databaseName || '';
  tpEditTable.value = record.tableName || '';
  tpEditRows.value = [];
  tpEditOpen.value = true;
  try {
    const data = await tablePermissionApi.list({
      database: tpEditDatabase.value,
      table: tpEditTable.value,
      pageSize: 200,
    });
    tpEditRows.value = data.rows
      .filter((item) => item.editable)
      .map((item) => ({
        allowedRoles: item.allowedRoles,
        canView: item.canView,
        canCreate: item.canCreate,
        canUpdate: item.canUpdate,
        canDelete: item.canDelete,
      }));
    if (!tpEditRows.value.length) tpEditRows.value = [blankRule()];
  } catch (error) {
    message.error(`规则加载失败：${(error as Error).message}`);
  }
};

const addTpRow = () => {
  tpEditRows.value = [...tpEditRows.value, blankRule()];
};

const saveTpRules = async () => {
  if (!tpEditDatabase.value.trim() || !tpEditTable.value.trim()) {
    message.warning('请填写数据库与表名');
    return;
  }
  tpSaving.value = true;
  try {
    await tablePermissionApi.save(tpEditDatabase.value.trim(), tpEditTable.value.trim(), tpEditRows.value);
    message.success('表权限已保存（仅保存在平台库，不回写 ERP）');
    tpEditOpen.value = false;
    await loadTablePermissions();
  } catch (error) {
    message.error(`表权限保存失败：${(error as Error).message}`);
  } finally {
    tpSaving.value = false;
  }
};

const removeTpRule = async (record: TablePermission) => {
  if (!record.id) return;
  try {
    await tablePermissionApi.remove(record.id);
    message.success('已删除该规则');
    await loadTablePermissions();
  } catch (error) {
    message.error(`删除失败：${(error as Error).message}`);
  }
};

const syncMessage = (title: string, result: any) => {
  const parts = [
    `表规则 ${result.tables ?? 0}（新增 ${result.tableAdded ?? 0}，更新 ${result.tableUpdated ?? 0}，删除 ${result.tableRemoved ?? 0}）`,
    `字段规则 ${result.fields ?? 0}`,
  ];
  if (result.pendingOperationCount) {
    parts.push(`待确认操作代号 ${result.pendingOperationCount} 个`);
  }
  message.success(`${title}：${parts.join('，')}`);
  if (result.note) message.info(result.note);
};

const syncKingdee = async () => {
  tpSyncing.value = true;
  try {
    const result = await tablePermissionApi.syncKingdee();
    syncMessage('金蝶权限已同步', result);
    await loadTablePermissions();
  } catch (error) {
    message.error(`金蝶权限同步失败：${(error as Error).message}`);
  } finally {
    tpSyncing.value = false;
  }
};

const syncGaoge = async () => {
  tpSyncing.value = true;
  try {
    const result = await tablePermissionApi.syncGaoge();
    syncMessage('高格/MES 权限已同步', result);
    await loadTablePermissions();
  } catch (error) {
    message.error(`高格权限同步失败：${(error as Error).message}`);
  } finally {
    tpSyncing.value = false;
  }
};

const openProfile = () => {
  tpProfileOpen.value = true;
  if (!tpProfileConnection.value) {
    const matched = fpConnections.value.find((item) => item.database === tpDatabase.value);
    tpProfileConnection.value = matched?.id || fpConnections.value[0]?.id || '';
  }
};

const detectProfile = async () => {
  if (!tpProfileConnection.value) {
    message.warning('请先选择连接');
    return;
  }
  tpDetecting.value = true;
  try {
    const result = await permissionProfileApi.detect(tpProfileConnection.value);
    tpFindings.value = result.findings || [];
    tpDetectNote.value = result.message || result.note || '';
    tpBrand.value = result.brand || '';
    tpProfileDatabase.value = result.database || '';
    tpProfileMapping.value = result.mapping ? JSON.stringify(result.mapping, null, 2) : '';
  } catch (error) {
    message.error(`权限来源探测失败：${(error as Error).message}`);
  } finally {
    tpDetecting.value = false;
  }
};

const confirmProfile = async () => {
  if (!tpProfileMapping.value.trim()) return;
  let parsed: Record<string, unknown>;
  try {
    parsed = JSON.parse(tpProfileMapping.value);
  } catch {
    message.error('模板不是合法 JSON');
    return;
  }
  tpProfileSaving.value = true;
  try {
    await permissionProfileApi.save({
      brand: tpBrand.value || String(parsed.brand || 'GAOGE'),
      databaseName: tpProfileDatabase.value || String(parsed.database || ''),
      connectionId: tpProfileConnection.value,
      status: 'CONFIRMED',
      confidence: 1,
      mappingJson: JSON.stringify(parsed),
      note: '人工确认',
    });
    message.success('模板已保存并确认，再次同步即按该模板读取');
  } catch (error) {
    message.error(`模板保存失败：${(error as Error).message}`);
  } finally {
    tpProfileSaving.value = false;
  }
};

const checkIdentity = async () => {
  if (!tpIdentityInput.value.trim()) return;
  try {
    const result = await tablePermissionApi.identity(tpIdentityInput.value.trim());
    const roles = result.roles?.length ? result.roles.join('、') : '无角色（最宽权限）';
    tpIdentityText.value = `代码 ${result.codes?.join(' / ') || '-'} · 角色 ${roles}`;
  } catch (error) {
    message.error(`身份解析失败：${(error as Error).message}`);
  }
};

watch(tpPage, () => void loadTablePermissions());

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

<style scoped>
/* spec168：系统管理 → 字段权限 */
.lp-fieldPerm {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-top: 12px;
  min-height: 0;
}

.lp-fieldPermBar {
  display: flex;
  align-items: center;
  gap: 10px;
  flex-wrap: wrap;
}

.lp-fieldPermHint {
  font-size: 12px;
  color: rgba(26, 26, 26, 0.45);
  line-height: 1.6;
}

.lp-fieldPermBody {
  display: flex;
  gap: 12px;
  min-height: 0;
  flex: 1;
}

.lp-fieldPermSide {
  width: 280px;
  flex: 0 0 280px;
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px;
  border: 1px solid #f0f0f0;
  border-radius: 8px;
  background: #fafbfc;
}

.lp-fieldPermTables {
  margin-top: 4px;
  display: flex;
  flex-direction: column;
  gap: 2px;
  max-height: calc(100vh - 430px);
  overflow: auto;
}

.lp-fieldPermMain {
  flex: 1;
  min-width: 0;
}

.lp-muted {
  color: rgba(26, 26, 26, 0.35);
}
</style>
