package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataTablePermissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface DataTablePermissionRepository extends JpaRepository<DataTablePermissionEntity, String> {

    List<DataTablePermissionEntity> findByDatabaseNameOrderByTableNameAsc(String databaseName);

    List<DataTablePermissionEntity> findByDatabaseNameAndTableName(String databaseName, String tableName);

    List<DataTablePermissionEntity> findBySourceAndSourceRef(String source, String sourceRef);

    List<DataTablePermissionEntity> findByDatabaseNameAndSourceRef(String databaseName, String sourceRef);

    List<DataTablePermissionEntity> findBySource(String source);

    @Transactional
    void deleteBySourceAndSourceRef(String source, String sourceRef);

    @Transactional
    void deleteByDatabaseNameAndSourceRef(String databaseName, String sourceRef);
}
