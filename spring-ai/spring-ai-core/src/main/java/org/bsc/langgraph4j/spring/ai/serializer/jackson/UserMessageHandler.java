package org.bsc.langgraph4j.spring.ai.serializer.jackson;

import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.content.Media;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;
import java.util.ArrayList;

import static org.bsc.langgraph4j.spring.ai.serializer.jackson.SerializationHelper.deserializeMetadata;
import static org.bsc.langgraph4j.spring.ai.serializer.jackson.SerializationHelper.serializeMetadata;

public interface UserMessageHandler {
    enum Field {
        TEXT("text"),
        MEDIA("media");

        final String name;

        Field(String name ) {
            this.name = name;
        }
    }

    class Serializer extends StdSerializer<UserMessage> {

        public Serializer() {
            super(UserMessage.class);
        }

        @Override
        public void serialize(UserMessage msg, JsonGenerator gen, SerializationContext ctx)  {
            gen.writeStartObject();
            gen.writeStringProperty("@type", msg.getMessageType().name());
            gen.writeStringProperty( Field.TEXT.name, msg.getText() );
            var media = msg.getMedia();
            if( !media.isEmpty()) {
                gen.writeArrayPropertyStart( Field.MEDIA.name );
                for( var m : media ) {
                    gen.writePOJO( m );
                }
                gen.writeEndArray();
            }
            serializeMetadata( gen, msg.getMetadata() );
            gen.writeEndObject();
        }
    }

    class Deserializer extends StdDeserializer<UserMessage> {

        public Deserializer() {
            super(UserMessage.class);
        }

        @Override
        public UserMessage deserialize(JsonParser jsonParser, DeserializationContext ctx)  {
            ObjectNode node = jsonParser.objectReadContext().readTree(jsonParser);

            var textNode = node.get( Field.TEXT.name) ;
            var resultBuilder = UserMessage.builder()
                    .text(textNode.asString())
                    .metadata( deserializeMetadata( ctx, node ) );
                    ;

            var mediaNode = node.findValue( Field.MEDIA.name );
            if( mediaNode != null && mediaNode.isArray() && !mediaNode.isEmpty()  ) {
                var mediaList = new ArrayList<Media>(mediaNode.size());

                for( var mediaNodeItem : mediaNode ) {
                    mediaList.add( ctx.readTreeAsValue( mediaNodeItem, Media.class ) );
                }
                resultBuilder.media( mediaList );

            }

            return resultBuilder.build();

        }

    }

}
