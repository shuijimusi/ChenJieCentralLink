package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.common.SyncMode;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.SyncJobEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.SyncJobRepository;
import com.anyvcentrallink.server.service.JdbcSupport;
import com.anyvcentrallink.server.service.LightMqService;
import com.anyvcentrallink.server.service.PklService;
import com.anyvcentrallink.server.service.SourceSyncService;
import com.anyvcentrallink.server.service.SubscriptionSyncService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 数据空间 - 数据源数据。 */
@RestController
@RequestMapping("/api/data-source-tables")
@RequiredArgsConstructor
public class DataSourceController {

    private final DataSourceTableRepository repo;
    private final DataConnectionRepository connectionRepository;
    private final SyncJobRepository jobRepository;
    private final SourceSyncService sourceSyncService;
    private final SubscriptionSyncService subscriptionSyncService;
    private final JdbcSupport jdbc;
    private final LightMqService lightMq;
    private final PklService pklService;
    private final com.anyvcentrallink.server.service.SchemaMetadataService schemaMetadataService;
    private final com.anyvcentrallink.server.service.KingdeeCatalogService kingdeeCatalogService;
    private final com.anyvcentrallink.server.service.KingdeeSyncService kingdeeSyncService;

    @GetMapping
    public PageResult<DataSourceTableEntity> list(@RequestParam(defaultValue = "1") int page,
                                                  @RequestParam(defaultValue = "10") int pageSize,
                                                  @RequestParam(required = false) String keyword,
                                                  @RequestParam(required = false) String database,
                                                  @RequestParam(required = false) String folder,
                                                  @RequestParam(required = false) String connectionId) {
        Specification<DataSourceTableEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "displayName", "tableName", "databaseName", "connectionName"));
        }
        if (Filters.present(database)) {
            String value = database.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("databaseName"), value));
        }
        if (Filters.present(folder)) {
            String value = folder.trim();
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.equal(root.get("folder"), value),
                    cb.like(root.get("folder"), value + "/%")));
        }
        if (Filters.present(connectionId)) {
            String value = connectionId.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("connectionId"), value));
        } else {
            // 平台自建表的同步行归属「自建数据」页面，不在数据源数据列表重复展示
            spec = spec.and((root, query, cb) -> cb.notEqual(root.get("connectionId"),
                    com.anyvcentrallink.server.service.CustomTableService.SELF_CONNECTION_ID));
        }
        Page<DataSourceTableEntity> result = repo.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "updatedAt")));
        for (DataSourceTableEntity item : result.getContent()) {
            // 页面只显示字典表别名（没有字典则显示原表名），连接名称仅在 MCP 工具返回时拼接
            String base = item.getDisplayName() == null || item.getDisplayName().isBlank()
                    ? item.getTableName() : item.getDisplayName();
            item.setAliasName(base);
        }
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    public DataSourceTableEntity get(@PathVariable String id) {
        return find(id);
    }

    /** 第一层文件夹：数据库名（来自连接 + 已落盘目录）。 */
    @GetMapping("/databases")
    public List<Map<String, Object>> databases() {
        List<Map<String, Object>> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (DataConnectionEntity connection : connectionRepository.findAll()) {
            if ("internal".equalsIgnoreCase(connection.getCategory())) {
                continue;
            }
            String database = effectiveDatabase(connection);
            if (database == null || database.isBlank()) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("database", database);
            item.put("connectionId", connection.getId());
            item.put("connectionName", connection.getName());
            item.put("type", connection.getType());
            item.put("tableCount", repo.findByConnectionId(connection.getId()).size());
            result.add(item);
            seen.add(database);
        }
        for (String database : pklService.listDatabases()) {
            if (!seen.contains(database)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("database", database);
                item.put("connectionId", "");
                item.put("connectionName", "本地 pkl");
                item.put("type", "pkl");
                item.put("tableCount", pklService.listTables(database).size());
                result.add(item);
            }
        }
        return result;
    }

    @GetMapping("/source-tables")
    public List<Map<String, String>> sourceTables(@RequestParam String connectionId) {
        DataConnectionEntity conn = jdbc.findConnection(connectionId);
        if (jdbc.isKingdee(conn)) {
            List<Map<String, Object>> forms = kingdeeCatalogService.forms(connectionId, null);
            // 首次打开还没同步过表单目录：先拉一次业务表单清单（只落元数据，不取数）
            if (forms.isEmpty()) {
                kingdeeCatalogService.syncForms(conn, 20000);
                forms = kingdeeCatalogService.forms(connectionId, null);
            }
            List<Map<String, String>> tables = new ArrayList<>();
            for (Map<String, Object> form : forms) {
                Map<String, String> item = new LinkedHashMap<>();
                item.put("schema", com.anyvcentrallink.server.service.SystemCatalogService.KINGDEE_SCHEMA);
                item.put("table", String.valueOf(form.get("formId")));
                tables.add(item);
            }
            return tables;
        }
        return jdbc.listSourceTables(connectionId);
    }

    @GetMapping("/source-columns")
    public List<Map<String, String>> sourceColumns(@RequestParam String connectionId,
                                                   @RequestParam String table,
                                                   @RequestParam(required = false) String schema) {
        DataConnectionEntity conn = jdbc.findConnection(connectionId);
        if (jdbc.isKingdee(conn)) {
            List<Map<String, String>> columns = new ArrayList<>();
            for (Map<String, Object> field : kingdeeCatalogService.ensureMeta(conn, table, false)) {
                Map<String, String> item = new LinkedHashMap<>();
                item.put("column", String.valueOf(field.get("key")));
                item.put("name", String.valueOf(field.getOrDefault("name", "")));
                item.put("type", String.valueOf(field.getOrDefault("type", "")));
                columns.add(item);
            }
            return columns;
        }
        return jdbc.describe(connectionId, conn.getDatabase(), schema, table);
    }

    /** 全库结构增量同步（表/字段/主键/外键），只写元数据，不进数据源数据列表。 */
    @PostMapping("/metadata/sync")
    public Map<String, Object> syncMetadata(@RequestParam String connectionId) {
        return schemaMetadataService.sync(connectionId);
    }

    /** ER 关系图：一个库一张图，按需实时重算（前端定时刷新）。 */
    @GetMapping("/metadata/graph")
    public Map<String, Object> metadataGraph(@RequestParam String database,
                                             @RequestParam(required = false) String keyword,
                                             @RequestParam(defaultValue = "80") int limit) {
        return schemaMetadataService.graph(database, keyword, limit);
    }

    /** 单表关系网络：该表引用了谁、谁引用了它，可按跳数展开；只读平台元数据。 */
    @GetMapping("/metadata/relations")
    public Map<String, Object> metadataRelations(@RequestParam String database,
                                                 @RequestParam String table,
                                                 @RequestParam(defaultValue = "1") int depth) {
        return schemaMetadataService.relations(database, table, depth);
    }

    @PostMapping
    public DataSourceTableEntity create(@RequestBody DataSourceTableEntity body) {
        if (body.getTableName() == null || body.getTableName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请选择数据表");
        }
        // 连接由左侧选中的数据库（库文件夹）决定，不再让用户二次选择数据库连接
        DataConnectionEntity conn;
        if (body.getConnectionId() != null && !body.getConnectionId().isBlank()) {
            conn = jdbc.findConnection(body.getConnectionId());
        } else {
            String value = body.getDatabaseName() == null ? "" : body.getDatabaseName().trim();
            if (value.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请先在左侧选中数据库");
            }
            conn = connectionRepository.findAll().stream()
                    .filter(item -> !"internal".equalsIgnoreCase(item.getCategory()))
                    .filter(item -> value.equalsIgnoreCase(effectiveDatabase(item)))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
                            "数据库「" + value + "」没有对应的数据库连接，请先在「数据库连接」中配置"));
        }
        boolean kingdee = jdbc.isKingdee(conn);
        String database = effectiveDatabase(conn);
        if (database == null || database.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "数据库连接未配置数据库名");
        }
        String schema = kingdee
                ? com.anyvcentrallink.server.service.SystemCatalogService.KINGDEE_SCHEMA
                : (body.getSchemaName() == null || body.getSchemaName().isBlank() ? "dbo" : body.getSchemaName().trim());
        String table = body.getTableName().trim();
        if (!kingdee && !jdbc.isBusinessTable(conn, schema, table)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "只允许接入业务表（系统/安全/平台元数据表不参与同步）: " + table);
        }
        // 同一连接下同一张表只能接入一次；不同连接即使库名相同也可各自接入
        if (repo.existsByConnectionIdAndDatabaseNameAndTableName(conn.getId(), database, table)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "该数据表已加入数据源数据");
        }
        body.setId("ds" + System.currentTimeMillis());
        body.setConnectionName(conn.getName());
        body.setDatabaseName(database);
        body.setSchemaName(schema);
        body.setTableName(table);
        // 表名/字段名保留源库原名：显示名默认就是表名，字段在预览里直接展示源列名 + 字典别名
        if (body.getDisplayName() == null || body.getDisplayName().isBlank()) {
            body.setDisplayName(table);
        }
        // 默认放在数据库根目录，不再自动生成与库同名的文件夹
        body.setFolder(body.getFolder() == null ? "" : body.getFolder().trim());
        body.setPklPath(pklService.relative(
                pklService.resolveForFolder(database, table, body.getFolder())));
        try {
            body.setFieldCount(kingdee
                    ? kingdeeCatalogService.ensureMeta(conn, table, false).size()
                    : jdbc.describe(conn.getId(), database, schema, table).size());
        } catch (Exception e) {
            body.setFieldCount(0);
        }
        body.setRowCount(0);
        body.setSyncMode(kingdee ? SyncMode.WATERMARK : SyncMode.resolve(conn));
        body.setSyncStatus("pending");
        body.setCdcEnabled(false);
        body.setSyncState(null);
        body.setOwner(body.getOwner() == null || body.getOwner().isBlank() ? "开发人员" : body.getOwner());
        body.setCreatedAt(TimeUtil.now());
        body.setUpdatedAt(TimeUtil.now());
        DataSourceTableEntity saved = repo.save(body);
        if (kingdee) {
            kingdeeSyncService.trigger(saved.getId(), true);
        } else {
            lightMq.publish(saved.getId(), "FULL");
        }
        return saved;
    }

    @PutMapping("/{id}")
    public DataSourceTableEntity update(@PathVariable String id, @RequestBody DataSourceTableEntity body) {
        DataSourceTableEntity existing = find(id);
        String oldFolder = existing.getFolder();
        body.setId(null);
        body.setConnectionId(null);
        body.setConnectionName(null);
        body.setDatabaseName(null);
        body.setTableName(null);
        body.setPklPath(null);
        body.setCreatedAt(null);
        MergeUtil.copyNonNull(body, existing);
        existing.setUpdatedAt(TimeUtil.now());
        if (existing.getFolder() != null && !existing.getFolder().equals(oldFolder)) {
            movePkl(existing, existing.getFolder());
        }
        return repo.save(existing);
    }

    /** 表被移动到其它目录时，pkl 文件跟随移动。 */
    private void movePkl(DataSourceTableEntity table, String newFolder) {
        try {
            java.nio.file.Path from = pklService.resolve(table.getDatabaseName(), table.getTableName());
            java.nio.file.Path to = pklService.resolveForFolder(
                    table.getDatabaseName(), table.getTableName(), newFolder);
            if (!from.equals(to) && Files.exists(from)) {
                Files.createDirectories(to.getParent());
                Files.move(from, to, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
            if (Files.exists(to)) {
                table.setPklPath(pklService.relative(to));
            }
        } catch (Exception ignored) {
            // 文件移动失败不影响元数据保存，下次同步会重新落盘
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        DataSourceTableEntity existing = find(id);
        try {
            Files.deleteIfExists(pklService.resolve(existing.getDatabaseName(), existing.getTableName()));
        } catch (Exception ignored) {
            // pkl 已被移动或删除时忽略
        }
        repo.deleteById(id);
    }

    @PostMapping("/{id}/sync")
    public DataSourceTableEntity sync(@PathVariable String id) {
        DataSourceTableEntity existing = find(id);
        existing.setSyncStatus("pending");
        existing.setLastError(null);
        existing.setUpdatedAt(TimeUtil.now());
        repo.save(existing);
        if (kingdeeTable(existing)) {
            kingdeeSyncService.trigger(id, true);
        } else {
            lightMq.publish(id, "FULL");
        }
        return existing;
    }

    @PostMapping("/{id}/incremental")
    public DataSourceTableEntity incremental(@PathVariable String id) {
        DataSourceTableEntity existing = find(id);
        if (kingdeeTable(existing)) {
            kingdeeSyncService.trigger(id, false);
        } else {
            lightMq.publish(id, "SUB");
        }
        return existing;
    }

    /** 连接对应的库名：金蝶用「账套库名」，其余用连接配置的 database。 */
    private String effectiveDatabase(DataConnectionEntity conn) {
        if (jdbc.isKingdee(conn)) {
            return kingdeeCatalogService.database(conn);
        }
        return conn.getDatabase();
    }

    private boolean kingdeeTable(DataSourceTableEntity table) {
        if (com.anyvcentrallink.server.service.SystemCatalogService.KINGDEE_SCHEMA
                .equalsIgnoreCase(table.getSchemaName())) {
            return true;
        }
        DataConnectionEntity conn = table.getConnectionId() == null ? null
                : connectionRepository.findById(table.getConnectionId()).orElse(null);
        return jdbc.isKingdee(conn);
    }

    /** 按 CDC 启用增量订阅。 */
    @PostMapping("/{id}/subscription/enable")
    public DataSourceTableEntity enableSubscription(@PathVariable String id) {
        return subscriptionSyncService.enable(find(id));
    }

    @PostMapping("/{id}/subscription/disable")
    public DataSourceTableEntity disableSubscription(@PathVariable String id) {
        return subscriptionSyncService.disable(find(id));
    }

    @GetMapping("/{id}/preview")
    public Map<String, Object> preview(@PathVariable String id,
                                       @RequestParam(defaultValue = "50") int limit) {
        return sourceSyncService.preview(id, limit);
    }

    @GetMapping("/{id}/jobs")
    public List<SyncJobEntity> jobs(@PathVariable String id) {
        return jobRepository.findTop50ByTableIdOrderByStartAtDesc(id);
    }

    @GetMapping("/queue")
    public Map<String, Object> queue() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("size", lightMq.size());
        return result;
    }

    /** 全量同步总开关：暂停后当前批次跑完即停，恢复后从断点游标继续。 */
    @PostMapping("/sync/pause")
    public Map<String, Object> pauseSync() {
        sourceSyncService.pause();
        return syncStatus();
    }

    @PostMapping("/sync/resume")
    public Map<String, Object> resumeSync() {
        sourceSyncService.resume();
        return syncStatus();
    }

    @GetMapping("/sync/status")
    public Map<String, Object> syncStatus() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("paused", sourceSyncService.isPaused());
        result.put("queue", lightMq.size());
        return result;
    }

    private DataSourceTableEntity find(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据源表不存在: " + id));
    }
}
