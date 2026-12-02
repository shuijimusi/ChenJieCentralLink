package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.ErpFieldPermissionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.ErpFieldPermissionRepository;
import com.anyvcentrallink.server.service.ErpPermissionSyncService;
import com.anyvcentrallink.server.service.JdbcSupport;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 金蝶字段权限只读查询。
 * <p>
 * 平台自身的字段权限与这里完全隔离：本接口只读 ERP 库
 * T_SEC_FIELDPERMISSION（方案头：角色 + 业务对象）与
 * T_SEC_FIELDPERMISSIONENTRY（明细：字段、可见、可编辑），不参与平台鉴权。
 * 优先读平台库里的增量镜像 erp_field_permissions；镜像为空时回退直连 ERP 实时查询。
 */
@Slf4j
@RestController
@RequestMapping("/api/erp-permissions")
@RequiredArgsConstructor
public class ErpPermissionController {

    private static final String BASE_SQL = """
            FROM T_SEC_FIELDPERMISSION p
            LEFT JOIN T_SEC_FIELDPERMISSIONENTRY e ON e.FITEMID = p.FITEMID
            LEFT JOIN T_SEC_ROLE_L rl ON rl.FROLEID = p.FROLEID AND rl.FLOCALEID = 2052
            WHERE (? = ''
                   OR e.FFIELDKEY LIKE ?
                   OR p.FOBJECTTYPEID LIKE ?
                   OR p.FDESCRIPTION LIKE ?
                   OR rl.FNAME LIKE ?)
            """;

    private final DataConnectionRepository connectionRepository;
    private final ErpFieldPermissionRepository permissionRepository;
    private final ErpPermissionSyncService syncService;
    private final JdbcSupport jdbcSupport;

    @GetMapping
    public Map<String, Object> list(@RequestParam(name = "connectionId", required = false) String connectionId,
                                    @RequestParam(name = "keyword", defaultValue = "") String keyword,
                                    @RequestParam(name = "page", defaultValue = "1") int page,
                                    @RequestParam(name = "pageSize", defaultValue = "50") int pageSize,
                                    @RequestParam(name = "source", defaultValue = "auto") String source) {
        DataConnectionEntity connection = syncService.resolveConnection(connectionId);
        Map<String, Object> result = new LinkedHashMap<>();
        if (connection == null) {
            result.put("list", List.of());
            result.put("total", 0);
            result.put("connectionName", "");
            result.put("source", "none");
            return result;
        }
        if (!"live".equalsIgnoreCase(source) && permissionRepository.count() > 0) {
            return mirror(connection, keyword, page, pageSize);
        }
        return live(connection, keyword, page, pageSize);
    }

    /** 增量同步 ERP 字段权限到平台库镜像（只读副本，不进数据源数据）。 */
    @PostMapping("/sync")
    public Map<String, Object> sync(@RequestParam(name = "connectionId", required = false) String connectionId) {
        return syncService.sync(connectionId);
    }

    private Map<String, Object> mirror(DataConnectionEntity connection, String keyword, int page, int pageSize) {
        Specification<ErpFieldPermissionEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "planNumber", "planName", "roleName", "objectType", "fieldKey"));
        }
        int current = Math.max(1, page);
        int size = Math.min(200, Math.max(1, pageSize));
        Page<ErpFieldPermissionEntity> result = permissionRepository.findAll(spec,
                PageRequest.of(current - 1, size, Sort.by(Sort.Direction.ASC, "planNumber")));
        List<Map<String, Object>> rows = new ArrayList<>();
        String syncedAt = "";
        for (ErpFieldPermissionEntity item : result.getContent()) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("number", text(item.getPlanNumber()));
            row.put("planName", text(item.getPlanName()));
            row.put("roleName", text(item.getRoleName()));
            row.put("objectType", text(item.getObjectType()));
            row.put("fieldKey", text(item.getFieldKey()));
            row.put("view", text(item.getCanView()));
            row.put("edit", text(item.getCanEdit()));
            row.put("forbidStatus", text(item.getForbidStatus()));
            rows.add(row);
            if (syncedAt.isEmpty()) {
                syncedAt = text(item.getSyncedAt());
            }
        }
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("list", rows);
        response.put("total", result.getTotalElements());
        response.put("connectionName", connection.getName());
        response.put("source", "mirror");
        response.put("syncedAt", syncedAt);
        return response;
    }

    private Map<String, Object> live(DataConnectionEntity connection, String keyword, int page, int pageSize) {
        String like = "%" + keyword.trim() + "%";
        int current = Math.max(1, page);
        int size = Math.min(200, Math.max(1, pageSize));
        List<Map<String, Object>> rows = new ArrayList<>();
        long total = 0;
        Map<String, Object> result = new LinkedHashMap<>();
        try (Connection c = jdbcSupport.open(connection, connection.getDatabase())) {
            String countSql = "SELECT COUNT(*) " + BASE_SQL;
            try (PreparedStatement st = c.prepareStatement(countSql)) {
                bind(st, keyword, like);
                try (ResultSet rs = st.executeQuery()) {
                    if (rs.next()) {
                        total = rs.getLong(1);
                    }
                }
            }
            String listSql = "SELECT p.FNUMBER, p.FDESCRIPTION, rl.FNAME AS ROLE_NAME, p.FOBJECTTYPEID, "
                    + "e.FFIELDKEY, e.FVIEW, e.FEDIT, p.FFORBIDSTATUS " + BASE_SQL
                    + " ORDER BY p.FNUMBER, e.FFIELDKEY OFFSET ? ROWS FETCH NEXT ? ROWS ONLY";
            try (PreparedStatement st = c.prepareStatement(listSql)) {
                bind(st, keyword, like);
                st.setInt(6, (current - 1) * size);
                st.setInt(7, size);
                try (ResultSet rs = st.executeQuery()) {
                    while (rs.next()) {
                        Map<String, Object> item = new LinkedHashMap<>();
                        item.put("number", text(rs.getString("FNUMBER")));
                        item.put("planName", text(rs.getString("FDESCRIPTION")));
                        item.put("roleName", text(rs.getString("ROLE_NAME")));
                        item.put("objectType", text(rs.getString("FOBJECTTYPEID")));
                        item.put("fieldKey", text(rs.getString("FFIELDKEY")));
                        item.put("view", text(rs.getString("FVIEW")));
                        item.put("edit", text(rs.getString("FEDIT")));
                        item.put("forbidStatus", text(rs.getString("FFORBIDSTATUS")));
                        rows.add(item);
                    }
                }
            }
        } catch (Exception e) {
            log.warn("ERP 字段权限读取失败: {}", e.getMessage());
            result.put("list", List.of());
            result.put("total", 0);
            result.put("connectionName", connection.getName());
            result.put("source", "live");
            result.put("error", "读取 ERP 权限表失败：" + e.getMessage());
            return result;
        }
        result.put("list", rows);
        result.put("total", total);
        result.put("connectionName", connection.getName());
        result.put("source", "live");
        result.put("syncedAt", "");
        return result;
    }

    private void bind(PreparedStatement st, String keyword, String like) throws Exception {
        String kw = keyword == null ? "" : keyword.trim();
        st.setString(1, kw);
        st.setString(2, like);
        st.setString(3, like);
        st.setString(4, like);
        st.setString(5, like);
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }
}
