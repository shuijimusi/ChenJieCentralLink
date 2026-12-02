package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SysPostEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SysPostRepository extends JpaRepository<SysPostEntity, Integer> {
    List<SysPostEntity> findAllByOrderByPostSortAscPostIdAsc();
}
