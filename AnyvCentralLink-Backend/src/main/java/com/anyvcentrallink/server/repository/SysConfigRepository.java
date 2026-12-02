package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SysConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SysConfigRepository extends JpaRepository<SysConfigEntity, Integer> {
    List<SysConfigEntity> findAllByOrderByConfigIdAsc();

    Optional<SysConfigEntity> findFirstByConfigKey(String configKey);
}
