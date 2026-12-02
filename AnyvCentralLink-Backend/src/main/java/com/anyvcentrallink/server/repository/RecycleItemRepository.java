package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.RecycleItemEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface RecycleItemRepository
        extends JpaRepository<RecycleItemEntity, String>, JpaSpecificationExecutor<RecycleItemEntity> {
}
