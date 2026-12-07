package com.anyvcentrallink.server.config;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.AppDownloadEntity;
import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DepartmentEntity;
import com.anyvcentrallink.server.entity.RoleEntity;
import com.anyvcentrallink.server.entity.SystemSettingEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.AppDownloadRepository;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DepartmentRepository;
import com.anyvcentrallink.server.repository.RolePermissionRepository;
import com.anyvcentrallink.server.repository.RoleRepository;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 平台默认数据：内置 admin 账号、四个应用下载入口与下载页配置。
 * 幂等执行，已存在的数据不会被覆盖。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PlatformSeedBootstrap implements ApplicationRunner {

    private static final String PORTAL_TITLE_KEY = "app-download.portal-title";
    private static final String PORTAL_SCOPE_KEY = "app-download.show-scope";
    private static final String DEFAULT_PORTAL_TITLE = "沃维AIWAY应用下载";

    private final UserRepository userRepository;
    private final AppDownloadRepository appDownloadRepository;
    private final SystemSettingRepository settingRepository;
    private final RoleRepository roleRepository;
    private final RolePermissionRepository rolePermissionRepository;
    private final DepartmentRepository departmentRepository;
    private final AppRepository appRepository;
    private final DataConnectionRepository connectionRepository;

    /** 历史上代表管理员身份的角色名；spec177 起管理员改为用户标记。 */
    private static final String ADMIN_ROLE = "管理员";

    @Override
    @org.springframework.transaction.annotation.Transactional
    public void run(ApplicationArguments args) {
        seedAdmin();
        migrateAdminFlag();
        backfillAppConnections();
        seedDownloads();
        seedPortalSettings();
    }

    /**
     * spec181：历史应用只存了库名，这里按库名回填来源数据库连接ID，
     * 之后界面统一显示连接名称，连接改名后引用自动跟着变。
     */
    private void backfillAppConnections() {
        List<DataConnectionEntity> connections = connectionRepository.findAll().stream()
                .filter(item -> !"internal".equalsIgnoreCase(item.getCategory()))
                .filter(item -> item.getDatabase() != null && !item.getDatabase().isBlank())
                .toList();
        int updated = 0;
        for (AppEntity app : appRepository.findAll()) {
            if (app.getConnectionId() != null && !app.getConnectionId().isBlank()) {
                continue;
            }
            String database = app.getDatabaseName() == null ? "" : app.getDatabaseName().trim();
            if (database.isEmpty()) {
                continue;
            }
            DataConnectionEntity match = connections.stream()
                    .filter(item -> database.equalsIgnoreCase(item.getDatabase().trim()))
                    .findFirst()
                    .orElse(null);
            if (match != null) {
                app.setConnectionId(match.getId());
                appRepository.save(app);
                updated++;
            }
        }
        if (updated > 0) {
            log.info("已为 {} 个应用回填来源数据库连接ID", updated);
        }
    }

    /** 新平台默认内置 admin：用户名与姓名均为 admin，角色为管理员，密码默认等于用户名。 */
    private void seedAdmin() {
        UserEntity admin = userRepository.findFirstByUsername("admin").orElse(null);
        if (admin == null) {
            admin = new UserEntity();
            admin.setUsername("admin");
            admin.setRealname("admin");
            admin.setPassword("admin@123");
            admin.setMobile("");
            admin.setEmail("");
            admin.setDepartment("");
            admin.setRoles(new ArrayList<>());
            admin.setAdmin(true);
            admin.setStatus("active");
            admin.setLastLogin("-");
            admin.setCreatedAt(TimeUtil.now());
            userRepository.save(admin);
            log.info("已创建内置管理员账号 admin");
            return;
        }
        boolean changed = false;
        // 历史初始化会把姓名写成「管理员」，这里归一为 admin（用户自定义过的姓名不覆盖）
        if (admin.getRealname() == null || admin.getRealname().isBlank() || "管理员".equals(admin.getRealname())) {
            admin.setRealname("admin");
            changed = true;
        }
        if (!Boolean.TRUE.equals(admin.getAdmin())) {
            admin.setAdmin(true);
            changed = true;
        }
        List<String> roles = admin.getRoles() == null ? new ArrayList<>() : new ArrayList<>(admin.getRoles());
        if (roles.removeIf(role -> role != null
                && (ADMIN_ROLE.equals(role.trim()) || "admin".equalsIgnoreCase(role.trim())))) {
            admin.setRoles(roles);
            changed = true;
        }
        if (admin.getPassword() == null || admin.getPassword().isBlank() || "admin".equals(admin.getPassword())) {
            admin.setPassword("admin@123");
            changed = true;
        }
        if (changed) {
            userRepository.save(admin);
            log.info("已校正内置管理员账号 admin");
        }
    }

    /**
     * spec177：把历史「管理员」角色迁移成用户标记，并删除该角色本身。
     * 管理员从此独立于角色体系，角色列不再出现「管理员」；
     * 同时补齐存量用户里「有名称但部门/角色表里不存在」的记录（自动新建后再关联）。
     */
    private void migrateAdminFlag() {
        int migrated = 0;
        for (UserEntity user : userRepository.findAll()) {
            boolean builtin = user.getUsername() != null && "admin".equalsIgnoreCase(user.getUsername().trim());
            List<String> roles = user.getRoles() == null ? new ArrayList<>() : new ArrayList<>(user.getRoles());
            boolean hadAdminRole = roles.removeIf(role -> role != null
                    && (ADMIN_ROLE.equals(role.trim()) || "admin".equalsIgnoreCase(role.trim())));
            boolean changed = false;
            if (hadAdminRole) {
                user.setRoles(roles);
                changed = true;
            }
            if ((builtin || hadAdminRole) && !Boolean.TRUE.equals(user.getAdmin())) {
                user.setAdmin(true);
                changed = true;
            }
            for (String role : roles) {
                if (!isBlank(role)) {
                    ensureRole(role.trim());
                }
            }
            if (!isBlank(user.getDepartment())) {
                ensureDepartment(user.getDepartment().trim());
            }
            if (changed) {
                userRepository.save(user);
                migrated++;
            }
        }
        List<RoleEntity> adminRoles = roleRepository.findAll().stream()
                .filter(role -> role.getName() != null && ADMIN_ROLE.equals(role.getName().trim()))
                .toList();
        for (RoleEntity role : adminRoles) {
            rolePermissionRepository.deleteByRoleId(role.getId());
            roleRepository.delete(role);
            log.info("已移除管理员角色 {}", role.getName());
        }
        if (migrated > 0) {
            log.info("已将 {} 个用户的管理员角色迁移为管理员标记", migrated);
        }
    }

    /** 角色表里没有就建一条，保证用户身上的角色名都能在角色管理里看到。 */
    private void ensureRole(String name) {
        if (roleRepository.findFirstByNameIgnoreCase(name).isPresent()) {
            return;
        }
        RoleEntity entity = new RoleEntity();
        entity.setId("r" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        entity.setName(name);
        entity.setCode("role_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
        entity.setDescription("");
        entity.setMemberCount(0);
        entity.setPermissionCount(0);
        entity.setBuiltin(false);
        entity.setUpdatedAt(TimeUtil.now());
        roleRepository.save(entity);
        log.info("已按存量用户补建角色 {}", name);
    }

    /** 部门表里没有就建一条，保证用户身上的部门名都能在部门管理里看到。 */
    private void ensureDepartment(String name) {
        if (departmentRepository.findFirstByNameIgnoreCase(name).isPresent()) {
            return;
        }
        DepartmentEntity entity = new DepartmentEntity();
        entity.setId("d" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
        entity.setName(name);
        entity.setParentId("");
        entity.setLeader("");
        entity.setMemberCount(0);
        entity.setOrderNum(0);
        entity.setAncestors("");
        entity.setStatus("0");
        entity.setCreatedAt(TimeUtil.now());
        departmentRepository.save(entity);
        log.info("已按存量用户补建部门 {}", name);
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    /** 应用下载管理默认四个入口：电脑 / 安卓 × 内网 / 外网。 */
    private void seedDownloads() {
        List<AppDownloadEntity> defaults = new ArrayList<>();
        defaults.add(download("apk-lan", "沃维AIWAY安卓内网版", "phone", "lan",
                "安卓安装包 · 内网", "http://192.168.6.241:8186"));
        defaults.add(download("apk-wan", "沃维AIWAY安卓外网版", "phone", "wan",
                "安卓安装包 · 公网", "http://122.227.52.18:8186"));
        defaults.add(download("pc-lan", "沃维AIWAY电脑内网版", "pc", "lan",
                "Windows 桌面版安装包 · 内网", "http://192.168.6.241:8186"));
        defaults.add(download("pc-wan", "沃维AIWAY电脑外网版", "pc", "wan",
                "Windows 桌面版安装包 · 公网", "http://122.227.52.18:8186"));
        for (AppDownloadEntity item : defaults) {
            if (!appDownloadRepository.existsById(item.getId())) {
                appDownloadRepository.save(item);
            }
        }
    }

    private AppDownloadEntity download(String id, String name, String kind, String scope,
                                       String description, String url) {
        AppDownloadEntity item = new AppDownloadEntity();
        item.setId(id);
        item.setName(name);
        item.setKind(kind);
        item.setScope(scope);
        item.setVersion("");
        item.setDescription(description);
        item.setUrl(url);
        item.setStatus("published");
        item.setOwner("admin");
        item.setCreatedAt(TimeUtil.now());
        item.setUpdatedAt(TimeUtil.now());
        item.setPublishedAt(TimeUtil.now());
        return item;
    }

    /** 下载页默认：标题与显示范围对齐原下载页配置。 */
    private void seedPortalSettings() {
        if (!settingRepository.existsById(PORTAL_TITLE_KEY)) {
            saveSetting(PORTAL_TITLE_KEY, DEFAULT_PORTAL_TITLE);
        }
        if (!settingRepository.existsById(PORTAL_SCOPE_KEY)) {
            saveSetting(PORTAL_SCOPE_KEY, "all");
        }
    }

    private void saveSetting(String key, String value) {
        SystemSettingEntity entity = new SystemSettingEntity();
        entity.setKey(key);
        entity.setValue(value);
        entity.setDescription("应用下载页配置");
        entity.setUpdatedAt(TimeUtil.now());
        settingRepository.save(entity);
    }
}
