package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.AuditLogEntity;
import com.anyvcentrallink.server.repository.AuditLogRepository;
import com.anyvcentrallink.server.repository.DataConnectionRepository;
import com.anyvcentrallink.server.repository.DataTableRepository;
import com.anyvcentrallink.server.repository.McpServiceRepository;
import com.anyvcentrallink.server.repository.PublishRecordRepository;
import com.anyvcentrallink.server.repository.RoleRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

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
    private final PublishRecordRepository publishRecordRepository;
    private final McpServiceRepository mcpServiceRepository;
    private final AuditLogRepository auditLogRepository;

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        long activeUsers = userRepository.countByStatus("active");
        List<AuditLogEntity> recentAudits = auditLogRepository.findTop5ByOrderByTimeDesc();

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("users", userRepository.count());
        body.put("activeUsers", activeUsers);
        body.put("pendingUsers", userRepository.countByStatus("pending"));
        body.put("roles", roleRepository.count());
        body.put("tables", dataTableRepository.count());
        body.put("connections", connectionRepository.count());
        body.put("published", publishRecordRepository.countByStatus("published"));
        body.put("pendingPublish", publishRecordRepository.countByStatus("pending"));
        body.put("mcpOnline", mcpServiceRepository.countByStatus("online"));
        body.put("knowledgeBases", 0);
        body.put("aiModels", 1);
        body.put("workUsers", activeUsers);
        body.put("seats", 30);
        body.put("recentAudits", recentAudits);
        return body;
    }
}
