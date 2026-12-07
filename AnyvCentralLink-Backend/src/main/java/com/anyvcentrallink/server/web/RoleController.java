package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.RoleEntity;
import com.anyvcentrallink.server.entity.RolePermissionEntity;
import com.anyvcentrallink.server.repository.RolePermissionRepository;
import com.anyvcentrallink.server.repository.RoleRepository;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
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

@RestController
@RequestMapping("/api/roles")
@RequiredArgsConstructor
public class RoleController {

    private final RoleRepository repo;
    private final RolePermissionRepository rolePermissionRepository;

    @GetMapping
    public List<RoleEntity> list() {
        return repo.findAll(Sort.by(Sort.Direction.ASC, "id"));
    }

    @PostMapping
    public RoleEntity create(@RequestBody RoleEntity body) {
        body.setId(null);
        body.setId("r" + System.currentTimeMillis());
        if (body.getName() == null || body.getName().isBlank()) {
            body.setName("新角色");
        }
        guardAdminRoleName(body.getName());
        if (body.getCode() == null || body.getCode().isBlank()) {
            body.setCode("role_" + System.currentTimeMillis());
        }
        if (body.getDescription() == null) {
            body.setDescription("");
        }
        if (body.getMemberCount() == null) {
            body.setMemberCount(0);
        }
        if (body.getPermissionCount() == null) {
            body.setPermissionCount(0);
        }
        if (body.getBuiltin() == null) {
            body.setBuiltin(false);
        }
        body.setUpdatedAt(TimeUtil.now());
        return repo.save(body);
    }

    @PutMapping
    public RoleEntity update(@RequestBody RoleEntity body) {
        if (body.getId() == null || body.getId().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "id 不能为空");
        }
        return updateById(body.getId(), body);
    }

    @PutMapping("/{id}")
    public RoleEntity updateById(@PathVariable String id, @RequestBody RoleEntity body) {
        RoleEntity existing = find(id);
        if (body.getName() != null) {
            guardAdminRoleName(body.getName());
        }
        MergeUtil.copyNonNull(body, existing);
        existing.setUpdatedAt(TimeUtil.now());
        return repo.save(existing);
    }

    /** spec177：管理员是用户标记，不允许再建成角色。 */
    private static void guardAdminRoleName(String name) {
        String value = name == null ? "" : name.trim();
        if ("管理员".equals(value) || "超级管理员".equals(value) || "admin".equalsIgnoreCase(value)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "管理员已改为用户身份标记，不再作为角色；请在用户管理中打开「管理员」开关");
        }
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable String id) {
        rolePermissionRepository.deleteByRoleId(id);
        repo.deleteById(id);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteByQuery(@RequestParam String id) {
        rolePermissionRepository.deleteByRoleId(id);
        repo.deleteById(id);
    }

    @GetMapping("/{id}/permissions")
    public List<String> getPermissions(@PathVariable String id) {
        return rolePermissionRepository.findByRoleId(id).stream()
                .map(RolePermissionEntity::getPermissionKey)
                .toList();
    }

    /** 兼容前端直接传数组或 { keys: [] } / { permissions: [] } 两种载荷。 */
    @PutMapping("/{id}/permissions")
    @Transactional
    public List<String> savePermissions(@PathVariable String id, @RequestBody JsonNode body) {
        RoleEntity role = find(id);
        List<String> keys = extractKeys(body);
        rolePermissionRepository.deleteByRoleId(id);
        List<RolePermissionEntity> rows = new ArrayList<>();
        for (String key : keys) {
            if (key == null || key.isBlank()) {
                continue;
            }
            RolePermissionEntity row = new RolePermissionEntity();
            row.setRoleId(id);
            row.setPermissionKey(key);
            rows.add(row);
        }
        rolePermissionRepository.saveAll(rows);
        role.setPermissionCount(rows.size());
        role.setUpdatedAt(TimeUtil.now());
        repo.save(role);
        return keys;
    }

    private static List<String> extractKeys(JsonNode body) {
        List<String> keys = new ArrayList<>();
        if (body == null || body.isNull()) {
            return keys;
        }
        JsonNode array = body;
        if (body.isObject()) {
            array = body.has("keys") ? body.get("keys") : body.get("permissions");
        }
        if (array != null && array.isArray()) {
            array.forEach(node -> keys.add(node.asText()));
        }
        return keys;
    }

    private RoleEntity find(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "角色不存在: " + id));
    }
}
