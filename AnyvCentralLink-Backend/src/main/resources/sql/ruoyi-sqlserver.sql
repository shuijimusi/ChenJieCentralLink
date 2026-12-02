-- ============================================================
-- 若依后端（com.ruoyi.*）SQL Server 版表结构 + 基础数据
-- 复制自 RuoYi-springboot3/sql/ry_20260330.sql，表名统一加 ry_ 前缀，
-- 避免与本平台已有的 sys_post / sys_menu / sys_user_role 等表冲突。
-- 脚本幂等：可随应用每次启动重复执行。
-- ============================================================

-- 1、部门表
IF OBJECT_ID(N'dbo.ry_sys_dept', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_dept (
        dept_id     BIGINT IDENTITY(200,1) NOT NULL CONSTRAINT PK_ry_sys_dept PRIMARY KEY,
        parent_id   BIGINT NULL DEFAULT 0,
        ancestors   NVARCHAR(50) NULL DEFAULT '',
        dept_name   NVARCHAR(30) NULL DEFAULT '',
        order_num   INT NULL DEFAULT 0,
        leader      NVARCHAR(20) NULL,
        phone       NVARCHAR(11) NULL,
        email       NVARCHAR(50) NULL,
        status      NCHAR(1) NULL DEFAULT '0',
        del_flag    NCHAR(1) NULL DEFAULT '0',
        create_by   NVARCHAR(64) NULL DEFAULT '',
        create_time DATETIME NULL,
        update_by   NVARCHAR(64) NULL DEFAULT '',
        update_time DATETIME NULL
    )
END;

-- 2、用户表
IF OBJECT_ID(N'dbo.ry_sys_user', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_user (
        user_id         BIGINT IDENTITY(100,1) NOT NULL CONSTRAINT PK_ry_sys_user PRIMARY KEY,
        dept_id         BIGINT NULL,
        user_name       NVARCHAR(30) NOT NULL,
        nick_name       NVARCHAR(30) NOT NULL,
        user_type       NVARCHAR(2) NULL DEFAULT '00',
        email           NVARCHAR(50) NULL DEFAULT '',
        phonenumber     NVARCHAR(11) NULL DEFAULT '',
        sex             NCHAR(1) NULL DEFAULT '0',
        avatar          NVARCHAR(100) NULL DEFAULT '',
        password        NVARCHAR(100) NULL DEFAULT '',
        status          NCHAR(1) NULL DEFAULT '0',
        del_flag        NCHAR(1) NULL DEFAULT '0',
        login_ip        NVARCHAR(128) NULL DEFAULT '',
        login_date      DATETIME NULL,
        pwd_update_date DATETIME NULL,
        create_by       NVARCHAR(64) NULL DEFAULT '',
        create_time     DATETIME NULL,
        update_by       NVARCHAR(64) NULL DEFAULT '',
        update_time     DATETIME NULL,
        remark          NVARCHAR(500) NULL
    )
END;

-- 3、岗位表
IF OBJECT_ID(N'dbo.ry_sys_post', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_post (
        post_id     BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_ry_sys_post PRIMARY KEY,
        post_code   NVARCHAR(64) NOT NULL,
        post_name   NVARCHAR(50) NOT NULL,
        post_sort   INT NOT NULL,
        status      NCHAR(1) NOT NULL,
        create_by   NVARCHAR(64) NULL DEFAULT '',
        create_time DATETIME NULL,
        update_by   NVARCHAR(64) NULL DEFAULT '',
        update_time DATETIME NULL,
        remark      NVARCHAR(500) NULL
    )
END;

-- 4、角色表
IF OBJECT_ID(N'dbo.ry_sys_role', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_role (
        role_id             BIGINT IDENTITY(100,1) NOT NULL CONSTRAINT PK_ry_sys_role PRIMARY KEY,
        role_name           NVARCHAR(30) NOT NULL,
        role_key            NVARCHAR(100) NOT NULL,
        role_sort           INT NOT NULL,
        data_scope          NCHAR(1) NULL DEFAULT '1',
        menu_check_strictly BIT NULL DEFAULT 1,
        dept_check_strictly BIT NULL DEFAULT 1,
        status              NCHAR(1) NOT NULL,
        del_flag            NCHAR(1) NULL DEFAULT '0',
        create_by           NVARCHAR(64) NULL DEFAULT '',
        create_time         DATETIME NULL,
        update_by           NVARCHAR(64) NULL DEFAULT '',
        update_time         DATETIME NULL,
        remark              NVARCHAR(500) NULL
    )
END;

-- 5、菜单表
IF OBJECT_ID(N'dbo.ry_sys_menu', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_menu (
        menu_id     BIGINT IDENTITY(2000,1) NOT NULL CONSTRAINT PK_ry_sys_menu PRIMARY KEY,
        menu_name   NVARCHAR(50) NOT NULL,
        parent_id   BIGINT NULL DEFAULT 0,
        order_num   INT NULL DEFAULT 0,
        path        NVARCHAR(200) NULL DEFAULT '',
        component   NVARCHAR(255) NULL,
        [query]     NVARCHAR(255) NULL,
        route_name  NVARCHAR(50) NULL DEFAULT '',
        is_frame    INT NULL DEFAULT 1,
        is_cache    INT NULL DEFAULT 0,
        menu_type   NCHAR(1) NULL DEFAULT '',
        visible     NCHAR(1) NULL DEFAULT '0',
        status      NCHAR(1) NULL DEFAULT '0',
        perms       NVARCHAR(100) NULL,
        icon        NVARCHAR(100) NULL DEFAULT '#',
        create_by   NVARCHAR(64) NULL DEFAULT '',
        create_time DATETIME NULL,
        update_by   NVARCHAR(64) NULL DEFAULT '',
        update_time DATETIME NULL,
        remark      NVARCHAR(500) NULL DEFAULT ''
    )
END;

-- 6、用户-角色 / 7、角色-菜单 / 8、角色-部门 / 9、用户-岗位
IF OBJECT_ID(N'dbo.ry_sys_user_role', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_user_role (
        user_id BIGINT NOT NULL,
        role_id BIGINT NOT NULL,
        CONSTRAINT PK_ry_sys_user_role PRIMARY KEY (user_id, role_id)
    )
END;

IF OBJECT_ID(N'dbo.ry_sys_role_menu', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_role_menu (
        role_id BIGINT NOT NULL,
        menu_id BIGINT NOT NULL,
        CONSTRAINT PK_ry_sys_role_menu PRIMARY KEY (role_id, menu_id)
    )
END;

IF OBJECT_ID(N'dbo.ry_sys_role_dept', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_role_dept (
        role_id BIGINT NOT NULL,
        dept_id BIGINT NOT NULL,
        CONSTRAINT PK_ry_sys_role_dept PRIMARY KEY (role_id, dept_id)
    )
END;

IF OBJECT_ID(N'dbo.ry_sys_user_post', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_user_post (
        user_id BIGINT NOT NULL,
        post_id BIGINT NOT NULL,
        CONSTRAINT PK_ry_sys_user_post PRIMARY KEY (user_id, post_id)
    )
END;

-- 10、操作日志
IF OBJECT_ID(N'dbo.ry_sys_oper_log', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_oper_log (
        oper_id        BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_ry_sys_oper_log PRIMARY KEY,
        title          NVARCHAR(50) NULL,
        business_type  INT NULL DEFAULT 0,
        method         NVARCHAR(200) NULL,
        request_method NVARCHAR(10) NULL,
        operator_type  INT NULL DEFAULT 0,
        oper_name      NVARCHAR(50) NULL,
        dept_name      NVARCHAR(50) NULL,
        oper_url       NVARCHAR(255) NULL,
        oper_ip        NVARCHAR(128) NULL,
        oper_location  NVARCHAR(255) NULL,
        oper_param     NVARCHAR(2000) NULL,
        json_result    NVARCHAR(2000) NULL,
        status         INT NULL DEFAULT 0,
        error_msg      NVARCHAR(2000) NULL,
        oper_time      DATETIME NULL,
        cost_time      BIGINT NULL DEFAULT 0
    )
END;

-- 11、字典类型 / 12、字典数据
IF OBJECT_ID(N'dbo.ry_sys_dict_type', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_dict_type (
        dict_id     BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_ry_sys_dict_type PRIMARY KEY,
        dict_name   NVARCHAR(100) NULL,
        dict_type   NVARCHAR(100) NULL,
        status      NCHAR(1) NULL DEFAULT '0',
        create_by   NVARCHAR(64) NULL DEFAULT '',
        create_time DATETIME NULL,
        update_by   NVARCHAR(64) NULL DEFAULT '',
        update_time DATETIME NULL,
        remark      NVARCHAR(500) NULL
    )
END;

IF OBJECT_ID(N'dbo.ry_sys_dict_data', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_dict_data (
        dict_code   BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_ry_sys_dict_data PRIMARY KEY,
        dict_sort   INT NULL DEFAULT 0,
        dict_label  NVARCHAR(100) NULL,
        dict_value  NVARCHAR(100) NULL,
        dict_type   NVARCHAR(100) NULL,
        css_class   NVARCHAR(100) NULL,
        list_class  NVARCHAR(100) NULL,
        is_default  NCHAR(1) NULL DEFAULT 'N',
        status      NCHAR(1) NULL DEFAULT '0',
        create_by   NVARCHAR(64) NULL DEFAULT '',
        create_time DATETIME NULL,
        update_by   NVARCHAR(64) NULL DEFAULT '',
        update_time DATETIME NULL,
        remark      NVARCHAR(500) NULL
    )
END;

-- 13、参数配置
IF OBJECT_ID(N'dbo.ry_sys_config', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_config (
        config_id    BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_ry_sys_config PRIMARY KEY,
        config_name  NVARCHAR(100) NULL,
        config_key   NVARCHAR(100) NULL,
        config_value NVARCHAR(500) NULL,
        config_type  NCHAR(1) NULL DEFAULT 'N',
        create_by    NVARCHAR(64) NULL DEFAULT '',
        create_time  DATETIME NULL,
        update_by    NVARCHAR(64) NULL DEFAULT '',
        update_time  DATETIME NULL,
        remark       NVARCHAR(500) NULL
    )
END;

-- 14、登录日志
IF OBJECT_ID(N'dbo.ry_sys_logininfor', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_logininfor (
        info_id        BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_ry_sys_logininfor PRIMARY KEY,
        user_name      NVARCHAR(50) NULL,
        ipaddr         NVARCHAR(128) NULL,
        login_location NVARCHAR(255) NULL,
        browser        NVARCHAR(50) NULL,
        os             NVARCHAR(50) NULL,
        status         NCHAR(1) NULL DEFAULT '0',
        msg            NVARCHAR(255) NULL,
        login_time     DATETIME NULL
    )
END;

-- 15、通知公告 / 16、通知公告已读
IF OBJECT_ID(N'dbo.ry_sys_notice', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_notice (
        notice_id      BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_ry_sys_notice PRIMARY KEY,
        notice_title   NVARCHAR(50) NOT NULL,
        notice_type    NCHAR(1) NOT NULL,
        notice_content NVARCHAR(MAX) NULL,
        status         NCHAR(1) NULL DEFAULT '0',
        create_by      NVARCHAR(64) NULL DEFAULT '',
        create_time    DATETIME NULL,
        update_by      NVARCHAR(64) NULL DEFAULT '',
        update_time    DATETIME NULL,
        remark         NVARCHAR(255) NULL
    )
END;

IF OBJECT_ID(N'dbo.ry_sys_notice_read', N'U') IS NULL
BEGIN
    CREATE TABLE dbo.ry_sys_notice_read (
        read_id   BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT PK_ry_sys_notice_read PRIMARY KEY,
        notice_id BIGINT NOT NULL,
        user_id   BIGINT NOT NULL,
        read_time DATETIME NULL
    )
END;

-- ============================================================
-- 基础数据（仅当表为空时写入）
-- ============================================================

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_dept)
BEGIN
    SET IDENTITY_INSERT dbo.ry_sys_dept ON;
    INSERT INTO dbo.ry_sys_dept (dept_id, parent_id, ancestors, dept_name, order_num, leader, phone, email, status, del_flag, create_by, create_time, update_by, update_time) VALUES
    (100, 0,   '0',          N'若依科技',   0, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (101, 100, '0,100',      N'深圳总公司', 1, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (102, 100, '0,100',      N'长沙分公司', 2, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (103, 101, '0,100,101',  N'研发部门',   1, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (104, 101, '0,100,101',  N'市场部门',   2, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (105, 101, '0,100,101',  N'测试部门',   3, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (106, 101, '0,100,101',  N'财务部门',   4, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (107, 101, '0,100,101',  N'运维部门',   5, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (108, 102, '0,100,102',  N'市场部门',   1, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL),
    (109, 102, '0,100,102',  N'财务部门',   2, N'若依', '15888888888', 'ry@qq.com', '0', '0', 'admin', GETDATE(), '', NULL);
    SET IDENTITY_INSERT dbo.ry_sys_dept OFF;
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_user)
BEGIN
    SET IDENTITY_INSERT dbo.ry_sys_user ON;
    -- 密码均为 admin123
    INSERT INTO dbo.ry_sys_user (user_id, dept_id, user_name, nick_name, user_type, email, phonenumber, sex, avatar, password, status, del_flag, login_ip, login_date, pwd_update_date, create_by, create_time, update_by, update_time, remark) VALUES
    (1, 103, N'admin', N'若依', '00', 'ry@163.com', '15888888888', '1', '', '$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2', '0', '0', '127.0.0.1', GETDATE(), GETDATE(), 'admin', GETDATE(), '', NULL, N'管理员'),
    (2, 105, N'ry',    N'若依', '00', 'ry@qq.com',  '15666666666', '1', '', '$2a$10$7JB720yubVSZvUI0rEqK/.VqGOZTH.ulu33dHOiBE8ByOhJIrdAu2', '0', '0', '127.0.0.1', GETDATE(), GETDATE(), 'admin', GETDATE(), '', NULL, N'测试员');
    SET IDENTITY_INSERT dbo.ry_sys_user OFF;
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_post)
BEGIN
    INSERT INTO dbo.ry_sys_post (post_code, post_name, post_sort, status, create_by, create_time, update_by, update_time, remark) VALUES
    ('ceo',  N'董事长',   1, '0', 'admin', GETDATE(), '', NULL, N''),
    ('se',   N'项目经理', 2, '0', 'admin', GETDATE(), '', NULL, N''),
    ('hr',   N'人力资源', 3, '0', 'admin', GETDATE(), '', NULL, N''),
    ('user', N'普通员工', 4, '0', 'admin', GETDATE(), '', NULL, N'');
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_role)
BEGIN
    SET IDENTITY_INSERT dbo.ry_sys_role ON;
    INSERT INTO dbo.ry_sys_role (role_id, role_name, role_key, role_sort, data_scope, menu_check_strictly, dept_check_strictly, status, del_flag, create_by, create_time, update_by, update_time, remark) VALUES
    (1, N'超级管理员', 'admin',  1, '1', 1, 1, '0', '0', 'admin', GETDATE(), '', NULL, N'超级管理员'),
    (2, N'普通角色',   'common', 2, '2', 1, 1, '0', '0', 'admin', GETDATE(), '', NULL, N'普通角色');
    SET IDENTITY_INSERT dbo.ry_sys_role OFF;
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_menu)
BEGIN
    SET IDENTITY_INSERT dbo.ry_sys_menu ON;
    INSERT INTO dbo.ry_sys_menu (menu_id, menu_name, parent_id, order_num, path, component, [query], route_name, is_frame, is_cache, menu_type, visible, status, perms, icon, create_by, create_time, update_by, update_time, remark) VALUES
    (1, N'系统管理', 0, 1, 'system', NULL, '', '', 1, 0, 'M', '0', '0', '', 'system', 'admin', GETDATE(), '', NULL, N'系统管理目录'),
    (2, N'系统监控', 0, 2, 'monitor', NULL, '', '', 1, 0, 'M', '0', '0', '', 'monitor', 'admin', GETDATE(), '', NULL, N'系统监控目录'),
    (3, N'系统工具', 0, 3, 'tool', NULL, '', '', 1, 0, 'M', '0', '0', '', 'tool', 'admin', GETDATE(), '', NULL, N'系统工具目录'),
    (4, N'若依官网', 0, 4, 'http://ruoyi.vip', NULL, '', '', 0, 0, 'M', '0', '0', '', 'guide', 'admin', GETDATE(), '', NULL, N'若依官网地址'),
    (100, N'用户管理', 1, 1, 'user', 'system/user/index', '', '', 1, 0, 'C', '0', '0', 'system:user:list', 'user', 'admin', GETDATE(), '', NULL, N'用户管理菜单'),
    (101, N'角色管理', 1, 2, 'role', 'system/role/index', '', '', 1, 0, 'C', '0', '0', 'system:role:list', 'peoples', 'admin', GETDATE(), '', NULL, N'角色管理菜单'),
    (102, N'菜单管理', 1, 3, 'menu', 'system/menu/index', '', '', 1, 0, 'C', '0', '0', 'system:menu:list', 'tree-table', 'admin', GETDATE(), '', NULL, N'菜单管理菜单'),
    (103, N'部门管理', 1, 4, 'dept', 'system/dept/index', '', '', 1, 0, 'C', '0', '0', 'system:dept:list', 'tree', 'admin', GETDATE(), '', NULL, N'部门管理菜单'),
    (104, N'岗位管理', 1, 5, 'post', 'system/post/index', '', '', 1, 0, 'C', '0', '0', 'system:post:list', 'post', 'admin', GETDATE(), '', NULL, N'岗位管理菜单'),
    (105, N'字典管理', 1, 6, 'dict', 'system/dict/index', '', '', 1, 0, 'C', '0', '0', 'system:dict:list', 'dict', 'admin', GETDATE(), '', NULL, N'字典管理菜单'),
    (106, N'参数设置', 1, 7, 'config', 'system/config/index', '', '', 1, 0, 'C', '0', '0', 'system:config:list', 'edit', 'admin', GETDATE(), '', NULL, N'参数设置菜单'),
    (107, N'通知公告', 1, 8, 'notice', 'system/notice/index', '', '', 1, 0, 'C', '0', '0', 'system:notice:list', 'message', 'admin', GETDATE(), '', NULL, N'通知公告菜单'),
    (108, N'日志管理', 1, 9, 'log', '', '', '', 1, 0, 'M', '0', '0', '', 'log', 'admin', GETDATE(), '', NULL, N'日志管理菜单'),
    (109, N'在线用户', 2, 1, 'online', 'monitor/online/index', '', '', 1, 0, 'C', '0', '0', 'monitor:online:list', 'online', 'admin', GETDATE(), '', NULL, N'在线用户菜单'),
    (110, N'定时任务', 2, 2, 'job', 'monitor/job/index', '', '', 1, 0, 'C', '0', '0', 'monitor:job:list', 'job', 'admin', GETDATE(), '', NULL, N'定时任务菜单'),
    (112, N'服务监控', 2, 4, 'server', 'monitor/server/index', '', '', 1, 0, 'C', '0', '0', 'monitor:server:list', 'server', 'admin', GETDATE(), '', NULL, N'服务监控菜单'),
    (113, N'缓存监控', 2, 5, 'cache', 'monitor/cache/index', '', '', 1, 0, 'C', '0', '0', 'monitor:cache:list', 'redis', 'admin', GETDATE(), '', NULL, N'缓存监控菜单'),
    (115, N'表单构建', 3, 1, 'build', 'tool/build/index', '', '', 1, 0, 'C', '0', '0', 'tool:build:list', 'build', 'admin', GETDATE(), '', NULL, N'表单构建菜单'),
    (116, N'代码生成', 3, 2, 'gen', 'tool/gen/index', '', '', 1, 0, 'C', '0', '0', 'tool:gen:list', 'code', 'admin', GETDATE(), '', NULL, N'代码生成菜单'),
    (117, N'系统接口', 3, 3, 'swagger', 'tool/swagger/index', '', '', 1, 0, 'C', '0', '0', 'tool:swagger:list', 'swagger', 'admin', GETDATE(), '', NULL, N'系统接口菜单'),
    (500, N'操作日志', 108, 1, 'operlog', 'monitor/operlog/index', '', '', 1, 0, 'C', '0', '0', 'monitor:operlog:list', 'form', 'admin', GETDATE(), '', NULL, N'操作日志菜单'),
    (501, N'登录日志', 108, 2, 'logininfor', 'monitor/logininfor/index', '', '', 1, 0, 'C', '0', '0', 'monitor:logininfor:list', 'logininfor', 'admin', GETDATE(), '', NULL, N'登录日志菜单');
    SET IDENTITY_INSERT dbo.ry_sys_menu OFF;
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_user_role)
BEGIN
    INSERT INTO dbo.ry_sys_user_role (user_id, role_id) VALUES (1, 1), (2, 2);
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_role_menu)
BEGIN
    INSERT INTO dbo.ry_sys_role_menu (role_id, menu_id)
    SELECT 2, menu_id FROM dbo.ry_sys_menu;
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_user_post)
BEGIN
    INSERT INTO dbo.ry_sys_user_post (user_id, post_id) VALUES (1, 1);
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_config)
BEGIN
    INSERT INTO dbo.ry_sys_config (config_name, config_key, config_value, config_type, create_by, create_time, update_by, update_time, remark) VALUES
    (N'主框架页-默认皮肤样式名称', 'sys.index.skinName', 'skin-blue', 'Y', 'admin', GETDATE(), '', NULL, N'蓝色 skin-blue、绿色 skin-green、紫色 skin-purple、红色 skin-red、黄色 skin-yellow'),
    (N'用户管理-账号初始密码', 'sys.user.initPassword', '123456', 'Y', 'admin', GETDATE(), '', NULL, N'初始化密码 123456'),
    (N'主框架页-侧边栏主题', 'sys.index.sideTheme', 'theme-dark', 'Y', 'admin', GETDATE(), '', NULL, N'深色主题theme-dark，浅色主题theme-light'),
    (N'账号自助-验证码开关', 'sys.account.captchaEnabled', 'false', 'Y', 'admin', GETDATE(), '', NULL, N'是否开启验证码功能（true开启，false关闭）');
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_dict_type)
BEGIN
    INSERT INTO dbo.ry_sys_dict_type (dict_name, dict_type, status, create_by, create_time, update_by, update_time, remark) VALUES
    (N'用户性别', 'sys_user_sex', '0', 'admin', GETDATE(), '', NULL, N'用户性别列表'),
    (N'菜单状态', 'sys_show_hide', '0', 'admin', GETDATE(), '', NULL, N'菜单状态列表'),
    (N'系统开关', 'sys_normal_disable', '0', 'admin', GETDATE(), '', NULL, N'系统开关列表'),
    (N'系统是否', 'sys_yes_no', '0', 'admin', GETDATE(), '', NULL, N'系统是否列表'),
    (N'通知类型', 'sys_notice_type', '0', 'admin', GETDATE(), '', NULL, N'通知类型列表'),
    (N'通知状态', 'sys_notice_status', '0', 'admin', GETDATE(), '', NULL, N'通知状态列表'),
    (N'操作类型', 'sys_oper_type', '0', 'admin', GETDATE(), '', NULL, N'操作类型列表'),
    (N'系统状态', 'sys_common_status', '0', 'admin', GETDATE(), '', NULL, N'登录状态列表');
END;

IF NOT EXISTS (SELECT 1 FROM dbo.ry_sys_dict_data)
BEGIN
    INSERT INTO dbo.ry_sys_dict_data (dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, status, create_by, create_time, update_by, update_time, remark) VALUES
    (1, N'男', '0', 'sys_user_sex', '', '', 'Y', '0', 'admin', GETDATE(), '', NULL, N'性别男'),
    (2, N'女', '1', 'sys_user_sex', '', '', 'N', '0', 'admin', GETDATE(), '', NULL, N'性别女'),
    (3, N'未知', '2', 'sys_user_sex', '', '', 'N', '0', 'admin', GETDATE(), '', NULL, N'性别未知'),
    (1, N'显示', '0', 'sys_show_hide', '', 'primary', 'Y', '0', 'admin', GETDATE(), '', NULL, N'显示菜单'),
    (2, N'隐藏', '1', 'sys_show_hide', '', 'danger', 'N', '0', 'admin', GETDATE(), '', NULL, N'隐藏菜单'),
    (1, N'正常', '0', 'sys_normal_disable', '', 'primary', 'Y', '0', 'admin', GETDATE(), '', NULL, N'正常状态'),
    (2, N'停用', '1', 'sys_normal_disable', '', 'danger', 'N', '0', 'admin', GETDATE(), '', NULL, N'停用状态'),
    (1, N'是', 'Y', 'sys_yes_no', '', 'primary', 'Y', '0', 'admin', GETDATE(), '', NULL, N'系统默认是'),
    (2, N'否', 'N', 'sys_yes_no', '', 'danger', 'N', '0', 'admin', GETDATE(), '', NULL, N'系统默认否'),
    (1, N'通知', '1', 'sys_notice_type', '', 'warning', 'Y', '0', 'admin', GETDATE(), '', NULL, N'通知'),
    (2, N'公告', '2', 'sys_notice_type', '', 'success', 'N', '0', 'admin', GETDATE(), '', NULL, N'公告'),
    (1, N'正常', '0', 'sys_notice_status', '', 'primary', 'Y', '0', 'admin', GETDATE(), '', NULL, N'正常状态'),
    (2, N'关闭', '1', 'sys_notice_status', '', 'danger', 'N', '0', 'admin', GETDATE(), '', NULL, N'关闭状态'),
    (1, N'新增', '1', 'sys_oper_type', '', 'info', 'N', '0', 'admin', GETDATE(), '', NULL, N'新增操作'),
    (2, N'修改', '2', 'sys_oper_type', '', 'info', 'N', '0', 'admin', GETDATE(), '', NULL, N'修改操作'),
    (3, N'删除', '3', 'sys_oper_type', '', 'danger', 'N', '0', 'admin', GETDATE(), '', NULL, N'删除操作'),
    (1, N'成功', '0', 'sys_common_status', '', 'primary', 'N', '0', 'admin', GETDATE(), '', NULL, N'正常状态'),
    (2, N'失败', '1', 'sys_common_status', '', 'danger', 'N', '0', 'admin', GETDATE(), '', NULL, N'停用状态');
END;
