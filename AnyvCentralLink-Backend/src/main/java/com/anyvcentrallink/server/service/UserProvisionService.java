package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * 应用 / MCP 请求成功后的用户落地：
 * 用户不存在则新增（密码默认等于用户名），存在则用本次带来姓名 / 部门 / 角色更新。
 */
@Service
@RequiredArgsConstructor
public class UserProvisionService {

    private final UserRepository userRepository;

    public UserEntity touch(String userName, String name, String department, String role) {
        if (userName == null || userName.isBlank()) {
            return null;
        }
        String username = userName.trim();
        UserEntity user = userRepository.findFirstByUsername(username).orElse(null);
        String now = TimeUtil.now();
        if (user == null) {
            user = new UserEntity();
            user.setUsername(username);
            user.setRealname(blank(name) ? username : name.trim());
            user.setPassword(username);
            user.setDepartment(department == null ? "" : department.trim());
            user.setRoles(parseRoles(role));
            user.setStatus("active");
            user.setLastLogin(now);
            user.setCreatedAt(TimeUtil.today());
            return userRepository.save(user);
        }
        if (!blank(name) && !name.trim().equals(user.getRealname())) {
            user.setRealname(name.trim());
        }
        if (!blank(department) && !department.trim().equals(user.getDepartment())) {
            user.setDepartment(department.trim());
        }
        List<String> roles = parseRoles(role);
        if (!roles.isEmpty() && !roles.equals(user.getRoles())) {
            user.setRoles(roles);
        }
        user.setLastLogin(now);
        return userRepository.save(user);
    }

    private List<String> parseRoles(String role) {
        List<String> roles = new ArrayList<>();
        if (role == null || role.isBlank()) {
            return roles;
        }
        for (String item : role.split("[,，;；/|]")) {
            String value = item.trim();
            if (!value.isEmpty() && !roles.contains(value)) {
                roles.add(value);
            }
        }
        return roles;
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }
}
