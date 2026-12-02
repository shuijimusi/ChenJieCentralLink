package com.ruoyi.framework.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * 若依 mapper 扫描：与平台自身的 ConnectBridgeMapper 同时注册。
 */
@Configuration
@MapperScan({ "com.ruoyi.system.mapper", "com.anyvcentrallink.server.legacy.mapper" })
public class RuoYiMybatisConfig
{
}
