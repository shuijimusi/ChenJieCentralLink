-- AnyvCentralLink 系统基础数据（角色 / 权限 / 页面可见性，幂等：已存在则跳过）
-- 企业、人员、业务数据由初始化页面创建，不再预置演示数据。

IF NOT EXISTS (SELECT 1 FROM dbo.roles)
INSERT INTO dbo.roles (id, name, code, description, member_count, permission_count, builtin, updated_at) VALUES
(N'r1', N'管理员', N'admin', N'拥有系统全部模块与数据权限', 2, 42, 1, N'2026-10-15 15:55:20'),
(N'r2', N'数据管理员', N'data_admin', N'负责数据中心、ETL 与数据资产的管理', 0, 8, 0, N'2026-10-15 15:55:20'),
(N'r3', N'应用管理员', N'app_admin', N'管理门户、发布列表与应用授权', 0, 7, 0, N'2026-10-15 15:55:20'),
(N'r4', N'普通用户', N'member', N'仅可访问被授权的数据与表单', 10, 6, 1, N'2026-10-15 15:55:20'),
(N'r5', N'审计员', N'auditor', N'查看登录日志与审计日志', 0, 3, 0, N'2026-10-16 09:10:00');

IF NOT EXISTS (SELECT 1 FROM dbo.permissions)
INSERT INTO dbo.permissions (module_key, name, code, sort_order) VALUES
(N'm_workspace', N'工作空间', N'm_workspace', 1),
(N'm_push', N'数据订阅', N'm_push', 2),
(N'm_datasheet', N'数据中心', N'm_datasheet', 3),
(N'm_etl', N'智能 ETL', N'm_etl', 4),
(N'm_user', N'用户与部门', N'm_user', 5),
(N'm_permission', N'权限管理', N'm_permission', 6),
(N'm_publish', N'发布中心', N'm_publish', 7),
(N'm_portal', N'门户管理', N'm_portal', 8),
(N'm_datasource', N'数据连接', N'm_datasource', 9),
(N'm_log', N'日志审计', N'm_log', 10),
(N'm_recycle_bin', N'回收站', N'm_recycle_bin', 11),
(N'm_org', N'企业设置', N'm_org', 12);

IF NOT EXISTS (SELECT 1 FROM dbo.permission_items)
INSERT INTO dbo.permission_items (item_key, module_key, name, code, sort_order) VALUES
(N'm_u_bi', N'm_workspace', N'我的分析', N'm_u_bi', 1),
(N'm_u_data', N'm_workspace', N'我的数据', N'm_u_data', 2),
(N'm_u_form', N'm_workspace', N'我的表单', N'm_u_form', 3),
(N'm_u_recycle_bin', N'm_workspace', N'我的回收站', N'm_u_recycle_bin', 4),
(N'm_push_2', N'm_push', N'订阅任务', N'm_push_2', 1),
(N'm_push_3', N'm_push', N'任务日志', N'm_push_3', 2),
(N'm_datasheet_view', N'm_datasheet', N'企业数据', N'm_datasheet_view', 1),
(N'm_caliber', N'm_datasheet', N'指标管理', N'm_caliber', 2),
(N'm_etl_task', N'm_etl', N'ETL 任务', N'm_etl_task', 1),
(N'm_etl_schedule', N'm_etl', N'作业调度', N'm_etl_schedule', 2),
(N'm_etl_log', N'm_etl', N'执行日志', N'm_etl_log', 3),
(N'm_user_auth', N'm_user', N'用户管理', N'm_user_auth', 1),
(N'm_user_dept', N'm_user', N'部门管理', N'm_user_dept', 2),
(N'm_user_role', N'm_user', N'角色管理', N'm_user_role', 3),
(N'm_permission_view', N'm_permission', N'查看权限矩阵', N'm_permission_view', 1),
(N'm_permission_edit', N'm_permission', N'配置权限', N'm_permission_edit', 2),
(N'm_publish_pending', N'm_publish', N'待处理列表', N'm_publish_pending', 1),
(N'm_publish_done', N'm_publish', N'已发布列表', N'm_publish_done', 2),
(N'm_portal_view', N'm_portal', N'门户配置', N'm_portal_view', 1),
(N'm_datasource_view', N'm_datasource', N'查看连接', N'm_datasource_view', 1),
(N'm_datasource_edit', N'm_datasource', N'维护连接', N'm_datasource_edit', 2),
(N'm_login_log', N'm_log', N'登录日志', N'm_login_log', 1),
(N'm_op_log', N'm_log', N'审计日志', N'm_op_log', 2),
(N'm_recycle_bin_view', N'm_recycle_bin', N'回收站管理', N'm_recycle_bin_view', 1),
(N'm_org_view', N'm_org', N'组织信息', N'm_org_view', 1);

IF NOT EXISTS (SELECT 1 FROM dbo.role_permissions WHERE role_id = N'r1')
INSERT INTO dbo.role_permissions (role_id, permission_key) SELECT N'r1', module_key FROM dbo.permissions;

IF NOT EXISTS (SELECT 1 FROM dbo.role_permissions WHERE role_id = N'r2')
INSERT INTO dbo.role_permissions (role_id, permission_key) VALUES
(N'r2', N'm_workspace'), (N'r2', N'm_u_bi'), (N'r2', N'm_u_data'), (N'r2', N'm_datasheet'),
(N'r2', N'm_datasheet_view'), (N'r2', N'm_caliber'), (N'r2', N'm_etl'), (N'r2', N'm_etl_task');

IF NOT EXISTS (SELECT 1 FROM dbo.role_permissions WHERE role_id = N'r3')
INSERT INTO dbo.role_permissions (role_id, permission_key) VALUES
(N'r3', N'm_workspace'), (N'r3', N'm_u_bi'), (N'r3', N'm_portal'), (N'r3', N'm_portal_view'),
(N'r3', N'm_publish'), (N'r3', N'm_publish_done'), (N'r3', N'm_publish_pending');

IF NOT EXISTS (SELECT 1 FROM dbo.role_permissions WHERE role_id = N'r4')
INSERT INTO dbo.role_permissions (role_id, permission_key) VALUES
(N'r4', N'm_workspace'), (N'r4', N'm_u_bi'), (N'r4', N'm_u_data'), (N'r4', N'm_u_form'),
(N'r4', N'm_datasheet'), (N'r4', N'm_datasheet_view');









IF NOT EXISTS (SELECT 1 FROM dbo.page_visibility)
INSERT INTO dbo.page_visibility (item_key, visible) VALUES
(N'nav:portal', 0),
(N'nav:workspace', 0),
(N'group:workspace', 1),
(N'page:/workspace/analysis', 1),
(N'page:/workspace/datasets', 1),
(N'page:/workspace/forms', 1),
(N'page:/workspace/recycle-bin', 1),
(N'nav:dataspace', 1),
(N'group:data-center', 1),
(N'page:/dataspace/data-center/enterprise-data', 1),
(N'group:indicator-center', 0),
(N'page:/dataspace/data-center/indicator-caliber', 1),
(N'group:knowledge-center', 0),
(N'page:/dataspace/knowledge-center/knowledge-base', 1),
(N'group:governance', 1),
(N'page:/dataspace/smds-lite/pipelines', 0),
(N'page:/dataspace/smds-lite/development', 0),
(N'page:/dataspace/smds-lite/lineage', 0),
(N'page:/dataspace/smds-lite/assets', 0),
(N'page:/dataspace/smds-lite/runs', 1),
(N'group:etl', 0),
(N'page:/dataspace/etl/tasks', 1),
(N'page:/dataspace/etl/schedules', 1),
(N'page:/dataspace/etl/logs', 1),
(N'nav:settings', 1),
(N'page:/settings/overview', 1),
(N'page:/settings/pages', 1),
(N'group:org-permission', 1),
(N'page:/settings/users', 1),
(N'page:/settings/permissions', 1),
(N'page:/settings/organization', 1),
(N'group:connection-auth', 1),
(N'page:/settings/data-connections', 1),
(N'page:/settings/external-connections', 0),
(N'group:security-audit', 1),
(N'page:/settings/security', 0),
(N'page:/settings/logs/login', 1),
(N'page:/settings/logs/audit', 1),
(N'group:system', 1),
(N'page:/settings/recycle-bin', 1),
(N'nav:mcp', 1),
(N'nav:app-publish', 1);
