package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.SyncMode;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** 数据源连接的 JDBC 公共能力：拼 URL、建连接、标识符转义、元数据查询。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JdbcSupport {

    private static final ObjectMapper JSON = new ObjectMapper();

    private final DataConnectionRepository connectionRepository;

    @Value("${spring.datasource.url:}")
    private String platformDatasourceUrl;

    public DataConnectionEntity findConnection(String id) {
        return connectionRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据连接不存在: " + id));
    }

    public DataConnectionEntity findConnectionOrNull(String id) {
        return id == null ? null : connectionRepository.findById(id).orElse(null);
    }

    public String jdbcUrl(DataConnectionEntity conn, String database) {
        String config = conn.getConfigJson();
        if (config != null && config.contains("jdbcUrl")) {
            try {
                JsonNode node = JSON.readTree(config);
                if (node.hasNonNull("jdbcUrl")) {
                    return node.get("jdbcUrl").asText();
                }
            } catch (Exception ignored) {
                // 配置不是合法 JSON 时回退到按字段拼接
            }
        }
        String host = conn.getHost() == null || conn.getHost().isBlank() ? "localhost" : conn.getHost().trim();
        String port = conn.getPort() == null || conn.getPort().isBlank() ? "1433" : conn.getPort().trim();
        String db = database != null && !database.isBlank() ? database
                : (conn.getDatabase() == null ? "" : conn.getDatabase());
        return "jdbc:sqlserver://" + host + ":" + port + ";databaseName=" + db
                + ";encrypt=true;trustServerCertificate=true";
    }

    public Connection open(DataConnectionEntity conn, String database) throws Exception {
        String user = conn.getUsername() == null ? "" : conn.getUsername();
        String password = conn.getPassword() == null ? "" : conn.getPassword();
        return DriverManager.getConnection(jdbcUrl(conn, database), user, password);
    }

    public List<Map<String, String>> listSourceTables(String connectionId) {
        DataConnectionEntity conn = findConnection(connectionId);
        List<Map<String, String>> tables = new ArrayList<>();
        try (Connection c = open(conn, conn.getDatabase())) {
            String sql = "SELECT TABLE_SCHEMA, TABLE_NAME FROM INFORMATION_SCHEMA.TABLES"
                    + " WHERE TABLE_TYPE = 'BASE TABLE' ORDER BY TABLE_SCHEMA, TABLE_NAME";
            try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                while (rs.next()) {
                    String schema = rs.getString(1);
                    String table = rs.getString(2);
                    // 数据源数据只允许选择业务表，系统/安全/平台元数据表不参与接入与同步
                    if (!isBusinessTable(conn, schema, table)) {
                        continue;
                    }
                    Map<String, String> item = new LinkedHashMap<>();
                    item.put("schema", schema);
                    item.put("table", table);
                    tables.add(item);
                }
            }
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取源库表失败: " + e.getMessage());
        }
        return tables;
    }

    /** 系统库 / 安全 / 平台元数据表前缀：这些表不参与数据源数据接入。 */
    private static final List<String> SYSTEM_TABLE_PREFIXES = List.of(
            "T_SEC", "T_BOS", "T_META", "T_SYS", "T_SQL", "SYSDIAGRAMS", "SPT_", "SYS", "_ACLINK_");

    /**
     * 判断是否为可接入的业务表。
     * <p>
     * 金蝶（Kingdee）库：必须以 T_ 开头（业务单据/基础资料），且不在安全/平台前缀黑名单里；
     * 其它库：只排除明显的系统表（sys*、spt_*、MS* 等）。
     */
    public boolean isBusinessTable(DataConnectionEntity conn, String schema, String table) {
        if (table == null || table.isBlank()) {
            return false;
        }
        String schemaName = schema == null ? "" : schema.trim();
        if ("sys".equalsIgnoreCase(schemaName) || "INFORMATION_SCHEMA".equalsIgnoreCase(schemaName)) {
            return false;
        }
        String upper = table.trim().toUpperCase(Locale.ROOT);
        for (String prefix : SYSTEM_TABLE_PREFIXES) {
            if (upper.startsWith(prefix)) {
                return false;
            }
        }
        if (isKingdee(conn)) {
            return upper.startsWith("T_") && upper.length() > 3;
        }
        return true;
    }

    public boolean isKingdee(DataConnectionEntity conn) {
        if (conn == null) {
            return false;
        }
        String category = conn.getCategory() == null ? "" : conn.getCategory().toLowerCase(Locale.ROOT);
        String type = conn.getType() == null ? "" : conn.getType().toLowerCase(Locale.ROOT);
        String name = conn.getName() == null ? "" : conn.getName().toLowerCase(Locale.ROOT);
        return category.contains("kingdee") || type.contains("kingdee") || type.contains("金蝶")
                || name.contains("金蝶") || category.contains("erp");
    }

    public boolean testConnection(String connectionId) {
        return testConnection(findConnection(connectionId));
    }

    /** 未保存的表单配置也能直接测试：不落库，只按表单字段建连接。 */
    public boolean testConnection(DataConnectionEntity conn) {
        try (Connection ignored = open(conn, conn.getDatabase())) {
            return true;
        } catch (Exception e) {
            log.warn("连接测试失败 {}: {}", conn == null ? "" : conn.getName(), e.getMessage());
            return false;
        }
    }

    /**
     * 测试所选增量同步方式是否可用：新建连接必须通过后才能保存。
     * <p>
     * CDC：要求非 Express 版；数据库未启用 CDC 时，当前账号需具备 sysadmin/db_owner 以便自动启用。
     * 订阅发布（同库触发器）：要求 db_owner，或同时具备建表与改表权限。
     */
    public Map<String, Object> testSyncMode(DataConnectionEntity conn, String mode) {
        String selected = SyncMode.PUBSUB.equalsIgnoreCase(mode) ? SyncMode.PUBSUB : SyncMode.CDC;
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("mode", selected);
        result.put("ok", false);
        if (conn == null || !isSqlServer(conn.getType())) {
            result.put("message", "增量同步目前仅支持 SQL Server 类型连接");
            return result;
        }
        try (Connection c = open(conn, conn.getDatabase())) {
            if (SyncMode.PUBSUB.equalsIgnoreCase(selected)) {
                boolean owner = queryBoolean(c, "SELECT CASE WHEN IS_MEMBER('db_owner') = 1 THEN 1 ELSE 0 END");
                boolean canCreate = queryBoolean(c,
                        "SELECT CASE WHEN HAS_PERMS_BY_NAME(DB_NAME(), 'DATABASE', 'CREATE TABLE') = 1 THEN 1 ELSE 0 END");
                boolean canAlter = queryBoolean(c,
                        "SELECT CASE WHEN HAS_PERMS_BY_NAME(DB_NAME(), 'DATABASE', 'ALTER') = 1 THEN 1 ELSE 0 END");
                boolean ok = owner || (canCreate && canAlter);
                result.put("ok", ok);
                result.put("message", ok
                        ? "订阅发布（同库触发器）可用"
                        : "当前账号缺少建表/改表权限，无法创建变更表和触发器，请改用 CDC 或联系 DBA 授权");
                return result;
            }
            String edition = queryString(c, "SELECT CAST(SERVERPROPERTY('Edition') AS nvarchar(128))");
            if (edition != null && edition.toLowerCase(Locale.ROOT).contains("express")) {
                result.put("message", "SQL Server Express 不支持 CDC，请改用订阅发布（同库触发器）");
                return result;
            }
            boolean cdcEnabled = queryBoolean(c,
                    "SELECT CASE WHEN is_cdc_enabled = 1 THEN 1 ELSE 0 END FROM sys.databases WHERE name = DB_NAME()");
            if (cdcEnabled) {
                result.put("ok", true);
                result.put("message", "CDC 可用");
                return result;
            }
            boolean owner = queryBoolean(c, "SELECT CASE WHEN IS_MEMBER('db_owner') = 1 THEN 1 ELSE 0 END");
            boolean sysadmin = queryBoolean(c, "SELECT CASE WHEN IS_SRVROLEMEMBER('sysadmin') = 1 THEN 1 ELSE 0 END");
            boolean canEnable = owner || sysadmin;
            result.put("ok", canEnable);
            result.put("message", canEnable
                    ? "CDC 尚未启用，当前账号有权限，保存后将自动启用"
                    : "数据库未启用 CDC，且当前账号无权限启用，请改用订阅发布（同库触发器）或联系 DBA 开启 CDC");
            return result;
        } catch (Exception e) {
            result.put("message", "同步方式测试失败：" + e.getMessage());
            return result;
        }
    }

    /** 读取服务器上的数据库列表（用于连接表单「获取列表」）。 */
    public List<String> listDatabases(DataConnectionEntity conn) {
        String probeDatabase = isSqlServer(conn.getType()) ? "master" : null;
        List<String> names = new ArrayList<>();
        try (Connection c = open(conn, probeDatabase)) {
            if (isSqlServer(conn.getType())) {
                // SQL Server 只返回在线库，跳过 master/tempdb/model/msdb 与恢复中的库
                String sql = "SELECT name FROM sys.databases WHERE state = 0 ORDER BY name";
                try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
                    while (rs.next()) {
                        addDatabaseName(names, rs.getString(1), conn);
                    }
                }
            } else {
                try (ResultSet rs = c.getMetaData().getCatalogs()) {
                    while (rs.next()) {
                        addDatabaseName(names, rs.getString(1), conn);
                    }
                }
            }
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "获取数据库列表失败: " + e.getMessage());
        }
        names.sort(String.CASE_INSENSITIVE_ORDER);
        return names;
    }

    private void addDatabaseName(List<String> names, String name, DataConnectionEntity conn) {
        if (name == null || name.isBlank()) {
            return;
        }
        String trimmed = name.trim();
        if (isSqlServer(conn.getType()) && SQLSERVER_SYSTEM_DATABASES.contains(trimmed.toLowerCase(Locale.ROOT))) {
            return;
        }
        if (!names.contains(trimmed)) {
            names.add(trimmed);
        }
    }

    private static final List<String> SQLSERVER_SYSTEM_DATABASES =
            List.of("master", "tempdb", "model", "msdb");

    /** 读取源库的表结构（字段名/类型），用于建表时预览。 */
    public List<Map<String, String>> describe(String connectionId, String database, String schema, String table) {
        DataConnectionEntity conn = findConnection(connectionId);
        List<Map<String, String>> columns = new ArrayList<>();
        try (Connection c = open(conn, database);
             PreparedStatement ps = c.prepareStatement("SELECT * FROM " + qualified(schema, table) + " WHERE 1 = 0")) {
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                for (int i = 1; i <= md.getColumnCount(); i++) {
                    Map<String, String> item = new LinkedHashMap<>();
                    item.put("name", md.getColumnLabel(i));
                    item.put("type", md.getColumnTypeName(i));
                    item.put("nullable", String.valueOf(md.isNullable(i) != DatabaseMetaData.columnNoNulls));
                    columns.add(item);
                }
            }
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取表结构失败: " + e.getMessage());
        }
        return columns;
    }

    /** 读取表列信息：名称、类型、是否可空、是否标识列、是否计算列。 */
    public List<ColumnInfo> columns(Connection c, String schema, String table) throws Exception {
        String sql = "SELECT c.name, t.name AS type_name, c.max_length, c.precision, c.scale,"
                + " c.is_nullable, c.is_identity, c.is_computed"
                + " FROM sys.columns c JOIN sys.types t ON t.user_type_id = c.user_type_id"
                + " WHERE c.object_id = OBJECT_ID(?) ORDER BY c.column_id";
        List<ColumnInfo> result = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, qualified(schema, table));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    result.add(new ColumnInfo(
                            rs.getString("name"),
                            rs.getString("type_name"),
                            rs.getInt("max_length"),
                            rs.getInt("precision"),
                            rs.getInt("scale"),
                            rs.getBoolean("is_nullable"),
                            rs.getBoolean("is_identity"),
                            rs.getBoolean("is_computed")));
                }
            }
        }
        return result;
    }

    /** 读取主键首列；无主键返回 null。 */
    public String detectPrimaryKey(Connection c, String schema, String table) {
        String pk = primaryKeyColumns(c, schema, table).stream().findFirst().orElse(null);
        return pk;
    }

    public List<String> primaryKeyColumns(Connection c, String schema, String table) {
        String sql = "SELECT c.name FROM sys.indexes i"
                + " JOIN sys.index_columns ic ON ic.object_id = i.object_id AND ic.index_id = i.index_id"
                + " JOIN sys.columns c ON c.object_id = ic.object_id AND c.column_id = ic.column_id"
                + " WHERE i.object_id = OBJECT_ID(?) AND i.is_primary_key = 1"
                + " ORDER BY ic.key_ordinal";
        List<String> columns = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, qualified(schema, table));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    columns.add(rs.getString(1));
                }
            }
        } catch (Exception e) {
            log.debug("读取主键失败: {}", e.getMessage());
        }
        return columns;
    }

    public boolean tableExists(Connection c, String schema, String table) {
        String sql = "SELECT 1 FROM sys.tables t JOIN sys.schemas s ON s.schema_id = t.schema_id"
                + " WHERE s.name = ? AND t.name = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, schema == null || schema.isBlank() ? "dbo" : schema);
            ps.setString(2, table);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next();
            }
        } catch (Exception e) {
            throw new IllegalStateException("检查表是否存在失败: " + e.getMessage(), e);
        }
    }

    public String queryString(Connection c, String sql, Object... params) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            try (ResultSet rs = ps.executeQuery()) {
                if (rs.next()) {
                    return rs.getString(1);
                }
            }
        }
        return null;
    }

    public boolean queryBoolean(Connection c, String sql, Object... params) throws Exception {
        String value = queryString(c, sql, params);
        return "1".equals(value) || "true".equalsIgnoreCase(value);
    }

    public void execute(Connection c, String sql) throws Exception {
        try (Statement st = c.createStatement()) {
            st.execute(sql);
        }
    }

    public String qualified(String schema, String table) {
        return quote(schema == null || schema.isBlank() ? "dbo" : schema) + "." + quote(table);
    }

    public String quote(String name) {
        return "[" + safeIdent(name) + "]";
    }

    public String safeIdent(String name) {
        if (name == null) {
            return "";
        }
        return name.replace("]", "]]");
    }

    public Object convert(Object value) {
        if (value == null) {
            return null;
        }
        if (value instanceof Timestamp ts) {
            return ts.toLocalDateTime().toString().replace('T', ' ');
        }
        if (value instanceof java.sql.Date d) {
            return d.toString();
        }
        if (value instanceof java.sql.Time t) {
            return t.toString();
        }
        if (value instanceof byte[] bytes) {
            return Base64.getEncoder().encodeToString(bytes);
        }
        if (value instanceof BigDecimal bd) {
            return bd;
        }
        if (value instanceof Number || value instanceof Boolean || value instanceof String) {
            return value;
        }
        return String.valueOf(value);
    }

    public String normalizeType(String type) {
        if (type == null) {
            return "";
        }
        return type.toLowerCase(Locale.ROOT).replace(" ", "").replace("_", "");
    }

    /** 兼容“SQL Server”“金蝶K3(SQL Server)”等写法。 */
    public boolean isSqlServer(String type) {
        String normalized = normalizeType(type);
        return normalized.contains("sqlserver") || normalized.contains("mssql");
    }

    public boolean isPlatformDatabase(String database) {
        if (database == null || platformDatasourceUrl == null) {
            return false;
        }
        String lower = platformDatasourceUrl.toLowerCase(Locale.ROOT);
        String marker = "databasename=" + database.toLowerCase(Locale.ROOT);
        return lower.contains(marker);
    }

    /** 解析连接上下发的同步配置 JSON，无配置时返回空对象。 */
    public Map<String, Object> options(DataConnectionEntity conn) {
        Map<String, Object> result = new LinkedHashMap<>();
        if (conn == null || conn.getSyncOptions() == null || conn.getSyncOptions().isBlank()) {
            return result;
        }
        try {
            JsonNode node = JSON.readTree(conn.getSyncOptions());
            node.fieldNames().forEachRemaining(name -> {
                JsonNode value = node.get(name);
                result.put(name, value.isNumber() ? value.numberValue() : value.asText());
            });
        } catch (Exception e) {
            log.warn("同步配置不是合法 JSON，忽略: {}", e.getMessage());
        }
        return result;
    }

    public String resolvedMode(DataConnectionEntity conn) {
        return SyncMode.resolve(conn);
    }

    public record ColumnInfo(String name, String type, int maxLength, int precision, int scale,
                             boolean nullable, boolean identity, boolean computed) {
    }
}
