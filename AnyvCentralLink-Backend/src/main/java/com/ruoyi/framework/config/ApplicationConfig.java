package com.ruoyi.framework.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.EnableAspectJAutoProxy;

/**
 * 若依模块的 AOP 配置：暴露代理对象，供 SpringUtils.getAopProxy 在服务内部调用。
 * 缺少 exposeProxy 时 /system/user/deptTree、/system/role/optionselect 等接口会抛
 * "Cannot find current proxy"。
 */
@Configuration
@EnableAspectJAutoProxy(exposeProxy = true)
public class ApplicationConfig
{
}
