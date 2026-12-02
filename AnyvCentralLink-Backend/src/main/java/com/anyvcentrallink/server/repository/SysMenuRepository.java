package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SysMenuEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface SysMenuRepository extends JpaRepository<SysMenuEntity, Integer> {
    List<SysMenuEntity> findAllByOrderByParentIdAscOrderNumAscMenuIdAsc();

    List<SysMenuEntity> findByMenuNameAndParentId(String menuName, Integer parentId);

    List<SysMenuEntity> findByMenuName(String menuName);

    List<SysMenuEntity> findByParentId(Integer parentId);

    Optional<SysMenuEntity> findFirstByPath(String path);
}
