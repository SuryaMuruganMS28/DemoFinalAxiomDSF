package com.mphasis.axiomdsf.cli;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

/**
 * Handles all workflow-related CLI commands using local file-based orchestration.
 * Manages the 10-agent SDLC pipeline by preparing input files, tracking state,
 * and watching for agent output files.
 */
public class WorkflowCommandHandler {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowCommandHandler.class);
    private static final int POLL_INTERVAL_MS = 3000;
    private static final int MAX_POLL_ATTEMPTS = 6000; // ~5 hours max
    private static final int COPILOT_TIMEOUT_MINUTES = 15;

    private final WorkspaceManager workspaceManager;
    private final Path projectRoot;
    private final String copilotCommand;

    public WorkflowCommandHandler(WorkspaceManager workspaceManager) {
        this.workspaceManager = workspaceManager;
        this.projectRoot = workspaceManager.getWorkspacesRoot().getParent();
        this.copilotCommand = detectCopilotCommand();
    }

    private String detectCopilotCommand() {
        // Try to find copilot.cmd on the system
        for (String cmd : new String[]{"copilot.cmd", "copilot"}) {
            try {
                Process p = new ProcessBuilder(cmd, "--version")
                        .redirectErrorStream(true)
                        .start();
                boolean done = p.waitFor(5, TimeUnit.SECONDS);
                if (done && p.exitValue() == 0) {
                    logger.info("Copilot CLI found: {}", cmd);
                    return cmd;
                }
                if (!done) p.destroyForcibly();
            } catch (Exception ignored) {}
        }
        logger.warn("Copilot CLI not found on PATH. Will poll for manual agent invocation.");
        return null;
    }

    public void handle(CommandParser cmd) {
        switch (cmd.getAction()) {
            case "start":
                handleStart(cmd);
                break;
            case "status":
                handleStatus(cmd);
                break;
            case "approve":
                handleApprove(cmd);
                break;
            case "output":
                handleOutput(cmd);
                break;
            case "all":
                handleAll();
                break;
            default:
                System.out.println("Unknown workflow command: " + cmd.getAction());
                System.out.println("Available: start | status | approve | output | all");
                break;
        }
    }

    // --- workflow start ---

    private void handleStart(CommandParser cmd) {
        int workspaceId = cmd.requireIntArg("workspace");

        try {
            PipelineState state = workspaceManager.loadState(workspaceId);
            if (state == null) {
                ConsolePrinter.printError("Workspace not found: " + workspaceId);
                return;
            }

            // Get requirement text
            String requirementText;
            if (cmd.hasArg("file")) {
                Path filePath = Paths.get(cmd.getArg("file"));
                if (!Files.exists(filePath)) {
                    ConsolePrinter.printError("File not found: " + filePath);
                    return;
                }
                requirementText = Files.readString(filePath);
            } else if (cmd.hasArg("text")) {
                requirementText = cmd.getArg("text");
            } else {
                ConsolePrinter.printError("Must provide either --text <requirement> or --file <filePath>");
                return;
            }

            String userStory = cmd.hasArg("userstory") ? cmd.getArg("userstory") : null;

            // Determine starting agent
            int startSequence = 1;
            if (cmd.hasArg("agent")) {
                AgentRegistry.AgentDef agentDef = AgentRegistry.getByName(cmd.getArg("agent"));
                if (agentDef != null) {
                    startSequence = agentDef.getSequence();
                }
            }

            // Create requirement entry
            int reqId = state.getNextRequirementId();
            PipelineState.RequirementState req = new PipelineState.RequirementState();
            req.setRequirementId(reqId);
            req.setText(requirementText);
            req.setUserStory(userStory);
            req.setCurrentAgentSequence(startSequence);
            req.setState("IN_PROGRESS");
            req.setCompletionStatus(false);
            req.setStartedAt(LocalDateTime.now().toString());
            state.getRequirements().add(req);

            // Save requirement to file
            Path wsDir = workspaceManager.findWorkspaceDir(workspaceId);
            Path reqFile = wsDir.resolve("requirements").resolve("requirement-" + reqId + ".md");
            Files.writeString(reqFile, requirementText);

            // Prepare input file for the starting agent
            AgentRegistry.AgentDef agent = AgentRegistry.getBySequence(startSequence);
            prepareAgentInput(state, req, agent);

            // Save state
            workspaceManager.saveState(state);

            System.out.println("\n  Workflow started for workspace " + workspaceId);
            System.out.println("  Requirement ID: " + reqId);
            System.out.println("  Starting agent: " + agent.getName() + " (#" + agent.getSequence() + ")");
            System.out.println();
            System.out.println("  \u25CF INIT          \u2192 Agent initialized");
            System.out.println("  \u25CF IN_PROGRESS   \u2192 Input file prepared, invoking agent...");
            System.out.println();
            System.out.println("  Input:  " + agent.getName() + "/" + agent.getInputFileName());
            System.out.println("  Output: " + agent.getName() + "/" + agent.getOutputFileName());
            System.out.println();

            // Watch for output file
            watchForOutput(state, req, agent);

        } catch (IOException e) {
            logger.error("Failed to start workflow", e);
            ConsolePrinter.printError("Failed to start workflow: " + e.getMessage());
        }
    }

    // --- workflow status ---

    private void handleStatus(CommandParser cmd) {
        int workspaceId = cmd.requireIntArg("workspace");
        int requirementId = cmd.requireIntArg("requirement");

        try {
            PipelineState state = workspaceManager.loadState(workspaceId);
            if (state == null) {
                ConsolePrinter.printError("Workspace not found: " + workspaceId);
                return;
            }

            PipelineState.RequirementState req = state.getRequirement(requirementId);
            if (req == null) {
                ConsolePrinter.printError("Requirement not found: " + requirementId);
                return;
            }

            AgentRegistry.AgentDef agent = AgentRegistry.getBySequence(req.getCurrentAgentSequence());

            // Auto-detect if output file exists
            Path agentDir = workspaceManager.getAgentDir(workspaceId, agent.getName());
            Path outputFile = agentDir.resolve(agent.getOutputFileName());
            if ("IN_PROGRESS".equals(req.getState()) && Files.exists(outputFile) && Files.size(outputFile) > 0) {
                req.setState("IN_REVIEW");
                workspaceManager.saveState(state);
            }

            System.out.println();
            System.out.println("\u250C\u2500\u2500\u2500 WORKFLOW STATUS \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500");
            System.out.println("\u2502  Workspace    : " + state.getWorkspaceName() + " (#" + workspaceId + ")");
            System.out.println("\u2502  Requirement  : #" + requirementId);
            System.out.println("\u2502  Agent        : " + agent.getName() + " (#" + agent.getSequence() + ")");
            System.out.println("\u2502  State        : " + req.getState());
            System.out.println("\u2502  Completed    : " + req.isCompletionStatus());
            System.out.println("\u2502");
            ConsolePrinter.printStateFlow(req.getState());
            System.out.println("\u2514\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500");

            ConsolePrinter.printPipelineStatus(req.getCurrentAgentSequence(), req.getState(), req.isCompletionStatus());
        } catch (IOException e) {
            ConsolePrinter.printError("Failed to get status: " + e.getMessage());
        }
    }

    // --- workflow approve ---

    private void handleApprove(CommandParser cmd) {
        int workspaceId = cmd.requireIntArg("workspace");
        int requirementId = cmd.requireIntArg("requirement");

        try {
            PipelineState state = workspaceManager.loadState(workspaceId);
            if (state == null) {
                ConsolePrinter.printError("Workspace not found: " + workspaceId);
                return;
            }

            PipelineState.RequirementState req = state.getRequirement(requirementId);
            if (req == null) {
                ConsolePrinter.printError("Requirement not found: " + requirementId);
                return;
            }

            AgentRegistry.AgentDef currentAgent = AgentRegistry.getBySequence(req.getCurrentAgentSequence());

            // Auto-detect if output file exists
            Path agentDir = workspaceManager.getAgentDir(workspaceId, currentAgent.getName());
            Path outputFile = agentDir.resolve(currentAgent.getOutputFileName());
            if ("IN_PROGRESS".equals(req.getState()) && Files.exists(outputFile) && Files.size(outputFile) > 0) {
                req.setState("IN_REVIEW");
                workspaceManager.saveState(state);
            }

            // Display current status
            System.out.println();
            System.out.println("\u250C\u2500\u2500\u2500 WORKFLOW STATUS \u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500");
            System.out.println("\u2502  Agent      : " + currentAgent.getName() + " (#" + currentAgent.getSequence() + ")");
            System.out.println("\u2502  State      : " + req.getState());
            System.out.println("\u2502");
            ConsolePrinter.printStateFlow(req.getState());
            System.out.println("\u2514\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500");

            if ("IN_PROGRESS".equals(req.getState())) {
                System.out.println("\n[INFO] Agent '" + currentAgent.getName() + "' is still IN_PROGRESS.");
                System.out.println("       Waiting for output file: " + currentAgent.getOutputFileName());
                watchForOutput(state, req, currentAgent);
                return;
            }

            if ("COMPLETED".equals(req.getState())) {
                System.out.println("\n[INFO] Pipeline is already complete.");
                return;
            }

            if ("REJECTED".equals(req.getState())) {
                System.out.println("\n[INFO] Pipeline has been rejected. No further actions possible.");
                return;
            }

            if (!"IN_REVIEW".equals(req.getState())) {
                System.out.println("\n[INFO] Agent is in state: " + req.getState() + ". Cannot approve.");
                return;
            }

            // Get decision
            String decision;
            String comments = null;

            if (cmd.hasArg("decision")) {
                decision = cmd.getArg("decision").toUpperCase();
                comments = cmd.hasArg("comments") ? cmd.getArg("comments") : null;
            } else {
                // Interactive prompt
                System.out.println();
                System.out.println("\u2554\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2557");
                System.out.println("\u2551  Agent '" + currentAgent.getName() + "' is IN_REVIEW");
                System.out.println("\u2551  Choose an action:                                 ");
                System.out.println("\u2551    1. APPROVE  - Approve and move to next agent    ");
                System.out.println("\u2551    2. REJECT   - Reject the workflow               ");
                System.out.println("\u2551    3. REWORK   - Send back for rework              ");
                System.out.println("\u255A\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u255D");
                System.out.print("\nEnter decision (APPROVE/REJECT/REWORK): ");
                System.out.flush();

                BufferedReader reader = new BufferedReader(new InputStreamReader(System.in));
                decision = reader.readLine();
                if (decision == null || decision.isBlank()) {
                    ConsolePrinter.printError("No decision provided.");
                    return;
                }
                decision = decision.trim().toUpperCase();

                if ("REWORK".equals(decision)) {
                    System.out.print("Enter rework comments: ");
                    System.out.flush();
                    comments = reader.readLine();
                }
            }

            if (!"APPROVE".equals(decision) && !"REJECT".equals(decision) && !"REWORK".equals(decision)) {
                ConsolePrinter.printError("Invalid decision: " + decision + ". Must be APPROVE, REJECT, or REWORK.");
                return;
            }

            applyDecision(state, req, currentAgent, decision, comments);
        } catch (IOException e) {
            ConsolePrinter.printError("Failed to approve: " + e.getMessage());
        }
    }

    private void applyDecision(PipelineState state, PipelineState.RequirementState req,
                               AgentRegistry.AgentDef currentAgent, String decision, String comments) throws IOException {
        System.out.println("\n[Orchestrator] Applying decision: " + decision + " for agent '" + currentAgent.getName() + "'...");

        switch (decision) {
            case "APPROVE":
                if (currentAgent.getSequence() >= AgentRegistry.getTotalAgents()) {
                    // Last agent — pipeline complete
                    req.setState("COMPLETED");
                    req.setCompletionStatus(true);
                    workspaceManager.saveState(state);
                    System.out.println("All agents complete! Pipeline finished successfully.");
                    ConsolePrinter.printPipelineStatus(currentAgent.getSequence() + 1, "COMPLETED", true);
                } else {
                    // Advance to next agent
                    int nextSeq = currentAgent.getSequence() + 1;
                    AgentRegistry.AgentDef nextAgent = AgentRegistry.getBySequence(nextSeq);

                    req.setCurrentAgentSequence(nextSeq);
                    req.setState("IN_PROGRESS");

                    // Prepare input for next agent
                    prepareAgentInput(state, req, nextAgent);
                    workspaceManager.saveState(state);

                    System.out.println("Agent '" + currentAgent.getName() + "' approved.");
                    System.out.println("Next agent: " + nextAgent.getName() + " (#" + nextSeq + ")");
                    System.out.println();
                    System.out.println("  Input:  " + nextAgent.getName() + "/" + nextAgent.getInputFileName());
                    System.out.println("  Output: " + nextAgent.getName() + "/" + nextAgent.getOutputFileName());
                    System.out.println();

                    // Watch for output
                    watchForOutput(state, req, nextAgent);
                }
                break;

            case "REJECT":
                req.setState("REJECTED");
                workspaceManager.saveState(state);
                System.out.println("Workflow rejected at agent '" + currentAgent.getName() + "'.");
                break;

            case "REWORK":
                // Delete existing output to force regeneration
                Path agentDir = workspaceManager.getAgentDir(state.getWorkspaceId(), currentAgent.getName());
                Path outputFile = agentDir.resolve(currentAgent.getOutputFileName());
                if (Files.exists(outputFile)) {
                    Files.delete(outputFile);
                }
                // Delete extra output files
                for (String extra : currentAgent.getExtraOutputFiles()) {
                    Path extraFile = agentDir.resolve(extra);
                    if (Files.exists(extraFile)) Files.delete(extraFile);
                }

                // Append rework comments to the input file
                if (comments != null && !comments.isBlank()) {
                    Path inputFile = agentDir.resolve(currentAgent.getInputFileName());
                    String existing = Files.readString(inputFile);
                    String updated = existing + "\n\n---\n# REWORK COMMENTS\n" + comments + "\n";
                    Files.writeString(inputFile, updated);
                }

                req.setState("IN_PROGRESS");
                workspaceManager.saveState(state);
                System.out.println("Agent '" + currentAgent.getName() + "' sent back for rework.");
                if (comments != null) {
                    System.out.println("  Comments: " + comments);
                }
                System.out.println();

                watchForOutput(state, req, currentAgent);
                break;
        }
    }

    // --- workflow output ---

    private void handleOutput(CommandParser cmd) {
        int agentNumber = cmd.requireIntArg("agent");
        int workspaceId = cmd.requireIntArg("workspace");

        AgentRegistry.AgentDef agent = AgentRegistry.getBySequence(agentNumber);
        if (agent == null) {
            ConsolePrinter.printError("Invalid agent number: " + agentNumber + ". Must be 1-10.");
            return;
        }

        try {
            Path agentDir = workspaceManager.getAgentDir(workspaceId, agent.getName());
            if (agentDir == null) {
                ConsolePrinter.printError("Workspace not found: " + workspaceId);
                return;
            }

            Path outputFile = agentDir.resolve(agent.getOutputFileName());
            if (!Files.exists(outputFile)) {
                ConsolePrinter.printError("Output file not found for agent '" + agent.getName()
                    + "'. Agent may not have run yet.");
                return;
            }

            String content = Files.readString(outputFile);
            System.out.println();
            System.out.println("\u250C\u2500\u2500\u2500 AGENT OUTPUT: " + agent.getName() + " (#" + agentNumber + ") \u2500\u2500\u2500");
            System.out.println("\u2502  File: " + outputFile.getFileName());
            System.out.println("\u2502  Size: " + content.length() + " chars");
            System.out.println("\u251C\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500");
            System.out.println(content);
            System.out.println("\u2514\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500");

        } catch (IOException e) {
            ConsolePrinter.printError("Failed to read output: " + e.getMessage());
        }
    }

    // --- workflow all ---

    private void handleAll() {
        try {
            List<PipelineState> workspaces = workspaceManager.listWorkspaces();
            if (workspaces.isEmpty()) {
                System.out.println("\nNo workflows found.");
                return;
            }
            System.out.println();
            System.out.println("\u250C\u2500\u2500\u2500 ALL WORKFLOWS \u2500\u2500\u2500");
            for (PipelineState ws : workspaces) {
                for (PipelineState.RequirementState req : ws.getRequirements()) {
                    AgentRegistry.AgentDef agent = AgentRegistry.getBySequence(req.getCurrentAgentSequence());
                    String agentName = agent != null ? agent.getName() : "?";
                    System.out.println("\u2502  workspace=" + ws.getWorkspaceId()
                        + "  req=" + req.getRequirementId()
                        + "  agent=" + agentName
                        + "  state=" + req.getState()
                        + "  complete=" + req.isCompletionStatus());
                }
            }
            System.out.println("\u2514\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500\u2500");
        } catch (IOException e) {
            ConsolePrinter.printError("Failed to list workflows: " + e.getMessage());
        }
    }

    // --- Input Preparation ---

    private void prepareAgentInput(PipelineState state, PipelineState.RequirementState req,
                                   AgentRegistry.AgentDef agent) throws IOException {
        Path agentDir = workspaceManager.getAgentDir(state.getWorkspaceId(), agent.getName());
        Path inputFile = agentDir.resolve(agent.getInputFileName());

        StringBuilder content = new StringBuilder();

        // Context header
        content.append("# Agent Execution Context\n");
        content.append("- **Project**: ").append(state.getWorkspaceName()).append("\n");
        content.append("- **Tech Stack**: ").append(state.getTechStack()).append("\n");
        content.append("- **Description**: ").append(state.getDescription()).append("\n");
        content.append("- **Agent**: ").append(agent.getName()).append(" (#").append(agent.getSequence()).append(")\n");
        content.append("- **Output Path**: ").append(state.getWorkspaceName()).append("_agents/")
               .append(agent.getName()).append("/").append(agent.getOutputFileName()).append("\n");
        content.append("\n---\n\n");

        if (agent.getSequence() == 1) {
            // First agent: raw requirement
            content.append("# Raw Requirement\n\n");
            content.append(req.getText()).append("\n");
            if (req.getUserStory() != null && !req.getUserStory().isBlank()) {
                content.append("\n# User Story\n\n");
                content.append(req.getUserStory()).append("\n");
            }
        } else {
            // Subsequent agents: combine outputs from source agents
            for (int sourceSeq : agent.getInputSourceAgents()) {
                AgentRegistry.AgentDef sourceAgent = AgentRegistry.getBySequence(sourceSeq);
                Path sourceDir = workspaceManager.getAgentDir(state.getWorkspaceId(), sourceAgent.getName());
                Path sourceOutput = sourceDir.resolve(sourceAgent.getOutputFileName());
                if (Files.exists(sourceOutput)) {
                    content.append("# Input from ").append(sourceAgent.getName())
                           .append(" (Agent #").append(sourceSeq).append(")\n\n");
                    content.append(Files.readString(sourceOutput));
                    content.append("\n\n---\n\n");
                } else {
                    content.append("# [WARNING] Output not found from ").append(sourceAgent.getName()).append("\n\n");
                }
            }
        }

        Files.writeString(inputFile, content.toString());
        logger.info("Prepared input file: {}", inputFile);
    }

    // --- File Watching & Copilot CLI Invocation ---

    private void watchForOutput(PipelineState state, PipelineState.RequirementState req,
                                AgentRegistry.AgentDef agent) {
        try {
            Path agentDir = workspaceManager.getAgentDir(state.getWorkspaceId(), agent.getName());
            Path outputFile = agentDir.resolve(agent.getOutputFileName());

            // Check if output already exists
            if (Files.exists(outputFile) && Files.size(outputFile) > 0) {
                req.setState("IN_REVIEW");
                workspaceManager.saveState(state);
                System.out.println("  Output file already exists. Agent is IN_REVIEW.");
                return;
            }

            if (copilotCommand != null) {
                // Auto-invoke via Copilot CLI
                invokeCopilotAgent(state, req, agent, outputFile);
            } else {
                // Fall back to manual polling
                System.out.println("  Please invoke @" + agent.getName() + " in VS Code Copilot Chat");
                System.out.println();
                pollForOutput(state, req, agent, outputFile);
            }

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            System.out.println("\n  Interrupted. Agent is still IN_PROGRESS. Check status later.");
        } catch (IOException e) {
            ConsolePrinter.printError("Error watching for output: " + e.getMessage());
        }
    }

    /**
     * Invoke Copilot CLI to run the agent automatically.
     */
    private void invokeCopilotAgent(PipelineState state, PipelineState.RequirementState req,
                                     AgentRegistry.AgentDef agent, Path outputFile)
            throws IOException, InterruptedException {

        Path wsDir = workspaceManager.findWorkspaceDir(state.getWorkspaceId());
        String agentsFolder = state.getWorkspaceName() + "_agents";

        String inputRef = agentsFolder + "/" + agent.getName() + "/" + agent.getInputFileName();
        String outputRef = agentsFolder + "/" + agent.getName() + "/" + agent.getOutputFileName();

        String prompt = String.format(
                "Project name is '%s'. "
                        + "Read your input file at: %s "
                        + "(If any dependency says 'read from file', use the read tool to fetch that file too.) "
                        + "Process the input according to your instructions. "
                        + "You MUST write your complete markdown output to: %s "
                        + "Do NOT just describe what you will do — actually generate the full content and write it to the file.",
                state.getWorkspaceName(), inputRef, outputRef);

        List<String> command = new ArrayList<>();
        command.add(copilotCommand);
        command.add("--agent");
        command.add(agent.getName());
        command.add("-p");
        command.add(prompt);
        command.add("--allow-all-tools");
        command.add("--output-format");
        command.add("text");
        command.add("--add-dir");
        command.add(projectRoot.toString());
        command.add("--add-dir");
        command.add(wsDir.toAbsolutePath().toString());

        logger.info("Invoking Copilot CLI: {} --agent {} --add-dir {} --add-dir {}",
                copilotCommand, agent.getName(), projectRoot, wsDir.toAbsolutePath());

        System.out.println("  Invoking Copilot CLI for agent: " + agent.getName());

        ProcessBuilder pb = new ProcessBuilder(command);
        pb.directory(wsDir.toAbsolutePath().toFile());
        pb.redirectErrorStream(true);
        // Redirect stdin from NUL so copilot doesn't hang waiting for input
        pb.redirectInput(new File(System.getProperty("os.name").toLowerCase().contains("win") ? "NUL" : "/dev/null"));

        long outputSizeBefore = Files.exists(outputFile) ? Files.size(outputFile) : -1;

        TimerDisplay timer = new TimerDisplay();
        timer.start("Agent " + agent.getName() + " running via Copilot CLI");

        Process process = pb.start();

        // Read stdout in background thread
        CompletableFuture<String> stdoutFuture = CompletableFuture.supplyAsync(() -> {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            } catch (IOException e) {
                logger.warn("Error reading copilot stdout for {}: {}", agent.getName(), e.getMessage());
            }
            return sb.toString().trim();
        });

        boolean finished = process.waitFor(COPILOT_TIMEOUT_MINUTES, TimeUnit.MINUTES);
        long elapsed = timer.stop();

        if (!finished) {
            logger.error("Copilot CLI timed out after {} minutes for agent {}.", COPILOT_TIMEOUT_MINUTES, agent.getName());
            process.destroyForcibly();
            process.waitFor(10, TimeUnit.SECONDS);

            // Check if agent managed to write output before timeout
            if (Files.exists(outputFile) && Files.size(outputFile) > 0
                    && Files.size(outputFile) != outputSizeBefore) {
                req.setState("IN_REVIEW");
                workspaceManager.saveState(state);
                System.out.println("  Agent timed out but output file was written. (" + elapsed + "s)");
                System.out.println("  State: IN_REVIEW");
                return;
            }

            ConsolePrinter.printError("Copilot CLI timed out after " + COPILOT_TIMEOUT_MINUTES
                    + " minutes for agent: " + agent.getName());
            System.out.println("  Falling back to manual mode. Invoke @" + agent.getName() + " in VS Code Copilot Chat.");
            pollForOutput(state, req, agent, outputFile);
            return;
        }

        int exitCode = process.exitValue();
        logger.info("Copilot CLI for agent {} exited with code {} in {}s", agent.getName(), exitCode, elapsed);

        // Get stdout
        String cliOutput;
        try {
            cliOutput = stdoutFuture.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            cliOutput = "";
        }

        // Check if output file was written
        boolean outputWritten = Files.exists(outputFile) && Files.size(outputFile) > 0
                && Files.size(outputFile) != outputSizeBefore;

        if (exitCode != 0 && !outputWritten) {
            logger.error("Copilot CLI exited with code {} for agent {}. Output:\n{}", exitCode, agent.getName(), cliOutput);
            ConsolePrinter.printError("Copilot CLI failed (exit code " + exitCode + ") for agent: " + agent.getName());
            System.out.println("  Falling back to manual mode. Invoke @" + agent.getName() + " in VS Code Copilot Chat.");
            pollForOutput(state, req, agent, outputFile);
            return;
        }

        if (!outputWritten && !cliOutput.isEmpty()) {
            // Agent didn't write file directly — save CLI stdout as output
            Path agentDir = workspaceManager.getAgentDir(state.getWorkspaceId(), agent.getName());
            Files.createDirectories(agentDir);
            Files.writeString(outputFile, cliOutput);
            outputWritten = true;
        }

        if (outputWritten) {
            req.setState("IN_REVIEW");
            workspaceManager.saveState(state);
            long fileSize = Files.size(outputFile);
            System.out.println("  Agent completed successfully! (" + elapsed + "s, " + fileSize + " bytes)");
            System.out.println("  " + agent.getName() + "/" + agent.getOutputFileName());
            System.out.println("  State: IN_REVIEW - Ready for your review.");
            System.out.println();
            System.out.println("  Use 'workflow approve --workspace " + state.getWorkspaceId()
                    + " --requirement " + req.getRequirementId() + "' to proceed.");
        } else {
            System.out.println("  Copilot CLI returned no output for agent " + agent.getName());
            System.out.println("  Falling back to manual mode.");
            pollForOutput(state, req, agent, outputFile);
        }
    }

    /**
     * Poll the filesystem waiting for the output file to appear (manual mode).
     */
    private void pollForOutput(PipelineState state, PipelineState.RequirementState req,
                               AgentRegistry.AgentDef agent, Path outputFile)
            throws IOException, InterruptedException {

        TimerDisplay timer = new TimerDisplay();
        timer.start("Copilot is thinking... waiting for " + agent.getOutputFileName());

        for (int i = 0; i < MAX_POLL_ATTEMPTS; i++) {
            Thread.sleep(POLL_INTERVAL_MS);
            if (Files.exists(outputFile) && Files.size(outputFile) > 0) {
                long elapsed = timer.stop();
                req.setState("IN_REVIEW");
                workspaceManager.saveState(state);
                System.out.println("  Agent output detected! (" + elapsed + "s)");
                System.out.println("  " + agent.getName() + "/" + agent.getOutputFileName());
                System.out.println("  State: IN_REVIEW - Ready for your review.");
                System.out.println();
                System.out.println("  Use 'workflow approve --workspace " + state.getWorkspaceId()
                    + " --requirement " + req.getRequirementId() + "' to proceed.");
                return;
            }
        }
        timer.stop();
        System.out.println("  Timeout waiting for output. Check status later with 'workflow status'.");
    }
}
