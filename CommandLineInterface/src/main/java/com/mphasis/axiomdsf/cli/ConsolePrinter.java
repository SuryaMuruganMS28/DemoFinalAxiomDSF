package com.mphasis.axiomdsf.cli;

import java.util.Map;

/**
 * Utility for formatted console output with box-drawing characters.
 */
public class ConsolePrinter {

    public static void printSuccess(String title, Map<String, String> fields) {
        System.out.println();
        System.out.println("┌─── " + title + " ───");
        for (Map.Entry<String, String> entry : fields.entrySet()) {
            System.out.println("│  " + entry.getKey() + " : " + entry.getValue());
        }
        System.out.println("└────────────────────────────────────────────────────");
    }

    public static void printError(String message) {
        System.out.println();
        System.out.println("┌─── ERROR ──────────────────────────────────────────");
        System.out.println("│  " + message);
        System.out.println("└────────────────────────────────────────────────────");
    }

    public static void printInfo(String message) {
        System.out.println("[INFO] " + message);
    }

    public static void printWarning(String message) {
        System.out.println("[WARN] " + message);
    }

    /**
     * Display the full pipeline status showing all 10 agents with progress markers.
     */
    public static void printPipelineStatus(int currentSequence, String state, boolean isComplete) {
        System.out.println();
        System.out.println("┌─── PIPELINE STATUS ────────────────────────────────");
        for (AgentRegistry.AgentDef agent : AgentRegistry.getPipeline()) {
            String marker;
            String status;
            if (isComplete) {
                marker = "  \u2713 ";
                status = "COMPLETED";
            } else if (agent.getSequence() < currentSequence) {
                marker = "  \u2713 ";
                status = "APPROVED";
            } else if (agent.getSequence() == currentSequence) {
                marker = "  \u25CF ";
                status = state;
            } else {
                marker = "  \u25CB ";
                status = "PENDING";
            }
            System.out.printf("│%s%2d. %-40s %s%n", marker, agent.getSequence(), agent.getName(), status);
        }
        System.out.println("└────────────────────────────────────────────────────");
    }

    /**
     * Print a visual state flow diagram for the current agent.
     */
    public static void printStateFlow(String currentState) {
        String display = switch (currentState) {
            case "INIT" ->        "  \u25CF \u2500\u2500\u2500 \u25CB \u2500\u2500\u2500 \u25CB   (Initializing)";
            case "IN_PROGRESS" -> "  \u2713 \u2500\u2500\u2500 \u25CF \u2500\u2500\u2500 \u25CB   (Copilot is thinking...)";
            case "IN_REVIEW" ->   "  \u2713 \u2500\u2500\u2500 \u2713 \u2500\u2500\u2500 \u25CF   (Awaiting your review)";
            case "APPROVED" ->    "  \u2713 \u2500\u2500\u2500 \u2713 \u2500\u2500\u2500 \u2713   (Approved)";
            case "REJECTED" ->    "  \u2713 \u2500\u2500\u2500 \u2713 \u2500\u2500\u2500 \u2717   (Rejected)";
            case "REWORK" ->      "  \u2713 \u2500\u2500\u2500 \u21BA \u2500\u2500\u2500 \u25CB   (Reworking...)";
            case "COMPLETED" ->   "  \u2713 \u2500\u2500\u2500 \u2713 \u2500\u2500\u2500 \u2713   (Pipeline Complete)";
            default ->            "  ? \u2500\u2500\u2500 ? \u2500\u2500\u2500 ?   (" + currentState + ")";
        };
        System.out.println("│  State Flow : INIT → IN_PROGRESS → IN_REVIEW");
        System.out.println("│              " + display);
    }
}
