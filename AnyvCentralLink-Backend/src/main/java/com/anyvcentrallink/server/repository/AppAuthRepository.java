package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.AppAuthEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

public interface AppAuthRepository
        extends JpaRepository<AppAuthEntity, String>, JpaSpecificationExecutor<AppAuthEntity> {
}
