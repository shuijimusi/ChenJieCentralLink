package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.SystemSettingEntity;
import com.anyvcentrallink.server.entity.UserEntity;
import com.anyvcentrallink.server.repository.SystemSettingRepository;
import com.anyvcentrallink.server.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** 系统初始化：首次使用填写企业名称并创建默认管理员。 */
@RestController
@RequestMapping("/api/system")
@RequiredArgsConstructor
public class SystemInitController {

    /** 激活码（默认 ANYV，大小写不敏感）。 */
    private static final String ACTIVATION_CODE = "ANYV";

    private static final String KEY_INITIALIZED = "org.initialized";
    private static final String KEY_ORG_NAME = "org.name";
    private static final String KEY_ORG_CODE = "org.code";
    private static final String KEY_ORG_ADMIN = "org.admin";
    private static final String KEY_ORG_CREATED = "org.createdAt";

    private final SystemSettingRepository settings;
    private final UserRepository users;

    @GetMapping("/init-status")
    public Map<String, Object> status() {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("initialized", isInitialized());
        body.put("orgName", read(KEY_ORG_NAME));
        body.put("adminUsername", read(KEY_ORG_ADMIN));
        body.put("userCount", users.count());
        return body;
    }

    @PostMapping("/init")
    @Transactional
    public Map<String, Object> init(@RequestBody InitRequest body) {
        if (isInitialized()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "系统已初始化");
        }
        String orgName = body.orgName() == null ? "" : body.orgName().trim();
        if (orgName.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "企业名称不能为空");
        }
        String adminUsername = body.adminUsername() == null || body.adminUsername().isBlank()
                ? "admin" : body.adminUsername().trim();

        UserEntity admin = users.findFirstByUsername(adminUsername).orElseGet(() -> {
            UserEntity created = new UserEntity();
            created.setUsername(adminUsername);
            created.setRealname("admin");
            created.setMobile("");
            created.setEmail("");
            created.setDepartment("");
            created.setRoles(new ArrayList<>());
            created.setAdmin(true);
            created.setStatus("active");
            created.setLastLogin("-");
            created.setCreatedAt(TimeUtil.today());
            return created;
        });
        users.save(admin);

        save(KEY_ORG_NAME, orgName, "企业名称");
        save(KEY_ORG_CODE, "ORG" + System.currentTimeMillis(), "企业编码");
        save(KEY_ORG_ADMIN, adminUsername, "企业管理员账号");
        save(KEY_ORG_CREATED, TimeUtil.now(), "企业创建时间");
        save(KEY_INITIALIZED, "1", "系统是否已初始化");
        return status();
    }

    private boolean isInitialized() {
        return "1".equals(read(KEY_INITIALIZED));
    }

    private String read(String key) {
        return settings.findById(key).map(SystemSettingEntity::getValue).orElse("");
    }

    private void save(String key, String value, String description) {
        SystemSettingEntity entity = settings.findById(key).orElseGet(SystemSettingEntity::new);
        entity.setKey(key);
        entity.setValue(value);
        entity.setDescription(description);
        entity.setUpdatedAt(TimeUtil.now());
        settings.save(entity);
    }

    /** 激活：先填公司名，再填激活码；成功后进入账密登录。 */
    @PostMapping("/activate")
    @Transactional
    public Map<String, Object> activate(@RequestBody ActivateRequest body) {
        if (isInitialized()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "系统已激活");
        }
        String orgName = body.orgName() == null ? "" : body.orgName().trim();
        if (orgName.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "请填写公司名称");
        }
        String code = body.activationCode() == null ? "" : body.activationCode().trim();
        if (!ACTIVATION_CODE.equalsIgnoreCase(code)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "激活码错误");
        }
        users.findFirstByUsername("admin").orElseGet(() -> {
            UserEntity admin = new UserEntity();
            admin.setUsername("admin");
            admin.setRealname("admin");
            admin.setPassword("admin@123");
            admin.setMobile("");
            admin.setEmail("");
            admin.setDepartment("");
            admin.setRoles(new ArrayList<>());
            admin.setAdmin(true);
            admin.setStatus("active");
            admin.setLastLogin("-");
            admin.setCreatedAt(TimeUtil.now());
            return users.save(admin);
        });
        save(KEY_ORG_NAME, orgName, "企业名称");
        save(KEY_ORG_CODE, "ORG" + System.currentTimeMillis(), "企业编码");
        save(KEY_ORG_ADMIN, "admin", "企业管理员账号");
        save(KEY_ORG_CREATED, TimeUtil.now(), "企业创建时间");
        save(KEY_INITIALIZED, "1", "系统是否已初始化");
        return status();
    }

    public record InitRequest(String orgName, String adminUsername) {
    }

    public record ActivateRequest(String orgName, String activationCode) {
    }
}
