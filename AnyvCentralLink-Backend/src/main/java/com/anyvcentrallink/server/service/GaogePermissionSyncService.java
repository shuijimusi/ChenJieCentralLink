package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.HashIds;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataFieldPermissionEntity;
import com.anyvcentrallink.server.entity.DataTablePermissionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataFieldPermissionRepository;
import com.anyvcentrallink.server.repository.DataTablePermissionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 高格（及同源 MES / PLM）权限同步：按 permission_profiles 的模板读取 RLE 权限族。
 * <p>
 * 高格是「禁止式」授权：RLEPERM / RLEFDPERM 里出现 DENYFOR 记录表示禁止，没有记录即放行，
 * 正好对应平台「表无规则=全开放」的默认语义。
 * 操作代号（PROCID）→ 表名 的对照靠模板里的 objectMap，人工确认一次后同品牌账套复用；
 * 未对照的操作不落规则，并在同步结果里列出来等确认。单向只读，绝不回写 ERP。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class GaogePermissionSyncService {

    public static final String SOURCE = "GAOGE";
    private static final Pattern IDENT = Pattern.compile("^[A-Za-z_][A-Za-z0-9_]{0,80}$");

    private final DataConnectionRepository connectionRepository;
    private final DataTablePermissionRepository tablePermissionRepository;
    private final DataFieldPermissionRepository fieldPermissionRepository;
    private final PermissionProfilerService profilerService;
    private final DataPermissionService permissionService;
    private final JdbcSupport jdbc;

    public DataConnectionEntity resolveConnection(String connectionId) {
        if (connectionId != null && !connectionId.isBlank()) {
            return jdbc.findConnection(connectionId);
        }
        for (DataConnectionEntity item : connectionRepository.findAll()) {
            String text = ((item.getCategory() == null ? "" : item.getCategory()) + " "
                    + (item.getName() == null ? "" : item.getName()) + " "
                    + (item.getType() == null ? "" : item.getType())).toUpperCase(Locale.ROOT);
            if (text.contains("GAOGE") || text.contains("高格") || text.contains("ALWAY")
                    || text.contains("MES") || text.contains("PLM")) {
                return item;
            }
        }
        return null;
    }

    @Transactional
    public Map<String, Object> sync(String connectionId) {
        DataConnectionEntity conn = resolveConnection(connectionId);
        if (conn == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "未找到高格/MES/PLM 类别的数据库连接");
        }
        String database = conn.getDatabase();
        if (database == null || database.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "连接缺少库名（db_name）");
        }
        String now = TimeUtil.now();
        Set<String> tables = new LinkedHashSet<>();
        Map<String, String> roleNames = new LinkedHashMap<>();
        Map<String, Integer> pendingOperations = new LinkedHashMap<>();
        List<Map<String, Object>> pendingOperationRows = new ArrayList<>();
        Set<String> pendingFields = new LinkedHashSet<>();

        List<DataTablePermissionEntity> tableRows = new ArrayList<>();
        List<DataFieldPermissionEntity> fieldRows = new ArrayList<>();
        PermissionProfilerService.Mapping mapping;
        int skipped = 0;

        try (Connection c = jdbc.open(conn, database)) {
            try (Statement st = c.createStatement();
                 ResultSet rs = st.executeQuery("SELECT name FROM sys.tables")) {
                while (rs.next()) {
                    tables.add(rs.getString(1));
                }
            }
            mapping = profilerService.mappingFor(conn, database, tables);
            if (mapping == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "未识别到高格 RLE 权限表：请先运行「权限来源探测」并确认模板");
            }
            roleNames.putAll(loadRoles(c, mapping.role()));

            if (mapping.hasTablePermission()) {
                PermissionProfilerService.TablePermissionMapping tm = mapping.tablePermission();
                Map<String, String> objectMap = new LinkedHashMap<>();
                for (Map.Entry<String, String> entry : tm.objectMap().entrySet()) {
                    objectMap.put(norm(entry.getKey()), entry.getValue());
                }
                String sql = "SELECT " + ident(tm.roleColumn()) + " AS ROLE_ID, "
                        + ident(tm.objectColumn()) + " AS OBJECT_ID"
                        + (blank(tm.denyColumn()) ? "" : ", " + ident(tm.denyColumn()) + " AS DENY_VALUE")
                        + " FROM " + ident(tm.table());
                Map<String, Integer> counts = new LinkedHashMap<>();
                try (PreparedStatement ps = c.prepareStatement(sql);
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String roleId = text(rs.getString("ROLE_ID"));
                        String objectId = text(rs.getString("OBJECT_ID"));
                        if (roleId.isEmpty() || objectId.isEmpty()) {
                            continue;
                        }
                        if (!blank(tm.denyColumn()) && !truthy(rs.getString("DENY_VALUE"))) {
                            continue;
                        }
                        String target = objectMap.get(norm(objectId));
                        if (target == null || target.isBlank()) {
                            pendingOperations.merge(objectId, 1, Integer::sum);
                            continue;
                        }
                        counts.merge(roleId + "|" + target, 1, Integer::sum);
                    }
                }
                for (Map.Entry<String, Integer> entry : counts.entrySet()) {
                    String[] parts = entry.getKey().split("\\|", 2);
                    String roleId = parts[0];
                    String table = parts[1];
                    String roleName = roleNames.getOrDefault(roleId, roleId);
                    boolean deny = tm.denySemantics();
                    DataTablePermissionEntity entity = new DataTablePermissionEntity();
                    entity.setId(HashIds.of("dtp_", SOURCE, database, roleName, table));
                    entity.setDatabaseName(database);
                    entity.setTableName(table);
                    entity.setAllowedRoles(roleName);
                    entity.setCanView(deny ? "N" : "Y");
                    entity.setCanCreate(deny ? "N" : "Y");
                    entity.setCanUpdate(deny ? "N" : "Y");
                    entity.setCanDelete(deny ? "N" : "Y");
                    entity.setSource(SOURCE);
                    entity.setSourceRef(database);
                    entity.setNote("高格操作代号 " + parts[0] + "=" + table);
                    entity.setUpdatedAt(now);
                    tableRows.add(entity);
                }
            }

            if (mapping.hasFieldPermission()) {
                PermissionProfilerService.FieldPermissionMapping fm = mapping.fieldPermission();
                String sql = "SELECT " + ident(fm.roleColumn()) + " AS ROLE_ID, "
                        + ident(fm.tableColumn()) + " AS TABLE_NAME, "
                        + ident(fm.fieldColumn()) + " AS FIELD_NAME"
                        + (blank(fm.denyColumn()) ? "" : ", " + ident(fm.denyColumn()) + " AS DENY_VALUE")
                        + " FROM " + ident(fm.table());
                Map<String, Boolean> seen = new LinkedHashMap<>();
                try (PreparedStatement ps = c.prepareStatement(sql);
                     ResultSet rs = ps.executeQuery()) {
                    while (rs.next()) {
                        String roleId = text(rs.getString("ROLE_ID"));
                        String table = text(rs.getString("TABLE_NAME"));
                        String field = text(rs.getString("FIELD_NAME"));
                        if (roleId.isEmpty() || table.isEmpty() || field.isEmpty()) {
                            continue;
                        }
                        if (!blank(fm.denyColumn()) && !truthy(rs.getString("DENY_VALUE"))) {
                            continue;
                        }
                        String roleName = roleNames.getOrDefault(roleId, roleId);
                        boolean deny = fm.denySemantics();
                        DataFieldPermissionEntity entity = new DataFieldPermissionEntity();
                        entity.setId(HashIds.of("dfp_", SOURCE, database, roleName, table, field));
                        entity.setDatabaseName(database);
                        entity.setTableName(table);
                        entity.setFieldName(field);
                        entity.setAllowedRoles(roleName);
                        entity.setCanView(deny ? "N" : "Y");
                        entity.setCanEdit(deny ? "N" : "Y");
                        entity.setSource(SOURCE);
                        entity.setSourceRef(database);
                        entity.setNote("高格字段权限 · 角色 " + roleName);
                        entity.setUpdatedAt(now);
                        if (seen.putIfAbsent(entity.getId(), Boolean.TRUE) == null) {
                            fieldRows.add(entity);
                        }
                    }
                }
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "读取高格权限失败（库是否在线、账号是否有读权限）: " + e.getMessage());
        }

        int[] tableStat = upsertTables(database, tableRows, now);
        int[] fieldStat = upsertFields(database, fieldRows, now);
        permissionService.invalidate();

        for (Map.Entry<String, Integer> entry : pendingOperations.entrySet()) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("operation", entry.getKey());
            item.put("count", entry.getValue());
            pendingOperationRows.add(item);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("brand", SOURCE);
        result.put("database", database);
        result.put("connectionName", conn.getName());
        result.put("family", mapping.family());
        result.put("profileStatus", mapping.status());
        result.put("roles", roleNames.size());
        result.put("tables", tableRows.size());
        result.put("tableAdded", tableStat[0]);
        result.put("tableUpdated", tableStat[1]);
        result.put("tableRemoved", tableStat[2]);
        result.put("fields", fieldRows.size());
        result.put("fieldAdded", fieldStat[0]);
        result.put("fieldUpdated", fieldStat[1]);
        result.put("fieldRemoved", fieldStat[2]);
        result.put("pendingOperations", pendingOperationRows);
        result.put("pendingOperationCount", pendingOperationRows.size());
        result.put("syncedAt", now);
        if (!pendingOperationRows.isEmpty()) {
            result.put("note", "有 " + pendingOperationRows.size()
                    + " 个未对照的操作代号未落规则：请在「表权限 → 来源模板」里把这些代号指向表名后重新同步"
                    + "（未对照的部分保持全开放，不会被误锁）");
        } else {
            result.put("note", "高格权限为只读镜像：平台内不可编辑，同步不写回 ERP");
        }
        return result;
    }

    private Map<String, String> loadRoles(Connection c, PermissionProfilerService.RoleMapping role) {
        Map<String, String> result = new LinkedHashMap<>();
        if (role == null || blank(role.table()) || blank(role.idColumn())) {
            return result;
        }
        String sql = "SELECT " + ident(role.idColumn()) + " AS ID, "
                + ident(blank(role.nameColumn()) ? role.idColumn() : role.nameColumn()) + " AS NAME"
                + " FROM " + ident(role.table());
        try (PreparedStatement ps = c.prepareStatement(sql);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String id = text(rs.getString("ID"));
                String name = text(rs.getString("NAME"));
                if (id.isEmpty()) {
                    continue;
                }
                result.put(id, role.nameMap().getOrDefault(name, name.isEmpty() ? id : name));
            }
        } catch (Exception e) {
            log.warn("读取角色表失败: {}", e.getMessage());
        }
        return result;
    }

    private int[] upsertTables(String database, List<DataTablePermissionEntity> incoming, String now) {
        Map<String, DataTablePermissionEntity> existing = new LinkedHashMap<>();
        for (DataTablePermissionEntity item
                : tablePermissionRepository.findByDatabaseNameAndSourceRef(database, database)) {
            if (SOURCE.equalsIgnoreCase(item.getSource())) {
                existing.put(item.getId(), item);
            }
        }
        int added = 0;
        int updated = 0;
        for (DataTablePermissionEntity item : incoming) {
            DataTablePermissionEntity old = existing.remove(item.getId());
            if (old == null) {
                tablePermissionRepository.save(item);
                added++;
                continue;
            }
            if (!Objects.equals(old.getCanView(), item.getCanView())
                    || !Objects.equals(old.getCanCreate(), item.getCanCreate())
                    || !Objects.equals(old.getCanUpdate(), item.getCanUpdate())
                    || !Objects.equals(old.getCanDelete(), item.getCanDelete())
                    || !Objects.equals(old.getAllowedRoles(), item.getAllowedRoles())) {
                old.setAllowedRoles(item.getAllowedRoles());
                old.setCanView(item.getCanView());
                old.setCanCreate(item.getCanCreate());
                old.setCanUpdate(item.getCanUpdate());
                old.setCanDelete(item.getCanDelete());
                old.setNote(item.getNote());
                old.setUpdatedAt(now);
                tablePermissionRepository.save(old);
                updated++;
            }
        }
        int removed = existing.size();
        existing.values().forEach(tablePermissionRepository::delete);
        return new int[]{added, updated, removed};
    }

    private int[] upsertFields(String database, List<DataFieldPermissionEntity> incoming, String now) {
        Map<String, DataFieldPermissionEntity> existing = new LinkedHashMap<>();
        for (DataFieldPermissionEntity item
                : fieldPermissionRepository.findByDatabaseNameOrderByTableNameAscFieldNameAsc(database)) {
            if (SOURCE.equalsIgnoreCase(item.getSource())) {
                existing.put(item.getId(), item);
            }
        }
        int added = 0;
        int updated = 0;
        for (DataFieldPermissionEntity item : incoming) {
            DataFieldPermissionEntity old = existing.remove(item.getId());
            if (old == null) {
                fieldPermissionRepository.save(item);
                added++;
                continue;
            }
            if (!Objects.equals(old.getCanView(), item.getCanView())
                    || !Objects.equals(old.getCanEdit(), item.getCanEdit())
                    || !Objects.equals(old.getAllowedRoles(), item.getAllowedRoles())) {
                old.setAllowedRoles(item.getAllowedRoles());
                old.setCanView(item.getCanView());
                old.setCanEdit(item.getCanEdit());
                old.setNote(item.getNote());
                old.setUpdatedAt(now);
                fieldPermissionRepository.save(old);
                updated++;
            }
        }
        int removed = existing.size();
        existing.values().forEach(fieldPermissionRepository::delete);
        return new int[]{added, updated, removed};
    }

    private String ident(String name) {
        String value = name == null ? "" : name.trim();
        if (!IDENT.matcher(value).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "非法表名/列名：" + name);
        }
        return "[" + value + "]";
    }

    private String norm(String value) {
        return value == null ? "" : value.trim().toLowerCase(Locale.ROOT);
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }

    private boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private boolean truthy(String value) {
        if (value == null) {
            return false;
        }
        String v = value.trim().toUpperCase(Locale.ROOT);
        return "1".equals(v) || "Y".equals(v) || "T".equals(v) || "TRUE".equals(v)
                || "是".equals(v) || "禁止".equals(v);
    }
}
