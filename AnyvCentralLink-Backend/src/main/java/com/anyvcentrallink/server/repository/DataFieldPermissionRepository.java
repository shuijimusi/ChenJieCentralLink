package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataFieldPermissionEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

public interface DataFieldPermissionRepository extends JpaRepository<DataFieldPermissionEntity, String> {

    List<DataFieldPermissionEntity> findByDatabaseNameAndTableNameOrderByFieldNameAsc(String databaseName, String tableName);

    List<DataFieldPermissionEntity> findByDatabaseNameOrderByTableNameAscFieldNameAsc(String databaseName);

    @Transactional
    void deleteByDatabaseNameAndTableName(String databaseName, String tableName);
}
