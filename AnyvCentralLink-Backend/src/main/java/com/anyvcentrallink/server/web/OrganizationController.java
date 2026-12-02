package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SystemSettingEntity;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** 企业设置：真实读写 system_settings 的 org.* 参数。 */
@RestController
@RequestMapping("/api/system/organization")
@RequiredArgsConstructor
public class OrganizationController {

    private static final String PREFIX = "org.";

    private final SystemSettingRepository settingRepository;

    @GetMapping
    public Map<String, Object> get() {
        Map<String, Object> result = new LinkedHashMap<>();
        for (SystemSettingEntity setting : settingRepository.findAll()) {
            if (setting.getKey() != null && setting.getKey().startsWith(PREFIX)) {
                result.put(setting.getKey().substring(PREFIX.length()), setting.getValue());
            }
        }
        return result;
    }

    @PutMapping
    public Map<String, Object> save(@RequestBody Map<String, String> body) {
        body.forEach((key, value) -> {
            if (key == null || key.isBlank()) {
                return;
            }
            String settingKey = PREFIX + key.trim();
            SystemSettingEntity setting = settingRepository.findById(settingKey).orElseGet(() -> {
                SystemSettingEntity created = new SystemSettingEntity();
                created.setKey(settingKey);
                created.setDescription("企业设置：" + key.trim());
                return created;
            });
            setting.setValue(value);
            setting.setUpdatedAt(TimeUtil.now());
            settingRepository.save(setting);
        });
        if (!settingRepository.existsById(PREFIX + "createdAt")) {
            saveInternal("createdAt", TimeUtil.now());
        }
        saveInternal("updatedAt", TimeUtil.now());
        return get();
    }

    private void saveInternal(String key, String value) {
        SystemSettingEntity setting = settingRepository.findById(PREFIX + key).orElseGet(() -> {
            SystemSettingEntity created = new SystemSettingEntity();
            created.setKey(PREFIX + key);
            created.setDescription("企业设置：系统自动记录");
            return created;
        });
        setting.setValue(value);
        setting.setUpdatedAt(TimeUtil.now());
        settingRepository.save(setting);
    }
}
