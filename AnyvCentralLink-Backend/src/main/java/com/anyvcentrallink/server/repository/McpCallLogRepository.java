package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.McpCallLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface McpCallLogRepository extends JpaRepository<McpCallLogEntity, String> {

    List<McpCallLogEntity> findTop100ByOrderByCreatedAtDesc();

    List<McpCallLogEntity> findTop100ByToolNameOrderByCreatedAtDesc(String toolName);
}
