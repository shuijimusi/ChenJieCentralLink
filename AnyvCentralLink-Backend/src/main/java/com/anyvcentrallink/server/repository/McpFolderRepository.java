package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.McpFolderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface McpFolderRepository extends JpaRepository<McpFolderEntity, String> {
}
