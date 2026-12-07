/** 后端 AnyvCentralLink 服务接口封装（单端口 4888 部署，开发态由 vite 代理 /api）。 */

import { readToken } from '../utils/tokenStorage';

export interface PageResult<T> {
  list: T[];
  total: number;
}

async function errorMessage(response: Response): Promise<string> {
  try {
    const data = await response.json();
    return data.detail || data.message || data.error || `${response.status}`;
  } catch {
    return `${response.status} ${response.statusText}`;
  }
}

async function request<T>(url: string, init?: RequestInit): Promise<T> {
  const token = readToken();
  const response = await fetch(url, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...(init?.headers || {}),
    },
  });
  if (!response.ok) {
    throw new Error(await errorMessage(response));
  }
  if (response.status === 204) {
    return undefined as T;
  }
  const text = await response.text();
  if (!text) {
    return undefined as T;
  }
  const contentType = response.headers.get('content-type') || '';
  if (contentType.includes('application/json')) {
    return JSON.parse(text) as T;
  }
  return text as unknown as T;
}

const get = <T>(url: string) => request<T>(url);
const post = <T>(url: string, body?: unknown) =>
  request<T>(url, { method: 'POST', body: body === undefined ? undefined : JSON.stringify(body) });
const put = <T>(url: string, body?: unknown) =>
  request<T>(url, { method: 'PUT', body: body === undefined ? undefined : JSON.stringify(body) });
const del = <T>(url: string) => request<T>(url, { method: 'DELETE' });

/** 文件上传（multipart/form-data），用于 Excel 数据表导入。 */
async function upload<T>(url: string, form: FormData): Promise<T> {
  const token = readToken();
  const response = await fetch(url, {
    method: 'POST',
    body: form,
    headers: token ? { Authorization: `Bearer ${token}` } : undefined,
  });
  if (!response.ok) {
    throw new Error(await errorMessage(response));
  }
  const text = await response.text();
  return (text ? JSON.parse(text) : undefined) as T;
}

const qs = (params: Record<string, string | number | undefined | null>) => {
  const search = new URLSearchParams();
  Object.entries(params).forEach(([key, value]) => {
    if (value !== undefined && value !== null && `${value}` !== '') {
      search.set(key, String(value));
    }
  });
  const text = search.toString();
  return text ? `?${text}` : '';
};

/* ------------------------------ 类型 ------------------------------ */

export interface PklColumn {
  name: string;
  type?: string;
}

export interface AppItem {
  id: string;
  name: string;
  code: string;
  description: string;
  routeName: string;
  /** spec181：来源数据库记住连接ID，展示用 connectionName（连接改名自动跟着变）。 */
  connectionId?: string;
  connectionName?: string;
  databaseName: string;
  folder?: string;
  htmlContent: string;
  /** 应用配置清单（资源/字段/动作/数据范围/查询） */
  manifestJson?: string;
  previewRows: number;
  status: 'draft' | 'published' | 'offline' | string;
  owner: string;
  createdAt: string;
  updatedAt: string;
  publishedAt?: string | null;
  publishUrl?: string;
  apiKey?: string;
  apiKeyUpdatedAt?: string;
}

export interface AppFieldPermission {
  id?: string;
  appId?: string;
  tableName?: string;
  fieldName: string;
  allowedRoles?: string;
  note?: string;
  updatedAt?: string;
}

export interface DataSourceTable {
  id: string;
  connectionId: string;
  connectionName: string;
  databaseName: string;
  schemaName: string;
  tableName: string;
  displayName: string;
  /** 展示名：数据库连接名称 + 字典别名（后端计算） */
  aliasName?: string;
  folder: string;
  pklPath: string;
  fieldCount: number;
  rowCount: number;
  syncMode: string;
  syncStatus: 'pending' | 'running' | 'success' | 'failed' | string;
  lastSyncAt?: string;
  lastError?: string;
  pkField?: string;
  cdcEnabled?: boolean;
  cdcCaptureInstance?: string;
  cdcFromLsn?: string;
  syncState?: string;
  watermark?: string;
  owner: string;
  createdAt: string;
  updatedAt: string;
}

export interface DatabaseFolder {
  database: string;
  connectionId: string;
  connectionName: string;
  type: string;
  tableCount: number;
}

export interface DataSourceFolderItem {
  id: string;
  databaseName: string;
  path: string;
  createdAt?: string;
}

export interface SourceTableOption {
  schema: string;
  table: string;
}

/** 库表元数据 / ER 关系图 */
export interface SchemaGraphColumn {
  name: string;
  type: string;
  pk: boolean;
  nullable: boolean;
  chineseName: string;
}

export interface SchemaGraphNode {
  schema: string;
  table: string;
  key: string;
  alias?: string;
  connectionName?: string;
  columns: SchemaGraphColumn[];
}

export interface SchemaGraphEdge {
  name: string;
  from: string;
  fromColumn: string;
  to: string;
  toColumn: string;
}

export interface SchemaGraphResult {
  database: string;
  nodes: SchemaGraphNode[];
  edges: SchemaGraphEdge[];
  truncated: boolean;
  syncedAt: string;
}

/** 单表关系网络：以一张表为中心，含它引用了谁、谁引用了它。 */
export interface SchemaRelationRef {
  column: string;
  toTable: string;
  toAlias: string;
  toColumn: string;
  inferred: boolean;
}

export interface SchemaRelationChild {
  table: string;
  alias: string;
  column: string;
  toColumn: string;
  inferred: boolean;
}

export interface SchemaRelationResult {
  database: string;
  focus: string;
  depth: number;
  source: string;
  nodes: SchemaGraphNode[];
  edges: SchemaGraphEdge[];
  references: SchemaRelationRef[];
  referencedBy: SchemaRelationChild[];
  lookups: Record<string, string>;
  truncated: boolean;
  message?: string;
}

export interface SchemaSyncResult {
  database: string;
  connectionName: string;
  tables: number;
  columns: number;
  relations: number;
  added: number;
  updated: number;
  syncedAt: string;
}

export interface PklPreview {
  columns: PklColumn[];
  rows: Record<string, unknown>[];
  total: number;
  missing: boolean;
  /** 字段字典别名：fieldName → 中文名 */
  aliases?: Record<string, string>;
}

export interface SyncJobItem {
  id: string;
  tableId: string;
  jobType: string;
  status: string;
  rowsAffected: number;
  startAt: string;
  endAt?: string;
  message?: string;
}

export interface SyncLogItem extends SyncJobItem {
  tableName: string;
  displayName: string;
  connectionName: string;
  databaseName: string;
  folder?: string;
  tableKind?: 'source' | 'custom';
  customTableId?: string;
}

export interface DictionaryItem {
  id?: string;
  tableId?: string;
  databaseName?: string;
  tableName?: string;
  fieldName: string;
  chineseName: string;
  dataType?: string;
  description?: string;
  updatedAt?: string;
}

export interface FieldPermission {
  id?: string;
  databaseName?: string;
  tableName?: string;
  fieldName: string;
  allowedRoles?: string;
  note?: string;
  updatedAt?: string;
}

export interface McpTool {
  id: string;
  name: string;
  toolName: string;
  description: string;
  folder?: string;
  inputSchema: string;
  outputDesc?: string;
  scriptContent?: string;
  scriptLanguage?: string;
  scriptPath?: string;
  toolType: 'python' | 'system' | string;
  status: 'draft' | 'published' | 'offline' | string;
  systemTool?: boolean;
  permanent?: boolean;
  version: string;
  previewRows?: number;
  cellMaxChars?: number;
  timeoutSeconds?: number;
  sessionTtlMinutes?: number;
  selfEvolution?: boolean;
  owner: string;
  createdAt: string;
  updatedAt: string;
  publishedAt?: string | null;
  endpoint?: string;
}

export interface McpCallLog {
  id: string;
  toolName: string;
  status: string;
  paramsJson?: string;
  userName?: string;
  name?: string;
  message?: string;
  costMs?: number;
  createdAt: string;
}

export interface McpSuggestion {
  /** 技能名 -> 数据表映射（自升级沉淀） */
  skillName: string;
  database: string;
  table: string;
  source: string;
  reason: string;
  hitCount: number;
  updatedAt: string;
}

export interface SystemSetting {
  key: string;
  value: string;
  description: string;
  updatedAt: string;
}

export interface ConnectionItem {
  id: string;
  name: string;
  type: string;
  host: string;
  port: string;
  database: string;
  username: string;
  category?: string;
  configJson?: string;
  syncMode?: string;
  pubsubType?: string;
  syncOptions?: string;
  /** 允许的 SQL 类型：SELECT 固定开启，INSERT/UPDATE/DELETE 按连接勾选 */
  sqlTypes?: string;
  /** 账套编码 / 名称：同公司多账套（金华亚虎、罗赛特、泰国亚虎）靠它区分 */
  accountSetCode?: string;
  accountSetName?: string;
  status: string;
  creator: string;
  updatedAt: string;
  password?: string;
  /** 后端只回传掩码，不返回明文 */
  passwordMask?: string;
}

export interface SyncTestResult {
  ok: boolean;
  mode: string;
  message: string;
}

export interface PageRouteItem {
  key: string;
  label: string;
  routeType: 'nav' | 'group' | 'page' | string;
  path: string;
  parentKey?: string | null;
  sortOrder: number;
  visible: boolean;
  locked: boolean;
  permissionKey?: string | null;
  updatedAt: string;
}

export interface RoleItem {
  id: string;
  name: string;
  code?: string;
  description?: string;
  memberCount?: number;
  permissionCount?: number;
  builtin?: boolean;
  updatedAt?: string;
}

export interface UserItem {
  id: number;
  username: string;
  realname: string;
  mobile: string;
  email: string;
  department: string;
  roles: string[];
  /** spec177：管理员标记，拥有全部权限，不占用角色。 */
  admin?: boolean;
  status: string;
  lastLogin: string;
  createdAt: string;
}

export interface DepartmentItem {
  id: string;
  name: string;
  parentId?: string | null;
  leader?: string;
  memberCount?: number;
  createdAt?: string;
}

export interface LoginLogItem {
  id: string;
  time: string;
  user: string;
  account: string;
  ip: string;
  location: string;
  device: string;
  result: string;
  message?: string;
  realName?: string;
  loginType?: string;
  exitTime?: string;
}

export interface AuditLogItem {
  id: string;
  time: string;
  user: string;
  module: string;
  action: string;
  target: string;
  result: string;
  duration?: number;
  detail?: string;
  orgName?: string;
}

export interface RecycleItem {
  id: string;
  name: string;
  type: string;
  origin: string;
  deletedBy: string;
  deletedAt: string;
  expireDays: number;
  creator: string;
  path: string;
}

export interface PublishRecordItem {
  id: string;
  name: string;
  type: string;
  version: string;
  applicant: string;
  department: string;
  status: string;
  applyAt: string;
  publishedAt?: string;
  description?: string;
}

export interface AppAuthItem {
  id: string;
  appName: string;
  appId: string;
  scope: string;
  grantedBy: string;
  grantedAt: string;
  status: string;
}

export interface DataTableItem {
  id: string;
  name: string;
  code: string;
  folder: string;
  description?: string;
  fieldCount: number;
  rowCount: number;
  owner: string;
  updatedAt: string;
  createdAt: string;
  status: string;
  dataType: string;
  location?: string;
  updateMode?: string;
  creatorLabel?: string;
  connectionId?: string;
  tableName?: string;
  schemaName?: string;
  sqlText?: string;
  storagePath?: string;
}

/** 企业数据（SQL / EXCEL 数据表）真实数据预览 */
export interface TablePreview {
  columns: { name: string; alias: string; type: string }[];
  rows: Record<string, unknown>[];
  total: number;
  missing?: boolean;
  message?: string;
}

/** Excel 导入结果：文件已落到服务端，保存数据表时带上 storagePath 即可 */
export interface ExcelImportResult {
  storagePath: string;
  name: string;
  columns: { name: string; alias: string; type: string }[];
  rows: Record<string, unknown>[];
  total: number;
}

export interface DataFolderItem {
  id: string;
  path: string;
  createdAt?: string;
}

export interface PermissionNode {
  key: string;
  name: string;
  code: string;
  children?: PermissionNode[];
}

export interface OverviewTodo {
  title: string;
  count: number;
  path: string;
}

export interface OverviewStats {
  users: number;
  activeUsers: number;
  pendingUsers: number;
  roles: number;
  tables: number;
  connections: number;
  published: number;
  pendingPublish: number;
  mcpOnline: number;
  failedSync: number;
  todos: OverviewTodo[];
  recentAudits?: AuditLogItem[];
  [key: string]: unknown;
}

/* ------------------------------ 应用管理 ------------------------------ */

export interface FolderItem {
  id: string;
  path: string;
  createdAt?: string;
}

export const appApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; status?: string; folder?: string }) =>
    get<PageResult<AppItem>>(`/api/apps${qs(params)}`),
  get: (id: string) => get<AppItem>(`/api/apps/${id}`),
  create: (body: Partial<AppItem>) => post<AppItem>('/api/apps', body),
  update: (id: string, body: Partial<AppItem>) => put<AppItem>(`/api/apps/${id}`, body),
  remove: (id: string) => del<void>(`/api/apps/${id}`),
  publish: (id: string) => post<AppItem>(`/api/apps/${id}/publish`),
  unpublish: (id: string) => post<AppItem>(`/api/apps/${id}/unpublish`),
  databases: () => get<string[]>('/api/apps/databases'),
  /** spec181：来源数据库下拉数据（连接ID + 连接名称） */
  connections: () => get<{ id: string; name: string; database: string }[]>('/api/apps/connections'),
  tables: (database: string) => get<string[]>(`/api/apps/databases/${encodeURIComponent(database)}/tables`),
  tableColumns: (database: string, table: string) =>
    get<{ columns: PklColumn[]; total: number; missing: boolean }>(
      `/api/apps/table-columns${qs({ database, table })}`,
    ),
  fieldPermissions: (id: string) => get<AppFieldPermission[]>(`/api/apps/${id}/field-permissions`),
  saveFieldPermissions: (id: string, items: AppFieldPermission[]) =>
    post<AppFieldPermission[]>(`/api/apps/${id}/field-permissions`, items),
  preview: (body: { appId?: string; name?: string; databaseName?: string; htmlContent?: string; previewRows?: number }) =>
    post<string>('/api/apps/preview', body),
  templateUrl: '/api/apps/template',
};

/** 应用配置与 AI 页面生成（与 MCP 工具 app_page_builder 共用同一套后端逻辑） */
export const appConfigApi = {
  get: (id: string) =>
    get<{
      manifest: Record<string, unknown>;
      tables: { id: string; name: string; description?: string; fields: { name: string; label: string; type: string }[] }[];
      placeholders: { group: string; items: string[] }[];
      actions: string[];
    }>(`/api/apps/${id}/config`),
  save: (id: string, manifest: unknown) =>
    put<{ ok: boolean; manifest: unknown }>(`/api/apps/${id}/config`, { manifest: JSON.stringify(manifest) }),
  context: (id: string, resourceKey?: string) =>
    get<Record<string, any>>(`/api/apps/${id}/page/context${qs({ resourceKey })}`),
  validate: (id: string, html: string, resourceKey?: string) =>
    post<{ errors: string[]; warnings: string[]; usedPlaceholders: string[]; usedPermissions: string[]; placeholderCoverage: string }>(
      `/api/apps/${id}/page/validate`,
      { html, resourceKey },
    ),
  build: (id: string, html: string, resourceKey?: string, keepPreviewData = false) =>
    post<{ html?: string; errors: string[]; warnings: string[]; usedPlaceholders: string[]; usedPermissions: string[]; placeholderCoverage: string }>(
      `/api/apps/${id}/page/build`,
      { html, resourceKey, keepPreviewData },
    ),
};

/* ------------------------------ 应用下载管理 ------------------------------ */

export interface AppDownloadItem {
  id: string;
  name: string;
  kind: 'pc' | 'phone' | string;
  scope: 'lan' | 'wan' | string;
  version?: string;
  description?: string;
  url?: string;
  fileName?: string;
  fileSize?: number;
  status: 'draft' | 'published' | 'offline' | string;
  owner?: string;
  createdAt?: string;
  updatedAt?: string;
  publishedAt?: string | null;
  downloadUrl?: string;
}

export interface DownloadPortalConfig {
  title: string;
  showScope: 'lan' | 'all' | string;
  items: AppDownloadItem[];
}

export interface PlatformAdminItem {
  username: string;
  createdBy?: string;
  createdAt?: string;
  builtin?: boolean;
}

export const appDownloadApi = {
  list: (params: {
    page?: number;
    pageSize?: number;
    keyword?: string;
    kind?: string;
    scope?: string;
    status?: string;
  }) => get<PageResult<AppDownloadItem>>(`/api/app-downloads${qs(params)}`),
  get: (id: string) => get<AppDownloadItem>(`/api/app-downloads/${id}`),
  create: (body: Partial<AppDownloadItem>, userName?: string) =>
    post<AppDownloadItem>(`/api/app-downloads${qs({ UserName: userName })}`, body),
  update: (id: string, body: Partial<AppDownloadItem>, userName?: string, password?: string) =>
    put<AppDownloadItem>(`/api/app-downloads/${id}${qs({ UserName: userName, password })}`, body),
  remove: (id: string, userName?: string) =>
    del<void>(`/api/app-downloads/${id}${qs({ UserName: userName })}`),
  publish: (id: string, userName?: string) =>
    post<AppDownloadItem>(`/api/app-downloads/${id}/publish${qs({ UserName: userName })}`),
  unpublish: (id: string, userName?: string) =>
    post<AppDownloadItem>(`/api/app-downloads/${id}/unpublish${qs({ UserName: userName })}`),
  removeFile: (id: string, userName?: string) =>
    del<AppDownloadItem>(`/api/app-downloads/${id}/file${qs({ UserName: userName })}`),
  upload: async (id: string, file: File, userName?: string): Promise<AppDownloadItem> => {
    const form = new FormData();
    form.append('file', file);
    const response = await fetch(`/api/app-downloads/${id}/file${qs({ UserName: userName })}`, {
      method: 'POST',
      body: form,
    });
    if (!response.ok) {
      throw new Error(await errorMessage(response));
    }
    return (await response.json()) as AppDownloadItem;
  },
  portal: () => get<DownloadPortalConfig>('/api/app-downloads/portal'),
  savePortal: (body: { title: string; showScope: string }, userName?: string) =>
    put<DownloadPortalConfig>(`/api/app-downloads/portal${qs({ UserName: userName })}`, body),
  portalUrl: '/download',
};

export const platformAdminApi = {
  check: (userName?: string) =>
    get<{ userName: string; admin: boolean }>(`/api/platform-admins/check${qs({ UserName: userName })}`),
  list: (userName?: string) => get<PlatformAdminItem[]>(`/api/platform-admins${qs({ UserName: userName })}`),
  add: (target: string, userName?: string) =>
    post<PlatformAdminItem[]>(`/api/platform-admins${qs({ UserName: userName })}`, { userName: target }),
  remove: (target: string, userName?: string) =>
    del<PlatformAdminItem[]>(`/api/platform-admins/${encodeURIComponent(target)}${qs({ UserName: userName })}`),
};


/* ------------------------------ 数据源数据 ------------------------------ */

export const dataSourceApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; database?: string; folder?: string }) =>
    get<PageResult<DataSourceTable>>(`/api/data-source-tables${qs(params)}`),
  databases: () => get<DatabaseFolder[]>('/api/data-source-tables/databases'),
  sourceTables: (connectionId: string) =>
    get<SourceTableOption[]>(`/api/data-source-tables/source-tables${qs({ connectionId })}`),
  sourceColumns: (connectionId: string, table: string, schema?: string) =>
    get<{ name: string; type: string; nullable: string }[]>(
      `/api/data-source-tables/source-columns${qs({ connectionId, table, schema })}`,
    ),
  create: (body: Partial<DataSourceTable>) => post<DataSourceTable>('/api/data-source-tables', body),
  update: (id: string, body: Partial<DataSourceTable>) => put<DataSourceTable>(`/api/data-source-tables/${id}`, body),
  remove: (id: string) => del<void>(`/api/data-source-tables/${id}`),
  sync: (id: string) => post<DataSourceTable>(`/api/data-source-tables/${id}/sync`),
  incremental: (id: string) => post<DataSourceTable>(`/api/data-source-tables/${id}/incremental`),
  enableSubscription: (id: string) => post<DataSourceTable>(`/api/data-source-tables/${id}/subscription/enable`),
  disableSubscription: (id: string) => post<DataSourceTable>(`/api/data-source-tables/${id}/subscription/disable`),
  preview: (id: string, limit = 50) =>
    get<PklPreview>(`/api/data-source-tables/${id}/preview${qs({ limit })}`),
  jobs: (id: string) => get<SyncJobItem[]>(`/api/data-source-tables/${id}/jobs`),
  dictionary: (tableId: string) => get<DictionaryItem[]>(`/api/data-dictionary${qs({ tableId })}`),
  saveDictionary: (tableId: string, items: DictionaryItem[]) =>
    post<DictionaryItem[]>(`/api/data-dictionary/batch${qs({ tableId })}`, items),
  /** 连接编辑里的整库字典 */
  dictionaryStats: (connectionId: string) =>
    get<{ tables: number; fields: number }>(`/api/data-dictionary/stats${qs({ connectionId })}`),
  importDictionary: (connectionId: string, file: File) => {
    const form = new FormData();
    form.append('file', file);
    return upload<{ tables: number; fields: number }>(
      `/api/data-dictionary/import${qs({ connectionId })}`,
      form,
    );
  },
  clearDictionary: (connectionId: string) =>
    del<void>(`/api/data-dictionary/by-connection${qs({ connectionId })}`),
  fieldPermissions: (id: string) =>
    get<FieldPermission[]>(`/api/data-source-tables/${id}/field-permissions`),
  saveFieldPermissions: (id: string, items: FieldPermission[]) =>
    post<FieldPermission[]>(`/api/data-source-tables/${id}/field-permissions`, items),
  syncMetadata: (connectionId: string) =>
    post<SchemaSyncResult>(`/api/data-source-tables/metadata/sync${qs({ connectionId })}`),
  metadataGraph: (params: { database: string; keyword?: string; limit?: number }) =>
    get<SchemaGraphResult>(`/api/data-source-tables/metadata/graph${qs(params)}`),
  metadataRelations: (params: { database: string; table: string; depth?: number }) =>
    get<SchemaRelationResult>(`/api/data-source-tables/metadata/relations${qs(params)}`),
};

export const syncLogApi = {
  list: (params: { tableId?: string; status?: string; jobType?: string; keyword?: string; limit?: number }) =>
    get<SyncLogItem[]>(`/api/sync-logs${qs(params)}`),
};

export const dataSourceFolderApi = {
  list: (database?: string) =>
    get<DataSourceFolderItem[]>(`/api/data-source-folders${qs({ database })}`),
  add: (database: string, path: string) =>
    post<DataSourceFolderItem[]>('/api/data-source-folders', { database, path }),
  rename: (database: string, oldPath: string, newName: string) =>
    put<DataSourceFolderItem[]>('/api/data-source-folders/rename', { database, oldPath, newName }),
  move: (database: string, oldPath: string, targetPath: string) =>
    put<DataSourceFolderItem[]>('/api/data-source-folders/move', { database, oldPath, targetPath }),
  remove: (database: string, path: string) =>
    del<DataSourceFolderItem[]>(`/api/data-source-folders${qs({ database, path })}`),
};

/* ------------------------------ MCP ------------------------------ */

export const mcpApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; status?: string; toolType?: string; folder?: string }) =>
    get<PageResult<McpTool>>(`/api/mcp-tools${qs(params)}`),
  create: (body: Partial<McpTool>) => post<McpTool>('/api/mcp-tools', body),
  update: (id: string, body: Partial<McpTool>) => put<McpTool>(`/api/mcp-tools/${id}`, body),
  remove: (id: string) => del<void>(`/api/mcp-tools/${id}`),
  publish: (id: string) => post<McpTool>(`/api/mcp-tools/${id}/publish`),
  unpublish: (id: string) => post<McpTool>(`/api/mcp-tools/${id}/unpublish`),
  test: (id: string, params: Record<string, unknown>) => post<unknown>(`/api/mcp-tools/${id}/test`, params),
  settings: () => get<SystemSetting[]>('/api/mcp-tools/settings'),
  saveSetting: (key: string, value: string) =>
    put<SystemSetting>(`/api/mcp-tools/settings/${encodeURIComponent(key)}`, { value }),
  logs: (toolName?: string) => get<McpCallLog[]>(`/api/mcp-tools/logs${qs({ toolName })}`),
  suggestions: (toolName?: string) => get<McpSuggestion[]>(`/api/mcp-tools/suggestions${qs({ toolName })}`),
};

export const mcpFolderApi = {
  list: () => get<FolderItem[]>('/api/mcp-folders'),
  add: (path: string) => post<FolderItem[]>('/api/mcp-folders', { path }),
  rename: (oldPath: string, newName: string) => put<FolderItem[]>('/api/mcp-folders/rename', { oldPath, newName }),
  move: (oldPath: string, targetPath: string) => put<FolderItem[]>('/api/mcp-folders/move', { oldPath, targetPath }),
  remove: (path: string) => del<FolderItem[]>(`/api/mcp-folders${qs({ path })}`),
};

export const appFolderApi = {
  list: () => get<FolderItem[]>('/api/app-folders'),
  add: (path: string) => post<FolderItem[]>('/api/app-folders', { path }),
  rename: (oldPath: string, newName: string) => put<FolderItem[]>('/api/app-folders/rename', { oldPath, newName }),
  move: (oldPath: string, targetPath: string) => put<FolderItem[]>('/api/app-folders/move', { oldPath, targetPath }),
  remove: (path: string) => del<FolderItem[]>(`/api/app-folders${qs({ path })}`),
};

/* ------------------------------ 连接 / 角色 / 页面 ------------------------------ */

export const connectionApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; category?: string }) =>
    get<PageResult<ConnectionItem>>(`/api/connections${qs(params)}`),
  create: (body: Partial<ConnectionItem>) => post<ConnectionItem>('/api/connections', body),
  update: (id: string, body: Partial<ConnectionItem>) => put<ConnectionItem>(`/api/connections/${id}`, body),
  remove: (id: string) => del<void>(`/api/connections/${id}`),
  test: (id: string) => post<boolean>(`/api/connections/${id}/test`),
  /** 未保存的表单配置直测 */
  testDraft: (body: Partial<ConnectionItem>) => post<boolean>('/api/connections/test', body),
  /** 测试所选增量同步方式是否可用 */
  testSync: (body: Partial<ConnectionItem>) => post<SyncTestResult>('/api/connections/test-sync', body),
  /** 按表单配置读取服务器数据库列表 */
  databases: (body: Partial<ConnectionItem>) => post<string[]>('/api/connections/databases', body),
};

/* ------------------------------ 第三方数据连接（金蝶云星空） ------------------------------ */

export interface KingdeeConfig {
  product: string;
  serverUrl: string;
  acctId: string;
  username: string;
  appId: string;
  appSecretMask: string;
  lcid: number;
  orgNum: number;
  accountSetName?: string | null;
  database?: string | null;
}

export interface KingdeeVersion {
  code: string;
  label: string;
  supported: boolean;
  note: string;
}

export interface KingdeeForm {
  formId: string;
  name: string;
  columnCount?: number;
}

export interface KingdeeTestResult {
  ok: boolean;
  message: string;
}

export const kingdeeApi = {
  versions: () => get<KingdeeVersion[]>('/api/kingdee/versions'),
  config: (id: string) => get<KingdeeConfig>(`/api/kingdee/connections/${id}/config`),
  saveConfig: (id: string, body: Partial<KingdeeConfig> & { appSecret?: string }) =>
    put<KingdeeConfig>(`/api/kingdee/connections/${id}/config`, body),
  test: (id: string) => post<KingdeeTestResult>(`/api/kingdee/connections/${id}/test`),
  /** 拉取业务表单目录（FormId），只落元数据，不产生物理表 */
  syncForms: (id: string, maxRows?: number) =>
    post<Record<string, unknown>>(`/api/kingdee/connections/${id}/forms/sync${qs({ maxRows })}`),
  forms: (id: string, keyword?: string) =>
    get<KingdeeForm[]>(`/api/kingdee/connections/${id}/forms${qs({ keyword })}`),
};

export const roleApi = {
  list: () => get<RoleItem[]>('/api/roles'),
  create: (body: Partial<RoleItem>) => post<RoleItem>('/api/roles', body),
  update: (id: string, body: Partial<RoleItem>) => put<RoleItem>(`/api/roles/${id}`, body),
  remove: (id: string) => del<void>(`/api/roles/${id}`),
  permissions: (id: string) => get<string[]>(`/api/roles/${id}/permissions`),
  savePermissions: (id: string, keys: string[]) => put<string[]>(`/api/roles/${id}/permissions`, keys),
};

export interface ErpFieldPermission {
  number: string;
  planName: string;
  roleName: string;
  objectType: string;
  fieldKey: string;
  view: string;
  edit: string;
  forbidStatus: string;
}

export interface ErpPermissionResult {
  list: ErpFieldPermission[];
  total: number;
  connectionName: string;
  /** mirror：平台库增量镜像；live：直连 ERP 实时查询 */
  source?: string;
  syncedAt?: string;
  error?: string;
}

export interface ErpPermissionSyncResult {
  database: string;
  connectionName: string;
  total: number;
  added: number;
  updated: number;
  removed: number;
  syncedAt: string;
}

export const erpPermissionApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; connectionId?: string; source?: string }) =>
    get<ErpPermissionResult>(`/api/erp-permissions${qs(params)}`),
  sync: (connectionId?: string) =>
    post<ErpPermissionSyncResult>(`/api/erp-permissions/sync${qs({ connectionId })}`),
};

/* ------------------------------ 字段权限（系统管理） ------------------------------ */

export interface FieldPermissionTableInfo {
  schema: string;
  table: string;
  roleColumn: string;
  objectColumn: string;
  fieldColumn: string;
  viewColumn: string;
  editColumn: string;
}

export interface FieldPermissionOverview {
  connectionId: string;
  connectionName: string;
  database: string;
  tables: FieldPermissionTableInfo[];
  /** external：业务库自带权限表（只读）；local：平台本地配置（可编辑） */
  mode: 'external' | 'local';
  mirrorCount: number;
  syncedAt: string;
}

export interface FieldPermissionSyncResult {
  total: number;
  added: number;
  updated: number;
  removed: number;
  syncedAt: string;
}

export interface LocalFieldPermission {
  id?: string;
  databaseName?: string;
  tableName?: string;
  fieldName: string;
  allowedRoles?: string;
  canView?: string;
  canEdit?: string;
  source?: string;
  note?: string;
  updatedAt?: string;
}

export const fieldPermissionApi = {
  overview: (connectionId?: string) =>
    get<FieldPermissionOverview>(`/api/field-permissions/overview${qs({ connectionId })}`),
  sync: (connectionId?: string) =>
    post<FieldPermissionSyncResult>(`/api/field-permissions/sync${qs({ connectionId })}`),
  external: (params: { connectionId?: string; table?: string; keyword?: string; page?: number; pageSize?: number }) =>
    get<{ list: ErpFieldPermission[]; total: number; syncedAt: string }>(`/api/field-permissions/external${qs(params)}`),
  local: (database: string, table: string) =>
    get<LocalFieldPermission[]>(`/api/data-field-permissions${qs({ database, table })}`),
  saveLocal: (database: string, table: string, items: LocalFieldPermission[]) =>
    post<LocalFieldPermission[]>(`/api/data-field-permissions/batch${qs({ database, table })}`, items),
};

/** 用户、组织、日志、回收站、发布记录、应用授权、企业数据表、概览 */
export const userApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; status?: string } = {}) =>
    get<PageResult<UserItem>>(`/api/users${qs(params)}`),
  create: (body: Partial<UserItem>) => post<UserItem>('/api/users', body),
  update: (id: number, body: Partial<UserItem>) => put<UserItem>(`/api/users/${id}`, body),
  remove: (id: number) => del<void>(`/api/users/${id}`),
  approve: (id: number) => post<UserItem>(`/api/users/${id}/approve`),
};

export const departmentApi = {
  list: () => get<DepartmentItem[]>('/api/departments'),
  create: (body: Partial<DepartmentItem>) => post<DepartmentItem>('/api/departments', body),
  update: (id: string, body: Partial<DepartmentItem>) => put<DepartmentItem>(`/api/departments/${id}`, body),
  remove: (id: string) => del<void>(`/api/departments/${id}`),
};

export const logApi = {
  login: (params: { page?: number; pageSize?: number; keyword?: string; result?: string } = {}) =>
    get<PageResult<LoginLogItem>>(`/api/logs/login${qs(params)}`),
  audit: (params: { page?: number; pageSize?: number; keyword?: string; result?: string } = {}) =>
    get<PageResult<AuditLogItem>>(`/api/logs/audit${qs(params)}`),
};

export const recycleApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; type?: string } = {}) =>
    get<PageResult<RecycleItem>>(`/api/recycle-items${qs(params)}`),
  restore: (ids: string[]) => post<{ success: boolean; removed: number }>('/api/recycle-items/restore', { ids }),
  purge: (ids: string[]) => post<{ success: boolean; removed: number }>('/api/recycle-items/purge', { ids }),
};

export const publishRecordApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; status?: string; type?: string } = {}) =>
    get<PageResult<PublishRecordItem>>(`/api/publish-records${qs(params)}`),
  review: (id: string, approved: boolean) =>
    post<PublishRecordItem>(`/api/publish-records/${id}/review`, { approved }),
  offline: (id: string) => post<PublishRecordItem>(`/api/publish-records/${id}/offline`),
};

export const appAuthApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string } = {}) =>
    get<PageResult<AppAuthItem>>(`/api/app-auths${qs(params)}`),
  revoke: (id: string) => post<AppAuthItem>(`/api/app-auths/${id}/revoke`),
  restore: (id: string) => post<AppAuthItem>(`/api/app-auths/${id}/restore`),
};

export const tableApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; folder?: string } = {}) =>
    get<PageResult<DataTableItem>>(`/api/tables${qs(params)}`),
  create: (body: Partial<DataTableItem>) => post<DataTableItem>('/api/tables', body),
  update: (id: string, body: Partial<DataTableItem>) => put<DataTableItem>(`/api/tables/${id}`, body),
  remove: (id: string) => del<void>(`/api/tables/${id}`),
  preview: (id: string, limit = 50) => get<TablePreview>(`/api/tables/${id}/preview${qs({ limit })}`),
  previewSql: (body: { connectionId: string; sql: string; limit?: number }) =>
    post<TablePreview>('/api/tables/preview-sql', body),
  importExcel: (file: File) => {
    const form = new FormData();
    form.append('file', file);
    return upload<ExcelImportResult>('/api/tables/import-excel', form);
  },
};

export const folderApi = {
  list: () => get<DataFolderItem[]>('/api/data-folders'),
  add: (path: string) => post<DataFolderItem[]>('/api/data-folders', { path }),
  rename: (oldPath: string, newName: string) =>
    put<DataFolderItem[]>('/api/data-folders/rename', { oldPath, newName }),
  move: (oldPath: string, targetPath: string) =>
    put<DataFolderItem[]>('/api/data-folders/move', { oldPath, targetPath }),
  remove: (path: string) => del<DataFolderItem[]>(`/api/data-folders${qs({ path })}`),
};

/* ------------------------------ 自建数据 ------------------------------ */

export interface CustomTableField {
  id?: string;
  tableId?: string;
  fieldName: string;
  fieldAlias: string;
  dataType: string;
  fieldOrder?: number;
}

export interface CustomTableItem {
  id: string;
  name: string;
  folder: string;
  description?: string;
  fieldCount: number;
  rowCount: number;
  databaseName?: string;
  pklPath?: string;
  syncStatus?: string;
  lastSyncAt?: string;
  lastError?: string;
  owner?: string;
  createdAt?: string;
  updatedAt?: string;
}

export interface CustomTablePreview {
  columns: { name: string; alias: string; type: string }[];
  rows: Record<string, unknown>[];
  total: number;
}

export interface CustomTableFieldInput {
  id?: string;
  name: string;
  alias: string;
  type: string;
}

export const customTableApi = {
  list: (params: { page?: number; pageSize?: number; keyword?: string; folder?: string } = {}) =>
    get<PageResult<CustomTableItem>>(`/api/custom-tables${qs(params)}`),
  detail: (id: string) => get<{ table: CustomTableItem; fields: CustomTableField[] }>(`/api/custom-tables/${id}`),
  create: (body: Partial<CustomTableItem> & { fields: CustomTableFieldInput[] }) =>
    post<CustomTableItem>('/api/custom-tables', body),
  update: (id: string, body: Partial<CustomTableItem> & { fields: CustomTableFieldInput[] }) =>
    put<CustomTableItem>(`/api/custom-tables/${id}`, body),
  remove: (id: string) => del<void>(`/api/custom-tables/${id}`),
  sync: (id: string) => post<CustomTableItem>(`/api/custom-tables/${id}/sync`),
  preview: (id: string, limit = 50) =>
    get<CustomTablePreview>(`/api/custom-tables/${id}/preview${qs({ limit })}`),
  folders: () => get<DataFolderItem[]>('/api/custom-tables/folders'),
  addFolder: (path: string) => post<DataFolderItem[]>('/api/custom-tables/folders', { path }),
  renameFolder: (oldPath: string, newName: string) =>
    put<DataFolderItem[]>('/api/custom-tables/folders/rename', { oldPath, newName }),
  removeFolder: (path: string) => del<DataFolderItem[]>(`/api/custom-tables/folders${qs({ path })}`),
};

export const overviewApi = {
  stats: () => get<OverviewStats>('/api/overview/stats'),
};

export interface InitStatus {
  initialized: boolean;
  orgName: string;
  adminUsername: string;
  userCount: number;
}

export const systemApi = {
  initStatus: () => get<InitStatus>('/api/system/init-status'),
  init: (body: { orgName: string; adminUsername?: string }) => post<InitStatus>('/api/system/init', body),
  activate: (body: { orgName: string; activationCode: string }) => post<InitStatus>('/api/system/activate', body),
};

export const permissionApi = {
  tree: () => get<PermissionNode[]>('/api/permissions'),
};

/* ------------------------------ 登录 / 企业设置 / MCP ApiKey ------------------------------ */

export interface AuthUser {
  id: number;
  username: string;
  realname?: string;
  mobile?: string;
  email?: string;
  department?: string;
  roles?: string[];
  /** spec177：管理员标记。 */
  admin?: boolean;
  lastLogin?: string;
  status?: string;
}

export const authApi = {
  login: (body: { username: string; password?: string }) =>
    post<{ token: string; user: AuthUser }>('/api/auth/login', body),
  logout: (username: string) => post<{ ok: boolean }>(`/api/auth/logout${qs({ username })}`),
  me: (username: string) => get<AuthUser>(`/api/auth/me${qs({ username })}`),
  permissions: (username: string) => get<string[]>(`/api/auth/permissions${qs({ username })}`),
};

export const organizationApi = {
  get: () => get<Record<string, string>>('/api/system/organization'),
  save: (body: Record<string, string>) => put<Record<string, string>>('/api/system/organization', body),
};

export const mcpKeyApi = {
  get: () => get<{ apiKey: string; header: string; updatedAt?: string }>('/api/mcp-tools/api-key'),
  refresh: () => post<{ apiKey: string; header: string; updatedAt?: string }>('/api/mcp-tools/api-key/refresh'),
};

/* ------------------------------ 若依融合：系统管理基础模块 ------------------------------ */

export interface SysMenuNode {
  menuId: number;
  menuName: string;
  parentId: number | null;
  orderNum: number;
  path?: string;
  component?: string;
  menuType: string;
  visible?: string;
  status?: string;
  perms?: string;
  icon?: string;
  children?: SysMenuNode[];
}

export interface SysPostItem {
  postId: number;
  postCode?: string;
  postName: string;
  postSort?: number;
  status?: string;
  remark?: string;
  createTime?: string;
  updateTime?: string;
}

export interface SysDictTypeItem {
  dictId: number;
  dictName: string;
  dictType: string;
  status?: string;
  remark?: string;
  createTime?: string;
  updateTime?: string;
}

export interface SysDictDataItem {
  dictCode: number;
  dictSort?: number;
  dictLabel: string;
  dictValue: string;
  dictType: string;
  cssClass?: string;
  listClass?: string;
  isDefault?: string;
  status?: string;
  remark?: string;
}

export interface SysConfigItem {
  configId: number;
  configName: string;
  configKey: string;
  configValue?: string;
  configType?: string;
  remark?: string;
  createTime?: string;
  updateTime?: string;
}

export interface SysNoticeItem {
  noticeId: number;
  noticeTitle: string;
  noticeType?: string;
  noticeContent?: string;
  status?: string;
  remark?: string;
  createTime?: string;
  updateTime?: string;
}

export interface SysJobItem {
  jobId: number;
  jobName: string;
  jobGroup?: string;
  invokeTarget?: string;
  cronExpression?: string;
  misfirePolicy?: string;
  concurrent?: string;
  status?: string;
  remark?: string;
  createTime?: string;
  updateTime?: string;
}

export interface SysJobLogItem {
  jobLogId: number;
  jobName?: string;
  jobGroup?: string;
  invokeTarget?: string;
  jobMessage?: string;
  status?: string;
  exceptionInfo?: string;
  createTime?: string;
}

export const sysApi = {
  menusTree: () => get<SysMenuNode[]>('/api/system/menus/tree'),
  menus: () => get<SysMenuNode[]>('/api/system/menus'),
  createMenu: (body: Partial<SysMenuNode>) => post<SysMenuNode>('/api/system/menus', body),
  updateMenu: (id: number, body: Partial<SysMenuNode>) => put<SysMenuNode>(`/api/system/menus/${id}`, body),
  removeMenu: (id: number) => del<void>(`/api/system/menus/${id}`),

  posts: () => get<SysPostItem[]>('/api/system/posts'),
  createPost: (body: Partial<SysPostItem>) => post<SysPostItem>('/api/system/posts', body),
  updatePost: (id: number, body: Partial<SysPostItem>) => put<SysPostItem>(`/api/system/posts/${id}`, body),
  removePost: (id: number) => del<void>(`/api/system/posts/${id}`),

  dictTypes: () => get<SysDictTypeItem[]>('/api/system/dicts/types'),
  createDictType: (body: Partial<SysDictTypeItem>) => post<SysDictTypeItem>('/api/system/dicts/types', body),
  updateDictType: (id: number, body: Partial<SysDictTypeItem>) =>
    put<SysDictTypeItem>(`/api/system/dicts/types/${id}`, body),
  removeDictType: (id: number) => del<void>(`/api/system/dicts/types/${id}`),
  dictData: (dictType: string) => get<SysDictDataItem[]>(`/api/system/dicts/data${qs({ dictType })}`),
  createDictData: (body: Partial<SysDictDataItem>) => post<SysDictDataItem>('/api/system/dicts/data', body),
  updateDictData: (id: number, body: Partial<SysDictDataItem>) =>
    put<SysDictDataItem>(`/api/system/dicts/data/${id}`, body),
  removeDictData: (id: number) => del<void>(`/api/system/dicts/data/${id}`),

  configs: (keyword?: string) => get<SysConfigItem[]>(`/api/system/configs${qs({ keyword })}`),
  createConfig: (body: Partial<SysConfigItem>) => post<SysConfigItem>('/api/system/configs', body),
  updateConfig: (id: number, body: Partial<SysConfigItem>) => put<SysConfigItem>(`/api/system/configs/${id}`, body),
  removeConfig: (id: number) => del<void>(`/api/system/configs/${id}`),

  notices: () => get<SysNoticeItem[]>('/api/system/notices'),
  notice: (id: number) => get<SysNoticeItem>(`/api/system/notices/${id}`),
  createNotice: (body: Partial<SysNoticeItem>) => post<SysNoticeItem>('/api/system/notices', body),
  updateNotice: (id: number, body: Partial<SysNoticeItem>) => put<SysNoticeItem>(`/api/system/notices/${id}`, body),
  removeNotice: (id: number) => del<void>(`/api/system/notices/${id}`),

  jobs: () => get<SysJobItem[]>('/api/system/jobs'),
  createJob: (body: Partial<SysJobItem>) => post<SysJobItem>('/api/system/jobs', body),
  updateJob: (id: number, body: Partial<SysJobItem>) => put<SysJobItem>(`/api/system/jobs/${id}`, body),
  removeJob: (id: number) => del<void>(`/api/system/jobs/${id}`),
  runJob: (id: number) => post<SysJobLogItem>(`/api/system/jobs/${id}/run`),
  jobLogs: () => get<SysJobLogItem[]>('/api/system/jobs/logs'),

  onlineUsers: (keyword?: string) => get<LoginLogItem[]>(`/api/system/online-users${qs({ keyword })}`),
  forceLogout: (id: string) => del<LoginLogItem>(`/api/system/online-users/${id}`),
};

export interface GrantUserItem {
  id: number;
  username: string;
  realname?: string;
  roles: string[];
  postIds: number[];
}

export interface GrantRoleItem {
  id: string;
  name: string;
  code?: string;
  menuIds: number[];
}

export const grantApi = {
  users: () => get<GrantUserItem[]>('/api/system/grants/users'),
  saveUser: (id: number, body: { roles: string[]; postIds: number[] }) =>
    put<{ ok: boolean }>(`/api/system/grants/users/${id}`, body),
  roles: () => get<GrantRoleItem[]>('/api/system/grants/roles'),
  saveRole: (roleId: string, body: { menuIds: number[] }) =>
    put<{ ok: boolean }>(`/api/system/grants/roles/${encodeURIComponent(roleId)}`, body),
};

export interface CodegenTableItem {
  schema: string;
  table: string;
  columnCount?: number;
}

export interface CodegenRequest {
  database: string;
  schema?: string;
  table: string;
  moduleName?: string;
  businessName?: string;
}

export const codegenApi = {
  databases: () => get<string[]>('/api/system/codegen/databases'),
  tables: (database: string) => get<CodegenTableItem[]>(`/api/system/codegen/tables${qs({ database })}`),
  preview: (body: CodegenRequest) => post<Record<string, string>>('/api/system/codegen/preview', body),
};

/* ------------------------------ 中控连接（C# 平台迁移，spec38） ------------------------------ */

export interface ConnectRow {
  id: number;
  [key: string]: unknown;
}

export interface ConnectBridgeConfig {
  id?: number;
  bridge_id?: number;
  config_type?: string;
  config_json?: string;
  create_time?: string;
  update_time?: string;
}

const connectPage = (module: string, params: Record<string, string | number | undefined | null> = {}) =>
  get<PageResult<ConnectRow>>(`/api/connect/${module}${qs(params)}`);

export const connectApi = {
  page: connectPage,
  list: (module: string, params: Record<string, string | number | undefined | null> = {}) =>
    connectPage(module, params).then((result) => result.list),
  get: (module: string, id: number) => get<ConnectRow>(`/api/connect/${module}/${id}`),
  create: (module: string, body: Record<string, unknown>) =>
    post<ConnectRow>(`/api/connect/${module}`, body),
  update: (module: string, id: number, body: Record<string, unknown>) =>
    put<ConnectRow>(`/api/connect/${module}/${id}`, body),
  remove: (module: string, id: number) => del<void>(`/api/connect/${module}/${id}`),

  bridgeConfig: (id: number) => get<ConnectBridgeConfig | null>(`/api/connect/bridges/${id}/config`),
  saveBridgeConfig: (id: number, body: { configType: string; configJson: string }) =>
    put<ConnectBridgeConfig>(`/api/connect/bridges/${id}/config`, body),
  testBridge: (id: number, body?: Record<string, unknown>) =>
    post<Record<string, unknown>>(`/api/connect/bridges/${id}/test`, body ?? {}),

  versions: (id: number) =>
    get<PageResult<ConnectRow>>(`/api/connect/bridges/${id}/versions`).then((result) => result.list),
  createVersion: (id: number, body: { versionName?: string; changeNote?: string }) =>
    post<ConnectRow>(`/api/connect/bridges/${id}/versions`, body),
  restoreVersion: (id: number, versionId: number) =>
    post<ConnectRow>(`/api/connect/bridges/${id}/versions/${versionId}/restore`),

  runJob: (id: number) => post<Record<string, unknown>>(`/api/connect/jobs/${id}/run`),
  runStream: (id: number, input: Record<string, unknown>) =>
    post<Record<string, unknown>>(`/api/connect/streams/${id}/run`, input),
  dispatchTrigger: (body: Record<string, unknown>) =>
    post<Record<string, unknown>>('/api/connect/triggers/dispatch', body),
  testBot: (id: number, content?: string) => post<Record<string, unknown>>(`/api/connect/bots/${id}/test`, { content }),
};


/* ------------------------------ 表级 / 操作级权限 + 权限来源模板 ------------------------------ */

export interface TablePermission {
  id?: string;
  databaseName?: string;
  tableName?: string;
  allowedRoles?: string;
  canView?: string;
  canCreate?: string;
  canUpdate?: string;
  canDelete?: string;
  source?: string;
  sourceRef?: string;
  note?: string;
  updatedAt?: string;
  /** LOCAL=平台自建可编辑；MIRRORED=ERP 同步只读；OPEN=无来源全开放 */
  mode?: 'LOCAL' | 'MIRRORED' | 'OPEN' | string;
  editable?: boolean;
}

export interface TablePermissionPage {
  rows: TablePermission[];
  total: number;
  page: number;
  pageSize: number;
}

export interface PermissionProfile {
  id: string;
  brand: string;
  connectionId?: string;
  databaseName: string;
  status: 'DETECTED' | 'CONFIRMED' | 'FAILED' | string;
  confidence?: number;
  mappingJson?: string;
  findingsJson?: string;
  note?: string;
  updatedAt?: string;
}

export interface PermissionDetectResult {
  connectionId: string;
  connectionName: string;
  database: string;
  brand: string;
  status: string;
  confidence?: number;
  message?: string;
  mapping?: Record<string, unknown>;
  findings?: string[];
  profileId?: string;
  note?: string;
}

export interface PermissionSyncResult {
  brand: string;
  database: string;
  connectionName: string;
  roles?: number;
  tables?: number;
  tableAdded?: number;
  tableUpdated?: number;
  tableRemoved?: number;
  fields?: number;
  fieldAdded?: number;
  fieldUpdated?: number;
  fieldRemoved?: number;
  pendingOperations?: Array<{ operation: string; count: number }>;
  pendingOperationCount?: number;
  profileStatus?: string;
  syncedAt?: string;
  note?: string;
}

export interface PermissionCheckResult {
  database: string;
  table: string;
  username: string;
  codes: string[];
  roles: string[];
  unrestricted: boolean;
  mode: string;
  actions: Record<string, boolean>;
}

export const tablePermissionApi = {
  list: (params: {
    database?: string;
    table?: string;
    keyword?: string;
    source?: string;
    page?: number;
    pageSize?: number;
  }) => get<TablePermissionPage>(`/api/data-table-permissions${qs(params)}`),
  save: (database: string, table: string, items: TablePermission[]) =>
    post<TablePermission[]>(`/api/data-table-permissions/batch${qs({ database, table })}`, items),
  remove: (id: string) => del<void>(`/api/data-table-permissions/${id}`),
  check: (params: { database: string; table: string; username?: string }) =>
    get<PermissionCheckResult>(`/api/data-permissions/check${qs(params)}`),
  identity: (username: string) =>
    get<{ username: string; codes: string[]; roles: string[] }>(
      `/api/data-permissions/identity${qs({ username })}`,
    ),
  syncKingdee: (connectionId?: string) =>
    post<PermissionSyncResult>(`/api/data-permissions/sync/kingdee${qs({ connectionId })}`),
  syncGaoge: (connectionId?: string) =>
    post<PermissionSyncResult>(`/api/data-permissions/sync/gaoge${qs({ connectionId })}`),
};

export const permissionProfileApi = {
  list: () => get<PermissionProfile[]>('/api/permission-profiles'),
  detect: (connectionId: string) =>
    post<PermissionDetectResult>(`/api/permission-profiles/detect${qs({ connectionId })}`),
  save: (body: {
    brand: string;
    databaseName: string;
    connectionId?: string;
    status?: string;
    confidence?: number;
    mappingJson: string;
    note?: string;
  }) => post<PermissionProfile>('/api/permission-profiles', body),
};
