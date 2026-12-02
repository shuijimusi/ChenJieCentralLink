package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.AuditLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.List;

public interface AuditLogRepository
        extends JpaRepository<AuditLogEntity, String>, JpaSpecificationExecutor<AuditLogEntity> {

    List<AuditLogEntity> findTop5ByOrderByTimeDesc();
}
