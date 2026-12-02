package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SysJobLogEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SysJobLogRepository extends JpaRepository<SysJobLogEntity, Integer> {
    List<SysJobLogEntity> findTop200ByOrderByJobLogIdDesc();
}
