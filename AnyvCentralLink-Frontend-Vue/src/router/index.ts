import { createRouter, createWebHistory, type RouteRecordRaw } from 'vue-router';
import AppShell from '../layout/AppShell.vue';
import LoginPage from '../pages/LoginPage.vue';
import LegacyEmbedPage from '../pages/LegacyEmbedPage.vue';
import MigratingPage from '../pages/MigratingPage.vue';
import OverviewPage from '../pages/Settings/OverviewPage.vue';
import ConfigsPage from '../pages/Settings/ConfigsPage.vue';
import NoticesPage from '../pages/Settings/NoticesPage.vue';
import JobsPage from '../pages/Settings/JobsPage.vue';
import MenusPage from '../pages/Settings/MenusPage.vue';
import DictsPage from '../pages/Settings/DictsPage.vue';
import CodegenPage from '../pages/Settings/CodegenPage.vue';
import LoginLogsPage from '../pages/Settings/LoginLogsPage.vue';
import AuditLogsPage from '../pages/Settings/AuditLogsPage.vue';
import OnlineUsersPage from '../pages/Settings/OnlineUsersPage.vue';
import RecycleBinPage from '../pages/Settings/RecycleBinPage.vue';
import RunsPage from '../pages/Smds/RunsPage.vue';
import UsersPage from '../pages/Settings/UsersPage.vue';
import PermissionsPage from '../pages/Settings/PermissionsPage.vue';
import OrganizationPage from '../pages/Settings/OrganizationPage.vue';
import DataConnectionsPage from '../pages/Settings/DataConnectionsPage.vue';
import EnterpriseDataPage from '../pages/DataCenter/EnterpriseDataPage.vue';
import SourceDataPage from '../pages/DataCenter/SourceDataPage.vue';
import CustomDataPage from '../pages/DataCenter/CustomDataPage.vue';
import AppPublishManagePage from '../pages/AppPublish/AppPublishManagePage.vue';
import AppDownloadManagePage from '../pages/AppPublish/AppDownloadManagePage.vue';
import McpManagePage from '../pages/Mcp/McpManagePage.vue';
import ConnectModulePage from '../pages/McpConnect/ConnectModulePage.vue';
import ConnectBridgePage from '../csharp/views/connect/bridge/index.vue';
import ConnectBridgeConfigPage from '../csharp/views/connect/bridge/config.vue';
import ConnectBridgeSqlConfigPage from '../csharp/views/connect/bridge/sqlConfig.vue';
import ConnectMcpConfigPage from '../csharp/views/connect/bridge/mcpConfig.vue';
import ConnectKingdeeSdkConfigPage from '../csharp/views/connect/bridge/kingdeeSDKConfig.vue';
import ConnectScriptConfigPage from '../csharp/views/connect/bridge/scriptConfig.vue';
import ConnectBridgeStreamConfigPage from '../csharp/views/connect/bridge/streamConfig.vue';
import ConnectSqlConnectionPage from '../csharp/views/connect/sqlConnection/index.vue';
import ConnectJobsPage from '../csharp/views/connect/jobs/index.vue';
import ConnectJobConfigPage from '../csharp/views/connect/jobs/config.vue';
import ConnectJobSqlConfigPage from '../csharp/views/connect/jobs/sqlConfig.vue';
import ConnectStreamPage from '../csharp/views/connect/stream/index.vue';
import ConnectStreamConfigPage from '../csharp/views/connect/stream/config.vue';
import ConnectPropertiesPage from '../csharp/views/connect/globalProperties/index.vue';
import ConnectPlatformPage from '../csharp/views/connect/platform/index.vue';
import ConnectOaEtlPage from '../csharp/views/connect/oaEtl/index.vue';
import { ruoyiRoutes } from '../ruoyi/routes';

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
router.beforeEach((to) => {
  if (to.meta.public) return true;
  const token = localStorage.getItem('anyvcentrallink-token');
  if (!token) {
    return { path: '/login', query: { from: to.fullPath } };
  }
  return true;
});

export default router;
