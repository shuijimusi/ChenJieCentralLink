package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.SyncJobEntity;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.SyncJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 数据源数据同步编排：
 * 1）全量查询源表并落盘为 库名.表名.pkl；
 * 2）增量只走 CDC；
 * 3）增量事件通过内置轻量 MQ（见 LightMqService）异步消费。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SourceSyncService {

    private final JdbcSupport jdbc;
    private final SubscriptionSyncService subscriptionSyncService;
    private final DataSourceTableRepository tableRepository;
    private final SyncJobRepository jobRepository;
    private final PklService pklService;
    private final com.anyvcentrallink.server.repository.DataDictionaryRepository dictionaryRepository;

    @Value("${anyvcentrallink.datasource.full-sync-max-rows:200000}")
    private int fullSyncMaxRows;

    @Value("${anyvcentrallink.datasource.incremental-max-rows:5000}")
    private int incrementalMaxRows;

    /** 首次全量每批行数：越大越快、对源库压力越大。 */
    @Value("${anyvcentrallink.datasource.full-sync-batch-rows:2000}")
    private int fullSyncBatchRows;

    /** 批次之间的停顿（毫秒），给源库留出喘息时间。 */
    @Value("${anyvcentrallink.datasource.full-sync-batch-sleep-ms:200}")
    private long fullSyncBatchSleepMs;

    /** 一张表全量结束后、下一张表开始前的停顿（毫秒）。 */
    @Value("${anyvcentrallink.datasource.full-sync-table-pause-ms:1500}")
    private long fullSyncTablePauseMs;

    /** 全量失败重试次数（从断点续跑）。 */
    @Value("${anyvcentrallink.datasource.full-sync-retry:2}")
    private int fullSyncRetry;

    private final Set<String> running = ConcurrentHashMap.newKeySet();

    /** 手动暂停开关：暂停后当前批次跑完即停，恢复后从断点继续。 */
    private volatile boolean paused = false;

    private final com.fasterxml.jackson.databind.ObjectMapper stateJson =
            new com.fasterxml.jackson.databind.ObjectMapper();

    public void pause() {
        paused = true;
    }

    public void resume() {
        paused = false;
    }

    public boolean isPaused() {
        return paused;
    }

    /** 执行同步任务，jobType = FULL / FULL_AUTO / INCR / SUB。 */
    public int execute(String tableId, String jobType) {
        DataSourceTableEntity entity = tableRepository.findById(tableId).orElse(null);
        if (entity == null) {
            return 0;
        }
        // 查询入口自动触发的全量：已有 pkl 直接复用，不做第二次同表全量
        if ("FULL_AUTO".equalsIgnoreCase(jobType)) {
            if (pklReady(entity)) {
                log.debug("已有 pkl，跳过自动全量 {}.{}", entity.getDatabaseName(), entity.getTableName());
                return 0;
            }
            jobType = "FULL";
        }
        if (!running.add(tableId)) {
            return 0;
        }
        SyncJobEntity job = startJob(tableId, jobType);
        int affected = 0;
        try {
            DataConnectionEntity conn = jdbc.findConnection(entity.getConnectionId());
            boolean fullJob = "FULL".equalsIgnoreCase(jobType);
            // 先开启增量再跑全量：增量从开启时刻开始记录，全量落盘后再把这段时间的变更合并进 pkl，
            // 避免「全量完成到增量开启」之间产生的改动丢失（pkl 按主键覆盖，重复消费不会产生重复行）。
            if (fullJob && !subscriptionSyncService.isEnabled(entity)) {
                try {
                    subscriptionSyncService.enable(entity);
                    log.info("全量前置：已先开启增量 {}", subscriptionSyncService.resolveMode(entity));
                } catch (Exception e) {
                    log.info("全量前置开启增量失败，全量结束后重试: {}", e.getMessage());
                }
            }
            if (fullJob) {
                affected = fullSyncWithRetry(entity, conn);
            } else if (subscriptionSyncService.isEnabled(entity)) {
                affected = subscriptionSyncService.poll(entity);
            } else {
                affected = incrementalByWatermark(entity, conn);
            }
            entity.setSyncStatus("success");
            entity.setLastError(null);
            entity.setLastSyncAt(TimeUtil.now());
            if (affected > 0 || fullJob) {
                entity.setRowCount((int) pklService.meta(pklService.resolve(entity.getDatabaseName(), entity.getTableName())).total());
            }
            if (entity.getRowCount() == 0 && fullJob) {
                entity.setRowCount(affected);
            }
            tableRepository.save(entity);
            // 只记录有变更的全量/增量；0 行轮询心跳不再落库，避免 sync_jobs 无限增长
            finishJob(job, "success", affected, null, fullJob || affected > 0);
            if (fullJob) {
                subscriptionSyncService.autoEnable(entity);
            }
        } catch (Exception e) {
            String error = e.getMessage() == null ? "" : e.getMessage();
            // 订阅表被清理/重建后：自动重建订阅，避免每轮增量都刷同一条错误
            if (error.contains("订阅表不存在") || error.contains("订阅关系不存在")) {
                try {
                    subscriptionSyncService.disable(entity);
                } catch (Exception ignored) {
                    // 订阅已不存在时忽略
                }
                try {
                    subscriptionSyncService.enable(entity);
                    entity.setSyncStatus("success");
                    entity.setLastError(null);
                    log.info("已重建增量订阅 {}", tableId);
                } catch (Exception again) {
                    log.warn("重建增量订阅失败 {}: {}", tableId, again.getMessage());
                    try {
                        subscriptionSyncService.disable(entity);
                    } catch (Exception ignored) {
                        // 关闭订阅失败时保持原状
                    }
                    entity.setSyncStatus("failed");
                    entity.setLastError(truncate(again.getMessage(), 500));
                }
            } else {
                log.error("同步失败 {}: {}", tableId, error);
                entity.setSyncStatus("failed");
                entity.setLastError(truncate(error, 500));
            }
            entity.setUpdatedAt(TimeUtil.now());
            tableRepository.save(entity);
            finishJob(job, "error", affected, error, true);
            return affected;
        } finally {
            running.remove(tableId);
        }
        return affected;
    }

    /**
     * 首次全量：逐批分页读取，边读边写 pkl，不在内存里堆整表，也不长时间占用源库连接。
     * 1）有单列主键时按主键游标翻页（keyset），否则用 OFFSET/FETCH；
     * 2）每批落盘一次（首批 write，后续 append 按主键合并），批间 sleep，支持断点续跑；
     * 3）整表结束或达到行数上限后落「完成」标记，并在下一张表开始前停顿。
     */
    private int fullSyncWithRetry(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        int attempts = Math.max(fullSyncRetry, 0) + 1;
        Exception last = null;
        for (int i = 1; i <= attempts; i++) {
            try {
                return fullSync(entity, conn);
            } catch (Exception e) {
                last = e;
                log.warn("全量同步失败（第 {}/{} 次）{}.{}: {}",
                        i, attempts, entity.getDatabaseName(), entity.getTableName(), e.getMessage());
                if (i < attempts) {
                    sleepMs(Math.min(2000L * i, 10000L));
                }
            }
        }
        throw last;
    }

    private int fullSync(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        String schema = entity.getSchemaName() == null || entity.getSchemaName().isBlank() ? "dbo" : entity.getSchemaName();
        String table = entity.getTableName();
        String from = jdbc.qualified(schema, table);
        String tableKey = entity.getDatabaseName() + "." + table;
        java.nio.file.Path pklPath = pklService.resolveForFolder(
                entity.getDatabaseName(), table, entity.getFolder());
        int batchSize = Math.max(fullSyncBatchRows, 100);

        com.fasterxml.jackson.databind.node.ObjectNode node = readState(entity);
        boolean resumable = tableKey.equals(node.path("full.table").asText(""))
                && !node.path("full.done").asBoolean(true);
        String cursor = resumable ? node.path("full.cursor").asText("") : "";
        int total = resumable ? node.path("full.rows").asInt(0) : 0;
        boolean first = !resumable;
        boolean truncated = false;
        node.put("full.table", tableKey);
        node.put("full.done", false);
        node.put("full.rows", total);
        node.put("full.cursor", cursor);

        List<String> columns = new ArrayList<>();
        try (Connection c = open(conn, entity.getDatabaseName())) {
            if (entity.getPkField() == null || entity.getPkField().isBlank()) {
                entity.setPkField(jdbc.detectPrimaryKey(c, schema, table));
            }
            List<String> pkColumns = jdbc.primaryKeyColumns(c, schema, table);
            String pk = entity.getPkField();
            boolean keyset = pk != null && !pk.isBlank() && pkColumns.size() == 1;
            columns = readColumns(c, from);
            entity.setFieldCount(columns.size());

            long offset = total;
            while (total < fullSyncMaxRows) {
                awaitResume();
                List<Map<String, Object>> rows = new ArrayList<>();
                Object lastKey = null;
                StringBuilder sql = new StringBuilder("SELECT ");
                if (keyset) {
                    sql.append("TOP (").append(batchSize).append(") * FROM ").append(from);
                    if (!cursor.isBlank()) {
                        sql.append(" WHERE ").append(jdbc.quote(pk)).append(" > ?");
                    }
                    sql.append(" ORDER BY ").append(jdbc.quote(pk));
                } else {
                    sql.append("* FROM ").append(from).append(" ORDER BY (SELECT NULL) OFFSET ")
                            .append(offset).append(" ROWS FETCH NEXT ").append(batchSize).append(" ROWS ONLY");
                }
                try (PreparedStatement ps = c.prepareStatement(sql.toString())) {
                    ps.setFetchSize(batchSize);
                    if (keyset && !cursor.isBlank()) {
                        ps.setObject(1, cursorValue(cursor));
                    }
                    try (ResultSet rs = ps.executeQuery()) {
                        ResultSetMetaData md = rs.getMetaData();
                        int count = md.getColumnCount();
                        while (rs.next()) {
                            Map<String, Object> row = new LinkedHashMap<>();
                            for (int i = 1; i <= count; i++) {
                                row.put(md.getColumnLabel(i), jdbc.convert(rs.getObject(i)));
                            }
                            rows.add(row);
                            if (keyset) {
                                lastKey = rs.getObject(pkColumns.get(0));
                            }
                        }
                    }
                }
                if (rows.isEmpty()) {
                    break;
                }
                if (first) {
                    pklService.write(pklPath, columns, rows);
                    first = false;
                } else {
                    pklService.append(pklPath, columns, rows, keyset ? pk : null);
                }
                total += rows.size();
                offset += rows.size();
                if (keyset && lastKey != null) {
                    cursor = String.valueOf(lastKey);
                }
                node.put("full.cursor", keyset ? cursor : "");
                node.put("full.rows", total);
                saveState(entity, node);
                if (rows.size() < batchSize) {
                    break;
                }
                sleepMs(fullSyncBatchSleepMs);
            }
            if (total >= fullSyncMaxRows && !first) {
                truncated = true;
            }
            if (first) {
                // 空表也要落一个空 pkl，避免预览时报文件不存在
                pklService.write(pklPath, columns, new ArrayList<>());
            }
            entity.setWatermark(maxValue(c, entity, entity.getPkField()));
        }
        entity.setPklPath(pklService.relative(pklPath));
        node.put("full.done", true);
        node.put("full.rows", total);
        node.put("full.finishedAt", TimeUtil.now());
        if (truncated) {
            node.put("full.truncated", true);
            log.warn("全量达到行数上限 {}，{} 只同步了前 {} 行", fullSyncMaxRows, tableKey, total);
        }
        saveState(entity, node);
        // 表间休整，避免连续大表把源库 IO 打满
        sleepMs(fullSyncTablePauseMs);
        return total;
    }

    /** 暂停状态下阻塞等待，恢复后继续下一批。 */
    private void awaitResume() {
        while (paused) {
            try {
                Thread.sleep(1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** 取表的列名，不读数据。 */
    private List<String> readColumns(Connection c, String from) throws Exception {
        List<String> columns = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT TOP 0 * FROM " + from);
             ResultSet rs = ps.executeQuery()) {
            ResultSetMetaData md = rs.getMetaData();
            for (int i = 1; i <= md.getColumnCount(); i++) {
                columns.add(md.getColumnLabel(i));
            }
        }
        return columns;
    }

    /** 断点游标从 JSON 里读回来是字符串，数字型主键按数值传递，其它按字符串由数据库隐式转换。 */
    private Object cursorValue(String cursor) {
        try {
            return new BigDecimal(cursor);
        } catch (Exception e) {
            return cursor;
        }
    }

    private void sleepMs(long millis) {
        if (millis <= 0) {
            return;
        }
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    private com.fasterxml.jackson.databind.node.ObjectNode readState(DataSourceTableEntity entity) {
        String raw = entity.getSyncState();
        if (raw != null && !raw.isBlank()) {
            try {
                com.fasterxml.jackson.databind.JsonNode node = stateJson.readTree(raw);
                if (node instanceof com.fasterxml.jackson.databind.node.ObjectNode object) {
                    return object;
                }
            } catch (Exception ignored) {
                // 状态串损坏时按空状态处理
            }
        }
        return stateJson.createObjectNode();
    }

    private void saveState(DataSourceTableEntity entity, com.fasterxml.jackson.databind.node.ObjectNode node) {
        try {
            entity.setSyncState(stateJson.writeValueAsString(node));
        } catch (Exception e) {
            log.debug("保存同步状态失败: {}", e.getMessage());
        }
    }

    /** 兜底增量：无同步配置或订阅未启用时按主键水位追加（不含更新与删除）。 */
    private int incrementalByWatermark(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        if (entity.getPkField() == null || entity.getPkField().isBlank() || entity.getWatermark() == null) {
            return 0;
        }
        String pk = entity.getPkField();
        String schema = entity.getSchemaName() == null || entity.getSchemaName().isBlank() ? "dbo" : entity.getSchemaName();
        String sql = "SELECT TOP (" + incrementalMaxRows + ") * FROM " + jdbc.qualified(schema, entity.getTableName())
                + " WHERE " + jdbc.quote(pk) + " > ? ORDER BY " + jdbc.quote(pk);
        List<String> columns = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        Object watermark = parseWatermark(entity.getWatermark());
        try (Connection c = open(conn, entity.getDatabaseName());
             PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, watermark);
            try (ResultSet rs = ps.executeQuery()) {
                ResultSetMetaData md = rs.getMetaData();
                int count = md.getColumnCount();
                for (int i = 1; i <= count; i++) {
                    columns.add(md.getColumnLabel(i));
                }
                while (rs.next()) {
                    Map<String, Object> row = new LinkedHashMap<>();
                    for (int i = 1; i <= count; i++) {
                        row.put(columns.get(i - 1), jdbc.convert(rs.getObject(i)));
                    }
                    rows.add(row);
                }
            }
        }
        if (rows.isEmpty()) {
            return 0;
        }
        pklService.append(pklService.resolve(entity.getDatabaseName(), entity.getTableName()),
                columns, rows, pk);
        Object last = rows.get(rows.size() - 1).get(pk);
        if (last != null) {
            entity.setWatermark(String.valueOf(last));
        }
        return rows.size();
    }

    public Map<String, Object> preview(String tableId, int limit) {
        DataSourceTableEntity entity = tableRepository.findById(tableId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据源表不存在: " + tableId));
        PklService.PklData data = pklService.read(entity.getDatabaseName(), entity.getTableName(),
                Math.min(Math.max(limit, 1), 500));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("columns", data.columns());
        result.put("rows", data.rows());
        result.put("total", data.total());
        result.put("missing", data.missing());
        // 字段字典别名：传过字典就按字典中文名展示，未传则回退源列名
        Map<String, String> aliases = new LinkedHashMap<>();
        try {
            dictionaryRepository.findByTableIdOrderByFieldNameAsc(tableId).forEach(item -> {
                if (item.getFieldName() != null && item.getChineseName() != null && !item.getChineseName().isBlank()) {
                    aliases.put(item.getFieldName(), item.getChineseName());
                }
            });
        } catch (Exception ignored) {
            // 字典读取失败不影响数据预览
        }
        result.put("aliases", aliases);
        return result;
    }

    public boolean isRunning(String tableId) {
        return running.contains(tableId);
    }

    /** 表中是否已有可用 pkl（文件存在且非空）。 */
    private boolean pklReady(DataSourceTableEntity entity) {
        if (entity.getDatabaseName() == null || entity.getTableName() == null) {
            return false;
        }
        try {
            java.nio.file.Path path = pklService.resolve(entity.getDatabaseName(), entity.getTableName());
            return java.nio.file.Files.exists(path) && java.nio.file.Files.size(path) > 0;
        } catch (Exception e) {
            return false;
        }
    }

    private Connection open(DataConnectionEntity conn, String database) throws Exception {
        return jdbc.open(conn, database);
    }

    private SyncJobEntity startJob(String tableId, String type) {
        SyncJobEntity job = new SyncJobEntity();
        job.setId("job" + System.nanoTime());
        job.setTableId(tableId);
        job.setJobType(type);
        job.setStatus("running");
        job.setStartAt(TimeUtil.now());
        // 先不落库：只有真正产生变更或失败时才保存，避免 0 行轮询刷日志
        return job;
    }

    private void finishJob(SyncJobEntity job, String status, int rows, String message, boolean persist) {
        job.setStatus(status);
        job.setRowsAffected(rows);
        job.setEndAt(TimeUtil.now());
        job.setMessage(truncate(message, 500));
        if (persist) {
            jobRepository.save(job);
        }
    }

    private String maxValue(Connection c, DataSourceTableEntity entity, String pk) {
        if (pk == null || pk.isBlank()) {
            return null;
        }
        String schema = entity.getSchemaName() == null || entity.getSchemaName().isBlank() ? "dbo" : entity.getSchemaName();
        String sql = "SELECT MAX(" + jdbc.quote(pk) + ") FROM " + jdbc.qualified(schema, entity.getTableName());
        try (Statement st = c.createStatement(); ResultSet rs = st.executeQuery(sql)) {
            if (rs.next()) {
                Object value = rs.getObject(1);
                return value == null ? null : String.valueOf(value);
            }
        } catch (Exception e) {
            log.debug("读取水位失败: {}", e.getMessage());
        }
        return null;
    }

    private Object parseWatermark(String watermark) {
        try {
            return new BigDecimal(watermark);
        } catch (Exception e) {
            return watermark;
        }
    }

    private String truncate(String value, int max) {
        if (value == null) {
            return null;
        }
        return value.length() <= max ? value : value.substring(0, max);
    }
}
