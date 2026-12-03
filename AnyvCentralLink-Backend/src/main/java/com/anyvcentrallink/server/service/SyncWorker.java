package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.util.concurrent.atomic.AtomicBoolean;

/** 轻量 MQ 消费者 + 增量同步调度（仅 CDC）。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SyncWorker {

    private final LightMqService lightMq;
    private final SourceSyncService sourceSyncService;
    private final SubscriptionSyncService subscriptionSyncService;
    private final DataSourceTableRepository tableRepository;
    private final DataConnectionRepository connectionRepository;

    private final AtomicBoolean running = new AtomicBoolean(true);
    private Thread consumer;

    @PostConstruct
    public void start() {
        consumer = new Thread(this::loop, "source-sync-worker");
        consumer.setDaemon(true);
        consumer.start();
    }

    @PreDestroy
    public void stop() {
        running.set(false);
        if (consumer != null) {
            consumer.interrupt();
        }
    }

    private void loop() {
        while (running.get()) {
            try {
                LightMqService.SyncMessage message = lightMq.take();
                sourceSyncService.execute(message.tableId(), message.type());
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e) {
                log.warn("轻量 MQ 消费失败: {}", e.getMessage());
            }
        }
    }

    /** 服务重启后自动恢复上次未完成的首次全量（pending / running），避免接入后一直不开始同步。 */
    @EventListener(ApplicationReadyEvent.class)
    public void recoverInterruptedSync() {
        int count = 0;
        for (DataSourceTableEntity table : tableRepository.findAll()) {
            // 历史版本把数据表默认放进了“与库同名”的文件夹，启动时迁回数据库根目录
            if (table.getDatabaseName() != null && table.getDatabaseName().equals(table.getFolder())) {
                table.setFolder("");
                table.setUpdatedAt(TimeUtil.now());
                tableRepository.save(table);
            }
            // 历史数据迁移：订阅发布/触发器/事务复制统一归一到 CDC，首次全量会先 enable CDC
            if (isLegacySyncMode(table.getSyncMode())) {
                table.setSyncMode("CDC");
                table.setCdcEnabled(false);
                table.setCdcCaptureInstance(null);
                table.setCdcFromLsn(null);
                table.setSyncStatus("pending");
                table.setUpdatedAt(TimeUtil.now());
                tableRepository.save(table);
            }
            String previousError = table.getLastError() == null ? "" : table.getLastError();
            boolean unrecoverable = previousError.contains("数据连接不存在")
                    || previousError.contains("对象名")
                    || previousError.contains("无效");
            // CDC 尚未开启的表（含刚开启库级 CDC 后重启）重新走一次全量；源表已不存在的孤儿记录不再重试
            if (!unrecoverable
                    && "CDC".equalsIgnoreCase(table.getSyncMode())
                    && !Boolean.TRUE.equals(table.getCdcEnabled())) {
                table.setSyncStatus("pending");
                table.setUpdatedAt(TimeUtil.now());
                tableRepository.save(table);
            }
            String status = table.getSyncStatus();
            if ("pending".equals(status) || "running".equals(status)) {
                // 数据连接已被删除时不再反复投递，避免每次启动写一条“连接不存在”失败日志
                if (!connectionRepository.existsById(table.getConnectionId())) {
                    table.setSyncStatus("failed");
                    table.setLastError("数据连接不存在，已停止同步");
                    table.setUpdatedAt(TimeUtil.now());
                    tableRepository.save(table);
                    continue;
                }
                lightMq.publish(table.getId(), "FULL");
                count++;
            }
        }
        if (count > 0) {
            log.info("启动恢复：已重新投递 {} 张未完成首次全量的数据表", count);
        }
    }

    /** 历史版本遗留的订阅发布 / 触发器 / 事务复制同步方式。 */
    private boolean isLegacySyncMode(String mode) {
        if (mode == null) {
            return false;
        }
        return "PUBSUB".equalsIgnoreCase(mode)
                || "SUB_TRIGGER".equalsIgnoreCase(mode)
                || "SUB_REPLICATION".equalsIgnoreCase(mode);
    }

    /** 按每张表配置的采集间隔把增量订阅投递到轻量 MQ。 */
    @Scheduled(fixedDelayString = "${anyvcentrallink.datasource.poll-tick-ms:5000}", initialDelay = 20000)
    public void schedule() {
        long now = System.currentTimeMillis();
        for (DataSourceTableEntity table : tableRepository.findAll()) {
            if (sourceSyncService.isRunning(table.getId())) {
                continue;
            }
            if (!subscriptionSyncService.isEnabled(table)) {
                continue;
            }
            long interval = Math.max(subscriptionSyncService.intervalSeconds(table), 1) * 1000L;
            if (now - subscriptionSyncService.lastPollMillis(table) < interval) {
                continue;
            }
            lightMq.publish(table.getId(), "SUB");
        }
    }
}
