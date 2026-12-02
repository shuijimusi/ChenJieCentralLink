package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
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

import java.util.ArrayList;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository repo;

    @GetMapping
    public PageResult<UserEntity> list(@RequestParam(defaultValue = "1") int page,
                                       @RequestParam(defaultValue = "10") int pageSize,
                                       @RequestParam(required = false) String keyword,
                                       @RequestParam(required = false) String status) {
        Specification<UserEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "username", "realname", "mobile", "email", "department"));
        }
        if (Filters.present(status)) {
            String value = status.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), value));
        }
        Page<UserEntity> result = repo.findAll(spec, PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "id")));
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @GetMapping("/{id}")
    public UserEntity get(@PathVariable Integer id) {
        return repo.findById(id).orElseThrow(() -> notFound(id));
    }

    @PostMapping
    public UserEntity create(@RequestBody UserEntity body) {
        body.setId(null);
        if (body.getUsername() == null || body.getUsername().isBlank()) {
            body.setUsername("user" + System.currentTimeMillis());
        }
        if (body.getRealname() == null) {
            body.setRealname("新成员");
        }
        if (body.getMobile() == null) {
            body.setMobile("");
        }
        if (body.getEmail() == null) {
            body.setEmail("");
        }
        if (body.getDepartment() == null) {
            body.setDepartment("单证部");
        }
        if (body.getRoles() == null) {
            body.setRoles(new ArrayList<>());
        }
        if (body.getStatus() == null) {
            body.setStatus("active");
        }
        if (body.getLastLogin() == null) {
            body.setLastLogin("-");
        }
        if (body.getCreatedAt() == null) {
            body.setCreatedAt(TimeUtil.today());
        }
        return repo.save(body);
    }

    @PutMapping
    public UserEntity update(@RequestBody UserEntity body) {
        if (body.getId() == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id 不能为空");
        }
        return updateById(body.getId(), body);
    }

    @PutMapping("/{id}")
    public UserEntity updateById(@PathVariable Integer id, @RequestBody UserEntity body) {
        UserEntity existing = repo.findById(id).orElseThrow(() -> notFound(id));
        return repo.save(MergeUtil.copyNonNull(body, existing));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Integer id) {
        repo.deleteById(id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteByQuery(@RequestParam Integer id) {
        repo.deleteById(id);
    }

    @PostMapping("/{id}/approve")
    public UserEntity approve(@PathVariable Integer id) {
        UserEntity user = repo.findById(id).orElseThrow(() -> notFound(id));
        user.setStatus("active");
        if (user.getLastLogin() == null) {
            user.setLastLogin("-");
        }
        return repo.save(user);
    }

    private static ResponseStatusException notFound(Integer id) {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "用户不存在: " + id);
    }
}
