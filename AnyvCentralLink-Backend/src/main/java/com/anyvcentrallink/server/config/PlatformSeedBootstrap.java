package com.anyvcentrallink.server.config;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.AppDownloadEntity;
import com.anyvcentrallink.server.entity.SystemSettingEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.AppDownloadRepository;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;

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

    @Override
    public void run(ApplicationArguments args) {
        seedAdmin();
        seedDownloads();
        seedPortalSettings();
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
            admin.setRoles(new ArrayList<>(List.of("管理员")));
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
        List<String> roles = admin.getRoles() == null ? new ArrayList<>() : new ArrayList<>(admin.getRoles());
        if (!roles.contains("管理员")) {
            roles.add("管理员");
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
