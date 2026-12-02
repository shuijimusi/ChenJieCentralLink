package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 技能表修正记录：工具二探查技能外其它表时写明原因，用于修正技能所需表。 */
@Entity
@Table(name = "mcp_skill_corrections")
@Getter
@Setter
@NoArgsConstructor
public class McpSkillCorrectionEntity {

    @Id
    private String id;

    @Column(name = "skill_name")
    private String skillName;

    @Column(name = "account_set")
    private String accountSet;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "table_name")
    private String tableName;

    private String reason;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "session_id")
    private String sessionId;

    @Column(name = "created_at")
    private String createdAt;
}
