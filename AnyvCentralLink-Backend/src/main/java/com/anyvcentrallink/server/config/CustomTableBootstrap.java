package com.anyvcentrallink.server.config;

import com.anyvcentrallink.server.service.CustomTableService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.ApplicationArguments;
import org.springframework.stereotype.Component;

/**
 * 启动即开启自建数据同步：确保平台自建数据库连接存在，并把所有自建表重新挂到
 * 「订阅发布（触发器）」增量链路上；后续新增表由 CustomTableService 建表时自动开启。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CustomTableBootstrap implements ApplicationRunner {

    private final CustomTableService customTableService;

    @Override
    public void run(ApplicationArguments args) {
        try {
            customTableService.bootstrap();
            log.info("自建数据同步初始化完成");
        } catch (Exception e) {
            log.warn("自建数据同步初始化失败: {}", e.getMessage());
        }
    }
}
