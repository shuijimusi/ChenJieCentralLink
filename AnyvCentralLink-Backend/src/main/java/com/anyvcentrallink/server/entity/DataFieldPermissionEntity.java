package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 字段级数据权限：allowedRoles 为空表示公开，否则仅命中的角色可见。 */
@Entity
@Table(name = "data_field_permissions")
@Getter
@Setter
@NoArgsConstructor
public class DataFieldPermissionEntity {

    @Id
    private String id;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "field_name")
    private String fieldName;

    @Column(name = "allowed_roles")
    private String allowedRoles;

    private String note;
    private String updatedAt;
}
