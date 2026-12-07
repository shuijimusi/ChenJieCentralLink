-- AnyvCentralLink SQL Server 建表脚本（幂等，可重复执行）
-- 数据库：anyvcentrallink，架构：dbo

IF OBJECT_ID(N'dbo.users', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.users (
        id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_users PRIMARY KEY,
        username NVARCHAR(64) NULL,
        realname NVARCHAR(64) NULL,
        mobile NVARCHAR(32) NULL,
        email NVARCHAR(128) NULL,
        department NVARCHAR(64) NULL,
        roles_json NVARCHAR(1000) NULL,
        status NVARCHAR(16) NULL,
        last_login NVARCHAR(32) NULL,
        created_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.departments', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.departments (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_departments PRIMARY KEY,
        name NVARCHAR(128) NULL,
        parent_id NVARCHAR(64) NULL,
        leader NVARCHAR(64) NULL,
        member_count INT NULL,
        created_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.data_folders', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_folders (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_folders PRIMARY KEY,
        folder_path NVARCHAR(512) NULL,
        created_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.roles', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.roles (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_roles PRIMARY KEY,
        name NVARCHAR(128) NULL,
        code NVARCHAR(64) NULL,
        description NVARCHAR(512) NULL,
        member_count INT NULL,
        permission_count INT NULL,
        builtin BIT NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.permissions', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.permissions (
        module_key NVARCHAR(64) NOT NULL CONSTRAINT PK_permissions PRIMARY KEY,
        name NVARCHAR(128) NULL,
        code NVARCHAR(64) NULL,
        sort_order INT NULL
    )
END;

IF OBJECT_ID(N'dbo.permission_items', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.permission_items (
        item_key NVARCHAR(64) NOT NULL CONSTRAINT PK_permission_items PRIMARY KEY,
        module_key NVARCHAR(64) NULL,
        name NVARCHAR(128) NULL,
        code NVARCHAR(64) NULL,
        sort_order INT NULL
    )
END;

IF OBJECT_ID(N'dbo.role_permissions', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.role_permissions (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_role_permissions PRIMARY KEY,
        role_id NVARCHAR(64) NULL,
        permission_key NVARCHAR(64) NULL
    )
END;

IF OBJECT_ID(N'dbo.data_connections', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_connections (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_connections PRIMARY KEY,
        name NVARCHAR(128) NULL,
        type NVARCHAR(64) NULL,
        host NVARCHAR(128) NULL,
        port NVARCHAR(16) NULL,
        db_name NVARCHAR(128) NULL,
        username NVARCHAR(64) NULL,
        password NVARCHAR(256) NULL,
        category NVARCHAR(32) NULL,
        config_json NVARCHAR(MAX) NULL,
        sync_mode NVARCHAR(16) NULL,
        pubsub_type NVARCHAR(32) NULL,
        sync_options NVARCHAR(MAX) NULL,
        status NVARCHAR(16) NULL,
        creator NVARCHAR(64) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.data_tables', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_tables (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_tables PRIMARY KEY,
        name NVARCHAR(200) NULL,
        code NVARCHAR(64) NULL,
        folder_name NVARCHAR(200) NULL,
        description NVARCHAR(512) NULL,
        field_count INT NULL,
        row_count INT NULL,
        owner NVARCHAR(64) NULL,
        updated_at NVARCHAR(32) NULL,
        created_at NVARCHAR(32) NULL,
        status NVARCHAR(16) NULL,
        data_type NVARCHAR(64) NULL,
        location NVARCHAR(256) NULL,
        update_mode NVARCHAR(64) NULL,
        creator_label NVARCHAR(64) NULL,
        connection_id NVARCHAR(64) NULL,
        sql_text NVARCHAR(MAX) NULL,
        storage_path NVARCHAR(512) NULL
    )
END;

IF COL_LENGTH(N'dbo.data_tables', N'connection_id') IS NULL
    ALTER TABLE dbo.data_tables ADD connection_id NVARCHAR(64) NULL;
IF COL_LENGTH(N'dbo.data_tables', N'sql_text') IS NULL
    ALTER TABLE dbo.data_tables ADD sql_text NVARCHAR(MAX) NULL;
IF COL_LENGTH(N'dbo.data_tables', N'storage_path') IS NULL
    ALTER TABLE dbo.data_tables ADD storage_path NVARCHAR(512) NULL;

IF OBJECT_ID(N'dbo.publish_records', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.publish_records (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_publish_records PRIMARY KEY,
        name NVARCHAR(200) NULL,
        type NVARCHAR(32) NULL,
        version NVARCHAR(32) NULL,
        applicant NVARCHAR(64) NULL,
        department NVARCHAR(64) NULL,
        status NVARCHAR(16) NULL,
        apply_at NVARCHAR(32) NULL,
        published_at NVARCHAR(32) NULL,
        description NVARCHAR(512) NULL
    )
END;

IF OBJECT_ID(N'dbo.login_logs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.login_logs (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_login_logs PRIMARY KEY,
        log_time NVARCHAR(32) NULL,
        user_name NVARCHAR(64) NULL,
        account NVARCHAR(64) NULL,
        ip NVARCHAR(64) NULL,
        location NVARCHAR(64) NULL,
        device NVARCHAR(64) NULL,
        result NVARCHAR(16) NULL,
        message NVARCHAR(128) NULL,
        real_name NVARCHAR(64) NULL,
        login_type NVARCHAR(32) NULL,
        exit_time NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.audit_logs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.audit_logs (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_audit_logs PRIMARY KEY,
        log_time NVARCHAR(32) NULL,
        user_name NVARCHAR(64) NULL,
        module_name NVARCHAR(200) NULL,
        action_name NVARCHAR(32) NULL,
        target_name NVARCHAR(64) NULL,
        result NVARCHAR(16) NULL,
        duration INT NULL,
        detail NVARCHAR(1000) NULL,
        org_name NVARCHAR(128) NULL
    )
END;

IF OBJECT_ID(N'dbo.recycle_items', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.recycle_items (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_recycle_items PRIMARY KEY,
        name NVARCHAR(200) NULL,
        type NVARCHAR(16) NULL,
        origin NVARCHAR(128) NULL,
        deleted_by NVARCHAR(64) NULL,
        deleted_at NVARCHAR(32) NULL,
        expire_days INT NULL,
        creator NVARCHAR(64) NULL,
        path NVARCHAR(256) NULL
    )
END;

IF OBJECT_ID(N'dbo.app_auths', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.app_auths (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_app_auths PRIMARY KEY,
        app_name NVARCHAR(128) NULL,
        app_id NVARCHAR(128) NULL,
        scope_text NVARCHAR(256) NULL,
        granted_by NVARCHAR(64) NULL,
        granted_at NVARCHAR(32) NULL,
        status NVARCHAR(16) NULL
    )
END;

IF OBJECT_ID(N'dbo.mcp_services', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.mcp_services (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_mcp_services PRIMARY KEY,
        name NVARCHAR(128) NULL,
        endpoint NVARCHAR(256) NULL,
        tool_count INT NULL,
        status NVARCHAR(16) NULL,
        published_at NVARCHAR(32) NULL,
        description NVARCHAR(512) NULL
    )
END;

IF OBJECT_ID(N'dbo.page_visibility', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.page_visibility (
        item_key NVARCHAR(128) NOT NULL CONSTRAINT PK_page_visibility PRIMARY KEY,
        visible BIT NOT NULL CONSTRAINT DF_page_visibility_visible DEFAULT (1)
    )
END;

-- ============ 应用管理 ============
IF OBJECT_ID(N'dbo.apps', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.apps (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_apps PRIMARY KEY,
        name NVARCHAR(200) NULL,
        code NVARCHAR(64) NULL,
        description NVARCHAR(1000) NULL,
        route_name NVARCHAR(128) NULL,
        database_name NVARCHAR(128) NULL,
        html_content NVARCHAR(MAX) NULL,
        preview_rows INT NULL,
        status NVARCHAR(16) NULL,
        owner NVARCHAR(64) NULL,
        created_at NVARCHAR(32) NULL,
        updated_at NVARCHAR(32) NULL,
        published_at NVARCHAR(32) NULL
    )
END;

-- 应用所属文件夹（相对路径），幂等增加
IF COL_LENGTH(N'dbo.apps', N'folder') IS NULL
    ALTER TABLE dbo.apps ADD folder NVARCHAR(512) NULL;

-- 应用配置清单（资源/字段/动作/数据范围/查询/占位符），编辑态与发布快照分开存
IF COL_LENGTH(N'dbo.apps', N'manifest_json') IS NULL
    ALTER TABLE dbo.apps ADD manifest_json NVARCHAR(MAX) NULL;
IF COL_LENGTH(N'dbo.apps', N'published_manifest_json') IS NULL
    ALTER TABLE dbo.apps ADD published_manifest_json NVARCHAR(MAX) NULL;

-- 应用 ApiKey：每次发布刷新；已发布状态下禁止改代码
IF COL_LENGTH(N'dbo.apps', N'api_key') IS NULL
    ALTER TABLE dbo.apps ADD api_key NVARCHAR(64) NULL;
IF COL_LENGTH(N'dbo.apps', N'api_key_updated_at') IS NULL
    ALTER TABLE dbo.apps ADD api_key_updated_at NVARCHAR(32) NULL;

-- spec181：来源数据库记住「数据库连接ID」，展示时按连接名称（连接改名后自动跟着变）
IF COL_LENGTH(N'dbo.apps', N'connection_id') IS NULL
    ALTER TABLE dbo.apps ADD connection_id NVARCHAR(64) NULL;

-- 平台登录密码：默认等于用户名
IF COL_LENGTH(N'dbo.users', N'password') IS NULL
    ALTER TABLE dbo.users ADD password NVARCHAR(128) NULL;

-- spec177：管理员标记（管理员独立于角色体系，拥有全部权限）
IF COL_LENGTH(N'dbo.users', N'is_admin') IS NULL
    ALTER TABLE dbo.users ADD is_admin BIT NULL;

IF OBJECT_ID(N'dbo.app_folders', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.app_folders (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_app_folders PRIMARY KEY,
        folder_path NVARCHAR(512) NULL,
        created_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.app_field_permissions', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.app_field_permissions (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_app_field_permissions PRIMARY KEY,
        app_id NVARCHAR(64) NULL,
        table_name NVARCHAR(128) NULL,
        field_name NVARCHAR(128) NULL,
        allowed_roles NVARCHAR(512) NULL,
        note NVARCHAR(256) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_app_field_permissions_app')
    CREATE INDEX IX_app_field_permissions_app ON dbo.app_field_permissions (app_id);

-- ============ 数据连接扩展（数据库 / 金蝶等第三方应用） ============
IF COL_LENGTH(N'dbo.data_connections', N'password') IS NULL
    ALTER TABLE dbo.data_connections ADD password NVARCHAR(256) NULL;
IF COL_LENGTH(N'dbo.data_connections', N'category') IS NULL
    ALTER TABLE dbo.data_connections ADD category NVARCHAR(32) NULL;
IF COL_LENGTH(N'dbo.data_connections', N'config_json') IS NULL
    ALTER TABLE dbo.data_connections ADD config_json NVARCHAR(MAX) NULL;
IF COL_LENGTH(N'dbo.data_connections', N'sync_mode') IS NULL
    ALTER TABLE dbo.data_connections ADD sync_mode NVARCHAR(16) NULL;
IF COL_LENGTH(N'dbo.data_connections', N'pubsub_type') IS NULL
    ALTER TABLE dbo.data_connections ADD pubsub_type NVARCHAR(32) NULL;
IF COL_LENGTH(N'dbo.data_connections', N'sync_options') IS NULL
    ALTER TABLE dbo.data_connections ADD sync_options NVARCHAR(MAX) NULL;
-- 账套标识：同公司多账套（金华亚虎 / 罗赛特 / 泰国亚虎）靠这两列区分
IF COL_LENGTH(N'dbo.data_connections', N'account_set_code') IS NULL
    ALTER TABLE dbo.data_connections ADD account_set_code NVARCHAR(64) NULL;
IF COL_LENGTH(N'dbo.data_connections', N'account_set_name') IS NULL
    ALTER TABLE dbo.data_connections ADD account_set_name NVARCHAR(128) NULL;
-- SQL 类型：SELECT 永远开启；INSERT/UPDATE/DELETE 由连接页勾选后放行
IF COL_LENGTH(N'dbo.data_connections', N'sql_types') IS NULL
    ALTER TABLE dbo.data_connections ADD sql_types NVARCHAR(64) NULL;

-- ============ 数据源数据 ============
IF OBJECT_ID(N'dbo.data_source_tables', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_source_tables (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_source_tables PRIMARY KEY,
        connection_id NVARCHAR(64) NULL,
        connection_name NVARCHAR(128) NULL,
        database_name NVARCHAR(128) NULL,
        schema_name NVARCHAR(64) NULL,
        table_name NVARCHAR(128) NULL,
        display_name NVARCHAR(200) NULL,
        folder_name NVARCHAR(200) NULL,
        pkl_path NVARCHAR(512) NULL,
        field_count INT NULL,
        row_count INT NULL,
        sync_mode NVARCHAR(32) NULL,
        sync_status NVARCHAR(16) NULL,
        last_sync_at NVARCHAR(32) NULL,
        last_error NVARCHAR(512) NULL,
        pk_field NVARCHAR(128) NULL,
        cdc_enabled BIT NULL,
        cdc_capture_instance NVARCHAR(128) NULL,
        cdc_from_lsn NVARCHAR(64) NULL,
        watermark NVARCHAR(256) NULL,
        sync_state NVARCHAR(MAX) NULL,
        owner NVARCHAR(64) NULL,
        created_at NVARCHAR(32) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

-- 增量同步运行状态（幂等增加）
IF COL_LENGTH(N'dbo.data_source_tables', N'sync_state') IS NULL
    ALTER TABLE dbo.data_source_tables ADD sync_state NVARCHAR(MAX) NULL;

IF OBJECT_ID(N'dbo.data_source_folders', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_source_folders (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_source_folders PRIMARY KEY,
        database_name NVARCHAR(128) NULL,
        folder_path NVARCHAR(512) NULL,
        created_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.data_dictionary', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_dictionary (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_dictionary PRIMARY KEY,
        table_id NVARCHAR(64) NULL,
        database_name NVARCHAR(128) NULL,
        table_name NVARCHAR(128) NULL,
        field_name NVARCHAR(128) NULL,
        chinese_name NVARCHAR(200) NULL,
        data_type NVARCHAR(64) NULL,
        description NVARCHAR(512) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_data_dictionary_table')
    CREATE INDEX IX_data_dictionary_table ON dbo.data_dictionary (table_id);

-- 轻量同步任务流水（配合内置轻量 MQ）
IF OBJECT_ID(N'dbo.sync_jobs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sync_jobs (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_sync_jobs PRIMARY KEY,
        table_id NVARCHAR(64) NULL,
        job_type NVARCHAR(16) NULL,
        status NVARCHAR(16) NULL,
        start_at NVARCHAR(32) NULL,
        end_at NVARCHAR(32) NULL,
        rows_affected INT NULL,
        message NVARCHAR(512) NULL
    )
END;

-- ============ 字段级数据权限（数据源 / 加工表 / MCP 查询共用） ============
IF OBJECT_ID(N'dbo.data_field_permissions', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_field_permissions (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_field_permissions PRIMARY KEY,
        database_name NVARCHAR(128) NULL,
        table_name NVARCHAR(128) NULL,
        field_name NVARCHAR(128) NULL,
        allowed_roles NVARCHAR(512) NULL,
        note NVARCHAR(256) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_data_field_permissions_table')
    CREATE INDEX IX_data_field_permissions_table ON dbo.data_field_permissions (database_name, table_name);

-- 字段可见/可编辑权限 + 来源标记（MANUAL=平台自建，KINGDEE/GAOGE=ERP 镜像）
IF COL_LENGTH(N'dbo.data_field_permissions', N'can_view') IS NULL
    ALTER TABLE dbo.data_field_permissions ADD can_view NVARCHAR(8) NULL;
IF COL_LENGTH(N'dbo.data_field_permissions', N'can_edit') IS NULL
    ALTER TABLE dbo.data_field_permissions ADD can_edit NVARCHAR(8) NULL;
IF COL_LENGTH(N'dbo.data_field_permissions', N'source') IS NULL
    ALTER TABLE dbo.data_field_permissions ADD source NVARCHAR(32) NULL;
IF COL_LENGTH(N'dbo.data_field_permissions', N'source_ref') IS NULL
    ALTER TABLE dbo.data_field_permissions ADD source_ref NVARCHAR(256) NULL;

-- ============ 表级 / 操作级数据权限（无任何记录 = 全开放） ============
IF OBJECT_ID(N'dbo.data_table_permissions', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_table_permissions (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_table_permissions PRIMARY KEY,
        database_name NVARCHAR(128) NULL,
        table_name NVARCHAR(128) NULL,
        allowed_roles NVARCHAR(512) NULL,
        can_view NVARCHAR(8) NULL,
        can_create NVARCHAR(8) NULL,
        can_update NVARCHAR(8) NULL,
        can_delete NVARCHAR(8) NULL,
        source NVARCHAR(32) NULL,
        source_ref NVARCHAR(256) NULL,
        note NVARCHAR(256) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_data_table_permissions_table')
    CREATE INDEX IX_data_table_permissions_table ON dbo.data_table_permissions (database_name, table_name);

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_data_table_permissions_source')
    CREATE INDEX IX_data_table_permissions_source ON dbo.data_table_permissions (source, source_ref);

-- ============ 权限来源模板（品牌探测器结果 / 模糊词人工确认） ============
IF OBJECT_ID(N'dbo.permission_profiles', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.permission_profiles (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_permission_profiles PRIMARY KEY,
        brand NVARCHAR(64) NULL,
        connection_id NVARCHAR(64) NULL,
        database_name NVARCHAR(128) NULL,
        status NVARCHAR(16) NULL,
        confidence FLOAT NULL,
        mapping_json NVARCHAR(MAX) NULL,
        findings_json NVARCHAR(MAX) NULL,
        note NVARCHAR(256) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_permission_profiles_brand')
    CREATE INDEX IX_permission_profiles_brand ON dbo.permission_profiles (brand, database_name);

-- 加工表 -> 原始表权限映射：加工表按原始表字段权限过滤
IF OBJECT_ID(N'dbo.data_permission_sources', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.data_permission_sources (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_data_permission_sources PRIMARY KEY,
        target_database NVARCHAR(128) NULL,
        target_table NVARCHAR(128) NULL,
        source_database NVARCHAR(128) NULL,
        source_table NVARCHAR(128) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

-- ============ MCP 管理 ============
IF OBJECT_ID(N'dbo.mcp_tools', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.mcp_tools (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_mcp_tools PRIMARY KEY,
        name NVARCHAR(200) NULL,
        tool_name NVARCHAR(128) NULL,
        description NVARCHAR(1000) NULL,
        input_schema NVARCHAR(MAX) NULL,
        output_desc NVARCHAR(1000) NULL,
        script_content NVARCHAR(MAX) NULL,
        script_language NVARCHAR(16) NULL,
        script_path NVARCHAR(512) NULL,
        tool_type NVARCHAR(16) NULL,
        status NVARCHAR(16) NULL,
        system_tool BIT NULL,
        permanent BIT NULL,
        version NVARCHAR(32) NULL,
        preview_rows INT NULL,
        cell_max_chars INT NULL,
        timeout_seconds INT NULL,
        session_ttl_minutes INT NULL,
        self_evolution BIT NULL,
        owner NVARCHAR(64) NULL,
        created_at NVARCHAR(32) NULL,
        updated_at NVARCHAR(32) NULL,
        published_at NVARCHAR(32) NULL
    )
END;

-- MCP 工具所属文件夹（相对路径），幂等增加
IF COL_LENGTH(N'dbo.mcp_tools', N'folder') IS NULL
    ALTER TABLE dbo.mcp_tools ADD folder NVARCHAR(512) NULL;

IF OBJECT_ID(N'dbo.mcp_folders', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.mcp_folders (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_mcp_folders PRIMARY KEY,
        folder_path NVARCHAR(512) NULL,
        created_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.system_settings', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.system_settings (
        setting_key NVARCHAR(128) NOT NULL CONSTRAINT PK_system_settings PRIMARY KEY,
        setting_value NVARCHAR(MAX) NULL,
        description NVARCHAR(512) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.mcp_call_logs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.mcp_call_logs (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_mcp_call_logs PRIMARY KEY,
        tool_name NVARCHAR(128) NULL,
        user_name NVARCHAR(64) NULL,
        session_id NVARCHAR(128) NULL,
        params_json NVARCHAR(MAX) NULL,
        status NVARCHAR(16) NULL,
        duration_ms INT NULL,
        result_rows INT NULL,
        message NVARCHAR(512) NULL,
        created_at NVARCHAR(32) NULL
    )
END;

-- ============ 页面路由管理（后端数据库控制） ============
IF OBJECT_ID(N'dbo.page_routes', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.page_routes (
        route_key NVARCHAR(128) NOT NULL CONSTRAINT PK_page_routes PRIMARY KEY,
        label NVARCHAR(128) NULL,
        route_type NVARCHAR(16) NULL,
        path NVARCHAR(256) NULL,
        parent_key NVARCHAR(128) NULL,
        sort_order INT NULL,
        visible BIT NOT NULL CONSTRAINT DF_page_routes_visible DEFAULT (1),
        locked BIT NOT NULL CONSTRAINT DF_page_routes_locked DEFAULT (0),
        permission_key NVARCHAR(128) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

-- ============ ERP 用户 / 权限同步配置 ============
IF OBJECT_ID(N'dbo.sync_configs', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sync_configs (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_sync_configs PRIMARY KEY,
        name NVARCHAR(200) NULL,
        sync_type NVARCHAR(16) NULL,
        connection_id NVARCHAR(64) NULL,
        source_table NVARCHAR(200) NULL,
        username_column NVARCHAR(128) NULL,
        realname_column NVARCHAR(128) NULL,
        department_column NVARCHAR(128) NULL,
        role_column NVARCHAR(128) NULL,
        enabled BIT NULL,
        last_sync_at NVARCHAR(32) NULL,
        last_message NVARCHAR(512) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

-- ============ 应用下载管理 ============
IF OBJECT_ID(N'dbo.app_downloads', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.app_downloads (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_app_downloads PRIMARY KEY,
        name NVARCHAR(200) NULL,
        kind NVARCHAR(16) NULL,
        scope NVARCHAR(16) NULL,
        version NVARCHAR(64) NULL,
        description NVARCHAR(1000) NULL,
        url NVARCHAR(1000) NULL,
        file_name NVARCHAR(256) NULL,
        file_path NVARCHAR(512) NULL,
        file_size BIGINT NULL,
        status NVARCHAR(16) NULL,
        owner NVARCHAR(64) NULL,
        created_at NVARCHAR(32) NULL,
        updated_at NVARCHAR(32) NULL,
        published_at NVARCHAR(32) NULL
    )
END;

-- ============ 自建数据 ============
-- 自建表的物理表放在 custom 架构（首次建表时由服务端确保存在），与平台元数据同库；数据行由数据库连接维护。

IF OBJECT_ID(N'dbo.custom_tables', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.custom_tables (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_custom_tables PRIMARY KEY,
        table_name NVARCHAR(128) NULL,
        folder_name NVARCHAR(512) NULL,
        description NVARCHAR(512) NULL,
        field_count INT NULL,
        row_count INT NULL,
        database_name NVARCHAR(128) NULL,
        pkl_path NVARCHAR(512) NULL,
        sync_status NVARCHAR(16) NULL,
        last_sync_at NVARCHAR(32) NULL,
        last_error NVARCHAR(1000) NULL,
        owner NVARCHAR(64) NULL,
        created_at NVARCHAR(32) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.custom_table_fields', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.custom_table_fields (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_custom_table_fields PRIMARY KEY,
        table_id NVARCHAR(64) NULL,
        field_name NVARCHAR(128) NULL,
        field_alias NVARCHAR(128) NULL,
        data_type NVARCHAR(32) NULL,
        field_order INT NULL,
        created_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.custom_folders', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.custom_folders (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_custom_folders PRIMARY KEY,
        folder_path NVARCHAR(512) NULL,
        created_at NVARCHAR(32) NULL
    )
END;

-- ============ 库表元数据（ER 关系图：增量同步，不在数据源数据列表展示） ============
IF OBJECT_ID(N'dbo.source_schema_tables', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.source_schema_tables (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_source_schema_tables PRIMARY KEY,
        database_name NVARCHAR(128) NULL,
        schema_name NVARCHAR(64) NULL,
        table_name NVARCHAR(128) NULL,
        column_count INT NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.source_schema_columns', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.source_schema_columns (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_source_schema_columns PRIMARY KEY,
        database_name NVARCHAR(128) NULL,
        schema_name NVARCHAR(64) NULL,
        table_name NVARCHAR(128) NULL,
        column_name NVARCHAR(128) NULL,
        data_type NVARCHAR(128) NULL,
        nullable BIT NULL,
        is_pk BIT NULL,
        ordinal INT NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF NOT EXISTS (SELECT 1 FROM sys.indexes WHERE name = N'IX_source_schema_columns_table')
    CREATE INDEX IX_source_schema_columns_table ON dbo.source_schema_columns (database_name, schema_name, table_name);

IF OBJECT_ID(N'dbo.source_schema_relations', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.source_schema_relations (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_source_schema_relations PRIMARY KEY,
        database_name NVARCHAR(128) NULL,
        foreign_key_name NVARCHAR(256) NULL,
        from_schema NVARCHAR(64) NULL,
        from_table NVARCHAR(128) NULL,
        from_column NVARCHAR(128) NULL,
        to_schema NVARCHAR(64) NULL,
        to_table NVARCHAR(128) NULL,
        to_column NVARCHAR(128) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

-- ============ ERP 字段权限增量副本（只读镜像，不参与平台鉴权、不进数据源数据） ============
IF OBJECT_ID(N'dbo.erp_field_permissions', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.erp_field_permissions (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_erp_field_permissions PRIMARY KEY,
        source_database NVARCHAR(128) NULL,
        plan_number NVARCHAR(64) NULL,
        plan_name NVARCHAR(256) NULL,
        role_id NVARCHAR(64) NULL,
        role_name NVARCHAR(128) NULL,
        object_type NVARCHAR(128) NULL,
        field_key NVARCHAR(256) NULL,
        can_view NVARCHAR(8) NULL,
        can_edit NVARCHAR(8) NULL,
        forbid_status NVARCHAR(8) NULL,
        synced_at NVARCHAR(32) NULL
    )
END;

-- ============ MCP 技能表映射（技能名 -> 数据表，供工具一命中） ============
IF OBJECT_ID(N'dbo.mcp_skill_tables', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.mcp_skill_tables (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_mcp_skill_tables PRIMARY KEY,
        skill_name NVARCHAR(200) NULL,
        account_set NVARCHAR(64) NULL,
        database_name NVARCHAR(128) NULL,
        table_name NVARCHAR(128) NULL,
        table_alias NVARCHAR(200) NULL,
        source NVARCHAR(16) NULL,
        reason NVARCHAR(1000) NULL,
        hit_count INT NULL,
        user_name NVARCHAR(64) NULL,
        created_at NVARCHAR(32) NULL,
        updated_at NVARCHAR(32) NULL
    )
END;

IF COL_LENGTH(N'dbo.mcp_skill_tables', N'account_set') IS NULL
    ALTER TABLE dbo.mcp_skill_tables ADD account_set NVARCHAR(64) NULL;

-- 技能表修正记录（工具二探查其它表时写入原因，用于修正技能所需表）
IF OBJECT_ID(N'dbo.mcp_skill_corrections', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.mcp_skill_corrections (
        id NVARCHAR(64) NOT NULL CONSTRAINT PK_mcp_skill_corrections PRIMARY KEY,
        skill_name NVARCHAR(200) NULL,
        account_set NVARCHAR(64) NULL,
        database_name NVARCHAR(128) NULL,
        table_name NVARCHAR(128) NULL,
        reason NVARCHAR(1000) NULL,
        user_name NVARCHAR(64) NULL,
        session_id NVARCHAR(128) NULL,
        created_at NVARCHAR(32) NULL
    )
END;

IF COL_LENGTH(N'dbo.mcp_skill_corrections', N'account_set') IS NULL
    ALTER TABLE dbo.mcp_skill_corrections ADD account_set NVARCHAR(64) NULL;

-- ============ 若依基础模块融合（SQL Server 幂等脚本） ============

-- 部门表扩展：对齐若依 sys_dept 的常用字段（沿用现有 departments，避免两套部门）
IF COL_LENGTH(N'dbo.departments', N'order_num') IS NULL
    ALTER TABLE dbo.departments ADD order_num INT NULL;
IF COL_LENGTH(N'dbo.departments', N'ancestors') IS NULL
    ALTER TABLE dbo.departments ADD ancestors NVARCHAR(200) NULL;
IF COL_LENGTH(N'dbo.departments', N'phone') IS NULL
    ALTER TABLE dbo.departments ADD phone NVARCHAR(32) NULL;
IF COL_LENGTH(N'dbo.departments', N'email') IS NULL
    ALTER TABLE dbo.departments ADD email NVARCHAR(128) NULL;
IF COL_LENGTH(N'dbo.departments', N'status') IS NULL
    ALTER TABLE dbo.departments ADD status NVARCHAR(8) NULL;

-- 岗位（sys_post）
IF OBJECT_ID(N'dbo.sys_post', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_post (
        post_id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_sys_post PRIMARY KEY,
        post_code NVARCHAR(64) NULL,
        post_name NVARCHAR(64) NULL,
        post_sort INT NULL,
        status NVARCHAR(8) NULL,
        remark NVARCHAR(512) NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL,
        update_by NVARCHAR(64) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 字典类型（sys_dict_type）
IF OBJECT_ID(N'dbo.sys_dict_type', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_dict_type (
        dict_id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_sys_dict_type PRIMARY KEY,
        dict_name NVARCHAR(128) NULL,
        dict_type NVARCHAR(128) NULL,
        status NVARCHAR(8) NULL,
        remark NVARCHAR(512) NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL,
        update_by NVARCHAR(64) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 字典数据（sys_dict_data）
IF OBJECT_ID(N'dbo.sys_dict_data', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_dict_data (
        dict_code INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_sys_dict_data PRIMARY KEY,
        dict_sort INT NULL,
        dict_label NVARCHAR(128) NULL,
        dict_value NVARCHAR(128) NULL,
        dict_type NVARCHAR(128) NULL,
        css_class NVARCHAR(64) NULL,
        list_class NVARCHAR(32) NULL,
        is_default NVARCHAR(2) NULL,
        status NVARCHAR(8) NULL,
        remark NVARCHAR(512) NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL,
        update_by NVARCHAR(64) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 参数配置（sys_config）
IF OBJECT_ID(N'dbo.sys_config', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_config (
        config_id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_sys_config PRIMARY KEY,
        config_name NVARCHAR(128) NULL,
        config_key NVARCHAR(128) NULL,
        config_value NVARCHAR(MAX) NULL,
        config_type NVARCHAR(2) NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL,
        update_by NVARCHAR(64) NULL,
        update_time NVARCHAR(32) NULL,
        remark NVARCHAR(512) NULL
    )
END;

-- 通知公告（sys_notice）
IF OBJECT_ID(N'dbo.sys_notice', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_notice (
        notice_id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_sys_notice PRIMARY KEY,
        notice_title NVARCHAR(200) NULL,
        notice_type NVARCHAR(2) NULL,
        notice_content NVARCHAR(MAX) NULL,
        status NVARCHAR(2) NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL,
        update_by NVARCHAR(64) NULL,
        update_time NVARCHAR(32) NULL,
        remark NVARCHAR(512) NULL
    )
END;

-- 定时任务（sys_job / sys_job_log）
IF OBJECT_ID(N'dbo.sys_job', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_job (
        job_id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_sys_job PRIMARY KEY,
        job_name NVARCHAR(128) NULL,
        job_group NVARCHAR(64) NULL,
        invoke_target NVARCHAR(256) NULL,
        cron_expression NVARCHAR(128) NULL,
        misfire_policy NVARCHAR(4) NULL,
        concurrent NVARCHAR(2) NULL,
        status NVARCHAR(2) NULL,
        remark NVARCHAR(512) NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL,
        update_by NVARCHAR(64) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

IF OBJECT_ID(N'dbo.sys_job_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_job_log (
        job_log_id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_sys_job_log PRIMARY KEY,
        job_name NVARCHAR(128) NULL,
        job_group NVARCHAR(64) NULL,
        invoke_target NVARCHAR(256) NULL,
        job_message NVARCHAR(1000) NULL,
        status NVARCHAR(2) NULL,
        exception_info NVARCHAR(MAX) NULL,
        create_time NVARCHAR(32) NULL
    )
END;

-- 菜单（sys_menu）：驱动前端左栏与动态路由
IF OBJECT_ID(N'dbo.sys_menu', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_menu (
        menu_id INT IDENTITY(1,1) NOT NULL CONSTRAINT PK_sys_menu PRIMARY KEY,
        menu_name NVARCHAR(64) NULL,
        parent_id INT NULL,
        order_num INT NULL,
        path NVARCHAR(200) NULL,
        component NVARCHAR(200) NULL,
        query NVARCHAR(200) NULL,
        is_frame NVARCHAR(2) NULL,
        is_cache NVARCHAR(2) NULL,
        menu_type NVARCHAR(2) NULL,
        visible NVARCHAR(2) NULL,
        status NVARCHAR(2) NULL,
        perms NVARCHAR(200) NULL,
        icon NVARCHAR(64) NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL,
        update_by NVARCHAR(64) NULL,
        update_time NVARCHAR(32) NULL,
        remark NVARCHAR(512) NULL
    )
END;

-- 用户-角色 / 角色-菜单 / 用户-岗位 关联
IF OBJECT_ID(N'dbo.sys_user_role', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_user_role (
        user_id INT NOT NULL,
        role_id NVARCHAR(64) NOT NULL,
        CONSTRAINT PK_sys_user_role PRIMARY KEY (user_id, role_id)
    )
END;

IF OBJECT_ID(N'dbo.sys_role_menu', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_role_menu (
        role_id NVARCHAR(64) NOT NULL,
        menu_id INT NOT NULL,
        CONSTRAINT PK_sys_role_menu PRIMARY KEY (role_id, menu_id)
    )
END;

IF OBJECT_ID(N'dbo.sys_user_post', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.sys_user_post (
        user_id INT NOT NULL,
        post_id INT NOT NULL,
        CONSTRAINT PK_sys_user_post PRIMARY KEY (user_id, post_id)
    )
END;

-- ============================================================
-- 中控连接（C# 沃维·智能集成平台迁移，spec38）
-- 所有表幂等建表；列名统一方括号包裹，避免 type/describe/database 等关键字冲突
-- ============================================================

-- 连接器主表
IF OBJECT_ID(N'dbo.connect_bridge_info', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_bridge_info (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_bridge_info PRIMARY KEY,
        name NVARCHAR(255) NULL,
        [type] NVARCHAR(64) NULL,
        [describe] NVARCHAR(500) NULL,
        url NVARCHAR(1000) NULL,
        platform NVARCHAR(100) NULL,
        sub_product NVARCHAR(100) NULL,
        [version] NVARCHAR(50) NULL,
        del_flag INT NULL,
        is_online INT NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL,
        update_by NVARCHAR(64) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 连接器类型配置（原 C# 六张 config 表合并为一行 JSON，按 config_type 区分）
IF OBJECT_ID(N'dbo.connect_bridge_config', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_bridge_config (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_bridge_config PRIMARY KEY,
        bridge_id BIGINT NULL,
        config_type NVARCHAR(32) NULL,
        config_json NVARCHAR(MAX) NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 数据连接（连接器使用的源库连接）
IF OBJECT_ID(N'dbo.connect_sql_connection', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_sql_connection (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_sql_connection PRIMARY KEY,
        name NVARCHAR(255) NULL,
        db_type NVARCHAR(50) NULL,
        host NVARCHAR(255) NULL,
        port INT NULL,
        username NVARCHAR(128) NULL,
        password NVARCHAR(512) NULL,
        [database] NVARCHAR(255) NULL,
        charset NVARCHAR(50) NULL,
        auth_type NVARCHAR(50) NULL,
        [instance] NVARCHAR(255) NULL,
        max_pool_size INT NULL,
        [timeout] INT NULL,
        [status] INT NULL,
        description NVARCHAR(500) NULL,
        del_flag INT NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 全局参数
IF OBJECT_ID(N'dbo.connect_global_properties', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_global_properties (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_global_properties PRIMARY KEY,
        name NVARCHAR(255) NULL,
        prop_key NVARCHAR(255) NULL,
        [value] NVARCHAR(MAX) NULL,
        [type] NVARCHAR(64) NULL,
        del_flag INT NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 技能编排
IF OBJECT_ID(N'dbo.connect_skill', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_skill (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_skill PRIMARY KEY,
        name NVARCHAR(255) NULL,
        [describe] NVARCHAR(500) NULL,
        category NVARCHAR(100) NULL,
        steps NVARCHAR(MAX) NULL,
        input_schema NVARCHAR(MAX) NULL,
        ai_doc NVARCHAR(MAX) NULL,
        is_online INT NULL,
        del_flag INT NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 作业调度
IF OBJECT_ID(N'dbo.connect_job', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_job (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_job PRIMARY KEY,
        name NVARCHAR(255) NULL,
        [type] NVARCHAR(32) NULL,
        [describe] NVARCHAR(500) NULL,
        cron_expr NVARCHAR(128) NULL,
        flow_id BIGINT NULL,
        skill_id BIGINT NULL,
        is_online INT NULL,
        http_url NVARCHAR(1000) NULL,
        http_method NVARCHAR(10) NULL,
        input_params NVARCHAR(MAX) NULL,
        output_params NVARCHAR(MAX) NULL,
        mapping_field NVARCHAR(500) NULL,
        global_properties_id BIGINT NULL,
        http_headers NVARCHAR(MAX) NULL,
        remark NVARCHAR(500) NULL,
        del_flag INT NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 作业执行日志
IF OBJECT_ID(N'dbo.connect_job_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_job_log (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_job_log PRIMARY KEY,
        job_id BIGINT NULL,
        job_name NVARCHAR(255) NULL,
        [status] NVARCHAR(16) NULL,
        [message] NVARCHAR(MAX) NULL,
        create_time NVARCHAR(32) NULL
    )
END;

-- 连接流
IF OBJECT_ID(N'dbo.connect_stream', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_stream (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_stream PRIMARY KEY,
        name NVARCHAR(255) NULL,
        [type] NVARCHAR(64) NULL,
        protocol NVARCHAR(64) NULL,
        [describe] NVARCHAR(500) NULL,
        chart_data NVARCHAR(MAX) NULL,
        is_online INT NULL,
        del_flag INT NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 连接流执行日志
IF OBJECT_ID(N'dbo.connect_stream_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_stream_log (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_stream_log PRIMARY KEY,
        stream_id BIGINT NULL,
        stream_name NVARCHAR(255) NULL,
        [status] NVARCHAR(16) NULL,
        [message] NVARCHAR(MAX) NULL,
        create_time NVARCHAR(32) NULL
    )
END;

-- 连接器版本快照
IF OBJECT_ID(N'dbo.connect_bridge_version', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_bridge_version (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_bridge_version PRIMARY KEY,
        bridge_id BIGINT NULL,
        version_no INT NULL,
        version_name NVARCHAR(50) NULL,
        snapshot NVARCHAR(MAX) NULL,
        change_note NVARCHAR(500) NULL,
        is_current INT NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL
    )
END;

-- 打包（整包导出/导入）
IF OBJECT_ID(N'dbo.connect_bundle', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_bundle (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_bundle PRIMARY KEY,
        name NVARCHAR(255) NULL,
        [version] NVARCHAR(50) NULL,
        content_json NVARCHAR(MAX) NULL,
        remark NVARCHAR(500) NULL,
        create_by NVARCHAR(64) NULL,
        create_time NVARCHAR(32) NULL
    )
END;

-- 消息触发
IF OBJECT_ID(N'dbo.connect_trigger', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_trigger (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_trigger PRIMARY KEY,
        name NVARCHAR(255) NULL,
        match_type NVARCHAR(32) NULL,
        keywords NVARCHAR(MAX) NULL,
        bot_id BIGINT NULL,
        target_bridge_id BIGINT NULL,
        [status] NVARCHAR(16) NULL,
        remark NVARCHAR(500) NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 消息触发日志
IF OBJECT_ID(N'dbo.connect_trigger_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_trigger_log (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_trigger_log PRIMARY KEY,
        trigger_id BIGINT NULL,
        [message] NVARCHAR(MAX) NULL,
        [status] NVARCHAR(16) NULL,
        create_time NVARCHAR(32) NULL
    )
END;

-- 消息触发新增目标连接流（C# 触发器以 StreamId 为目标，spec40）
IF COL_LENGTH(N'dbo.connect_trigger', N'stream_id') IS NULL
BEGIN
    ALTER TABLE dbo.connect_trigger ADD stream_id BIGINT NULL
END;

-- 机器人配置
IF OBJECT_ID(N'dbo.connect_bot_config', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_bot_config (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_bot_config PRIMARY KEY,
        name NVARCHAR(255) NULL,
        bot_type NVARCHAR(32) NULL,
        webhook NVARCHAR(1000) NULL,
        secret NVARCHAR(512) NULL,
        enabled INT NULL,
        remark NVARCHAR(500) NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 机器人推送日志
IF OBJECT_ID(N'dbo.connect_push_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_push_log (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_push_log PRIMARY KEY,
        bot_id BIGINT NULL,
        bot_name NVARCHAR(255) NULL,
        title NVARCHAR(500) NULL,
        content NVARCHAR(MAX) NULL,
        [status] NVARCHAR(16) NULL,
        [message] NVARCHAR(MAX) NULL,
        create_time NVARCHAR(32) NULL
    )
END;

-- 开放平台应用
IF OBJECT_ID(N'dbo.connect_platform_app', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_platform_app (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_platform_app PRIMARY KEY,
        name NVARCHAR(255) NULL,
        app_key NVARCHAR(128) NULL,
        app_secret NVARCHAR(255) NULL,
        callback_url NVARCHAR(1000) NULL,
        [status] NVARCHAR(16) NULL,
        remark NVARCHAR(500) NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- OA ETL 任务
IF OBJECT_ID(N'dbo.connect_oa_etl_task', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_oa_etl_task (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_oa_etl_task PRIMARY KEY,
        name NVARCHAR(255) NULL,
        connection_id BIGINT NULL,
        source_sql NVARCHAR(MAX) NULL,
        target_table NVARCHAR(255) NULL,
        cron_expr NVARCHAR(128) NULL,
        [status] NVARCHAR(16) NULL,
        last_run_time NVARCHAR(32) NULL,
        remark NVARCHAR(500) NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- 企业门户薪资规则
IF OBJECT_ID(N'dbo.connect_salary_rule', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.connect_salary_rule (
        id BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_connect_salary_rule PRIMARY KEY,
        name NVARCHAR(255) NULL,
        rule_type NVARCHAR(64) NULL,
        expression NVARCHAR(MAX) NULL,
        remark NVARCHAR(500) NULL,
        [status] NVARCHAR(16) NULL,
        create_time NVARCHAR(32) NULL,
        update_time NVARCHAR(32) NULL
    )
END;

-- OA 流程 ETL 实例缓存
IF OBJECT_ID(N'dbo.oa_etl_instance', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.oa_etl_instance (
        process_instance_id NVARCHAR(128) NOT NULL CONSTRAINT PK_oa_etl_instance PRIMARY KEY,
        title NVARCHAR(500) NULL,
        [status] NVARCHAR(64) NULL,
        originator NVARCHAR(255) NULL,
        create_time NVARCHAR(32) NULL,
        finished_time NVARCHAR(32) NULL,
        raw_json NVARCHAR(MAX) NULL
    )
END;

