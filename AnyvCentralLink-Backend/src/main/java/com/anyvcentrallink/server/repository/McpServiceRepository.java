package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.McpServiceEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface McpServiceRepository extends JpaRepository<McpServiceEntity, String> {

    long countByStatus(String status);
}
