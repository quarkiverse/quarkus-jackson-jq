package io.quarkiverse.jackson.jq;

import java.util.HashSet;
import java.util.List;

import io.quarkiverse.jackson.jq.internal.FilteringFunctionLoader;
import io.quarkiverse.jackson.jq.internal.FilteringModuleLoader;
import io.quarkiverse.jackson.jq.internal.FunctionFilter;
import io.quarkus.arc.Arc;
import io.quarkus.arc.InstanceHandle;
import net.thisptr.jackson.jq.v2.core.Environment;
import net.thisptr.jackson.jq.v2.core.EnvironmentBuilder;
import net.thisptr.jackson.jq.v2.core.function.FunctionLoader;
import net.thisptr.jackson.jq.v2.core.function.loaders.ClassPathFunctionLoader;
import net.thisptr.jackson.jq.v2.core.module.ModuleLoader;
import net.thisptr.jackson.jq.v2.core.module.loaders.ClassPathModuleLoader;
import net.thisptr.jackson.jq.v2.json.impl.jackson3.Jackson3JsonProvider;
import net.thisptr.jackson.jq.v2.spi.version.Version;
import tools.jackson.databind.JacksonModule;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Creates {@link EnvironmentBuilder}s that are already configured with everything the extension provides: the
 * configured jq version, and the functions and modules found in the classpath, without the excluded functions.
 * <p>
 * It is registered as a CDI bean by the extension, so it can be injected with
 * {@code @Inject EnvironmentBuilderFactory environmentBuilderFactory;}. Applications that need to add their own
 * variables, constants, functions or modules should start from {@link #newBuilder()}:
 *
 * <pre>
 * Environment&lt;JsonNode&gt; environment = environmentBuilderFactory.newBuilder()
 *         .defineConstant("name", value)
 *         .build();
 * </pre>
 *
 * Instances of this class are thread-safe. The classpath is not scanned again for every builder, since all of them share
 * the same loaders.
 */
public class EnvironmentBuilderFactory {

    private final Version jqVersion;
    private final List<FunctionLoader> functionLoaders;
    private final List<ModuleLoader<JsonNode>> moduleLoaders;
    private final JsonMapper mapper;

    /**
     * Finds the functions and the modules in the classpath of the current thread, excluding the functions with the
     * given names. See {@link FunctionFilter#denyNames(java.util.Set)}.
     *
     * @param version the jq version, e.g. {@code 1.8.2}.
     * @param excludes the names of the functions to exclude, regardless of their arity. May be empty.
     */
    public EnvironmentBuilderFactory(String version, List<String> excludes) {
        this.jqVersion = Version.valueOf(version);
        try (InstanceHandle<JsonMapper> handle = Arc.container().instance(JsonMapper.class)) {
            this.mapper = handle.get();
        }
        if (this.mapper == null) {
            // should never happen, since quarkus-jackson is present.
            throw new IllegalStateException("Failed to get Quarkus provided JsonMapper");
        }
        List<String> names = this.mapper.registeredModules().stream().map(JacksonModule::getModuleName).toList();
        if (names.size() != 3) {
            throw new RuntimeException("MALO");
        }

        if (!names.contains("JsonQuery")) {
            throw new RuntimeException("MALO JsonQuery");
        }
        if (!names.contains("CustomTagModule")) {
            throw new RuntimeException("MALO CustomTagModule");
        }
        if (!names.contains("VertxTypes")) {
            throw new RuntimeException("MALO VertxTypes");
        }

        FunctionFilter filter = FunctionFilter.denyNames(new HashSet<>(excludes));
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        // The loaders of this environment are reused by all the builders. The builder memoizes the function loaders
        // it is given, and Environment#getFunctionLoaders() returns them already memoized.
        Environment<JsonNode> template = EnvironmentBuilder
                .withDefaultLoaders(new Jackson3JsonProvider(mapper), jqVersion)
                .clearModuleLoaders()
                .clearFunctionLoaders()
                .addFunctionLoader(new FilteringFunctionLoader(new ClassPathFunctionLoader(classLoader), filter))
                .addModuleLoader(new FilteringModuleLoader<>(new ClassPathModuleLoader<>(classLoader), filter))
                .build();
        this.functionLoaders = List.copyOf(template.getFunctionLoaders());
        this.moduleLoaders = List.copyOf(template.getModuleLoaders());
    }

    /**
     * @return a new {@link EnvironmentBuilder} that already includes the configuration provided by the extension. The
     *         builder is not shared, so it can be freely customized and its {@link EnvironmentBuilder#build() built}
     *         {@link Environment} can be reused.
     */
    public EnvironmentBuilder<JsonNode> newBuilder() {
        EnvironmentBuilder<JsonNode> builder = EnvironmentBuilder
                .withDefaultLoaders(new Jackson3JsonProvider(mapper), jqVersion)
                .clearModuleLoaders()
                .clearFunctionLoaders();
        functionLoaders.forEach(builder::addFunctionLoader);
        moduleLoaders.forEach(builder::addModuleLoader);
        return builder;
    }
}
