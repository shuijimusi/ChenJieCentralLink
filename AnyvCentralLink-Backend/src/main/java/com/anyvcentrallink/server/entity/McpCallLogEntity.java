package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** MCP 调用日志，同时作为自进化（常用查询沉淀）的数据来源。 */
@Entity
@Table(name = "mcp_call_logs")
@Getter
@Setter
@NoArgsConstructor
public class McpCallLogEntity {

    @Id
    private String id;

    @Column(name = "tool_name")
    private String toolName;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "session_id")
    private String sessionId;

    @Column(name = "params_json", columnDefinition = "NVARCHAR(MAX)")
    private String paramsJson;

    private String status;

    @Column(name = "duration_ms")
    private Integer durationMs;

    @Column(name = "result_rows")
    private Integer resultRows;

    private String message;
    private String createdAt;
}
