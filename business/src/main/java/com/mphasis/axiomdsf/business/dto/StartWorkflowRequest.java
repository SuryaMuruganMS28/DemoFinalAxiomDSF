package com.mphasis.axiomdsf.business.dto;

import jakarta.validation.constraints.NotNull;

public class StartWorkflowRequest {

    @NotNull
    private Long workspaceId;

    private String requirementText;
    private String inputFilePath;
    private String userStoryText;
    private String agentName;

    public Long getWorkspaceId() { return workspaceId; }
    public void setWorkspaceId(Long workspaceId) { this.workspaceId = workspaceId; }

    public String getRequirementText() { return requirementText; }
    public void setRequirementText(String requirementText) { this.requirementText = requirementText; }

    public String getInputFilePath() { return inputFilePath; }
    public void setInputFilePath(String inputFilePath) { this.inputFilePath = inputFilePath; }

    public String getUserStoryText() { return userStoryText; }
    public void setUserStoryText(String userStoryText) { this.userStoryText = userStoryText; }

    public String getAgentName() { return agentName; }
    public void setAgentName(String agentName) { this.agentName = agentName; }
}
