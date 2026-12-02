package com.anyvcentrallink.server.entity;

import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(name = "departments")
@Getter
@Setter
@NoArgsConstructor
public class DepartmentEntity {

    @Id
    private String id;

    private String name;
    private String parentId;
    private String leader;
    private Integer memberCount;
    private String createdAt;

    /** 排序（对齐若依 sys_dept.order_num）。 */
    private Integer orderNum;
    /** 祖级列表，如 0,100,101。 */
    private String ancestors;
    private String phone;
    private String email;
    /** 0=正常 1=停用。 */
    private String status;
}
