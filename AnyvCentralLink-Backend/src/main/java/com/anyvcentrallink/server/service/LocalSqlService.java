package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 企业数据 SQL：只允许 SELECT / WITH，查询在本地 DuckDB 上执行，
 * 数据来源是已落盘的 pkl（不回源库查）。涉及的源表若无 pkl，先自动接入并首次全量。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class LocalSqlService {

    private static final Pattern TABLE_REF = Pattern.compile(
            "(?i)\\b(?:from|join)\\s+([\\[\\]\"A-Za-z0-9_#$@\\.]+)");
    private static final Pattern TOP = Pattern.compile(
            "(?i)\\bselect\\s+top\\s*\\(?\\s*(\\d+)\\s*\\)?\\s+");

    private final PklService pklService;
    private final SourceTableEnsureService ensureService;
    private final DataSourceTableRepository tableRepository;
    private final ObjectMapper objectMapper;

    /** 单表载入 DuckDB 的最大行数，避免一次性把超大表读进内存。 */
    private static final int LOAD_MAX_ROWS = 200000;

    public record SqlResult(boolean success, String message, List<String> columns,
                            List<Map<String, Object>> rows, int total, List<String> tables,
                            List<String> pendingTables) {
    }

    public SqlResult execute(String database, String sqlText, int maxRows) {
        String db = database == null ? "" : database.trim();
        String sql = sqlText == null ? "" : sqlText.trim();
        if (sql.isEmpty()) {
            return new SqlResult(false, "SQL 不能为空", List.of(), List.of(), 0, List.of(), List.of());
        }
        String head = leadingKeyword(sql);
        if (!"select".equals(head) && !"with".equals(head)) {
            return new SqlResult(false, "企业数据只允许查询：仅支持 SELECT / WITH 语句，其他语法已禁用",
                    List.of(), List.of(), 0, List.of(), List.of());
        }
        List<String> references = referencedTables(sql);
        if (references.isEmpty()) {
            return new SqlResult(false, "未能解析出查询涉及的源数据表", List.of(), List.of(), 0,
                    List.of(), List.of());
        }
        Set<String> usedTables = new LinkedHashSet<>();
        List<String> pending = new ArrayList<>();
        for (String reference : references) {
            SourceTableEnsureService.EnsureResult ensured = ensureService.ensure(db, reference);
            if (ensured.missing()) {
                pending.add(reference);
                continue;
            }
            usedTables.add(ensured.table());
        }
        if (!pending.isEmpty()) {
            return new SqlResult(false,
                    "以下源表正在进行首次全量，请稍后重试：" + String.join("、", pending),
                    List.of(), List.of(), 0, new ArrayList<>(usedTables), pending);
        }

        Path jsonDir = null;
        try {
            Map<String, DataSourceTableEntity> metadata = new LinkedHashMap<>();
            for (DataSourceTableEntity item : tableRepository.findByDatabaseName(db)) {
                if (item.getTableName() != null) {
                    metadata.put(item.getTableName().toLowerCase(Locale.ROOT), item);
                }
            }
            jsonDir = Files.createTempDirectory("anyv-sql-");
            try (Connection duck = DriverManager.getConnection("jdbc:duckdb:")) {
                for (String table : usedTables) {
                    register(duck, db, table, metadata.get(table.toLowerCase(Locale.ROOT)), jsonDir);
                }
                String translated = translate(sql);
                try (Statement statement = duck.createStatement()) {
                    statement.setMaxRows(Math.max(maxRows, 1));
                    long started = System.currentTimeMillis();
                    try (ResultSet rs = statement.executeQuery(translated)) {
                        ResultSetMetaData meta = rs.getMetaData();
                        int count = meta.getColumnCount();
                        List<String> columns = new ArrayList<>();
                        for (int i = 1; i <= count; i++) {
                            columns.add(meta.getColumnLabel(i));
                        }
                        List<Map<String, Object>> rows = new ArrayList<>();
                        while (rs.next()) {
                            Map<String, Object> row = new LinkedHashMap<>();
                            for (int i = 1; i <= count; i++) {
                                row.put(columns.get(i - 1), rs.getObject(i));
                            }
                            rows.add(row);
                        }
                        log.debug("本地 SQL 执行完成 {} ms，表 {}", System.currentTimeMillis() - started, usedTables);
                        return new SqlResult(true, "", columns, rows, rows.size(),
                                new ArrayList<>(usedTables), List.of());
                    }
                }
            }
        } catch (Exception e) {
            return new SqlResult(false, "查询失败：" + rootMessage(e), List.of(), List.of(), 0,
                    new ArrayList<>(usedTables), List.of());
        } finally {
            clean(jsonDir);
        }
    }

    /** 把 pkl 落成临时 NDJSON，并在 DuckDB 里注册为视图（原表名 / 表别名 / 连接名+表别名）。 */
    private void register(Connection duck, String database, String table, DataSourceTableEntity meta,
                          Path dir) throws Exception {
        PklService.PklData data = pklService.read(database, table, LOAD_MAX_ROWS);
        Set<String> names = new LinkedHashSet<>();
        names.add(table);
        if (meta != null) {
            String alias = meta.getDisplayName() == null ? "" : meta.getDisplayName().trim();
            if (!alias.isEmpty()) {
                names.add(alias);
                String conn = meta.getConnectionName() == null ? "" : meta.getConnectionName().trim();
                if (!conn.isEmpty()) {
                    names.add(conn + alias);
                }
            }
        }
        if (data.missing()) {
            throw new IllegalStateException("源表 " + database + "." + table + " 的 pkl 尚未就绪");
        }
        Path file = dir.resolve(safeFile(table) + ".json");
        if (data.rows().isEmpty()) {
            // 空表：按已知列建空视图，保证查询不报「表不存在」
            objectMapper.writeValue(file.toFile(), List.of());
            for (String name : names) {
                createEmptyView(duck, name, data.columnNames());
            }
            return;
        }
        objectMapper.writeValue(file.toFile(), data.rows());
        String path = file.toAbsolutePath().toString().replace('\\', '/').replace("'", "''");
        for (String name : names) {
            try (Statement statement = duck.createStatement()) {
                statement.execute("CREATE OR REPLACE VIEW " + quoted(name)
                        + " AS SELECT * FROM read_json_auto('" + path + "')");
            }
        }
    }

    private void createEmptyView(Connection duck, String name, List<String> columns) throws Exception {
        String projection;
        if (columns.isEmpty()) {
            projection = "SELECT 1 AS \"empty\" WHERE 1 = 0";
        } else {
            List<String> parts = new ArrayList<>();
            for (String column : columns) {
                parts.add("CAST(NULL AS VARCHAR) AS " + quoted(column));
            }
            projection = "SELECT " + String.join(", ", parts) + " WHERE 1 = 0";
        }
        try (Statement statement = duck.createStatement()) {
            statement.execute("CREATE OR REPLACE VIEW " + quoted(name) + " AS " + projection);
        }
    }

    /** 解析 SQL 里引用的表名（去掉方括号与 schema 前缀）。 */
    private List<String> referencedTables(String sql) {
        Set<String> tables = new LinkedHashSet<>();
        Matcher matcher = TABLE_REF.matcher(sql);
        while (matcher.find()) {
            String raw = matcher.group(1);
            if (raw == null || raw.isBlank()) {
                continue;
            }
            String cleaned = raw.replace("[", "").replace("]", "").replace("\"", "").trim();
            if (cleaned.isEmpty()) {
                continue;
            }
            int dot = cleaned.lastIndexOf('.');
            String table = dot >= 0 ? cleaned.substring(dot + 1) : cleaned;
            if (table.isEmpty() || "select".equalsIgnoreCase(table)) {
                continue;
            }
            tables.add(table);
        }
        return new ArrayList<>(tables);
    }

    /** 去掉 SQL 注释与空白后取首个关键字。 */
    private String leadingKeyword(String sql) {
        String value = sql.replaceAll("(?s)/\\*.*?\\*/", " ")
                .replaceAll("(?m)--[^\\n]*", " ").trim();
        int end = 0;
        while (end < value.length() && Character.isLetter(value.charAt(end))) {
            end++;
        }
        return value.substring(0, end).toLowerCase(Locale.ROOT);
    }

    /** SQL Server 方言 → DuckDB：方括号标识符、TOP、ISNULL、GETDATE。 */
    private String translate(String sql) {
        String value = sql;
        Matcher top = TOP.matcher(value);
        String limit = "";
        if (top.find()) {
            limit = " LIMIT " + top.group(1);
            value = value.substring(0, top.start()) + "SELECT " + value.substring(top.end());
        }
        value = value.replaceAll("(?i)\\[dbo\\]\\.", "")
                .replaceAll("(?i)\\bdbo\\.", "")
                .replaceAll("\\[([^\\]]+)\\]", "\"$1\"")
                .replaceAll("(?i)\\bN'", "'")
                .replaceAll("(?i)\\bISNULL\\s*\\(", "COALESCE(")
                .replaceAll("(?i)\\bGETDATE\\s*\\(\\s*\\)", "now()");
        return value.trim() + limit;
    }

    private String quoted(String name) {
        return "\"" + name.replace("\"", "\"\"") + "\"";
    }

    private String safeFile(String name) {
        return name.replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private void clean(Path dir) {
        if (dir == null) {
            return;
        }
        try (var stream = Files.walk(dir)) {
            stream.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                try {
                    Files.deleteIfExists(path);
                } catch (Exception ignored) {
                    // 临时文件清理失败不影响查询结果
                }
            });
        } catch (Exception ignored) {
            // ignore
        }
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank() ? current.getClass().getSimpleName() : message;
    }
}
