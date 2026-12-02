package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.AppFolderEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AppFolderRepository extends JpaRepository<AppFolderEntity, String> {
}
