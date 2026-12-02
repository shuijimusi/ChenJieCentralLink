package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * 平台权限：直接复用用户管理模块的用户表与角色。
 * 内置管理员仅 admin；其他账号在用户管理中被授予「管理员」角色后即成为管理员，可随时收回。
 */
@Service
@RequiredArgsConstructor
public class PlatformAdminService {

    /** 内置平台管理员账号，不可移除。 */
    public static final String BUILTIN_ADMIN = "admin";

    /** 用户管理中的管理员角色名（roles 存角色名称）。 */
    private static final String ADMIN_ROLE = "管理员";

    private final UserRepository userRepository;

    public record AdminView(String username, String createdBy, String createdAt, Boolean builtin) {
    }

    public static String normalize(String userName) {
        return userName == null ? "" : userName.trim();
    }

    private static boolean hasAdminRole(UserEntity user) {
        if (user == null || user.getRoles() == null) {
            return false;
        }
        return user.getRoles().stream().anyMatch(role -> role != null
                && (ADMIN_ROLE.equals(role.trim()) || "admin".equalsIgnoreCase(role.trim())));
    }

    public boolean isAdmin(String userName) {
        String name = normalize(userName);
        if (name.isEmpty()) {
            return false;
        }
        if (BUILTIN_ADMIN.equalsIgnoreCase(name)) {
            return true;
        }
        return userRepository.findFirstByUsername(name)
                .filter(PlatformAdminService::hasAdminRole)
                .isPresent();
    }

    public void requireAdmin(String userName) {
        if (!isAdmin(userName)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅平台管理员可操作");
        }
    }

    /** 管理员列表：内置 admin + 用户管理中拥有「管理员」角色的用户。 */
    public List<AdminView> list() {
        List<AdminView> result = new ArrayList<>();
        LinkedHashSet<String> names = new LinkedHashSet<>();
        result.add(new AdminView(BUILTIN_ADMIN, "系统内置", "-", true));
        names.add(BUILTIN_ADMIN);
        userRepository.findAll().stream()
                .filter(PlatformAdminService::hasAdminRole)
                .filter(user -> user.getUsername() != null && !user.getUsername().isBlank())
                .sorted(Comparator.comparing(UserEntity::getUsername, String.CASE_INSENSITIVE_ORDER))
                .forEach(user -> {
                    if (names.add(user.getUsername())) {
                        result.add(new AdminView(user.getUsername(), "用户管理", user.getCreatedAt(), false));
                    }
                });
        return result;
    }

    /** 提升管理员：给用户管理中的用户追加「管理员」角色。 */
    @Transactional
    public List<AdminView> add(String userName, String operator) {
        String name = normalize(userName);
        if (name.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入用户账号");
        }
        if (!BUILTIN_ADMIN.equalsIgnoreCase(name)) {
            UserEntity user = userRepository.findFirstByUsername(name)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                            "用户不存在，请先在「用户管理」中添加该账号"));
            if (!hasAdminRole(user)) {
                List<String> roles = user.getRoles() == null ? new ArrayList<>() : new ArrayList<>(user.getRoles());
                roles.add(ADMIN_ROLE);
                user.setRoles(roles);
                userRepository.save(user);
            }
        }
        return list();
    }

    /** 取消管理员：从该用户的角色中移除「管理员」。 */
    @Transactional
    public List<AdminView> remove(String userName, String operator) {
        String name = normalize(userName);
        if (BUILTIN_ADMIN.equalsIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "内置管理员 admin 不可移除");
        }
        if (normalize(operator).equalsIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "不能移除自己");
        }
        userRepository.findFirstByUsername(name).ifPresent(user -> {
            List<String> roles = user.getRoles() == null ? new ArrayList<>() : new ArrayList<>(user.getRoles());
            roles.removeIf(role -> role != null
                    && (ADMIN_ROLE.equals(role.trim()) || "admin".equalsIgnoreCase(role.trim())));
            user.setRoles(roles);
            userRepository.save(user);
        });
        return list();
    }
}
