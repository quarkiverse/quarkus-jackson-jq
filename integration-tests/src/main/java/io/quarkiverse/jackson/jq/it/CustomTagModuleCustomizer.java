package io.quarkiverse.jackson.jq.it;

import jakarta.inject.Singleton;

import io.quarkus.jackson.JsonMapperBuilderCustomizer;
import tools.jackson.core.JacksonException;
import tools.jackson.core.JsonGenerator;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.ValueSerializer;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.module.SimpleModule;

@Singleton
public class CustomTagModuleCustomizer implements JsonMapperBuilderCustomizer {

    record TaggedValue(String tag, String raw) {
    }

    @Override
    public void customize(JsonMapper.Builder builder) {
        SimpleModule module = new SimpleModule("CustomTagModule");
        module.addSerializer(TaggedValue.class, new ValueSerializer<>() {
            @Override
            public void serialize(TaggedValue value, JsonGenerator gen, SerializationContext ctxt) throws JacksonException {
                gen.writeStartObject();
                gen.writeStringProperty("tag", value.tag());
                gen.writeStringProperty("normalized", value.raw().toUpperCase());
                gen.writeEndObject();
            }
        });
        builder.addModule(module);
    }
}
