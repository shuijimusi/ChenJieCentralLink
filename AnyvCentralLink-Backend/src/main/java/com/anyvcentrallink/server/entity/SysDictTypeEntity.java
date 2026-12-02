package com.anyvcentrallink.server.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** 字典类型（对齐若依 sys_dict_type）。 */
@Entity
@Table(name = "sys_dict_type")
@Getter
@Setter
@NoArgsConstructor
public class SysDictTypeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "dict_id")
    private Integer dictId;

    @Column(name = "dict_name")
    private String dictName;

    @Column(name = "dict_type")
    private String dictType;

    private String status;
    private String remark;

    @Column(name = "create_by")
    private String createBy;

    @Column(name = "create_time")
    private String createTime;

    @Column(name = "update_by")
    private String updateBy;

    @Column(name = "update_time")
    private String updateTime;
}
