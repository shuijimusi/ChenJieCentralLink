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
 * 2）增量按连接上配置的同步方式执行：CDC 或订阅发布（触发器 / 事务复制）；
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

    private final Set<String> running = ConcurrentHashMap.newKeySet();

    /** 执行同步任务，jobType = FULL / INCR / SUB。 */
    public int execute(String tableId, String jobType) {
        DataSourceTableEntity entity = tableRepository.findById(tableId).orElse(null);
        if (entity == null) {
            return 0;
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
                affected = fullSync(entity, conn);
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
            finishJob(job, "success", affected, null);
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
            finishJob(job, "failed", affected, error);
            return affected;
        } finally {
            running.remove(tableId);
        }
        return affected;
    }

    private int fullSync(DataSourceTableEntity entity, DataConnectionEntity conn) throws Exception {
        String schema = entity.getSchemaName() == null || entity.getSchemaName().isBlank() ? "dbo" : entity.getSchemaName();
        String sql = "SELECT * FROM " + jdbc.qualified(schema, entity.getTableName());
        List<String> columns = new ArrayList<>();
        List<Map<String, Object>> rows = new ArrayList<>();
        try (Connection c = open(conn, entity.getDatabaseName())) {
            if (entity.getPkField() == null || entity.getPkField().isBlank()) {
                entity.setPkField(jdbc.detectPrimaryKey(c, schema, entity.getTableName()));
            }
            try (PreparedStatement ps = c.prepareStatement(sql, ResultSet.TYPE_FORWARD_ONLY, ResultSet.CONCUR_READ_ONLY)) {
                ps.setFetchSize(500);
                try (ResultSet rs = ps.executeQuery()) {
                    ResultSetMetaData md = rs.getMetaData();
                    int count = md.getColumnCount();
                    for (int i = 1; i <= count; i++) {
                        columns.add(md.getColumnLabel(i));
                    }
                    while (rs.next() && rows.size() < fullSyncMaxRows) {
                        Map<String, Object> row = new LinkedHashMap<>();
                        for (int i = 1; i <= count; i++) {
                            row.put(columns.get(i - 1), jdbc.convert(rs.getObject(i)));
                        }
                        rows.add(row);
                    }
                    entity.setFieldCount(count);
                }
            }
            java.nio.file.Path pklPath = pklService.resolveForFolder(
                    entity.getDatabaseName(), entity.getTableName(), entity.getFolder());
            pklService.write(pklPath, columns, rows);
            entity.setPklPath(pklService.relative(pklPath));
            entity.setWatermark(maxValue(c, entity, entity.getPkField()));
        }
        return rows.size();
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
        return jobRepository.save(job);
    }

    private void finishJob(SyncJobEntity job, String status, int rows, String message) {
        job.setStatus(status);
        job.setRowsAffected(rows);
        job.setEndAt(TimeUtil.now());
        job.setMessage(truncate(message, 500));
        jobRepository.save(job);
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
