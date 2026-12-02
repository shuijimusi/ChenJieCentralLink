package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SysPostEntity;
import com.anyvcentrallink.server.repository.SysPostRepository;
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

/** 岗位管理（若依 sys_post）。 */
@RestController
@RequestMapping("/api/system/posts")
@RequiredArgsConstructor
public class SysPostController {

    private final SysPostRepository repo;

    @GetMapping
    public List<SysPostEntity> list() {
        return repo.findAllByOrderByPostSortAscPostIdAsc();
    }

    @PostMapping
    public SysPostEntity create(@RequestBody SysPostEntity body) {
        body.setPostId(null);
        if (body.getPostName() == null || body.getPostName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "岗位名称不能为空");
        }
        if (body.getStatus() == null) body.setStatus("0");
        if (body.getPostSort() == null) body.setPostSort(0);
        body.setCreateTime(TimeUtil.now());
        return repo.save(body);
    }

    @PutMapping("/{id}")
    public SysPostEntity update(@PathVariable Integer id, @RequestBody SysPostEntity body) {
        SysPostEntity existing = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "岗位不存在: " + id));
        body.setPostId(existing.getPostId());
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
