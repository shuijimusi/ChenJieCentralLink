package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 应用 / MCP 请求携带的 ERP 用户信息同步到用户管理。
 * 只按 username 增量补齐，不覆盖已有状态与角色配置，避免产生脏数据。
 */
@Service
@RequiredArgsConstructor
public class UserSyncService {

    private final UserRepository userRepository;

    public void sync(String username, String realName, String department, String role) {
        if (username == null || username.isBlank()) {
            return;
        }
        String account = username.trim();
        UserEntity user = userRepository.findFirstByUsername(account).orElse(null);
        if (user == null) {
            user = new UserEntity();
            user.setUsername(account);
            user.setRealname(blankTo(realName, account));
            user.setMobile("");
            user.setEmail("");
            user.setDepartment(blankTo(department, ""));
            user.setRoles(splitRoles(role));
            user.setStatus("active");
            user.setLastLogin(TimeUtil.now());
            user.setCreatedAt(TimeUtil.today());
            userRepository.save(user);
            return;
        }
        boolean changed = false;
        if (isBlank(user.getRealname()) && !isBlank(realName)) {
            user.setRealname(realName.trim());
            changed = true;
        }
        if (isBlank(user.getDepartment()) && !isBlank(department)) {
            user.setDepartment(department.trim());
            changed = true;
        }
        if ((user.getRoles() == null || user.getRoles().isEmpty()) && !isBlank(role)) {
            user.setRoles(splitRoles(role));
            changed = true;
        }
        user.setLastLogin(TimeUtil.now());
        if (changed) {
            userRepository.save(user);
        }
    }

    public static List<String> splitRoles(String role) {
        List<String> roles = new ArrayList<>();
        if (role == null || role.isBlank()) {
            return roles;
        }
        for (String item : role.split("[,;，；|\\s]+")) {
            String value = item.trim();
            if (!value.isEmpty() && !roles.contains(value)) {
                roles.add(value);
            }
        }
        return roles;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static String blankTo(String value, String fallback) {
        return isBlank(value) ? fallback : value.trim();
    }
}
