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

/** 字典数据（对齐若依 sys_dict_data）。 */
@Entity
@Table(name = "sys_dict_data")
@Getter
@Setter
@NoArgsConstructor
public class SysDictDataEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "dict_code")
    private Integer dictCode;

    @Column(name = "dict_sort")
    private Integer dictSort;

    @Column(name = "dict_label")
    private String dictLabel;

    @Column(name = "dict_value")
    private String dictValue;

    @Column(name = "dict_type")
    private String dictType;

    @Column(name = "css_class")
    private String cssClass;

    @Column(name = "list_class")
    private String listClass;

    @Column(name = "is_default")
    private String isDefault;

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
