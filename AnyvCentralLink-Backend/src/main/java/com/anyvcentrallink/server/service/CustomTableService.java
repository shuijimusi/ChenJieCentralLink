package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.SyncMode;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.CustomFolderEntity;
import com.anyvcentrallink.server.entity.CustomTableEntity;
import com.anyvcentrallink.server.entity.CustomTableFieldEntity;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.CustomFolderRepository;
import com.anyvcentrallink.server.repository.CustomTableFieldRepository;
import com.anyvcentrallink.server.repository.CustomTableRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.web.dto.CustomTableRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.sql.ResultSetMetaData;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 自建数据：表与字段为真实 SQL Server 表（custom 架构，与平台元数据同库），
 * 页面只维护表结构/字段别名，数据行由数据库连接写入；
 * 建表与加字段后自动注册到数据源同步链路，走「订阅发布（触发器）」增量并落盘 pkl。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CustomTableService {

    /** 自建表统一放在独立架构，避免与平台元数据表冲突。 */
    public static final String SCHEMA = "custom";
    /** 平台自身数据库连接 id（数据源同步链路复用）。 */
    public static final String SELF_CONNECTION_ID = "conn-platform-self";
    public static final String SELF_CONNECTION_NAME = "平台自建数据库";
    /** 系统主键列，订阅触发器需要主键。 */
    private static final String SYSTEM_PK = "id";
    private static final Pattern IDENT = Pattern.compile("^[\\p{IsHan}A-Za-z_][\\p{IsHan}A-Za-z0-9_]{0,60}$");
    private static final DateTimeFormatter DATETIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final JdbcTemplate jdbc;
    private final CustomTableRepository tableRepo;
    private final CustomTableFieldRepository fieldRepo;
    private final CustomFolderRepository folderRepo;
    private final DataConnectionRepository connectionRepo;
    private final DataSourceTableRepository sourceTableRepo;
    private final LightMqService lightMq;
    private final PklService pklService;
    private final SubscriptionSyncService subscriptionSyncService;

    @Value("${spring.datasource.url:}")
    private String datasourceUrl;

    @Value("${spring.datasource.username:}")
    private String datasourceUsername;

    @Value("${spring.datasource.password:}")
    private String datasourcePassword;

    /* ------------------------------ 查询 ------------------------------ */

    public PageResult<CustomTableEntity> list(int page, int pageSize, String keyword, String folder) {
        Specification<CustomTableEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "name", "description", "folder"));
        }
        if (Filters.present(folder)) {
            String value = folder.trim();
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.equal(root.get("folder"), value),
                    cb.like(root.get("folder"), value + "/%")));
        }
        Page<CustomTableEntity> result = tableRepo.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "updatedAt")));
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    public CustomTableEntity find(String id) {
        return tableRepo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "自建表不存在: " + id));
    }

    public List<CustomTableFieldEntity> fields(String tableId) {
        return fieldRepo.findByTableIdOrderByFieldOrderAsc(tableId);
    }

    public List<CustomFolderEntity> folders() {
        return folderRepo.findAllByOrderByPathAsc();
    }

    /* ------------------------------ 建表 ------------------------------ */

    public CustomTableEntity create(CustomTableRequest req) {
        String name = requireIdent(req.getName(), "表名");
        if (tableRepo.existsByNameIgnoreCase(name)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "表名已存在：" + name);
        }
        List<CustomTableRequest.FieldItem> fields = normalizeFields(req.getFields());
        ensureSchema();
        List<String> columns = new ArrayList<>();
        columns.add(quote(SYSTEM_PK) + " INT IDENTITY(1,1) NOT NULL");
        for (CustomTableRequest.FieldItem field : fields) {
            columns.add(quote(field.getName()) + " " + sqlType(field.getType()) + " NULL");
        }
        String pkName = "PK_custom_" + name;
        String ddl = "CREATE TABLE " + qualified(name) + " (" + String.join(", ", columns)
                + ", CONSTRAINT " + quote(pkName) + " PRIMARY KEY (" + quote(SYSTEM_PK) + "))";
        try {
            jdbc.execute(ddl);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "建表失败：" + e.getMessage());
        }

        CustomTableEntity table = new CustomTableEntity();
        table.setId("ct" + System.currentTimeMillis() + (int) (Math.random() * 1000));
        table.setName(name);
        table.setFolder(blankTo(req.getFolder(), ""));
        table.setDescription(req.getDescription() == null ? "" : req.getDescription().trim());
        table.setFieldCount(fields.size());
        table.setRowCount(0);
        table.setSyncStatus("pending");
        table.setOwner(blankTo(req.getOwner(), "开发人员"));
        table.setCreatedAt(TimeUtil.now());
        table.setUpdatedAt(TimeUtil.now());
        tableRepo.save(table);

        int order = 0;
        for (CustomTableRequest.FieldItem item : fields) {
            order += 1;
            CustomTableFieldEntity field = new CustomTableFieldEntity();
            field.setId("cf" + System.currentTimeMillis() + order + (int) (Math.random() * 1000));
            field.setTableId(table.getId());
            field.setFieldName(item.getName());
            field.setFieldAlias(blankTo(item.getAlias(), item.getName()));
            field.setDataType(normalizeType(item.getType()));
            field.setFieldOrder(order);
            field.setCreatedAt(TimeUtil.now());
            fieldRepo.save(field);
        }
        registerPipeline(table, true);
        return find(table.getId());
    }

    /* ------------------------------ 改表 ------------------------------ */

    public CustomTableEntity update(String id, CustomTableRequest req) {
        CustomTableEntity table = find(id);
        String newName = req.getName() == null || req.getName().isBlank() ? table.getName() : requireIdent(req.getName(), "表名");
        String oldName = table.getName();
        String oldFolder = table.getFolder();
        boolean folderChanged = false;
        if (!oldName.equalsIgnoreCase(newName)) {
            if (tableRepo.existsByNameIgnoreCase(newName)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "表名已存在：" + newName);
            }
            try {
                jdbc.execute("EXEC sp_rename N'" + SCHEMA + "." + oldName + "', N'" + newName + "'");
            } catch (Exception e) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "表重命名失败：" + e.getMessage());
            }
            table.setName(newName);
        }
        if (req.getFolder() != null) {
            folderChanged = !req.getFolder().trim().equals(oldFolder);
            table.setFolder(req.getFolder().trim());
        }
        if (req.getDescription() != null) {
            table.setDescription(req.getDescription().trim());
        }

        List<CustomTableRequest.FieldItem> fields = normalizeFields(req.getFields());
        applyFieldChanges(table, fields);

        table.setFieldCount(fields.size());
        table.setUpdatedAt(TimeUtil.now());
        table.setSyncStatus("pending");
        tableRepo.save(table);
        if (!oldName.equalsIgnoreCase(table.getName())) {
            deletePkl(oldName);
        } else if (folderChanged) {
            deletePkl(table.getName());
        }
        registerPipeline(table, true);
        return find(id);
    }

    /** 字段增量变更：新增列、重命名列、改类型、删除列，全部落到真实数据库。 */
    private void applyFieldChanges(CustomTableEntity table, List<CustomTableRequest.FieldItem> incoming) {
        List<CustomTableFieldEntity> existing = fieldRepo.findByTableIdOrderByFieldOrderAsc(table.getId());
        Map<String, CustomTableFieldEntity> byId = new LinkedHashMap<>();
        existing.forEach(item -> byId.put(item.getId(), item));
        Set<String> kept = new HashSet<>();
        int order = 0;
        for (CustomTableRequest.FieldItem item : incoming) {
            order += 1;
            String column = requireIdent(item.getName(), "字段名");
            CustomTableFieldEntity field = item.getId() == null || item.getId().isBlank() ? null : byId.get(item.getId());
            if (field == null) {
                jdbc.execute("ALTER TABLE " + qualified(table.getName()) + " ADD " + quote(column)
                        + " " + sqlType(item.getType()) + " NULL");
                field = new CustomTableFieldEntity();
                field.setId("cf" + System.currentTimeMillis() + order + (int) (Math.random() * 1000));
                field.setTableId(table.getId());
                field.setCreatedAt(TimeUtil.now());
            } else {
                if (!field.getFieldName().equalsIgnoreCase(column)) {
                    jdbc.execute("EXEC sp_rename N'" + SCHEMA + "." + table.getName() + "."
                            + field.getFieldName() + "', N'" + column + "', N'COLUMN'");
                }
                if (!sqlType(normalizeType(field.getDataType())).equals(sqlType(item.getType()))) {
                    jdbc.execute("ALTER TABLE " + qualified(table.getName()) + " ALTER COLUMN " + quote(column)
                            + " " + sqlType(item.getType()) + " NULL");
                }
            }
            field.setFieldName(column);
            field.setFieldAlias(blankTo(item.getAlias(), column));
            field.setDataType(normalizeType(item.getType()));
            field.setFieldOrder(order);
            fieldRepo.save(field);
            kept.add(field.getId());
        }
        for (CustomTableFieldEntity old : existing) {
            if (kept.contains(old.getId())) {
                continue;
            }
            jdbc.execute("ALTER TABLE " + qualified(table.getName()) + " DROP COLUMN " + quote(old.getFieldName()));
            fieldRepo.delete(old);
        }
    }

    /* ------------------------------ 删表 ------------------------------ */

    @Transactional
    public void delete(String id) {
        CustomTableEntity table = find(id);
        String name = table.getName();
        DataSourceTableEntity source = findSource(name);
        if (source != null) {
            try {
                subscriptionSyncService.disable(source);
            } catch (Exception e) {
                log.warn("关闭自建表订阅失败 {}: {}", name, e.getMessage());
            }
        }
        try {
            jdbc.execute("DROP TABLE IF EXISTS " + qualified(name));
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "删除表失败：" + e.getMessage());
        }
        fieldRepo.deleteByTableId(id);
        if (source != null) {
            sourceTableRepo.deleteById(source.getId());
        }
        deletePkl(name);
        tableRepo.deleteById(id);
    }

    /* ------------------------------ 预览 / 同步 ------------------------------ */

    public Map<String, Object> preview(String id, int limit) {
        CustomTableEntity table = find(id);
        List<CustomTableFieldEntity> fields = fields(id);
        Map<String, String> aliasOf = new LinkedHashMap<>();
        fields.forEach(field -> aliasOf.put(field.getFieldName(), blankTo(field.getFieldAlias(), field.getFieldName())));
        List<Map<String, Object>> columns = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        long total = 0;
        try {
            total = jdbc.queryForObject("SELECT COUNT(*) FROM " + qualified(table.getName()), Long.class);
            rows = jdbc.query("SELECT TOP (" + Math.max(limit, 1) + ") * FROM " + qualified(table.getName()),
                    (org.springframework.jdbc.core.ResultSetExtractor<List<Map<String, Object>>>) rs -> {
                ResultSetMetaData md = rs.getMetaData();
                int count = md.getColumnCount();
                for (int i = 1; i <= count; i++) {
                    String name = md.getColumnLabel(i);
                    Map<String, Object> column = new LinkedHashMap<>();
                    column.put("name", name);
                    column.put("alias", aliasOf.getOrDefault(name, name));
                    column.put("type", md.getColumnTypeName(i));
                    columns.add(column);
                }
                List<Map<String, Object>> data = new ArrayList<>();
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= count; i++) {
                        row.put(md.getColumnLabel(i), convert(rs.getObject(i)));
                    }
                    data.add(row);
                }
                return data;
            });
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取出错：" + e.getMessage());
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("columns", columns);
        result.put("rows", rows);
        result.put("total", total);
        result.put("fields", fields);
        return result;
    }

    /** 手动触发一次全量同步并落盘 pkl。 */
    public CustomTableEntity sync(String id) {
        CustomTableEntity table = find(id);
        registerPipeline(table, true);
        return find(id);
    }

    /* ------------------------------ 同步链路对接 ------------------------------ */

    /**
     * 把自建表注册进数据源同步链路：平台自身连接 + data_source_tables 行 + 订阅发布（触发器）增量。
     * 首次/缺 pkl 时投递全量，其余情况确保增量订阅已开启。
     */
    public void registerPipeline(CustomTableEntity table, boolean fullSync) {
        try {
            DataConnectionEntity self = ensureSelfConnection();
            String database = platformDatabase();
            DataSourceTableEntity source = findSource(table.getName());
            if (source == null) {
                source = new DataSourceTableEntity();
                source.setId("ds_" + table.getId());
                source.setConnectionId(self.getId());
                source.setConnectionName(self.getName());
                source.setDatabaseName(database);
                source.setSchemaName(SCHEMA);
                source.setTableName(table.getName());
                source.setDisplayName(table.getName());
                source.setPklPath(pklService.relative(
                        pklService.resolveForFolder(database, table.getName(), table.getFolder())));
                source.setSyncMode(SyncMode.SUB_TRIGGER);
                source.setCdcEnabled(false);
                source.setOwner(table.getOwner());
                source.setCreatedAt(TimeUtil.now());
                source.setRowCount(0);
                fullSync = true;
            }
            source.setFolder(table.getFolder());
            source.setFieldCount(table.getFieldCount());
            source.setSyncStatus("pending");
            source.setUpdatedAt(TimeUtil.now());
            sourceTableRepo.save(source);

            table.setDatabaseName(database);
            table.setPklPath(source.getPklPath());
            tableRepo.save(table);

            if (fullSync || !Files.exists(pklService.resolve(database, table.getName()))) {
                lightMq.publish(source.getId(), "FULL");
            }
            // 订阅发布（触发器）：自建表有系统主键，触发器变更写入订阅表，SyncWorker 定时消费落 pkl
            if (!subscriptionSyncService.isEnabled(source)) {
                subscriptionSyncService.enable(source);
            }
            source.setSyncStatus("success");
            sourceTableRepo.save(source);
            table.setSyncStatus(subscriptionSyncService.isEnabled(source) ? "success" : "pending");
            table.setLastSyncAt(TimeUtil.now());
            table.setLastError(null);
            table.setUpdatedAt(TimeUtil.now());
            tableRepo.save(table);
        } catch (Exception e) {
            log.warn("自建表同步注册失败 {}: {}", table.getName(), e.getMessage());
            table.setSyncStatus("failed");
            table.setLastError(truncate(e.getMessage(), 500));
            table.setUpdatedAt(TimeUtil.now());
            tableRepo.save(table);
        }
    }

    /** 应用启动：确保平台自建连接存在，并把所有自建表重新纳入订阅发布同步。 */
    public void bootstrap() {
        try {
            ensureSelfConnection();
        } catch (Exception e) {
            log.warn("平台自建数据库连接初始化失败: {}", e.getMessage());
            return;
        }
        for (CustomTableEntity table : tableRepo.findAll()) {
            registerPipeline(table, false);
        }
    }

    private DataSourceTableEntity findSource(String tableName) {
        return sourceTableRepo.findByConnectionId(SELF_CONNECTION_ID).stream()
                .filter(item -> item.getTableName() != null && item.getTableName().equalsIgnoreCase(tableName))
                .findFirst()
                .orElse(null);
    }

    /** 平台自身数据库连接（内部使用，不在数据源页面展示）。 */
    private DataConnectionEntity ensureSelfConnection() {
        DataConnectionEntity conn = connectionRepo.findById(SELF_CONNECTION_ID).orElseGet(() -> {
            DataConnectionEntity created = new DataConnectionEntity();
            created.setId(SELF_CONNECTION_ID);
            created.setName(SELF_CONNECTION_NAME);
            created.setType("SQL Server");
            created.setCategory("internal");
            created.setCreator("system");
            created.setStatus("connected");
            return created;
        });
        String host = "localhost";
        String port = "1433";
        if (datasourceUrl != null) {
            java.util.regex.Matcher matcher = Pattern
                    .compile("jdbc:sqlserver://([^:;]+)(?::(\\d+))?;.*?(?:databaseName|database)=([^;]+)", Pattern.CASE_INSENSITIVE)
                    .matcher(datasourceUrl);
            if (matcher.find()) {
                host = matcher.group(1);
                port = matcher.group(2) == null ? "1433" : matcher.group(2);
            }
        }
        conn.setHost(host);
        conn.setPort(port);
        conn.setDatabase(platformDatabase());
        conn.setUsername(datasourceUsername);
        conn.setPassword(datasourcePassword);
        conn.setSyncMode(SyncMode.PUBSUB);
        conn.setPubsubType(SyncMode.SUB_TRIGGER);
        conn.setSyncOptions("{\"intervalSeconds\":15,\"retentionDays\":7}");
        conn.setUpdatedAt(TimeUtil.now());
        return connectionRepo.save(conn);
    }

    private String platformDatabase() {
        try {
            String database = jdbc.queryForObject("SELECT DB_NAME()", String.class);
            return database == null || database.isBlank() ? "anyvcentrallink" : database;
        } catch (Exception e) {
            return "anyvcentrallink";
        }
    }

    private void ensureSchema() {
        Integer exists = jdbc.queryForObject("SELECT COUNT(*) FROM sys.schemas WHERE name = ?", Integer.class, SCHEMA);
        if (exists == null || exists == 0) {
            jdbc.execute("EXEC('CREATE SCHEMA " + SCHEMA + "')");
        }
    }

    private void deletePkl(String tableName) {
        try {
            Files.deleteIfExists(pklService.resolve(platformDatabase(), tableName));
        } catch (Exception ignored) {
            // pkl 已被移动或删除时忽略
        }
    }

    /* ------------------------------ 目录 ------------------------------ */

    public List<CustomFolderEntity> addFolder(String path) {
        String value = path == null ? "" : path.trim().replaceAll("/+", "/").replaceAll("^/|/$", "");
        if (value.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "文件夹名称不能为空");
        }
        if (folderRepo.existsByPath(value)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "文件夹已存在");
        }
        CustomFolderEntity folder = new CustomFolderEntity();
        folder.setId("cfd" + System.currentTimeMillis());
        folder.setPath(value);
        folder.setCreatedAt(TimeUtil.now());
        folderRepo.save(folder);
        return folders();
    }

    public List<CustomFolderEntity> renameFolder(String oldPath, String newName) {
        if (oldPath == null || newName == null || newName.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "参数不完整");
        }
        String parent = oldPath.contains("/") ? oldPath.substring(0, oldPath.lastIndexOf('/')) : "";
        String newPath = parent.isBlank() ? newName.trim() : parent + "/" + newName.trim();
        folderRepo.findAllByOrderByPathAsc().stream()
                .filter(item -> item.getPath().equals(oldPath) || item.getPath().startsWith(oldPath + "/"))
                .forEach(item -> {
                    item.setPath(newPath + item.getPath().substring(oldPath.length()));
                    folderRepo.save(item);
                });
        tableRepo.findByFolder(oldPath).forEach(item -> {
            item.setFolder(newPath);
            tableRepo.save(item);
        });
        return folders();
    }

    public List<CustomFolderEntity> removeFolder(String path) {
        if (path == null || path.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "文件夹不能为空");
        }
        String parent = path.contains("/") ? path.substring(0, path.lastIndexOf('/')) : "";
        folderRepo.findByPathStartingWith(path).forEach(folderRepo::delete);
        tableRepo.findByFolder(path).forEach(item -> {
            item.setFolder(parent);
            tableRepo.save(item);
        });
        return folders();
    }

    /* ------------------------------ 工具方法 ------------------------------ */

    private List<CustomTableRequest.FieldItem> normalizeFields(List<CustomTableRequest.FieldItem> fields) {
        if (fields == null || fields.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请至少定义一个字段");
        }
        Set<String> used = new LinkedHashSet<>();
        used.add(SYSTEM_PK.toLowerCase(Locale.ROOT));
        List<CustomTableRequest.FieldItem> result = new ArrayList<>();
        for (CustomTableRequest.FieldItem item : fields) {
            String name = requireIdent(item.getName(), "字段名");
            if (!used.add(name.toLowerCase(Locale.ROOT))) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "字段名重复或使用了系统保留列 id：" + name);
            }
            item.setName(name);
            item.setAlias(blankTo(item.getAlias(), name));
            item.setType(normalizeType(item.getType()));
            result.add(item);
        }
        return result;
    }

    private String requireIdent(String value, String label) {
        String text = value == null ? "" : value.trim();
        if (!IDENT.matcher(text).matches()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    label + "只能包含中文、字母、数字、下划线，且不能以数字开头");
        }
        return text;
    }

    private String normalizeType(String type) {
        String value = type == null ? "text" : type.trim().toLowerCase(Locale.ROOT);
        return switch (value) {
            case "int", "integer", "number" -> "int";
            case "decimal", "numeric", "money" -> "decimal";
            case "date" -> "date";
            case "datetime", "timestamp" -> "datetime";
            case "bool", "boolean" -> "bool";
            default -> "text";
        };
    }

    private String sqlType(String type) {
        return switch (normalizeType(type)) {
            case "int" -> "INT";
            case "decimal" -> "DECIMAL(18,4)";
            case "date" -> "DATE";
            case "datetime" -> "DATETIME2";
            case "bool" -> "BIT";
            default -> "NVARCHAR(255)";
        };
    }

    private String qualified(String table) {
        return "[" + SCHEMA + "].[" + table + "]";
    }

    private String quote(String name) {
        return "[" + name + "]";
    }

    private String blankTo(String value, String fallback) {
        return value == null || value.isBlank() ? fallback : value.trim();
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private Object convert(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof java.sql.Timestamp timestamp) {
            return timestamp.toLocalDateTime().format(DATETIME);
        }
        if (value instanceof java.sql.Date date) {
            return date.toLocalDate().toString();
        }
        if (value instanceof java.sql.Time time) {
            return time.toLocalTime().toString();
        }
        if (value instanceof byte[] bytes) {
            return Base64.getEncoder().encodeToString(bytes);
        }
        if (value instanceof BigDecimal decimal) {
            return decimal;
        }
        return value;
    }
}
