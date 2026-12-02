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

/** 菜单（对齐若依 sys_menu），驱动前端左栏分组与动态路由。 */
@Entity
@Table(name = "sys_menu")
@Getter
@Setter
@NoArgsConstructor
public class SysMenuEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "menu_id")
    private Integer menuId;

    @Column(name = "menu_name")
    private String menuName;

    @Column(name = "parent_id")
    private Integer parentId;

    @Column(name = "order_num")
    private Integer orderNum;

    private String path;
    private String component;
    private String query;

    @Column(name = "is_frame")
    private String isFrame;

    @Column(name = "is_cache")
    private String isCache;

    /** M=目录 C=菜单 F=按钮 */
    @Column(name = "menu_type")
    private String menuType;

    private String visible;
    private String status;
    private String perms;
    private String icon;

    @Column(name = "create_by")
    private String createBy;

    @Column(name = "create_time")
    private String createTime;

    @Column(name = "update_by")
    private String updateBy;

    @Column(name = "update_time")
    private String updateTime;

    private String remark;
}
