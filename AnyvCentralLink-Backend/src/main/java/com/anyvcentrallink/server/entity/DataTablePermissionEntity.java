package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 表级 / 操作级数据权限。
 * <p>
 * 一行 = 一组角色对一张表的四个动作；allowedRoles 为空表示不限角色。
 * 同一张表没有任何记录时视为「全开放」，因此未接入权限来源的品牌不会被误锁。
 * source=MANUAL 为平台自建（可编辑），KINGDEE / GAOGE 为 ERP 只读镜像（同步覆盖，平台不写入 ERP）。
 */
@Entity
@Table(name = "data_table_permissions")
@Getter
@Setter
@NoArgsConstructor
public class DataTablePermissionEntity {

    @Id
    private String id;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "allowed_roles")
    private String allowedRoles;

    @Column(name = "can_view")
    private String canView;

    @Column(name = "can_create")
    private String canCreate;

    @Column(name = "can_update")
    private String canUpdate;

    @Column(name = "can_delete")
    private String canDelete;

    private String source;

    @Column(name = "source_ref")
    private String sourceRef;

    private String note;

    @Column(name = "updated_at")
    private String updatedAt;
}
