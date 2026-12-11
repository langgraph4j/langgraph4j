package org.bsc.langgraph4j.spring.ai.serializer.jackson;

import org.springframework.ai.content.Media;
import org.springframework.util.MimeType;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.ser.std.StdSerializer;

public interface MediaHandler {

    class Serializer extends StdSerializer<Media> {

        protected Serializer() {
            super(Media.class);
        }

        @Override
        public void serialize(Media media, JsonGenerator gen, SerializationContext ctx) {

            gen.writeStartObject();
            gen.writeStringProperty("@type", Media.class.getName()); // nullable
            gen.writeStringProperty("id", media.getId()); // nullable
            gen.writeStringProperty("name", media.getName()); // nullable
            gen.writeStringProperty("mimetype", "%s/%s".formatted( media.getMimeType().getType(),
                                                                            media.getMimeType().getSubtype()));
            gen.writeBinaryProperty( "data", media.getDataAsByteArray());
            gen.writeEndObject();
        }
    }

    class Deserializer extends StdDeserializer<Media> {

        protected Deserializer() {
            super(Media.class);
        }

        @Override
        public Media deserialize(JsonParser p, DeserializationContext ctx)  {
            final JsonNode node = p.objectReadContext().readTree(p);

            var idNode = node.get("id");
            var nameNode = node.get("name");
            var mimeType = node.get("mimetype").asString();
            var data = node.get("data").binaryValue();

            return Media.builder()
                    .id( idNode.isNull() ? null : idNode.asString())
                    .name( nameNode.isNull() ? null : nameNode.asString())
                    .mimeType(MimeType.valueOf(mimeType))
                    .data( data )
                    .build();
        }
    }

}
