package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SysConfigEntity;
import com.anyvcentrallink.server.repository.SysConfigRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

/** 参数设置（若依 sys_config）。 */
@RestController
@RequestMapping("/api/system/configs")
@RequiredArgsConstructor
public class SysConfigController {

    private final SysConfigRepository repo;

    @GetMapping
    public List<SysConfigEntity> list(@RequestParam(required = false) String keyword) {
        List<SysConfigEntity> all = repo.findAllByOrderByConfigIdAsc();
        if (keyword == null || keyword.isBlank()) {
            return all;
        }
        String kw = keyword.trim().toLowerCase();
        return all.stream()
                .filter(item -> contains(item.getConfigName(), kw)
                        || contains(item.getConfigKey(), kw)
                        || contains(item.getConfigValue(), kw))
                .toList();
    }

    @GetMapping("/value/{key}")
    public String value(@PathVariable String key) {
        return repo.findFirstByConfigKey(key).map(SysConfigEntity::getConfigValue).orElse("");
    }

    @PostMapping
    public SysConfigEntity create(@RequestBody SysConfigEntity body) {
        body.setConfigId(null);
        if (body.getConfigKey() == null || body.getConfigKey().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "参数键名不能为空");
        }
        if (repo.findFirstByConfigKey(body.getConfigKey()).isPresent()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "参数键名已存在");
        }
        if (body.getConfigType() == null) body.setConfigType("N");
        body.setCreateTime(TimeUtil.now());
        return repo.save(body);
    }

    @PutMapping("/{id}")
    public SysConfigEntity update(@PathVariable Integer id, @RequestBody SysConfigEntity body) {
        SysConfigEntity existing = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "参数不存在: " + id));
        body.setConfigId(existing.getConfigId());
        body.setCreateTime(existing.getCreateTime());
        body.setCreateBy(existing.getCreateBy());
        body.setUpdateTime(TimeUtil.now());
        return repo.save(MergeUtil.copyNonNull(body, existing));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Integer id) {
        repo.deleteById(id);
    }

    private boolean contains(String source, String keyword) {
        return source != null && source.toLowerCase().contains(keyword);
    }
}
