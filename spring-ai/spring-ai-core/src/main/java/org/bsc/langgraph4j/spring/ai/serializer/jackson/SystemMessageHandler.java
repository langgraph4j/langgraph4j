package org.bsc.langgraph4j.spring.ai.serializer.jackson;

import org.springframework.ai.chat.messages.SystemMessage;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ser.std.StdSerializer;

import static org.bsc.langgraph4j.spring.ai.serializer.jackson.SerializationHelper.deserializeMetadata;
import static org.bsc.langgraph4j.spring.ai.serializer.jackson.SerializationHelper.serializeMetadata;

public interface SystemMessageHandler {

    enum Field {
        TEXT("text");

        final String name;

        Field(String name ) {
            this.name = name;
        }
    }

    class Serializer extends StdSerializer<SystemMessage> {

        public Serializer() {
            super(SystemMessage.class);
        }

        @Override
        public void serialize(SystemMessage msg, JsonGenerator gen, SerializationContext ctx)  {
            gen.writeStartObject();
            gen.writeStringProperty("@type", msg.getMessageType().name());
            gen.writeStringProperty(Field.TEXT.name, msg.getText());
            serializeMetadata( gen, msg.getMetadata() );
            gen.writeEndObject();
        }
    }

    class Deserializer extends StdDeserializer<SystemMessage> {

        protected Deserializer() {
            super(SystemMessage.class);
        }

        @Override
        public SystemMessage deserialize(JsonParser jsonParser, DeserializationContext ctx )  {
            ObjectNode node = jsonParser.objectReadContext().readTree(jsonParser);

            var text = node.get(Field.TEXT.name).asString();
            var metadata = deserializeMetadata( ctx, node );

            return SystemMessage.builder()
                    .text(text)
                    .metadata( metadata )
                    .build();
        }

    }


}
