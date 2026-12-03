package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 数据源数据：一个数据库连接下的一张源表，全量后按 CDC 增量，落盘为 库.表.pkl。 */
@Entity
@Table(name = "data_source_tables")
@Getter
@Setter
@NoArgsConstructor
public class DataSourceTableEntity {

    @Id
    private String id;

    @Column(name = "connection_id")
    private String connectionId;

    @Column(name = "connection_name")
    private String connectionName;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "schema_name")
    private String schemaName;

    @Column(name = "table_name")
    private String tableName;

    @Column(name = "display_name")
    private String displayName;

    @Column(name = "folder_name")
    private String folder;

    @Column(name = "pkl_path")
    private String pklPath;

    private Integer fieldCount;
    private Integer rowCount;

    /** FULL 全量 + 增量；CDC 订阅式增量。 */
    @Column(name = "sync_mode")
    private String syncMode;

    /** pending / running / success / failed */
    @Column(name = "sync_status")
    private String syncStatus;

    @Column(name = "last_sync_at")
    private String lastSyncAt;

    @Column(name = "last_error")
    private String lastError;

    @Column(name = "pk_field")
    private String pkField;

    @Column(name = "cdc_enabled")
    private Boolean cdcEnabled;

    @Column(name = "cdc_capture_instance")
    private String cdcCaptureInstance;

    @Column(name = "cdc_from_lsn")
    private String cdcFromLsn;

    private String watermark;

    /** 订阅发布运行状态（JSON）：变更表/游标、副本库、发布名、采集时间等。 */
    @Column(name = "sync_state", columnDefinition = "NVARCHAR(MAX)")
    private String syncState;

    private String owner;
    private String createdAt;
    private String updatedAt;

    /** 预览用，不落库。 */
    @Transient
    private Object preview;

    /** 展示名：数据库连接名称直接作为表别名前缀 + 字典别名（无字典时用表名） */
    @Transient
    private String aliasName;
}
