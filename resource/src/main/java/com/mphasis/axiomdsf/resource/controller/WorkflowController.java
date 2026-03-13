package com.mphasis.axiomdsf.resource.controller;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.ResponseEntity;

import jakarta.validation.Valid;

import com.mphasis.axiomdsf.business.config.AgentConfigProperties;
import com.mphasis.axiomdsf.business.config.AgentPipelineProperties;
import com.mphasis.axiomdsf.business.port.in.WorkflowUseCase;
import com.mphasis.axiomdsf.business.dto.*;
import com.mphasis.axiomdsf.persistence.entity.Workflow;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/workflow")
public class WorkflowController {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowController.class);

    @Autowired
    private WorkflowUseCase workflowUseCase;

    @Autowired
    private AgentPipelineProperties pipelineProperties;

    // START WORKFLOW
    @PostMapping("/start")
    public ResponseEntity<?> startWorkflow(
            @Valid @RequestBody StartWorkflowRequest request) {

        logger.info("POST /workflow/start - workspaceId={}", request.getWorkspaceId());
        try {
            Workflow result = workflowUseCase.startWorkflow(request);
            logger.info("Workflow started: workflowId={}", result.getId());
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            logger.warn("Bad request on /workflow/start: {}", e.getMessage());
            return ResponseEntity.badRequest().body(errorMap(e.getMessage()));
        } catch (RuntimeException e) {
            logger.error("Error on /workflow/start: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(errorMap(e.getMessage()));
        }
    }

    // GET WORKFLOW STATUS
    @GetMapping("/status/{workspaceId}/{requirementId}")
    public ResponseEntity<?> getStatus(
            @PathVariable Long workspaceId,
            @PathVariable Long requirementId) {

        logger.debug("GET /workflow/status/{}/{}", workspaceId, requirementId);

        Optional<Workflow> workflow =
                workflowUseCase.getLatestStatus(workspaceId, requirementId);

        return workflow.map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // APPROVE / REWORK WORKFLOW
    @PostMapping("/approve")
    public ResponseEntity<?> approveWorkflow(
            @Valid @RequestBody WorkflowApprovalRequest request) {

        logger.info("POST /workflow/approve - workspaceId={}, decision={}", request.getWorkspaceId(), request.getDecision());
        try {
            Workflow result = workflowUseCase.approveWorkflow(request);
            logger.info("Workflow approval processed: workflowId={}, newState={}", result.getId(), result.getState());
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException | IllegalStateException e) {
            logger.warn("Bad request on /workflow/approve: {}", e.getMessage());
            return ResponseEntity.badRequest().body(errorMap(e.getMessage()));
        } catch (RuntimeException e) {
            logger.error("Error on /workflow/approve: {}", e.getMessage(), e);
            return ResponseEntity.internalServerError().body(errorMap(e.getMessage()));
        }
    }

    // GET ALL WORKFLOWS
    @GetMapping("/all")
    public ResponseEntity<?> getAllWorkflows() {
        logger.debug("GET /workflow/all");
        return ResponseEntity.ok(workflowUseCase.getAllWorkflows());
    }

    // REVERT WORKFLOW VERSION
    @PostMapping("/revert")
    public ResponseEntity<?> revertWorkflow(
            @RequestBody WorkflowRevertRequest request) {

        logger.info("POST /workflow/revert - workspaceId={}, version={}", request.getWorkspaceId(), request.getVersion());
        try {
            Workflow workflow = workflowUseCase.revertWorkflow(
                    request.getWorkspaceId(),
                    request.getRequirementId(),
                    request.getVersion());
            return ResponseEntity.ok(workflow);
        } catch (IllegalArgumentException | IllegalStateException e) {
            return ResponseEntity.badRequest().body(errorMap(e.getMessage()));
        } catch (RuntimeException e) {
            return ResponseEntity.internalServerError().body(errorMap(e.getMessage()));
        }
    }

    // GET AGENT OUTPUT - View intermediate agent output file contents
    @GetMapping("/agent-output")
    public ResponseEntity<?> getAgentOutput(
            @RequestParam int agentNumber,
            @RequestParam Long workspaceId,
            @RequestParam Long requirementId,
            @RequestParam(required = false) Long userStoryId) {

        logger.debug("GET /workflow/agent-output - agentNumber={}, workspaceId={}", agentNumber, workspaceId);
        try {
            String output = workflowUseCase.getAgentOutput(
                    agentNumber, workspaceId, requirementId, userStoryId);

            Map<String, Object> response = new LinkedHashMap<>();
            response.put("agentNumber", agentNumber);
            response.put("workspaceId", workspaceId);
            response.put("requirementId", requirementId);
            if (userStoryId != null) {
                response.put("userStoryId", userStoryId);
            }
            response.put("content", output);

            return ResponseEntity.ok(response);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(errorMap(e.getMessage()));
        } catch (RuntimeException e) {
            return ResponseEntity.internalServerError().body(errorMap(e.getMessage()));
        }
    }

    // GET AGENT PIPELINE CONFIG
    @GetMapping("/agents/config")
    public ResponseEntity<?> getAgentPipelineConfig() {
        logger.debug("GET /workflow/agents/config");
        List<AgentConfigProperties> agents = pipelineProperties.getEnabledAgentsInOrder();
        return ResponseEntity.ok(agents);
    }

    private Map<String, String> errorMap(String message) {
        Map<String, String> error = new LinkedHashMap<>();
        error.put("error", message);
        return error;
    }
}
