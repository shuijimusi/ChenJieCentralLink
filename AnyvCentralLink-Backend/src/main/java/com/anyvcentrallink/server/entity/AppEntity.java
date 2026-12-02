package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 应用管理：一个应用对应一份可编辑的 HTML 页面 + 一个绑定的数据源库。 */
@Entity
@Table(name = "apps")
@Getter
@Setter
@NoArgsConstructor
public class AppEntity {

    @Id
    private String id;

    private String name;
    private String code;
    private String description;

    /** 所属文件夹相对路径，null 表示根目录。 */
    private String folder;

    /** 发布路由（URL 中的一段）。 */
    @Column(name = "route_name")
    private String routeName;

    /** 应用选择的数据源数据库名。 */
    @Column(name = "database_name")
    private String databaseName;

    @Column(name = "html_content", columnDefinition = "NVARCHAR(MAX)")
    private String htmlContent;

    /** 运行时数据接口默认返回行数。 */
    private Integer previewRows;

    /** draft / published / offline */
    private String status;
    private String owner;
    private String createdAt;
    private String updatedAt;
    private String publishedAt;

    /** 对外访问 ApiKey：每次发布重新生成，请求头 ApiKey 必须匹配。 */
    @Column(name = "api_key")
    private String apiKey;

    @Column(name = "api_key_updated_at")
    private String apiKeyUpdatedAt;

    /** 对外发布地址，仅查询时回填，不落库。 */
    @Transient
    private String publishUrl;
}
