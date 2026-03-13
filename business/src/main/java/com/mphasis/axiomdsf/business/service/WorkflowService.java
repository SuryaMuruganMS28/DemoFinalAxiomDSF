package com.mphasis.axiomdsf.business.service;

import com.mphasis.axiomdsf.business.config.AgentConfigProperties;
import com.mphasis.axiomdsf.business.config.AgentPipelineProperties;
import com.mphasis.axiomdsf.business.dto.StartWorkflowRequest;
import com.mphasis.axiomdsf.business.dto.WorkflowApprovalRequest;
import com.mphasis.axiomdsf.business.model.AgentState;
import com.mphasis.axiomdsf.business.port.in.WorkflowUseCase;
import com.mphasis.axiomdsf.persistence.entity.Requirement;
import com.mphasis.axiomdsf.persistence.entity.UserStory;
import com.mphasis.axiomdsf.persistence.entity.Workflow;
import com.mphasis.axiomdsf.persistence.entity.Workspace;
import com.mphasis.axiomdsf.persistence.port.out.RequirementPersistencePort;
import com.mphasis.axiomdsf.persistence.port.out.UserStoryPersistencePort;
import com.mphasis.axiomdsf.persistence.port.out.WorkflowPersistencePort;
import com.mphasis.axiomdsf.persistence.port.out.WorkspacePersistencePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.List;
import java.util.Optional;

@Service
public class WorkflowService implements WorkflowUseCase {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowService.class);

    private final WorkflowPersistencePort workflowPort;
    private final WorkspacePersistencePort workspacePort;
    private final RequirementPersistencePort requirementPort;
    private final UserStoryPersistencePort userStoryPort;
    private final OrchestratorService orchestratorService;
    private final FileStorageService fileStorageService;
    private final EventService eventService;
    private final AgentPipelineProperties pipelineProperties;

    public WorkflowService(WorkflowPersistencePort workflowPort,
                           WorkspacePersistencePort workspacePort,
                           RequirementPersistencePort requirementPort,
                           UserStoryPersistencePort userStoryPort,
                           OrchestratorService orchestratorService,
                           FileStorageService fileStorageService,
                           EventService eventService,
                           AgentPipelineProperties pipelineProperties) {
        this.workflowPort = workflowPort;
        this.workspacePort = workspacePort;
        this.requirementPort = requirementPort;
        this.userStoryPort = userStoryPort;
        this.orchestratorService = orchestratorService;
        this.fileStorageService = fileStorageService;
        this.eventService = eventService;
        this.pipelineProperties = pipelineProperties;
    }

    @Override
    public Workflow startWorkflow(StartWorkflowRequest request) {
        Long workspaceId = request.getWorkspaceId();
        Workspace workspace = workspacePort.findById(workspaceId)
                .orElseThrow(() -> new IllegalArgumentException("Workspace not found: " + workspaceId));

        // Save requirement
        Requirement requirement = new Requirement();
        requirement.setWorkspaceId(workspaceId);
        requirement.setRequirementText(request.getRequirementText());
        requirement = requirementPort.save(requirement);

        // Save user story if provided
        Long userStoryId = null;
        if (request.getUserStoryText() != null && !request.getUserStoryText().isBlank()) {
            UserStory userStory = new UserStory();
            userStory.setRequirementId(requirement.getId());
            userStory.setUserStoryText(request.getUserStoryText());
            userStory = userStoryPort.save(userStory);
            userStoryId = userStory.getId();
            requirement.setUserStoryId(userStoryId);
            requirementPort.save(requirement);
        }

        // Store requirement text in workspace filesystem
        try {
            fileStorageService.saveRequirement(workspace, requirement.getId(), request.getRequirementText());
        } catch (IOException e) {
            throw new RuntimeException("Failed to save requirement file", e);
        }

        // Start orchestration from the first agent
        logger.info("Starting orchestration for workspace={}, requirement={}", workspaceId, requirement.getId());
        return orchestratorService.startOrchestration(workspace, requirement.getId(), userStoryId);
    }

    @Override
    public Optional<Workflow> getLatestStatus(Long workspaceId, Long requirementId) {
        return workflowPort.findLatestByWorkspaceAndRequirement(workspaceId, requirementId);
    }

    @Override
    public Workflow approveWorkflow(WorkflowApprovalRequest request) {
        Long workspaceId = request.getWorkspaceId();
        Long requirementId = request.getRequirementId();
        String decision = request.getDecision();

        Workspace workspace = workspacePort.findById(workspaceId)
                .orElseThrow(() -> new IllegalArgumentException("Workspace not found: " + workspaceId));

        // Find the latest workflow for this workspace + requirement
        Workflow workflow = workflowPort.findLatestByWorkspaceAndRequirement(workspaceId, requirementId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No workflow found for workspace=" + workspaceId + ", requirement=" + requirementId));

        String currentState = workflow.getState();
        if (!AgentState.IN_REVIEW.name().equals(currentState)) {
            throw new IllegalStateException("Workflow is not in IN_REVIEW state. Current state: " + currentState);
        }

        switch (decision.toUpperCase()) {
            case "APPROVE" -> {
                // Mark current agent as APPROVED
                workflow.setState(AgentState.APPROVED.name());
                workflow.setCompletionStatus(true);
                workflowPort.save(workflow);
                eventService.recordStateTransition(workspaceId, workflow.getId(),
                        requirementId, workflow.getUserStoryId(),
                        workflow.getAgentName(), currentState, AgentState.APPROVED.name());

                // Auto-advance to next agent
                Workflow nextWorkflow = orchestratorService.advanceToNextAgent(workflow, workspace);
                return nextWorkflow;
            }
            case "REJECT" -> {
                workflow.setState(AgentState.REJECTED.name());
                workflowPort.save(workflow);
                eventService.recordStateTransition(workspaceId, workflow.getId(),
                        requirementId, workflow.getUserStoryId(),
                        workflow.getAgentName(), currentState, AgentState.REJECTED.name());
                return workflow;
            }
            case "REWORK" -> {
                String comments = request.getComments();
                if (comments == null || comments.isBlank()) {
                    comments = "No comments provided";
                }
                return orchestratorService.reworkAgent(workflow, workspace, comments);
            }
            default -> throw new IllegalArgumentException("Invalid decision: " + decision
                    + ". Must be APPROVE, REJECT, or REWORK");
        }
    }

    @Override
    public List<Workflow> getAllWorkflows() {
        return workflowPort.findAll();
    }

    @Override
    public Workflow revertWorkflow(Long workspaceId, Long requirementId, int version) {
        List<Workflow> workflows = workflowPort.findByWorkspaceAndRequirement(workspaceId, requirementId);
        if (workflows.isEmpty()) {
            throw new IllegalArgumentException("No workflows found for workspace=" + workspaceId
                    + ", requirement=" + requirementId);
        }

        if (version < 1 || version > workflows.size()) {
            throw new IllegalArgumentException("Invalid version: " + version
                    + ". Available versions: 1-" + workflows.size());
        }

        // Versions are ordered by createdAt, so version N is index N-1
        Workflow targetWorkflow = workflows.get(version - 1);
        targetWorkflow.setState(AgentState.IN_REVIEW.name());
        targetWorkflow.setCompletionStatus(false);
        return workflowPort.save(targetWorkflow);
    }

    @Override
    public String getAgentOutput(int agentNumber, Long workspaceId, Long requirementId, Long userStoryId) {
        Workspace workspace = workspacePort.findById(workspaceId)
                .orElseThrow(() -> new IllegalArgumentException("Workspace not found: " + workspaceId));

        try {
            return fileStorageService.readAgentOutputByOrder(workspace, agentNumber);
        } catch (IOException e) {
            throw new RuntimeException("Failed to read agent output: " + e.getMessage(), e);
        }
    }
}
