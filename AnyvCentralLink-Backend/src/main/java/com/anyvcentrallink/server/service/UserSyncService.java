package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DepartmentEntity;
import com.anyvcentrallink.server.entity.RoleEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.DepartmentRepository;
import com.anyvcentrallink.server.repository.RoleRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * 应用 / MCP 请求携带的 ERP 用户信息同步到用户管理。
 * <p>
 * spec177：入口带来的用户信息要被采纳并更新（姓名、部门、角色都覆盖），
 * 不仅补齐空值；用户名唯一、姓名唯一；部门/角色不存在时自动新建后再关联。
 */
@Service
@RequiredArgsConstructor
public class UserSyncService {

    /** 管理员是用户标记，不作为角色名同步。 */
    private static final String ADMIN_ROLE = "管理员";

    private final UserRepository userRepository;
    private final DepartmentRepository departmentRepository;
    private final RoleRepository roleRepository;

    @Transactional
    public UserEntity sync(String username, String realName, String department, String role) {
        return sync(username, realName, department, role, true);
    }

    /**
     * @param markLogin 是否把这次请求当作一次登录（运行时会话为 true，定时批量同步为 false）
     */
    @Transactional
    public UserEntity sync(String username, String realName, String department, String role, boolean markLogin) {
        if (username == null || username.isBlank()) {
            return null;
        }
        String account = username.trim();
        UserEntity user = userRepository.findFirstByUsername(account).orElse(null);

        String name = resolveRealname(account, realName, user);
        String dept = ensureDepartment(department);
        List<String> roles = ensureRoles(splitRoles(role));

        if (user == null) {
            user = new UserEntity();
            user.setUsername(account);
            user.setRealname(blankTo(name, account));
            user.setMobile("");
            user.setEmail("");
            user.setDepartment(blankTo(dept, ""));
            user.setRoles(roles);
            user.setAdmin(false);
            user.setStatus("active");
            user.setLastLogin(markLogin ? TimeUtil.now() : "-");
            user.setCreatedAt(TimeUtil.today());
            return userRepository.save(user);
        }

        boolean changed = false;
        if (!isBlank(name) && !name.equals(user.getRealname())) {
            // 入口信息优先：改名后姓名唯一由 resolveRealname 保证
            user.setRealname(name);
            changed = true;
        }
        if (!isBlank(dept) && !dept.equals(user.getDepartment())) {
            user.setDepartment(dept);
            changed = true;
        }
        // 安全收口：已存在用户的角色以数据库为准，入口带来的 Role 只在首次开户时使用，
        // 避免「链接上改一个 Role 参数就提权」；管理员仍可在用户管理里调整。
        if (!roles.isEmpty() && (user.getRoles() == null || user.getRoles().isEmpty())
                && !sameRoles(user.getRoles(), roles)) {
            user.setRoles(roles);
            changed = true;
        }
        if (markLogin) {
            user.setLastLogin(TimeUtil.now());
        }
        return changed || markLogin ? userRepository.save(user) : user;
    }

    /**
     * 姓名唯一：入口带来的姓名若被其他账号占用，自动带上账号后缀，避免覆盖别人的姓名。
     * 用户已有姓名时，若入口未带姓名则保留原值。
     */
    private String resolveRealname(String account, String realName, UserEntity existing) {
        if (isBlank(realName)) {
            return existing == null ? account : existing.getRealname();
        }
        String candidate = realName.trim();
        UserEntity occupied = userRepository.findFirstByRealnameIgnoreCase(candidate).orElse(null);
        if (occupied == null || occupied.getUsername() == null
                || occupied.getUsername().equalsIgnoreCase(account)) {
            return candidate;
        }
        String fallback = candidate + "(" + account + ")";
        boolean stillOccupied = userRepository.findFirstByRealnameIgnoreCase(fallback).isPresent();
        return stillOccupied ? fallback + "-" + System.currentTimeMillis() : fallback;
    }

    /** 部门不存在就新建，返回可用部门名。 */
    private String ensureDepartment(String department) {
        String name = department == null ? "" : department.trim();
        if (name.isEmpty()) {
            return "";
        }
        return departmentRepository.findFirstByNameIgnoreCase(name)
                .map(DepartmentEntity::getName)
                .orElseGet(() -> {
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
                    return name;
                });
    }

    /** 角色不存在就新建，返回可用角色名列表；管理员身份不落成角色。 */
    private List<String> ensureRoles(List<String> roleNames) {
        List<String> result = new ArrayList<>();
        for (String role : roleNames) {
            if (role == null || role.isBlank()) {
                continue;
            }
            String name = role.trim();
            if (ADMIN_ROLE.equals(name) || "admin".equalsIgnoreCase(name)) {
                continue;
            }
            RoleEntity existing = roleRepository.findFirstByNameIgnoreCase(name).orElse(null);
            if (existing == null) {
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
            }
            if (!result.contains(name)) {
                result.add(name);
            }
        }
        return result;
    }

    private static boolean sameRoles(List<String> left, List<String> right) {
        if (left == null) {
            return right == null || right.isEmpty();
        }
        if (left.size() != right.size()) {
            return false;
        }
        List<String> a = new ArrayList<>(left);
        List<String> b = new ArrayList<>(right);
        a.sort(String.CASE_INSENSITIVE_ORDER);
        b.sort(String.CASE_INSENSITIVE_ORDER);
        return a.equals(b);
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
