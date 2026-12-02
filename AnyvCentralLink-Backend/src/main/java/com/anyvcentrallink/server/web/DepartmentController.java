package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DepartmentEntity;
import com.anyvcentrallink.server.repository.DepartmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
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

@RestController
@RequestMapping("/api/departments")
@RequiredArgsConstructor
public class DepartmentController {

    private final DepartmentRepository repo;

    @GetMapping
    public List<DepartmentEntity> list() {
        return repo.findAll(Sort.by(Sort.Direction.ASC, "createdAt").and(Sort.by(Sort.Direction.ASC, "id")));
    }

    @PostMapping
    public DepartmentEntity create(@RequestBody DepartmentEntity body) {
        body.setId(null);
        body.setId("d" + System.currentTimeMillis());
        if (body.getName() == null || body.getName().isBlank()) {
            body.setName("新部门");
        }
        if (body.getLeader() == null) {
            body.setLeader("");
        }
        if (body.getMemberCount() == null) {
            body.setMemberCount(0);
        }
        if (body.getCreatedAt() == null) {
            body.setCreatedAt(TimeUtil.today());
        }
        return repo.save(body);
    }

    @PutMapping
    public DepartmentEntity update(@RequestBody DepartmentEntity body) {
        if (body.getId() == null || body.getId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id 不能为空");
        }
        return updateById(body.getId(), body);
    }

    @PutMapping("/{id}")
    public DepartmentEntity updateById(@PathVariable String id, @RequestBody DepartmentEntity body) {
        DepartmentEntity existing = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "部门不存在: " + id));
        return repo.save(MergeUtil.copyNonNull(body, existing));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id) {
        repo.deleteById(id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteByQuery(@RequestParam String id) {
        repo.deleteById(id);
    }
}
