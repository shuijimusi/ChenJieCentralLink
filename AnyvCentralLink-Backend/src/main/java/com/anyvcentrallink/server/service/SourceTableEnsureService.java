package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.SyncMode;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 源表「按需就绪」：应用 / MCP / 企业数据 SQL 三个查询入口只要用到某张业务表，
 * 就自动把它接入数据源数据（首次全量），之后由数据源数据既有增量机制持续同步。
 * <p>
 * 已有 pkl 的表直接复用，不重复做同表全量；首次全量走优先队列插队执行。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SourceTableEnsureService {

    private final DataSourceTableRepository tableRepository;
    private final DataConnectionRepository connectionRepository;
    private final JdbcSupport jdbc;
    private final PklService pklService;
    private final LightMqService lightMq;
    private final KingdeeSyncService kingdeeSyncService;
    private final KingdeeCatalogService kingdeeCatalogService;

    /** 查询入口等待首次全量的最长时间，超时后按「暂无数据」返回，数据随后补齐。 */
    @Value("${anyvcentrallink.datasource.ensure-wait-ms:15000}")
    private long ensureWaitMs;

    public record EnsureResult(boolean ready, boolean autoJoined, boolean syncing,
                               String database, String table, String tableId, String message) {

        public boolean missing() {
            return !ready;
        }
    }

    /** 按库名 + 表名保证源表已接入且 pkl 可用。 */
    public EnsureResult ensure(String database, String table) {
        String db = database == null ? "" : database.trim();
        String tb = table == null ? "" : table.trim();
        if (db.isEmpty() || tb.isEmpty()) {
            return new EnsureResult(false, false, false, db, tb, null, "数据库名或表名不能为空");
        }
        DataConnectionEntity conn = connectionByDatabase(db);
        if (conn == null) {
            return new EnsureResult(false, false, false, db, tb, null,
                    "数据库「" + db + "」没有对应的数据库连接，无法自动同步");
        }
        return ensure(conn, db, null, tb);
    }

    /** 按连接 + 库 + 表保证源表已接入且 pkl 可用。 */
    public EnsureResult ensure(DataConnectionEntity conn, String database, String schema, String table) {
        String db = database == null || database.isBlank() ? effectiveDatabase(conn) : database.trim();
        String tb = table == null ? "" : table.trim();
        String schemaName = schema == null || schema.isBlank() ? "dbo" : schema.trim();
        if (tb.isEmpty()) {
            return new EnsureResult(false, false, false, db, tb, null, "表名不能为空");
        }
        if (jdbc.isKingdee(conn)) {
            KingdeeSyncService.EnsureOutcome outcome = kingdeeSyncService.ensureForm(conn, db, tb);
            return new EnsureResult(outcome.ready(), outcome.autoJoined(), !outcome.ready(),
                    db, tb, outcome.tableId(), outcome.message());
        }
        if (!jdbc.isBusinessTable(conn, schemaName, tb)) {
            return new EnsureResult(false, false, false, db, tb, null,
                    "表「" + tb + "」不是业务表（视图/系统表/权限表不参与自动同步）");
        }
        DataSourceTableEntity existing = findExisting(conn.getId(), db, tb);
        boolean autoJoined = false;
        DataSourceTableEntity entity = existing;
        if (entity == null) {
            entity = createRecord(conn, db, schemaName, tb);
            autoJoined = true;
            log.info("查询入口自动接入源表 {}.{}（连接 {}），首次全量已插队", db, tb, conn.getName());
        }
        Path pkl = pklService.resolve(db, entity.getTableName());
        if (Files.exists(pkl)) {
            return new EnsureResult(true, autoJoined, false, db, entity.getTableName(), entity.getId(),
                    autoJoined ? "已自动接入并复用已有 pkl 数据" : "已接入，直接复用已有 pkl 数据");
        }
        // 首次全量前先开启增量订阅，避免全量期间产生的变更丢失
        if (autoJoined) {
            try {
                lightMq.publishPriority(entity.getId(), "FULL_AUTO");
            } catch (Exception e) {
                log.warn("首次全量入队失败 {}.{}: {}", db, tb, e.getMessage());
            }
        } else if (!"running".equalsIgnoreCase(entity.getSyncStatus())) {
            entity.setSyncStatus("pending");
            entity.setUpdatedAt(TimeUtil.now());
            tableRepository.save(entity);
            lightMq.publishPriority(entity.getId(), "FULL_AUTO");
        }
        boolean ready = awaitPkl(pkl);
        return new EnsureResult(ready, autoJoined, !ready, db, entity.getTableName(), entity.getId(),
                ready ? "首次全量已完成，数据可用" : "首次全量已插队执行，数据稍后可查");
    }

    /** 表是否已有可用 pkl（不触发任何同步）。 */
    public boolean hasPkl(String database, String table) {
        return Files.exists(pklService.resolve(database, table));
    }

    private DataSourceTableEntity findExisting(String connectionId, String database, String table) {
        for (DataSourceTableEntity item : tableRepository.findByConnectionId(connectionId)) {
            if (item.getTableName() == null || !item.getTableName().equalsIgnoreCase(table)) {
                continue;
            }
            if (item.getDatabaseName() != null && !item.getDatabaseName().equalsIgnoreCase(database)) {
                continue;
            }
            return item;
        }
        return null;
    }

    /** 与「数据源数据 - 添加源数据表」保持同一套落库字段：默认库根目录、连接增量模式。 */
    private DataSourceTableEntity createRecord(DataConnectionEntity conn, String database, String schema, String table) {
        DataSourceTableEntity entity = new DataSourceTableEntity();
        entity.setId("ds" + System.currentTimeMillis());
        entity.setConnectionId(conn.getId());
        entity.setConnectionName(conn.getName());
        entity.setDatabaseName(database);
        entity.setSchemaName(schema);
        entity.setTableName(table);
        entity.setDisplayName(table);
        entity.setFolder("");
        entity.setPklPath(pklService.relative(pklService.resolveForFolder(database, table, "")));
        try {
            entity.setFieldCount(jdbc.describe(conn.getId(), database, schema, table).size());
        } catch (Exception e) {
            entity.setFieldCount(0);
        }
        entity.setRowCount(0);
        entity.setSyncMode(SyncMode.resolve(conn));
        entity.setSyncStatus("pending");
        entity.setCdcEnabled(false);
        entity.setSyncState(null);
        entity.setOwner("自动接入");
        entity.setCreatedAt(TimeUtil.now());
        entity.setUpdatedAt(TimeUtil.now());
        return tableRepository.save(entity);
    }

    /** 连接对应的库名：金蝶取「账套库名」，其余取连接配置的 database。 */
    private String effectiveDatabase(DataConnectionEntity conn) {
        if (jdbc.isKingdee(conn)) {
            return kingdeeCatalogService.database(conn);
        }
        return conn.getDatabase();
    }

    private DataConnectionEntity connectionByDatabase(String database) {
        for (DataConnectionEntity conn : connectionRepository.findAll()) {
            if ("internal".equalsIgnoreCase(conn.getCategory())) {
                continue;
            }
            String db = effectiveDatabase(conn);
            if (db != null && db.equalsIgnoreCase(database)) {
                return conn;
            }
        }
        return null;
    }

    private boolean awaitPkl(Path pkl) {
        long deadline = System.currentTimeMillis() + Math.max(ensureWaitMs, 0);
        while (System.currentTimeMillis() < deadline) {
            if (Files.exists(pkl)) {
                return true;
            }
            try {
                Thread.sleep(300L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return Files.exists(pkl);
            }
        }
        return Files.exists(pkl);
    }
}
