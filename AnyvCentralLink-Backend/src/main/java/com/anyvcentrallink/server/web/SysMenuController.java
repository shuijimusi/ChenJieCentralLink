package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.MergeUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SysMenuEntity;
import com.anyvcentrallink.server.repository.SysMenuRepository;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 菜单管理（若依 sys_menu）。
 * GET /api/system/menus 返回扁平列表；GET /api/system/menus/tree 返回树（前端左栏与动态路由用）。
 */
@RestController
@RequestMapping("/api/system/menus")
@RequiredArgsConstructor
public class SysMenuController {

    private final SysMenuRepository repo;

    @GetMapping
    public List<SysMenuEntity> list() {
        return repo.findAllByOrderByParentIdAscOrderNumAscMenuIdAsc();
    }

    @GetMapping("/tree")
    public List<Map<String, Object>> tree() {
        List<SysMenuEntity> all = repo.findAllByOrderByParentIdAscOrderNumAscMenuIdAsc();
        Map<Integer, Map<String, Object>> nodes = new LinkedHashMap<>();
        all.forEach(item -> nodes.put(item.getMenuId(), toNode(item)));
        List<Map<String, Object>> roots = new ArrayList<>();
        all.forEach(item -> {
            Map<String, Object> node = nodes.get(item.getMenuId());
            Integer parentId = item.getParentId();
            Map<String, Object> parent = parentId == null ? null : nodes.get(parentId);
            if (parent == null) {
                roots.add(node);
            } else {
                @SuppressWarnings("unchecked")
                List<Map<String, Object>> children =
                        (List<Map<String, Object>>) parent.computeIfAbsent("children", key -> new ArrayList<>());
                children.add(node);
            }
        });
        return roots;
    }

    private Map<String, Object> toNode(SysMenuEntity item) {
        Map<String, Object> node = new LinkedHashMap<>();
        node.put("menuId", item.getMenuId());
        node.put("menuName", item.getMenuName());
        node.put("parentId", item.getParentId());
        node.put("orderNum", item.getOrderNum());
        node.put("path", item.getPath());
        node.put("component", item.getComponent());
        node.put("menuType", item.getMenuType());
        node.put("visible", item.getVisible());
        node.put("status", item.getStatus());
        node.put("perms", item.getPerms());
        node.put("icon", item.getIcon());
        return node;
    }

    @PostMapping
    public SysMenuEntity create(@RequestBody SysMenuEntity body) {
        body.setMenuId(null);
        if (body.getMenuName() == null || body.getMenuName().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "菜单名称不能为空");
        }
        if (body.getParentId() == null) body.setParentId(0);
        if (body.getOrderNum() == null) body.setOrderNum(0);
        if (body.getMenuType() == null) body.setMenuType("C");
        if (body.getVisible() == null) body.setVisible("0");
        if (body.getStatus() == null) body.setStatus("0");
        body.setCreateTime(TimeUtil.now());
        return repo.save(body);
    }

    @PutMapping("/{id}")
    public SysMenuEntity update(@PathVariable Integer id, @RequestBody SysMenuEntity body) {
        SysMenuEntity existing = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "菜单不存在: " + id));
        body.setMenuId(existing.getMenuId());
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
