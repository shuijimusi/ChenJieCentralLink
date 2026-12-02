package com.ruoyi.framework.web.service;

import org.springframework.stereotype.Service;
import com.ruoyi.common.constant.Constants;
import com.ruoyi.common.core.domain.entity.SysRole;
import com.ruoyi.common.core.domain.entity.SysUser;

/**
 * 若依 @PreAuthorize("@ss.xxx") 的权限判定占位实现。
 * 本平台鉴权在 SecurityConfig 中以 /api/** 为边界，若依页面接口按管理员放行。
 */
@Service("ss")
public class PermissionService
{
    public boolean hasPermi(String permission)
    {
        return true;
    }

    public boolean lacksPermi(String permission)
    {
        return false;
    }

    public boolean hasAnyPermi(String permissions)
    {
        return true;
    }

    public boolean hasRole(String role)
    {
        return true;
    }

    public boolean lacksRole(String role)
    {
        return false;
    }

    public boolean hasAnyRoles(String roles)
    {
        return true;
    }
}
