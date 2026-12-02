package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** ERP（金蝶）字段权限只读副本：增量同步，不参与平台鉴权，也不进数据源数据列表。 */
@Entity
@Table(name = "erp_field_permissions")
@Getter
@Setter
@NoArgsConstructor
public class ErpFieldPermissionEntity {

    @Id
    private String id;

    @Column(name = "source_database")
    private String sourceDatabase;

    @Column(name = "plan_number")
    private String planNumber;

    @Column(name = "plan_name")
    private String planName;

    @Column(name = "role_id")
    private String roleId;

    @Column(name = "role_name")
    private String roleName;

    @Column(name = "object_type")
    private String objectType;

    @Column(name = "field_key")
    private String fieldKey;

    @Column(name = "can_view")
    private String canView;

    @Column(name = "can_edit")
    private String canEdit;

    @Column(name = "forbid_status")
    private String forbidStatus;

    @Column(name = "synced_at")
    private String syncedAt;
}
