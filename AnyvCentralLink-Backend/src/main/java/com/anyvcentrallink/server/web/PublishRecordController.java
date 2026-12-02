package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.common.TimeUtil;
import com.anyvcentrallink.server.entity.PublishRecordEntity;
import com.anyvcentrallink.server.repository.PublishRecordRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/publish-records")
@RequiredArgsConstructor
public class PublishRecordController {

    private final PublishRecordRepository repo;

    @GetMapping
    public PageResult<PublishRecordEntity> list(@RequestParam(defaultValue = "1") int page,
                                                @RequestParam(defaultValue = "10") int pageSize,
                                                @RequestParam(required = false) String keyword,
                                                @RequestParam(required = false) String status,
                                                @RequestParam(required = false) String type) {
        Specification<PublishRecordEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "name", "applicant", "department"));
        }
        if (Filters.present(status)) {
            String value = status.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), value));
        }
        if (Filters.present(type)) {
            String value = type.trim();
            spec = spec.and((root, query, cb) -> cb.equal(root.get("type"), value));
        }
        Page<PublishRecordEntity> result = repo.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "applyAt")));
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @PostMapping("/{id}/review")
    public PublishRecordEntity review(@PathVariable String id, @RequestBody(required = false) ReviewRequest body) {
        PublishRecordEntity record = find(id);
        boolean approved = body != null && Boolean.TRUE.equals(body.approved());
        record.setStatus(approved ? "published" : "rejected");
        if (approved) {
            record.setPublishedAt(TimeUtil.now());
        }
        return repo.save(record);
    }

    @PostMapping("/{id}/offline")
    public PublishRecordEntity offline(@PathVariable String id) {
        PublishRecordEntity record = find(id);
        record.setStatus("offline");
        return repo.save(record);
    }

    private PublishRecordEntity find(String id) {
        return repo.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "发布记录不存在: " + id));
    }

    public record ReviewRequest(Boolean approved) {
    }
}
