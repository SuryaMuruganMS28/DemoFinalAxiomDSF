package com.mphasis.axiomdsf;

import com.mphasis.axiomdsf.business.config.AgentPipelineProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@SpringBootApplication
@EnableConfigurationProperties(AgentPipelineProperties.class)
public class AxiomDsfApplication {

	private static final Logger logger = LoggerFactory.getLogger(AxiomDsfApplication.class);

	public static void main(String[] args) {
		logger.info("Starting AxiomDsfApplication...");
		SpringApplication.run(AxiomDsfApplication.class, args);
		logger.info("AxiomDsfApplication started successfully");
	}

	@Bean(name = "agentExecutor")
	public Executor agentExecutor() {
		ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
		executor.setCorePoolSize(2);
		executor.setMaxPoolSize(4);
		executor.setQueueCapacity(10);
		executor.setThreadNamePrefix("agent-");
		executor.initialize();
		return executor;
	}

}
