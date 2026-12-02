package com.anyvcentrallink.server.legacy.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

/**
 * 连接器主表实体，对应 C# ConnectBridgeInfo（表 connect_bridge_info）。
 * type/describe/version 是 SQL Server 关键字，字段名加方括号。
 */
@Data
@TableName("dbo.connect_bridge_info")
public class ConnectBridgeInfo {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String name;

    @TableField("[type]")
    private String type;

    @TableField("[describe]")
    private String describe;

    private String url;

    private String platform;

    private String subProduct;

    @TableField("[version]")
    private String version;

    private Integer delFlag;

    private Integer isOnline;

    private String createBy;

    private String createTime;

    private String updateBy;

    private String updateTime;
}
