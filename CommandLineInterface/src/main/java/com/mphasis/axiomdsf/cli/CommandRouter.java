package com.mphasis.axiomdsf.cli;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Routes parsed CLI commands to the appropriate handler logic.
 * Acts as the central dispatcher for all CLI operations.
 */
public class CommandRouter {

    private static final Logger logger = LoggerFactory.getLogger(CommandRouter.class);

    private final WorkspaceCommandHandler workspaceHandler;
    private final WorkflowCommandHandler workflowHandler;

    public CommandRouter(WorkspaceManager workspaceManager) {
        this.workspaceHandler = new WorkspaceCommandHandler(workspaceManager);
        this.workflowHandler = new WorkflowCommandHandler(workspaceManager);
    }

    public void execute(String line) {
        logger.debug("Executing command: {}", line);
        try {
            CommandParser cmd = CommandParser.parse(line);

            switch (cmd.getGroup()) {
                case "help":
                    printHelp();
                    break;
                case "workspace":
                    workspaceHandler.handle(cmd);
                    break;
                case "workflow":
                    workflowHandler.handle(cmd);
                    break;
                default:
                    System.out.println("Unknown command: " + cmd.getGroup());
                    System.out.println("Type 'help' to see available commands.");
                    break;
            }
        } catch (IllegalArgumentException e) {
            logger.warn("Invalid command argument: {}", e.getMessage());
            System.out.println("\n[ERROR] " + e.getMessage());
        } catch (Exception e) {
            logger.error("Unexpected error executing command: {}", line, e);
            System.out.println("\n[ERROR] Unexpected error: " + e.getMessage());
        }
    }

    private void printHelp() {
        System.out.println();
        System.out.println("\u2554\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2557");
        System.out.println("\u2551                  SDLC PIPELINE - AVAILABLE COMMANDS                   \u2551");
        System.out.println("\u2560\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2563");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  1. CREATE WORKSPACE                                                   \u2551");
        System.out.println("\u2551     workspace create --name <name> --desc <description> --tech <stack>  \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  2. LIST WORKSPACES                                                    \u2551");
        System.out.println("\u2551     workspace list                                                     \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  3. START WORKFLOW                                                     \u2551");
        System.out.println("\u2551     workflow start --workspace <id> --text <requirement>                \u2551");
        System.out.println("\u2551     workflow start --workspace <id> --file <filePath>                   \u2551");
        System.out.println("\u2551       Optional: --userstory <text>  --agent <agentName>                \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  4. WORKFLOW STATUS                                                    \u2551");
        System.out.println("\u2551     workflow status --workspace <id> --requirement <id>                 \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  5. APPROVE / REJECT / REWORK                                         \u2551");
        System.out.println("\u2551     workflow approve --workspace <id> --requirement <id>                \u2551");
        System.out.println("\u2551       Optional: --decision <APPROVE|REJECT|REWORK> --comments <text>   \u2551");
        System.out.println("\u2551       (Interactive prompt if --decision is omitted)                     \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  6. VIEW AGENT OUTPUT                                                  \u2551");
        System.out.println("\u2551     workflow output --agent <1-10> --workspace <id>                     \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  7. LIST ALL WORKFLOWS                                                 \u2551");
        System.out.println("\u2551     workflow all                                                       \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  AGENT PIPELINE (10 agents):                                           \u2551");
        System.out.println("\u2551   1. RequirementAnalysisRefinementAgent  6. LLDAgent                   \u2551");
        System.out.println("\u2551   2. HLSAgent                           7. CodingAgent                 \u2551");
        System.out.println("\u2551   3. HLDAgent                           8. BDDAgent                    \u2551");
        System.out.println("\u2551   4. UserStoryAgent                     9. SecurityAgent               \u2551");
        System.out.println("\u2551   5. TDDAgent                          10. StaticCodeAnalysisAgent     \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u2551  OTHER:  help | exit                                                   \u2551");
        System.out.println("\u2551                                                                        \u2551");
        System.out.println("\u255A\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u2550\u255D");
    }
}
