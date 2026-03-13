package com.mphasis.axiomdsf.business.service;

import com.mphasis.axiomdsf.business.dto.CreateWorkspaceRequest;
import com.mphasis.axiomdsf.business.port.in.WorkspaceUseCase;
import com.mphasis.axiomdsf.persistence.entity.Workspace;
import com.mphasis.axiomdsf.persistence.port.out.WorkspacePersistencePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;

@Service
public class WorkspaceService implements WorkspaceUseCase {

    private static final Logger logger = LoggerFactory.getLogger(WorkspaceService.class);

    private final WorkspacePersistencePort workspacePort;
    private final FileStorageService fileStorageService;

    public WorkspaceService(WorkspacePersistencePort workspacePort,
                            FileStorageService fileStorageService) {
        this.workspacePort = workspacePort;
        this.fileStorageService = fileStorageService;
    }

    @Override
    public Workspace createWorkspace(CreateWorkspaceRequest request) {
        Workspace workspace = new Workspace();
        workspace.setProjectName(request.getProjectName());
        workspace.setDescription(request.getDescription());
        workspace.setTechStack(request.getTechStack());
        workspace.setStatus(request.isStatus());

        workspace = workspacePort.save(workspace);

        // Set the location to the workspace directory path
        workspace.setLocation(fileStorageService.getWorkspaceDir(workspace).toString());
        workspace = workspacePort.save(workspace);

        // Create workspace directory structure
        try {
            fileStorageService.createWorkspaceDirectories(workspace);
            fileStorageService.saveMetadata(workspace);
        } catch (IOException e) {
            throw new RuntimeException("Failed to create workspace directories", e);
        }

        logger.info("Workspace created: id={}, name={}, location={}",
                workspace.getId(), workspace.getProjectName(), workspace.getLocation());
        return workspace;
    }
}
