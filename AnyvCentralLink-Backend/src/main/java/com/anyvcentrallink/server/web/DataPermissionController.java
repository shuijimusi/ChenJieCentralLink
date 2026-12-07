package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataFieldPermissionEntity;
import com.anyvcentrallink.server.entity.DataPermissionSourceEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.DataTablePermissionEntity;
import com.anyvcentrallink.server.entity.PermissionProfileEntity;
import com.anyvcentrallink.server.repository.DataFieldPermissionRepository;
import com.anyvcentrallink.server.repository.DataPermissionSourceRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.DataTablePermissionRepository;
import com.anyvcentrallink.server.service.DataPermissionService;
import com.anyvcentrallink.server.service.GaogePermissionSyncService;
import com.anyvcentrallink.server.service.KingdeePermissionSyncService;
import com.anyvcentrallink.server.service.PermissionProfilerService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** 表级 / 操作级 / 字段级数据权限配置，以及各品牌权限同步。 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class DataPermissionController {

    private static final String MANUAL = "MANUAL";

    private final DataFieldPermissionRepository fieldPermissionRepository;
    private final DataTablePermissionRepository tablePermissionRepository;
    private final DataPermissionSourceRepository permissionSourceRepository;
    private final DataSourceTableRepository dataSourceTableRepository;
    private final DataPermissionService permissionService;
    private final KingdeePermissionSyncService kingdeeSyncService;
    private final GaogePermissionSyncService gaogeSyncService;
    private final PermissionProfilerService profilerService;

    /* ------------------------------ 字段权限 ------------------------------ */

    @GetMapping("/data-field-permissions")
    public List<DataFieldPermissionEntity> list(@RequestParam String database, @RequestParam String table) {
        return fieldPermissionRepository.findByDatabaseNameAndTableNameOrderByFieldNameAsc(database, table);
    }

    @PostMapping("/data-field-permissions/batch")
    public List<DataFieldPermissionEntity> save(@RequestParam String database,
                                                @RequestParam String table,
                                                @RequestBody List<DataFieldPermissionEntity> items) {
        // ERP 镜像行由同步器维护，手工保存只覆盖平台自建规则
        for (DataFieldPermissionEntity old
                : fieldPermissionRepository.findByDatabaseNameAndTableNameOrderByFieldNameAsc(database, table)) {
            if (old.getSource() == null || old.getSource().isBlank()
                    || MANUAL.equalsIgnoreCase(old.getSource())) {
                fieldPermissionRepository.delete(old);
            }
        }
        List<DataFieldPermissionEntity> saved = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (DataFieldPermissionEntity item : items) {
            if (item.getFieldName() == null || item.getFieldName().isBlank()) {
                continue;
            }
            String key = item.getFieldName().toLowerCase(Locale.ROOT);
            if (seen.contains(key)) {
                continue;
            }
            seen.add(key);
            item.setId("dfp" + System.nanoTime() + "_" + saved.size());
            item.setDatabaseName(database);
            item.setTableName(table);
            item.setSource(MANUAL);
            item.setSourceRef(null);
            if (item.getCanView() == null || item.getCanView().isBlank()) {
                item.setCanView("Y");
            }
            item.setUpdatedAt(TimeUtil.now());
            saved.add(fieldPermissionRepository.save(item));
        }
        permissionService.invalidate(database, table);
        return saved;
    }

    /** 按数据源表 id 读写权限，前端页面直接使用。 */
    @GetMapping("/data-source-tables/{id}/field-permissions")
    public List<DataFieldPermissionEntity> listByTable(@PathVariable String id) {
        DataSourceTableEntity table = findTable(id);
        return fieldPermissionRepository.findByDatabaseNameAndTableNameOrderByFieldNameAsc(
                table.getDatabaseName(), table.getTableName());
    }

    @PostMapping("/data-source-tables/{id}/field-permissions")
    public List<DataFieldPermissionEntity> saveByTable(@PathVariable String id,
                                                       @RequestBody List<DataFieldPermissionEntity> items) {
        DataSourceTableEntity table = findTable(id);
        return save(table.getDatabaseName(), table.getTableName(), items);
    }

    /* ------------------------------ 表级权限 ------------------------------ */

    @GetMapping("/data-table-permissions")
    public Map<String, Object> listTables(@RequestParam(required = false) String database,
                                          @RequestParam(required = false) String table,
                                          @RequestParam(required = false) String keyword,
                                          @RequestParam(required = false) String source,
                                          @RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "20") int pageSize) {
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> rows = new ArrayList<>();
        int total = 0;
        for (DataTablePermissionEntity item : tablePermissionRepository.findAll()) {
            if (database != null && !database.isBlank()
                    && !database.equalsIgnoreCase(item.getDatabaseName())) {
                continue;
            }
            if (table != null && !table.isBlank() && !table.equalsIgnoreCase(item.getTableName())) {
                continue;
            }
            if (source != null && !source.isBlank() && !source.equalsIgnoreCase(item.getSource())) {
                continue;
            }
            if (!kw.isEmpty() && !contains(item, kw)) {
                continue;
            }
            total++;
            rows.add(view(item));
        }
        rows.sort((a, b) -> {
            int db = String.valueOf(a.get("databaseName")).compareToIgnoreCase(String.valueOf(b.get("databaseName")));
            if (db != 0) {
                return db;
            }
            return String.valueOf(a.get("tableName")).compareToIgnoreCase(String.valueOf(b.get("tableName")));
        });
        int size = Math.min(Math.max(pageSize, 1), 200);
        int from = Math.min(Math.max(page - 1, 0) * size, rows.size());
        int to = Math.min(from + size, rows.size());
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("rows", rows.subList(from, to));
        result.put("total", total);
        result.put("page", Math.max(page, 1));
        result.put("pageSize", size);
        return result;
    }

    @PostMapping("/data-table-permissions/batch")
    public List<DataTablePermissionEntity> saveTables(@RequestParam String database,
                                                      @RequestParam String table,
                                                      @RequestBody List<DataTablePermissionEntity> items) {
        for (DataTablePermissionEntity old
                : tablePermissionRepository.findByDatabaseNameAndTableName(database, table)) {
            if (old.getSource() == null || old.getSource().isBlank()
                    || MANUAL.equalsIgnoreCase(old.getSource())) {
                tablePermissionRepository.delete(old);
            }
        }
        List<DataTablePermissionEntity> saved = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (DataTablePermissionEntity item : items) {
            String roles = item.getAllowedRoles() == null ? "" : item.getAllowedRoles().trim();
            String key = roles.toLowerCase(Locale.ROOT);
            if (seen.contains(key)) {
                continue;
            }
            seen.add(key);
            item.setId("dtp" + System.nanoTime() + "_" + saved.size());
            item.setDatabaseName(database);
            item.setTableName(table);
            item.setSource(MANUAL);
            item.setSourceRef(null);
            item.setCanView(orDefault(item.getCanView(), "Y"));
            item.setCanCreate(orDefault(item.getCanCreate(), "N"));
            item.setCanUpdate(orDefault(item.getCanUpdate(), "N"));
            item.setCanDelete(orDefault(item.getCanDelete(), "N"));
            item.setUpdatedAt(TimeUtil.now());
            saved.add(tablePermissionRepository.save(item));
        }
        permissionService.invalidate(database, table);
        return saved;
    }

    @DeleteMapping("/data-table-permissions/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteTableRule(@PathVariable String id) {
        DataTablePermissionEntity item = tablePermissionRepository.findById(id).orElse(null);
        if (item == null) {
            return;
        }
        if (item.getSource() != null && !MANUAL.equalsIgnoreCase(item.getSource())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "ERP 同步的权限只读，不能手工删除");
        }
        tablePermissionRepository.delete(item);
        permissionService.invalidate(item.getDatabaseName(), item.getTableName());
    }

    /** 某张表的权限总览：模式 + 当前用户命中情况。 */
    @GetMapping("/data-permissions/check")
    public Map<String, Object> check(@RequestParam String database,
                                     @RequestParam String table,
                                     @RequestParam(required = false) String username) {
        String user = username == null ? "" : username.trim();
        Set<String> roles = permissionService.resolveRoles(user);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("database", database);
        result.put("table", table);
        result.put("username", user);
        result.put("codes", permissionService.codesOf(user));
        result.put("roles", roles);
        result.put("unrestricted", roles.isEmpty());
        result.put("mode", permissionService.modeOf(database, table));
        result.put("actions", permissionService.tableActions(roles, database, table));
        return result;
    }

    /** 用户身份归一结果（0000_2 → 0000 的角色合并）。 */
    @GetMapping("/data-permissions/identity")
    public Map<String, Object> identity(@RequestParam String username) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("username", username);
        result.put("codes", permissionService.codesOf(username));
        result.put("roles", permissionService.resolveRoles(username));
        return result;
    }

    /* ------------------------------ 同步 ------------------------------ */

    @PostMapping("/data-permissions/sync/kingdee")
    public Map<String, Object> syncKingdee(@RequestParam(required = false) String connectionId) {
        return kingdeeSyncService.sync(connectionId);
    }

    @PostMapping("/data-permissions/sync/gaoge")
    public Map<String, Object> syncGaoge(@RequestParam(required = false) String connectionId) {
        return gaogeSyncService.sync(connectionId);
    }

    /* ------------------------------ 来源模板 ------------------------------ */

    @GetMapping("/permission-profiles")
    public List<PermissionProfileEntity> profiles() {
        return profilerService.list();
    }

    @PostMapping("/permission-profiles/detect")
    public Map<String, Object> detect(@RequestParam String connectionId) {
        return profilerService.detect(connectionId);
    }

    @PostMapping("/permission-profiles")
    public PermissionProfileEntity saveProfile(@RequestBody Map<String, Object> body) {
        return profilerService.save(body);
    }

    /* ------------------------------ 加工表映射 ------------------------------ */

    @GetMapping("/data-permission-sources")
    public List<DataPermissionSourceEntity> sources() {
        return permissionSourceRepository.findAll();
    }

    @PostMapping("/data-permission-sources")
    public DataPermissionSourceEntity saveSource(@RequestBody DataPermissionSourceEntity body) {
        if (body.getTargetDatabase() == null || body.getTargetTable() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "加工表信息不能为空");
        }
        DataPermissionSourceEntity entity = permissionSourceRepository
                .findFirstByTargetDatabaseAndTargetTable(body.getTargetDatabase(), body.getTargetTable())
                .orElseGet(DataPermissionSourceEntity::new);
        if (entity.getId() == null) {
            entity.setId("dps" + System.nanoTime());
        }
        entity.setTargetDatabase(body.getTargetDatabase());
        entity.setTargetTable(body.getTargetTable());
        entity.setSourceDatabase(body.getSourceDatabase());
        entity.setSourceTable(body.getSourceTable());
        entity.setUpdatedAt(TimeUtil.now());
        return permissionSourceRepository.save(entity);
    }

    @DeleteMapping("/data-permission-sources/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSource(@PathVariable String id) {
        permissionSourceRepository.deleteById(id);
    }

    /* ------------------------------ 辅助 ------------------------------ */

    private Map<String, Object> view(DataTablePermissionEntity item) {
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("id", item.getId());
        map.put("databaseName", item.getDatabaseName());
        map.put("tableName", item.getTableName());
        map.put("allowedRoles", item.getAllowedRoles() == null ? "" : item.getAllowedRoles());
        map.put("canView", item.getCanView());
        map.put("canCreate", item.getCanCreate());
        map.put("canUpdate", item.getCanUpdate());
        map.put("canDelete", item.getCanDelete());
        map.put("source", item.getSource());
        map.put("sourceRef", item.getSourceRef());
        map.put("note", item.getNote());
        map.put("updatedAt", item.getUpdatedAt());
        map.put("mode", MANUAL.equalsIgnoreCase(item.getSource()) ? "LOCAL" : "MIRRORED");
        map.put("editable", item.getSource() == null || MANUAL.equalsIgnoreCase(item.getSource()));
        return map;
    }

    private boolean contains(DataTablePermissionEntity item, String keyword) {
        return (item.getTableName() != null && item.getTableName().toLowerCase(Locale.ROOT).contains(keyword))
                || (item.getAllowedRoles() != null && item.getAllowedRoles().toLowerCase(Locale.ROOT).contains(keyword))
                || (item.getDatabaseName() != null && item.getDatabaseName().toLowerCase(Locale.ROOT).contains(keyword));
    }

    private String orDefault(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim().toUpperCase(Locale.ROOT);
    }

    private DataSourceTableEntity findTable(String id) {
        return dataSourceTableRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据源表不存在: " + id));
    }
}
