package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 源库表元数据（ER 图用）：只记录结构，不在数据源数据列表展示。 */
@Entity
@Table(name = "source_schema_tables")
@Getter
@Setter
@NoArgsConstructor
public class SourceSchemaTableEntity {

    @Id
    private String id;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "schema_name")
    private String schemaName;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "column_count")
    private Integer columnCount;

    @Column(name = "updated_at")
    private String updatedAt;
}
