package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 源库字段元数据（ER 图用）。 */
@Entity
@Table(name = "source_schema_columns")
@Getter
@Setter
@NoArgsConstructor
public class SourceSchemaColumnEntity {

    @Id
    private String id;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "schema_name")
    private String schemaName;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "column_name")
    private String columnName;

    @Column(name = "data_type")
    private String dataType;

    private Boolean nullable;

    @Column(name = "is_pk")
    private Boolean isPk;

    private Integer ordinal;

    @Column(name = "updated_at")
    private String updatedAt;
}
