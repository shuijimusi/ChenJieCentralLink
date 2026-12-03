package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.SyncMode;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 增量同步能力：仅保留 CDC（SQL Server 变更数据捕获），按 LSN 拉取变更。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionSyncService {

    private final JdbcSupport jdbc;
    private final DataSourceTableRepository tableRepository;
    private final PklService pklService;

    private final ObjectMapper json = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    /* ------------------------------ 对外入口 ------------------------------ */

    public String resolveMode(DataSourceTableEntity entity) {
        return SyncMode.CDC;
    }

    public boolean isEnabled(DataSourceTableEntity entity) {
        return Boolean.TRUE.equals(entity.getCdcEnabled());
    }

    /** 采集间隔（秒），来自连接配置，默认 15 秒。 */
    public int intervalSeconds(DataSourceTableEntity entity) {
        ObjectNode node = state(entity);
        if (node.path("intervalSeconds").asInt(0) > 0) {
            return node.path("intervalSeconds").asInt(15);
        }
        DataConnectionEntity conn = connection(entity);
        Object value = conn == null ? null : jdbc.options(conn).get("intervalSeconds");
        return parseInt(value, 15);
    }

    /** 上一次采集时间（毫秒），用于按连接配置的间隔投递订阅消息。 */
    public long lastPollMillis(DataSourceTableEntity entity) {
        String value = state(entity).path("lastPollAt").asText("");
        if (value.isBlank()) {
            return 0L;
        }
        try {
            return java.time.LocalDateTime.parse(value,
                            java.time.format.DateTimeFormatter.ofPattern(TimeUtil.DATETIME_PATTERN))
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (Exception e) {
            return 0L;
        }
    }

    /** 启用当前表的 CDC 增量。 */
    public DataSourceTableEntity enable(DataSourceTableEntity entity) {
        DataConnectionEntity conn = connection(entity);
        if (conn == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "数据连接不存在");
        }
        if (!jdbc.isSqlServer(conn.getType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "增量订阅目前仅支持 SQL Server 类型连接");
        }
        try {
            enableCdc(entity, conn);
        } catch (Exception e) {
            entity.setLastError(truncate("启用增量同步失败: " + rootMessage(e), 500));
            entity.setUpdatedAt(TimeUtil.now());
            tableRepository.save(entity);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, entity.getLastError());
        }
        entity.setSyncMode(SyncMode.CDC);
        entity.setLastError(null);
        entity.setUpdatedAt(TimeUtil.now());
        return tableRepository.save(entity);
    }

    /** 关闭当前表的 CDC 增量。 */
    public DataSourceTableEntity disable(DataSourceTableEntity entity) {
        ObjectNode node = state(entity);
        node.put("enabled", false);
        entity.setSyncState(node.toString());
        entity.setCdcEnabled(false);
        entity.setCdcFromLsn(null);
        entity.setCdcCaptureInstance(null);
        entity.setUpdatedAt(TimeUtil.now());
        return tableRepository.save(entity);
    }

    /** 拉取一批 CDC 变更，返回处理行数。 */
    public int poll(DataSourceTableEntity entity) {
        DataConnectionEntity conn = connection(entity);
        if (conn == null) {
            return 0;
        }
        try {
            int affected = pollCdc(entity, conn);
            ObjectNode node = state(entity);
            node.put("lastPollAt", TimeUtil.now());
            entity.setSyncState(node.toString());
            return affected;
        } catch (Exception e) {
            throw new IllegalStateException(truncate("增量订阅失败: " + rootMessage(e), 400), e);
        }
    }

    /** 首次全量完成后自动开启 CDC，失败时保留全量结果。 */
    public void autoEnable(DataSourceTableEntity entity) {
        DataConnectionEntity conn = connection(entity);
        if (conn == null || jdbc.isPlatformDatabase(entity.getDatabaseName())) {
            return;
        }
        if (isEnabled(entity)) {
            return;
        }
        try {
            enable(entity);
            log.info("数据源表 {}.{} 已启用 {}", entity.getDatabaseName(), entity.getTableName(),
                    SyncMode.label(SyncMode.CDC));
        } catch (Exception e) {
            log.info("数据源表 {}.{} 自动启用 CDC 失败: {}", entity.getDatabaseName(), entity.getTableName(),
                    rootMessage(e));
        }
    }

    /* ------------------------------ CDC ------------------------------ */

    private void enableCdc(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        String schema = schema(entity);
        try (Connection c = jdbc.open(conn, entity.getDatabaseName())) {
            if (jdbc.primaryKeyColumns(c, schema, entity.getTableName()).isEmpty()) {
                throw new IllegalStateException("表无主键，SQL Server CDC 要求源表必须有主键");
            }
            if (!jdbc.queryBoolean(c, "SELECT is_cdc_enabled FROM sys.databases WHERE name = DB_NAME()")) {
                jdbc.execute(c, "EXEC sys.sp_cdc_enable_db");
            }
            if (!jdbc.queryBoolean(c,
                    "SELECT is_tracked_by_cdc FROM sys.tables WHERE object_id = OBJECT_ID(?)",
                    jdbc.qualified(schema, entity.getTableName()))) {
                jdbc.execute(c, "EXEC sys.sp_cdc_enable_table @source_schema = N'" + jdbc.safeIdent(schema)
                        + "', @source_name = N'" + jdbc.safeIdent(entity.getTableName())
                        + "', @role_name = NULL, @supports_net_changes = 1");
            }
            String capture = jdbc.queryString(c,
                    "SELECT capture_instance FROM cdc.change_tables WHERE source_object_id = OBJECT_ID(?)",
                    jdbc.qualified(schema, entity.getTableName()));
            if (capture == null || capture.isBlank()) {
                throw new IllegalStateException("无法获取 CDC 捕获实例");
            }
            String fromLsn = jdbc.queryString(c, "SELECT CONVERT(varchar(30), sys.fn_cdc_get_min_lsn(?), 1)", capture);
            entity.setPkField(firstOrNull(jdbc.primaryKeyColumns(c, schema, entity.getTableName())));
            entity.setCdcEnabled(true);
            entity.setCdcCaptureInstance(capture);
            entity.setCdcFromLsn(fromLsn);
            ObjectNode node = state(entity);
            node.put("enabled", true);
            node.put("mode", SyncMode.CDC);
            node.put("intervalSeconds", intervalOf(conn));
            entity.setSyncState(node.toString());
        }
    }

    private int pollCdc(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        if (!Boolean.TRUE.equals(entity.getCdcEnabled())
                || entity.getCdcCaptureInstance() == null || entity.getCdcCaptureInstance().isBlank()) {
            throw new IllegalStateException("CDC 未启用");
        }
        String capture = entity.getCdcCaptureInstance().replaceAll("[^A-Za-z0-9_]", "");
        try (Connection c = jdbc.open(conn, entity.getDatabaseName())) {
            String from = entity.getCdcFromLsn();
            if (from == null || from.isBlank()) {
                from = jdbc.queryString(c, "SELECT CONVERT(varchar(30), sys.fn_cdc_get_min_lsn(?), 1)", capture);
            }
            String to = jdbc.queryString(c, "SELECT CONVERT(varchar(30), sys.fn_cdc_get_max_lsn(), 1)");
            if (from == null || to == null || from.compareToIgnoreCase(to) >= 0) {
                return 0;
            }
            List<Map<String, Object>> upserts = new ArrayList<>();
            List<Map<String, Object>> deletes = new ArrayList<>();
            List<String> columns = new ArrayList<>();
            try {
                readCdcChanges(c, capture, from, to, columns, upserts, deletes);
            } catch (SQLException e) {
                // 日志截断导致起始 LSN 失效时，回退到最小 LSN，避免同步任务永久失败
                String min = jdbc.queryString(c, "SELECT CONVERT(varchar(30), sys.fn_cdc_get_min_lsn(?), 1)", capture);
                if (min != null && !min.isBlank() && !min.equalsIgnoreCase(from)) {
                    entity.setCdcFromLsn(min);
                    log.warn("CDC 起始 LSN 已失效，重置为 {}: {}", min, e.getMessage());
                    return 0;
                }
                throw e;
            }
            String pk = entity.getPkField();
            if (pk == null || pk.isBlank()) {
                pk = jdbc.detectPrimaryKey(c, schema(entity), entity.getTableName());
                entity.setPkField(pk);
            }
            Path path = pklService.resolve(entity.getDatabaseName(), entity.getTableName());
            if (!upserts.isEmpty()) {
                pklService.append(path, columns, upserts, pk);
            }
            if (!deletes.isEmpty() && pk != null && !pk.isBlank()) {
                pklService.remove(path, columns, deletes, pk);
            }
            entity.setCdcFromLsn(to);
            return upserts.size() + deletes.size();
        }
    }

    private void readCdcChanges(Connection c, String capture, String from, String to,
                                List<String> columns, List<Map<String, Object>> upserts,
                                List<Map<String, Object>> deletes) throws Exception {
        String sql = "SELECT * FROM cdc.fn_cdc_get_all_changes_" + capture
                + "(?, ?, N'all update old')";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBytes(1, lsnBytes(from));
            ps.setBytes(2, lsnBytes(to));
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int count = md.getColumnCount();
                for (int i = 1; i <= count; i++) {
                    String label = md.getColumnLabel(i);
                    if (!label.startsWith("__$")) {
                        columns.add(label);
                    }
                }
                while (rs.next()) {
                    int operation = rs.getInt("__$operation");
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (String column : columns) {
                        row.put(column, jdbc.convert(rs.getObject(column)));
                    }
                    if (operation == 1) {
                        deletes.add(row);
                    } else if (operation == 2 || operation == 4) {
                        upserts.add(row);
                    }
                }
            }
        }
    }

    /* ------------------------------ 工具方法 ------------------------------ */

    private Map<String, Object> toRow(JsonNode item) {
        Map<String, Object> row = new LinkedHashMap<>();
        item.fieldNames().forEachRemaining(name -> {
            JsonNode value = item.get(name);
            if (value == null || value.isNull()) {
                row.put(name, null);
            } else if (value.isNumber()) {
                row.put(name, value.decimalValue());
            } else if (value.isBoolean()) {
                row.put(name, value.booleanValue());
            } else {
                row.put(name, value.asText());
            }
        });
        return row;
    }

    /** JSON 中的时间形如 2026-11-30T15:36:13.4856020，统一成全量同步的写法。 */
    private Map<String, Object> normalizeRow(Map<String, Object> row) {
        row.replaceAll((key, value) -> {
            if (value instanceof String text && text.length() > 10 && text.charAt(4) == '-'
                    && text.charAt(7) == '-' && text.charAt(10) == 'T') {
                return text.replaceFirst("T", " ");
            }
            return value;
        });
        return row;
    }

    /** 把 0x 开头的十六进制 LSN 字符串转成二进制参数，供 CDC 表值函数使用。 */
    private byte[] lsnBytes(String lsn) {
        String hex = lsn == null ? "" : lsn.trim();
        if (hex.startsWith("0x") || hex.startsWith("0X")) {
            hex = hex.substring(2);
        }
        if (hex.length() % 2 != 0 || hex.isEmpty()) {
            throw new IllegalArgumentException("非法 LSN: " + lsn);
        }
        byte[] bytes = new byte[hex.length() / 2];
        for (int i = 0; i < bytes.length; i++) {
            bytes[i] = (byte) Integer.parseInt(hex.substring(i * 2, i * 2 + 2), 16);
        }
        return bytes;
    }

    private ObjectNode state(DataSourceTableEntity entity) {
        String raw = entity.getSyncState();
        if (raw == null || raw.isBlank()) {
            return json.createObjectNode();
        }
        try {
            JsonNode node = json.readTree(raw);
            return node instanceof ObjectNode objectNode ? objectNode : json.createObjectNode();
        } catch (Exception e) {
            return json.createObjectNode();
        }
    }

    private ObjectNode child(ObjectNode parent, String name) {
        JsonNode node = parent.get(name);
        if (node instanceof ObjectNode objectNode) {
            return objectNode;
        }
        return parent.putObject(name);
    }

    private DataConnectionEntity connection(DataSourceTableEntity entity) {
        if (entity.getConnectionId() == null || entity.getConnectionId().isBlank()) {
            return null;
        }
        return jdbc.findConnectionOrNull(entity.getConnectionId());
    }

    private String schema(DataSourceTableEntity entity) {
        return entity.getSchemaName() == null || entity.getSchemaName().isBlank() ? "dbo" : entity.getSchemaName();
    }

    private int intervalOf(DataConnectionEntity conn) {
        return parseInt(jdbc.options(conn).get("intervalSeconds"), 15);
    }

    private int parseInt(Object value, int fallback) {
        if (value == null) {
            return fallback;
        }
        try {
            int parsed = Integer.parseInt(String.valueOf(value).trim());
            return parsed > 0 ? parsed : fallback;
        } catch (NumberFormatException e) {
            return fallback;
        }
    }

    private String firstOrNull(List<String> values) {
        return values.isEmpty() ? null : values.get(0);
    }

    private String rootMessage(Throwable error) {
        Throwable current = error;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName() : message;
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
