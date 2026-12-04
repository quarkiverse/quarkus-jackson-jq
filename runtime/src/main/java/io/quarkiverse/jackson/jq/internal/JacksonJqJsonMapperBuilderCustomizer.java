package io.quarkiverse.jackson.jq.internal;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import net.thisptr.jackson.jq.v2.json.impl.jackson3.JsonQueryJacksonModule;
import tools.jackson.databind.json.JsonMapper;

public class JacksonJqJsonMapperBuilderCustomizer implements JsonMapperBuilderCustomizer {

    public void customize(JsonMapper.Builder builder) {
        builder.addModule(JsonQueryJacksonModule.getInstance());
    }
}
