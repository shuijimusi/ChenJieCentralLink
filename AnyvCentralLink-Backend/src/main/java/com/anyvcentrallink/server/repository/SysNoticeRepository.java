package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SysNoticeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SysNoticeRepository extends JpaRepository<SysNoticeEntity, Integer> {
    List<SysNoticeEntity> findAllByOrderByNoticeIdDesc();
}
