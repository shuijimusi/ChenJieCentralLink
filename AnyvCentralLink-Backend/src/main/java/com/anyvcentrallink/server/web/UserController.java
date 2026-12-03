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
        // MergeUtil 会直接改 existing，所以先记录合并前的身份标记
        boolean wasBuiltinAdmin = existing.getUsername() != null
                && ADMIN_USERNAME.equalsIgnoreCase(existing.getUsername().trim());
        boolean wasAdmin = isAdminUser(existing);
        UserEntity merged = MergeUtil.copyNonNull(body, existing);
        guardUpdate(wasBuiltinAdmin, wasAdmin, merged);
        return repo.save(merged);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable Integer id) {
        UserEntity user = repo.findById(id).orElseThrow(() -> notFound(id));
        guardDelete(user);
        repo.deleteById(id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteByQuery(@RequestParam Integer id) {
        UserEntity user = repo.findById(id).orElseThrow(() -> notFound(id));
        guardDelete(user);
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

    /** 内置 admin 用户名：不允许删除、不允许改名、不允许取消管理员角色。 */
    private static final String ADMIN_USERNAME = "admin";
    /** 平台管理员角色名（用户管理页「设为管理员」写入的值）。 */
    private static final String ADMIN_ROLE = "管理员";

    private boolean hasAdminRole(UserEntity user) {
        return user.getRoles() != null && user.getRoles().stream()
                .anyMatch(role -> role != null && ADMIN_ROLE.equals(role.trim()));
    }

    private boolean isAdminUser(UserEntity user) {
        return (user.getUsername() != null && ADMIN_USERNAME.equalsIgnoreCase(user.getUsername().trim()))
                || hasAdminRole(user);
    }

    private long adminCount() {
        return repo.findAll().stream().filter(this::isAdminUser).count();
    }

    /** 删除前校验：admin 不可删；管理员角色用户至少要保留一个。 */
    private void guardDelete(UserEntity user) {
        if (user.getUsername() != null && ADMIN_USERNAME.equalsIgnoreCase(user.getUsername().trim())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "admin 用户不允许删除");
        }
        if (isAdminUser(user) && adminCount() <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "至少保留一个管理员用户");
        }
    }

    /** 更新前校验：admin 不可改名、不可取消管理员角色；管理员角色至少要保留一个。 */
    private void guardUpdate(boolean wasBuiltinAdmin, boolean wasAdmin, UserEntity merged) {
        if (wasBuiltinAdmin) {
            if (merged.getUsername() == null || !ADMIN_USERNAME.equalsIgnoreCase(merged.getUsername().trim())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "admin 用户不允许改名");
            }
            if (!hasAdminRole(merged)) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "admin 用户不能取消管理员角色");
            }
            return;
        }
        if (wasAdmin && !isAdminUser(merged) && adminCount() <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "至少保留一个管理员用户");
        }
    }
}
