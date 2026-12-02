package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

/** 数据源数据目录：按数据库隔离的文件夹，路径为库内相对路径。 */
@Data
@Entity
@Table(name = "data_source_folders")
public class DataSourceFolderEntity {

    @Id
    private String id;

    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "folder_path")
    private String path;

    @Column(name = "created_at")
    private String createdAt;
}
