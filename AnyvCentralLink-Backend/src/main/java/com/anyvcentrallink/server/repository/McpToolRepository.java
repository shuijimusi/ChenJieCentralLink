package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.McpToolEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface McpToolRepository extends JpaRepository<McpToolEntity, String>, JpaSpecificationExecutor<McpToolEntity> {

    Optional<McpToolEntity> findByToolName(String toolName);

    boolean existsByToolName(String toolName);
}
