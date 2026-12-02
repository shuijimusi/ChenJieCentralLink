package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.LoginLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.Optional;

public interface LoginLogRepository
        extends JpaRepository<LoginLogEntity, String>, JpaSpecificationExecutor<LoginLogEntity> {

    Optional<LoginLogEntity> findFirstByUserOrderByTimeDesc(String user);
}
