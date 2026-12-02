package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.McpServiceEntity;
import com.anyvcentrallink.server.repository.McpServiceRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api/mcp-services")
@RequiredArgsConstructor
public class McpServiceController {

    private final McpServiceRepository repo;

    @GetMapping
    public List<McpServiceEntity> list() {
        return repo.findAll(Sort.by(Sort.Direction.DESC, "publishedAt"));
    }

    @PostMapping("/{id}/toggle")
    public McpServiceEntity toggle(@PathVariable String id) {
        McpServiceEntity service = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "MCP 服务不存在: " + id));
        service.setStatus("online".equals(service.getStatus()) ? "offline" : "online");
        if ("online".equals(service.getStatus())) {
            service.setPublishedAt(TimeUtil.now());
        }
        return repo.save(service);
    }
}
