package com.anyvcentrallink.server.service.connect;

import lombok.RequiredArgsConstructor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 中控连接作业调度器（spec40）：每 10 秒扫描一次在线作业，按 cron 触发执行。
 */
@Component
@RequiredArgsConstructor
public class ConnectJobScheduler {

    private final ConnectRuntimeService runtime;

    @Scheduled(fixedDelay = 10000, initialDelay = 20000)
    public void tick() {
        try {
            runtime.runDueJobs();
        } catch (Exception ignored) {
            // 单次调度异常不中断后续轮询
        }
    }
}
