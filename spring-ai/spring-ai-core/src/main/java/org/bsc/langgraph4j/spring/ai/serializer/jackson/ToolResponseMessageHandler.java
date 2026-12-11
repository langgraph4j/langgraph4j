package org.bsc.langgraph4j.spring.ai.serializer.jackson;

import org.springframework.ai.chat.messages.ToolResponseMessage;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ser.std.StdSerializer;

import java.util.ArrayList;
import java.util.List;

import static org.bsc.langgraph4j.spring.ai.serializer.jackson.SerializationHelper.deserializeMetadata;
import static org.bsc.langgraph4j.spring.ai.serializer.jackson.SerializationHelper.serializeMetadata;

public interface ToolResponseMessageHandler {
    enum Field {
        RESPONSES("responses")
        ;

        final String name;

        Field(String name ) {
            this.name = name;
        }
    }

    class Serializer extends StdSerializer<ToolResponseMessage> {

        public Serializer() {
            super(ToolResponseMessage.class);
        }

        @Override
        public void serialize(ToolResponseMessage msg, JsonGenerator gen, SerializationContext ctx) {
            gen.writeStartObject();

            gen.writeStringProperty("@type", msg.getMessageType().name());
            gen.writePOJOProperty( Field.RESPONSES.name, msg.getResponses() );

            serializeMetadata( gen, msg.getMetadata() );

            gen.writeEndObject();
        }

    }

    class Deserializer extends StdDeserializer<ToolResponseMessage> {

        public Deserializer() {
            super(ToolResponseMessage.class);
        }

        @Override
        public ToolResponseMessage deserialize(JsonParser jsonParser, DeserializationContext ctx) {
            ObjectNode node = jsonParser.objectReadContext().readTree(jsonParser);

            var responsesNode = node.findValue( Field.RESPONSES.name);
            var metadata = deserializeMetadata( ctx, node );

            if( responsesNode.isNull() || responsesNode.isEmpty() ) {
                return ToolResponseMessage.builder()
                        .responses( List.of() )
                        .metadata(metadata)
                        .build();
            }

            var responses = new ArrayList<ToolResponseMessage.ToolResponse>( responsesNode.size() );
            for( var responseNode : responsesNode ) {
                responses.add( ctx.readTreeAsValue( responseNode, ToolResponseMessage.ToolResponse.class ) );
            }

            return ToolResponseMessage.builder()
                    .responses( responses )
                    .metadata(metadata)
                    .build();
        }
    }

    class ToolResponseSerializer extends StdSerializer<ToolResponseMessage.ToolResponse> {
        protected ToolResponseSerializer() {
            super(ToolResponseMessage.ToolResponse.class);
        }

        @Override
        public void serialize(ToolResponseMessage.ToolResponse toolResponse, JsonGenerator gen, SerializationContext ctx)  {
            gen.writeStartObject();
            gen.writeStringProperty("@type", ToolResponseMessage.ToolResponse.class.getName());
            gen.writeStringProperty("id", toolResponse.id());
            gen.writeStringProperty("name", toolResponse.name());
            gen.writeStringProperty("responseData", toolResponse.responseData());
            gen.writeEndObject();
        }

    }

    class ToolResponseDeserializer extends StdDeserializer<ToolResponseMessage.ToolResponse> {
        protected ToolResponseDeserializer() {
            super(ToolResponseMessage.ToolResponse.class);
        }

        @Override
        public ToolResponseMessage.ToolResponse deserialize(JsonParser jsonParser, DeserializationContext ctx)  {
            JsonNode node = jsonParser.objectReadContext().readTree(jsonParser);

            return new ToolResponseMessage.ToolResponse(
                    node.get("id").asString(),
                    node.get("name").asString(),
                    node.get("responseData").asString()
            );
        }

    }

}
