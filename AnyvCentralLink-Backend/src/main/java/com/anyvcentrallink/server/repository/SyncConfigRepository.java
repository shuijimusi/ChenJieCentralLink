package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SyncConfigEntity;
import org.springframework.data.jpa.repository.JpaRepository;

public interface SyncConfigRepository extends JpaRepository<SyncConfigEntity, String> {
}
