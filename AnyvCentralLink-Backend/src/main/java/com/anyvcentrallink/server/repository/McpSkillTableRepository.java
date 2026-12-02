package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.McpSkillTableEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface McpSkillTableRepository extends JpaRepository<McpSkillTableEntity, String> {

    List<McpSkillTableEntity> findBySkillNameIgnoreCaseOrderByUpdatedAtDesc(String skillName);

    List<McpSkillTableEntity> findBySkillNameIgnoreCaseAndAccountSetIgnoreCaseOrderByUpdatedAtDesc(
            String skillName, String accountSet);

    List<McpSkillTableEntity> findByDatabaseNameAndTableName(String databaseName, String tableName);

    List<McpSkillTableEntity> findTop50ByOrderByUpdatedAtDesc();
}
