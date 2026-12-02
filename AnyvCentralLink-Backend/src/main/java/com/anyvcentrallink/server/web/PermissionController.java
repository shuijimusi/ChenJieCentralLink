package com.anyvcentrallink.server.web;

import com.anyvcentrallink.server.entity.PermissionItemEntity;
import com.anyvcentrallink.server.entity.PermissionModuleEntity;
import com.anyvcentrallink.server.repository.PermissionItemRepository;
import com.anyvcentrallink.server.repository.PermissionModuleRepository;
import com.anyvcentrallink.server.web.dto.PermissionModuleView;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/permissions")
@RequiredArgsConstructor
public class PermissionController {

    private final PermissionModuleRepository moduleRepository;
    private final PermissionItemRepository itemRepository;

    @GetMapping
    public List<PermissionModuleView> tree() {
        return moduleRepository.findAll(Sort.by(Sort.Direction.ASC, "sortOrder")).stream()
                .map(this::toView)
                .toList();
    }

    private PermissionModuleView toView(PermissionModuleEntity module) {
        List<PermissionModuleView.Item> children = itemRepository
                .findByModuleKeyOrderBySortOrderAsc(module.getKey()).stream()
                .map(this::toItem)
                .toList();
        return new PermissionModuleView(module.getKey(), module.getName(), module.getCode(), children);
    }

    private PermissionModuleView.Item toItem(PermissionItemEntity item) {
        return new PermissionModuleView.Item(item.getKey(), item.getName(), item.getCode());
    }
}
