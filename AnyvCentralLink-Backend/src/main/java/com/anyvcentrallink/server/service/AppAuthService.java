package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 应用运行时权限判定：动作权限（能否操作）、数据范围（能看哪些行）、字段权限（能看/能改/是否脱敏）。
 * 全部以服务端登录态里的用户与库中角色为准，URL 上带的 Role 不参与授权。
 */
@Service
@RequiredArgsConstructor
public class AppAuthService {

    private final UserRepository userRepository;

    public UserEntity currentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null || !authentication.isAuthenticated()) {
            return null;
        }
        String username = authentication.getName();
        if (username == null || username.isBlank() || "anonymousUser".equalsIgnoreCase(username)) {
            return null;
        }
        return userRepository.findFirstByUsername(username).orElse(null);
    }

    public boolean isAdmin(UserEntity user) {
        return user != null && (Boolean.TRUE.equals(user.getAdmin())
                || "admin".equalsIgnoreCase(user.getUsername()));
    }

    public Set<String> roles(UserEntity user) {
        Set<String> roles = new LinkedHashSet<>();
        if (user != null && user.getRoles() != null) {
            user.getRoles().forEach(role -> {
                if (role != null && !role.isBlank()) {
                    roles.add(role.trim().toLowerCase(Locale.ROOT));
                }
            });
        }
        return roles;
    }

    /**
     * 只有用户名、没有配置任何角色的运行用户按「最宽」处理：
     * 门户只带 UserName（Name / Department / Role 为空）时也能看到全部数据，
     * 不再落到 self 范围返回 0 行；有角色的用户仍按应用配置判定。
     */
    public boolean isUnrestricted(UserEntity user) {
        return isAdmin(user) || (user != null && roles(user).isEmpty());
    }

    /** 动作权限：管理员/无角色用户全放行；其余按应用的动作角色配置。 */
    public boolean can(JsonNode resource, String action, UserEntity user) {
        if (isUnrestricted(user)) {
            return true;
        }
        Set<String> allowed = new LinkedHashSet<>();
        JsonNode node = resource.path("actions").path(action);
        if (node.isArray()) {
            node.forEach(item -> {
                String role = item.asText("").trim();
                if (!role.isBlank()) {
                    allowed.add(role.toLowerCase(Locale.ROOT));
                }
            });
        } else if ("list".equals(action) || "detail".equals(action)) {
            allowed.add("*");
        }
        if (allowed.contains("*")) {
            return true;
        }
        return !java.util.Collections.disjoint(allowed, roles(user));
    }

    public void require(JsonNode resource, String action, UserEntity user) {
        if (!can(resource, action, user)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "当前角色无权执行：" + action);
        }
    }

    /** 数据范围：all / dept / self；管理员与无角色用户固定 all。 */
    public String scope(JsonNode resource, UserEntity user) {
        if (isUnrestricted(user)) {
            return "all";
        }
        JsonNode scopes = resource.path("scope");
        Set<String> roles = roles(user);
        if (scopes.isObject()) {
            for (String role : roles) {
                String value = scopes.path(role).asText("");
                if (!value.isBlank()) {
                    return value.toLowerCase(Locale.ROOT);
                }
            }
            String wildcard = scopes.path("*").asText("");
            if (!wildcard.isBlank()) {
                return wildcard.toLowerCase(Locale.ROOT);
            }
        }
        return "self";
    }

    public boolean visible(JsonNode resource, String field, UserEntity user) {
        if (isUnrestricted(user)) {
            return true;
        }
        JsonNode rule = resource.path("fieldRules").path(field);
        JsonNode visible = rule.path("visible");
        if (!visible.isArray() || visible.isEmpty()) {
            return true;
        }
        Set<String> allowed = toRoles(visible);
        return allowed.contains("*") || !java.util.Collections.disjoint(allowed, roles(user));
    }

    public boolean writable(JsonNode resource, String field, UserEntity user) {
        if (isUnrestricted(user)) {
            return true;
        }
        JsonNode rule = resource.path("fieldRules").path(field);
        JsonNode writable = rule.path("writable");
        if (!writable.isArray() || writable.isEmpty()) {
            return true;
        }
        Set<String> allowed = toRoles(writable);
        return allowed.contains("*") || !java.util.Collections.disjoint(allowed, roles(user));
    }

    /** 字段脱敏：未配置 mask 或用户命中 unmask 时原样返回；无角色用户不脱敏。 */
    public Object mask(JsonNode resource, String field, Object value, UserEntity user) {
        if (value == null || isUnrestricted(user)) {
            return value;
        }
        JsonNode rule = resource.path("fieldRules").path(field);
        String mask = rule.path("mask").asText("").trim();
        if (mask.isBlank()) {
            return value;
        }
        Set<String> unmask = toRoles(rule.path("unmask"));
        if (!java.util.Collections.disjoint(unmask, roles(user))) {
            return value;
        }
        String text = String.valueOf(value);
        if ("phone".equalsIgnoreCase(mask)) {
            return text.length() >= 7 ? text.substring(0, 3) + "****" + text.substring(text.length() - 4) : "***";
        }
        if ("email".equalsIgnoreCase(mask)) {
            int at = text.indexOf('@');
            return at <= 1 ? "***" : text.charAt(0) + "***" + text.substring(at);
        }
        if ("name".equalsIgnoreCase(mask)) {
            return text.length() <= 1 ? "*" : text.charAt(0) + "*".repeat(Math.max(text.length() - 1, 1));
        }
        return mask;
    }

    private Set<String> toRoles(JsonNode node) {
        Set<String> roles = new LinkedHashSet<>();
        if (node != null && node.isArray()) {
            node.forEach(item -> {
                String value = item.asText("").trim();
                if (!value.isBlank()) {
                    roles.add(value.toLowerCase(Locale.ROOT));
                }
            });
        }
        return roles;
    }

    public List<String> collection(String[] values) {
        return values == null ? List.of() : List.of(values);
    }
}
