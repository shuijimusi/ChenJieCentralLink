package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataDictionaryEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.DataDictionaryRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** 数据字典：给数据源字段补充中文名，查询工具与页面共同使用。 */
@RestController
@RequestMapping("/api/data-dictionary")
@RequiredArgsConstructor
public class DataDictionaryController {

    private final DataDictionaryRepository repo;
    private final DataSourceTableRepository tableRepository;
    private final com.anyvcentrallink.server.repository.DataConnectionRepository connectionRepository;
    private final com.anyvcentrallink.server.service.TableDataService tableDataService;

    /** 在「数据库连接」里上传整库字典：表名 / 字段名 / 中文名（可选：字段说明）。 */
    @PostMapping("/import")
    public java.util.Map<String, Object> importDictionary(@RequestParam("file") org.springframework.web.multipart.MultipartFile file,
                                                          @RequestParam String connectionId) {
        com.anyvcentrallink.server.entity.DataConnectionEntity connection = connectionRepository.findById(connectionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据库连接不存在: " + connectionId));
        String database = connection.getDatabase();
        if (database == null || database.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "该连接还没有填写数据库名称");
        }
        List<List<String>> matrix = tableDataService.parseFile(file);
        if (matrix.size() < 2) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "字典文件没有数据行");
        }
        List<String> header = matrix.get(0);
        int tableIndex = -1;
        int fieldIndex = -1;
        int nameIndex = -1;
        int descIndex = -1;
        for (int i = 0; i < header.size(); i++) {
            String title = header.get(i) == null ? "" : header.get(i).trim().toLowerCase();
            if (tableIndex < 0 && (title.contains("表名") || title.contains("table"))) {
                tableIndex = i;
            } else if (fieldIndex < 0 && (title.contains("字段") || title.contains("列名") || title.contains("field") || title.contains("column"))) {
                fieldIndex = i;
            } else if (nameIndex < 0 && (title.contains("中文") || title.contains("别名") || title.contains("显示") || title.contains("name"))) {
                nameIndex = i;
            } else if (descIndex < 0 && (title.contains("说明") || title.contains("描述") || title.contains("remark"))) {
                descIndex = i;
            }
        }
        if (tableIndex < 0 || fieldIndex < 0 || nameIndex < 0) {
            tableIndex = 0;
            fieldIndex = 1;
            nameIndex = 2;
        }
        Map<String, DataDictionaryEntity> existing = new java.util.LinkedHashMap<>();
        for (DataDictionaryEntity item : repo.findByDatabaseName(database)) {
            if (item.getTableName() != null && item.getFieldName() != null) {
                existing.put(key(item.getTableName(), item.getFieldName()), item);
            }
        }
        java.util.Set<String> tables = new java.util.LinkedHashSet<>();
        int saved = 0;
        for (int r = 1; r < matrix.size(); r++) {
            List<String> line = matrix.get(r);
            String table = cell(line, tableIndex);
            String field = cell(line, fieldIndex);
            String chinese = cell(line, nameIndex);
            if (table.isEmpty() || field.isEmpty() || chinese.isEmpty()) {
                continue;
            }
            tables.add(table);
            String key = key(table, field);
            DataDictionaryEntity entity = existing.get(key);
            if (entity == null) {
                entity = new DataDictionaryEntity();
                entity.setId("dd" + System.nanoTime() + "_" + saved);
                entity.setTableId("");
                entity.setDatabaseName(database);
                entity.setTableName(table);
                entity.setFieldName(field);
                existing.put(key, entity);
            }
            entity.setChineseName(chinese);
            if (descIndex >= 0) {
                String desc = cell(line, descIndex);
                if (!desc.isEmpty()) {
                    entity.setDescription(desc);
                }
            }
            entity.setUpdatedAt(TimeUtil.now());
            repo.save(entity);
            saved++;
        }
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("tables", tables.size());
        result.put("fields", saved);
        return result;
    }

    /** 连接编辑里的字典用量统计。 */
    @GetMapping("/stats")
    public java.util.Map<String, Object> stats(@RequestParam String connectionId) {
        com.anyvcentrallink.server.entity.DataConnectionEntity connection = connectionRepository.findById(connectionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据库连接不存在: " + connectionId));
        List<DataDictionaryEntity> list = repo.findByDatabaseName(connection.getDatabase() == null ? "" : connection.getDatabase());
        java.util.Set<String> tables = new java.util.LinkedHashSet<>();
        for (DataDictionaryEntity item : list) {
            if (item.getTableName() != null) {
                tables.add(item.getTableName());
            }
        }
        java.util.Map<String, Object> result = new java.util.LinkedHashMap<>();
        result.put("tables", tables.size());
        result.put("fields", list.size());
        return result;
    }

    /** 清空该连接所属库的字典。 */
    @DeleteMapping("/by-connection")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void clear(@RequestParam String connectionId) {
        com.anyvcentrallink.server.entity.DataConnectionEntity connection = connectionRepository.findById(connectionId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据库连接不存在: " + connectionId));
        repo.deleteAll(repo.findByDatabaseName(connection.getDatabase() == null ? "" : connection.getDatabase()));
    }

    private String key(String table, String field) {
        return (table == null ? "" : table.trim().toUpperCase()) + "|" + (field == null ? "" : field.trim().toUpperCase());
    }

    private String cell(List<String> line, int index) {
        return index < 0 || index >= line.size() || line.get(index) == null ? "" : line.get(index).trim();
    }

    @GetMapping
    public List<DataDictionaryEntity> list(@RequestParam String tableId) {
        return repo.findByTableIdOrderByFieldNameAsc(tableId);
    }

    @PostMapping("/batch")
    public List<DataDictionaryEntity> save(@RequestParam String tableId,
                                           @RequestBody List<DataDictionaryEntity> items) {
        DataSourceTableEntity table = tableRepository.findById(tableId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据源表不存在: " + tableId));
        repo.deleteByTableId(tableId);
        List<DataDictionaryEntity> saved = new ArrayList<>();
        for (DataDictionaryEntity item : items) {
            if (item.getFieldName() == null || item.getFieldName().isBlank()) {
                continue;
            }
            item.setId("dd" + System.nanoTime() + "_" + saved.size());
            item.setTableId(tableId);
            item.setDatabaseName(table.getDatabaseName());
            item.setTableName(table.getTableName());
            item.setUpdatedAt(TimeUtil.now());
            saved.add(repo.save(item));
        }
        return saved;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        repo.deleteById(id);
    }
}
