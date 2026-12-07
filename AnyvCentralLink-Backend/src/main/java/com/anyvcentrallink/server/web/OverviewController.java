package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.AuditLogEntity;
import com.anyvcentrallink.server.repository.AuditLogRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataSourceTableRepository;
import com.anyvcentrallink.server.repository.DataTableRepository;
import com.anyvcentrallink.server.repository.McpServiceRepository;
import com.anyvcentrallink.server.repository.PublishRecordRepository;
import com.anyvcentrallink.server.repository.RoleRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/overview")
@RequiredArgsConstructor
public class OverviewController {

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final DataTableRepository dataTableRepository;
    private final DataConnectionRepository connectionRepository;
    private final DataSourceTableRepository sourceTableRepository;
    private final PublishRecordRepository publishRecordRepository;
    private final McpServiceRepository mcpServiceRepository;
    private final AuditLogRepository auditLogRepository;

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        long activeUsers = userRepository.countByStatus("active");
        List<AuditLogEntity> recentAudits = auditLogRepository.findTop5ByOrderByTimeDesc();

        long pendingUsers = userRepository.countByStatus("pending");
        long pendingPublish = publishRecordRepository.countByStatus("pending");
        long failedSync = sourceTableRepository.countBySyncStatus("failed");

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("users", userRepository.count());
        body.put("activeUsers", activeUsers);
        body.put("pendingUsers", pendingUsers);
        body.put("roles", roleRepository.count());
        body.put("tables", dataTableRepository.count());
        long connections = connectionRepository.findAll().stream()
                .filter(item -> !"internal".equalsIgnoreCase(item.getCategory()))
                .count();
        body.put("connections", connections);
        body.put("published", publishRecordRepository.countByStatus("published"));
        body.put("pendingPublish", pendingPublish);
        body.put("mcpOnline", mcpServiceRepository.countByStatus("online"));
        body.put("failedSync", failedSync);
        // spec176：待办不再写死 0，按真实待处理数据生成
        List<Map<String, Object>> todos = new ArrayList<>();
        if (pendingUsers > 0) {
            todos.add(todo("待审核用户", pendingUsers, "/settings/users"));
        }
        if (pendingPublish > 0) {
            todos.add(todo("待发布应用", pendingPublish, "/app-publish-manage"));
        }
        if (failedSync > 0) {
            todos.add(todo("同步失败的数据源表", failedSync, "/dataspace/data-center/sync-logs"));
        }
        body.put("todos", todos);
        body.put("recentAudits", recentAudits);
        return body;
    }

    private Map<String, Object> todo(String title, long count, String path) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("title", title);
        item.put("count", count);
        item.put("path", path);
        return item;
    }
}
