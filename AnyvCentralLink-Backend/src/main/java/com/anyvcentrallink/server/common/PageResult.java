package com.anyvcentrallink.server.common;

import java.util.List;

/** 统一分页返回结构，对齐前端 mock 的 ListResult<T>。 */
public record PageResult<T>(List<T> list, long total) {
}
