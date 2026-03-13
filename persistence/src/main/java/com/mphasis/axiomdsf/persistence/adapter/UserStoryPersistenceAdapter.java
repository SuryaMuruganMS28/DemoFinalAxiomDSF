package com.mphasis.axiomdsf.persistence.adapter;

import com.mphasis.axiomdsf.persistence.port.out.UserStoryPersistencePort;
import com.mphasis.axiomdsf.persistence.entity.UserStory;
import com.mphasis.axiomdsf.persistence.repository.UserStoryRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

@Component
public class UserStoryPersistenceAdapter implements UserStoryPersistencePort {

    private static final Logger logger = LoggerFactory.getLogger(UserStoryPersistenceAdapter.class);

    @Autowired
    private UserStoryRepository repository;

    @Override
    public UserStory save(UserStory userStory) {
        logger.debug("Saving user story: id={}, requirementId={}", userStory.getId(), userStory.getRequirementId());
        return repository.save(userStory);
    }

    @Override
    public Optional<UserStory> findById(Long id) {
        logger.debug("Finding user story by id={}", id);
        return repository.findById(id);
    }

    @Override
    public List<UserStory> findByRequirementId(Long requirementId) {
        logger.debug("Finding user stories by requirementId={}", requirementId);
        return repository.findByRequirementId(requirementId);
    }
}
