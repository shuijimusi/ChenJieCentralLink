package com.ruoyi.framework.web.service;

import org.springframework.stereotype.Service;
import com.ruoyi.common.core.domain.model.LoginUser;

/**
 * 若依登录态服务占位实现：本平台不使用若依 Token，登录态由本平台 JWT 承担。
 */
@Service
public class TokenService
{
    public void setLoginUser(LoginUser loginUser)
    {
        // 无外置缓存，登录态刷新由本平台鉴权过滤链负责
    }

    public void delLoginUser(String token)
    {
        // 无外置缓存，无需处理
    }
}
