package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.PublishRecordEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface PublishRecordRepository
        extends JpaRepository<PublishRecordEntity, String>, JpaSpecificationExecutor<PublishRecordEntity> {

    long countByStatus(String status);
}
