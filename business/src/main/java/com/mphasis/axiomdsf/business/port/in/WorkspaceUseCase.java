package com.mphasis.axiomdsf.business.port.in;

import com.mphasis.axiomdsf.business.dto.CreateWorkspaceRequest;
import com.mphasis.axiomdsf.persistence.entity.Workspace;

public interface WorkspaceUseCase {

    Workspace createWorkspace(CreateWorkspaceRequest request);
}
