package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Data;

@Data
@Entity
@Table(name = "data_folders")
public class DataFolderEntity {

    @Id
    private String id;

    @Column(name = "folder_path")
    private String path;

    @Column(name = "created_at")
    private String createdAt;
}
