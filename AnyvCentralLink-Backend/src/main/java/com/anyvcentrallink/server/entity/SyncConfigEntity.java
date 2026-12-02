package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** ERP 用户 / 权限同步配置：可指定来源表与列。 */
@Entity
@Table(name = "sync_configs")
@Getter
@Setter
@NoArgsConstructor
public class SyncConfigEntity {

    @Id
    private String id;

    private String name;

    /** user：同步用户；permission：同步角色/权限。 */
    @Column(name = "sync_type")
    private String syncType;

    @Column(name = "connection_id")
    private String connectionId;

    @Column(name = "source_table")
    private String sourceTable;

    @Column(name = "username_column")
    private String usernameColumn;

    @Column(name = "realname_column")
    private String realnameColumn;

    @Column(name = "department_column")
    private String departmentColumn;

    @Column(name = "role_column")
    private String roleColumn;

    private Boolean enabled;

    @Column(name = "last_sync_at")
    private String lastSyncAt;

    @Column(name = "last_message")
    private String lastMessage;

    private String updatedAt;
}
