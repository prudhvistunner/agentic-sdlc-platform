package com.agenticsdlc.orchestrator.ai;

import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.slf4j.LoggerFactory;

import java.util.UUID;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(AiProperties.class)
public class AiConfiguration {
    @Bean
    AiProvider aiProvider(AiProperties properties) {
        return new CopilotCliProvider(properties);
    }

    @Bean
    @ConditionalOnProperty(prefix = "agentic.ai", name = "smoke-test", havingValue = "true")
    ApplicationRunner aiSmokeTest(AiProvider provider) {
        return args -> {
            UUID id = UUID.randomUUID();
            AiResponse response = provider.execute(new AiRequest(id, "Respond with exactly AGENT_READY. Do not use tools."));
            if (!"AGENT_READY".equals(response.text())) {
                throw new AiExecutionException(AiFailureCategory.INVALID_RESPONSE, id, response.exitCode());
            }
            LoggerFactory.getLogger(AiConfiguration.class).info("AI_SMOKE_TEST_PASSED correlationId={} provider={} durationMs={}",
                    id, response.provider(), response.duration().toMillis());
        };
    }
}
