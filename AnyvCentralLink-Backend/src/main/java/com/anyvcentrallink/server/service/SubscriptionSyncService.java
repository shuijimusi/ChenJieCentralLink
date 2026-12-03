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

import java.nio.file.Files;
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
 * 增量同步（订阅）能力：
 * 1）CDC：SQL Server 变更数据捕获，按 LSN 拉取；
 * 2）SUB_TRIGGER：源表触发器写入变更订阅表，平台按变更序号消费；
 * 3）SUB_REPLICATION：SQL Server 事务复制把变更投递到副本库，平台订阅副本表的变更。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SubscriptionSyncService {

    private static final String SUB_PREFIX = "_aclink_sub_";
    private static final String TRG_PREFIX = "_aclink_trg_";
    private static final String DEFAULT_REPLICA_DB = "anyvcentrallink_replica";
    private static final String DEFAULT_PUBLICATION = "aclink_pub";
    private static final String SNAPSHOT_DIR = "C:\\ProgramData\\AnyvCentralLink\\repl";

    private final JdbcSupport jdbc;
    private final DataSourceTableRepository tableRepository;
    private final PklService pklService;

    private final ObjectMapper json = new ObjectMapper()
            .enable(DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS);

    /* ------------------------------ 对外入口 ------------------------------ */

    public String resolveMode(DataSourceTableEntity entity) {
        String mode = entity.getSyncMode();
        // 事务复制已下架（spec107）：表上残留的 SUB_REPLICATION 一律按同库触发器执行
        if (SyncMode.SUB_REPLICATION.equalsIgnoreCase(mode)) {
            return SyncMode.SUB_TRIGGER;
        }
        if (isKnownMode(mode)) {
            return mode.toUpperCase();
        }
        DataConnectionEntity conn = connection(entity);
        return conn == null ? SyncMode.CDC : SyncMode.resolve(conn);
    }

    public boolean isEnabled(DataSourceTableEntity entity) {
        String mode = resolveMode(entity);
        if (SyncMode.CDC.equals(mode)) {
            return Boolean.TRUE.equals(entity.getCdcEnabled());
        }
        return state(entity).path("enabled").asBoolean(false);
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

    /** 启用当前表配置的增量方式。 */
    public DataSourceTableEntity enable(DataSourceTableEntity entity) {
        DataConnectionEntity conn = connection(entity);
        if (conn == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "数据连接不存在");
        }
        if (!jdbc.isSqlServer(conn.getType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "增量订阅目前仅支持 SQL Server 类型连接");
        }
        String mode = resolveMode(entity);
        try {
            switch (mode) {
                case SyncMode.SUB_TRIGGER -> enableTrigger(entity, conn);
                case SyncMode.SUB_REPLICATION -> throw new IllegalStateException(
                        "事务复制已停用：平台不再创建副本库与分发库，请改用「订阅发布·触发器」或 CDC");
                default -> enableCdc(entity, conn);
            }
        } catch (Exception e) {
            entity.setLastError(truncate("启用增量同步失败: " + rootMessage(e), 500));
            entity.setUpdatedAt(TimeUtil.now());
            tableRepository.save(entity);
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, entity.getLastError());
        }
        entity.setSyncMode(mode);
        entity.setLastError(null);
        entity.setUpdatedAt(TimeUtil.now());
        return tableRepository.save(entity);
    }

    /** 关闭当前表的增量订阅（已产生的变更对象尽量保留，避免破坏源库）。 */
    public DataSourceTableEntity disable(DataSourceTableEntity entity) {
        DataConnectionEntity conn = connection(entity);
        ObjectNode node = state(entity);
        node.put("enabled", false);
        entity.setSyncState(node.toString());
        entity.setCdcEnabled(false);
        entity.setCdcFromLsn(null);
        entity.setCdcCaptureInstance(null);
        entity.setUpdatedAt(TimeUtil.now());
        if (conn != null) {
            String mode = resolveMode(entity);
            try {
                if (SyncMode.SUB_REPLICATION.equals(mode)) {
                    // 事务复制已下架：不再触碰副本库/分发库，残留对象保留由 DBA 手工清理
                    log.info("事务复制已停用，跳过复制对象清理: {}", entity.getTableName());
                } else if (SyncMode.SUB_TRIGGER.equals(mode)) {
                    dropTrigger(entity, conn);
                }
            } catch (Exception e) {
                log.warn("移除订阅对象失败 {}: {}", entity.getTableName(), e.getMessage());
            }
        }
        return tableRepository.save(entity);
    }

    /** 按当前增量方式拉取一批变更，返回处理行数。 */
    public int poll(DataSourceTableEntity entity) {
        DataConnectionEntity conn = connection(entity);
        if (conn == null) {
            return 0;
        }
        String mode = resolveMode(entity);
        try {
            int affected = switch (mode) {
                case SyncMode.SUB_TRIGGER -> pollTrigger(entity, conn);
                case SyncMode.SUB_REPLICATION -> throw new IllegalStateException(
                        "事务复制已停用：平台不再创建副本库与分发库，请改用「订阅发布·触发器」或 CDC");
                default -> pollCdc(entity, conn);
            };
            ObjectNode node = state(entity);
            node.put("lastPollAt", TimeUtil.now());
            entity.setSyncState(node.toString());
            return affected;
        } catch (Exception e) {
            throw new IllegalStateException(truncate("增量订阅失败: " + rootMessage(e), 400), e);
        }
    }

    /** 首次全量完成后自动开启对应的增量方式，失败时保留全量结果。 */
    public void autoEnable(DataSourceTableEntity entity) {
        DataConnectionEntity conn = connection(entity);
        if (conn == null || jdbc.isPlatformDatabase(entity.getDatabaseName())) {
            return;
        }
        if (isEnabled(entity)) {
            return;
        }
        String mode = resolveMode(entity);
        try {
            enable(entity);
            log.info("数据源表 {}.{} 已启用 {}", entity.getDatabaseName(), entity.getTableName(),
                    SyncMode.label(resolveMode(entity)));
        } catch (Exception e) {
            // 源库未启用 CDC / 当前账号无权限时，自动回退到同库触发器，保证增量能自动开启
            if (SyncMode.CDC.equals(mode)) {
                try {
                    entity.setSyncMode(SyncMode.SUB_TRIGGER);
                    entity.setUpdatedAt(TimeUtil.now());
                    enable(entity);
                    log.info("数据源表 {}.{} 的 CDC 不可用，已自动切换为「{}」",
                            entity.getDatabaseName(), entity.getTableName(), SyncMode.label(SyncMode.SUB_TRIGGER));
                    return;
                } catch (Exception fallback) {
                    log.info("数据源表 {}.{} 自动启用增量失败（CDC 与触发器均不可用）: {}；CDC 原因: {}",
                            entity.getDatabaseName(), entity.getTableName(),
                            rootMessage(fallback), rootMessage(e));
                    return;
                }
            }
            log.info("数据源表 {}.{} 自动启用增量失败: {}", entity.getDatabaseName(), entity.getTableName(), rootMessage(e));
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

    /* --------------------- 订阅发布：触发器变更订阅表 --------------------- */

    private void enableTrigger(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        String schema = schema(entity);
        String table = entity.getTableName();
        try (Connection c = jdbc.open(conn, entity.getDatabaseName())) {
            String pk = resolveKey(entity, c, schema, table, "触发器订阅");
            String logTable = SUB_PREFIX + truncateIdent(table, 100);
            String trigger = TRG_PREFIX + truncateIdent(table, 100);
            createChangeLog(c, schema, logTable);
            String projection = jsonProjection(c, schema, table);
            String sql = "CREATE OR ALTER TRIGGER " + jdbc.qualified(schema, trigger)
                    + " ON " + jdbc.qualified(schema, table) + " AFTER INSERT, UPDATE, DELETE AS\n"
                    + "BEGIN\n"
                    + "    SET NOCOUNT ON;\n"
                    + "    IF EXISTS (SELECT 1 FROM inserted) AND EXISTS (SELECT 1 FROM deleted)\n"
                    + "    BEGIN\n"
                    + "        INSERT INTO " + jdbc.qualified(schema, logTable) + " (op, row_count, rows_json)\n"
                    + "        SELECT 'U', COUNT_BIG(*), (SELECT " + projection + " FROM inserted FOR JSON PATH) FROM inserted;\n"
                    + "    END\n"
                    + "    ELSE IF EXISTS (SELECT 1 FROM inserted)\n"
                    + "    BEGIN\n"
                    + "        INSERT INTO " + jdbc.qualified(schema, logTable) + " (op, row_count, rows_json)\n"
                    + "        SELECT 'I', COUNT_BIG(*), (SELECT " + projection + " FROM inserted FOR JSON PATH) FROM inserted;\n"
                    + "    END\n"
                    + "    ELSE IF EXISTS (SELECT 1 FROM deleted)\n"
                    + "    BEGIN\n"
                    + "        INSERT INTO " + jdbc.qualified(schema, logTable) + " (op, row_count, rows_json)\n"
                    + "        SELECT 'D', COUNT_BIG(*), (SELECT " + jdbc.quote(pk) + " FROM deleted FOR JSON PATH) FROM deleted;\n"
                    + "    END\n"
                    + "END";
            jdbc.execute(c, sql);
            entity.setPkField(pk);
            ObjectNode node = state(entity);
            node.put("enabled", true);
            node.put("mode", SyncMode.SUB_TRIGGER);
            node.put("intervalSeconds", intervalOf(conn));
            ObjectNode triggerNode = child(node, "trigger");
            triggerNode.put("schema", schema);
            triggerNode.put("logTable", logTable);
            triggerNode.put("triggerName", trigger);
            triggerNode.put("cursor", 0L);
            triggerNode.put("retentionDays", retentionDays(conn));
            entity.setSyncState(node.toString());
        }
    }

    private int pollTrigger(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        try (Connection c = jdbc.open(conn, entity.getDatabaseName())) {
            return pollChangeLog(entity, c, "trigger", entity.getPkField());
        }
    }

    private int pollChangeLog(DataSourceTableEntity entity, Connection c, String stateName, String pk) throws Exception {
        ObjectNode node = state(entity);
        ObjectNode cfg = child(node, stateName);
        String schema = cfg.path("schema").asText(schema(entity));
        String logTable = cfg.path("logTable").asText();
        if (logTable.isBlank()) {
            throw new IllegalStateException("变更订阅表不存在，请重新启用增量订阅");
        }
        long cursor = cfg.path("cursor").asLong(0);
        List<Map<String, Object>> upserts = new ArrayList<>();
        List<Map<String, Object>> deletes = new ArrayList<>();
        List<String> columns = new ArrayList<>();
        long maxSeq = cursor;
        int statements = 0;
        String sql = "SELECT TOP (?) seq, op, rows_json FROM " + jdbc.qualified(schema, logTable)
                + " WHERE seq > ? ORDER BY seq";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, 2000);
            ps.setLong(2, cursor);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    maxSeq = rs.getLong(1);
                    String op = rs.getString(2);
                    String payload = rs.getString(3);
                    statements++;
                    if (payload == null || payload.isBlank()) {
                        continue;
                    }
                    JsonNode array = json.readTree(payload);
                    if (!array.isArray()) {
                        continue;
                    }
                    for (JsonNode item : array) {
                        Map<String, Object> row = toRow(item);
                        if ("D".equals(op)) {
                            deletes.add(row);
                        } else {
                            upserts.add(normalizeRow(row));
                        }
                    }
                }
            }
        }
        Path path = pklService.resolve(entity.getDatabaseName(), entity.getTableName());
        if (pk == null || pk.isBlank()) {
            pk = entity.getPkField();
        }
        if (!upserts.isEmpty()) {
            List<String> rowColumns = new ArrayList<>(upserts.get(0).keySet());
            columns.addAll(rowColumns);
            pklService.append(path, columns, upserts, pk);
        }
        if (!deletes.isEmpty() && pk != null && !pk.isBlank()) {
            pklService.remove(path, columns.isEmpty() ? new ArrayList<>(deletes.get(0).keySet()) : columns, deletes, pk);
        }
        if (maxSeq > cursor) {
            cfg.put("cursor", maxSeq);
            entity.setSyncState(node.toString());
            purgeChangeLog(c, schema, logTable, maxSeq, cfg.path("retentionDays").asInt(7));
        }
        return statements;
    }

    private void purgeChangeLog(Connection c, String schema, String logTable, long cursor, int retentionDays) {
        String sql = "DELETE FROM " + jdbc.qualified(schema, logTable)
                + " WHERE seq <= ? AND created_at < DATEADD(DAY, -" + Math.max(retentionDays, 1) + ", SYSUTCDATETIME())";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, cursor);
            ps.executeUpdate();
        } catch (Exception e) {
            log.debug("清理变更订阅表失败 {}: {}", logTable, e.getMessage());
        }
    }

    /* --------------------- 订阅发布：原生事务复制（已下架，spec107） ---------------------
     * 本平台不需要从库：不再创建副本库、分发库、发布与推送订阅，入口处已统一回落为同库触发器。
     * 以下实现仅保留备查，正常流程不会调用。 */

    private void enableReplication(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        Map<String, Object> options = jdbc.options(conn);
        String sourceDb = entity.getDatabaseName();
        String schema = schema(entity);
        String table = entity.getTableName();
        String replicaDb = text(options.get("replicaDatabase"), DEFAULT_REPLICA_DB);
        String publication = text(options.get("publicationName"), DEFAULT_PUBLICATION + "_" + shortName(sourceDb));
        String distributionDb = text(options.get("distributionDatabase"), "distribution");

        try (Connection c = jdbc.open(conn, sourceDb)) {
            String pk = resolveKey(entity, c, schema, table, "事务复制订阅");
            String server = jdbc.queryString(c, "SELECT CAST(SERVERPROPERTY('ServerName') AS nvarchar(128))");

            // 1) 分发服务器 + 分发库（不存在则自动创建）
            distributionDb = ensureDistributor(c, distributionDb);
            try {
                jdbc.execute(c, "EXEC master.dbo.sp_replicationdboption @dbname = N'" + jdbc.safeIdent(sourceDb)
                        + "', @optname = N'publish', @value = N'true'");
            } catch (Exception e) {
                log.info("启用发布选项跳过: {}", rootMessage(e));
            }

            // 2) 副本库 + 副本表 + 初始数据（结构按源表自动生成）
            ensureDatabase(c, replicaDb);
            String replicaTable = table;
            ensureReplicaTable(c, sourceDb, schema, table, replicaDb, replicaTable, pk);
            seedReplica(c, sourceDb, schema, table, replicaDb, replicaTable);
            entity.setPkField(pk);

            // 3) 发布 + 项目 + 推送订阅（此处不启动代理，先挂好触发器再开始投递，避免漏记变更）
            ensurePublication(c, distributionDb, publication, schema, table, replicaTable);
            ensureSubscription(c, distributionDb, publication, table, server, replicaDb);

            // 4) 副本表触发器：把复制进来的增删改写入副本库变更表，供平台增量消费
            String logTable = SUB_PREFIX + truncateIdent(table, 100);
            String trigger = TRG_PREFIX + truncateIdent(table, 100);
            try (Connection replica = jdbc.open(conn, replicaDb)) {
                createChangeLog(replica, schema, logTable);
                String projection = jsonProjection(replica, schema, replicaTable);
                jdbc.execute(replica, "CREATE OR ALTER TRIGGER " + jdbc.qualified(schema, trigger)
                        + " ON " + jdbc.qualified(schema, replicaTable) + " AFTER INSERT, UPDATE, DELETE AS\n"
                        + "BEGIN\n"
                        + "    SET NOCOUNT ON;\n"
                        + "    IF EXISTS (SELECT 1 FROM inserted) AND EXISTS (SELECT 1 FROM deleted)\n"
                        + "        INSERT INTO " + jdbc.qualified(schema, logTable) + " (op, row_count, rows_json)\n"
                        + "        SELECT 'U', COUNT_BIG(*), (SELECT " + projection + " FROM inserted FOR JSON PATH) FROM inserted;\n"
                        + "    ELSE IF EXISTS (SELECT 1 FROM inserted)\n"
                        + "        INSERT INTO " + jdbc.qualified(schema, logTable) + " (op, row_count, rows_json)\n"
                        + "        SELECT 'I', COUNT_BIG(*), (SELECT " + projection + " FROM inserted FOR JSON PATH) FROM inserted;\n"
                        + "    ELSE IF EXISTS (SELECT 1 FROM deleted)\n"
                        + "        INSERT INTO " + jdbc.qualified(schema, logTable) + " (op, row_count, rows_json)\n"
                        + "        SELECT 'D', COUNT_BIG(*), (SELECT " + jdbc.quote(pk) + " FROM deleted FOR JSON PATH) FROM deleted;\n"
                        + "END");
            }

            // 5) 触发器就绪后再启动分发代理
            startDistributionJobs(c, publication);

            ObjectNode node = state(entity);
            node.put("enabled", true);
            node.put("mode", SyncMode.SUB_REPLICATION);
            node.put("intervalSeconds", intervalOf(conn));
            ObjectNode rep = child(node, "replication");
            rep.put("publication", publication);
            rep.put("article", table);
            rep.put("sourceDatabase", sourceDb);
            rep.put("replicaDatabase", replicaDb);
            rep.put("distributionDatabase", distributionDb);
            rep.put("schema", schema);
            rep.put("logTable", logTable);
            rep.put("triggerName", trigger);
            rep.put("cursor", 0L);
            rep.put("retentionDays", retentionDays(conn));
            entity.setSyncState(node.toString());
        } catch (Exception e) {
            throw new IllegalStateException("启用事务复制失败：" + rootMessage(e)
                    + "。事务复制需要源库账号具备 sysadmin 权限、SQL Server 已安装复制组件、SQLServerAgent 服务已启动；"
                    + "副本库与分发库由系统自动创建，无需手工操作", e);
        }
    }

    private void dropTrigger(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        ObjectNode cfg = child(state(entity), "trigger");
        String schema = cfg.path("schema").asText(schema(entity));
        String trigger = cfg.path("triggerName").asText("");
        if (trigger.isBlank()) {
            return;
        }
        try (Connection c = jdbc.open(conn, entity.getDatabaseName())) {
            jdbc.execute(c, "IF OBJECT_ID(N'" + escapeLiteral(schema) + "." + escapeLiteral(trigger)
                    + "', N'TR') IS NOT NULL DROP TRIGGER " + jdbc.qualified(schema, trigger));
        }
    }

    private int pollReplication(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        ObjectNode node = state(entity);
        String replicaDb = child(node, "replication").path("replicaDatabase").asText(DEFAULT_REPLICA_DB);
        try (Connection c = jdbc.open(conn, replicaDb)) {
            return pollChangeLog(entity, c, "replication", entity.getPkField());
        }
    }

    /**
     * 自动完成分发服务器 + 分发库。返回实际生效的分发库名：
     * 服务器已注册分发时沿用已有分发库，避免和别的发布冲突。
     */
    private String ensureDistributor(Connection c, String requestedDistributionDb) throws Exception {
        String server = jdbc.queryString(c, "SELECT CAST(SERVERPROPERTY('ServerName') AS nvarchar(128))");
        String isDistributor = jdbc.queryString(c,
                "SELECT CONVERT(varchar(2), is_distributor) FROM sys.servers WHERE server_id = 0");
        String configuredDb = jdbc.queryString(c,
                "SELECT distribution_db FROM sys.servers WHERE server_id = 0");
        if ("1".equals(isDistributor)) {
            if (configuredDb != null && !configuredDb.isBlank()) {
                return configuredDb;
            }
            return requestedDistributionDb;
        }

        jdbc.execute(c, "EXEC master.dbo.sp_adddistributor @distributor = N'" + jdbc.safeIdent(server) + "'");
        boolean distributionExists = jdbc.queryString(c,
                "SELECT name FROM sys.databases WHERE name = ?", requestedDistributionDb) != null;
        if (!distributionExists) {
            jdbc.execute(c, "EXEC master.dbo.sp_adddistributiondb @database = N'"
                    + jdbc.safeIdent(requestedDistributionDb) + "', @security_mode = 1");
        } else {
            log.info("分发库 {} 已存在，直接注册发布服务器", requestedDistributionDb);
        }

        String workingDirectory = ensureSnapshotDirectory();
        String publisherSql = "EXEC master.dbo.sp_adddistpublisher @publisher = N'" + jdbc.safeIdent(server)
                + "', @distribution_db = N'" + jdbc.safeIdent(requestedDistributionDb)
                + "', @security_mode = 1, @trusted = N'false', @publisher_type = N'MSSQLSERVER'";
        if (workingDirectory != null) {
            publisherSql += ", @working_directory = N'" + workingDirectory.replace("'", "''") + "'";
        }
        try {
            jdbc.execute(c, publisherSql);
        } catch (Exception e) {
            // 发布服务器已注册时 SQL Server 会报重复，直接继续
            log.info("注册发布服务器跳过: {}", rootMessage(e));
        }
        return requestedDistributionDb;
    }

    /** 复制快照工作目录：自动创建，失败时退回 SQL Server 默认目录。 */
    private String ensureSnapshotDirectory() {
        try {
            Path dir = Path.of(SNAPSHOT_DIR);
            Files.createDirectories(dir);
            return dir.toString();
        } catch (Exception e) {
            log.info("创建复制快照目录失败，使用默认工作目录: {}", e.getMessage());
            return null;
        }
    }

    private void ensureDatabase(Connection c, String database) throws Exception {
        if (jdbc.queryString(c, "SELECT name FROM sys.databases WHERE name = ?", database) == null) {
            jdbc.execute(c, "CREATE DATABASE " + jdbc.quote(database));
        }
    }

    private void ensureReplicaTable(Connection c, String sourceDb, String schema, String table,
                                    String replicaDb, String replicaTable, String pk) throws Exception {
        String source = jdbc.qualified(sourceDb, schema) + "." + jdbc.quote(table);
        String target = jdbc.qualified(replicaDb, schema) + "." + jdbc.quote(replicaTable);
        boolean exists = jdbc.queryString(c,
                "SELECT 1 FROM [" + jdbc.safeIdent(replicaDb) + "].sys.tables t"
                        + " JOIN [" + jdbc.safeIdent(replicaDb) + "].sys.schemas s ON s.schema_id = t.schema_id"
                        + " WHERE s.name = ? AND t.name = ?", schema, replicaTable) != null;
        if (exists) {
            return;
        }
        List<JdbcSupport.ColumnInfo> columns = jdbc.columns(c, schema, table);
        if (columns.isEmpty()) {
            throw new IllegalStateException("读取源表结构失败: " + schema + "." + table);
        }
        List<String> definitions = new ArrayList<>();
        List<String> insertColumns = new ArrayList<>();
        for (JdbcSupport.ColumnInfo column : columns) {
            if (column.computed()) {
                continue;
            }
            // 副本表只作为落地点，不保留标识属性，避免分发代理写入时被标识列限制
            String definition = jdbc.quote(column.name()) + " " + renderType(column)
                    + (column.nullable() ? " NULL" : " NOT NULL");
            definitions.add(definition);
            insertColumns.add(jdbc.quote(column.name()));
        }
        definitions.add("CONSTRAINT " + jdbc.quote("PK_" + truncateIdent(replicaTable, 100))
                + " PRIMARY KEY CLUSTERED (" + jdbc.quote(pk) + " ASC)");
        jdbc.execute(c, "CREATE TABLE " + target + " (\n    " + String.join(",\n    ", definitions) + "\n)");
    }

    private void seedReplica(Connection c, String sourceDb, String schema, String table,
                             String replicaDb, String replicaTable) throws Exception {
        String source = jdbc.qualified(sourceDb, schema) + "." + jdbc.quote(table);
        String target = jdbc.qualified(replicaDb, schema) + "." + jdbc.quote(replicaTable);
        List<JdbcSupport.ColumnInfo> columns = jdbc.columns(c, schema, table);
        if (columns.isEmpty()) {
            throw new IllegalStateException("读取源表结构失败: " + schema + "." + table);
        }
        List<String> names = new ArrayList<>();
        for (JdbcSupport.ColumnInfo column : columns) {
            if (column.computed()) {
                continue;
            }
            names.add(jdbc.quote(column.name()));
        }
        String columnList = String.join(", ", names);
        jdbc.execute(c, "TRUNCATE TABLE " + target);
        jdbc.execute(c, "INSERT INTO " + target + " (" + columnList + ") SELECT " + columnList + " FROM " + source);
    }

    private void ensurePublication(Connection c, String distributionDb, String publication,
                                   String schema, String table, String article) throws Exception {
        String dist = distributionTable(distributionDb, "MSpublications");
        String publicationId = jdbc.queryString(c, "SELECT CONVERT(varchar(20), publication_id) FROM " + dist
                + " WHERE publisher_db = DB_NAME() AND publication = ?", publication);
        if (publicationId == null) {
            try {
                jdbc.execute(c, "EXEC sys.sp_addpublication @publication = N'" + jdbc.safeIdent(publication)
                        + "', @status = N'active', @repl_freq = N'continuous', @allow_push = N'true',"
                        + " @allow_pull = N'false', @allow_anonymous = N'false', @independent_agent = N'true',"
                        + " @immediate_sync = N'false', @description = N'AnyvCentralLink 订阅发布'");
            } catch (Exception e) {
                log.info("创建发布跳过: {}", rootMessage(e));
            }
            publicationId = jdbc.queryString(c, "SELECT CONVERT(varchar(20), publication_id) FROM " + dist
                    + " WHERE publisher_db = DB_NAME() AND publication = ?", publication);
        }
        if (publicationId == null) {
            throw new IllegalStateException("创建发布失败: " + publication);
        }
        String articleId = jdbc.queryString(c, "SELECT CONVERT(varchar(20), article_id) FROM "
                        + distributionTable(distributionDb, "MSarticles") + " WHERE publication_id = ? AND article = ?",
                Integer.parseInt(publicationId), article);
        if (articleId == null) {
            jdbc.execute(c, "EXEC sys.sp_addarticle @publication = N'" + jdbc.safeIdent(publication)
                    + "', @article = N'" + jdbc.safeIdent(article)
                    + "', @source_owner = N'" + jdbc.safeIdent(schema)
                    + "', @source_object = N'" + jdbc.safeIdent(table)
                    + "', @type = N'logbased', @destination_owner = N'" + jdbc.safeIdent(schema)
                    + "', @destination_table = N'" + jdbc.safeIdent(article)
                    + "', @pre_creation_cmd = N'none', @status = 16");
        }
    }

    private void ensureSubscription(Connection c, String distributionDb, String publication,
                                    String article, String server, String replicaDb) throws Exception {
        String distPublications = distributionTable(distributionDb, "MSpublications");
        String publicationId = jdbc.queryString(c, "SELECT CONVERT(varchar(20), publication_id) FROM " + distPublications
                + " WHERE publisher_db = DB_NAME() AND publication = ?", publication);
        String articleId = publicationId == null ? null
                : jdbc.queryString(c, "SELECT CONVERT(varchar(20), article_id) FROM "
                        + distributionTable(distributionDb, "MSarticles") + " WHERE publication_id = ? AND article = ?",
                Integer.parseInt(publicationId), article);
        if (publicationId == null || articleId == null) {
            throw new IllegalStateException("发布或项目尚未创建，无法订阅");
        }
        String exists = jdbc.queryString(c, "SELECT CONVERT(varchar(20), article_id) FROM "
                        + distributionTable(distributionDb, "MSsubscriptions")
                        + " WHERE publication_id = ? AND article_id = ? AND subscriber_db = ?",
                Integer.parseInt(publicationId), Integer.parseInt(articleId), replicaDb);
        if (exists != null) {
            return;
        }
        jdbc.execute(c, "EXEC sys.sp_addsubscription @publication = N'" + jdbc.safeIdent(publication)
                + "', @article = N'" + jdbc.safeIdent(article)
                + "', @subscriber = N'" + jdbc.safeIdent(server)
                + "', @destination_db = N'" + jdbc.safeIdent(replicaDb)
                + "', @subscription_type = N'push', @sync_type = N'replication support only'"
                + ", @update_mode = N'read only', @status = N'active'");
        jdbc.execute(c, "EXEC sys.sp_addpushsubscription_agent @publication = N'" + jdbc.safeIdent(publication)
                + "', @article = N'" + jdbc.safeIdent(article)
                + "', @subscriber = N'" + jdbc.safeIdent(server)
                + "', @subscriber_db = N'" + jdbc.safeIdent(replicaDb)
                + "', @job_login = NULL, @job_password = NULL, @subscriber_security_mode = 1"
                + ", @frequency_type = 4, @frequency_interval = 1, @frequency_subday = 4"
                + ", @frequency_subday_interval = 5, @active_start_time_of_day = 0"
                + ", @active_end_time_of_day = 235959, @enabled_for_syncmgr = N'false'");
    }

    private String distributionTable(String distributionDb, String table) {
        return jdbc.quote(distributionDb) + "." + jdbc.quote("dbo") + "." + jdbc.quote(table);
    }

    private void startDistributionJobs(Connection c, String publication) {
        List<String> jobs = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM msdb.dbo.sysjobs WHERE name LIKE ?")) {
            ps.setString(1, "%" + publication + "%");
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    jobs.add(rs.getString(1));
                }
            }
        } catch (Exception e) {
            log.debug("读取分发作业失败: {}", e.getMessage());
            return;
        }
        if (jobs.isEmpty()) {
            throw new IllegalStateException("未找到发布 " + publication + " 的分发代理作业，事务复制无法投递");
        }
        for (String job : jobs) {
            try (PreparedStatement ps = c.prepareStatement("EXEC msdb.dbo.sp_start_job @job_name = ?")) {
                ps.setString(1, job);
                ps.execute();
            } catch (Exception e) {
                String message = e.getMessage() == null ? "" : e.getMessage();
                if (message.contains("SQLServerAgent") || message.contains("not currently running")
                        || message.contains("未运行")) {
                    throw new IllegalStateException("分发代理作业启动失败：SQLServerAgent 服务未运行，请先启动 SQL Server 代理");
                }
                log.info("启动分发作业 {} 失败（可稍后由 SQL Agent 自动调度）: {}", job, e.getMessage());
            }
        }
    }

    private void dropReplication(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        ObjectNode node = state(entity);
        ObjectNode cfg = child(node, "replication");
        String publication = cfg.path("publication").asText("");
        String article = cfg.path("article").asText("");
        String replicaDb = cfg.path("replicaDatabase").asText(DEFAULT_REPLICA_DB);
        if (publication.isBlank() || article.isBlank()) {
            return;
        }
        try (Connection c = jdbc.open(conn, entity.getDatabaseName())) {
            String server = jdbc.queryString(c, "SELECT CAST(SERVERPROPERTY('ServerName') AS nvarchar(128))");
            try {
                jdbc.execute(c, "EXEC sys.sp_dropsubscription @publication = N'" + jdbc.safeIdent(publication)
                        + "', @article = N'" + jdbc.safeIdent(article)
                        + "', @subscriber = N'" + jdbc.safeIdent(server)
                        + "', @destination_db = N'" + jdbc.safeIdent(replicaDb) + "'");
            } catch (Exception e) {
                log.debug("移除复制订阅失败: {}", e.getMessage());
            }
            try {
                jdbc.execute(c, "EXEC sys.sp_droparticle @publication = N'" + jdbc.safeIdent(publication)
                        + "', @article = N'" + jdbc.safeIdent(article) + "', @force_invalidate_snapshot = 1");
                jdbc.execute(c, "EXEC sys.sp_droppublication @publication = N'" + jdbc.safeIdent(publication) + "'");
            } catch (Exception e) {
                log.debug("移除复制发布失败: {}", e.getMessage());
            }
        }
    }

    /* ------------------------------ 工具方法 ------------------------------ */

    private void createChangeLog(Connection c, String schema, String logTable) throws Exception {
        String pkName = "PK_" + truncateIdent(logTable, 110);
        String dfName = "DF_" + truncateIdent(logTable, 110) + "_at";
        String sql = "IF OBJECT_ID(N'" + escapeLiteral(schema) + "." + escapeLiteral(logTable) + "', N'U') IS NULL\n"
                + "BEGIN\n"
                + "    CREATE TABLE " + jdbc.qualified(schema, logTable) + " (\n"
                + "        seq BIGINT IDENTITY(1,1) NOT NULL CONSTRAINT " + jdbc.quote(pkName) + " PRIMARY KEY,\n"
                + "        op CHAR(1) NOT NULL,\n"
                + "        row_count INT NULL,\n"
                + "        rows_json NVARCHAR(MAX) NULL,\n"
                + "        created_at DATETIME2(3) NOT NULL CONSTRAINT " + jdbc.quote(dfName) + " DEFAULT SYSUTCDATETIME()\n"
                + "    )\n"
                + "END";
        jdbc.execute(c, sql);
    }

    private String jsonProjection(Connection c, String schema, String table) throws Exception {
        List<JdbcSupport.ColumnInfo> columns = jdbc.columns(c, schema, table);
        List<String> parts = new ArrayList<>();
        for (JdbcSupport.ColumnInfo column : columns) {
            String type = column.type() == null ? "" : column.type().toLowerCase();
            String name = jdbc.quote(column.name());
            switch (type) {
                case "text", "ntext", "xml" -> parts.add("CONVERT(NVARCHAR(MAX), " + name + ") AS " + name);
                case "image" -> parts.add("CONVERT(VARBINARY(MAX), " + name + ") AS " + name);
                case "timestamp", "rowversion" -> parts.add("CONVERT(BINARY(8), " + name + ") AS " + name);
                default -> parts.add(name);
            }
        }
        return parts.isEmpty() ? "*" : String.join(", ", parts);
    }

    private String resolveKey(DataSourceTableEntity entity, Connection c, String schema, String table, String modeName) {
        String pk = entity.getPkField();
        if (pk == null || pk.isBlank()) {
            pk = jdbc.detectPrimaryKey(c, schema, table);
        }
        if (pk == null || pk.isBlank()) {
            throw new IllegalStateException("表无主键，" + modeName + "需要主键或已配置的唯一列");
        }
        return pk;
    }

    private String renderType(JdbcSupport.ColumnInfo column) {
        String type = column.type() == null ? "nvarchar" : column.type().toLowerCase();
        int length = column.maxLength();
        return switch (type) {
            case "nvarchar", "nchar" -> length == -1 ? type + "(MAX)" : type + "(" + (length / 2) + ")";
            case "varchar", "char", "binary", "varbinary" -> length == -1 ? type + "(MAX)" : type + "(" + length + ")";
            case "decimal", "numeric" -> type + "(" + column.precision() + "," + column.scale() + ")";
            case "datetime2", "datetimeoffset", "time" -> type + "(" + Math.max(column.scale(), 0) + ")";
            default -> type;
        };
    }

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

    /** 触发器 JSON 中的时间形如 2026-11-30T15:36:13.4856020，统一成全量同步的写法。 */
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

    private int retentionDays(DataConnectionEntity conn) {
        return parseInt(jdbc.options(conn).get("retentionDays"), 7);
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

    private String text(Object value, String fallback) {
        if (value == null) {
            return fallback;
        }
        String text = String.valueOf(value).trim();
        return text.isBlank() ? fallback : text;
    }

    private String truncateIdent(String value, int max) {
        if (value == null) {
            return "";
        }
        return value.length() <= max ? value : value.substring(0, max);
    }

    private String shortName(String database) {
        String value = database == null ? "db" : database.replaceAll("[^A-Za-z0-9_]", "_");
        return truncateIdent(value, 60);
    }

    private String escapeLiteral(String value) {
        return value == null ? "" : value.replace("'", "''");
    }

    private String firstOrNull(List<String> values) {
        return values.isEmpty() ? null : values.get(0);
    }

    private boolean isKnownMode(String mode) {
        if (mode == null) {
            return false;
        }
        String value = mode.toUpperCase();
        return SyncMode.CDC.equals(value) || SyncMode.isSubscription(value);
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
