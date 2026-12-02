package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.LoginLogEntity;
import com.anyvcentrallink.server.repository.LoginLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 在线用户（若依「在线用户」页）：以 login_logs 中未退出的成功登录为准，
 * 强制下线即写入 exit_time。
 */
@RestController
@RequestMapping("/api/system/online-users")
@RequiredArgsConstructor
public class OnlineUserController {

    private final LoginLogRepository loginLogRepository;

    @GetMapping
    public List<LoginLogEntity> list(@RequestParam(required = false) String keyword) {
        Specification<LoginLogEntity> spec = (root, query, cb) -> cb.and(
                cb.isNull(root.get("exitTime")),
                cb.equal(root.get("result"), "success"));
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "user", "account", "ip", "realName"));
        }
        return loginLogRepository.findAll(spec, Sort.by(Sort.Direction.DESC, "time"));
    }

    /** 强制下线：把该登录会话标记为已退出。 */
    @DeleteMapping("/{id}")
    public LoginLogEntity forceLogout(@PathVariable String id) {
        return loginLogRepository.findById(id).map(log -> {
            log.setExitTime(TimeUtil.now());
            log.setMessage("管理员强制下线");
            return loginLogRepository.save(log);
        }).orElse(null);
    }
}
