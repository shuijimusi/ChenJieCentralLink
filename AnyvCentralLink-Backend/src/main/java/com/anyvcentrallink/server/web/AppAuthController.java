package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.entity.AppAuthEntity;
import com.anyvcentrallink.server.repository.AppAuthRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/app-auths")
@RequiredArgsConstructor
public class AppAuthController {

    private final AppAuthRepository repo;

    @GetMapping
    public PageResult<AppAuthEntity> list(@RequestParam(defaultValue = "1") int page,
                                          @RequestParam(defaultValue = "10") int pageSize,
                                          @RequestParam(required = false) String keyword) {
        Specification<AppAuthEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "appName", "appId", "scope"));
        }
        Page<AppAuthEntity> result = repo.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "grantedAt")));
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @PostMapping("/{id}/revoke")
    public AppAuthEntity revoke(@PathVariable String id) {
        return updateStatus(id, "revoked");
    }

    @PostMapping("/{id}/restore")
    public AppAuthEntity restore(@PathVariable String id) {
        return updateStatus(id, "active");
    }

    private AppAuthEntity updateStatus(String id, String status) {
        AppAuthEntity auth = repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "应用授权不存在: " + id));
        auth.setStatus(status);
        return repo.save(auth);
    }
}
