package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 自建数据：表名与字段为真实 SQL Server 表，数据行由数据库连接维护，平台只读并同步为 pkl。 */
@Entity
@Table(name = "custom_tables")
@Getter
@Setter
@NoArgsConstructor
public class CustomTableEntity {

    @Id
    private String id;

    /** 物理表名（custom 架构下），同时作为页面显示名。 */
    @Column(name = "table_name")
    private String name;

    @Column(name = "folder_name")
    private String folder;

    private String description;
    private Integer fieldCount;
    private Integer rowCount;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "pkl_path")
    private String pklPath;

    @Column(name = "sync_status")
    private String syncStatus;

    @Column(name = "last_sync_at")
    private String lastSyncAt;

    @Column(name = "last_error")
    private String lastError;

    private String owner;

    @Column(name = "created_at")
    private String createdAt;

    @Column(name = "updated_at")
    private String updatedAt;
}
