package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.entity.SyncConfigEntity;
import com.anyvcentrallink.server.repository.SyncConfigRepository;
import com.anyvcentrallink.server.service.SyncConfigService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.List;

/** ERP 用户 / 权限同步配置。 */
@RestController
@RequestMapping("/api/sync-configs")
@RequiredArgsConstructor
public class SyncConfigController {

    private final SyncConfigRepository repo;
    private final SyncConfigService syncConfigService;

    @GetMapping
    public List<SyncConfigEntity> list() {
        return repo.findAll();
    }

    @PostMapping
    public SyncConfigEntity create(@RequestBody SyncConfigEntity body) {
        body.setId("sc" + System.currentTimeMillis());
        if (body.getName() == null || body.getName().isBlank()) {
            body.setName("ERP 同步配置");
        }
        if (body.getSyncType() == null || body.getSyncType().isBlank()) {
            body.setSyncType("user");
        }
        if (body.getEnabled() == null) {
            body.setEnabled(true);
        }
        body.setLastSyncAt(null);
        body.setLastMessage(null);
        body.setUpdatedAt(TimeUtil.now());
        return repo.save(body);
    }

    @PutMapping("/{id}")
    public SyncConfigEntity update(@PathVariable String id, @RequestBody SyncConfigEntity body) {
        SyncConfigEntity existing = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "同步配置不存在: " + id));
        body.setId(null);
        body.setLastSyncAt(null);
        body.setLastMessage(null);
        MergeUtil.copyNonNull(body, existing);
        existing.setUpdatedAt(TimeUtil.now());
        return repo.save(existing);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        repo.deleteById(id);
    }

    @PostMapping("/{id}/run")
    public SyncConfigEntity run(@PathVariable String id) {
        SyncConfigEntity result = syncConfigService.run(id);
        if (result == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "同步配置不存在: " + id);
        }
        return result;
    }

    @PostMapping("/run-enabled")
    public List<SyncConfigEntity> runEnabled() {
        List<SyncConfigEntity> results = new ArrayList<>();
        for (SyncConfigEntity config : repo.findAll()) {
            if (Boolean.TRUE.equals(config.getEnabled())) {
                results.add(syncConfigService.run(config.getId()));
            }
        }
        return results;
    }
}
