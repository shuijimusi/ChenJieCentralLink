package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.ErpFieldPermissionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.ErpFieldPermissionRepository;
import com.anyvcentrallink.server.service.ErpPermissionSyncService;
import com.anyvcentrallink.server.service.JdbcSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * spec168：系统管理里的字段权限统一入口。
 * <p>
 * 1）先自动识别接入库 / ERP 中「控制用户可视表、可视字段」的权限表，增量同步到平台只读镜像
 * （erp_field_permissions，按 source_database + 权限表名隔离），业务库侧只读、不由平台改写；
 * 2）识别不到任何权限表时，返回 mode=local，由前端走平台本地配置（data_field_permissions），
 * 权限只保存在平台库，不回写业务库。
 */
@Slf4j
@RestController
@RequestMapping("/api/field-permissions")
@RequiredArgsConstructor
public class FieldPermissionController {

    /** 表名命中这些关键字，视为可能的权限表。 */
    private static final List<String> TABLE_HINTS = List.of(
            "PERMISSION", "AUTH", "ROLE", "SEC", "FIELD", "权限", "角色", "字段");

    /** 平台自身元数据表：即使名字含关键字也不当作业务库权限表。 */
    private static final List<String> PLATFORM_TABLES = List.of(
            "ERP_FIELD_PERMISSIONS", "DATA_FIELD_PERMISSIONS", "APP_FIELD_PERMISSIONS",
            "DATA_SOURCE_TABLES", "DATA_CONNECTIONS", "DATA_PERMISSION_SOURCES",
            "APPS", "APP_FOLDERS", "MCP_TOOLS", "MCP_CALL_LOGS");

    private final DataConnectionRepository connectionRepository;
    private final ErpFieldPermissionRepository mirrorRepository;
    private final ErpPermissionSyncService erpSyncService;
    private final JdbcSupport jdbc;

    @GetMapping("/overview")
    public Map<String, Object> overview(@RequestParam(name = "connectionId", required = false) String connectionId) {
        DataConnectionEntity connection = resolve(connectionId);
        Map<String, Object> out = new LinkedHashMap<>();
        if (connection == null) {
            out.put("connectionId", "");
            out.put("connectionName", "");
            out.put("database", "");
            out.put("tables", List.of());
            out.put("mode", "local");
            out.put("mirrorCount", 0);
            out.put("syncedAt", "");
            return out;
        }
        List<Map<String, Object>> tables = detect(connection);
        List<ErpFieldPermissionEntity> mirror = mirrorRepository.findBySourceDatabase(connection.getDatabase());
        out.put("connectionId", connection.getId());
        out.put("connectionName", connection.getName());
        out.put("database", connection.getDatabase());
        out.put("tables", tables);
        out.put("mode", tables.isEmpty() ? "local" : "external");
        out.put("mirrorCount", mirror.size());
        out.put("syncedAt", mirror.stream()
                .map(ErpFieldPermissionEntity::getSyncedAt)
                .filter(Objects::nonNull)
                .max(String::compareTo)
                .orElse(""));
        return out;
    }

    /** 识别 + 增量同步：外部权限表 → 平台只读镜像；返回本次新增/更新/删除条数。 */
    @PostMapping("/sync")
    public Map<String, Object> sync(@RequestParam(name = "connectionId", required = false) String connectionId) {
        DataConnectionEntity connection = resolve(connectionId);
        Map<String, Object> out = new LinkedHashMap<>();
        if (connection == null) {
            out.put("total", 0);
            out.put("added", 0);
            out.put("updated", 0);
            out.put("removed", 0);
            out.put("syncedAt", "");
            return out;
        }
        String database = connection.getDatabase();
        String now = TimeUtil.now();
        List<Map<String, Object>> tables = detect(connection);
        // 金蝶库：沿用已适配的 T_SEC_FIELDPERMISSION 联表同步（能拿到角色名称）
        boolean kingdee = tables.stream()
                .anyMatch(item -> "T_SEC_FIELDPERMISSION".equalsIgnoreCase(String.valueOf(item.get("table"))));
        if (kingdee) {
            return erpSyncService.sync(connection.getId());
        }
        List<ErpFieldPermissionEntity> incoming = new ArrayList<>();
        for (Map<String, Object> table : tables) {
            incoming.addAll(readTable(connection, database, table, now));
        }

        Map<String, ErpFieldPermissionEntity> existing = new LinkedHashMap<>();
        for (ErpFieldPermissionEntity item : mirrorRepository.findBySourceDatabase(database)) {
            existing.put(naturalKey(item), item);
        }
        int added = 0;
        int updated = 0;
        int removed = 0;
        Set<String> keep = new LinkedHashSet<>();
        for (ErpFieldPermissionEntity item : incoming) {
            String key = naturalKey(item);
            keep.add(key);
            ErpFieldPermissionEntity current = existing.get(key);
            if (current == null) {
                mirrorRepository.save(item);
                added++;
            } else {
                current.setPlanNumber(item.getPlanNumber());
                current.setRoleId(item.getRoleId());
                current.setCanView(item.getCanView());
                current.setCanEdit(item.getCanEdit());
                current.setForbidStatus(item.getForbidStatus());
                current.setSyncedAt(item.getSyncedAt());
                mirrorRepository.save(current);
                updated++;
            }
        }
        for (Map.Entry<String, ErpFieldPermissionEntity> entry : existing.entrySet()) {
            if (!keep.contains(entry.getKey())) {
                mirrorRepository.delete(entry.getValue());
                removed++;
            }
        }
        out.put("total", incoming.size());
        out.put("added", added);
        out.put("updated", updated);
        out.put("removed", removed);
        out.put("syncedAt", now);
        return out;
    }

    /** 只读可视化：按权限表名列出镜像里的角色/对象/字段/可见/可编辑。 */
    @GetMapping("/external")
    public Map<String, Object> external(@RequestParam(name = "connectionId", required = false) String connectionId,
                                        @RequestParam(name = "table", defaultValue = "") String table,
                                        @RequestParam(name = "keyword", defaultValue = "") String keyword,
                                        @RequestParam(name = "page", defaultValue = "1") int page,
                                        @RequestParam(name = "pageSize", defaultValue = "100") int pageSize) {
        DataConnectionEntity connection = resolve(connectionId);
        Map<String, Object> out = new LinkedHashMap<>();
        if (connection == null) {
            out.put("list", List.of());
            out.put("total", 0);
            out.put("syncedAt", "");
            return out;
        }
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<ErpFieldPermissionEntity> all = mirrorRepository.findBySourceDatabase(connection.getDatabase());
        List<ErpFieldPermissionEntity> matched = all.stream()
                .filter(item -> table.isBlank() || table.equalsIgnoreCase(item.getPlanName()))
                .toList();
        // 金蝶镜像的 plan_name 存的是方案名称而非表名，按表名过滤为空时退化为整库视图
        List<ErpFieldPermissionEntity> scoped = matched.isEmpty() ? all : matched;
        List<ErpFieldPermissionEntity> rows = scoped.stream()
                .filter(item -> kw.isEmpty()
                        || contains(item.getRoleName(), kw)
                        || contains(item.getObjectType(), kw)
                        || contains(item.getFieldKey(), kw)
                        || contains(item.getPlanName(), kw))
                .sorted(Comparator.comparing(ErpFieldPermissionEntity::getPlanName, Comparator.nullsLast(String::compareTo))
                        .thenComparing(ErpFieldPermissionEntity::getObjectType, Comparator.nullsLast(String::compareTo))
                        .thenComparing(ErpFieldPermissionEntity::getFieldKey, Comparator.nullsLast(String::compareTo)))
                .toList();
        int current = Math.max(1, page);
        int size = Math.min(500, Math.max(1, pageSize));
        List<Map<String, Object>> list = new ArrayList<>();
        String syncedAt = "";
        for (int i = (current - 1) * size; i < Math.min(rows.size(), current * size); i++) {
            ErpFieldPermissionEntity item = rows.get(i);
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("number", text(item.getPlanNumber()));
            row.put("planName", text(item.getPlanName()));
            row.put("roleName", text(item.getRoleName()));
            row.put("objectType", text(item.getObjectType()));
            row.put("fieldKey", text(item.getFieldKey()));
            row.put("view", text(item.getCanView()));
            row.put("edit", text(item.getCanEdit()));
            row.put("forbidStatus", text(item.getForbidStatus()));
            list.add(row);
            if (syncedAt.isEmpty() && item.getSyncedAt() != null) {
                syncedAt = item.getSyncedAt();
            }
        }
        out.put("list", list);
        out.put("total", rows.size());
        out.put("syncedAt", syncedAt);
        return out;
    }

    private DataConnectionEntity resolve(String connectionId) {
        if (connectionId != null && !connectionId.isBlank()) {
            return jdbc.findConnectionOrNull(connectionId);
        }
        return connectionRepository.findAll().stream()
                .filter(item -> item.getCategory() == null || !"internal".equalsIgnoreCase(item.getCategory()))
                .findFirst()
                .orElse(null);
    }

    /** 扫描库内表名/列名，识别控制「可视表 / 可视字段」的权限表。 */
    private List<Map<String, Object>> detect(DataConnectionEntity connection) {
        List<Map<String, Object>> result = new ArrayList<>();
        try (Connection c = jdbc.open(connection, connection.getDatabase())) {
            List<String[]> tables = new ArrayList<>();
            String sql = "SELECT TABLE_SCHEMA, TABLE_NAME FROM INFORMATION_SCHEMA.TABLES WHERE TABLE_TYPE = 'BASE TABLE'";
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                while (rs.next()) {
                    String schema = rs.getString(1);
                    String table = rs.getString(2);
                    if (matchesHint(table)) {
                        tables.add(new String[]{schema, table});
                    }
                }
            }
            for (String[] pair : tables) {
                List<String> columns = columns(c, pair[0], pair[1]);
                String role = pick(columns, "ROLE", "角色");
                String field = pick(columns, "FIELD", "COLUMN", "字段", "列");
                String view = pick(columns, "VIEW", "VISIBLE", "查看", "可见");
                if (role == null || field == null || view == null) {
                    continue;
                }
                String object = pick(columns, "OBJECT", "ENTITY", "TABLE", "FORM", "业务对象", "表名");
                String edit = pick(columns, "EDIT", "MODIFY", "可编辑", "修改");
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("schema", pair[0]);
                item.put("table", pair[1]);
                item.put("roleColumn", role);
                item.put("objectColumn", object == null ? "" : object);
                item.put("fieldColumn", field);
                item.put("viewColumn", view);
                item.put("editColumn", edit == null ? "" : edit);
                result.add(item);
            }
        } catch (Exception e) {
            log.warn("字段权限表识别失败（{}）：{}", connection.getName(), e.getMessage());
        }
        return result;
    }

    private boolean matchesHint(String table) {
        if (table == null) {
            return false;
        }
        String upper = table.toUpperCase(Locale.ROOT);
        if (PLATFORM_TABLES.contains(upper)) {
            return false;
        }
        return TABLE_HINTS.stream().anyMatch(upper::contains);
    }

    private List<String> columns(Connection c, String schema, String table) {
        List<String> columns = new ArrayList<>();
        String sql = "SELECT COLUMN_NAME FROM INFORMATION_SCHEMA.COLUMNS WHERE TABLE_NAME = ? AND TABLE_SCHEMA = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, table);
            ps.setString(2, schema);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    columns.add(rs.getString(1));
                }
            }
        } catch (Exception e) {
            log.debug("读取列失败 {}: {}", table, e.getMessage());
        }
        return columns;
    }

    private String pick(List<String> columns, String... hints) {
        for (String hint : hints) {
            String upperHint = hint.toUpperCase(Locale.ROOT);
            List<String> matched = columns.stream()
                    .filter(column -> column != null && column.toUpperCase(Locale.ROOT).contains(upperHint))
                    .toList();
            if (matched.isEmpty()) {
                continue;
            }
            // 同含义多列时优先取名称列（如 ROLE_NAME 优于 ROLE_ID）
            return matched.stream()
                    .filter(column -> column.toUpperCase(Locale.ROOT).contains("NAME"))
                    .findFirst()
                    .orElse(matched.get(0));
        }
        return null;
    }

    /** 读取一张权限表的规则行，映射到只读镜像结构。 */
    private List<ErpFieldPermissionEntity> readTable(DataConnectionEntity connection,
                                                     String database,
                                                     Map<String, Object> table,
                                                     String now) {
        String schema = String.valueOf(table.get("schema"));
        String name = String.valueOf(table.get("table"));
        String role = String.valueOf(table.get("roleColumn"));
        String object = String.valueOf(table.getOrDefault("objectColumn", ""));
        String field = String.valueOf(table.get("fieldColumn"));
        String view = String.valueOf(table.get("viewColumn"));
        String edit = String.valueOf(table.getOrDefault("editColumn", ""));

        List<String> selects = new ArrayList<>();
        selects.add(jdbc.quote(role));
        selects.add(object.isBlank() ? "NULL" : jdbc.quote(object));
        selects.add(jdbc.quote(field));
        selects.add(jdbc.quote(view));
        selects.add(edit.isBlank() ? "NULL" : jdbc.quote(edit));

        String sql = "SELECT " + String.join(", ", selects) + " FROM " + jdbc.qualified(schema, name);
        List<ErpFieldPermissionEntity> rows = new ArrayList<>();
        try (Connection c = jdbc.open(connection, database);
             Statement st = c.createStatement()) {
            st.setMaxRows(5000);
            try (ResultSet rs = st.executeQuery(sql)) {
                while (rs.next()) {
                    String roleName = text(rs.getString(1));
                    String objectName = text(rs.getString(2));
                    String fieldName = text(rs.getString(3));
                    if (fieldName.isBlank()) {
                        continue;
                    }
                    ErpFieldPermissionEntity item = new ErpFieldPermissionEntity();
                    item.setSourceDatabase(database);
                    item.setPlanNumber(name);
                    item.setPlanName(name);
                    item.setRoleId(roleName);
                    item.setRoleName(roleName);
                    item.setObjectType(objectName.isBlank() ? name : objectName);
                    item.setFieldKey(fieldName);
                    item.setCanView(text(rs.getString(4)));
                    item.setCanEdit(text(rs.getString(5)));
                    item.setForbidStatus("");
                    item.setSyncedAt(now);
                    item.setId(UUID.nameUUIDFromBytes(
                            (database + "|" + name + "|" + roleName + "|" + objectName + "|" + fieldName)
                                    .getBytes(StandardCharsets.UTF_8)).toString());
                    rows.add(item);
                }
            }
        } catch (Exception e) {
            log.warn("权限表 {} 同步失败：{}", name, e.getMessage());
        }
        return rows;
    }

    private String naturalKey(ErpFieldPermissionEntity item) {
        return String.join("|",
                text(item.getSourceDatabase()).toLowerCase(Locale.ROOT),
                text(item.getPlanName()).toLowerCase(Locale.ROOT),
                text(item.getRoleName()).toLowerCase(Locale.ROOT),
                text(item.getObjectType()).toLowerCase(Locale.ROOT),
                text(item.getFieldKey()).toLowerCase(Locale.ROOT));
    }

    private boolean contains(String value, String keyword) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(keyword);
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }
}
