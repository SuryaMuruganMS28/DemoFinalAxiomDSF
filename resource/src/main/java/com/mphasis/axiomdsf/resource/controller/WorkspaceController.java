package com.mphasis.axiomdsf.resource.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;

import com.mphasis.axiomdsf.business.dto.CreateWorkspaceRequest;
import com.mphasis.axiomdsf.business.port.in.WorkspaceUseCase;
import com.mphasis.axiomdsf.persistence.entity.Workspace;

@RestController
@RequestMapping("/workspace")
public class WorkspaceController {

    private static final Logger logger = LoggerFactory.getLogger(WorkspaceController.class);

    @Autowired
    private WorkspaceUseCase workspaceUseCase;

    @PostMapping("/create")
    public ResponseEntity<Workspace> createWorkspace(
            @Valid @RequestBody CreateWorkspaceRequest request) {

        logger.info("POST /workspace/create - projectName={}", request.getProjectName());
        logger.debug("CreateWorkspaceRequest: {}", request);

        Workspace workspace = workspaceUseCase.createWorkspace(request);

        logger.info("Workspace created: id={}", workspace.getId());
        return ResponseEntity.status(201).body(workspace);
    }
}
