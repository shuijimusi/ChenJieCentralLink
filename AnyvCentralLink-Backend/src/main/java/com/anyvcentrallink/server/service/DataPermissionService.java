package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.DataFieldPermissionEntity;
import com.anyvcentrallink.server.entity.DataPermissionSourceEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.DataFieldPermissionRepository;
import com.anyvcentrallink.server.repository.DataPermissionSourceRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 字段级数据权限：
 * - 数据源表 / 加工表查询统一走这里；
 * - 加工表可通过 data_permission_sources 关联原始表，按原始表权限过滤；
 * - 角色来自用户管理（由 ERP 同步），无角色时隐藏受控字段。
 */
@Service
@RequiredArgsConstructor
public class DataPermissionService {

    private final DataFieldPermissionRepository fieldPermissionRepository;
    private final DataPermissionSourceRepository permissionSourceRepository;
    private final UserRepository userRepository;

    public Set<String> resolveRoles(String username) {
        if (username == null || username.isBlank()) {
            return new LinkedHashSet<>();
        }
        UserEntity user = userRepository.findFirstByUsername(username.trim()).orElse(null);
        if (user == null || user.getRoles() == null) {
            return new LinkedHashSet<>();
        }
        return new LinkedHashSet<>(user.getRoles());
    }

    public Map<String, Set<String>> rulesFor(String database, String table) {
        String db = database;
        String tb = table;
        DataPermissionSourceEntity mapping = permissionSourceRepository
                .findFirstByTargetDatabaseAndTargetTable(database, table).orElse(null);
        if (mapping != null) {
            db = mapping.getSourceDatabase();
            tb = mapping.getSourceTable();
        }
        Map<String, Set<String>> rules = new LinkedHashMap<>();
        for (DataFieldPermissionEntity item
                : fieldPermissionRepository.findByDatabaseNameAndTableNameOrderByFieldNameAsc(db, tb)) {
            if (item.getFieldName() == null) {
                continue;
            }
            rules.put(item.getFieldName().toLowerCase(Locale.ROOT),
                    new LinkedHashSet<>(UserSyncService.splitRoles(item.getAllowedRoles())));
        }
        return rules;
    }

    public Filtered filter(PklService.PklData data, String database, String table,
                           List<String> requestedFields, Set<String> roles) {
        Map<String, Set<String>> rules = rulesFor(database, table);
        List<PklService.PklColumn> columns = new ArrayList<>();
        List<String> hidden = new ArrayList<>();
        for (PklService.PklColumn column : data.columns()) {
            if (!requestedFields.isEmpty()
                    && requestedFields.stream().noneMatch(f -> f.equalsIgnoreCase(column.name()))) {
                continue;
            }
            Set<String> allowed = rules.get(column.name().toLowerCase(Locale.ROOT));
            if (allowed != null && !allowed.isEmpty() && Collections.disjoint(allowed, roles)) {
                hidden.add(column.name());
                continue;
            }
            columns.add(column);
        }
        List<String> names = columns.stream().map(PklService.PklColumn::name).toList();
        List<Map<String, Object>> rows = new ArrayList<>();
        for (Map<String, Object> row : data.rows()) {
            Map<String, Object> filtered = new LinkedHashMap<>();
            for (String name : names) {
                filtered.put(name, row.get(name));
            }
            rows.add(filtered);
        }
        return new Filtered(columns, rows, hidden, data.total(), data.missing());
    }

    public record Filtered(List<PklService.PklColumn> columns, List<Map<String, Object>> rows,
                           List<String> hiddenFields, long total, boolean missing) {
    }
}
