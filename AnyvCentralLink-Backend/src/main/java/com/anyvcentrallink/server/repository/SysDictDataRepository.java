package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SysDictDataEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SysDictDataRepository extends JpaRepository<SysDictDataEntity, Integer> {
    List<SysDictDataEntity> findByDictTypeOrderByDictSortAscDictCodeAsc(String dictType);

    void deleteByDictType(String dictType);
}
