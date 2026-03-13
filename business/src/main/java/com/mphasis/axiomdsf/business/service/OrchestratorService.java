package com.mphasis.axiomdsf.business.service;

import com.mphasis.axiomdsf.business.config.AgentConfigProperties;
import com.mphasis.axiomdsf.business.config.AgentPipelineProperties;
import com.mphasis.axiomdsf.business.model.AgentState;
import com.mphasis.axiomdsf.persistence.entity.Workflow;
import com.mphasis.axiomdsf.persistence.entity.Workspace;
import com.mphasis.axiomdsf.persistence.port.out.WorkflowPersistencePort;
import com.mphasis.axiomdsf.persistence.port.out.WorkspacePersistencePort;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.concurrent.Executor;

@Service
public class OrchestratorService {

    private static final Logger logger = LoggerFactory.getLogger(OrchestratorService.class);

    private final AgentPipelineProperties pipelineProperties;
    private final FileStorageService fileStorageService;
    private final CopilotAgentService copilotAgentService;
    private final EventService eventService;
    private final WorkflowPersistencePort workflowPort;
    private final WorkspacePersistencePort workspacePort;
    private final Executor agentExecutor;

    public OrchestratorService(AgentPipelineProperties pipelineProperties,
                               FileStorageService fileStorageService,
                               CopilotAgentService copilotAgentService,
                               EventService eventService,
                               WorkflowPersistencePort workflowPort,
                               WorkspacePersistencePort workspacePort,
                               @Qualifier("agentExecutor") Executor agentExecutor) {
        this.pipelineProperties = pipelineProperties;
        this.fileStorageService = fileStorageService;
        this.copilotAgentService = copilotAgentService;
        this.eventService = eventService;
        this.workflowPort = workflowPort;
        this.workspacePort = workspacePort;
        this.agentExecutor = agentExecutor;
    }

    /**
     * Start orchestration for the first agent in the pipeline.
     * Creates the workflow record synchronously (INIT -> IN_PROGRESS),
     * then invokes the agent asynchronously. Returns immediately.
     */
    public Workflow startOrchestration(Workspace workspace, Long requirementId, Long userStoryId) {
        AgentConfigProperties firstAgent = pipelineProperties.getFirstAgent()
                .orElseThrow(() -> new IllegalStateException("No agents configured in pipeline"));

        return initiateAgent(workspace, requirementId, userStoryId, firstAgent);
    }

    /**
     * Advance to the next agent after the current one has been approved.
     * Returns the new workflow in IN_PROGRESS state (agent runs async),
     * or the approved workflow if it's the last agent.
     */
    public Workflow advanceToNextAgent(Workflow currentWorkflow, Workspace workspace) {
        AgentConfigProperties nextAgentConfig = pipelineProperties.getNextAgent(currentWorkflow.getAgentName())
                .orElse(null);

        if (nextAgentConfig == null) {
            // Last agent — mark as complete
            logger.info("All agents complete for workspace={}, requirement={}",
                    currentWorkflow.getWorkspaceId(), currentWorkflow.getRequirementId());
            currentWorkflow.setCompletionStatus(true);
            return workflowPort.save(currentWorkflow);
        }

        return initiateAgent(workspace, currentWorkflow.getRequirementId(),
                currentWorkflow.getUserStoryId(), nextAgentConfig);
    }

    /**
     * Re-run an agent with rework input (comments + previous output + original input).
     * Sets up REWORK -> IN_PROGRESS synchronously, runs agent async.
     */
    public Workflow reworkAgent(Workflow workflow, Workspace workspace, String comments) {
        String agentName = workflow.getAgentName();
        Long requirementId = workflow.getRequirementId();

        // Transition: current state -> REWORK
        String prevState = workflow.getState();
        workflow.setState(AgentState.REWORK.name());
        workflowPort.save(workflow);
        eventService.recordStateTransition(workspace.getId(), workflow.getId(),
                requirementId, workflow.getUserStoryId(), agentName, prevState, AgentState.REWORK.name());

        // Prepare rework input
        try {
            fileStorageService.prepareReworkInput(workspace, agentName, comments);
        } catch (IOException e) {
            throw new RuntimeException("Failed to prepare rework input for " + agentName, e);
        }

        // Transition: REWORK -> IN_PROGRESS
        workflow.setState(AgentState.IN_PROGRESS.name());
        workflowPort.save(workflow);
        eventService.recordStateTransition(workspace.getId(), workflow.getId(),
                requirementId, workflow.getUserStoryId(), agentName, AgentState.REWORK.name(), AgentState.IN_PROGRESS.name());
        recordEvent(workspace, workflow, AgentState.IN_PROGRESS.name());

        // Invoke the agent asynchronously via executor
        final Long wsId = workspace.getId();
        final Long wfId = workflow.getId();
        agentExecutor.execute(() -> invokeAgentInBackground(wsId, wfId, agentName));

        logger.info("Agent {} rework started asynchronously, workflow in IN_PROGRESS", agentName);
        return workflow;
    }

    /**
     * Create workflow record synchronously (INIT -> IN_PROGRESS),
     * prepare input, then invoke agent asynchronously.
     * Returns the workflow in IN_PROGRESS state immediately.
     */
    private Workflow initiateAgent(Workspace workspace, Long requirementId, Long userStoryId,
                                   AgentConfigProperties agentConfig) {
        String agentName = agentConfig.getAgentName();
        logger.info("Initiating agent: {} (order={})", agentName, agentConfig.getExecutionOrder());

        // Create workflow record in INIT state
        Workflow workflow = new Workflow();
        workflow.setWorkspaceId(workspace.getId());
        workflow.setRequirementId(requirementId);
        workflow.setUserStoryId(userStoryId);
        workflow.setAgentName(agentName);
        workflow.setState(AgentState.INIT.name());
        workflow.setSequenceNumber(agentConfig.getExecutionOrder());
        workflow.setCreatedAt(LocalDateTime.now());
        workflow = workflowPort.save(workflow);

        eventService.recordStateTransition(workspace.getId(), workflow.getId(),
                requirementId, userStoryId, agentName, null, AgentState.INIT.name());
        recordEvent(workspace, workflow, AgentState.INIT.name());

        // INIT -> IN_PROGRESS: prepare input
        workflow.setState(AgentState.IN_PROGRESS.name());
        Path inputPath = fileStorageService.getAgentInputPath(workspace, agentName);
        workflow.setInputFilePath(inputPath.toString());
        workflowPort.save(workflow);

        eventService.recordStateTransition(workspace.getId(), workflow.getId(),
                requirementId, userStoryId, agentName, AgentState.INIT.name(), AgentState.IN_PROGRESS.name());
        recordEvent(workspace, workflow, AgentState.IN_PROGRESS.name());

        // Prepare the agent input file synchronously (fast, just file I/O)
        try {
            fileStorageService.prepareAgentInput(workspace, requirementId, agentName);
        } catch (IOException e) {
            logger.error("Failed to prepare input for agent {}: {}", agentName, e.getMessage(), e);
            workflow.setState(AgentState.FAILED.name());
            workflowPort.save(workflow);
            throw new RuntimeException("Failed to prepare input for " + agentName + ": " + e.getMessage(), e);
        }

        // Invoke agent asynchronously via executor — this returns immediately
        final Long wsId = workspace.getId();
        final Long wfId = workflow.getId();
        agentExecutor.execute(() -> invokeAgentInBackground(wsId, wfId, agentName));

        logger.info("Agent {} initiated: INIT -> IN_PROGRESS (copilot running async)", agentName);
        return workflow;
    }

    /**
     * Run the copilot CLI agent in a background thread.
     * On success: transitions workflow IN_PROGRESS -> IN_REVIEW.
     * On failure: transitions workflow to FAILED.
     * Called via agentExecutor.execute() — NOT via @Async (self-call won't proxy).
     */
    private void invokeAgentInBackground(Long workspaceId, Long workflowId, String agentName) {
        logger.info("Background agent invocation started: agent={}, workflowId={}", agentName, workflowId);

        Workspace workspace = workspacePort.findById(workspaceId)
                .orElseThrow(() -> new IllegalStateException("Workspace not found: " + workspaceId));
        Workflow workflow = workflowPort.findById(workflowId)
                .orElseThrow(() -> new IllegalStateException("Workflow not found: " + workflowId));

        try {
            String result = copilotAgentService.invokeAgent(workspace, agentName);
            logger.info("Copilot agent {} returned {} chars of output", agentName, result != null ? result.length() : 0);

            // IN_PROGRESS -> IN_REVIEW
            workflow.setState(AgentState.IN_REVIEW.name());
            Path outputPath = fileStorageService.getAgentOutputPath(workspace, agentName);
            workflow.setOutputFilePath(outputPath.toString());
            logger.info("Saving workflow {} state to IN_REVIEW...", workflowId);
            workflowPort.save(workflow);
            logger.info("Workflow {} saved as IN_REVIEW successfully", workflowId);

            eventService.recordStateTransition(workspaceId, workflow.getId(),
                    workflow.getRequirementId(), workflow.getUserStoryId(),
                    agentName, AgentState.IN_PROGRESS.name(), AgentState.IN_REVIEW.name());
            recordEvent(workspace, workflow, AgentState.IN_REVIEW.name());

            logger.info("Background agent {} completed: IN_PROGRESS -> IN_REVIEW", agentName);

        } catch (Exception e) {
            logger.error("Background agent invocation failed for {}: {}", agentName, e.getMessage(), e);

            try {
                workflow.setState(AgentState.FAILED.name());
                workflowPort.save(workflow);
                eventService.recordStateTransition(workspaceId, workflow.getId(),
                        workflow.getRequirementId(), workflow.getUserStoryId(),
                        agentName, AgentState.IN_PROGRESS.name(), AgentState.FAILED.name());
                recordEvent(workspace, workflow, AgentState.FAILED.name());
            } catch (Exception saveEx) {
                logger.error("Failed to save FAILED state for workflow {}: {}", workflowId, saveEx.getMessage(), saveEx);
            }
        }
    }

    private void recordEvent(Workspace workspace, Workflow workflow, String state) {
        AgentConfigProperties agentConfig = pipelineProperties.getAgentByName(workflow.getAgentName()).orElse(null);
        eventService.recordEvent(
                workspace.getId(), workflow.getRequirementId(), workflow.getUserStoryId(),
                workflow.getAgentName(), state,
                workflow.getInputFilePath(), workflow.getOutputFilePath(),
                agentConfig != null ? agentConfig.getExecutionOrder() : null,
                agentConfig != null ? agentConfig.getAgentType() : null,
                agentConfig != null ? agentConfig.isEnabled() : null);
    }
}
