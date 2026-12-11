package org.bsc.langgraph4j.spring.ai.serializer.jackson;


import tools.jackson.core.JsonGenerator;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.util.Map;

class SerializationHelper {

    static final String METADATA_FIELD = "metadata";

    @SuppressWarnings("unchecked")
    static  Map<String,Object> deserializeMetadata(DeserializationContext ctx, JsonNode parentNode ) {
        var node = parentNode.findValue(METADATA_FIELD);

        if( node.isNull() || node.isEmpty() ) {
            return Map.of();
        }
        if( !node.isObject() ) {
            throw new IllegalStateException("Metadata must be an object");
        }
        return (Map<String,Object>) ctx.readTreeAsValue(node, Map.class);
    }

    static void serializeMetadata(JsonGenerator gen, Map<String,Object> metadata  ) {
        gen.writePOJOProperty(METADATA_FIELD, metadata);
    }

}
