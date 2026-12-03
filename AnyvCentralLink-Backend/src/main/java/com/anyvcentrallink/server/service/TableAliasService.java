package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.DataDictionaryEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.DataDictionaryRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 表别名解析：MCP 对外用「连接名 + 表别名（或原表名）」区分同库同名表，
 * 平台内部读写 pkl 仍使用原始表名。
 */
@Service
@RequiredArgsConstructor
public class TableAliasService {

    private final DataSourceTableRepository tableRepository;
    private final DataDictionaryRepository dictionaryRepository;

    public Resolved resolve(String database, String inputTable) {
        String db = trim(database);
        String input = trim(inputTable);
        if (input.isEmpty()) {
            return new Resolved(db, "", "", "", Map.of());
        }
        List<DataSourceTableEntity> rows = db.isEmpty()
                ? tableRepository.findAll()
                : tableRepository.findByDatabaseName(db);
        DataSourceTableEntity best = null;
        int bestScore = Integer.MAX_VALUE;
        for (DataSourceTableEntity row : rows) {
            if (row.getTableName() == null || row.getTableName().isBlank()) {
                continue;
            }
            if (!db.isEmpty() && !db.equalsIgnoreCase(trim(row.getDatabaseName()))) {
                continue;
            }
            String conn = trim(row.getConnectionName());
            String alias = trim(row.getDisplayName());
            String raw = trim(row.getTableName());
            String[] candidates = {
                    conn + alias, conn + raw,
                    alias, raw,
                    conn + " · " + alias, conn + " · " + raw,
            };
            for (int i = 0; i < candidates.length; i++) {
                String candidate = candidates[i];
                if (candidate.isEmpty() || !candidate.equalsIgnoreCase(input)) {
                    continue;
                }
                if (i < bestScore) {
                    bestScore = i;
                    best = row;
                }
            }
        }
        if (best == null) {
            return new Resolved(db, input, input, "", fieldAliases(db, input));
        }
        String raw = trim(best.getTableName());
        String alias = trim(best.getDisplayName());
        String conn = trim(best.getConnectionName());
        String display = conn + (alias.isEmpty() ? raw : alias);
        String resolvedDb = trim(best.getDatabaseName());
        return new Resolved(resolvedDb, raw, display, conn, fieldAliases(resolvedDb, raw));
    }

    public String displayTable(String database, String rawTable) {
        return resolve(database, rawTable).displayTable();
    }

    public Map<String, String> fieldAliases(String database, String rawTable) {
        Map<String, String> aliases = new LinkedHashMap<>();
        if (trim(rawTable).isEmpty()) {
            return aliases;
        }
        List<DataDictionaryEntity> items = dictionaryRepository.findByDatabaseName(trim(database));
        for (DataDictionaryEntity item : items) {
            if (item.getFieldName() == null || item.getFieldName().isBlank()) {
                continue;
            }
            if (!trim(rawTable).equalsIgnoreCase(trim(item.getTableName()))) {
                continue;
            }
            String chinese = trim(item.getChineseName());
            if (!chinese.isEmpty()) {
                aliases.put(item.getFieldName(), chinese);
            }
        }
        return aliases;
    }

    /** 入参字段可能是字典别名，统一还原为原始字段名。 */
    public String toOriginalField(Resolved resolved, String field) {
        String value = trim(field);
        if (value.isEmpty()) {
            return field;
        }
        for (Map.Entry<String, String> entry : resolved.fieldAliases().entrySet()) {
            if (entry.getValue().equalsIgnoreCase(value)) {
                return entry.getKey();
            }
        }
        return field;
    }

    /** 返回字段优先使用字典别名，没有字典则保持原字段名。 */
    public String toAliasField(Resolved resolved, String field) {
        String alias = resolved.fieldAliases().get(field);
        if (alias == null) {
            for (Map.Entry<String, String> entry : resolved.fieldAliases().entrySet()) {
                if (entry.getKey().equalsIgnoreCase(field)) {
                    alias = entry.getValue();
                    break;
                }
            }
        }
        return alias == null || alias.isBlank() ? field : alias;
    }

    private String trim(String value) {
        return value == null ? "" : value.trim();
    }

    public record Resolved(String database, String rawTable, String displayTable,
                           String connectionName, Map<String, String> fieldAliases) {
    }
}
