package io.quarkiverse.jackson.jq;

import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

import net.thisptr.jackson.jq.v2.core.Environment;
import tools.jackson.databind.JsonNode;

/**
 * Exposes a jackson-jq {@link Environment} built by the extension as a CDI bean, so it can be injected with
 * {@code @Inject Environment<JsonNode> environment;}. Applications that need to customize the environment should use
 * the {@link EnvironmentBuilderFactory} instead.
 */
@Singleton
public class EnvironmentProducer {

    private final EnvironmentBuilderFactory environmentBuilderFactory;

    /**
     * @param environmentBuilderFactory the factory that creates the builder of the {@link Environment}.
     */
    public EnvironmentProducer(EnvironmentBuilderFactory environmentBuilderFactory) {
        this.environmentBuilderFactory = environmentBuilderFactory;
    }

    /**
     * @return the {@link Environment} built with the configuration provided by the extension.
     */
    @Produces
    @Singleton
    public Environment<JsonNode> produce() {
        return environmentBuilderFactory.newBuilder().build();
    }
}
