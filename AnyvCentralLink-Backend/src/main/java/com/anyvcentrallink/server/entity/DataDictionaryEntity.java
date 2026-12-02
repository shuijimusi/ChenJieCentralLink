package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 数据字典：给数据源字段补充中文名与说明，供 MCP 查询与页面展示。 */
@Entity
@Table(name = "data_dictionary")
@Getter
@Setter
@NoArgsConstructor
public class DataDictionaryEntity {

    @Id
    private String id;

    @Column(name = "table_id")
    private String tableId;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "field_name")
    private String fieldName;

    @Column(name = "chinese_name")
    private String chineseName;

    @Column(name = "data_type")
    private String dataType;

    private String description;
    private String updatedAt;
}
