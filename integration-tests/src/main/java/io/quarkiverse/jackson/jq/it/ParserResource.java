/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.quarkiverse.jackson.jq.it;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import jakarta.inject.Inject;
import jakarta.ws.rs.Consumes;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.POST;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

import org.jspecify.annotations.NonNull;

import io.quarkiverse.jackson.jq.EnvironmentBuilderFactory;
import net.thisptr.jackson.jq.v2.core.Environment;
import net.thisptr.jackson.jq.v2.core.JsonQuery;
import net.thisptr.jackson.jq.v2.spi.exception.JsonQueryException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

/**
 * Test resource that evaluates jq expressions with the {@link Environment} and the {@link EnvironmentBuilderFactory}
 * provided by the extension, and lists the functions available in them.
 */
@Path("/jq")
@Produces(MediaType.APPLICATION_JSON)
@Consumes(MediaType.APPLICATION_JSON)
public class ParserResource {

    @Inject
    EnvironmentBuilderFactory environmentBuilderFactory;

    @Inject
    Environment<JsonNode> environment;

    @Inject
    ObjectMapper mapper;

    /**
     * Auxiliary endpoint to check if both environment alternatives work: the injected {@link Environment}, and an
     * {@link Environment} built with the {@link EnvironmentBuilderFactory}.
     */
    @Path("/check-environment")
    @GET
    public JsonNode checkEnvironmentInjection() {
        ObjectNode result = mapper.createObjectNode();
        List<JsonNode> environmentBuilderFactoryResult = environmentBuilderFactory.newBuilder().build()
                .compile("contains(\"b\")")
                .apply(mapper.createObjectNode().stringNode("abc"));
        List<JsonNode> environmentResult = environment.compile("contains(\"b\")")
                .apply(mapper.createObjectNode().stringNode("abc"));

        result.put("environmentBuilderFactoryResult",
                environmentBuilderFactoryResult.isEmpty() ? null : environmentBuilderFactoryResult.getFirst().asBoolean());
        result.put("environmentResult", environmentResult.isEmpty() ? null : environmentResult.getFirst().asBoolean());
        return result;
    }

    /**
     * Auxiliary endpoint to check that the builders created by the {@link EnvironmentBuilderFactory} can be customized
     * independently: a constant defined in one of them is not visible in other builders, nor in the injected
     * {@link Environment}.
     *
     * @return the result of evaluating {@code $name} in the customized environment, and whether doing it in other
     *         environments failed.
     */
    @Path("/custom-builder")
    @GET
    public JsonNode customBuilder() {
        Environment<JsonNode> custom = environmentBuilderFactory.newBuilder()
                .defineConstant("name", mapper.createObjectNode().stringNode("custom"))
                .build();
        ObjectNode result = mapper.createObjectNode();
        List<JsonNode> customResult = custom.compile("$name").apply(mapper.createObjectNode().nullNode());
        result.put("customResult", customResult.isEmpty() ? null : customResult.getFirst().asString());
        result.put("otherBuilderFails", fails(environmentBuilderFactory.newBuilder().build()));
        result.put("injectedEnvironmentFails", fails(environment));
        return result;
    }

    private static boolean fails(Environment<JsonNode> env) {
        try {
            env.compile("$name");
            return false;
        } catch (JsonQueryException e) {
            return true;
        }
    }

    /**
     * @param document the jq expression and the JSON document to evaluate it on.
     * @return the outputs of the expression.
     * @throws JsonQueryException if the expression is invalid or fails, e.g. it invokes an excluded function.
     */
    @Path("/parse")
    @POST
    public List<JsonNode> parse(final Document document) throws JsonQueryException {
        final JsonQuery<JsonNode> query = environment.compile(document.getExpression());
        List<JsonNode> out = new ArrayList<>();
        query.apply(document.getDocument(), out::add);
        return out;
    }

    /**
     * @return the {@code name/arity} of the functions defined in jq source code.
     */
    @Path("/jqfunctions")
    @GET
    public ArrayNode jqFunctions() {
        List<String> functions = collectJqFunctions();
        ArrayNode answer = mapper.createArrayNode();
        functions.forEach(answer::add);
        return answer;
    }

    /**
     * @return the {@code name/arity} of the functions implemented in Java.
     */
    @Path("/functions")
    @GET
    public ArrayNode functions() {
        List<String> functions = collectFunctions();
        ArrayNode answer = mapper.createArrayNode();
        functions.forEach(answer::add);
        return answer;
    }

    /**
     * @return the sorted {@code name/arity} of all the functions, both jq and Java.
     */
    @Path("/allfunctions")
    @GET
    public ArrayNode allFunctions() {
        List<String> allFunctions = new ArrayList<>(collectJqFunctions());
        allFunctions.addAll(collectFunctions());
        allFunctions = allFunctions.stream().sorted().toList();
        ArrayNode answer = mapper.createArrayNode();
        allFunctions.forEach(answer::add);
        return answer;
    }

    @Path("/verify-customizers")
    @POST
    public List<JsonNode> verifyCustomizers(String rawValue) throws JsonQueryException {
        AtomicBoolean jsonQueryModuleWasRegistered = new AtomicBoolean();
        AtomicBoolean customTagModuleWasRegistered = new AtomicBoolean();

        mapper.registeredModules().stream().forEach(jacksonModule -> {
            if ("JsonQuery".equals(jacksonModule.getModuleName())) {
                jsonQueryModuleWasRegistered.set(true);
            }
            if ("CustomTagModule".equals(jacksonModule.getModuleName())) {
                customTagModuleWasRegistered.set(true);
            }
        });
        // ensure the modules were properly registered.
        if (!jsonQueryModuleWasRegistered.get()) {
            throw new IllegalStateException("JsonQuery module was not registered");
        }
        if (!customTagModuleWasRegistered.get()) {
            throw new IllegalStateException("CustomTagModule was not registered");
        }

        CustomTagModuleCustomizer.TaggedValue taggedValue = new CustomTagModuleCustomizer.TaggedValue("custom-tag",
                rawValue);

        Map<String, Object> payload = Map.of("input", taggedValue);
        JsonNode inputNode = mapper.valueToTree(payload);
        // ensure jackson-jq did work accordingly
        JsonQuery<JsonNode> query = environment.compile(("{\"rawValueNormalized\": .input.normalized}"));
        return query.apply(inputNode);
    }

    private @NonNull List<String> collectJqFunctions() {
        return environment.getFunctionLoaders().stream()
                .flatMap(functionLoader -> functionLoader.getJqFunctions(environment.getJqVersion()).entrySet().stream())
                .map(entry -> entry.getKey().name() + "/" + entry.getKey().arity())
                .sorted().toList();
    }

    private @NonNull List<String> collectFunctions() {
        return environment.getFunctionLoaders().stream()
                .flatMap(functionLoader -> functionLoader.getFunctions(environment.getJqVersion()).entrySet().stream())
                .map(entry -> entry.getKey().name() + "/" + entry.getKey().arity())
                .sorted().toList();
    }
}
