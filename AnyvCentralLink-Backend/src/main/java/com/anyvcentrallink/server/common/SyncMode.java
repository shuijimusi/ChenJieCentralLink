package com.anyvcentrallink.server.common;

import com.anyvcentrallink.server.entity.DataConnectionEntity;

/**
 * 数据源增量同步方式：
 * CDC —— SQL Server 变更数据捕获；
 * 订阅发布 —— 两种落地方式：
 *   SUB_TRIGGER：触发器 + 同库变更表（不建副本库/分发库）；
 *   SUB_REPLICATION：SQL Server 原生事务复制（自动建副本库、分发库、发布与推送订阅）；
 * WATERMARK —— 主键水位（未配置同步方式时的兜底）。
 */
public final class SyncMode {

    public static final String CDC = "CDC";
    public static final String PUBSUB = "PUBSUB";
    public static final String SUB_TRIGGER = "SUB_TRIGGER";
    public static final String SUB_REPLICATION = "SUB_REPLICATION";
    public static final String WATERMARK = "WATERMARK";

    private SyncMode() {
    }

    /** 订阅发布包含触发器和事务复制两种实现。 */
    public static boolean isSubscription(String mode) {
        return SUB_TRIGGER.equals(mode) || SUB_REPLICATION.equals(mode);
    }

    /** 连接级配置解析为表级实际执行方式；历史连接未配置发布方式时按触发器处理。 */
    public static String resolve(DataConnectionEntity conn) {
        if (conn == null) {
            return CDC;
        }
        if (PUBSUB.equalsIgnoreCase(conn.getSyncMode())) {
            String type = conn.getPubsubType();
            if (SUB_REPLICATION.equalsIgnoreCase(type)) {
                return SUB_REPLICATION;
            }
            return SUB_TRIGGER;
        }
        return CDC;
    }

    public static String label(String mode) {
        if (SUB_REPLICATION.equals(mode)) {
            return "订阅发布（事务复制）";
        }
        if (SUB_TRIGGER.equals(mode)) {
            return "订阅发布（触发器）";
        }
        if (CDC.equals(mode)) {
            return "CDC";
        }
        return "主键水位";
    }
}
