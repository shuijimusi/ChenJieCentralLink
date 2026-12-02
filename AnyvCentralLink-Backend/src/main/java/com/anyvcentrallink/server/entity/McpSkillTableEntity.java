package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 技能 -> 数据表映射：工具一按技能名命中后直接返回这些表。 */
@Entity
@Table(name = "mcp_skill_tables")
@Getter
@Setter
@NoArgsConstructor
public class McpSkillTableEntity {

    @Id
    private String id;

    @Column(name = "skill_name")
    private String skillName;

    /** 账套编码：同一技能名在不同账套下映射不同的表。 */
    @Column(name = "account_set")
    private String accountSet;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "table_alias")
    private String tableAlias;

    /** skill / keyword / correction */
    private String source;

    private String reason;

    @Column(name = "hit_count")
    private Integer hitCount;

    @Column(name = "user_name")
    private String userName;

    @Column(name = "created_at")
    private String createdAt;

    @Column(name = "updated_at")
    private String updatedAt;
}
