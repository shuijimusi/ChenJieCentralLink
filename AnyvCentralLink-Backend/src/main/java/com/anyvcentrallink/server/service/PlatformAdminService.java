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
 * 平台权限：管理员是用户自身的标记（is_admin），不再挂在角色体系上。
 * 内置 admin 永远保留管理员身份；其他账号在用户管理里打开「管理员」开关即可，可随时收回。
 */
@Service
@RequiredArgsConstructor
public class PlatformAdminService {

    /** 内置平台管理员账号，不可移除。 */
    public static final String BUILTIN_ADMIN = "admin";

    private final UserRepository userRepository;

    public record AdminView(String username, String createdBy, String createdAt, Boolean builtin) {
    }

    public static String normalize(String userName) {
        return userName == null ? "" : userName.trim();
    }

    private static boolean isAdminUser(UserEntity user) {
        if (user == null) {
            return false;
        }
        if (BUILTIN_ADMIN.equalsIgnoreCase(normalize(user.getUsername()))) {
            return true;
        }
        return Boolean.TRUE.equals(user.getAdmin());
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
                .filter(PlatformAdminService::isAdminUser)
                .isPresent();
    }

    public void requireAdmin(String userName) {
        if (!isAdmin(userName)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "仅平台管理员可操作");
        }
    }

    /** 管理员列表：内置 admin + 用户管理中打开管理员开关的用户。 */
    public List<AdminView> list() {
        List<AdminView> result = new ArrayList<>();
        LinkedHashSet<String> names = new LinkedHashSet<>();
        result.add(new AdminView(BUILTIN_ADMIN, "系统内置", "-", true));
        names.add(BUILTIN_ADMIN);
        userRepository.findAll().stream()
                .filter(PlatformAdminService::isAdminUser)
                .filter(user -> user.getUsername() != null && !user.getUsername().isBlank())
                .sorted(Comparator.comparing(UserEntity::getUsername, String.CASE_INSENSITIVE_ORDER))
                .forEach(user -> {
                    if (names.add(user.getUsername())) {
                        result.add(new AdminView(user.getUsername(), "用户管理", user.getCreatedAt(), false));
                    }
                });
        return result;
    }

    /** 提升管理员：打开该用户的管理员开关。 */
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
            if (!Boolean.TRUE.equals(user.getAdmin())) {
                user.setAdmin(true);
                userRepository.save(user);
            }
        }
        return list();
    }

    /** 取消管理员：关闭该用户的管理员开关。 */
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
            user.setAdmin(false);
            userRepository.save(user);
        });
        return list();
    }
}
