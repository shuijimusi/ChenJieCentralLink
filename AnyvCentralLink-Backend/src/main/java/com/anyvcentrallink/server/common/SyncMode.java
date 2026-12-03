package com.anyvcentrallink.server.common;

import com.anyvcentrallink.server.entity.DataConnectionEntity;

/**
 * 数据源增量同步方式：只保留 CDC（SQL Server 变更数据捕获）；
 * WATERMARK（主键水位）仅在未配置增量方式时作为兜底。
 */
public final class SyncMode {

    public static final String CDC = "CDC";
    public static final String WATERMARK = "WATERMARK";

    private SyncMode() {
    }

    /** 连接级配置解析为表级实际执行方式：统一走 CDC。 */
    public static String resolve(DataConnectionEntity conn) {
        return CDC;
    }

    public static String label(String mode) {
        return CDC;
    }
}
