package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 加工表 -> 原始表权限映射。 */
@Entity
@Table(name = "data_permission_sources")
@Getter
@Setter
@NoArgsConstructor
public class DataPermissionSourceEntity {

    @Id
    private String id;

    @Column(name = "target_database")
    private String targetDatabase;

    @Column(name = "target_table")
    private String targetTable;

    @Column(name = "source_database")
    private String sourceDatabase;

    @Column(name = "source_table")
    private String sourceTable;

    private String updatedAt;
}
