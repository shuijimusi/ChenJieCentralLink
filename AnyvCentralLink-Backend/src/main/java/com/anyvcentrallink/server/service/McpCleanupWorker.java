package com.anyvcentrallink.server.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

/** MCP 会话 / 临时文件定时清理，清理时长由页面参数 mcp.cleanup_minutes 控制。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class McpCleanupWorker {

    private final McpService mcpService;

    @Scheduled(fixedDelayString = "${anyvcentrallink.mcp.cleanup-interval-ms:600000}", initialDelay = 60000)
    public void cleanup() {
        int minutes = mcpService.intSetting("mcp.cleanup_minutes", 1440);
        if (minutes <= 0) {
            return;
        }
        File scriptDir = mcpService.scriptDir();
        Path sessions = scriptDir.toPath().resolve("sessions");
        if (!Files.isDirectory(sessions)) {
            return;
        }
        Instant threshold = Instant.now().minus(minutes, ChronoUnit.MINUTES);
        try (var stream = Files.list(sessions)) {
            stream.filter(Files::isRegularFile).forEach(file -> {
                try {
                    if (Files.getLastModifiedTime(file).toInstant().isBefore(threshold)) {
                        Files.deleteIfExists(file);
                    }
                } catch (Exception e) {
                    log.debug("清理 MCP 会话文件失败 {}: {}", file, e.getMessage());
                }
            });
        } catch (Exception e) {
            log.debug("扫描 MCP 会话目录失败: {}", e.getMessage());
        }
    }
}
