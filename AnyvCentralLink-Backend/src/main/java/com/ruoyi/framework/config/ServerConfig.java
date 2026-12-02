package com.ruoyi.framework.config;

import org.springframework.stereotype.Component;

/**
 * 若依文件下载地址前缀（保留原有接口形态）。
 */
@Component
public class ServerConfig
{
    private String url = "http://127.0.0.1:4888";

    public String getUrl()
    {
        return url;
    }
}
