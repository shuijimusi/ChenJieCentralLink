package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.entity.UserEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * 应用发布 / MCP 运行时请求成功后的用户落地。
 * <p>
 * spec177：与 MCP、应用管理入口共用同一套同步逻辑（{@link UserSyncService}），
 * 姓名 / 部门 / 角色按入口带来的值完整更新，不再只补空值。
 */
@Service
@RequiredArgsConstructor
public class UserProvisionService {

    private final UserSyncService userSyncService;

    public UserEntity touch(String userName, String name, String department, String role) {
        return userSyncService.sync(userName, name, department, role);
    }
}
