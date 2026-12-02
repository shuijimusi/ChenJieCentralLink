package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SourceSchemaRelationEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SourceSchemaRelationRepository extends JpaRepository<SourceSchemaRelationEntity, String> {

    List<SourceSchemaRelationEntity> findByDatabaseName(String databaseName);
}
