package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SourceSchemaTableEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SourceSchemaTableRepository extends JpaRepository<SourceSchemaTableEntity, String> {

    List<SourceSchemaTableEntity> findByDatabaseNameOrderBySchemaNameAscTableNameAsc(String databaseName);

    void deleteByDatabaseNameAndSchemaNameAndTableName(String databaseName, String schemaName, String tableName);
}
