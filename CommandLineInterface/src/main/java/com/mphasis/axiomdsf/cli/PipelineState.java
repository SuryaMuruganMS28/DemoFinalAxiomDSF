package com.mphasis.axiomdsf.cli;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

/**
 * Represents the pipeline state for a workspace, persisted as state.json.
 * Tracks workspace metadata and per-requirement agent pipeline progress.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class PipelineState {

    private int workspaceId;
    private String workspaceName;
    private String description;
    private String techStack;
    private String createdAt;
    private List<RequirementState> requirements = new ArrayList<>();

    public int getWorkspaceId() { return workspaceId; }
    public void setWorkspaceId(int workspaceId) { this.workspaceId = workspaceId; }

    public String getWorkspaceName() { return workspaceName; }
    public void setWorkspaceName(String workspaceName) { this.workspaceName = workspaceName; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getTechStack() { return techStack; }
    public void setTechStack(String techStack) { this.techStack = techStack; }

    public String getCreatedAt() { return createdAt; }
    public void setCreatedAt(String createdAt) { this.createdAt = createdAt; }

    public List<RequirementState> getRequirements() { return requirements; }
    public void setRequirements(List<RequirementState> requirements) { this.requirements = requirements; }

    public RequirementState getRequirement(int requirementId) {
        return requirements.stream()
            .filter(r -> r.getRequirementId() == requirementId)
            .findFirst()
            .orElse(null);
    }

    public int getNextRequirementId() {
        return requirements.stream()
            .mapToInt(RequirementState::getRequirementId)
            .max()
            .orElse(0) + 1;
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static class RequirementState {
        private int requirementId;
        private String text;
        private String userStory;
        private int currentAgentSequence;
        private String state; // INIT, IN_PROGRESS, IN_REVIEW, APPROVED, REJECTED, REWORK, COMPLETED
        private boolean completionStatus;
        private String startedAt;

        public int getRequirementId() { return requirementId; }
        public void setRequirementId(int requirementId) { this.requirementId = requirementId; }

        public String getText() { return text; }
        public void setText(String text) { this.text = text; }

        public String getUserStory() { return userStory; }
        public void setUserStory(String userStory) { this.userStory = userStory; }

        public int getCurrentAgentSequence() { return currentAgentSequence; }
        public void setCurrentAgentSequence(int currentAgentSequence) { this.currentAgentSequence = currentAgentSequence; }

        public String getState() { return state; }
        public void setState(String state) { this.state = state; }

        public boolean isCompletionStatus() { return completionStatus; }
        public void setCompletionStatus(boolean completionStatus) { this.completionStatus = completionStatus; }

        public String getStartedAt() { return startedAt; }
        public void setStartedAt(String startedAt) { this.startedAt = startedAt; }
    }

    // --- Serialization ---

    private static final ObjectMapper MAPPER = new ObjectMapper();
    static {
        MAPPER.registerModule(new JavaTimeModule());
        MAPPER.enable(SerializationFeature.INDENT_OUTPUT);
    }

    public static PipelineState load(Path stateFile) throws IOException {
        if (!Files.exists(stateFile)) return null;
        return MAPPER.readValue(stateFile.toFile(), PipelineState.class);
    }

    public void save(Path stateFile) throws IOException {
        Files.createDirectories(stateFile.getParent());
        MAPPER.writeValue(stateFile.toFile(), this);
    }
}
