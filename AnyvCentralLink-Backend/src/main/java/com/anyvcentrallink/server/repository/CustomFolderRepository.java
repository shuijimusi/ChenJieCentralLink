package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.CustomFolderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomFolderRepository extends JpaRepository<CustomFolderEntity, String> {

    List<CustomFolderEntity> findAllByOrderByPathAsc();

    boolean existsByPath(String path);

    List<CustomFolderEntity> findByPathStartingWith(String prefix);
}
