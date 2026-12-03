package com.anyvcentrallink.server.config;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SysMenuEntity;
import com.anyvcentrallink.server.repository.SysMenuRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 首次启动时把平台现有页面写入 sys_menu，之后菜单由数据库驱动（菜单管理页可维护）。
 * 仅在表为空时执行，不覆盖用户调整。
 */
@Component
@Order(100)
@RequiredArgsConstructor
public class SysMenuBootstrap implements ApplicationRunner {

    private final SysMenuRepository repo;

    @Override
    public void run(ApplicationArguments args) {
        if (repo.count() > 0) {
            ensureExtraMenus();
            return;
        }
        List<SysMenuEntity> menus = new ArrayList<>();

        int dataSpace = add(menus, 0, "数据空间", "M", "/dataspace", "DatabaseOutlined", 3);
        int dataCenter = add(menus, dataSpace, "数据中心", "M", "", "TableOutlined", 1);
        add(menus, dataCenter, "企业数据", "C", "/dataspace/data-center/enterprise-data", "TableOutlined", 1);
        add(menus, dataCenter, "数据源数据", "C", "/dataspace/data-center/source-data", "DatabaseOutlined", 2);
        add(menus, dataCenter, "自建数据", "C", "/dataspace/data-center/custom-data", "DatabaseOutlined", 3);
        int governance = add(menus, dataSpace, "数据治理", "M", "", "SwapOutlined", 2);
        add(menus, governance, "执行日志", "C", "/dataspace/smds-lite/runs", "FileTextOutlined", 1);

        int appManage = add(menus, 0, "应用管理", "M", "/app-publish", "CloudUploadOutlined", 1);
        int appGroup = add(menus, appManage, "应用管理", "M", "", "AppstoreOutlined", 1);
        add(menus, appGroup, "应用管理", "C", "/app-publish-manage", "CloudUploadOutlined", 1);
        add(menus, appGroup, "应用下载管理", "C", "/app-download-manage", "DownloadOutlined", 2);

        int mcp = add(menus, 0, "中控连接", "M", "/mcp-manage", "ApiOutlined", 2);
        int mcpGroup = add(menus, mcp, "MCP管理", "M", "", "ApiOutlined", 1);
        add(menus, mcpGroup, "工具管理", "C", "/mcp-manage/tools", "ApiOutlined", 1);
        add(menus, mcpGroup, "调用日志", "C", "/mcp-manage/logs", "FileTextOutlined", 2);
        add(menus, mcpGroup, "自进化监控", "C", "/mcp-manage/suggestions", "ThunderboltOutlined", 3);
        add(menus, mcpGroup, "MCP参数配置", "C", "/mcp-manage/settings", "SettingOutlined", 4);

        int connector = add(menus, mcp, "连接器", "M", "", "LinkOutlined", 2);
        add(menus, connector, "连接器管理", "C", "/mcp-connect/bridges", "ApiOutlined", 1);
        add(menus, connector, "数据连接", "C", "/mcp-connect/connections", "DatabaseOutlined", 2);
        add(menus, connector, "定时任务", "C", "/mcp-connect/jobs", "ClockCircleOutlined", 3);
        add(menus, connector, "连接流", "C", "/mcp-connect/streams", "SwapOutlined", 4);

        int paramGroup = add(menus, mcp, "参数管理", "M", "", "SettingOutlined", 3);
        add(menus, paramGroup, "开放平台", "C", "/mcp-connect/platform", "ApiOutlined", 1);
        add(menus, paramGroup, "全局参数", "C", "/mcp-connect/properties", "SettingOutlined", 2);

        int thirdGroup = add(menus, mcp, "第三方连接", "M", "", "SoundOutlined", 4);
        add(menus, thirdGroup, "消息触发", "C", "/mcp-connect/triggers", "SwapOutlined", 1);
        add(menus, thirdGroup, "机器人配置", "C", "/mcp-connect/bots", "SoundOutlined", 2);
        add(menus, thirdGroup, "OA ETL", "C", "/mcp-connect/oa-etl", "SwapOutlined", 3);

        int settings = add(menus, 0, "系统管理", "M", "/settings", "SettingOutlined", 4);
        add(menus, settings, "系统概览", "C", "/settings/overview", "HomeOutlined", 1);

        int org = add(menus, settings, "组织与权限", "M", "", "TeamOutlined", 2);
        add(menus, org, "用户管理", "C", "/settings/users", "TeamOutlined", 1);
        add(menus, org, "部门管理", "C", "/settings/departments", "BankOutlined", 2);
        add(menus, org, "岗位管理", "C", "/settings/posts", "IdcardOutlined", 3);
        add(menus, org, "权限管理", "C", "/settings/permissions", "SafetyCertificateOutlined", 4);
        add(menus, org, "企业设置", "C", "/settings/organization", "BankOutlined", 5);

        int tools = add(menus, settings, "系统工具", "M", "", "ToolOutlined", 3);
        add(menus, tools, "字典管理", "C", "/settings/dicts", "BookOutlined", 1);
        add(menus, tools, "参数设置", "C", "/settings/configs", "SettingOutlined", 2);
        add(menus, tools, "通知公告", "C", "/settings/notices", "SoundOutlined", 3);
        add(menus, tools, "定时任务", "C", "/settings/jobs", "ClockCircleOutlined", 4);
        add(menus, tools, "菜单管理", "C", "/settings/menus", "MenuOutlined", 5);

        int connect = add(menus, settings, "连接与授权", "M", "", "LinkOutlined", 4);
        add(menus, connect, "数据库连接", "C", "/settings/data-connections", "DatabaseOutlined", 1);

        int monitor = add(menus, settings, "日志监控", "M", "", "AuditOutlined", 5);
        add(menus, monitor, "登录日志", "C", "/settings/logs/login", "LoginOutlined", 1);
        add(menus, monitor, "操作日志", "C", "/settings/logs/audit", "AuditOutlined", 2);
        add(menus, monitor, "在线用户", "C", "/settings/online-users", "TeamOutlined", 3);

        int system = add(menus, settings, "系统", "M", "", "DeleteOutlined", 6);
        add(menus, system, "回收站", "C", "/settings/recycle-bin", "DeleteOutlined", 1);

        repo.saveAll(menus);
        ensureExtraMenus();
    }

    /** 后续版本新增的页面（角色权限、代码生成、中控连接子模块）按路径幂等补齐，不影响已有菜单。 */
    private void ensureExtraMenus() {
        removeDeprecatedMenus();
        ensureConnectNav();
        SysMenuEntity dataSpace = repo.findFirstByPath("/dataspace").orElse(null);
        if (dataSpace != null) {
            SysMenuEntity dataCenter = findGroup("数据中心", dataSpace.getMenuId());
            if (dataCenter != null) {
                ensureLeaf(dataCenter.getMenuId(), "同步增量日志", "/dataspace/data-center/sync-logs", "FileTextOutlined", 4);
            }
        }
        SysMenuEntity settings = findGroup("系统管理", 0);
        if (settings == null) {
            backfillPerms();
            return;
        }
        SysMenuEntity org = findGroup("组织与权限", settings.getMenuId());
        if (org != null) {
            // 角色权限已拆分并入用户管理（用户授权）与角色管理（菜单权限）页签，不再单独建菜单
        }
        SysMenuEntity tools = findGroup("系统工具", settings.getMenuId());
        if (tools != null) {
            ensureLeaf(tools.getMenuId(), "代码生成", "/settings/codegen", "CodeOutlined", 6);
        }
        backfillPerms();
    }

    /**
     * 中控连接（spec38 / spec108）：保留顶级入口，内部按分组重排 ——
     * MCP管理四页置首 → 连接器 → 参数管理（开放平台 + 全局参数）→ 第三方连接（消息触发 / 机器人配置 / OA ETL）。
     * 根下不再挂裸叶子，左侧原本自动生成的「中控连接」分组因此取消。
     */
    private void ensureConnectNav() {
        SysMenuEntity root = repo.findFirstByPath("/mcp-manage").orElse(null);
        if (root == null) {
            return;
        }
        if (!"中控连接".equals(root.getMenuName()) || root.getOrderNum() == null || root.getOrderNum() != 2) {
            root.setMenuName("中控连接");
            root.setOrderNum(2);
            repo.save(root);
        }
        reorderRoot("/app-publish", 1);
        reorderRoot("/dataspace", 3);
        reorderRoot("/settings", 4);

        int rootId = root.getMenuId();
        int mcpGroup = ensureGroup(rootId, "MCP管理", "ApiOutlined", 1);
        ensurePlacedLeaf(mcpGroup, "工具管理", "/mcp-manage/tools", "ApiOutlined", 1);
        ensurePlacedLeaf(mcpGroup, "调用日志", "/mcp-manage/logs", "FileTextOutlined", 2);
        ensurePlacedLeaf(mcpGroup, "自进化监控", "/mcp-manage/suggestions", "ThunderboltOutlined", 3);
        ensurePlacedLeaf(mcpGroup, "MCP参数配置", "/mcp-manage/settings", "SettingOutlined", 4);
        // spec109：自进化建议 → 自进化监控；全局参数 → MCP参数配置（已存在的库同样改名）
        renameLeaf("/mcp-manage/suggestions", "自进化监控");
        renameLeaf("/mcp-manage/settings", "MCP参数配置");

        int connector = ensureGroup(rootId, "连接器", "LinkOutlined", 2);
        ensurePlacedLeaf(connector, "连接器管理", "/mcp-connect/bridges", "ApiOutlined", 1);
        ensurePlacedLeaf(connector, "数据连接", "/mcp-connect/connections", "DatabaseOutlined", 2);
        ensurePlacedLeaf(connector, "定时任务", "/mcp-connect/jobs", "ClockCircleOutlined", 3);
        ensurePlacedLeaf(connector, "连接流", "/mcp-connect/streams", "SwapOutlined", 4);
        // spec86：「作业调度」改名为「定时任务」，已存在的库同样改名
        renameLeaf("/mcp-connect/jobs", "定时任务");

        // spec108：开放平台与连接器下的全局参数合并为「参数管理」，排在连接器之后
        int paramGroup = ensureGroup(rootId, "参数管理", "SettingOutlined", 3);
        ensurePlacedLeaf(paramGroup, "开放平台", "/mcp-connect/platform", "ApiOutlined", 1);
        ensurePlacedLeaf(paramGroup, "全局参数", "/mcp-connect/properties", "SettingOutlined", 2);

        // spec108：消息与机器人改名为第三方连接，并接收 OA ETL
        int thirdGroup = ensureRenamedGroup(rootId, "消息与机器人", "第三方连接", "SoundOutlined", 4);
        ensurePlacedLeaf(thirdGroup, "消息触发", "/mcp-connect/triggers", "SwapOutlined", 1);
        ensurePlacedLeaf(thirdGroup, "机器人配置", "/mcp-connect/bots", "SoundOutlined", 2);
        ensurePlacedLeaf(thirdGroup, "OA ETL", "/mcp-connect/oa-etl", "SwapOutlined", 3);
    }

    /** 叶子不存在则新建，已存在则移动到指定分组并设定顺序。 */
    private void ensurePlacedLeaf(int parentId, String name, String path, String icon, int order) {
        if (repo.findFirstByPath(path).isEmpty()) {
            add(new ArrayList<>(), parentId, name, "C", path, icon, order);
            return;
        }
        repo.findFirstByPath(path).ifPresent(menu -> {
            boolean changed = false;
            if (menu.getParentId() == null || !menu.getParentId().equals(parentId)) {
                menu.setParentId(parentId);
                changed = true;
            }
            if (menu.getOrderNum() == null || !menu.getOrderNum().equals(order)) {
                menu.setOrderNum(order);
                changed = true;
            }
            if (changed) {
                repo.save(menu);
            }
        });
    }

    /** 旧名分组原地改名（如 消息与机器人 → 第三方连接）；不存在时按新名新建。 */
    private int ensureRenamedGroup(int parentId, String legacyName, String newName, String icon, int order) {
        SysMenuEntity legacy = findGroup(legacyName, parentId);
        if (legacy == null) {
            return ensureGroup(parentId, newName, icon, order);
        }
        boolean changed = false;
        if (!newName.equals(legacy.getMenuName())) {
            legacy.setMenuName(newName);
            changed = true;
        }
        if (legacy.getOrderNum() == null || !legacy.getOrderNum().equals(order)) {
            legacy.setOrderNum(order);
            changed = true;
        }
        if (changed) {
            repo.save(legacy);
        }
        return legacy.getMenuId();
    }

    /** 按路径把已有菜单改成指定名称（spec86：作业调度 → 定时任务）。 */
    private void renameLeaf(String path, String name) {
        repo.findFirstByPath(path).ifPresent(menu -> {
            if (!name.equals(menu.getMenuName())) {
                menu.setMenuName(name);
                repo.save(menu);
            }
        });
    }

    private void reorderRoot(String path, int order) {
        repo.findFirstByPath(path).ifPresent(menu -> {
            if (menu.getOrderNum() == null || menu.getOrderNum() != order) {
                menu.setOrderNum(order);
                repo.save(menu);
            }
        });
    }

    private int ensureGroup(int parentId, String name, String icon, int order) {
        SysMenuEntity existing = findGroup(name, parentId);
        if (existing != null) {
            return existing.getMenuId();
        }
        return add(new ArrayList<>(), parentId, name, "M", "", icon, order);
    }

    /** 给系统管理菜单补齐权限标识（已有值不覆盖），供按钮级权限使用。 */
    private void backfillPerms() {
        Map<String, String> perms = new LinkedHashMap<>();
        perms.put("/settings/users", "system:user:list");
        perms.put("/settings/departments", "system:dept:list");
        perms.put("/settings/posts", "system:post:list");
        perms.put("/settings/permissions", "system:permission:list");
        perms.put("/settings/organization", "system:org:list");
        perms.put("/settings/dicts", "system:dict:list");
        perms.put("/settings/configs", "system:config:list");
        perms.put("/settings/notices", "system:notice:list");
        perms.put("/settings/jobs", "system:job:list");
        perms.put("/settings/menus", "system:menu:list");
        perms.put("/settings/codegen", "system:codegen:list");
        perms.put("/settings/logs/login", "monitor:loginlog:list");
        perms.put("/settings/logs/audit", "monitor:operlog:list");
        perms.put("/settings/online-users", "monitor:online:list");
        perms.forEach((path, code) -> repo.findFirstByPath(path).ifPresent(menu -> {
            if (menu.getPerms() == null || menu.getPerms().isBlank()) {
                menu.setPerms(code);
                repo.save(menu);
            }
        }));
    }

    /** 部门管理、岗位管理已并入用户管理页签；角色权限已并入用户管理/角色管理，删除独立菜单避免重复入口。 */
    private void removeDeprecatedMenus() {
        List.of("/settings/departments", "/settings/posts", "/settings/grants",
                // spec86：技能编排、版本与打包、薪资规则、AI 资产、门户与发布 整组下线
                "/mcp-connect/skills", "/mcp-connect/bundles", "/mcp-connect/salary-rules",
                "/settings/ai-models", "/settings/skills", "/settings/connectors", "/settings/digital-employees",
                "/settings/portal-manage", "/settings/publish").forEach(path ->
                repo.findFirstByPath(path).ifPresent(menu -> repo.deleteById(menu.getMenuId())));
        List.of("企业门户", "AI资产", "门户与发布").forEach(this::removeMenuGroup);
    }

    /** 连同子菜单一起删除分组（忽略名称中的空格差异）。 */
    private void removeMenuGroup(String name) {
        String target = name.replace(" ", "").replace("\u3000", "");
        repo.findAll().stream()
                .filter(menu -> menu.getMenuName() != null
                        && target.equals(menu.getMenuName().replace(" ", "").replace("\u3000", "")))
                .toList()
                .forEach(group -> {
                    repo.findByParentId(group.getMenuId()).forEach(child -> repo.deleteById(child.getMenuId()));
                    repo.deleteById(group.getMenuId());
                });
    }

    private SysMenuEntity findGroup(String name, Integer parentId) {
        return repo.findByMenuNameAndParentId(name, parentId).stream().findFirst().orElse(null);
    }

    private void ensureLeaf(int parentId, String name, String path, String icon, int order) {
        if (repo.findFirstByPath(path).isPresent()) {
            return;
        }
        add(new ArrayList<>(), parentId, name, "C", path, icon, order);
    }

    private int add(List<SysMenuEntity> menus, int parentId, String name, String type, String path, String icon, int order) {
        SysMenuEntity menu = new SysMenuEntity();
        menu.setMenuName(name);
        menu.setParentId(parentId);
        menu.setMenuType(type);
        menu.setPath(path);
        menu.setComponent(path);
        menu.setIcon(icon);
        menu.setOrderNum(order);
        menu.setVisible("0");
        menu.setStatus("0");
        menu.setIsFrame("1");
        menu.setIsCache("0");
        menu.setCreateTime(TimeUtil.now());
        SysMenuEntity saved = repo.save(menu);
        return saved.getMenuId();
    }
}
