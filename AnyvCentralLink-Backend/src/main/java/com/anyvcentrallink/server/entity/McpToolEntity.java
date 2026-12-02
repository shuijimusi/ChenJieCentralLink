package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** MCP 工具：一个工具一个可编辑页面，发布后按 /mcp/{toolName} 挂载访问。 */
@Entity
@Table(name = "mcp_tools")
@Getter
@Setter
@NoArgsConstructor
public class McpToolEntity {

    @Id
    private String id;

    private String name;

    @Column(name = "tool_name")
    private String toolName;

    private String description;

    /** 所属文件夹相对路径，null 表示根目录。 */
    private String folder;

    @Column(name = "input_schema", columnDefinition = "NVARCHAR(MAX)")
    private String inputSchema;

    @Column(name = "output_desc")
    private String outputDesc;

    @Column(name = "script_content", columnDefinition = "NVARCHAR(MAX)")
    private String scriptContent;

    @Column(name = "script_language")
    private String scriptLanguage;

    @Column(name = "script_path")
    private String scriptPath;

    /** python：自建脚本；system：平台内置系统工具。 */
    @Column(name = "tool_type")
    private String toolType;

    /** draft / published / offline */
    private String status;

    @Column(name = "system_tool")
    private Boolean systemTool;

    /** 系统工具永久发布，不允许下线。 */
    private Boolean permanent;

    private String version;

    @Column(name = "preview_rows")
    private Integer previewRows;

    @Column(name = "cell_max_chars")
    private Integer cellMaxChars;

    @Column(name = "timeout_seconds")
    private Integer timeoutSeconds;

    @Column(name = "session_ttl_minutes")
    private Integer sessionTtlMinutes;

    @Column(name = "self_evolution")
    private Boolean selfEvolution;

    private String owner;
    private String createdAt;
    private String updatedAt;
    private String publishedAt;

    @Transient
    private String endpoint;
}
