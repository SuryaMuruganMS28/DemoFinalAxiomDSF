package com.mphasis.axiomdsf.persistence.port.out;

import com.mphasis.axiomdsf.persistence.entity.Workspace;
import java.util.List;
import java.util.Optional;

public interface WorkspacePersistencePort {
    Workspace save(Workspace workspace);
    Optional<Workspace> findById(Long id);
    List<Workspace> findAll();
}
