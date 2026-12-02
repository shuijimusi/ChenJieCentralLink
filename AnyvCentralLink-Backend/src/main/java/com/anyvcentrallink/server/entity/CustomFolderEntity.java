package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 自建数据目录（相对路径，支持 a/b 多级）。 */
@Entity
@Table(name = "custom_folders")
@Getter
@Setter
@NoArgsConstructor
public class CustomFolderEntity {

    @Id
    private String id;

    @Column(name = "folder_path")
    private String path;

    @Column(name = "created_at")
    private String createdAt;
}
