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
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * 金蝶云星空权限同步：角色 → 业务对象（FormId）→ 查看/新增/修改/删除，以及字段可见/可编辑。
 * <p>
 * 源表：T_SEC_FUNCPERMISSION + T_SEC_FUNCPERMISSIONENTRY + T_SEC_PERMISSIONITEM（BOS_VIEW / BOS_NEW /
 * BOS_MODIFY / BOS_BATCHMODIFY / BOS_DELETE），字段权限走 T_SEC_FIELDPERMISSION + ENTRY。
 * 目标：data_table_permissions / data_field_permissions，source=KINGDEE，source_ref=账套库。
 * 首次全量写入，之后按自然键对比只写变化的行；源端删除的规则同步清理。单向同步，绝不回写 ERP。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KingdeePermissionSyncService {

    public static final String SOURCE = "KINGDEE";
    private static final String LOCALE_ID = "2052";

    private static final String TABLE_SQL = """
            SELECT fp.FROLEID AS ROLE_ID,
                   rl.FNAME AS ROLE_NAME,
                   fp.FOBJECTTYPEID AS OBJECT_TYPE,
                   pi.FNUMBER AS ACTION_CODE
            FROM T_SEC_FUNCPERMISSION fp
            JOIN T_SEC_FUNCPERMISSIONENTRY e ON e.FITEMID = fp.FITEMID
            JOIN T_SEC_PERMISSIONITEM pi ON pi.FITEMID = e.FPERMISSIONITEMID
            LEFT JOIN T_SEC_ROLE_L rl ON rl.FROLEID = fp.FROLEID AND rl.FLOCALEID = """ + LOCALE_ID + """
            WHERE fp.FOBJECTTYPEID IS NOT NULL AND fp.FOBJECTTYPEID <> ''
              AND pi.FNUMBER IN ('BOS_VIEW','BOS_NEW','BOS_MODIFY','BOS_BATCHMODIFY','BOS_DELETE')
              AND (fp.FFORBIDSTATUS IS NULL OR fp.FFORBIDSTATUS <> 'B')
            """;

    private static final String FIELD_SQL = """
            SELECT fp.FROLEID AS ROLE_ID,
                   rl.FNAME AS ROLE_NAME,
                   fp.FOBJECTTYPEID AS OBJECT_TYPE,
                   e.FFIELDKEY AS FIELD_KEY,
                   e.FVIEW AS CAN_VIEW,
                   e.FEDIT AS CAN_EDIT
            FROM T_SEC_FIELDPERMISSION fp
            JOIN T_SEC_FIELDPERMISSIONENTRY e ON e.FITEMID = fp.FITEMID
            LEFT JOIN T_SEC_ROLE_L rl ON rl.FROLEID = fp.FROLEID AND rl.FLOCALEID = """ + LOCALE_ID + """
            WHERE fp.FOBJECTTYPEID IS NOT NULL AND fp.FOBJECTTYPEID <> ''
              AND e.FFIELDKEY IS NOT NULL AND e.FFIELDKEY <> ''
              AND (fp.FFORBIDSTATUS IS NULL OR fp.FFORBIDSTATUS <> 'B')
            """;

    private final DataConnectionRepository connectionRepository;
    private final DataTablePermissionRepository tablePermissionRepository;
    private final DataFieldPermissionRepository fieldPermissionRepository;
    private final DataPermissionService permissionService;
    private final JdbcSupport jdbc;

    public DataConnectionEntity resolveConnection(String connectionId) {
        if (connectionId != null && !connectionId.isBlank()) {
            return jdbc.findConnection(connectionId);
        }
        for (DataConnectionEntity item : connectionRepository.findAll()) {
            String category = item.getCategory() == null ? "" : item.getCategory().toLowerCase(Locale.ROOT);
            String name = item.getName() == null ? "" : item.getName();
            String type = item.getType() == null ? "" : item.getType();
            if (category.contains("kingdee") || name.contains("金蝶") || name.contains("K3")
                    || type.contains("金蝶")) {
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
                    "未找到金蝶类别的数据库连接：请先在「连接与授权」里接入金蝶账套库");
        }
        String database = conn.getDatabase();
        if (database == null || database.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "金蝶连接缺少库名（db_name）");
        }
        String now = TimeUtil.now();

        List<DataTablePermissionEntity> tableRows = new ArrayList<>();
        List<DataFieldPermissionEntity> fieldRows = new ArrayList<>();
        try (Connection c = jdbc.open(conn, database)) {
            Map<String, TableAgg> agg = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement(TABLE_SQL);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String roleId = text(rs.getString("ROLE_ID"));
                    String roleName = roleText(rs.getString("ROLE_NAME"), roleId);
                    String object = text(rs.getString("OBJECT_TYPE"));
                    String action = text(rs.getString("ACTION_CODE")).toUpperCase(Locale.ROOT);
                    if (object.isEmpty()) {
                        continue;
                    }
                    TableAgg item = agg.computeIfAbsent(roleId + "|" + object,
                            key -> new TableAgg(roleId, roleName, object));
                    item.apply(action);
                }
            }
            for (TableAgg item : agg.values()) {
                DataTablePermissionEntity entity = new DataTablePermissionEntity();
                entity.setId(HashIds.of("dtp_", SOURCE, database, item.roleId, item.object));
                entity.setDatabaseName(database);
                entity.setTableName(item.object);
                entity.setAllowedRoles(item.roleName);
                entity.setCanView(item.view ? "Y" : "N");
                entity.setCanCreate(item.create ? "Y" : "N");
                entity.setCanUpdate(item.update ? "Y" : "N");
                entity.setCanDelete(item.delete ? "Y" : "N");
                entity.setSource(SOURCE);
                entity.setSourceRef(database);
                entity.setNote("金蝶角色 " + item.roleName + "（" + item.roleId + "）");
                entity.setUpdatedAt(now);
                tableRows.add(entity);
            }

            Map<String, FieldAgg> fieldAgg = new LinkedHashMap<>();
            try (PreparedStatement ps = c.prepareStatement(FIELD_SQL);
                 ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String roleId = text(rs.getString("ROLE_ID"));
                    String roleName = roleText(rs.getString("ROLE_NAME"), roleId);
                    String object = text(rs.getString("OBJECT_TYPE"));
                    String field = text(rs.getString("FIELD_KEY"));
                    if (object.isEmpty() || field.isEmpty()) {
                        continue;
                    }
                    FieldAgg item = fieldAgg.computeIfAbsent(roleId + "|" + object + "|" + field,
                            key -> new FieldAgg(roleId, roleName, object, field));
                    item.view = item.view || flag(rs.getString("CAN_VIEW"));
                    item.edit = item.edit || flag(rs.getString("CAN_EDIT"));
                }
            }
            for (FieldAgg item : fieldAgg.values()) {
                DataFieldPermissionEntity entity = new DataFieldPermissionEntity();
                entity.setId(HashIds.of("dfp_", SOURCE, database, item.roleId, item.object, item.field));
                entity.setDatabaseName(database);
                entity.setTableName(item.object);
                entity.setFieldName(item.field);
                entity.setAllowedRoles(item.roleName);
                entity.setCanView(item.view ? "Y" : "N");
                entity.setCanEdit(item.edit ? "Y" : "N");
                entity.setSource(SOURCE);
                entity.setSourceRef(database);
                entity.setNote("金蝶字段权限 · " + item.roleName);
                entity.setUpdatedAt(now);
                fieldRows.add(entity);
            }
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "读取金蝶权限失败（确认库中有 T_SEC_FUNCPERMISSION 等表）: " + e.getMessage());
        }

        int[] tableStat = upsertTables(database, tableRows, now);
        int[] fieldStat = upsertFields(database, fieldRows, now);
        permissionService.invalidate();

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("brand", SOURCE);
        result.put("database", database);
        result.put("connectionName", conn.getName());
        result.put("roles", tableRows.stream().map(DataTablePermissionEntity::getAllowedRoles)
                .distinct().count());
        result.put("tables", tableRows.size());
        result.put("tableAdded", tableStat[0]);
        result.put("tableUpdated", tableStat[1]);
        result.put("tableRemoved", tableStat[2]);
        result.put("fields", fieldRows.size());
        result.put("fieldAdded", fieldStat[0]);
        result.put("fieldUpdated", fieldStat[1]);
        result.put("fieldRemoved", fieldStat[2]);
        result.put("incremental", tableStat[0] < tableRows.size());
        result.put("syncedAt", now);
        result.put("note", "金蝶权限为只读镜像：平台内不可编辑，同步不写回 ERP；未识别的动作（审核/打印等）不参与表级 CRUD");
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

    private String roleText(String roleName, String roleId) {
        String value = text(roleName);
        return value.isEmpty() ? "K3ROLE_" + roleId : value;
    }

    private boolean flag(String value) {
        return "1".equals(value) || "Y".equalsIgnoreCase(value) || "true".equalsIgnoreCase(value);
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }

    private static final class TableAgg {
        private final String roleId;
        private final String roleName;
        private final String object;
        private boolean view;
        private boolean create;
        private boolean update;
        private boolean delete;

        private TableAgg(String roleId, String roleName, String object) {
            this.roleId = roleId;
            this.roleName = roleName;
            this.object = object;
        }

        private void apply(String action) {
            switch (action) {
                case "BOS_VIEW" -> view = true;
                case "BOS_NEW" -> create = true;
                case "BOS_MODIFY", "BOS_BATCHMODIFY" -> update = true;
                case "BOS_DELETE" -> delete = true;
                default -> {
                }
            }
        }
    }

    private static final class FieldAgg {
        private final String roleId;
        private final String roleName;
        private final String object;
        private final String field;
        private boolean view;
        private boolean edit;

        private FieldAgg(String roleId, String roleName, String object, String field) {
            this.roleId = roleId;
            this.roleName = roleName;
            this.object = object;
            this.field = field;
        }
    }
}
