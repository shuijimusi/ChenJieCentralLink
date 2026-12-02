package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 应用下载管理：可下载的应用安装包（电脑端 / 安卓端，内网 / 外网）。 */
@Entity
@Table(name = "app_downloads")
@Getter
@Setter
@NoArgsConstructor
public class AppDownloadEntity {

    @Id
    private String id;

    private String name;

    /** pc / phone */
    private String kind;

    /** lan / wan */
    private String scope;

    /** 安装包版本号，例如 1.2.0 */
    private String version;

    private String description;

    /** 外部下载地址，未上传安装包时使用 */
    private String url;

    /** 上传的安装包原始文件名 */
    @Column(name = "file_name")
    private String fileName;

    /** 安装包在下载目录中的文件名 */
    @Column(name = "file_path")
    private String filePath;

    @Column(name = "file_size")
    private Long fileSize;

    /** draft / published / offline */
    private String status;
    private String owner;
    private String createdAt;
    private String updatedAt;
    private String publishedAt;

    /** 对外下载地址，仅查询时回填，不落库。 */
    @Transient
    private String downloadUrl;
}
