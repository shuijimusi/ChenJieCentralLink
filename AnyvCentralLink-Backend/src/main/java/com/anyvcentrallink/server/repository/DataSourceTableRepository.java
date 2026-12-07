package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface DataSourceTableRepository
        extends JpaRepository<DataSourceTableEntity, String>, JpaSpecificationExecutor<DataSourceTableEntity> {

    List<DataSourceTableEntity> findByConnectionId(String connectionId);

    List<DataSourceTableEntity> findByDatabaseName(String databaseName);

    List<DataSourceTableEntity> findByCdcEnabledTrue();

    boolean existsByConnectionIdAndDatabaseNameAndTableName(String connectionId, String databaseName, String tableName);

    long countBySyncStatus(String syncStatus);
}
