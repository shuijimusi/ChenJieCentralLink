package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 源库外键关系（ER 图连线）。 */
@Entity
@Table(name = "source_schema_relations")
@Getter
@Setter
@NoArgsConstructor
public class SourceSchemaRelationEntity {

    @Id
    private String id;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "foreign_key_name")
    private String foreignKeyName;

    @Column(name = "from_schema")
    private String fromSchema;

    @Column(name = "from_table")
    private String fromTable;

    @Column(name = "from_column")
    private String fromColumn;

    @Column(name = "to_schema")
    private String toSchema;

    @Column(name = "to_table")
    private String toTable;

    @Column(name = "to_column")
    private String toColumn;

    @Column(name = "updated_at")
    private String updatedAt;
}
