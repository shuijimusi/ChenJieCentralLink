package com.anyvcentrallink.server.web.legacy;

import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 内嵌 C# Vue 前端（/legacy/）所需的若依兼容鉴权接口。
 * 登录态由本平台桥接（localStorage 写入 ZR-Token），这里只负责返回用户信息与动态路由。
 */
@RestController
@RequiredArgsConstructor
public class LegacyAuthController {

    private final UserRepository userRepository;

    @GetMapping("/getInfo")
    public Map<String, Object> getInfo(Authentication authentication) {
        String username = authentication != null && StringUtils.hasText(authentication.getName())
                ? authentication.getName() : "admin";
        UserEntity user = userRepository.findFirstByUsername(username).orElse(null);

        Map<String, Object> userInfo = new LinkedHashMap<>();
        userInfo.put("userId", user != null && user.getId() != null ? user.getId() : 1);
        userInfo.put("userName", user != null ? user.getUsername() : username);
        userInfo.put("nickName", user != null && StringUtils.hasText(user.getRealname())
                ? user.getRealname() : username);
        userInfo.put("email", user != null ? user.getEmail() : "");
        userInfo.put("phonenumber", user != null ? user.getMobile() : "");
        userInfo.put("avatar", "");
        userInfo.put("sex", "0");
        userInfo.put("deptId", 100);
        userInfo.put("deptName", user != null ? user.getDepartment() : "");
        userInfo.put("tenantId", 0);

        Map<String, Object> data = new LinkedHashMap<>();
        data.put("user", userInfo);
        data.put("roles", List.of("admin"));
        data.put("permissions", List.of("*:*:*"));
        data.put("isDefaultModifyPwd", false);
        data.put("isPasswordExpired", false);
        return LegacyResult.ok(data);
    }

    @GetMapping("/getRouters")
    public Map<String, Object> getRouters() {
        List<Map<String, Object>> roots = new ArrayList<>();
        roots.add(menu("中控连接", "/connect", "Layout", "connect", List.of(
                leaf("连接器管理", "bridge", "Bridge", "connect/bridge/index", false, null),
                leaf("连接器配置", "bridgeConfig", "BridgeConfig", "connect/bridge/config", true, "/connect/bridge"),
                leaf("SQL 配置", "sqlConfig", "BridgeSqlConfig", "connect/bridge/sqlConfig", true, "/connect/bridge"),
                leaf("脚本配置", "scriptConfig", "BridgeScriptConfig", "connect/bridge/scriptConfig", true, "/connect/bridge"),
                leaf("MCP 配置", "mcpConfig", "BridgeMcpConfig", "connect/bridge/mcpConfig", true, "/connect/bridge"),
                leaf("金蝶 SDK 配置", "kingdeeSDKConfig", "BridgeKingdeeConfig", "connect/bridge/kingdeeSDKConfig", true, "/connect/bridge"),
                leaf("连接流配置", "bridgeStreamConfig", "BridgeStreamConfig", "connect/bridge/streamConfig", true, "/connect/bridge"),
                leaf("数据库连接", "sqlConnection", "SqlConnection", "connect/sqlConnection/index", false, null),
                leaf("全局参数", "globalProperties", "GlobalProperties", "connect/globalProperties/index", false, null),
                leaf("API 密钥", "apiKeys", "ApiKeys", "connect/apiKeys/index", false, null),
                leaf("定时任务", "jobs", "Jobs", "connect/jobs/index", false, null),
                leaf("作业配置", "jobConfig", "JobConfig", "connect/jobs/config", true, "/connect/jobs"),
                leaf("作业 SQL 配置", "jobSqlConfig", "JobSqlConfig", "connect/jobs/sqlConfig", true, "/connect/jobs"),
                leaf("连接流", "streams", "Streams", "connect/stream/index", false, null),
                leaf("连接流编辑", "streamConfig", "StreamConfig", "connect/stream/config", true, "/connect/streams"),
                leaf("OA ETL", "oaEtl", "OaEtl", "connect/oaEtl/index", false, null),
                leaf("AI 工具", "aiTools", "AiTools", "connect/aiTools/index", false, null),
                leaf("平台目录", "platform", "Platform", "connect/platform/index", false, null),
                leaf("知识库", "kb", "Kb", "connect/kb/index", false, null)
        )));
        return LegacyResult.ok(roots);
    }

    private Map<String, Object> menu(String title, String path, String component, String icon,
                                     List<Map<String, Object>> children) {
        Map<String, Object> route = new LinkedHashMap<>();
        route.put("name", path.replace("/", ""));
        route.put("path", path);
        route.put("component", component);
        route.put("redirect", "noRedirect");
        route.put("meta", meta(title, icon, null));
        route.put("children", children);
        return route;
    }

    private Map<String, Object> leaf(String title, String path, String name, String component,
                                     boolean hidden, String activeMenu) {
        Map<String, Object> route = new LinkedHashMap<>();
        route.put("name", name);
        route.put("path", path);
        route.put("component", component);
        if (hidden) {
            route.put("hidden", true);
        }
        route.put("meta", meta(title, null, activeMenu));
        return route;
    }

    private Map<String, Object> meta(String title, String icon, String activeMenu) {
        Map<String, Object> meta = new LinkedHashMap<>();
        meta.put("title", title);
        if (icon != null) {
            meta.put("icon", icon);
        }
        if (activeMenu != null) {
            meta.put("activeMenu", activeMenu);
        }
        return meta;
    }
}
