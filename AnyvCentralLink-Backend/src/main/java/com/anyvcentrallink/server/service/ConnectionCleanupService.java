package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.CustomTableEntity;
import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.entity.DataDictionaryEntity;
import com.anyvcentrallink.server.entity.DataFieldPermissionEntity;
import com.anyvcentrallink.server.entity.DataPermissionSourceEntity;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.entity.DataTableEntity;
import com.anyvcentrallink.server.entity.ErpFieldPermissionEntity;
import com.anyvcentrallink.server.entity.SourceSchemaColumnEntity;
import com.anyvcentrallink.server.entity.SourceSchemaRelationEntity;
import com.anyvcentrallink.server.entity.SourceSchemaTableEntity;
import com.anyvcentrallink.server.entity.SyncConfigEntity;
import com.anyvcentrallink.server.entity.SyncJobEntity;
import com.anyvcentrallink.server.repository.CustomTableRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataDictionaryRepository;
import com.anyvcentrallink.server.repository.DataFieldPermissionRepository;
import com.anyvcentrallink.server.repository.DataPermissionSourceRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.DataTableRepository;
import com.anyvcentrallink.server.repository.ErpFieldPermissionRepository;
import com.anyvcentrallink.server.repository.SourceSchemaColumnRepository;
import com.anyvcentrallink.server.repository.SourceSchemaRelationRepository;
import com.anyvcentrallink.server.repository.SourceSchemaTableRepository;
import com.anyvcentrallink.server.repository.SyncConfigRepository;
import com.anyvcentrallink.server.repository.SyncJobRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * spec176：删除数据库连接时级联清理它带来的一切数据。
 * <p>
 * 清理范围：数据源数据（data_source_tables 及其 pkl、字典、同步任务）、企业数据（data_tables，SQL 表直接删除，
 * EXCEL 表连带删除上传文件）、源库元数据（表/列/关系）、同步配置、字段权限与权限来源、以及 pkl 目录。
 * 同一个库被其他连接共用时保留 pkl 与库级元数据，避免误删另一条连接的数据。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ConnectionCleanupService {

    private final DataConnectionRepository connectionRepository;
    private final DataSourceTableRepository sourceTableRepository;
    private final DataTableRepository dataTableRepository;
    private final CustomTableRepository customTableRepository;
    private final DataDictionaryRepository dictionaryRepository;
    private final SyncJobRepository syncJobRepository;
    private final SyncConfigRepository syncConfigRepository;
    private final SourceSchemaTableRepository schemaTableRepository;
    private final SourceSchemaColumnRepository schemaColumnRepository;
    private final SourceSchemaRelationRepository schemaRelationRepository;
    private final DataFieldPermissionRepository dataFieldPermissionRepository;
    private final ErpFieldPermissionRepository erpFieldPermissionRepository;
    private final DataPermissionSourceRepository dataPermissionSourceRepository;
    private final TableDataService tableDataService;
    private final PklService pklService;

    /** 删除连接并级联清理派生数据；返回清理数量，便于日志与接口回执。 */
    @Transactional
    public Map<String, Object> deleteCascade(String connectionId) {
        Map<String, Object> summary = new LinkedHashMap<>();
        DataConnectionEntity connection = connectionRepository.findById(connectionId).orElse(null);
        if (connection == null) {
            summary.put("deleted", false);
            return summary;
        }
        String database = connection.getDatabase() == null ? "" : connection.getDatabase().trim();

        // 同库是否还有别的连接（例如另一台服务器上的同名库）：有则保留 pkl 与库级元数据
        boolean databaseShared = connectionRepository.findAll().stream()
                .anyMatch(item -> !Objects.equals(item.getId(), connectionId)
                        && item.getDatabase() != null
                        && item.getDatabase().trim().equalsIgnoreCase(database));

        // 1. 数据源数据：记录 + pkl + 字典 + 同步任务
        List<DataSourceTableEntity> sourceTables = sourceTableRepository.findByConnectionId(connectionId);
        Set<String> sourceTableIds = sourceTables.stream().map(DataSourceTableEntity::getId).collect(Collectors.toSet());
        int pklDeleted = 0;
        for (DataSourceTableEntity table : sourceTables) {
            pklDeleted += deletePkl(table);
            dictionaryRepository.deleteByTableId(table.getId());
        }
        if (!sourceTableIds.isEmpty()) {
            List<SyncJobEntity> jobs = syncJobRepository.findAll().stream()
                    .filter(job -> sourceTableIds.contains(job.getTableId()))
                    .toList();
            if (!jobs.isEmpty()) {
                syncJobRepository.deleteAll(jobs);
            }
        }
        sourceTableRepository.deleteAll(sourceTables);
        summary.put("sourceTables", sourceTables.size());
        summary.put("pklFiles", pklDeleted);

        // 2. 企业数据：SQL 表（connection_id 命中）与 EXCEL 表（同库时按 storage 清理）
        List<DataTableEntity> enterpriseTables = dataTableRepository.findAll().stream()
                .filter(table -> Objects.equals(connectionId, table.getConnectionId()))
                .toList();
        for (DataTableEntity table : enterpriseTables) {
            tableDataService.deleteStorage(table);
        }
        dataTableRepository.deleteAll(enterpriseTables);
        summary.put("enterpriseTables", enterpriseTables.size());

        // 3. 同步配置
        List<SyncConfigEntity> syncConfigs = syncConfigRepository.findAll().stream()
                .filter(config -> Objects.equals(connectionId, config.getConnectionId()))
                .toList();
        syncConfigRepository.deleteAll(syncConfigs);
        summary.put("syncConfigs", syncConfigs.size());

        // 4. 库级数据：仅当没有其他连接共用该库时才清理，避免误删
        int schemaTables = 0;
        int dictionaryRows = 0;
        int permissions = 0;
        int pklDirDeleted = 0;
        if (!database.isEmpty() && !databaseShared) {
            List<CustomTableEntity> customTables = customTableRepository.findAll().stream()
                    .filter(table -> database.equalsIgnoreCase(table.getDatabaseName()))
                    .toList();
            if (customTables.isEmpty()) {
                schemaTables += deleteSchemaMetadata(database);
                dictionaryRows += deleteDictionariesOfDatabase(database);
                permissions += deletePermissionsOfDatabase(database);
                pklDirDeleted += deletePklDirectory(database);
            } else {
                // 自建数据仍在用这个库（平台自建库），只删连接自己的文件，不动目录
                summary.put("keptByCustomTables", customTables.size());
            }
        }
        summary.put("schemaTables", schemaTables);
        summary.put("dictionaryRows", dictionaryRows);
        summary.put("permissionRows", permissions);
        summary.put("pklDirectories", pklDirDeleted);

        connectionRepository.deleteById(connectionId);
        summary.put("deleted", true);
        log.info("已删除数据库连接 {}（库 {}）：数据源表 {}、pkl {}、企业数据 {}、同步配置 {}",
                connection.getName(), database, sourceTables.size(), pklDeleted, enterpriseTables.size(),
                syncConfigs.size());
        return summary;
    }

    private int deletePkl(DataSourceTableEntity table) {
        try {
            Path path;
            if (table.getPklPath() != null && !table.getPklPath().isBlank()) {
                path = pklService.resolveRelative(table.getPklPath());
            } else {
                path = pklService.resolve(table.getDatabaseName(), table.getTableName());
            }
            return Files.deleteIfExists(path) ? 1 : 0;
        } catch (Exception error) {
            log.warn("删除 pkl 失败 {}.{}: {}", table.getDatabaseName(), table.getTableName(), error.getMessage());
            return 0;
        }
    }

    private int deleteSchemaMetadata(String database) {
        List<SourceSchemaTableEntity> tables = schemaTableRepository.findAll().stream()
                .filter(item -> database.equalsIgnoreCase(item.getDatabaseName()))
                .toList();
        List<SourceSchemaColumnEntity> columns = schemaColumnRepository.findAll().stream()
                .filter(item -> database.equalsIgnoreCase(item.getDatabaseName()))
                .toList();
        List<SourceSchemaRelationEntity> relations = schemaRelationRepository.findAll().stream()
                .filter(item -> database.equalsIgnoreCase(item.getDatabaseName()))
                .toList();
        if (!columns.isEmpty()) {
            schemaColumnRepository.deleteAll(columns);
        }
        if (!relations.isEmpty()) {
            schemaRelationRepository.deleteAll(relations);
        }
        if (!tables.isEmpty()) {
            schemaTableRepository.deleteAll(tables);
        }
        return tables.size() + columns.size() + relations.size();
    }

    private int deleteDictionariesOfDatabase(String database) {
        List<DataDictionaryEntity> rows = dictionaryRepository.findByDatabaseName(database);
        if (!rows.isEmpty()) {
            dictionaryRepository.deleteAll(rows);
        }
        return rows.size();
    }

    private int deletePermissionsOfDatabase(String database) {
        int count = 0;
        List<DataFieldPermissionEntity> fieldPermissions = dataFieldPermissionRepository
                .findByDatabaseNameOrderByTableNameAscFieldNameAsc(database);
        if (!fieldPermissions.isEmpty()) {
            dataFieldPermissionRepository.deleteAll(fieldPermissions);
            count += fieldPermissions.size();
        }
        List<ErpFieldPermissionEntity> erpPermissions = erpFieldPermissionRepository.findBySourceDatabase(database);
        if (!erpPermissions.isEmpty()) {
            erpFieldPermissionRepository.deleteAll(erpPermissions);
            count += erpPermissions.size();
        }
        List<DataPermissionSourceEntity> sources = dataPermissionSourceRepository.findAll().stream()
                .filter(item -> database.equalsIgnoreCase(item.getSourceDatabase())
                        || database.equalsIgnoreCase(item.getTargetDatabase()))
                .toList();
        if (!sources.isEmpty()) {
            dataPermissionSourceRepository.deleteAll(sources);
            count += sources.size();
        }
        return count;
    }

    /** 删除整个库的 pkl 目录；目录不存在或越界时跳过。 */
    private int deletePklDirectory(String database) {
        Path root = pklService.getRoot();
        Path dir = root.resolve(database).normalize();
        if (!dir.startsWith(root) || dir.equals(root) || !Files.isDirectory(dir)) {
            return 0;
        }
        try (Stream<Path> walk = Files.walk(dir)) {
            List<Path> paths = walk.sorted(Comparator.reverseOrder()).toList();
            for (Path path : paths) {
                Files.deleteIfExists(path);
            }
            return 1;
        } catch (IOException error) {
            log.warn("删除 pkl 目录失败 {}: {}", dir, error.getMessage());
            return 0;
        }
    }
}
