package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataDictionaryEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.DataTableEntity;
import com.anyvcentrallink.server.entity.SourceSchemaColumnEntity;
import com.anyvcentrallink.server.entity.SourceSchemaRelationEntity;
import com.anyvcentrallink.server.entity.SourceSchemaTableEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataDictionaryRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.DataTableRepository;
import com.anyvcentrallink.server.repository.SourceSchemaColumnRepository;
import com.anyvcentrallink.server.repository.SourceSchemaRelationRepository;
import com.anyvcentrallink.server.repository.SourceSchemaTableRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 统一数据源目录：数据库表 / 平台自建表 / 企业数据 SQL 表 / Excel 表 / 金蝶 SDK 业务表，
 * 对外统一成「连接名 + 别名」的展示名，供 search_datasheets / fetch_table_data 使用。
 * <p>
 * 名称规则沿用 TableAliasService：display = 连接名 + 别名（无别名用原名），
 * 匹配时连接名必须参与，避免多账套下选中同名表。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SystemCatalogService {

    /** 金蝶表单在元数据里的 schema 标记。 */
    public static final String KINGDEE_SCHEMA = "kingdee";

    private final DataSourceTableRepository sourceTableRepository;
    private final DataTableRepository dataTableRepository;
    private final DataConnectionRepository connectionRepository;
    private final SourceSchemaTableRepository schemaTableRepository;
    private final SourceSchemaColumnRepository schemaColumnRepository;
    private final SourceSchemaRelationRepository schemaRelationRepository;
    private final DataDictionaryRepository dictionaryRepository;
    private final TableDataService tableDataService;
    private final KingdeeCatalogService kingdeeCatalogService;
    private final ObjectMapper objectMapper;

    @Value("${anyvcentrallink.excel.dir:${user.dir}/data/excel}")
    private String excelDir;

    private volatile Index cache;
    private final Object cacheLock = new Object();

    public record ColumnInfo(String name, String label, String type, boolean pk,
                             String lookupTable, String lookupColumn) {

        /** 「字段标识（中文名）」；别名与标识相同则只给标识。 */
        public String labelled() {
            return label == null || label.isBlank() || label.equalsIgnoreCase(name)
                    ? name : name + "（" + label + "）";
        }
    }

    public record TableHit(String id, String sourceType, String connection, String database,
                           String table, String display, String tableType, String pklPath,
                           String note) {
    }

    private record Index(List<DataSourceTableEntity> sources,
                         List<DataTableEntity> tables,
                         List<SourceSchemaTableEntity> schemaTables,
                         Map<String, DataConnectionEntity> connectionsById,
                         Map<String, String> connectionByDatabase,
                         long builtAt) {
    }

    /* ------------------------------ 目录索引 ------------------------------ */

    private Index index() {
        Index current = cache;
        if (current != null && System.currentTimeMillis() - current.builtAt() < 30_000L) {
            return current;
        }
        synchronized (cacheLock) {
            current = cache;
            if (current != null && System.currentTimeMillis() - current.builtAt() < 30_000L) {
                return current;
            }
            List<DataConnectionEntity> connections = connectionRepository.findAll();
            Map<String, DataConnectionEntity> byId = new LinkedHashMap<>();
            Map<String, String> byDatabase = new LinkedHashMap<>();
            for (DataConnectionEntity item : connections) {
                byId.put(item.getId(), item);
                if (item.getDatabase() != null && !item.getDatabase().isBlank()) {
                    byDatabase.put(item.getDatabase().toLowerCase(Locale.ROOT), item.getId());
                }
            }
            Index built = new Index(sourceTableRepository.findAll(), dataTableRepository.findAll(),
                    schemaTableRepository.findAll(), byId, byDatabase, System.currentTimeMillis());
            cache = built;
            return built;
        }
    }

    public void invalidate() {
        cache = null;
    }

    /* ------------------------------ 表的统一视图 ------------------------------ */

    public List<TableHit> all() {
        List<TableHit> result = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (DataSourceTableEntity item : index().sources()) {
            TableHit hit = fromSource(item);
            result.add(hit);
            seen.add(norm(hit.database()) + "." + norm(hit.table()));
        }
        // 元数据里已有、但还没接入数据源数据的表也要能被关键词搜到，取数时自动接入（首次全量）
        for (SourceSchemaTableEntity item : index().schemaTables()) {
            TableHit hit = fromSchema(item, seen);
            if (hit != null) {
                result.add(hit);
            }
        }
        for (DataTableEntity item : index().tables()) {
            result.add(fromDataTable(item));
        }
        return result;
    }

    /** 仅元数据可见的表：连接名 + 原名做展示名，取数时由 SourceTableEnsureService 自动接入。 */
    private TableHit fromSchema(SourceSchemaTableEntity item, Set<String> seen) {
        String database = trim(item.getDatabaseName());
        String table = trim(item.getTableName());
        String schema = trim(item.getSchemaName());
        if (table.isEmpty()) {
            return null;
        }
        if (!seen.add(norm(database) + "." + norm(table))) {
            return null;
        }
        String connectionId = index().connectionByDatabase().get(database.toLowerCase(Locale.ROOT));
        DataConnectionEntity conn = connectionId == null ? null : index().connectionsById().get(connectionId);
        String connection = conn == null ? "" : trim(conn.getName());
        String note = KINGDEE_SCHEMA.equalsIgnoreCase(schema) ? "kingdee" : "";
        String alias = "kingdee".equals(note) ? kingdeeCatalogService.formName(database, table) : "";
        String label = alias.isBlank() || alias.equalsIgnoreCase(table) ? table : alias;
        return new TableHit("sch:" + item.getId(), "database", connection, database, table,
                connection + label, schema.isEmpty() ? "table" : schema, "", note);
    }

    private TableHit fromSource(DataSourceTableEntity item) {
        String database = trim(item.getDatabaseName());
        String table = trim(item.getTableName());
        String connection = trim(item.getConnectionName());
        String alias = trim(item.getDisplayName());
        String display = connection + (alias.isEmpty() ? table : alias);
        String note = "";
        DataConnectionEntity conn = index().connectionsById().get(item.getConnectionId());
        String category = conn == null || conn.getCategory() == null ? "" : conn.getCategory().toLowerCase(Locale.ROOT);
        if (KINGDEE_SCHEMA.equalsIgnoreCase(trim(item.getSchemaName()))
                || category.contains("kingdee") || category.contains("thirdparty")) {
            note = "kingdee";
        }
        return new TableHit("src:" + item.getId(), "database", connection, database, table, display,
                trim(item.getSchemaName()).isEmpty() ? "table" : item.getSchemaName(), trim(item.getPklPath()), note);
    }

    private TableHit fromDataTable(DataTableEntity item) {
        String type = trim(item.getDataType());
        String sourceType = type.contains("EXCEL") ? "excel" : "sql";
        String name = trim(item.getName());
        String display = name;
        String connection = "";
        if (!trim(item.getConnectionId()).isEmpty()) {
            DataConnectionEntity conn = index().connectionsById().get(item.getConnectionId());
            if (conn != null) {
                connection = trim(conn.getName());
                display = connection + name;
            }
        }
        return new TableHit("dt:" + item.getId(), sourceType, connection,
                connection.isEmpty() ? "" : trim(connection), name, display, sourceType, "", "");
    }

    /* ------------------------------ 查找 ------------------------------ */

    /** 精确查找：id / 展示名 / 连接名+原名 / 库.表 / 原名 / 别名（跨连接重名时不猜）。 */
    public TableHit find(String key) {
        String wanted = trim(key);
        if (wanted.isEmpty()) {
            return null;
        }
        List<TableHit> all = all();
        for (TableHit item : all) {
            if (item.id().equalsIgnoreCase(wanted)) {
                return item;
            }
        }
        String norm = norm(wanted);
        for (TableHit item : all) {
            if (norm(item.display()).equals(norm)) {
                return item;
            }
        }
        if (wanted.contains(".")) {
            int dot = wanted.indexOf('.');
            TableHit byQualified = findByTable(wanted.substring(0, dot), wanted.substring(dot + 1));
            if (byQualified != null) {
                return byQualified;
            }
        }
        List<TableHit> byName = new ArrayList<>();
        for (TableHit item : all) {
            if (norm(item.connection() + item.table()).equals(norm) || norm(item.table()).equals(norm)) {
                byName.add(item);
            }
        }
        if (byName.size() == 1) {
            return byName.get(0);
        }
        if (byName.size() > 1) {
            return null;
        }
        // 只写了别名：唯一才认
        List<TableHit> byAlias = new ArrayList<>();
        for (TableHit item : all) {
            if (item.display().length() > item.table().length()
                    && norm(item.display().substring(item.connection().length())).equals(norm)) {
                byAlias.add(item);
            }
        }
        return byAlias.size() == 1 ? byAlias.get(0) : null;
    }

    /** 按库 + 原始表名定位（技能表存的是原始表名）。 */
    public TableHit findByTable(String database, String table) {
        String db = norm(database);
        String tb = norm(table);
        if (tb.isEmpty()) {
            return null;
        }
        for (TableHit item : all()) {
            if ((db.isEmpty() || norm(item.database()).equals(db)) && norm(item.table()).equals(tb)) {
                return item;
            }
        }
        return null;
    }

    /** 关键词是否命中该表的展示名/原名/别名（用于技能命中后按关键词收窄）。 */
    public boolean matchesKeyword(TableHit hit, String keyword) {
        String norm = norm(keyword);
        if (norm.isEmpty()) {
            return true;
        }
        String display = norm(hit.display());
        String raw = norm(hit.table());
        String connName = norm(hit.connection());
        String alias = display.startsWith(connName) ? display.substring(connName.length()) : display;
        return display.contains(norm) || raw.contains(norm) || alias.contains(norm);
    }

    /** SQL / Excel 数据表的整表读取；其它来源返回空（走 pkl）。 */
    public Map<String, Object> readAll(TableHit hit) {
        if (!"sql".equals(hit.sourceType()) && !"excel".equals(hit.sourceType())) {
            return Map.of();
        }
        DataTableEntity table = dataTableRepository.findById(hit.id().substring("dt:".length())).orElse(null);
        if (table == null) {
            return Map.of();
        }
        return tableDataService.readAll(table, 0);
    }

    public List<TableHit> candidates(String key) {
        String norm = norm(trim(key));
        List<TableHit> result = new ArrayList<>();
        for (TableHit item : all()) {
            if (norm(item.display()).equals(norm) || norm(item.table()).equals(norm)
                    || norm(item.connection() + item.table()).equals(norm)) {
                result.add(item);
            }
        }
        return result;
    }

    /* ------------------------------ 关键词检索 ------------------------------ */

    /**
     * 关键词检索：匹配「连接名+别名」「连接名+原名」「连接名 · 别名」「别名」「原名」，
     * 连接名参与打分；只命中别名且跨连接重复时全部返回，由调用方按连接名再定位。
     */
    public List<TableHit> search(String keyword, int topN) {
        String norm = norm(keyword);
        if (norm.isEmpty()) {
            return List.of();
        }
        record Scored(TableHit hit, int score) {
        }
        List<Scored> scored = new ArrayList<>();
        for (TableHit item : all()) {
            int score = score(item, norm);
            if (score > 0) {
                scored.add(new Scored(item, score));
            }
        }
        scored.sort(Comparator.comparingInt(Scored::score).reversed()
                .thenComparing(item -> item.hit().display()));
        List<TableHit> result = new ArrayList<>();
        for (Scored item : scored) {
            if (result.size() >= Math.max(topN, 1)) {
                break;
            }
            result.add(item.hit());
        }
        return result;
    }

    private int score(TableHit item, String keyword) {
        String display = norm(item.display());
        String connName = norm(item.connection());
        String raw = norm(item.table());
        String alias = display.startsWith(connName) ? display.substring(connName.length()) : display;
        if (display.equals(keyword)) {
            return 100;
        }
        if (display.contains(keyword) || keyword.contains(display)) {
            return 90;
        }
        if (!alias.isEmpty() && alias.equals(keyword)) {
            return 80;
        }
        if (!connName.isEmpty() && (connName + raw).equals(keyword)) {
            return 78;
        }
        if (raw.equals(keyword)) {
            return 70;
        }
        if (!alias.isEmpty() && alias.contains(keyword)) {
            return 60;
        }
        if (raw.contains(keyword)) {
            return 50;
        }
        return 0;
    }

    /* ------------------------------ 字段 ------------------------------ */

    public List<ColumnInfo> columns(TableHit hit) {
        List<ColumnInfo> result = new ArrayList<>();
        if ("excel".equals(hit.sourceType())) {
            return excelColumns(hit);
        }
        if ("sql".equals(hit.sourceType())) {
            return sqlColumns(hit);
        }
        String schema = "kingdee".equals(hit.note()) ? KINGDEE_SCHEMA
                : (hit.tableType().isBlank() || "table".equalsIgnoreCase(hit.tableType()) ? "dbo" : hit.tableType());
        Map<String, String> aliases = fieldAliases(hit.database());
        List<SourceSchemaColumnEntity> rows = schemaColumnRepository
                .findByDatabaseNameAndSchemaNameAndTableNameOrderByOrdinalAsc(
                        hit.database(), schema, hit.table());
        if (rows.isEmpty()) {
            rows = schemaColumnRepository
                    .findByDatabaseNameAndSchemaNameAndTableNameOrderByOrdinalAsc(hit.database(), "dbo", hit.table());
        }
        Map<String, String[]> lookups = lookupMap(hit.database());
        Set<String> used = new LinkedHashSet<>();
        for (SourceSchemaColumnEntity row : rows) {
            String name = trim(row.getColumnName());
            if (name.isEmpty()) {
                continue;
            }
            String label = aliases.getOrDefault(fieldKey(hit.table(), name), name);
            label = uniqueLabel(label, used);
            String[] lookup = lookups.get(fieldKey(hit.table(), name));
            result.add(new ColumnInfo(name, label, trim(row.getDataType()),
                    Boolean.TRUE.equals(row.getIsPk()),
                    lookup == null ? "" : lookup[0], lookup == null ? "" : lookup[1]));
        }
        return result;
    }

    private List<ColumnInfo> excelColumns(TableHit hit) {
        String id = hit.id().substring("dt:".length());
        DataTableEntity table = dataTableRepository.findById(id).orElse(null);
        if (table == null || trim(table.getStoragePath()).isEmpty()) {
            return List.of();
        }
        Path file = Paths.get(excelDir).resolve(table.getStoragePath());
        if (!Files.exists(file)) {
            return List.of();
        }
        try {
            JsonNode root = objectMapper.readTree(file.toFile());
            JsonNode columns = root.path("columns");
            List<ColumnInfo> result = new ArrayList<>();
            Set<String> used = new LinkedHashSet<>();
            for (JsonNode node : columns) {
                String name = node.path("name").asText("");
                if (name.isBlank()) {
                    continue;
                }
                String label = node.path("alias").asText(name);
                result.add(new ColumnInfo(name, uniqueLabel(label, used), node.path("type").asText("text"), false, "", ""));
            }
            return result;
        } catch (Exception e) {
            log.warn("读取 Excel 表列失败 {}: {}", file, e.getMessage());
            return List.of();
        }
    }

    private List<ColumnInfo> sqlColumns(TableHit hit) {
        String id = hit.id().substring("dt:".length());
        DataTableEntity table = dataTableRepository.findById(id).orElse(null);
        if (table == null || trim(table.getSqlText()).isEmpty() || trim(table.getConnectionId()).isEmpty()) {
            return List.of();
        }
        try {
            Map<String, Object> preview = tableDataService.previewSql(table.getConnectionId(), table.getSqlText(), 1);
            Object columns = preview.get("columns");
            List<ColumnInfo> result = new ArrayList<>();
            Set<String> used = new LinkedHashSet<>();
            if (columns instanceof List<?> list) {
                for (Object item : list) {
                    Map<?, ?> column = item instanceof Map<?, ?> map ? map : Map.of();
                    String name = String.valueOf(column.get("name") == null ? "" : column.get("name"));
                    if (name.isBlank()) {
                        continue;
                    }
                    String alias = String.valueOf(column.get("alias") == null ? name : column.get("alias"));
                    result.add(new ColumnInfo(name, uniqueLabel(alias, used),
                            String.valueOf(column.get("type") == null ? "" : column.get("type")), false, "", ""));
                }
            }
            return result;
        } catch (Exception e) {
            log.warn("读取 SQL 表列失败 {}: {}", hit.display(), e.getMessage());
            return List.of();
        }
    }

    private Map<String, String> fieldAliases(String database) {
        Map<String, String> result = new LinkedHashMap<>();
        if (database == null || database.isBlank()) {
            return result;
        }
        for (DataDictionaryEntity item : dictionaryRepository.findByDatabaseName(database)) {
            if (item.getFieldName() == null || item.getChineseName() == null || item.getTableName() == null) {
                continue;
            }
            result.putIfAbsent(fieldKey(item.getTableName(), item.getFieldName()), item.getChineseName().trim());
        }
        return result;
    }

    private Map<String, String[]> lookupMap(String database) {
        Map<String, String[]> result = new LinkedHashMap<>();
        for (SourceSchemaRelationEntity relation : schemaRelationRepository.findByDatabaseName(database)) {
            if (relation.getFromColumn() == null || relation.getToTable() == null || relation.getFromTable() == null) {
                continue;
            }
            result.putIfAbsent(fieldKey(relation.getFromTable(), relation.getFromColumn()),
                    new String[]{relation.getToTable(), relation.getToColumn() == null ? "FID" : relation.getToColumn()});
        }
        return result;
    }

    /** 字段索引键：表名|字段名（同库不同表可能都有同名列，不能只按列名索引）。 */
    private static String fieldKey(String table, String column) {
        return trim(table).toLowerCase(Locale.ROOT) + "|" + trim(column).toLowerCase(Locale.ROOT);
    }

    /* ------------------------------ 关系（固定一层） ------------------------------ */

    public List<Map<String, Object>> relations(List<TableHit> hits) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (hits == null || hits.size() < 2) {
            return result;
        }
        Set<String> names = new LinkedHashSet<>();
        Map<String, TableHit> byTable = new LinkedHashMap<>();
        for (TableHit hit : hits) {
            names.add(hit.table().toLowerCase(Locale.ROOT));
            byTable.put(hit.table().toLowerCase(Locale.ROOT), hit);
        }
        Set<String> seen = new LinkedHashSet<>();
        for (TableHit hit : hits) {
            if (hit.database().isBlank()) {
                continue;
            }
            for (SourceSchemaRelationEntity relation : schemaRelationRepository.findByDatabaseName(hit.database())) {
                String from = trim(relation.getFromTable()).toLowerCase(Locale.ROOT);
                String to = trim(relation.getToTable()).toLowerCase(Locale.ROOT);
                if (!names.contains(from) || !names.contains(to)) {
                    continue;
                }
                String key = from + "|" + relation.getFromColumn() + "|" + to + "|" + relation.getToColumn();
                if (!seen.add(key)) {
                    continue;
                }
                Map<String, Object> edge = new LinkedHashMap<>();
                edge.put("from", byTable.containsKey(from) ? byTable.get(from).display() : relation.getFromTable());
                edge.put("fromColumn", relation.getFromColumn());
                edge.put("to", byTable.containsKey(to) ? byTable.get(to).display() : relation.getToTable());
                edge.put("toColumn", relation.getToColumn());
                edge.put("name", relation.getForeignKeyName() == null ? "" : relation.getForeignKeyName());
                edge.put("inferred", relation.getForeignKeyName() != null
                        && relation.getForeignKeyName().startsWith("INFER_"));
                result.add(edge);
            }
        }
        return result;
    }

    /** 每张表自己的逻辑外键（字段 → 目标表），用于工具一返回 lookups。 */
    public List<String> lookups(TableHit hit, List<ColumnInfo> columns) {
        List<String> result = new ArrayList<>();
        for (ColumnInfo column : columns) {
            if (column.lookupTable() == null || column.lookupTable().isBlank()) {
                continue;
            }
            result.add(column.name() + " → " + column.lookupTable()
                    + (column.lookupColumn().isBlank() ? "" : "." + column.lookupColumn()));
        }
        return result;
    }

    /* ------------------------------ 同名字段坑 ------------------------------ */

    /** 去掉元数据为区分别名自动加的 _2/_3 与尾部数字：生产车间_2 → 生产车间、金额2 → 金额。 */
    private String stripSuffix(String name) {
        return trim(name).replaceAll("((_[0-9]+)|([0-9]+))$", "");
    }

    /**
     * 同义字段并存提示（K3 踩坑）：中文名相同或只差后缀、标识只差尾号，
     * 但取值完全不同，混用不报错只会静默串数据。
     */
    public List<String> sameNameConflicts(List<ColumnInfo> columns) {
        Map<String, List<String>> groups = new LinkedHashMap<>();
        for (ColumnInfo column : columns) {
            String base = stripSuffix(column.label() == null ? "" : column.label());
            if (base.isBlank()) {
                base = stripSuffix(column.name());
            }
            if (base.isBlank()) {
                continue;
            }
            groups.computeIfAbsent(base, key -> new ArrayList<>());
            if (!groups.get(base).contains(column.name())) {
                groups.get(base).add(column.name());
            }
        }
        for (ColumnInfo column : columns) {
            String base = stripSuffix(column.name());
            if (base.isBlank()) {
                continue;
            }
            groups.computeIfAbsent(base, key -> new ArrayList<>());
            if (!groups.get(base).contains(column.name())) {
                groups.get(base).add(column.name());
            }
        }
        List<String> conflicts = new ArrayList<>();
        for (Map.Entry<String, List<String>> entry : groups.entrySet()) {
            if (entry.getValue().size() < 2) {
                continue;
            }
            conflicts.add(entry.getKey() + "：" + String.join("/", entry.getValue()));
        }
        if (conflicts.isEmpty()) {
            return List.of();
        }
        String more = conflicts.size() <= 3 ? "" : "，另有 " + (conflicts.size() - 3) + " 组";
        return List.of("同义字段并存（中文名相同/相近但取值不同，混用会静默串数据）："
                + String.join("；", conflicts.subList(0, Math.min(3, conflicts.size()))) + more);
    }

    private String uniqueLabel(String label, Set<String> used) {
        String base = label == null || label.isBlank() ? "" : label.trim();
        if (base.isEmpty()) {
            return base;
        }
        String value = base;
        int suffix = 2;
        while (!used.add(value.toLowerCase(Locale.ROOT))) {
            value = base + "_" + suffix++;
        }
        return value;
    }

    /* ------------------------------ 工具 ------------------------------ */

    /** 名称归一：忽略大小写、空格、下划线、连字符（K3 的 _norm_key）。 */
    public static String norm(String value) {
        return trim(value).toLowerCase(Locale.ROOT).replaceAll("[\\s_\\-]+", "");
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }
}
