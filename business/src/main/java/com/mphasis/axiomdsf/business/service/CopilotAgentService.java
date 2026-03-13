package com.mphasis.axiomdsf.business.service;

import com.mphasis.axiomdsf.persistence.entity.Workspace;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

@Service
public class CopilotAgentService {

    private static final Logger logger = LoggerFactory.getLogger(CopilotAgentService.class);

    @Value("${agent.execution.provider:copilot-cli}")
    private String executionProvider;

    @Value("${agent.execution.copilot-command:copilot.cmd}")
    private String copilotCommand;

    @Value("${agent.execution.timeout-minutes:10}")
    private int timeoutMinutes;

    private final FileStorageService fileStorageService;

    // Patterns matching Copilot CLI tool-use log lines and session stats
    private static final Pattern CLI_NOISE_LINE = Pattern.compile(
            "^(●|✗|  └|  Path does not|Path does not exist"
                    + "|Total usage est:|API time spent:|Total session time:"
                    + "|Total code changes:|Breakdown by AI model:|\\s+gpt-"
                    + "|.*stored at:.*_Output|.*stored at:.*_agents/"
                    + "|\\d+ lines? read|\\d+ files? found"
                    + "|\\s+lines \\d+-\\d+"
                    + "|  \\S+_agents[/\\\\])"
    );

    public CopilotAgentService(FileStorageService fileStorageService) {
        this.fileStorageService = fileStorageService;
    }

    /**
     * Strip Copilot CLI tool-use log lines, session stats, and agent narration
     * from output. Extracts only the structured markdown content when headings
     * are present.
     */
    private String sanitizeCopilotOutput(String raw) {
        if (raw == null || raw.isEmpty()) return raw;
        String[] lines = raw.split("\n", -1);

        // Pass 1: Remove CLI noise lines
        List<String> cleaned = new ArrayList<>();
        for (String line : lines) {
            if (CLI_NOISE_LINE.matcher(line).find()) continue;
            cleaned.add(line);
        }

        // Pass 2: If markdown structure exists, extract only the structured block.
        // Agent output is typically wrapped in --- separators with ### headings inside.
        int firstSep = -1, lastSep = -1, firstHeading = -1;
        for (int i = 0; i < cleaned.size(); i++) {
            String t = cleaned.get(i).trim();
            if (t.equals("---") || t.equals("***") || t.equals("___")) {
                if (firstSep == -1) firstSep = i;
                lastSep = i;
            }
            if (t.startsWith("#") && firstHeading == -1) {
                firstHeading = i;
            }
        }

        int start, end;
        if (firstSep >= 0 && lastSep > firstSep) {
            // Content delimited by --- separators
            start = firstSep;
            end = lastSep;
        } else if (firstHeading >= 0) {
            // No --- pair but headings exist — extract from first heading
            start = firstHeading;
            end = cleaned.size() - 1;
            // Trim trailing narration: walk backwards past blank lines and narration
            while (end > start && cleaned.get(end).isBlank()) end--;
            // Keep trimming if trailing lines look like narration (no markdown markers)
            while (end > start) {
                String t = cleaned.get(end).trim();
                if (t.startsWith("#") || t.startsWith("-") || t.startsWith("*")
                        || t.startsWith("|") || t.startsWith(">") || t.startsWith("```")
                        || t.matches("^\\d+[.)]\\s.*") || t.isEmpty()) {
                    break;
                }
                end--;
            }
        } else {
            // No markdown structure — return cleaned text with leading blanks trimmed
            start = 0;
            end = cleaned.size() - 1;
        }

        StringBuilder sb = new StringBuilder();
        boolean contentStarted = false;
        for (int i = start; i <= end; i++) {
            String line = cleaned.get(i);
            if (!contentStarted && line.isBlank()) continue;
            contentStarted = true;
            sb.append(line).append("\n");
        }
        return sb.toString().strip();
    }

    /**
     * Invoke a Copilot CLI agent using ProcessBuilder.
     * Passes a short directive via -p referencing the input file path,
     * avoiding Windows command-line issues with long/multiline content.
     * The agent reads the full input from the file using its 'read' tool.
     */
    public String invokeAgent(Workspace workspace, String agentName) throws IOException, InterruptedException {
        Path inputPath = fileStorageService.getAgentInputPath(workspace, agentName);
        Path outputPath = fileStorageService.getAgentOutputPath(workspace, agentName);

        if (!Files.exists(inputPath)) {
            throw new IllegalStateException("Input file not found for agent " + agentName + ": " + inputPath);
        }

        long inputSize = Files.size(inputPath);
        logger.info("Invoking Copilot CLI agent: {} with input file ({} bytes) at {}", agentName, inputSize, inputPath);

        // Project root where .github/agents/ lives — needed for agent resolution
        Path projectRoot = Paths.get("").toAbsolutePath();

        // Workspace directory (e.g. workspaces/workspace-1_TheatreManagement)
        Path wsRelative = fileStorageService.getWorkspaceDir(workspace);
        Path wsAbsolute = projectRoot.resolve(wsRelative);
        String agentsFolder = workspace.getProjectName() + "_agents";

        // Build paths relative to workspace dir (matches agent.md template paths).
        // pb.directory is set to workspace dir so both template paths and these align.
        String inputRef = agentsFolder + "/" + agentName + "/" + agentName + "_Input.md";
        String outputRef = agentsFolder + "/" + agentName + "/" + agentName + "_Output.md";

        String prompt = String.format(
                "Project name is '%s'. "
                        + "Read your input file at: %s "
                        + "(If any dependency says 'read from file', use the read tool to fetch that file too.) "
                        + "Process the input according to your instructions. "
                        + "You MUST write your complete markdown output to: %s "
                        + "Do NOT just describe what you will do — actually generate the full content and write it to the file.",
                workspace.getProjectName(), inputRef, outputRef);

        List<String> command = new ArrayList<>();
        command.add(copilotCommand);
        command.add("--agent");
        command.add(agentName);
        command.add("-p");
        command.add(prompt);
        command.add("--allow-all-tools");
        command.add("--output-format");
        command.add("text");
        // Add both project root (for .github/agents resolution) and workspace dir
        // (for file read/write permissions) to the allowed directory list.
        command.add("--add-dir");
        command.add(projectRoot.toString());
        command.add("--add-dir");
        command.add(wsAbsolute.toString());

        logger.info("Copilot command: {} --agent {} -p <directive:{}chars> --add-dir {} --add-dir {}",
                copilotCommand, agentName, prompt.length(), projectRoot, wsAbsolute);

        ProcessBuilder pb = new ProcessBuilder(command);
        // Set working dir to workspace so paths in agent.md templates
        // AND prompt paths both resolve correctly for read/write operations.
        pb.directory(wsAbsolute.toFile());
        pb.redirectErrorStream(true);
        // Redirect stdin from NUL so the copilot process gets EOF immediately
        // on any stdin read — prevents it from hanging waiting for user input.
        pb.redirectInput(new File("NUL"));

        // Record output file state before invocation so we can detect agent-written output
        long outputSizeBefore = Files.exists(outputPath) ? Files.size(outputPath) : -1;

        long startTime = System.currentTimeMillis();
        logger.info("Starting copilot process for agent {}...", agentName);

        Process process = pb.start();

        // Read stdout/stderr in a background thread so the pipe buffer doesn't fill and block
        CompletableFuture<String> stdoutFuture = CompletableFuture.supplyAsync(() -> {
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(process.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line).append("\n");
                }
            } catch (IOException e) {
                logger.warn("Error reading copilot stdout for {}: {}", agentName, e.getMessage());
            }
            return sb.toString().trim();
        });

        // Wait for process to exit (this is the primary wait)
        boolean finished = process.waitFor(timeoutMinutes, TimeUnit.MINUTES);
        long elapsed = (System.currentTimeMillis() - startTime) / 1000;

        if (!finished) {
            logger.error("Copilot CLI timed out after {} minutes for agent {}. Killing process.", timeoutMinutes, agentName);
            process.destroyForcibly();
            process.waitFor(10, TimeUnit.SECONDS);

            // Even if timed out, check if the agent wrote the output file
            if (Files.exists(outputPath) && Files.size(outputPath) > 0
                    && Files.size(outputPath) != outputSizeBefore) {
                String result = sanitizeCopilotOutput(Files.readString(outputPath));
                Files.writeString(outputPath, result);
                logger.info("Agent {} timed out but output file exists ({} chars). Using it.", agentName, result.length());
                return result;
            }

            throw new IOException("Copilot CLI timed out after " + timeoutMinutes + " minutes for agent: " + agentName);
        }

        int exitCode = process.exitValue();
        logger.info("Copilot process for agent {} exited with code {} in {}s", agentName, exitCode, elapsed);

        // Get captured stdout (should be ready since process exited)
        String cliOutput;
        try {
            cliOutput = stdoutFuture.get(30, TimeUnit.SECONDS);
        } catch (Exception e) {
            logger.warn("Could not read copilot stdout for {}: {}", agentName, e.getMessage());
            cliOutput = "";
        }

        if (exitCode != 0) {
            logger.error("Copilot CLI exited with code {} for agent {}. Output:\n{}", exitCode, agentName, cliOutput);
            // Even on non-zero exit, check if the output file was written
            if (Files.exists(outputPath) && Files.size(outputPath) > 0
                    && Files.size(outputPath) != outputSizeBefore) {
                String result = sanitizeCopilotOutput(Files.readString(outputPath));
                Files.writeString(outputPath, result);
                logger.warn("Agent {} exited with error but output file exists ({} chars). Using it.", agentName, result.length());
                return result;
            }
            throw new IOException("Copilot CLI failed for agent " + agentName
                    + " (exit code " + exitCode + "): " + cliOutput);
        }

        // Prefer the output file written by the copilot agent.
        // Fall back to CLI stdout if the agent did not write the file.
        // Sanitize to strip CLI tool-use logs and session stats.
        String result;
        if (Files.exists(outputPath) && Files.size(outputPath) > 0
                && Files.size(outputPath) != outputSizeBefore) {
            result = sanitizeCopilotOutput(Files.readString(outputPath));
            Files.writeString(outputPath, result);
            logger.info("Agent {} output read from file: {} ({} chars)", agentName, outputPath, result.length());
        } else if (!cliOutput.isEmpty()) {
            result = sanitizeCopilotOutput(cliOutput);
            Files.createDirectories(outputPath.getParent());
            Files.writeString(outputPath, result);
            logger.info("Agent {} output captured from CLI stdout: {} ({} chars)", agentName, outputPath, result.length());
        } else {
            logger.warn("Copilot CLI returned no output for agent {}", agentName);
            result = "";
        }

        return result;
    }
}
