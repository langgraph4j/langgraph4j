package org.bsc.langgraph4j.spring.ai.serializer.jackson;

import org.springframework.ai.chat.messages.AssistantMessage;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ser.std.StdSerializer;

import java.util.LinkedList;

import static org.bsc.langgraph4j.spring.ai.serializer.jackson.SerializationHelper.deserializeMetadata;
import static org.bsc.langgraph4j.spring.ai.serializer.jackson.SerializationHelper.serializeMetadata;

public interface AssistantMessageHandler {

    enum Field {
        TEXT("text"),
        TOOL_CALLS("toolCalls"),
        MEDIA("media");

        final String name;

        Field(String name ) {
            this.name = name;
        }
    }

    class Serializer extends StdSerializer<AssistantMessage> {


        public Serializer() {
            super(AssistantMessage.class);
        }

        @Override
        public void serialize(AssistantMessage msg, JsonGenerator gen, SerializationContext ctx)  {
            gen.writeStartObject();
            gen.writeStringProperty("@type", msg.getMessageType().name());
            gen.writeStringProperty(Field.TEXT.name, msg.getText());

            gen.writePOJOProperty( Field.TOOL_CALLS.name, msg.getToolCalls() );

            serializeMetadata( gen, msg.getMetadata() );

            gen.writeEndObject();
        }
    }


    class Deserializer extends StdDeserializer<AssistantMessage> {

        protected Deserializer() {
            super(AssistantMessage.class);
        }

        @Override
        public AssistantMessage deserialize(JsonParser jsonParser, DeserializationContext ctx)  {
            ObjectNode node = jsonParser.objectReadContext().readTree(jsonParser);

            var text = node.findValue(Field.TEXT.name).asString();
            var metadata = deserializeMetadata(ctx, node);
            var requestsNode = node.findValue(Field.TOOL_CALLS.name);

            if (requestsNode.isNull() || requestsNode.isEmpty()) {
                return AssistantMessage.builder()
                        .content(text)
                        .properties(metadata)
                        .build();
            }

            var requests = new LinkedList<AssistantMessage.ToolCall>();

            for (JsonNode requestNode : requestsNode) {
                var request = ctx.readTreeAsValue(requestNode, AssistantMessage.ToolCall.class );

                requests.add(request);
            }

            return AssistantMessage.builder()
                    .properties(metadata)
                    .content(text)
                    .toolCalls(requests)
                    .build();
        }

    }


    class ToolCallSerializer extends StdSerializer<AssistantMessage.ToolCall> {
        protected ToolCallSerializer() {
            super(AssistantMessage.ToolCall.class);
        }

        @Override
        public void serialize(AssistantMessage.ToolCall toolCall, JsonGenerator gen, SerializationContext ctx) {
            gen.writeStartObject();
            gen.writeStringProperty("@type", AssistantMessage.ToolCall.class.getName());
            gen.writeStringProperty("id", toolCall.id());
            gen.writeStringProperty("type", toolCall.type());
            gen.writeStringProperty("name", toolCall.name());
            gen.writeStringProperty("arguments", toolCall.arguments());
            gen.writeEndObject();
        }

    }

    class ToolCallDeserializer extends StdDeserializer<AssistantMessage.ToolCall> {
        protected ToolCallDeserializer() {
            super(AssistantMessage.ToolCall.class);
        }

        @Override
        public AssistantMessage.ToolCall deserialize(JsonParser jsonParser, DeserializationContext ctx)  {
            JsonNode node = jsonParser.objectReadContext().readTree(jsonParser);

            return new AssistantMessage.ToolCall(
                    node.get("id").asString(),
                    node.get("type").asString(),
                    node.get("name").asString(),
                    node.get("arguments").asString()
            );
        }

    }
}
