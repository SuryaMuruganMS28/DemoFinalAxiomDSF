package com.mphasis.axiomdsf.business.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

@ConfigurationProperties(prefix = "agent.pipeline")
public class AgentPipelineProperties {

    private List<AgentConfigProperties> agents = new ArrayList<>();

    public List<AgentConfigProperties> getAgents() { return agents; }
    public void setAgents(List<AgentConfigProperties> agents) { this.agents = agents; }

    public List<AgentConfigProperties> getEnabledAgentsInOrder() {
        return agents.stream()
                .filter(AgentConfigProperties::isEnabled)
                .sorted(Comparator.comparingInt(AgentConfigProperties::getExecutionOrder))
                .toList();
    }

    public Optional<AgentConfigProperties> getAgentByName(String agentName) {
        return agents.stream()
                .filter(a -> a.getAgentName().equals(agentName))
                .findFirst();
    }

    public Optional<AgentConfigProperties> getAgentByOrder(int executionOrder) {
        return agents.stream()
                .filter(a -> a.getExecutionOrder() == executionOrder && a.isEnabled())
                .findFirst();
    }

    public Optional<AgentConfigProperties> getNextAgent(String currentAgentName) {
        Optional<AgentConfigProperties> current = getAgentByName(currentAgentName);
        if (current.isEmpty() || current.get().getNextAgent() == null) {
            return Optional.empty();
        }
        return getAgentByName(current.get().getNextAgent());
    }

    public Optional<AgentConfigProperties> getFirstAgent() {
        return getEnabledAgentsInOrder().stream().findFirst();
    }
}
