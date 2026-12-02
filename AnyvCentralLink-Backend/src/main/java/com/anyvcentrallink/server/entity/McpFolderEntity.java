package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

/** MCP 工具目录：独立落库的文件夹，路径为相对路径。 */
@Data
@Entity
@Table(name = "mcp_folders")
public class McpFolderEntity {

    @Id
    private String id;

    @Column(name = "folder_path")
    private String path;

    @Column(name = "created_at")
    private String createdAt;
}
