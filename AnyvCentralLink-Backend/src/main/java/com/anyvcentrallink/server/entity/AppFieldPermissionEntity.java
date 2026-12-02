package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 应用字段级权限：allowedRoles 为空表示所有人可见；
 * 非空时只有 URL 中的 Role（或 ERP 同步权限）命中才注入该字段，未命中则整列不下发。
 */
@Entity
@Table(name = "app_field_permissions")
@Getter
@Setter
@NoArgsConstructor
public class AppFieldPermissionEntity {

    @Id
    private String id;

    @Column(name = "app_id")
    private String appId;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "field_name")
    private String fieldName;

    @Column(name = "allowed_roles")
    private String allowedRoles;

    private String note;
    private String updatedAt;
}
