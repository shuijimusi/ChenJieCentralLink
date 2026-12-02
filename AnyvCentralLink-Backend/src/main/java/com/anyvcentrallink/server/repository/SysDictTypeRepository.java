package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SysDictTypeEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SysDictTypeRepository extends JpaRepository<SysDictTypeEntity, Integer> {
    List<SysDictTypeEntity> findAllByOrderByDictIdAsc();

    Optional<SysDictTypeEntity> findFirstByDictType(String dictType);
}
