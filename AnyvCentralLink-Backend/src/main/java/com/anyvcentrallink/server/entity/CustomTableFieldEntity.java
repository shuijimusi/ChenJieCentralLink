package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 自建数据字段：field_name 为物理列名，field_alias 为页面展示别名。 */
@Entity
@Table(name = "custom_table_fields")
@Getter
@Setter
@NoArgsConstructor
public class CustomTableFieldEntity {

    @Id
    private String id;

    @Column(name = "table_id")
    private String tableId;

    @Column(name = "field_name")
    private String fieldName;

    @Column(name = "field_alias")
    private String fieldAlias;

    @Column(name = "data_type")
    private String dataType;

    @Column(name = "field_order")
    private Integer fieldOrder;

    @Column(name = "created_at")
    private String createdAt;
}
