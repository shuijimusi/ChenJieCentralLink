package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataDictionaryEntity;
import com.anyvcentrallink.server.entity.SourceSchemaColumnEntity;
import com.anyvcentrallink.server.entity.SourceSchemaRelationEntity;
import com.anyvcentrallink.server.entity.SourceSchemaTableEntity;
import com.anyvcentrallink.server.repository.DataDictionaryRepository;
import com.anyvcentrallink.server.repository.SourceSchemaColumnRepository;
import com.anyvcentrallink.server.repository.SourceSchemaRelationRepository;
import com.anyvcentrallink.server.repository.SourceSchemaTableRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 源库库表元数据（ER 关系图）。
 * <p>
 * 只同步「结构」：表、字段、主键、外键关系，按库增量 upsert；
 * 不写 data_source_tables，所以不会出现在数据源数据列表里。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SchemaMetadataService {

    /** 通用字段后缀，不作为基础资料关联推断依据。 */
    private static final Set<String> GENERIC_ENTITIES = Set.of("entry", "detail", "bill", "id", "base", "seq");

    private final JdbcSupport jdbc;
    private final SourceSchemaTableRepository tableRepository;
    private final SourceSchemaColumnRepository columnRepository;
    private final SourceSchemaRelationRepository relationRepository;
    private final DataDictionaryRepository dictionaryRepository;
    private final com.anyvcentrallink.server.repository.DataSourceTableRepository dataSourceTableRepository;
    private final com.anyvcentrallink.server.repository.DataConnectionRepository connectionRepository;

    /** 全库结构增量同步：新增/变更 upsert，源库已删除的表/字段/关系同步删除。 */
    @org.springframework.transaction.annotation.Transactional
    public Map<String, Object> sync(String connectionId) {
        DataConnectionEntity conn = jdbc.findConnection(connectionId);
        String database = conn.getDatabase();
        if (database == null || database.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "数据库连接未配置数据库名");
        }
        List<Map<String, String>> tables = new ArrayList<>();
        List<Map<String, Object>> columns = new ArrayList<>();
        List<Map<String, String>> relations = new ArrayList<>();
        Set<String> allowed = new LinkedHashSet<>();
        try (Connection c = jdbc.open(conn, database)) {
            readTables(c, conn, tables, allowed);
            readColumns(c, columns, allowed);
            readRelations(c, relations, allowed);
            inferRelations(tables, columns, relations);
        } catch (Exception e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "读取源库结构失败: " + e.getMessage());
        }

        String now = TimeUtil.now();
        int added = 0;
        int updated = 0;

        Map<String, SourceSchemaTableEntity> existingTables = new LinkedHashMap<>();
        for (SourceSchemaTableEntity item : tableRepository.findByDatabaseNameOrderBySchemaNameAscTableNameAsc(database)) {
            existingTables.put(key(item.getSchemaName(), item.getTableName()), item);
        }
        Set<String> seenTables = new LinkedHashSet<>();
        Map<String, Integer> columnCounts = new HashMap<>();
        for (Map<String, Object> column : columns) {
            String tableKey = key((String) column.get("schema"), (String) column.get("table"));
            columnCounts.merge(tableKey, 1, Integer::sum);
        }
        List<SourceSchemaTableEntity> tableBatch = new ArrayList<>();
        for (Map<String, String> item : tables) {
            String schema = item.get("schema");
            String table = item.get("table");
            String tableKey = key(schema, table);
            seenTables.add(tableKey);
            SourceSchemaTableEntity entity = existingTables.get(tableKey);
            Integer count = columnCounts.getOrDefault(tableKey, 0);
            if (entity == null) {
                entity = new SourceSchemaTableEntity();
                entity.setId(hashId("st", database, schema, table));
                entity.setDatabaseName(database);
                entity.setSchemaName(schema);
                entity.setTableName(table);
                entity.setColumnCount(count);
                entity.setUpdatedAt(now);
                tableBatch.add(entity);
                added++;
            } else if (!count.equals(entity.getColumnCount())) {
                entity.setColumnCount(count);
                entity.setUpdatedAt(now);
                tableBatch.add(entity);
                updated++;
            }
        }
        flush(tableRepository::saveAll, tableBatch);
        for (Map.Entry<String, SourceSchemaTableEntity> entry : existingTables.entrySet()) {
            if (!seenTables.contains(entry.getKey())) {
                SourceSchemaTableEntity stale = entry.getValue();
                columnRepository.deleteByDatabaseNameAndSchemaNameAndTableName(
                        database, stale.getSchemaName(), stale.getTableName());
                tableRepository.delete(stale);
            }
        }

        Map<String, SourceSchemaColumnEntity> existingColumns = new LinkedHashMap<>();
        for (SourceSchemaColumnEntity item
                : columnRepository.findByDatabaseNameOrderBySchemaNameAscTableNameAscOrdinalAsc(database)) {
            existingColumns.put(key(item.getSchemaName(), item.getTableName(), item.getColumnName()), item);
        }
        Set<String> seenColumns = new LinkedHashSet<>();
        List<SourceSchemaColumnEntity> columnBatch = new ArrayList<>();
        for (Map<String, Object> column : columns) {
            String schema = String.valueOf(column.get("schema"));
            String table = String.valueOf(column.get("table"));
            String name = String.valueOf(column.get("name"));
            String columnKey = key(schema, table, name);
            seenColumns.add(columnKey);
            String type = String.valueOf(column.get("type"));
            boolean nullable = Boolean.TRUE.equals(column.get("nullable"));
            boolean pk = Boolean.TRUE.equals(column.get("pk"));
            int ordinal = column.get("ordinal") instanceof Number number ? number.intValue() : 0;
            SourceSchemaColumnEntity entity = existingColumns.get(columnKey);
            if (entity == null) {
                entity = new SourceSchemaColumnEntity();
                entity.setId(hashId("sc", database, schema, table, name));
                entity.setDatabaseName(database);
                entity.setSchemaName(schema);
                entity.setTableName(table);
                entity.setColumnName(name);
                entity.setDataType(type);
                entity.setNullable(nullable);
                entity.setIsPk(pk);
                entity.setOrdinal(ordinal);
                entity.setUpdatedAt(now);
                columnBatch.add(entity);
                added++;
            } else if (!type.equals(entity.getDataType())
                    || !Boolean.valueOf(nullable).equals(entity.getNullable())
                    || !Boolean.valueOf(pk).equals(entity.getIsPk())
                    || !Integer.valueOf(ordinal).equals(entity.getOrdinal())) {
                entity.setDataType(type);
                entity.setNullable(nullable);
                entity.setIsPk(pk);
                entity.setOrdinal(ordinal);
                entity.setUpdatedAt(now);
                columnBatch.add(entity);
                updated++;
            }
        }
        flush(columnRepository::saveAll, columnBatch);
        for (Map.Entry<String, SourceSchemaColumnEntity> entry : existingColumns.entrySet()) {
            if (!seenColumns.contains(entry.getKey())) {
                columnRepository.delete(entry.getValue());
            }
        }

        Map<String, SourceSchemaRelationEntity> existingRelations = new LinkedHashMap<>();
        for (SourceSchemaRelationEntity item : relationRepository.findByDatabaseName(database)) {
            existingRelations.put(item.getId(), item);
        }
        Set<String> seenRelations = new LinkedHashSet<>();
        List<SourceSchemaRelationEntity> relationBatch = new ArrayList<>();
        for (Map<String, String> item : relations) {
            String id = hashId("sr", database, item.get("name"), item.get("fromSchema"),
                    item.get("fromTable"), item.get("fromColumn"), item.get("toTable"), item.get("toColumn"));
            seenRelations.add(id);
            if (existingRelations.containsKey(id)) {
                continue;
            }
            SourceSchemaRelationEntity entity = new SourceSchemaRelationEntity();
            entity.setId(id);
            entity.setDatabaseName(database);
            entity.setForeignKeyName(item.get("name"));
            entity.setFromSchema(item.get("fromSchema"));
            entity.setFromTable(item.get("fromTable"));
            entity.setFromColumn(item.get("fromColumn"));
            entity.setToSchema(item.get("toSchema"));
            entity.setToTable(item.get("toTable"));
            entity.setToColumn(item.get("toColumn"));
            entity.setUpdatedAt(now);
            relationBatch.add(entity);
            added++;
        }
        flush(relationRepository::saveAll, relationBatch);
        for (Map.Entry<String, SourceSchemaRelationEntity> entry : existingRelations.entrySet()) {
            if (!seenRelations.contains(entry.getKey())) {
                relationRepository.delete(entry.getValue());
            }
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("database", database);
        result.put("connectionName", conn.getName());
        result.put("tables", tables.size());
        result.put("columns", columns.size());
        result.put("relations", relations.size());
        result.put("added", added);
        result.put("updated", updated);
        result.put("syncedAt", now);
        return result;
    }

    /** ER 图数据：默认只返回有外键关系的表，keyword 时返回命中表及其直接关联表。 */
    public Map<String, Object> graph(String database, String keyword, int limit) {
        List<SourceSchemaRelationEntity> allRelations = relationRepository.findByDatabaseName(database);
        List<SourceSchemaTableEntity> allTables =
                tableRepository.findByDatabaseNameOrderBySchemaNameAscTableNameAsc(database);
        String kw = keyword == null ? "" : keyword.trim().toLowerCase(Locale.ROOT);

        Set<String> connected = new LinkedHashSet<>();
        for (SourceSchemaRelationEntity relation : allRelations) {
            connected.add(key(relation.getFromSchema(), relation.getFromTable()));
            connected.add(key(relation.getToSchema(), relation.getToTable()));
        }

        Set<String> selected = new LinkedHashSet<>();
        if (!kw.isEmpty()) {
            for (SourceSchemaTableEntity table : allTables) {
                if (table.getTableName() != null
                        && table.getTableName().toLowerCase(Locale.ROOT).contains(kw)) {
                    selected.add(key(table.getSchemaName(), table.getTableName()));
                }
            }
            for (SourceSchemaRelationEntity relation : allRelations) {
                String from = key(relation.getFromSchema(), relation.getFromTable());
                String to = key(relation.getToSchema(), relation.getToTable());
                if (selected.contains(from) || selected.contains(to)) {
                    selected.add(from);
                    selected.add(to);
                }
            }
            if (selected.isEmpty()) {
                selected.addAll(connected);
                for (SourceSchemaTableEntity table : allTables) {
                    selected.add(key(table.getSchemaName(), table.getTableName()));
                }
            }
        } else {
            // 无关键词时展示全库业务表：有关系的排前面，其余按表名补齐（前端按 limit 截断）
            selected.addAll(connected);
            for (SourceSchemaTableEntity table : allTables) {
                selected.add(key(table.getSchemaName(), table.getTableName()));
            }
        }
        if (selected.isEmpty()) {
            for (SourceSchemaTableEntity table : allTables) {
                selected.add(key(table.getSchemaName(), table.getTableName()));
            }
        }
        List<String> ordered = new ArrayList<>(selected);
        int max = Math.max(10, Math.min(limit, 2000));
        if (ordered.size() > max) {
            ordered = new ArrayList<>(ordered.subList(0, max));
        }
        Set<String> keep = new LinkedHashSet<>(ordered);

        Map<String, DataDictionaryEntity> dictionary = new LinkedHashMap<>();
        for (DataDictionaryEntity item : dictionaryRepository.findByDatabaseName(database)) {
            if (item.getTableName() != null && item.getFieldName() != null) {
                dictionary.put(key(item.getTableName(), item.getFieldName()), item);
            }
        }
        // 表别名（数据源数据里维护的中文别名）与所属连接名，供 ER 图与 MCP 检索复用
        Map<String, String> tableAliases = new LinkedHashMap<>();
        String connectionName = "";
        for (com.anyvcentrallink.server.entity.DataSourceTableEntity item
                : dataSourceTableRepository.findByDatabaseName(database)) {
            if (item.getTableName() == null) {
                continue;
            }
            String alias = item.getDisplayName() == null ? "" : item.getDisplayName().trim();
            if (!alias.isEmpty() && !alias.equalsIgnoreCase(item.getTableName())) {
                tableAliases.put(item.getTableName(), alias);
            }
            if (connectionName.isEmpty() && item.getConnectionName() != null) {
                connectionName = item.getConnectionName();
            }
        }
        if (connectionName.isEmpty()) {
            for (DataConnectionEntity item : connectionRepository.findAll()) {
                if (item.getDatabase() != null && item.getDatabase().equalsIgnoreCase(database)) {
                    connectionName = item.getName() == null ? "" : item.getName();
                    break;
                }
            }
        }

        List<Map<String, Object>> nodes = new ArrayList<>();
        for (String item : ordered) {
            String[] parts = item.split("\u0001", 2);
            String schema = parts[0];
            String table = parts[1];
            List<Map<String, Object>> columns = new ArrayList<>();
            for (SourceSchemaColumnEntity column
                    : columnRepository.findByDatabaseNameAndSchemaNameAndTableNameOrderByOrdinalAsc(database, schema, table)) {
                DataDictionaryEntity dict = dictionary.get(key(table, column.getColumnName()));
                Map<String, Object> node = new LinkedHashMap<>();
                node.put("name", column.getColumnName());
                node.put("type", column.getDataType());
                node.put("pk", Boolean.TRUE.equals(column.getIsPk()));
                node.put("nullable", Boolean.TRUE.equals(column.getNullable()));
                node.put("chineseName", dict == null ? "" : text(dict.getChineseName()));
                columns.add(node);
            }
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("schema", schema);
            node.put("table", table);
            node.put("key", key(schema, table));
            node.put("alias", tableAliases.getOrDefault(table, table));
            node.put("connectionName", connectionName);
            node.put("columns", columns);
            nodes.add(node);
        }

        List<Map<String, Object>> edges = new ArrayList<>();
        for (SourceSchemaRelationEntity relation : allRelations) {
            String from = key(relation.getFromSchema(), relation.getFromTable());
            String to = key(relation.getToSchema(), relation.getToTable());
            if (!keep.contains(from) || !keep.contains(to)) {
                continue;
            }
            Map<String, Object> edge = new LinkedHashMap<>();
            edge.put("name", relation.getForeignKeyName());
            edge.put("from", from);
            edge.put("fromColumn", relation.getFromColumn());
            edge.put("to", to);
            edge.put("toColumn", relation.getToColumn());
            edges.add(edge);
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("database", database);
        result.put("nodes", nodes);
        result.put("edges", edges);
        result.put("truncated", ordered.size() < selected.size());
        result.put("syncedAt", latestUpdatedAt(allTables, keep));
        return result;
    }

    /**
     * 单表关系网络：给定一张表，返回它引用了谁、谁引用了它（可按跳数向外展开）。
     * 全部读平台元数据（source_schema_*），不连源库，供 ER 图聚焦与 MCP 取关系复用。
     */
    public Map<String, Object> relations(String database, String table, int depth) {
        String db = database == null ? "" : database.trim();
        String focusName = table == null ? "" : table.trim();
        int hops = Math.max(1, Math.min(depth <= 0 ? 1 : depth, 3));
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("database", db);
        result.put("focus", focusName);
        result.put("depth", hops);
        result.put("source", "metadata");
        result.put("nodes", List.of());
        result.put("edges", List.of());
        result.put("references", List.of());
        result.put("referencedBy", List.of());
        result.put("lookups", Map.of());
        if (db.isEmpty() || focusName.isEmpty()) {
            result.put("message", "数据库名与表名不能为空");
            return result;
        }

        List<SourceSchemaTableEntity> allTables =
                tableRepository.findByDatabaseNameOrderBySchemaNameAscTableNameAsc(db);
        if (allTables.isEmpty()) {
            result.put("message", "该库尚未同步元数据，请先在数据源数据里同步一次");
            return result;
        }
        Map<String, String> aliasToKey = new LinkedHashMap<>();
        Map<String, String> tableAliases = new LinkedHashMap<>();
        for (com.anyvcentrallink.server.entity.DataSourceTableEntity item
                : dataSourceTableRepository.findByDatabaseName(db)) {
            if (item.getTableName() == null) {
                continue;
            }
            String alias = item.getDisplayName() == null ? "" : item.getDisplayName().trim();
            if (!alias.isEmpty()) {
                tableAliases.put(item.getTableName(), alias);
                aliasToKey.put(alias.toLowerCase(Locale.ROOT), item.getTableName());
            }
        }
        String wanted = focusName;
        int dot = wanted.lastIndexOf('.');
        if (dot >= 0) {
            wanted = wanted.substring(dot + 1);
        }
        wanted = wanted.replace("[", "").replace("]", "").replace("\"", "").trim();
        String aliasKey = aliasToKey.get(wanted.toLowerCase(Locale.ROOT));
        if (aliasKey != null) {
            wanted = aliasKey;
        }

        Map<String, SourceSchemaTableEntity> byName = new LinkedHashMap<>();
        String focusKey = null;
        for (SourceSchemaTableEntity item : allTables) {
            if (item.getTableName() == null) {
                continue;
            }
            String itemKey = key(item.getSchemaName(), item.getTableName());
            String lower = item.getTableName().toLowerCase(Locale.ROOT);
            if (focusKey == null && lower.equals(wanted.toLowerCase(Locale.ROOT))) {
                focusKey = itemKey;
            }
            if (!byName.containsKey(lower)) {
                byName.put(lower, item);
            }
        }
        if (focusKey == null) {
            result.put("message", "未找到表「" + focusName + "」的元数据（可能是视图或尚未同步）");
            return result;
        }

        List<SourceSchemaRelationEntity> allRelations = relationRepository.findByDatabaseName(db);
        Set<String> visited = new LinkedHashSet<>();
        visited.add(focusKey);
        List<String> frontier = new ArrayList<>(List.of(focusKey));
        for (int level = 0; level < hops; level++) {
            List<String> next = new ArrayList<>();
            for (SourceSchemaRelationEntity relation : allRelations) {
                String from = key(relation.getFromSchema(), relation.getFromTable());
                String to = key(relation.getToSchema(), relation.getToTable());
                if (frontier.contains(from) && visited.add(to)) {
                    next.add(to);
                } else if (frontier.contains(to) && visited.add(from)) {
                    next.add(from);
                }
                if (visited.size() >= 60) {
                    break;
                }
            }
            if (next.isEmpty()) {
                break;
            }
            frontier = next;
        }

        Map<String, String> dictionaryNames = new LinkedHashMap<>();
        for (DataDictionaryEntity item : dictionaryRepository.findByDatabaseName(db)) {
            if (item.getTableName() != null && item.getFieldName() != null) {
                dictionaryNames.put(key(item.getTableName(), item.getFieldName()), text(item.getChineseName()));
            }
        }
        Map<String, List<Map<String, Object>>> columnsByTable = new LinkedHashMap<>();
        for (String item : visited) {
            String[] parts = item.split("\u0001", 2);
            for (SourceSchemaColumnEntity column : columnRepository
                    .findByDatabaseNameAndSchemaNameAndTableNameOrderByOrdinalAsc(db, parts[0], parts[1])) {
                Map<String, Object> columnNode = new LinkedHashMap<>();
                columnNode.put("name", column.getColumnName());
                columnNode.put("type", column.getDataType());
                columnNode.put("pk", Boolean.TRUE.equals(column.getIsPk()));
                columnNode.put("nullable", Boolean.TRUE.equals(column.getNullable()));
                columnNode.put("chineseName", dictionaryNames.getOrDefault(
                        key(parts[1], column.getColumnName()), ""));
                columnsByTable.computeIfAbsent(item, k -> new ArrayList<>()).add(columnNode);
            }
        }

        List<Map<String, Object>> nodes = new ArrayList<>();
        for (String item : visited) {
            String[] parts = item.split("\u0001", 2);
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("schema", parts[0]);
            node.put("table", parts[1]);
            node.put("key", item);
            node.put("alias", tableAliases.getOrDefault(parts[1], parts[1]));
            node.put("focus", item.equals(focusKey));
            node.put("columns", columnsByTable.getOrDefault(item, List.of()));
            nodes.add(node);
        }

        List<Map<String, Object>> edges = new ArrayList<>();
        List<Map<String, Object>> references = new ArrayList<>();
        List<Map<String, Object>> referencedBy = new ArrayList<>();
        Map<String, Object> lookups = new LinkedHashMap<>();
        for (SourceSchemaRelationEntity relation : allRelations) {
            String from = key(relation.getFromSchema(), relation.getFromTable());
            String to = key(relation.getToSchema(), relation.getToTable());
            if (!visited.contains(from) || !visited.contains(to)) {
                continue;
            }
            Map<String, Object> edge = new LinkedHashMap<>();
            edge.put("name", relation.getForeignKeyName());
            edge.put("from", from);
            edge.put("fromColumn", relation.getFromColumn());
            edge.put("to", to);
            edge.put("toColumn", relation.getToColumn());
            edge.put("inferred", relation.getForeignKeyName() != null
                    && relation.getForeignKeyName().startsWith("INFER_"));
            edges.add(edge);
            String fromTable = relation.getFromTable();
            String toTable = relation.getToTable();
            if (from.equals(focusKey)) {
                Map<String, Object> ref = new LinkedHashMap<>();
                ref.put("column", relation.getFromColumn());
                ref.put("toTable", toTable);
                ref.put("toAlias", tableAliases.getOrDefault(toTable, toTable));
                ref.put("toColumn", relation.getToColumn());
                ref.put("inferred", edge.get("inferred"));
                references.add(ref);
                if (relation.getFromColumn() != null && !lookups.containsKey(relation.getFromColumn())) {
                    lookups.put(relation.getFromColumn(), toTable);
                }
            }
            if (to.equals(focusKey)) {
                Map<String, Object> child = new LinkedHashMap<>();
                child.put("table", fromTable);
                child.put("alias", tableAliases.getOrDefault(fromTable, fromTable));
                child.put("column", relation.getFromColumn());
                child.put("toColumn", relation.getToColumn());
                child.put("inferred", edge.get("inferred"));
                referencedBy.add(child);
            }
        }

        result.put("focus", wanted);
        result.put("nodes", nodes);
        result.put("edges", edges);
        result.put("references", references);
        result.put("referencedBy", referencedBy);
        result.put("lookups", lookups);
        result.put("truncated", visited.size() >= 60);
        return result;
    }

    private String latestUpdatedAt(List<SourceSchemaTableEntity> tables, Set<String> keep) {        String latest = "";
        for (SourceSchemaTableEntity table : tables) {
            if (!keep.contains(key(table.getSchemaName(), table.getTableName())) || table.getUpdatedAt() == null) {
                continue;
            }
            if (table.getUpdatedAt().compareTo(latest) > 0) {
                latest = table.getUpdatedAt();
            }
        }
        return latest;
    }

    /**
     * 金蝶等 ERP 库没有物理外键，这里按命名约定推导关联关系：
     * 1) 单据体表 X + ENTRY 与单据头表 X 通过 FID 关联；
     * 2) 单据体上的 FxxxID 字段指向基础资料表 *_xxx（目标表存在同名字段时）。
     */
    private void inferRelations(List<Map<String, String>> tables, List<Map<String, Object>> columns,
                                List<Map<String, String>> relations) {
        Map<String, Map<String, String>> tableIndex = new LinkedHashMap<>();
        Map<String, Set<String>> columnIndex = new HashMap<>();
        Map<String, List<Map<String, String>>> suffixIndex = new HashMap<>();
        for (Map<String, String> table : tables) {
            String schema = table.get("schema");
            String name = table.get("table");
            tableIndex.put(key(schema, name).toLowerCase(Locale.ROOT), table);
            int separator = name.lastIndexOf('_');
            if (separator > 0 && separator < name.length() - 1) {
                suffixIndex.computeIfAbsent(name.substring(separator).toLowerCase(Locale.ROOT),
                        k -> new ArrayList<>()).add(table);
            }
        }
        for (Map<String, Object> column : columns) {
            String tableKey = key(String.valueOf(column.get("schema")), String.valueOf(column.get("table")))
                    .toLowerCase(Locale.ROOT);
            columnIndex.computeIfAbsent(tableKey, k -> new LinkedHashSet<>())
                    .add(String.valueOf(column.get("name")).toLowerCase(Locale.ROOT));
        }
        int inferred = 0;
        for (Map<String, String> table : tables) {
            String schema = table.get("schema");
            String name = table.get("table");
            String upper = name.toUpperCase(Locale.ROOT);
            if (!upper.endsWith("ENTRY")) {
                continue;
            }
            String baseName = name.substring(0, name.length() - 5);
            String baseKey = key(schema, baseName).toLowerCase(Locale.ROOT);
            Map<String, String> base = tableIndex.get(baseKey);
            if (base == null) {
                continue;
            }
            Set<String> entryColumns = columnIndex.get(key(schema, name).toLowerCase(Locale.ROOT));
            Set<String> baseColumns = columnIndex.get(baseKey);
            if (entryColumns == null || baseColumns == null) {
                continue;
            }
            if (entryColumns.contains("fid") && baseColumns.contains("fid")) {
                relations.add(relation("INFER_ENTRY", table, "FID", base, "FID"));
                inferred++;
            }
            if (inferred > 20000) {
                return;
            }
            for (String column : entryColumns) {
                if (column.length() < 5 || !column.startsWith("f") || !column.endsWith("id") || "fid".equals(column)) {
                    continue;
                }
                String entity = column.substring(1, column.length() - 2);
                if (entity.isEmpty() || GENERIC_ENTITIES.contains(entity)) {
                    continue;
                }
                String suffix = "_" + entity;
                List<Map<String, String>> matched = new ArrayList<>();
                for (Map<String, String> candidate : suffixIndex.getOrDefault(suffix, List.of())) {
                    if (!schema.equalsIgnoreCase(candidate.get("schema"))
                            || candidate.get("table").equalsIgnoreCase(name)) {
                        continue;
                    }
                    String candidateKey = key(candidate.get("schema"), candidate.get("table")).toLowerCase(Locale.ROOT);
                    Set<String> candidateColumns = columnIndex.get(candidateKey);
                    if (candidateColumns == null || !candidateColumns.contains(column)) {
                        continue;
                    }
                    matched.add(candidate);
                }
                // 目标表必须唯一命中，避免 *_ENTRY 之类通用后缀把关系连错
                if (matched.size() == 1) {
                    relations.add(relation("INFER_REF", table, column, matched.get(0), column));
                    inferred++;
                }
                if (inferred > 20000) {
                    return;
                }
            }
        }
        inferByColumnReference(tables, columns, relations, inferred);
    }

    /**
     * 通用 SQL 库引用推断：列 XxxId → 表 Xxx / Xxxs / T_Xxx / TB_Xxx（同 schema）。
     * 只在「唯一命中 + 目标表有同名列或 id 主键」时连边，标记 INFER_PK，避免乱连。
     */
    private void inferByColumnReference(List<Map<String, String>> tables, List<Map<String, Object>> columns,
                                        List<Map<String, String>> relations, int inferred) {
        Map<String, Map<String, String>> byName = new LinkedHashMap<>();
        for (Map<String, String> table : tables) {
            String schema = table.get("schema");
            String name = table.get("table");
            byName.putIfAbsent(schema.toLowerCase(Locale.ROOT) + "|" + name.toLowerCase(Locale.ROOT), table);
        }
        Map<String, Set<String>> columnIndex = new HashMap<>();
        for (Map<String, Object> column : columns) {
            String tableKey = key(String.valueOf(column.get("schema")), String.valueOf(column.get("table")))
                    .toLowerCase(Locale.ROOT);
            columnIndex.computeIfAbsent(tableKey, k -> new LinkedHashSet<>())
                    .add(String.valueOf(column.get("name")).toLowerCase(Locale.ROOT));
        }
        Set<String> linked = new HashSet<>();
        for (Map<String, String> relation : relations) {
            linked.add((relation.get("fromTable") + "." + relation.get("fromColumn")).toLowerCase(Locale.ROOT));
        }
        for (Map<String, Object> column : columns) {
            String schema = String.valueOf(column.get("schema"));
            String tableName = String.valueOf(column.get("table"));
            String columnName = String.valueOf(column.get("name"));
            String lower = columnName.toLowerCase(Locale.ROOT);
            if (!lower.endsWith("id") || lower.length() <= 3) {
                continue;
            }
            String base = lower.substring(0, lower.length() - 2);
            if (GENERIC_ENTITIES.contains(base)) {
                continue;
            }
            if (linked.contains((tableName + "." + columnName).toLowerCase(Locale.ROOT))) {
                continue;
            }
            List<Map<String, String>> matched = new ArrayList<>();
            for (String candidate : List.of(base, base + "s", "t_" + base, "tb_" + base)) {
                Map<String, String> target = byName.get(schema.toLowerCase(Locale.ROOT) + "|" + candidate);
                if (target == null || target.get("table").equalsIgnoreCase(tableName)) {
                    continue;
                }
                Set<String> targetColumns = columnIndex.get(
                        key(target.get("schema"), target.get("table")).toLowerCase(Locale.ROOT));
                if (targetColumns == null) {
                    continue;
                }
                if (!targetColumns.contains(lower) && !targetColumns.contains("id")) {
                    continue;
                }
                matched.add(target);
            }
            if (matched.size() != 1) {
                continue;
            }
            relations.add(relation("INFER_PK", Map.of("schema", schema, "table", tableName), columnName,
                    matched.get(0), lower));
            linked.add((tableName + "." + columnName).toLowerCase(Locale.ROOT));
            inferred++;
            if (inferred > 20000) {
                return;
            }
        }
    }

    private Map<String, String> relation(String name, Map<String, String> from, String fromColumn,
                                         Map<String, String> to, String toColumn) {
        Map<String, String> item = new LinkedHashMap<>();
        item.put("name", name);
        item.put("fromSchema", from.get("schema"));
        item.put("fromTable", from.get("table"));
        item.put("fromColumn", fromColumn);
        item.put("toSchema", to.get("schema"));
        item.put("toTable", to.get("table"));
        item.put("toColumn", toColumn);
        return item;
    }

    private <T> void flush(java.util.function.Consumer<List<T>> saver, List<T> items) {
        int batch = 300;
        for (int start = 0; start < items.size(); start += batch) {
            saver.accept(new ArrayList<>(items.subList(start, Math.min(start + batch, items.size()))));
        }
    }

    private void readTables(Connection c, DataConnectionEntity conn, List<Map<String, String>> tables,
                            Set<String> allowed) throws Exception {
        String sql = "SELECT s.name AS schema_name, t.name AS table_name FROM sys.tables t"
                + " JOIN sys.schemas s ON s.schema_id = t.schema_id"
                + " WHERE t.is_ms_shipped = 0 AND t.name <> 'sysdiagrams'"
                + " ORDER BY s.name, t.name";
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String schema = rs.getString("schema_name");
                String table = rs.getString("table_name");
                // 与数据源数据同口径：只收业务表，视图 / 系统表 / 权限表不进元数据
                if (!jdbc.isBusinessTable(conn, schema, table)) {
                    continue;
                }
                Map<String, String> item = new LinkedHashMap<>();
                item.put("schema", schema);
                item.put("table", table);
                tables.add(item);
                allowed.add(key(schema, table));
            }
        }
    }

    private void readColumns(Connection c, List<Map<String, Object>> columns, Set<String> allowed) throws Exception {
        String sql = "SELECT s.name AS schema_name, t.name AS table_name, col.name AS column_name,"
                + " ty.name AS type_name, col.max_length, col.is_nullable, col.column_id,"
                + " CASE WHEN ix.column_id IS NULL THEN 0 ELSE 1 END AS is_pk"
                + " FROM sys.columns col"
                + " JOIN sys.tables t ON t.object_id = col.object_id"
                + " JOIN sys.schemas s ON s.schema_id = t.schema_id"
                + " JOIN sys.types ty ON ty.user_type_id = col.user_type_id"
                + " LEFT JOIN (SELECT ic.object_id, ic.column_id FROM sys.indexes i"
                + "   JOIN sys.index_columns ic ON ic.object_id = i.object_id AND ic.index_id = i.index_id"
                + "   WHERE i.is_primary_key = 1) ix"
                + "  ON ix.object_id = col.object_id AND ix.column_id = col.column_id"
                + " WHERE t.is_ms_shipped = 0 AND t.name <> 'sysdiagrams'"
                + " ORDER BY s.name, t.name, col.column_id";
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String schema = rs.getString("schema_name");
                String table = rs.getString("table_name");
                if (!allowed.contains(key(schema, table))) {
                    continue;
                }
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("schema", schema);
                item.put("table", table);
                item.put("name", rs.getString("column_name"));
                item.put("type", typeName(rs.getString("type_name"), rs.getInt("max_length")));
                item.put("nullable", rs.getBoolean("is_nullable"));
                item.put("pk", rs.getInt("is_pk") == 1);
                item.put("ordinal", rs.getInt("column_id"));
                columns.add(item);
            }
        }
    }

    private void readRelations(Connection c, List<Map<String, String>> relations, Set<String> allowed) throws Exception {
        String sql = "SELECT fk.name AS fk_name,"
                + " ps.name AS from_schema, pt.name AS from_table, pc.name AS from_column,"
                + " rs.name AS to_schema, rt.name AS to_table, rc.name AS to_column"
                + " FROM sys.foreign_keys fk"
                + " JOIN sys.foreign_key_columns fkc ON fkc.constraint_object_id = fk.object_id"
                + " JOIN sys.tables pt ON pt.object_id = fkc.parent_object_id"
                + " JOIN sys.schemas ps ON ps.schema_id = pt.schema_id"
                + " JOIN sys.columns pc ON pc.object_id = fkc.parent_object_id AND pc.column_id = fkc.parent_column_id"
                + " JOIN sys.tables rt ON rt.object_id = fkc.referenced_object_id"
                + " JOIN sys.schemas rs ON rs.schema_id = rt.schema_id"
                + " JOIN sys.columns rc ON rc.object_id = fkc.referenced_object_id AND rc.column_id = fkc.referenced_column_id"
                + " ORDER BY fk.name, fkc.constraint_column_id";
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                String fromSchema = rs.getString("from_schema");
                String fromTable = rs.getString("from_table");
                String toSchema = rs.getString("to_schema");
                String toTable = rs.getString("to_table");
                if (!allowed.contains(key(fromSchema, fromTable)) || !allowed.contains(key(toSchema, toTable))) {
                    continue;
                }
                Map<String, String> item = new LinkedHashMap<>();
                item.put("name", rs.getString("fk_name"));
                item.put("fromSchema", fromSchema);
                item.put("fromTable", fromTable);
                item.put("fromColumn", rs.getString("from_column"));
                item.put("toSchema", toSchema);
                item.put("toTable", toTable);
                item.put("toColumn", rs.getString("to_column"));
                relations.add(item);
            }
        }
    }

    private String typeName(String type, int maxLength) {
        if (type == null) {
            return "";
        }
        String lower = type.toLowerCase(Locale.ROOT);
        if ((lower.contains("char") || lower.contains("binary")) && maxLength > 0) {
            int length = maxLength == -1 ? 0 : maxLength;
            return type + "(" + (length == 0 ? "max" : String.valueOf(length)) + ")";
        }
        return type;
    }

    private String key(String... parts) {
        return String.join("\u0001", parts);
    }

    private String hashId(String prefix, String... parts) {
        try {
            MessageDigest digest = MessageDigest.getInstance("MD5");
            byte[] bytes = digest.digest(String.join("|", parts).getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(prefix);
            for (byte b : bytes) {
                builder.append(String.format("%02x", b));
            }
            return builder.toString();
        } catch (Exception e) {
            return prefix + Math.abs(String.join("|", parts).hashCode());
        }
    }

    private String text(String value) {
        return value == null ? "" : value.trim();
    }
}
