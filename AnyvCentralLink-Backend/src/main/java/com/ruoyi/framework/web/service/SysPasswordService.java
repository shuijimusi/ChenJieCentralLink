package com.ruoyi.framework.web.service;

import org.springframework.stereotype.Service;

/**
 * 若依密码服务占位实现：未启用若依登录（无 Redis 密码重试计数）。
 */
@Service
public class SysPasswordService
{
    public void clearLoginRecordCache(String loginName)
    {
        // 无密码重试缓存
    }
}
