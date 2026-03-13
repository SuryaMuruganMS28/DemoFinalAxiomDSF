package com.mphasis.axiomdsf.business.service;

import com.mphasis.axiomdsf.business.config.AgentConfigProperties;
import com.mphasis.axiomdsf.business.config.AgentPipelineProperties;
import com.mphasis.axiomdsf.persistence.entity.Workspace;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class FileStorageService {

    private static final Logger logger = LoggerFactory.getLogger(FileStorageService.class);
    private static final String WORKSPACES_ROOT = "workspaces";

    private final AgentPipelineProperties pipelineProperties;

    public FileStorageService(AgentPipelineProperties pipelineProperties) {
        this.pipelineProperties = pipelineProperties;
    }

    /**
     * Clean up workspace directories on application startup.
     * The SQLite DB is already reset by schema.sql (DROP + CREATE),
     * so stale workspace folders must be removed to stay in sync.
     */
    @PostConstruct
    public void cleanupWorkspacesOnStartup() {
        Path workspacesRoot = Paths.get(WORKSPACES_ROOT);
        if (Files.exists(workspacesRoot)) {
            try (Stream<Path> walker = Files.walk(workspacesRoot)) {
                walker.sorted(Comparator.reverseOrder())
                        .forEach(path -> {
                            try {
                                Files.delete(path);
                            } catch (IOException e) {
                                logger.warn("Failed to delete: {}", path, e);
                            }
                        });
                logger.info("Cleaned up workspaces directory on startup");
            } catch (IOException e) {
                logger.warn("Failed to walk workspaces directory for cleanup", e);
            }
        }
    }

    public Path getWorkspaceDir(Workspace workspace) {
        return Paths.get(WORKSPACES_ROOT,
                "workspace-" + workspace.getId() + "_" + workspace.getProjectName());
    }

    public void createWorkspaceDirectories(Workspace workspace) throws IOException {
        Path wsDir = getWorkspaceDir(workspace);
        Files.createDirectories(wsDir.resolve("requirements"));
        Files.createDirectories(wsDir.resolve("workflows"));
        Files.createDirectories(wsDir.resolve("events"));
        Files.createDirectories(wsDir.resolve("logs"));
        Files.createDirectories(wsDir.resolve("orchestrator"));

        String agentsFolder = workspace.getProjectName() + "_agents";
        for (AgentConfigProperties agent : pipelineProperties.getEnabledAgentsInOrder()) {
            Files.createDirectories(wsDir.resolve(agentsFolder).resolve(agent.getAgentName()));
        }

        logger.info("Created workspace directories at: {}", wsDir);
    }

    public void saveMetadata(Workspace workspace) throws IOException {
        Path metaPath = getWorkspaceDir(workspace).resolve("metadata.json");
        String json = String.format(
                "{\n  \"id\" : %d,\n  \"projectName\" : \"%s\",\n  \"techStack\" : %s,\n  \"location\" : %s,\n  \"description\" : %s,\n  \"status\" : %s\n}",
                workspace.getId(),
                workspace.getProjectName(),
                workspace.getTechStack() != null ? "\"" + workspace.getTechStack() + "\"" : "null",
                workspace.getLocation() != null ? "\"" + workspace.getLocation() + "\"" : "null",
                workspace.getDescription() != null ? "\"" + workspace.getDescription() + "\"" : "null",
                workspace.isStatus());
        Files.writeString(metaPath, json);
    }

    public void saveRequirement(Workspace workspace, Long requirementId, String requirementText) throws IOException {
        Path reqDir = getWorkspaceDir(workspace).resolve("requirements").resolve("requirement-" + requirementId);
        Files.createDirectories(reqDir);
        Files.writeString(reqDir.resolve("requirement.txt"), requirementText);
        logger.debug("Saved requirement text to: {}", reqDir);
    }

    public Path getAgentInputPath(Workspace workspace, String agentName) {
        String agentsFolder = workspace.getProjectName() + "_agents";
        return getWorkspaceDir(workspace)
                .resolve(agentsFolder)
                .resolve(agentName)
                .resolve(agentName + "_Input.md");
    }

    public Path getAgentOutputPath(Workspace workspace, String agentName) {
        String agentsFolder = workspace.getProjectName() + "_agents";
        return getWorkspaceDir(workspace)
                .resolve(agentsFolder)
                .resolve(agentName)
                .resolve(agentName + "_Output.md");
    }

    /**
     * Build the combined input file for an agent by merging outputs of its dependencies.
     * For the first agent, the input is the requirement text itself.
     */
    public void prepareAgentInput(Workspace workspace, Long requirementId, String agentName) throws IOException {
        AgentConfigProperties agentConfig = pipelineProperties.getAgentByName(agentName)
                .orElseThrow(() -> new IllegalArgumentException("Unknown agent: " + agentName));

        Path inputPath = getAgentInputPath(workspace, agentName);
        Files.createDirectories(inputPath.getParent());

        String agentsFolder = workspace.getProjectName() + "_agents";
        List<String> deps = agentConfig.getDependencies();
        if (deps == null || deps.isEmpty()) {
            // First agent — use the requirement text as input
            Path reqFile = getWorkspaceDir(workspace)
                    .resolve("requirements")
                    .resolve("requirement-" + requirementId)
                    .resolve("requirement.txt");
            if (Files.exists(reqFile)) {
                String content = "# Input for " + agentName + "\n\n## Requirement\n\n" + Files.readString(reqFile);
                Files.writeString(inputPath, content);
            }
        } else {
            // Build a lightweight input file that references dependency outputs.
            // The agent will use its read tool to fetch each file.
            // For small dependencies (<4KB), inline them. For large ones, just reference.
            StringBuilder combined = new StringBuilder();
            combined.append("# Input for ").append(agentName).append("\n\n");

            for (String depType : deps) {
                pipelineProperties.getAgents().stream()
                        .filter(a -> a.getAgentType().equals(depType))
                        .findFirst()
                        .ifPresent(depAgent -> {
                            Path depOutput = getAgentOutputPath(workspace, depAgent.getAgentName());
                            String refPath = agentsFolder + "/" + depAgent.getAgentName()
                                    + "/" + depAgent.getAgentName() + "_Output.md";
                            if (Files.exists(depOutput)) {
                                try {
                                    String content = Files.readString(depOutput);
                                    if (content.length() < 4096) {
                                        // Small enough to inline
                                        combined.append("## ").append(depAgent.getAgentName()).append(" Output\n\n");
                                        combined.append(content);
                                        combined.append("\n\n");
                                    } else {
                                        // Too large — reference only, agent reads via tool
                                        combined.append("## ").append(depAgent.getAgentName())
                                                .append(" Output (read from file)\n\n");
                                        combined.append("Read the full output from: `").append(refPath).append("`\n\n");
                                    }
                                } catch (IOException e) {
                                    logger.warn("Could not read dependency output: {}", depOutput, e);
                                }
                            }
                        });
            }

            Files.writeString(inputPath, combined.toString());
        }

        logger.info("Prepared input for agent {} at: {}", agentName, inputPath);
    }

    /**
     * Prepare rework input: combines comments + previous output + original input.
     */
    public void prepareReworkInput(Workspace workspace, String agentName, String comments) throws IOException {
        Path currentInput = getAgentInputPath(workspace, agentName);
        Path currentOutput = getAgentOutputPath(workspace, agentName);

        StringBuilder reworkInput = new StringBuilder();
        reworkInput.append("# REWORK Input for ").append(agentName).append("\n\n");
        reworkInput.append("## Reviewer Comments\n\n").append(comments).append("\n\n");

        if (Files.exists(currentOutput)) {
            reworkInput.append("## Previous Output\n\n").append(Files.readString(currentOutput)).append("\n\n");
        }

        if (Files.exists(currentInput)) {
            reworkInput.append("## Original Input\n\n").append(Files.readString(currentInput)).append("\n\n");
        }

        Files.writeString(currentInput, reworkInput.toString());
        logger.info("Prepared rework input for agent {}", agentName);
    }

    public String readAgentOutput(Workspace workspace, String agentName) throws IOException {
        Path outputPath = getAgentOutputPath(workspace, agentName);
        if (!Files.exists(outputPath)) {
            throw new IllegalStateException("Agent output not found: " + outputPath);
        }
        return Files.readString(outputPath);
    }

    /**
     * Read the output of agent at the given execution order number.
     */
    public String readAgentOutputByOrder(Workspace workspace, int agentNumber) throws IOException {
        AgentConfigProperties agent = pipelineProperties.getAgentByOrder(agentNumber)
                .orElseThrow(() -> new IllegalArgumentException("No agent found at position: " + agentNumber));
        return readAgentOutput(workspace, agent.getAgentName());
    }
}
