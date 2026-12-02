package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.service.PlatformAdminService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 平台管理员权限：复用用户管理，用户身份统一走 UserName 参数。 */
@RestController
@RequestMapping("/api/platform-admins")
@RequiredArgsConstructor
public class PlatformAdminController {

    private final PlatformAdminService adminService;

    /** 当前用户是否为管理员（公开，供页面决定是否展示设置入口）。 */
    @GetMapping("/check")
    public Map<String, Object> check(@RequestParam(name = "UserName", required = false) String userName) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("userName", PlatformAdminService.normalize(userName));
        result.put("admin", adminService.isAdmin(userName));
        return result;
    }

    @GetMapping
    public List<PlatformAdminService.AdminView> list(
            @RequestParam(name = "UserName", required = false) String userName) {
        adminService.requireAdmin(userName);
        return adminService.list();
    }

    @PostMapping
    public List<PlatformAdminService.AdminView> add(
            @RequestParam(name = "UserName", required = false) String userName,
            @RequestBody AdminRequest body) {
        adminService.requireAdmin(userName);
        return adminService.add(body == null ? null : body.userName(), userName);
    }

    @DeleteMapping("/{target}")
    public List<PlatformAdminService.AdminView> remove(
            @PathVariable String target,
            @RequestParam(name = "UserName", required = false) String userName) {
        adminService.requireAdmin(userName);
        return adminService.remove(target, userName);
    }

    public record AdminRequest(String userName) {
    }
}
