package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Lob;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * 权限来源模板：品牌 + 库级别的探测器结果。
 * <p>
 * status：DETECTED（自动识别、待确认）/ CONFIRMED（人工确认，可直接同步）/ FAILED（源库不可读）。
 * mapping_json 存表名、列名、取值语义与动作映射，同品牌其它账套可直接复用。
 */
@Entity
@Table(name = "permission_profiles")
@Getter
@Setter
@NoArgsConstructor
public class PermissionProfileEntity {

    @Id
    private String id;

    private String brand;

    @Column(name = "connection_id")
    private String connectionId;

    @Column(name = "database_name")
    private String databaseName;

    private String status;

    private Double confidence;

    @Lob
    @Column(name = "mapping_json")
    private String mappingJson;

    @Lob
    @Column(name = "findings_json")
    private String findingsJson;

    private String note;

    @Column(name = "updated_at")
    private String updatedAt;
}
