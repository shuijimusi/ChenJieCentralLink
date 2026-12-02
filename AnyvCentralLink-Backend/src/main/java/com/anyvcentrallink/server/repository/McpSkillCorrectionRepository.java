package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.McpSkillCorrectionEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface McpSkillCorrectionRepository extends JpaRepository<McpSkillCorrectionEntity, String> {

    List<McpSkillCorrectionEntity> findTop100ByOrderByCreatedAtDesc();
}
