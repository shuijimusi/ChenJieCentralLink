package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.AppEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.AppRepository;
import com.anyvcentrallink.server.repository.SysConfigRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import com.anyvcentrallink.server.security.JwtService;
import com.anyvcentrallink.server.service.ApiKeyService;
import com.anyvcentrallink.server.service.McpApiKeyService;
import com.anyvcentrallink.server.service.UserProvisionService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 运行时身份换取平台会话令牌。
 * <p>
 * spec110/S462：外部系统（智能体 / 外部嵌入）用 {@code ?UserName=} 直连平台时，
 * 旧做法是把用户名明文当登录态，后端再按用户名认证——这等于「知道用户名就能登录」。
 * 这里改成：凭 ApiKey 换一份<b>签名 JWT</b>，与平台登录态是同一条令牌线路，
 * 但有效期更短；ApiKey 与 token 依旧是两条并行线路，互不替代。
 * <p>
 * ApiKey 取值二选一：
 * <ol>
 *   <li>平台 MCP ApiKey（工具管理页查看 / 重置）——外部集成推荐用这个；</li>
 *   <li>任一「已发布应用」的 ApiKey（应用发布时刷新）——应用嵌入场景用这个。</li>
 * </ol>
 * 另外保留一个管理员显式开启的兼容开关 {@code runtime.user.token.enabled}
 * （参数设置 sys_config 里加一行即可）：开启后允许仅凭 UserName 换取令牌，
 * 且只允许换取已存在的用户、不再自动开户，默认关闭。
 */
@RestController
@RequestMapping("/api/auth/runtime-token")
@RequiredArgsConstructor
public class RuntimeTokenController {

    /** 凭 ApiKey 换取的令牌有效期（秒）。 */
    private static final long TTL_WITH_APIKEY = 2 * 3600L;

    /** 兼容开关下仅凭 UserName 换取的令牌有效期（秒），比正常登录态短得多。 */
    private static final long TTL_COMPAT = 1800L;

    /** 兼容开关参数键：sys_config.config_key = runtime.user.token.enabled。 */
    private static final String COMPAT_CONFIG_KEY = "runtime.user.token.enabled";

    private final JwtService jwtService;
    private final ApiKeyService apiKeyService;
    private final McpApiKeyService mcpApiKeyService;
    private final AppRepository appRepository;
    private final UserRepository userRepository;
    private final UserProvisionService userProvisionService;
    private final SysConfigRepository sysConfigRepository;

    @PostMapping
    public Map<String, Object> issue(
            @RequestHeader(name = "ApiKey", required = false) String apiKeyHeader,
            @RequestParam(name = "ApiKey", required = false) String apiKeyParam,
            @RequestParam(name = "UserName", required = false) String userName,
            @RequestParam(name = "Name", required = false) String name,
            @RequestParam(name = "Department", required = false) String department,
            @RequestParam(name = "Role", required = false) String role) {
        String username = userName == null ? "" : userName.trim();
        if (username.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "缺少 UserName 参数");
        }
        String provided = StringUtils.hasText(apiKeyHeader) ? apiKeyHeader : apiKeyParam;
        boolean trusted = StringUtils.hasText(provided) && matchesTrustedKey(provided.trim());

        UserEntity user;
        long ttl;
        if (trusted) {
            // 与应用发布 / MCP 链路一致：请求成功即落地用户（不存在则新增）
            user = userProvisionService.touch(username, name, department, role);
            ttl = TTL_WITH_APIKEY;
        } else if (compatEnabled()) {
            // 兼容模式：只认已存在的用户，不再自动开户，避免被任意 UserName 灌库
            user = userRepository.findFirstByUsername(username)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在: " + username));
            ttl = TTL_COMPAT;
        } else {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "缺少有效 ApiKey：运行时直连需要在链接上带 ApiKey 参数"
                            + "（平台 MCP ApiKey 或已发布应用的 ApiKey）；"
                            + "若确需兼容仅凭 UserName 直连，可在参数设置里新增参数 "
                            + COMPAT_CONFIG_KEY + " = true");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("token", jwtService.create(username, ttl));
        result.put("user", user);
        result.put("expiresIn", ttl);
        return result;
    }

    /** ApiKey 是否命中平台 MCP Key 或某个已发布应用的 Key。 */
    private boolean matchesTrustedKey(String provided) {
        if (apiKeyService.matches(mcpApiKeyService.ensure(), provided)) {
            return true;
        }
        for (AppEntity app : appRepository.findAll()) {
            if (!"published".equalsIgnoreCase(app.getStatus())) {
                continue;
            }
            if (apiKeyService.matches(app.getApiKey(), provided)) {
                return true;
            }
        }
        return false;
    }

    /** 管理员显式开启的兼容开关，默认关闭。 */
    private boolean compatEnabled() {
        return sysConfigRepository.findFirstByConfigKey(COMPAT_CONFIG_KEY)
                .map(item -> item.getConfigValue())
                .map(value -> value != null && value.trim().equalsIgnoreCase("true"))
                .orElse(false);
    }
}
