package org.bsc.langgraph4j.serializer.jackson3;

import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.ObjectNode;

import java.util.HashMap;
import java.util.Map;

class GenericMapDeserializer extends StdDeserializer<Map<String, Object>> {

    final TypeMapper typeMapper;

    public GenericMapDeserializer( TypeMapper mapper ) {
        super(Map.class);
        this.typeMapper = mapper;
    }

    @Override
    public Map<String, Object> deserialize(JsonParser p, DeserializationContext ctx)  {
        final ObjectNode node = p.objectReadContext().readTree(p);

        final Map<String, Object> result = new HashMap<>();

        for( var entry : node.properties())  {

            result.put(
                    entry.getKey(),
                    JacksonDeserializer.valueFromNode( entry.getValue(),
                            ctx,
                            typeMapper ));
        }

        return result;
    }
}
