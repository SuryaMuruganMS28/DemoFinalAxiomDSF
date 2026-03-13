package com.mphasis.axiomdsf.cli;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.*;

/**
 * Handles workspace-related CLI commands using local file operations.
 */
public class WorkspaceCommandHandler {

    private static final Logger logger = LoggerFactory.getLogger(WorkspaceCommandHandler.class);

    private final WorkspaceManager workspaceManager;

    public WorkspaceCommandHandler(WorkspaceManager workspaceManager) {
        this.workspaceManager = workspaceManager;
    }

    public void handle(CommandParser cmd) {
        switch (cmd.getAction()) {
            case "create":
                handleCreate(cmd);
                break;
            case "list":
                handleList();
                break;
            default:
                System.out.println("Unknown workspace command: " + cmd.getAction());
                System.out.println("Available: create | list");
                break;
        }
    }

    private void handleCreate(CommandParser cmd) {
        String name = cmd.requireArg("name");
        String description = cmd.hasArg("desc") ? cmd.getArg("desc") : "";
        String techStack = cmd.hasArg("tech") ? cmd.getArg("tech") : "";

        logger.info("Creating workspace: name={}, desc={}, tech={}", name, description, techStack);
        System.out.println("Creating workspace '" + name + "'...");

        try {
            PipelineState state = workspaceManager.createWorkspace(name, description, techStack);

            Map<String, String> info = new LinkedHashMap<>();
            info.put("Workspace ID", String.valueOf(state.getWorkspaceId()));
            info.put("Name", state.getWorkspaceName());
            info.put("Description", state.getDescription());
            info.put("Tech Stack", state.getTechStack());
            info.put("Path", workspaceManager.findWorkspaceDir(state.getWorkspaceId()).toString());
            ConsolePrinter.printSuccess("WORKSPACE CREATED SUCCESSFULLY", info);
        } catch (IOException e) {
            logger.error("Failed to create workspace", e);
            ConsolePrinter.printError("Failed to create workspace: " + e.getMessage());
        }
    }

    private void handleList() {
        try {
            List<PipelineState> workspaces = workspaceManager.listWorkspaces();
            if (workspaces.isEmpty()) {
                System.out.println("\nNo workspaces found. Use 'workspace create' to create one.");
                return;
            }
            System.out.println();
            System.out.println("┌─── WORKSPACES (" + workspaces.size() + " found) ───");
            for (PipelineState ws : workspaces) {
                System.out.println("│  #" + ws.getWorkspaceId() + "  " + ws.getWorkspaceName()
                    + "  [" + ws.getTechStack() + "]  requirements: " + ws.getRequirements().size());
            }
            System.out.println("└────────────────────────────────────────────────────");
        } catch (IOException e) {
            ConsolePrinter.printError("Failed to list workspaces: " + e.getMessage());
        }
    }
}
