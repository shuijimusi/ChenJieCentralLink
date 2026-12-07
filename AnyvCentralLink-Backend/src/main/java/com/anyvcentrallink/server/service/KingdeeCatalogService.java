package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataDictionaryEntity;
import com.anyvcentrallink.server.entity.SourceSchemaColumnEntity;
import com.anyvcentrallink.server.entity.SourceSchemaRelationEntity;
import com.anyvcentrallink.server.entity.SourceSchemaTableEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataDictionaryRepository;
import com.anyvcentrallink.server.repository.SourceSchemaColumnRepository;
import com.anyvcentrallink.server.repository.SourceSchemaRelationRepository;
import com.anyvcentrallink.server.repository.SourceSchemaTableRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * 金蝶表单目录与元数据：只落「业务表单」（FormId），不落物理表。
 * 表名 = FormId，schema = kingdee，字段中文名进数据字典，LookUpObjectFormId 落成逻辑外键。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class KingdeeCatalogService {

    private static final Pattern GUID = Pattern.compile("^[0-9a-fA-F-]{36}$");
    private static final List<String> SYSTEM_PREFIXES = List.of("BOS_", "SEC_", "SYS_", "WF_", "TMP_", "T_");

    private final KingdeeClient client;
    private final SourceSchemaTableRepository tableRepository;
    private final SourceSchemaColumnRepository columnRepository;
    private final SourceSchemaRelationRepository relationRepository;
    private final DataDictionaryRepository dictionaryRepository;
    private final DataConnectionRepository connectionRepository;

    /** FormId → 中文表单名（进程内缓存，同步表单目录时回填），用于检索时按业务名匹配。 */
    private final Map<String, Map<String, String>> formNames = new java.util.concurrent.ConcurrentHashMap<>();

    public DataConnectionEntity connection(String connectionId) {
        DataConnectionEntity conn = connectionRepository.findById(connectionId).orElse(null);
        if (conn == null) {
            throw new IllegalArgumentException("金蝶连接不存在：" + connectionId);
        }
        return conn;
    }

    /** 表单目录全量刷新：BOS_OBJECTTYPE → source_schema_table（table_name = FormId）。 */
    public Map<String, Object> syncForms(DataConnectionEntity conn, int maxRows) {
        String database = database(conn);
        List<String[]> forms = client.listForms(conn, maxRows <= 0 ? 20000 : maxRows);
        Map<String, String> names = formNames.computeIfAbsent(database.toLowerCase(Locale.ROOT),
                key -> new java.util.concurrent.ConcurrentHashMap<>());
        int added = 0;
        int updated = 0;
        for (String[] form : forms) {
            String formId = form[0];
            String name = form[1];
            if (!businessForm(formId, name)) {
                continue;
            }
            names.put(formId.toUpperCase(Locale.ROOT), name == null ? "" : name);
            String id = id("kdt", database, formId);
            SourceSchemaTableEntity entity = tableRepository.findById(id).orElse(null);
            if (entity == null) {
                entity = new SourceSchemaTableEntity();
                entity.setId(id);
                added++;
            } else {
                updated++;
            }
            entity.setDatabaseName(database);
            entity.setSchemaName(SystemCatalogService.KINGDEE_SCHEMA);
            entity.setTableName(formId);
            entity.setColumnCount(entity.getColumnCount() == null ? 0 : entity.getColumnCount());
            entity.setUpdatedAt(TimeUtil.now());
            tableRepository.save(entity);
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", forms.size());
        result.put("added", added);
        result.put("updated", updated);
        result.put("database", database);
        result.put("message", "表单目录已同步（只含业务表单，物理表不参与）");
        return result;
    }

    /** 已同步的业务表单清单（给前端选择）。 */
    public List<Map<String, Object>> forms(String connectionId, String keyword) {
        DataConnectionEntity conn = connection(connectionId);
        String database = database(conn);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);
        List<Map<String, Object>> result = new ArrayList<>();
        for (SourceSchemaTableEntity item : tableRepository.findByDatabaseNameOrderBySchemaNameAscTableNameAsc(database)) {
            if (!SystemCatalogService.KINGDEE_SCHEMA.equalsIgnoreCase(item.getSchemaName())) {
                continue;
            }
            String name = item.getTableName();
            if (!kw.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(kw)
                    && !formName(database, name).toLowerCase(Locale.ROOT).contains(kw)) {
                continue;
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("formId", name);
            row.put("name", formName(database, name));
            row.put("columnCount", item.getColumnCount());
            result.add(row);
        }
        return result;
    }

    /** 表单中文名（没缓存到就返回 FormId）。 */
    public String formName(String database, String formId) {
        if (database == null || formId == null) {
            return formId == null ? "" : formId;
        }
        Map<String, String> names = formNames.get(database.toLowerCase(Locale.ROOT));
        if (names == null) {
            return formId;
        }
        String name = names.get(formId.toUpperCase(Locale.ROOT));
        return name == null || name.isBlank() ? formId : name;
    }

    /** 字段与逻辑外键懒加载：只在被搜索/被取数时执行一次（默认 6 小时内复用）。 */
    public List<Map<String, Object>> ensureMeta(DataConnectionEntity conn, String formId, boolean force) {
        String database = database(conn);
        List<SourceSchemaColumnEntity> existing = columnRepository
                .findByDatabaseNameAndSchemaNameAndTableNameOrderByOrdinalAsc(
                        database, SystemCatalogService.KINGDEE_SCHEMA, formId);
        if (!force && !existing.isEmpty()) {
            return fieldMaps(database, formId, existing);
        }
        List<Map<String, Object>> fields = client.fields(conn, formId);
        String now = TimeUtil.now();
        dictionaryRepository.deleteByTableId(id("kdt", database, formId));
        int ordinal = 0;
        for (Map<String, Object> field : fields) {
            String key = String.valueOf(field.get("key"));
            SourceSchemaColumnEntity column = new SourceSchemaColumnEntity();
            column.setId(id("kdc", database, formId, key));
            column.setDatabaseName(database);
            column.setSchemaName(SystemCatalogService.KINGDEE_SCHEMA);
            column.setTableName(formId);
            column.setColumnName(key);
            column.setDataType(String.valueOf(field.getOrDefault("type", "")));
            column.setNullable(true);
            column.setIsPk("FID".equalsIgnoreCase(key) || "FEntryID".equalsIgnoreCase(key));
            column.setOrdinal(ordinal++);
            column.setUpdatedAt(now);
            columnRepository.save(column);

            String chinese = String.valueOf(field.getOrDefault("name", ""));
            if (!chinese.isBlank()) {
                DataDictionaryEntity dictionary = new DataDictionaryEntity();
                dictionary.setId(id("kdd", database, formId, key));
                dictionary.setTableId(id("kdt", database, formId));
                dictionary.setDatabaseName(database);
                dictionary.setTableName(formId);
                dictionary.setFieldName(key);
                dictionary.setChineseName(chinese);
                dictionary.setDataType(String.valueOf(field.getOrDefault("type", "")));
                dictionary.setDescription(String.valueOf(field.getOrDefault("property", "")));
                dictionary.setUpdatedAt(now);
                dictionaryRepository.save(dictionary);
            }

            String lookup = String.valueOf(field.getOrDefault("lookup", ""));
            if (!lookup.isBlank()) {
                SourceSchemaRelationEntity relation = new SourceSchemaRelationEntity();
                relation.setId(id("kdr", database, formId, key, lookup));
                relation.setDatabaseName(database);
                relation.setForeignKeyName("KD_LOOKUP");
                relation.setFromSchema(SystemCatalogService.KINGDEE_SCHEMA);
                relation.setFromTable(formId);
                relation.setFromColumn(key);
                relation.setToSchema(SystemCatalogService.KINGDEE_SCHEMA);
                relation.setToTable(lookup);
                relation.setToColumn("FID");
                relation.setUpdatedAt(now);
                relationRepository.save(relation);
            }
        }
        SourceSchemaTableEntity table = tableRepository.findById(id("kdt", database, formId)).orElse(null);
        if (table != null) {
            table.setColumnCount(fields.size());
            table.setUpdatedAt(now);
            tableRepository.save(table);
        }
        return fields;
    }

    private List<Map<String, Object>> fieldMaps(String database, String formId,
                                                List<SourceSchemaColumnEntity> columns) {
        Map<String, String> lookups = new LinkedHashMap<>();
        for (SourceSchemaRelationEntity relation : relationRepository.findByDatabaseName(database)) {
            if (formId.equalsIgnoreCase(relation.getFromTable()) && relation.getFromColumn() != null) {
                lookups.put(relation.getFromColumn().toLowerCase(Locale.ROOT),
                        relation.getToTable() == null ? "" : relation.getToTable());
            }
        }
        Map<String, String> names = new LinkedHashMap<>();
        for (DataDictionaryEntity item : dictionaryRepository.findByTableIdOrderByFieldNameAsc(id("kdt", database, formId))) {
            if (item.getFieldName() != null && item.getChineseName() != null) {
                names.put(item.getFieldName().toLowerCase(Locale.ROOT), item.getChineseName());
            }
        }
        List<Map<String, Object>> fields = new ArrayList<>();
        for (SourceSchemaColumnEntity column : columns) {
            String key = column.getColumnName();
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("key", key);
            item.put("name", names.getOrDefault(key.toLowerCase(Locale.ROOT), ""));
            item.put("type", column.getDataType());
            item.put("lookup", lookups.getOrDefault(key.toLowerCase(Locale.ROOT), ""));
            item.put("property", "");
            fields.add(item);
        }
        return fields;
    }

    /** 业务表单过滤：系统对象、视图/报表/模板/日志类不进数据源。 */
    private boolean businessForm(String formId, String name) {
        if (formId == null || formId.isBlank() || GUID.matcher(formId).matches()) {
            return false;
        }
        String upper = formId.toUpperCase(Locale.ROOT);
        for (String prefix : SYSTEM_PREFIXES) {
            if (upper.startsWith(prefix)) {
                return false;
            }
        }
        String label = name == null ? "" : name;
        return !label.contains("报表") && !label.contains("套打") && !label.contains("模板")
                && !label.contains("日志") && !label.contains("视图");
    }

    public String database(DataConnectionEntity conn) {
        if (conn.getDatabase() != null && !conn.getDatabase().isBlank()) {
            return conn.getDatabase().trim();
        }
        String acct = conn.getAccountSetCode() == null ? "" : conn.getAccountSetCode().trim();
        return ("kd_" + acct).replaceAll("[\\\\/:*?\"<>|]", "_");
    }

    private String id(String prefix, String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            StringBuilder builder = new StringBuilder(prefix);
            for (String part : parts) {
                builder.append('|').append(part == null ? "" : part);
            }
            byte[] bytes = digest.digest(builder.toString().getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(prefix).append('_');
            for (int i = 0; i < 8; i++) {
                hex.append(String.format("%02x", bytes[i]));
            }
            return hex.toString();
        } catch (Exception e) {
            return prefix + "_" + Math.abs(String.join("|", parts).hashCode());
        }
    }
}
