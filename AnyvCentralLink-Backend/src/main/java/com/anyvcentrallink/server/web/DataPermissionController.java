package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataFieldPermissionEntity;
import com.anyvcentrallink.server.entity.DataPermissionSourceEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.DataFieldPermissionRepository;
import com.anyvcentrallink.server.repository.DataPermissionSourceRepository;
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

/** 字段级数据权限配置（数据源 / 加工表 / MCP 查询共用）。 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class DataPermissionController {

    private final DataFieldPermissionRepository fieldPermissionRepository;
    private final DataPermissionSourceRepository permissionSourceRepository;
    private final DataSourceTableRepository dataSourceTableRepository;

    @GetMapping("/data-field-permissions")
    public List<DataFieldPermissionEntity> list(@RequestParam String database, @RequestParam String table) {
        return fieldPermissionRepository.findByDatabaseNameAndTableNameOrderByFieldNameAsc(database, table);
    }

    @PostMapping("/data-field-permissions/batch")
    public List<DataFieldPermissionEntity> save(@RequestParam String database,
                                                @RequestParam String table,
                                                @RequestBody List<DataFieldPermissionEntity> items) {
        fieldPermissionRepository.deleteByDatabaseNameAndTableName(database, table);
        List<DataFieldPermissionEntity> saved = new ArrayList<>();
        List<String> seen = new ArrayList<>();
        for (DataFieldPermissionEntity item : items) {
            if (item.getFieldName() == null || item.getFieldName().isBlank()) {
                continue;
            }
            String key = item.getFieldName().toLowerCase();
            if (seen.contains(key)) {
                continue;
            }
            seen.add(key);
            item.setId("dfp" + System.nanoTime() + "_" + saved.size());
            item.setDatabaseName(database);
            item.setTableName(table);
            item.setUpdatedAt(TimeUtil.now());
            saved.add(fieldPermissionRepository.save(item));
        }
        return saved;
    }

    /** 按数据源表 id 读写权限，前端页面直接使用。 */
    @GetMapping("/data-source-tables/{id}/field-permissions")
    public List<DataFieldPermissionEntity> listByTable(@PathVariable String id) {
        DataSourceTableEntity table = findTable(id);
        return fieldPermissionRepository.findByDatabaseNameAndTableNameOrderByFieldNameAsc(
                table.getDatabaseName(), table.getTableName());
    }

    @PostMapping("/data-source-tables/{id}/field-permissions")
    public List<DataFieldPermissionEntity> saveByTable(@PathVariable String id,
                                                       @RequestBody List<DataFieldPermissionEntity> items) {
        DataSourceTableEntity table = findTable(id);
        return save(table.getDatabaseName(), table.getTableName(), items);
    }

    @GetMapping("/data-permission-sources")
    public List<DataPermissionSourceEntity> sources() {
        return permissionSourceRepository.findAll();
    }

    @PostMapping("/data-permission-sources")
    public DataPermissionSourceEntity saveSource(@RequestBody DataPermissionSourceEntity body) {
        if (body.getTargetDatabase() == null || body.getTargetTable() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "加工表信息不能为空");
        }
        DataPermissionSourceEntity entity = permissionSourceRepository
                .findFirstByTargetDatabaseAndTargetTable(body.getTargetDatabase(), body.getTargetTable())
                .orElseGet(DataPermissionSourceEntity::new);
        if (entity.getId() == null) {
            entity.setId("dps" + System.nanoTime());
        }
        entity.setTargetDatabase(body.getTargetDatabase());
        entity.setTargetTable(body.getTargetTable());
        entity.setSourceDatabase(body.getSourceDatabase());
        entity.setSourceTable(body.getSourceTable());
        entity.setUpdatedAt(TimeUtil.now());
        return permissionSourceRepository.save(entity);
    }

    @DeleteMapping("/data-permission-sources/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteSource(@PathVariable String id) {
        permissionSourceRepository.deleteById(id);
    }

    private DataSourceTableEntity findTable(String id) {
        return dataSourceTableRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "数据源表不存在: " + id));
    }
}
