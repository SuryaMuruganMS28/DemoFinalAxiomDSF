package com.mphasis.axiomdsf.business.dto;

import jakarta.validation.constraints.NotBlank;

public class CreateWorkspaceRequest {

    @NotBlank
    private String projectName;

    private String description;
    private String techStack;
    private boolean status = true;

    public String getProjectName() { return projectName; }
    public void setProjectName(String projectName) { this.projectName = projectName; }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }

    public String getTechStack() { return techStack; }
    public void setTechStack(String techStack) { this.techStack = techStack; }

    public boolean isStatus() { return status; }
    public void setStatus(boolean status) { this.status = status; }
}
