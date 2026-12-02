package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SourceSchemaColumnEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SourceSchemaColumnRepository extends JpaRepository<SourceSchemaColumnEntity, String> {

    List<SourceSchemaColumnEntity> findByDatabaseNameOrderBySchemaNameAscTableNameAscOrdinalAsc(String databaseName);

    List<SourceSchemaColumnEntity> findByDatabaseNameAndSchemaNameAndTableNameOrderByOrdinalAsc(
            String databaseName, String schemaName, String tableName);

    void deleteByDatabaseNameAndSchemaNameAndTableName(String databaseName, String schemaName, String tableName);

    List<SourceSchemaColumnEntity> findByDatabaseNameAndColumnNameContainingIgnoreCase(String databaseName, String keyword);
}
