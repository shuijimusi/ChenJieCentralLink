package com.anyvcentrallink.server.web.dto;

import java.util.List;

/** 权限树节点，对齐前端 PermissionModule。 */
public record PermissionModuleView(String key, String name, String code, List<Item> children) {

    public record Item(String key, String name, String code) {
    }
}
