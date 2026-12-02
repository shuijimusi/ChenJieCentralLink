package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "data_tables")
@Getter
@Setter
@NoArgsConstructor
public class DataTableEntity {

    @Id
    private String id;

    private String name;
    private String code;

    @Column(name = "folder_name")
    private String folder;

    private String description;
    private Integer fieldCount;
    private Integer rowCount;
    private String owner;
    private String updatedAt;
    private String createdAt;
    private String status;
    private String dataType;
    private String location;
    private String updateMode;
    private String creatorLabel;

    /** SQL 数据表：来源数据库连接 + 真实 SQL 语句 */
    @Column(name = "connection_id")
    private String connectionId;

    @Column(name = "sql_text", columnDefinition = "NVARCHAR(MAX)")
    private String sqlText;

    /** EXCEL 数据表：上传解析后的真实数据文件（服务端 data/excel 下的相对路径） */
    @Column(name = "storage_path")
    private String storagePath;
}
