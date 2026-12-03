package com.anyvcentrallink.server.common;

import com.anyvcentrallink.server.entity.DataConnectionEntity;

/**
 * 数据源增量同步方式：
 * CDC —— SQL Server 变更数据捕获；
 * 订阅发布 —— 同库触发器 + 变更表（SUB_TRIGGER），不建副本库/分发库；
 * SUB_REPLICATION —— 历史遗留的事务复制，已下架（spec107：本平台不需要从库），
 *                    解析时一律回落为 SUB_TRIGGER，不再创建任何复制对象；
 * WATERMARK —— 主键水位（未配置同步方式时的兜底）。
 */
public final class SyncMode {

    public static final String CDC = "CDC";
    public static final String PUBSUB = "PUBSUB";
    public static final String SUB_TRIGGER = "SUB_TRIGGER";
    /** 已下架：仅为兼容历史数据中的取值保留常量。 */
    public static final String SUB_REPLICATION = "SUB_REPLICATION";
    public static final String WATERMARK = "WATERMARK";

    private SyncMode() {
    }

    /** 订阅发布：历史上包含触发器与事务复制，现只保留触发器。 */
    public static boolean isSubscription(String mode) {
        return SUB_TRIGGER.equals(mode) || SUB_REPLICATION.equals(mode);
    }

    /** 连接级配置解析为表级实际执行方式；事务复制回落为同库触发器，历史连接未配置发布方式时按触发器处理。 */
    public static String resolve(DataConnectionEntity conn) {
        if (conn == null) {
            return CDC;
        }
        if (PUBSUB.equalsIgnoreCase(conn.getSyncMode())) {
            // 事务复制已停用：不管历史配置写的是什么，统一走同库触发器
            return SUB_TRIGGER;
        }
        return CDC;
    }

    public static String label(String mode) {
        if (SUB_REPLICATION.equals(mode)) {
            return "订阅发布（触发器）";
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
