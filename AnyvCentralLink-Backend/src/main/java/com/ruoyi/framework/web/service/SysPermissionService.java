package com.ruoyi.framework.web.service;

import java.util.Collections;
import java.util.Set;
import org.springframework.stereotype.Service;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;

/**
 * 若依权限服务占位实现：本平台以自身 RBAC 为准，若依页面先按管理员放行。
 */
@Service
public class SysPermissionService
{
    public Set<String> getRolePermission(SysRole role)
    {
        return Collections.singleton(Constants.ALL_PERMISSION);
    }

    public Set<String> getMenuPermission(SysUser user)
    {
        return Collections.singleton(Constants.ALL_PERMISSION);
    }
}
