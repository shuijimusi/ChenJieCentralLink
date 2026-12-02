package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.ErpFieldPermissionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.ErpFieldPermissionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * ERP（金蝶）字段权限增量同步。
 * <p>
 * 源：T_SEC_FIELDPERMISSION（方案头：角色 + 业务对象）+ T_SEC_FIELDPERMISSIONENTRY
 * （明细：字段、可见、可编辑）+ T_SEC_ROLE_L（角色名）。
 * 目标：平台库 erp_field_permissions 只读镜像。增量按自然键 upsert，源端删除的规则同步删除。
 * 该镜像不参与平台鉴权，也不写入 data_source_tables，因此不会出现在数据源数据列表。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ErpPermissionSyncService {

    private static final String SOURCE_SQL = """
            SELECT p.FNUMBER AS PLAN_NUMBER,
                   p.FDESCRIPTION AS PLAN_NAME,
                   p.FROLEID AS ROLE_ID,
                   rl.FNAME AS ROLE_NAME,
                   p.FOBJECTTYPEID AS OBJECT_TYPE,
                   e.FFIELDKEY AS FIELD_KEY,
                   e.FVIEW AS CAN_VIEW,
                   e.FEDIT AS CAN_EDIT,
                   p.FFORBIDSTATUS AS FORBID_STATUS
            FROM T_SEC_FIELDPERMISSION p
            LEFT JOIN T_SEC_FIELDPERMISSIONENTRY e ON e.FITEMID = p.FITEMID
            LEFT JOIN T_SEC_ROLE_L rl ON rl.FROLEID = p.FROLEID AND rl.FLOCALEID = 2052
            """;

    private final DataConnectionRepository connectionRepository;
    private final ErpFieldPermissionRepository permissionRepository;
    private final JdbcSupport jdbc;

    public DataConnectionEntity resolveConnection(String connectionId) {
        if (connectionId != null && !connectionId.isBlank()) {
            return jdbc.findConnection(connectionId);
        }
        return connectionRepository.findAll().stream()
                .filter(item -> item.getCategory() != null && "kingdee".equalsIgnoreCase(item.getCategory()))
                .findFirst()
                .orElse(null);
    }

    public Map<String, Object> sync(String connectionId) {
        DataConnectionEntity conn = resolveConnection(connectionId);
        if (conn == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "未找到金蝶（kingdee）类别的数据库连接");
        }
        String database = conn.getDatabase();
        String now = TimeUtil.now();
        List<ErpFieldPermissionEntity> incoming = new ArrayList<>();
        try (Connection c = jdbc.open(conn, database);
             PreparedStatement ps = c.prepareStatement(SOURCE_SQL);
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ErpFieldPermissionEntity item = new ErpFieldPermissionEntity();
                item.setPlanNumber(text(rs.getString("PLAN_NUMBER")));
                item.setPlanName(text(rs.getString("PLAN_NAME")));
                item.setRoleId(text(rs.getString("ROLE_ID")));
                item.setRoleName(text(rs.getString("ROLE_NAME")));
                item.setObjectType(text(rs.getString("OBJECT_TYPE")));
                item.setFieldKey(text(rs.getString("FIELD_KEY")));
                item.setCanView(text(rs.getString("CAN_VIEW")));
                item.setCanEdit(text(rs.getString("CAN_EDIT")));
                item.setForbidStatus(text(rs.getString("FORBID_STATUS")));
                item.setSourceDatabase(database);
                item.setSyncedAt(now);
                item.setId(hashId(database, item.getPlanNumber(), item.getRoleId(),
                        item.getObjectType(), item.getFieldKey()));
                incoming.add(item);
            }
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "读取 ERP 字段权限失败（确认库中有 T_SEC_FIELDPERMISSION 等表）: " + e.getMessage());
        }

        Map<String, ErpFieldPermissionEntity> existing = new LinkedHashMap<>();
        for (ErpFieldPermissionEntity item : permissionRepository.findBySourceDatabase(database)) {
            existing.put(item.getId(), item);
        }
        int added = 0;
        int updated = 0;
        for (ErpFieldPermissionEntity item : incoming) {
            ErpFieldPermissionEntity old = existing.remove(item.getId());
            if (old == null) {
                permissionRepository.save(item);
                added++;
                continue;
            }
            if (!Objects.equals(old.getCanView(), item.getCanView())
                    || !Objects.equals(old.getCanEdit(), item.getCanEdit())
                    || !Objects.equals(old.getPlanName(), item.getPlanName())
                    || !Objects.equals(old.getRoleName(), item.getRoleName())
                    || !Objects.equals(old.getForbidStatus(), item.getForbidStatus())) {
                old.setPlanName(item.getPlanName());
                old.setRoleName(item.getRoleName());
                old.setCanView(item.getCanView());
                old.setCanEdit(item.getCanEdit());
                old.setForbidStatus(item.getForbidStatus());
                old.setSyncedAt(now);
                permissionRepository.save(old);
                updated++;
            }
        }
        // 源端已删除的规则，镜像同步清理
        existing.values().forEach(permissionRepository::delete);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("database", database);
        result.put("connectionName", conn.getName());
        result.put("total", incoming.size());
        result.put("added", added);
        result.put("updated", updated);
        result.put("removed", existing.size());
        result.put("syncedAt", now);
        return result;
    }

    private String hashId(String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(String.join("|", parts).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder("ep");
            for (byte b : bytes) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception e) {
            return "ep" + Math.abs(String.join("|", parts).hashCode());
        }
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }
}
