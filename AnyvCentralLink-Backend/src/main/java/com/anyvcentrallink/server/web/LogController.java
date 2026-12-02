package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.entity.AuditLogEntity;
import com.anyvcentrallink.server.entity.LoginLogEntity;
import com.anyvcentrallink.server.repository.AuditLogRepository;
import com.anyvcentrallink.server.repository.LoginLogRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/logs")
@RequiredArgsConstructor
public class LogController {

    private final LoginLogRepository loginLogRepository;
    private final AuditLogRepository auditLogRepository;

    @GetMapping("/login")
    public PageResult<LoginLogEntity> login(@RequestParam(defaultValue = "1") int page,
                                           @RequestParam(defaultValue = "10") int pageSize,
                                           @RequestParam(required = false) String keyword,
                                           @RequestParam(required = false) String result,
                                           @RequestParam(required = false) String loginType,
                                           @RequestParam(required = false) String start,
                                           @RequestParam(required = false) String end) {
        Specification<LoginLogEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "user", "account", "ip", "realName"));
        }
        if (Filters.present(result)) {
            String value = result.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("result"), value));
        }
        if (Filters.present(loginType)) {
            String value = loginType.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("loginType"), value));
        }
        String startTime = Filters.startOf(start);
        if (startTime != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.<String>get("time"), startTime));
        }
        String endTime = Filters.endOf(end);
        if (endTime != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.<String>get("time"), endTime));
        }
        Page<LoginLogEntity> result1 = loginLogRepository.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "time")));
        return new PageResult<>(result1.getContent(), result1.getTotalElements());
    }

    @GetMapping("/audit")
    public PageResult<AuditLogEntity> audit(@RequestParam(defaultValue = "1") int page,
                                            @RequestParam(defaultValue = "10") int pageSize,
                                            @RequestParam(required = false) String keyword,
                                            @RequestParam(required = false) String module,
                                            @RequestParam(required = false) String start,
                                            @RequestParam(required = false) String end) {
        Specification<AuditLogEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "user", "module", "action", "target"));
        }
        if (Filters.present(module)) {
            String value = module.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("module"), value));
        }
        String startTime = Filters.startOf(start);
        if (startTime != null) {
            spec = spec.and((root, query, cb) -> cb.greaterThanOrEqualTo(root.<String>get("time"), startTime));
        }
        String endTime = Filters.endOf(end);
        if (endTime != null) {
            spec = spec.and((root, query, cb) -> cb.lessThanOrEqualTo(root.<String>get("time"), endTime));
        }
        Page<AuditLogEntity> result1 = auditLogRepository.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "time")));
        return new PageResult<>(result1.getContent(), result1.getTotalElements());
    }
}
