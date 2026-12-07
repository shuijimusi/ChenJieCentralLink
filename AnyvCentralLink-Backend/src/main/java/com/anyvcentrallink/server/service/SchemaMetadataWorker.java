package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.DataConnectionEntity;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 库表结构定时增量同步：让 ER 关系图接近实时。
 * 只同步结构元数据，不写数据源数据，也不拉取任何业务数据行。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class SchemaMetadataWorker {

    private final DataConnectionRepository connectionRepository;
    private final SchemaMetadataService schemaMetadataService;

    @Scheduled(fixedDelayString = "${anyvcentrallink.schema.metadata-interval-ms:600000}", initialDelay = 90000)
    public void syncAll() {
        // 同一个库可能配了多条连接（如 CDC、总线），结构只按库同步一次
        java.util.Set<String> synced = new java.util.HashSet<>();
        for (DataConnectionEntity connection : connectionRepository.findAll()) {
            if ("internal".equalsIgnoreCase(connection.getCategory())) {
                continue;
            }
            String database = connection.getDatabase();
            if (database == null || database.isBlank() || !synced.add(database.toLowerCase())) {
                continue;
            }
            try {
                java.util.Map<String, Object> result = schemaMetadataService.sync(connection.getId());
                log.info("库表结构同步完成 {}: 业务表 {} 张 / 字段 {} 个 / 关系 {} 条（变更 {}）",
                        database, result.get("tables"), result.get("columns"), result.get("relations"),
                        result.get("added"));
            } catch (Exception e) {
                log.warn("库表结构同步失败 {}: {}", connection.getName(), e.getMessage());
            }
        }
    }
}
