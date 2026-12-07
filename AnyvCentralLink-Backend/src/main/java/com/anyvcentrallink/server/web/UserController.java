package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.DepartmentEntity;
import com.anyvcentrallink.server.entity.RoleEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.DepartmentRepository;
import com.anyvcentrallink.server.repository.RoleRepository;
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
import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserRepository repo;
    private final DepartmentRepository departmentRepository;
    private final RoleRepository roleRepository;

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
        if (body.getAdmin() == null) {
            body.setAdmin(false);
        }
        body.setUsername(body.getUsername().trim());
        body.setRealname(body.getRealname().trim());
        body.setDepartment(ensureDepartment(body.getDepartment()));
        body.setRoles(ensureRoles(body.getRoles()));
        requireUnique(body, true);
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
        String oldRealname = existing.getRealname() == null ? "" : existing.getRealname().trim();
        UserEntity merged = MergeUtil.copyNonNull(body, existing);
        guardUpdate(wasBuiltinAdmin, wasAdmin, merged);
        merged.setUsername(merged.getUsername() == null ? null : merged.getUsername().trim());
        merged.setRealname(merged.getRealname() == null ? null : merged.getRealname().trim());
        merged.setDepartment(ensureDepartment(merged.getDepartment()));
        merged.setRoles(ensureRoles(merged.getRoles()));
        // 历史数据里可能有重名：姓名没改时不回查重名，避免存量用户无法编辑
        boolean realnameChanged = !oldRealname.equalsIgnoreCase(
                merged.getRealname() == null ? "" : merged.getRealname().trim());
        requireUnique(merged, realnameChanged);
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

    /** 内置 admin 用户名：不允许删除、不允许改名、不允许取消管理员身份。 */
    private static final String ADMIN_USERNAME = "admin";
    /** 历史管理员角色名，spec177 起仅用于剔除残留角色值。 */
    private static final String ADMIN_ROLE = "管理员";

    private boolean isAdminUser(UserEntity user) {
        return (user.getUsername() != null && ADMIN_USERNAME.equalsIgnoreCase(user.getUsername().trim()))
                || Boolean.TRUE.equals(user.getAdmin());
    }

    /** spec177：角色列不再承载管理员身份，「管理员」角色名一律剔除。 */
    private List<String> sanitizeRoles(List<String> roles) {
        if (roles == null) {
            return new ArrayList<>();
        }
        List<String> cleaned = new ArrayList<>();
        for (String role : roles) {
            if (role == null || role.isBlank()) {
                continue;
            }
            String value = role.trim();
            if (ADMIN_ROLE.equals(value) || "admin".equalsIgnoreCase(value)) {
                continue;
            }
            if (!cleaned.contains(value)) {
                cleaned.add(value);
            }
        }
        return cleaned;
    }

    /** spec177：用户名唯一、姓名唯一（忽略大小写与首尾空格）。 */
    private void requireUnique(UserEntity user, boolean checkRealname) {
        String username = user.getUsername() == null ? "" : user.getUsername().trim();
        String realname = user.getRealname() == null ? "" : user.getRealname().trim();
        if (username.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入用户名");
        }
        if (realname.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请输入姓名");
        }
        repo.findAll().stream()
                .filter(other -> user.getId() == null || !user.getId().equals(other.getId()))
                .forEach(other -> {
                    if (other.getUsername() != null && username.equalsIgnoreCase(other.getUsername().trim())) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "用户名「" + username + "」已存在");
                    }
                    if (checkRealname && other.getRealname() != null
                            && realname.equalsIgnoreCase(other.getRealname().trim())) {
                        throw new ResponseStatusException(HttpStatus.CONFLICT,
                                "姓名「" + realname + "」已存在（用户名 " + other.getUsername() + "）");
                    }
                });
    }

    /** spec177：部门不存在时自动新建，返回可用部门名。 */
    private String ensureDepartment(String department) {
        String name = department == null ? "" : department.trim();
        if (name.isEmpty()) {
            return "";
        }
        return departmentRepository.findFirstByNameIgnoreCase(name)
                .map(DepartmentEntity::getName)
                .orElseGet(() -> {
                    DepartmentEntity entity = new DepartmentEntity();
                    entity.setId("d" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
                    entity.setName(name);
                    entity.setParentId("");
                    entity.setLeader("");
                    entity.setMemberCount(0);
                    entity.setOrderNum(0);
                    entity.setAncestors("");
                    entity.setStatus("0");
                    entity.setCreatedAt(TimeUtil.now());
                    departmentRepository.save(entity);
                    return name;
                });
    }

    /** spec177：角色不存在时自动新建，返回可关联的角色名列表（管理员不落成角色）。 */
    private List<String> ensureRoles(List<String> roles) {
        List<String> cleaned = sanitizeRoles(roles);
        for (String name : cleaned) {
            if (roleRepository.findFirstByNameIgnoreCase(name).isPresent()) {
                continue;
            }
            RoleEntity entity = new RoleEntity();
            entity.setId("r" + UUID.randomUUID().toString().replace("-", "").substring(0, 12));
            entity.setName(name);
            entity.setCode("role_" + UUID.randomUUID().toString().replace("-", "").substring(0, 8));
            entity.setDescription("");
            entity.setMemberCount(0);
            entity.setPermissionCount(0);
            entity.setBuiltin(false);
            entity.setUpdatedAt(TimeUtil.now());
            roleRepository.save(entity);
        }
        return cleaned;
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

    /** 更新前校验：admin 不可改名、不可取消管理员身份；至少保留一个管理员。 */
    private void guardUpdate(boolean wasBuiltinAdmin, boolean wasAdmin, UserEntity merged) {
        if (wasBuiltinAdmin) {
            if (merged.getUsername() == null || !ADMIN_USERNAME.equalsIgnoreCase(merged.getUsername().trim())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "admin 用户不允许改名");
            }
            if (!Boolean.TRUE.equals(merged.getAdmin())) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "admin 用户不能取消管理员身份");
            }
            return;
        }
        if (wasAdmin && !isAdminUser(merged) && adminCount() <= 1) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "至少保留一个管理员用户");
        }
    }
}
