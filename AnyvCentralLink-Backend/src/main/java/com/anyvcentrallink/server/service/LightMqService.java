package com.anyvcentrallink.server.service;

import org.springframework.stereotype.Component;

import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * 内置轻量 MQ：数据源全量 / CDC 增量事件先入队，由单一消费者顺序落盘，
 * 避免多线程同时写同一个 pkl。
 */
@Component
public class LightMqService {

    public record SyncMessage(String tableId, String type) {
    }

    private final BlockingQueue<SyncMessage> queue = new LinkedBlockingQueue<>(10000);

    public boolean publish(String tableId, String type) {
        return queue.offer(new SyncMessage(tableId, type));
    }

    public SyncMessage take() throws InterruptedException {
        return queue.take();
    }

    public int size() {
        return queue.size();
    }
}
