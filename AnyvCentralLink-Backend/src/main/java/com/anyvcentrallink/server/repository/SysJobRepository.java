package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SysJobEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SysJobRepository extends JpaRepository<SysJobEntity, Integer> {
    List<SysJobEntity> findAllByOrderByJobIdAsc();
}
