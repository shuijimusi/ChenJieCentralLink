package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.SyncMode;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.SourceSchemaTableEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.SourceSchemaTableRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 金蝶按需同步：首次全量 → pkl；之后按 FModifyDate 水位增量合并。
 * 不依赖数据库连接：取数全部走 WebAPI（ExecuteBillQuery），无需 JDBC / CDC。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KingdeeSyncService {

    private static final int PAGE_SIZE = 2000;

    private final KingdeeClient client;
    private final KingdeeCatalogService catalog;
    private final DataSourceTableRepository sourceTableRepository;
    private final DataConnectionRepository connectionRepository;
    private final SourceSchemaTableRepository schemaTableRepository;
    private final PklService pklService;

    @Value("${anyvcentrallink.datasource.ensure-wait-ms:15000}")
    private long ensureWaitMs;

    @Value("${anyvcentrallink.kingdee.max-rows:200000}")
    private int maxRows;

    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "kingdee-sync");
        thread.setDaemon(true);
        return thread;
    });

    /** 查询入口用到某张金蝶表单时：没有数据源表记录就自动接入，缺 pkl 就触发首次全量。 */
    public record EnsureOutcome(boolean ready, boolean autoJoined, String tableId, String message) {
    }

    public EnsureOutcome ensureForm(DataConnectionEntity conn, String database, String formId) {
        String db = database == null || database.isBlank() ? catalog.database(conn) : database.trim();
        String form = formId == null ? "" : formId.trim();
        if (form.isEmpty()) {
            return new EnsureOutcome(false, false, null, "表单名不能为空");
        }
        DataSourceTableEntity entity = find(db, form);
        boolean autoJoined = false;
        if (entity == null) {
            entity = createRecord(conn, db, form);
            autoJoined = true;
            log.info("查询入口自动接入金蝶表单 {}.{}（连接 {}），首次全量已开始", db, form, conn.getName());
        }
        Path pkl = pklService.resolve(db, form);
        if (Files.exists(pkl)) {
            if (stale(entity)) {
                trigger(entity.getId(), false);
            }
            return new EnsureOutcome(true, autoJoined, entity.getId(),
                    autoJoined ? "已自动接入金蝶表单并复用已有数据" : "已接入，直接复用已有数据");
        }
        trigger(entity.getId(), true);
        boolean ready = await(pkl);
        return new EnsureOutcome(ready, autoJoined, entity.getId(),
                ready ? "金蝶表单首次全量已完成，数据可用" : "金蝶表单首次全量已开始，数据稍后可查");
    }

    /** 金蝶表单接入数据源数据：表名即 FormId，不产生物理表，也不走 JDBC/CDC。 */
    private DataSourceTableEntity createRecord(DataConnectionEntity conn, String database, String formId) {
        DataSourceTableEntity entity = new DataSourceTableEntity();
        entity.setId("kd" + System.currentTimeMillis() + Math.abs(formId.hashCode() % 1000));
        entity.setConnectionId(conn.getId());
        entity.setConnectionName(conn.getName());
        entity.setDatabaseName(database);
        entity.setSchemaName(SystemCatalogService.KINGDEE_SCHEMA);
        entity.setTableName(formId);
        entity.setDisplayName(formId);
        entity.setFolder("");
        entity.setPklPath(pklService.relative(pklService.resolveForFolder(database, formId, "")));
        entity.setFieldCount(0);
        entity.setRowCount(0);
        entity.setSyncMode(SyncMode.WATERMARK);
        entity.setSyncStatus("pending");
        entity.setCdcEnabled(false);
        entity.setSyncState(null);
        entity.setOwner("自动接入");
        entity.setCreatedAt(TimeUtil.now());
        entity.setUpdatedAt(TimeUtil.now());
        return sourceTableRepository.save(entity);
    }

    public void trigger(String tableId, boolean full) {
        executor.submit(() -> {
            try {
                sync(tableId, full);
            } catch (Exception e) {
                log.warn("金蝶同步失败 {}: {}", tableId, e.getMessage());
            }
        });
    }

    /** 供 MCP / 应用查询入口调用：pkl 就绪返回 true，缺数据时触发全量并短暂等待。 */
    public boolean ensure(String database, String table) {
        if (database == null || table == null || table.isBlank()) {
            return false;
        }
        DataSourceTableEntity entity = find(database, table);
        if (entity == null) {
            return false;
        }
        Path pkl = pklService.resolve(database, table);
        if (Files.exists(pkl)) {
            if (stale(entity)) {
                trigger(entity.getId(), false);
            }
            return true;
        }
        trigger(entity.getId(), true);
        return await(pkl);
    }

    public Map<String, Object> sync(String tableId, boolean full) {
        DataSourceTableEntity entity = sourceTableRepository.findById(tableId)
                .orElseThrow(() -> new IllegalArgumentException("数据源表不存在：" + tableId));
        DataConnectionEntity conn = connectionRepository.findById(entity.getConnectionId())
                .orElseThrow(() -> new IllegalArgumentException("金蝶连接不存在：" + entity.getConnectionId()));
        String database = entity.getDatabaseName();
        String formId = entity.getTableName();

        entity.setSyncStatus("running");
        entity.setUpdatedAt(TimeUtil.now());
        sourceTableRepository.save(entity);
        try {
            List<Map<String, Object>> fields = catalog.ensureMeta(conn, formId, false);
            List<String> fieldKeys = fieldKeys(fields);
            if (fieldKeys.isEmpty()) {
                throw new IllegalArgumentException("表单 " + formId + " 没有可用字段（可能是空壳/报表）");
            }

            String watermark = entity.getWatermark() == null ? "" : entity.getWatermark().trim();
            boolean incremental = !full && !watermark.isBlank() && modifiable(fields) && Files.exists(pklPath(database, formId));
            String filter = incremental
                    ? "FModifyDate > '" + escape(watermark) + "'" : "";

            List<Map<String, Object>> incoming = fetchAll(conn, formId, fieldKeys, filter);
            List<String> columns = new ArrayList<>(fieldKeys);
            if (incremental) {
                PklService.PklData existing = pklService.read(pklPath(database, formId), 0);
                List<Map<String, Object>> merged = merge(existing.rows(), incoming, entity.getPkField());
                pklService.write(pklPath(database, formId), columns, merged);
                entity.setRowCount(merged.size());
            } else {
                pklService.write(pklPath(database, formId), columns, incoming);
                entity.setRowCount(incoming.size());
            }
            entity.setFieldCount(columns.size());
            entity.setLastSyncAt(TimeUtil.now());
            entity.setSyncStatus("success");
            entity.setLastError(null);
            entity.setWatermark(nextWatermark(incoming, fields, watermark));
            entity.setUpdatedAt(TimeUtil.now());
            sourceTableRepository.save(entity);

            Map<String, Object> result = new LinkedHashMap<>();
            result.put("table", formId);
            result.put("rows", incoming.size());
            result.put("columns", columns.size());
            result.put("mode", incremental ? "incremental" : "full");
            result.put("watermark", entity.getWatermark());
            result.put("pkl", pklService.relative(pklPath(database, formId)));
            return result;
        } catch (Exception e) {
            entity.setSyncStatus("failed");
            entity.setLastError(e.getMessage() == null ? "同步失败" : trim(e.getMessage(), 500));
            entity.setUpdatedAt(TimeUtil.now());
            sourceTableRepository.save(entity);
            throw e instanceof IllegalArgumentException
                    ? (IllegalArgumentException) e
                    : new IllegalArgumentException("金蝶同步失败：" + e.getMessage());
        }
    }

    private List<Map<String, Object>> fetchAll(DataConnectionEntity conn, String formId,
                                               List<String> fieldKeys, String filter) {
        String keys = String.join(",", fieldKeys);
        List<Map<String, Object>> rows = new ArrayList<>();
        int start = 0;
        while (rows.size() < maxRows) {
            List<List<Object>> page = client.query(conn, formId, keys, filter, "FID ASC", start, PAGE_SIZE);
            if (page.isEmpty()) {
                break;
            }
            for (List<Object> values : page) {
                Map<String, Object> row = new LinkedHashMap<>();
                for (int i = 0; i < fieldKeys.size(); i++) {
                    row.put(fieldKeys.get(i), i < values.size() ? values.get(i) : null);
                }
                rows.add(row);
            }
            if (page.size() < PAGE_SIZE) {
                break;
            }
            start += PAGE_SIZE;
        }
        return rows;
    }

    /** 列：所有字段；外键字段额外带 .FNumber/.FName，避免只拿到内码。 */
    private List<String> fieldKeys(List<Map<String, Object>> fields) {
        List<String> keys = new ArrayList<>();
        for (Map<String, Object> field : fields) {
            String key = String.valueOf(field.get("key"));
            if (key.isBlank() || keys.contains(key)) {
                continue;
            }
            keys.add(key);
            String lookup = String.valueOf(field.getOrDefault("lookup", ""));
            if (!lookup.isBlank()) {
                if (!keys.contains(key + ".FNumber")) {
                    keys.add(key + ".FNumber");
                }
                if (!keys.contains(key + ".FName")) {
                    keys.add(key + ".FName");
                }
            }
            if (keys.size() >= 600) {
                break;
            }
        }
        return keys;
    }

    private boolean modifiable(List<Map<String, Object>> fields) {
        for (Map<String, Object> field : fields) {
            String key = String.valueOf(field.get("key"));
            String property = String.valueOf(field.getOrDefault("property", ""));
            if ("FModifyDate".equalsIgnoreCase(key) || "ModifyDate".equalsIgnoreCase(property)) {
                return true;
            }
        }
        return false;
    }

    private String nextWatermark(List<Map<String, Object>> rows, List<Map<String, Object>> fields, String fallback) {
        if (!modifiable(fields)) {
            return fallback;
        }
        String max = fallback;
        for (Map<String, Object> row : rows) {
            Object value = row.get("FModifyDate");
            if (value == null) {
                continue;
            }
            String text = String.valueOf(value).trim();
            if (text.length() >= 19 && (max.isEmpty() || text.compareTo(max) > 0)) {
                max = text.substring(0, 19);
            }
        }
        return max;
    }

    private List<Map<String, Object>> merge(List<Map<String, Object>> existing,
                                            List<Map<String, Object>> incoming, String pkField) {
        if (incoming.isEmpty()) {
            return existing;
        }
        String key = pickKey(pkField, incoming);
        if (key == null) {
            List<Map<String, Object>> merged = new ArrayList<>(existing);
            merged.addAll(incoming);
            return merged;
        }
        Map<String, Integer> index = new LinkedHashMap<>();
        for (int i = 0; i < existing.size(); i++) {
            index.put(String.valueOf(existing.get(i).get(key)), i);
        }
        List<Map<String, Object>> merged = new ArrayList<>(existing);
        for (Map<String, Object> row : incoming) {
            String value = String.valueOf(row.get(key));
            Integer position = index.get(value);
            if (position == null) {
                index.put(value, merged.size());
                merged.add(row);
            } else {
                merged.set(position, row);
            }
        }
        return merged;
    }

    private String pickKey(String pkField, List<Map<String, Object>> rows) {
        Map<String, Object> row = rows.get(0);
        if (pkField != null && !pkField.isBlank() && row.containsKey(pkField)) {
            return pkField;
        }
        if (row.containsKey("FEntryID")) {
            return "FEntryID";
        }
        if (row.containsKey("FID")) {
            return "FID";
        }
        if (row.containsKey("FBillNo")) {
            return "FBillNo";
        }
        return null;
    }

    private boolean stale(DataSourceTableEntity entity) {
        String last = entity.getLastSyncAt();
        if (last == null || last.isBlank()) {
            return false;
        }
        try {
            long at = java.time.LocalDateTime.parse(last.replace(' ', 'T'))
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
            return System.currentTimeMillis() - at > 60L * 60 * 1000;
        } catch (Exception e) {
            return false;
        }
    }

    private DataSourceTableEntity find(String database, String table) {
        for (DataSourceTableEntity item : sourceTableRepository.findByDatabaseName(database)) {
            if (item.getTableName() != null && item.getTableName().equalsIgnoreCase(table)) {
                return item;
            }
        }
        return null;
    }

    private Path pklPath(String database, String formId) {
        return pklService.resolve(database, formId);
    }

    private boolean await(Path pkl) {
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

    private String escape(String value) {
        return value == null ? "" : value.replace("'", "''");
    }

    private String trim(String value, int max) {
        String text = value == null ? "" : value.replaceAll("\\s+", " ").trim();
        return text.length() > max ? text.substring(0, max) + "..." : text;
    }
}
