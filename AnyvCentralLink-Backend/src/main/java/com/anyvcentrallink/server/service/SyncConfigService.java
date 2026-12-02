package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SyncConfigEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.SyncConfigRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;

/**
 * ERP 用户 / 权限同步：
 * 配置中指定连接、来源表和列，按列映射增量刷新用户管理中的用户与角色。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SyncConfigService {

    private final SyncConfigRepository syncConfigRepository;
    private final UserRepository userRepository;
    private final JdbcSupport jdbc;

    public SyncConfigEntity run(String id) {
        SyncConfigEntity config = syncConfigRepository.findById(id).orElse(null);
        if (config == null) {
            return null;
        }
        int affected = 0;
        try {
            affected = sync(config);
            config.setLastMessage("同步成功，更新 " + affected + " 个用户");
        } catch (Exception e) {
            log.warn("用户权限同步失败 {}: {}", config.getName(), e.getMessage());
            config.setLastMessage("同步失败: " + truncate(e.getMessage(), 400));
        }
        config.setLastSyncAt(TimeUtil.now());
        config.setUpdatedAt(TimeUtil.now());
        return syncConfigRepository.save(config);
    }

    private int sync(SyncConfigEntity config) throws Exception {
        if (config.getConnectionId() == null || config.getSourceTable() == null
                || config.getUsernameColumn() == null) {
            throw new IllegalArgumentException("连接、来源表、用户名列不能为空");
        }
        var connection = jdbc.findConnection(config.getConnectionId());
        List<String> columns = new ArrayList<>();
        columns.add(ident(config.getUsernameColumn()));
        if (config.getRealnameColumn() != null && !config.getRealnameColumn().isBlank()) {
            columns.add(ident(config.getRealnameColumn()));
        }
        if (config.getDepartmentColumn() != null && !config.getDepartmentColumn().isBlank()) {
            columns.add(ident(config.getDepartmentColumn()));
        }
        if (config.getRoleColumn() != null && !config.getRoleColumn().isBlank()) {
            columns.add(ident(config.getRoleColumn()));
        }
        String sql = "SELECT " + String.join(", ", columns) + " FROM " + tableRef(config.getSourceTable());
        int updated = 0;
        try (Connection c = jdbc.open(connection, connection.getDatabase());
             PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String username = rs.getString(1);
                if (username == null || username.isBlank()) {
                    continue;
                }
                String realName = columnValue(rs, config.getRealnameColumn());
                String department = columnValue(rs, config.getDepartmentColumn());
                String role = columnValue(rs, config.getRoleColumn());
                UserEntity user = userRepository.findFirstByUsername(username.trim()).orElse(null);
                if (user == null) {
                    user = new UserEntity();
                    user.setUsername(username.trim());
                    user.setRealname(realName == null ? username.trim() : realName);
                    user.setMobile("");
                    user.setEmail("");
                    user.setDepartment(department == null ? "" : department);
                    user.setRoles(UserSyncService.splitRoles(role));
                    user.setStatus("active");
                    user.setLastLogin("-");
                    user.setCreatedAt(TimeUtil.today());
                } else {
                    if (realName != null && !realName.isBlank()) {
                        user.setRealname(realName);
                    }
                    if (department != null && !department.isBlank()) {
                        user.setDepartment(department);
                    }
                    if (role != null && !role.isBlank()) {
                        user.setRoles(UserSyncService.splitRoles(role));
                    }
                }
                userRepository.save(user);
                updated++;
            }
        }
        return updated;
    }

    private String columnValue(ResultSet rs, String column) throws Exception {
        if (column == null || column.isBlank()) {
            return null;
        }
        return rs.getString(column);
    }

    private String ident(String name) {
        String safe = name == null ? "" : name.trim().replace("]", "]]");
        if (safe.isBlank()) {
            throw new IllegalArgumentException("列名不能为空");
        }
        return "[" + safe + "]";
    }

    private String tableRef(String table) {
        String value = table == null ? "" : table.trim();
        if (value.isBlank()) {
            throw new IllegalArgumentException("来源表不能为空");
        }
        String[] parts = value.split("\\.");
        List<String> quoted = new ArrayList<>();
        for (String part : parts) {
            quoted.add(ident(part));
        }
        if (quoted.size() == 1) {
            quoted.add(0, "[dbo]");
        }
        return String.join(".", quoted);
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
