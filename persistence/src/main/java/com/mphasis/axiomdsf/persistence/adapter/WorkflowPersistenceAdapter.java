package com.mphasis.axiomdsf.persistence.adapter;

import com.mphasis.axiomdsf.persistence.port.out.WorkflowPersistencePort;
import com.mphasis.axiomdsf.persistence.entity.Workflow;
import com.mphasis.axiomdsf.persistence.repository.WorkflowRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class WorkflowPersistenceAdapter implements WorkflowPersistencePort {

    private static final Logger logger = LoggerFactory.getLogger(WorkflowPersistenceAdapter.class);

    @Autowired
    private WorkflowRepository repository;

    @Override
    public Workflow save(Workflow workflow) {
        logger.debug("Saving workflow: id={}, state={}, agent={}",
                workflow.getId(), workflow.getState(), workflow.getAgentName());
        return repository.save(workflow);
    }

    @Override
    public Optional<Workflow> findById(Long id) {
        logger.debug("Finding workflow by id={}", id);
        return repository.findById(id);
    }

    @Override
    public List<Workflow> findAll() {
        logger.debug("Finding all workflows");
        return repository.findAll();
    }

    @Override
    public Optional<Workflow> findLatestByWorkspaceAndRequirement(Long workspaceId, Long requirementId) {
        logger.debug("Finding latest workflow: workspaceId={}, requirementId={}", workspaceId, requirementId);
        return repository.findTopByWorkspaceIdAndRequirementIdOrderByCreatedAtDesc(workspaceId, requirementId);
    }

    @Override
    public List<Workflow> findByWorkspaceAndRequirement(Long workspaceId, Long requirementId) {
        logger.debug("Finding workflows: workspaceId={}, requirementId={}", workspaceId, requirementId);
        return repository.findByWorkspaceIdAndRequirementId(workspaceId, requirementId);
    }
}
