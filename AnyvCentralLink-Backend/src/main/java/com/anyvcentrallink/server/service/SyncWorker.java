package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DataSourceTableEntity;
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

/** 轻量 MQ 消费者 + 增量订阅调度（CDC / 触发器订阅 / 事务复制）。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SyncWorker {

    private final LightMqService lightMq;
    private final SourceSyncService sourceSyncService;
    private final SubscriptionSyncService subscriptionSyncService;
    private final DataSourceTableRepository tableRepository;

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
            String status = table.getSyncStatus();
            if ("pending".equals(status) || "running".equals(status)) {
                lightMq.publish(table.getId(), "FULL");
                count++;
            }
        }
        if (count > 0) {
            log.info("启动恢复：已重新投递 {} 张未完成首次全量的数据表", count);
        }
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
