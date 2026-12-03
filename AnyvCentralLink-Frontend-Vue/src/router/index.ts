import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router';
import AppShell from '../layout/AppShell.vue';
import LoginPage from '../pages/LoginPage.vue';
import MigratingPage from '../pages/MigratingPage.vue';
import { ruoyiRoutes } from '../ruoyi/routes';
import { ensureRuntimeToken, runtimeUserName } from '../runtimeToken';

/**
 * spec110：页面全部按需加载。
 * 之前 43 个页面静态 import 打进同一个 chunk，首屏要下载 5MB 的 JS；
 * 改成动态 import 后，首屏只加载框架 + 当前页面，其余页面用到时再拉。
 */
const OverviewPage = () => import('../pages/Settings/OverviewPage.vue');
const ConfigsPage = () => import('../pages/Settings/ConfigsPage.vue');
const NoticesPage = () => import('../pages/Settings/NoticesPage.vue');
const JobsPage = () => import('../pages/Settings/JobsPage.vue');
const MenusPage = () => import('../pages/Settings/MenusPage.vue');
const DictsPage = () => import('../pages/Settings/DictsPage.vue');
const CodegenPage = () => import('../pages/Settings/CodegenPage.vue');
const LoginLogsPage = () => import('../pages/Settings/LoginLogsPage.vue');
const AuditLogsPage = () => import('../pages/Settings/AuditLogsPage.vue');
const OnlineUsersPage = () => import('../pages/Settings/OnlineUsersPage.vue');
const RecycleBinPage = () => import('../pages/Settings/RecycleBinPage.vue');
const RunsPage = () => import('../pages/Smds/RunsPage.vue');
const UsersPage = () => import('../pages/Settings/UsersPage.vue');
const PermissionsPage = () => import('../pages/Settings/PermissionsPage.vue');
const OrganizationPage = () => import('../pages/Settings/OrganizationPage.vue');
const DataConnectionsPage = () => import('../pages/Settings/DataConnectionsPage.vue');
const EnterpriseDataPage = () => import('../pages/DataCenter/EnterpriseDataPage.vue');
const SourceDataPage = () => import('../pages/DataCenter/SourceDataPage.vue');
const CustomDataPage = () => import('../pages/DataCenter/CustomDataPage.vue');
const SyncLogPage = () => import('../pages/DataCenter/SyncLogPage.vue');
const AppPublishManagePage = () => import('../pages/AppPublish/AppPublishManagePage.vue');
const AppDownloadManagePage = () => import('../pages/AppPublish/AppDownloadManagePage.vue');
const McpManagePage = () => import('../pages/Mcp/McpManagePage.vue');
const ConnectModulePage = () => import('../pages/McpConnect/ConnectModulePage.vue');
const ConnectBridgePage = () => import('../csharp/views/connect/bridge/index.vue');
const ConnectBridgeConfigPage = () => import('../csharp/views/connect/bridge/config.vue');
const ConnectBridgeSqlConfigPage = () => import('../csharp/views/connect/bridge/sqlConfig.vue');
const ConnectMcpConfigPage = () => import('../csharp/views/connect/bridge/mcpConfig.vue');
const ConnectKingdeeSdkConfigPage = () => import('../csharp/views/connect/bridge/kingdeeSDKConfig.vue');
const ConnectScriptConfigPage = () => import('../csharp/views/connect/bridge/scriptConfig.vue');
const ConnectBridgeStreamConfigPage = () => import('../csharp/views/connect/bridge/streamConfig.vue');
const ConnectSqlConnectionPage = () => import('../csharp/views/connect/sqlConnection/index.vue');
const ConnectJobsPage = () => import('../csharp/views/connect/jobs/index.vue');
const ConnectJobConfigPage = () => import('../csharp/views/connect/jobs/config.vue');
const ConnectJobSqlConfigPage = () => import('../csharp/views/connect/jobs/sqlConfig.vue');
const ConnectStreamPage = () => import('../csharp/views/connect/stream/index.vue');
const ConnectStreamConfigPage = () => import('../csharp/views/connect/stream/config.vue');
const ConnectPropertiesPage = () => import('../csharp/views/connect/globalProperties/index.vue');
const ConnectPlatformPage = () => import('../csharp/views/connect/platform/index.vue');
const ConnectOaEtlPage = () => import('../csharp/views/connect/oaEtl/index.vue');

/**
 * 路由与 React 版 App.tsx 一一对应（spec50：只换技术栈，不改路由与页面样式）。
 * 页面迁移期间，尚未迁移的页面先用统一的占位页，迁移完成一个替换一个。
 */
const page = () => MigratingPage;

const redirects: [string, string][] = [
  ['/dataspace', '/dataspace/data-center/enterprise-data'],
  ['/dataspace/enterprise-data', '/dataspace/data-center/enterprise-data'],
  ['/dataspace/smds-lite', '/dataspace/smds-lite/runs'],
  ['/dataspace/runs', '/dataspace/smds-lite/runs'],
  ['/settings', '/settings/overview'],
  ['/settings/users/authorized', '/settings/users'],
  ['/settings/users/departments', '/settings/users'],
  ['/settings/users/roles', '/settings/users'],
  ['/settings/roles', '/settings/users'],
  ['/settings/logs', '/settings/logs/login'],
  ['/settings/departments', '/settings/users'],
  ['/settings/posts', '/settings/users'],
  ['/settings/grants', '/settings/users'],
  ['/app-publish', '/app-publish-manage'],
  ['/app-download', '/app-download-manage'],
  ['/workspace', '/dataspace/data-center/enterprise-data'],
  ['/portal', '/dataspace/data-center/enterprise-data'],
];

const children: RouteRecordRaw[] = [
  { path: '', redirect: '/dataspace/data-center/enterprise-data' },

  { path: 'mcp-connect', redirect: '/mcp-connect/bridges' },
  // C# 沃维平台子页面已搬运进本工程（src/csharp），不再走 iframe 内嵌
  { path: 'mcp-connect/bridges', component: ConnectBridgePage },
  { path: 'mcp-connect/bridgeConfig', component: ConnectBridgeConfigPage },
  { path: 'mcp-connect/sqlConfig', component: ConnectBridgeSqlConfigPage },
  { path: 'mcp-connect/mcpConfig', component: ConnectMcpConfigPage },
  { path: 'mcp-connect/kingdeeSDKConfig', component: ConnectKingdeeSdkConfigPage },
  { path: 'mcp-connect/scriptConfig', component: ConnectScriptConfigPage },
  { path: 'mcp-connect/bridgeStreamConfig', component: ConnectBridgeStreamConfigPage },
  { path: 'mcp-connect/connections', component: ConnectSqlConnectionPage },
  { path: 'mcp-connect/jobs', component: ConnectJobsPage },
  { path: 'mcp-connect/jobsConfig', component: ConnectJobConfigPage },
  { path: 'mcp-connect/jobSqlConfig', component: ConnectJobSqlConfigPage },
  { path: 'mcp-connect/streams', component: ConnectStreamPage },
  { path: 'mcp-connect/stream', redirect: '/mcp-connect/streams' },
  { path: 'mcp-connect/streamConfig', component: ConnectStreamConfigPage },
  { path: 'mcp-connect/properties', component: ConnectPropertiesPage },
  { path: 'mcp-connect/platform', component: ConnectPlatformPage },
  { path: 'mcp-connect/oa-etl', component: ConnectOaEtlPage },
  { path: 'mcp-connect/dict', redirect: '/settings/dicts' },
  { path: 'mcp-connect/triggers', component: ConnectModulePage },
  { path: 'mcp-connect/bots', component: ConnectModulePage },

  { path: 'mcp-manage', redirect: '/mcp-manage/tools' },
  { path: 'mcp-manage/tools', component: McpManagePage },
  { path: 'mcp-manage/logs', component: McpManagePage },
  { path: 'mcp-manage/suggestions', component: McpManagePage },
  { path: 'mcp-manage/settings', component: McpManagePage },

  { path: 'app-publish-manage', component: AppPublishManagePage },
  { path: 'app-download-manage', component: AppDownloadManagePage },

  { path: 'dataspace/data-center/enterprise-data', component: EnterpriseDataPage },
  { path: 'dataspace/data-center/source-data', component: SourceDataPage },
  { path: 'dataspace/data-center/custom-data', component: CustomDataPage },
  { path: 'dataspace/data-center/sync-logs', component: SyncLogPage },
  { path: 'dataspace/smds-lite/runs', component: RunsPage },

  { path: 'settings/overview', component: OverviewPage },
  { path: 'settings/users', component: UsersPage },
  { path: 'settings/permissions', component: PermissionsPage },
  { path: 'settings/organization', component: OrganizationPage },
  { path: 'settings/data-connections', component: DataConnectionsPage },
  { path: 'settings/dicts', component: DictsPage },
  { path: 'settings/configs', component: ConfigsPage },
  { path: 'settings/notices', component: NoticesPage },
  { path: 'settings/jobs', component: JobsPage },
  { path: 'settings/menus', component: MenusPage },
  { path: 'settings/codegen', component: CodegenPage },
  { path: 'settings/logs/login', component: LoginLogsPage },
  { path: 'settings/logs/audit', component: AuditLogsPage },
  { path: 'settings/online-users', component: OnlineUsersPage },
  { path: 'settings/recycle-bin', component: RecycleBinPage },

  // 若依内容子页面（只搬页面，不带若依登录页与布局外壳）
  ...ruoyiRoutes,

  ...redirects.map(([from, to]) => ({ path: from.replace(/^\//, ''), redirect: to })),
  { path: ':pathMatch(.*)*', component: MigratingPage, meta: { title: '页面不存在' } },
];

const routes: RouteRecordRaw[] = [
  { path: '/login', name: 'login', component: LoginPage, meta: { public: true } },
  { path: '/', component: AppShell, children },
];

const router = createRouter({
  history: createWebHistory('/'),
  routes,
});

/** 登录守卫：与 React 版 RequireAuth 一致，没有 token 一律回登录页。 */
router.beforeEach(async (to) => {
  if (to.meta.public) return true;
  // spec110/S462：URL 带 UserName 直连平台时，先用 ApiKey 换一份签名 JWT
  if (!localStorage.getItem('anyvcentrallink-token') && runtimeUserName()) {
    await ensureRuntimeToken();
  }
  const token = localStorage.getItem('anyvcentrallink-token');
  if (!token) {
    const query: Record<string, string> = { from: to.fullPath };
    if (runtimeUserName()) query.runtime = '1';
    return { path: '/login', query };
  }
  return true;
});

export default router;
