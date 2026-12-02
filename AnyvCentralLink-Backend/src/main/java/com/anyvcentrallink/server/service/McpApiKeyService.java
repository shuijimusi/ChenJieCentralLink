package com.anyvcentrallink.server.service;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SystemSettingEntity;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

/**
 * MCP 服务级 ApiKey：平台只有一个 MCP 入口，任一工具发布 / 下线 / 编辑都会刷新这个 Key。
 * 客户端连接 /mcp 时必须在请求头带 ApiKey。
 */
@Service
@RequiredArgsConstructor
public class McpApiKeyService {

    private static final String SETTING_KEY = "mcp.api.key";
    private static final String DESCRIPTION = "MCP 服务访问 ApiKey（工具变更自动刷新）";

    private final SystemSettingRepository settingRepository;
    private final ApiKeyService apiKeyService;

    public synchronized String current() {
        return settingRepository.findById(SETTING_KEY)
                .map(SystemSettingEntity::getValue)
                .orElse(null);
    }

    public synchronized String ensure() {
        String key = current();
        if (key == null || key.isBlank()) {
            return rotate();
        }
        return key;
    }

    /** 刷新 Key（工具发生变化时调用），返回新 Key 供前端弹窗展示。 */
    public synchronized String rotate() {
        String key = apiKeyService.generate();
        SystemSettingEntity setting = settingRepository.findById(SETTING_KEY)
                .orElseGet(() -> {
                    SystemSettingEntity created = new SystemSettingEntity();
                    created.setKey(SETTING_KEY);
                    created.setDescription(DESCRIPTION);
                    return created;
                });
        setting.setValue(key);
        setting.setUpdatedAt(TimeUtil.now());
        settingRepository.save(setting);
        return key;
    }

    public void validate(String provided) {
        if (!apiKeyService.matches(ensure(), provided)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "ApiKey 不正确或已刷新，请使用最新的 MCP ApiKey");
        }
    }
}
