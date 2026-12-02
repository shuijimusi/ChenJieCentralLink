package com.anyvcentrallink.server.web.dto;

import lombok.Getter;
import lombok.Setter;

import java.util.List;

/** 自建数据：创建 / 修改表结构与字段别名的入参。 */
@Getter
@Setter
public class CustomTableRequest {

    /** 表名（同时作为物理表名与页面显示名）。 */
    private String name;

    private String folder;
    private String description;
    private String owner;

    private List<FieldItem> fields;

    @Getter
    @Setter
    public static class FieldItem {

        /** 已存在字段的 id，新增字段为空。 */
        private String id;

        /** 物理字段名。 */
        private String name;

        /** 字段别名（页面展示）。 */
        private String alias;

        /** text / int / decimal / date / datetime / bool */
        private String type;
    }
}
