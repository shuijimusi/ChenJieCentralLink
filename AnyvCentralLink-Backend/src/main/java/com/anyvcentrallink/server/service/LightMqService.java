package com.anyvcentrallink.server.service;

import org.springframework.stereotype.Component;

import java.util.concurrent.LinkedBlockingDeque;

/**
 * 内置轻量 MQ：数据源全量 / CDC 增量事件先入队，由单一消费者顺序落盘，
 * 避免多线程同时写同一个 pkl。
 * <p>
 * 查询入口（应用 / MCP / 企业数据 SQL）自动触发的首次全量插到队首，优先于排队的常规任务消费。
 */
@Component
public class LightMqService {

    public record SyncMessage(String tableId, String type) {
    }

    private final LinkedBlockingDeque<SyncMessage> queue = new LinkedBlockingDeque<>(10000);

    public boolean publish(String tableId, String type) {
        return queue.offerLast(new SyncMessage(tableId, type));
    }

    /** 优先投递（插队）：查询入口等待数据时使用。 */
    public boolean publishPriority(String tableId, String type) {
        return queue.offerFirst(new SyncMessage(tableId, type));
    }

    public SyncMessage take() throws InterruptedException {
        return queue.takeFirst();
    }

    public int size() {
        return queue.size();
    }
}
