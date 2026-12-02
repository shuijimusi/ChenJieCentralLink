package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SysNoticeEntity;
import com.anyvcentrallink.server.repository.SysNoticeRepository;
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

import java.util.List;

/** 通知公告（若依 sys_notice）。 */
@RestController
@RequestMapping("/api/system/notices")
@RequiredArgsConstructor
public class SysNoticeController {

    private final SysNoticeRepository repo;

    @GetMapping
    public List<SysNoticeEntity> list() {
        return repo.findAllByOrderByNoticeIdDesc();
    }

    @GetMapping("/{id}")
    public SysNoticeEntity get(@PathVariable Integer id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "公告不存在: " + id));
    }

    @PostMapping
    public SysNoticeEntity create(@RequestBody SysNoticeEntity body) {
        body.setNoticeId(null);
        if (body.getNoticeTitle() == null || body.getNoticeTitle().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "公告标题不能为空");
        }
        if (body.getNoticeType() == null) body.setNoticeType("1");
        if (body.getStatus() == null) body.setStatus("0");
        body.setCreateTime(TimeUtil.now());
        return repo.save(body);
    }

    @PutMapping("/{id}")
    public SysNoticeEntity update(@PathVariable Integer id, @RequestBody SysNoticeEntity body) {
        SysNoticeEntity existing = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "公告不存在: " + id));
        body.setNoticeId(existing.getNoticeId());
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
}
