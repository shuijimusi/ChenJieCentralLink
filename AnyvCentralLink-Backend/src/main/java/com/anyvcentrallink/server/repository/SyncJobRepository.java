package com.anyvcentrallink.server.repository;

import com.anyvcentrallink.server.entity.SyncJobEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface SyncJobRepository extends JpaRepository<SyncJobEntity, String> {

    List<SyncJobEntity> findTop50ByTableIdOrderByStartAtDesc(String tableId);

    List<SyncJobEntity> findTop1000ByOrderByStartAtDesc();

    List<SyncJobEntity> findTop1000ByTableIdOrderByStartAtDesc(String tableId);
}
