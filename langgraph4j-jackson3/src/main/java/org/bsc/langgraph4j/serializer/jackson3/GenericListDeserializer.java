package org.bsc.langgraph4j.serializer.jackson3;


import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.ArrayNode;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;

class GenericListDeserializer extends StdDeserializer<List<Object>> {

    final TypeMapper typeMapper;

    public GenericListDeserializer(TypeMapper typeMapper) {
        super(List.class);
        this.typeMapper = Objects.requireNonNull( typeMapper, "typeMapper cannot be null");
    }

    @Override
    public List<Object> deserialize(JsonParser p, DeserializationContext ctx){

        final ArrayNode node = p.objectReadContext().readTree(p);

        final List<Object> result = new LinkedList<>();

        for (JsonNode valueNode : node) {

            result.add( JacksonDeserializer.valueFromNode( valueNode,
                                                            ctx,
                                                            typeMapper ));
        }

        return result;
    }
}

