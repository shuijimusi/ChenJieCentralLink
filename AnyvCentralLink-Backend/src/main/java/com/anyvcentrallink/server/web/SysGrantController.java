package com.anyvcentrallink.server.web;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 用户-角色、用户-岗位、角色-菜单授权（若依 sys_user_role / sys_user_post / sys_role_menu）。
 * 全部直接读写关联表，不做缓存。
 */
@RestController
@RequestMapping("/api/system/grants")
@RequiredArgsConstructor
public class SysGrantController {

    private final JdbcTemplate jdbcTemplate;

    public record UserGrantRequest(List<String> roles, List<Integer> postIds) {
    }

    public record RoleGrantRequest(List<Integer> menuIds) {
    }

    @GetMapping("/users")
    public List<Map<String, Object>> users() {
        List<Map<String, Object>> users = jdbcTemplate.query(
                "SELECT id, username, realname FROM users ORDER BY id",
                (rs, rowNum) -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", rs.getInt("id"));
                    item.put("username", rs.getString("username"));
                    item.put("realname", rs.getString("realname"));
                    return item;
                });
        Map<Integer, List<String>> roles = new LinkedHashMap<>();
        jdbcTemplate.query("SELECT user_id, role_id FROM sys_user_role", rs -> {
            roles.computeIfAbsent(rs.getInt("user_id"), key -> new ArrayList<>()).add(rs.getString("role_id"));
        });
        Map<Integer, List<Integer>> posts = new LinkedHashMap<>();
        jdbcTemplate.query("SELECT user_id, post_id FROM sys_user_post", rs -> {
            posts.computeIfAbsent(rs.getInt("user_id"), key -> new ArrayList<>()).add(rs.getInt("post_id"));
        });
        users.forEach(item -> {
            int id = (int) item.get("id");
            item.put("roles", roles.getOrDefault(id, List.of()));
            item.put("postIds", posts.getOrDefault(id, List.of()));
        });
        return users;
    }

    @PutMapping("/users/{id}")
    @Transactional
    public Map<String, Object> saveUser(@PathVariable Integer id, @RequestBody UserGrantRequest body) {
        jdbcTemplate.update("DELETE FROM sys_user_role WHERE user_id = ?", id);
        jdbcTemplate.update("DELETE FROM sys_user_post WHERE user_id = ?", id);
        if (body.roles() != null) {
            body.roles().forEach(roleId ->
                    jdbcTemplate.update("INSERT INTO sys_user_role (user_id, role_id) VALUES (?, ?)", id, roleId));
        }
        if (body.postIds() != null) {
            body.postIds().forEach(postId ->
                    jdbcTemplate.update("INSERT INTO sys_user_post (user_id, post_id) VALUES (?, ?)", id, postId));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        return result;
    }

    @GetMapping("/roles")
    public List<Map<String, Object>> roles() {
        List<Map<String, Object>> roles = jdbcTemplate.query(
                "SELECT id, name, code FROM roles ORDER BY id",
                (rs, rowNum) -> {
                    Map<String, Object> item = new LinkedHashMap<>();
                    item.put("id", rs.getString("id"));
                    item.put("name", rs.getString("name"));
                    item.put("code", rs.getString("code"));
                    return item;
                });
        Map<String, List<Integer>> menus = new LinkedHashMap<>();
        jdbcTemplate.query("SELECT role_id, menu_id FROM sys_role_menu", rs -> {
            menus.computeIfAbsent(rs.getString("role_id"), key -> new ArrayList<>()).add(rs.getInt("menu_id"));
        });
        roles.forEach(item -> item.put("menuIds", menus.getOrDefault((String) item.get("id"), List.of())));
        return roles;
    }

    @PutMapping("/roles/{roleId}")
    @Transactional
    public Map<String, Object> saveRole(@PathVariable String roleId, @RequestBody RoleGrantRequest body) {
        if (roleId == null || roleId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "角色不能为空");
        }
        jdbcTemplate.update("DELETE FROM sys_role_menu WHERE role_id = ?", roleId);
        if (body.menuIds() != null) {
            body.menuIds().forEach(menuId ->
                    jdbcTemplate.update("INSERT INTO sys_role_menu (role_id, menu_id) VALUES (?, ?)", roleId, menuId));
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", true);
        return result;
    }
}
