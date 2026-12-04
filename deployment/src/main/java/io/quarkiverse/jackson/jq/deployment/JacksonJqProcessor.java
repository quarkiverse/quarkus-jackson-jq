package io.quarkiverse.jackson.jq.deployment;

import java.lang.constant.ClassDesc;
import java.util.List;

import jakarta.inject.Singleton;

import io.quarkiverse.jackson.jq.EnvironmentBuilderFactory;
import io.quarkiverse.jackson.jq.EnvironmentProducer;
import io.quarkiverse.jackson.jq.internal.JacksonJqJsonMapperBuilderCustomizer;
import io.quarkus.arc.deployment.AdditionalBeanBuildItem;
import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.core.Phase;
import io.quarkus.core.deployment.service.ServiceRegistrar;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.nativeimage.ServiceProviderBuildItem;
import io.quarkus.gizmo2.creator.BlockCreator;
import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import net.thisptr.jackson.jq.v2.core.Environment;
import net.thisptr.jackson.jq.v2.spi.Function;
import net.thisptr.jackson.jq.v2.spi.JqLibrary;
import net.thisptr.jackson.jq.v2.spi.module.Module;

/**
 * Build steps of the jackson-jq extension.
 */
class JacksonJqProcessor {
    private static final String FEATURE = "jackson-jq";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    /**
     * Registers the {@code EnvironmentBuilderFactory} as a bean. The factory is created during the static init phase,
     * using the configured jq version and excluded functions. The {@code EnvironmentProducer} uses it to expose an
     * injectable {@code Environment<JsonNode>}.
     */
    @BuildStep
    void environmentBuilderFactoryBean(
            JacksonJqConfig config,
            BuildProducer<SyntheticBeanBuildItem> syntheticBeansBuildItemProducer,
            BuildProducer<AdditionalBeanBuildItem> additionalBeans,
            ServiceRegistrar serviceRegistrar) {

        String version = config.functions().version().toString();
        List<String> excludes = List.copyOf(config.functions().excludes().orElse(List.of()));

        serviceRegistrar.forService(EnvironmentBuilderFactory.class, "environment-builder-factory")
                .atPhase(Phase.STATIC_INIT)
                .onStart((startContext) -> new EnvironmentBuilderFactory(version, excludes));

        syntheticBeansBuildItemProducer.produce(SyntheticBeanBuildItem.configure(EnvironmentBuilderFactory.class)
                .serviceValue(EnvironmentBuilderFactory.class, "environment-builder-factory")
                .scope(Singleton.class)
                .unremovable()
                .done());

        syntheticBeansBuildItemProducer.produce(SyntheticBeanBuildItem.create(JacksonJqJsonMapperBuilderCustomizer.class)
                .addType(JsonMapperBuilderCustomizer.class)
                .scope(Singleton.class)
                .creator(cg -> {
                    BlockCreator bc = cg.createMethod();
                    bc.return_(bc.new_(ClassDesc.of(JacksonJqJsonMapperBuilderCustomizer.class.getName())));
                })
                .unremovable()
                .done());

        additionalBeans.produce(AdditionalBeanBuildItem.unremovableOf(EnvironmentProducer.class));
    }

    /**
     * Keeps the {@code Environment} and {@code EnvironmentBuilderFactory} beans even if the application does not
     * inject them by type.
     */
    @BuildStep
    UnremovableBeanBuildItem unremovableBeans() {
        return UnremovableBeanBuildItem.beanTypes(Environment.class, EnvironmentBuilderFactory.class);
    }

    /**
     * Registers for native image all the {@code Function}, {@code JqLibrary} and {@code Module} service providers
     * found in the classpath, since jackson-jq discovers them with {@link java.util.ServiceLoader}.
     */
    @BuildStep
    void registerModulesForNative(BuildProducer<ServiceProviderBuildItem> serviceProviders) {
        serviceProviders.produce(ServiceProviderBuildItem.allProvidersFromClassPath(Function.class.getName()));
        serviceProviders.produce(ServiceProviderBuildItem.allProvidersFromClassPath(JqLibrary.class.getName()));
        serviceProviders.produce(ServiceProviderBuildItem
                .allProvidersFromClassPath(Module.class.getName()));
    }
}
