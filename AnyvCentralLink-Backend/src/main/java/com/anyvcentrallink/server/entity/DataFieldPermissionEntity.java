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

    /** Y 表示 allowedRoles 内这些角色可见该字段；空/N 表示不可见。 */
    @Column(name = "can_view")
    private String canView;

    /** Y 表示 allowedRoles 内这些角色可编辑该字段；空/N 表示只读。 */
    @Column(name = "can_edit")
    private String canEdit;

    /** MANUAL=平台自建（可编辑），KINGDEE / GAOGE=ERP 镜像（同步覆盖）。 */
    private String source;

    @Column(name = "source_ref")
    private String sourceRef;

    private String note;
    private String updatedAt;
}
