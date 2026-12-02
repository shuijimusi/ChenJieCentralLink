package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.common.Filters;
import com.anyvcentrallink.server.common.PageResult;
import com.anyvcentrallink.server.common.PageableUtil;
import com.anyvcentrallink.server.entity.RecycleItemEntity;
import com.anyvcentrallink.server.repository.RecycleItemRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/recycle-items")
@RequiredArgsConstructor
public class RecycleItemController {

    private final RecycleItemRepository repo;

    @GetMapping
    public PageResult<RecycleItemEntity> list(@RequestParam(defaultValue = "1") int page,
                                              @RequestParam(defaultValue = "10") int pageSize,
                                              @RequestParam(required = false) String keyword) {
        Specification<RecycleItemEntity> spec = (root, query, cb) -> cb.conjunction();
        if (Filters.present(keyword)) {
            spec = spec.and(Filters.keyword(keyword, "name", "type", "deletedBy"));
        }
        Page<RecycleItemEntity> result = repo.findAll(spec,
                PageableUtil.of(page, pageSize, Sort.by(Sort.Direction.DESC, "deletedAt")));
        return new PageResult<>(result.getContent(), result.getTotalElements());
    }

    @PostMapping("/restore")
    @Transactional
    public Map<String, Object> restore(@RequestBody(required = false) IdsRequest body) {
        return remove(body);
    }

    @PostMapping("/purge")
    @Transactional
    public Map<String, Object> purge(@RequestBody(required = false) IdsRequest body) {
        return remove(body);
    }

    private Map<String, Object> remove(IdsRequest body) {
        List<String> ids = body == null || body.ids() == null ? List.of() : body.ids();
        repo.deleteAllByIdInBatch(ids);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("success", true);
        result.put("removed", ids.size());
        return result;
    }

    public record IdsRequest(List<String> ids) {
    }
}
