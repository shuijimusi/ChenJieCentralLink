package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

/** 应用目录：独立落库的文件夹，路径为相对路径。 */
@Data
@Entity
@Table(name = "app_folders")
public class AppFolderEntity {

    @Id
    private String id;

    @Column(name = "folder_path")
    private String path;

    @Column(name = "created_at")
    private String createdAt;
}
