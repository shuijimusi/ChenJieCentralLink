package com.anyvcentrallink.server.common;

import com.anyvcentrallink.server.entity.DataConnectionEntity;

/**
 * 数据源增量同步方式：
 * CDC —— SQL Server 变更数据捕获；
 * 订阅发布 —— 触发器变更订阅表（变更表与业务表同库，不创建副本库/分发库）；
 * WATERMARK —— 主键水位（未配置同步方式时的兜底）。
 */
public final class SyncMode {

    public static final String CDC = "CDC";
    public static final String PUBSUB = "PUBSUB";
    public static final String SUB_TRIGGER = "SUB_TRIGGER";
    /** 历史事务复制模式（已下线，仅用于识别旧配置后回退）。 */
    public static final String SUB_REPLICATION = "SUB_REPLICATION";
    public static final String WATERMARK = "WATERMARK";

    private SyncMode() {
    }

    /** 单库模式下只保留触发器订阅，事务复制不再创建副本库与分发库。 */
    public static boolean isSubscription(String mode) {
        return SUB_TRIGGER.equals(mode);
    }

    /** 连接级配置解析为表级实际执行方式，历史连接（未配置或旧事务复制）统一回退触发器订阅。 */
    public static String resolve(DataConnectionEntity conn) {
        if (conn == null) {
            return CDC;
        }
        if (PUBSUB.equalsIgnoreCase(conn.getSyncMode())) {
            String type = conn.getPubsubType();
            if (SUB_TRIGGER.equalsIgnoreCase(type)) {
                return SUB_TRIGGER;
            }
            return SUB_TRIGGER;
        }
        return CDC;
    }

    public static String label(String mode) {
        if (SUB_TRIGGER.equals(mode)) {
            return "订阅发布（触发器）";
        }
        if (CDC.equals(mode)) {
            return "CDC";
        }
        return "主键水位";
    }
}
