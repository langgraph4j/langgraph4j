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

import static java.util.Optional.ofNullable;

public interface MediaHandler {

    String DATA_TYPE_FIELD = "dataType";
    enum DataTypeValue {
        BINARY, // BY DEFAULT
        URL,
        STRING
    }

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
            // the data is a byte array, a string (URI or base64) or a URL
            final var data = media.getData();
            if( data instanceof byte[] bytes ) {
                //gen.writeStringProperty(DATA_TYPE_FIELD, DataTypeValue.BINARY.name());
                gen.writeBinaryProperty( "data", bytes );
            }
            else if( data instanceof java.net.URL url ) {
                gen.writeStringProperty(DATA_TYPE_FIELD, DataTypeValue.URL.name());
                gen.writeStringProperty( "data", url.toString() );
            }
            else {
                gen.writeStringProperty(DATA_TYPE_FIELD, DataTypeValue.STRING.name());
                gen.writeStringProperty( "data", data.toString() );
            }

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

            final var idNode = node.get("id");
            final var nameNode = node.get("name");
            final var mimeType = node.get("mimetype").asString();
            final var dataNode = node.get("data");
            var dataTypeNode = ofNullable(node.get(DATA_TYPE_FIELD))
                                .map(n -> DataTypeValue.valueOf(n.asString()))
                                .orElse(DataTypeValue.BINARY);

            var resultBuilder = Media.builder()
                    .id( idNode.isNull() ? null : idNode.asString())
                    .name( nameNode.isNull() ? null : nameNode.asString())
                    .mimeType(MimeType.valueOf(mimeType));
            return switch( dataTypeNode ) {
                case BINARY -> resultBuilder.data( dataNode.binaryValue() ).build();
                case URL -> {
                    try {
                        final var uri = new java.net.URI(dataNode.asString());
                        yield resultBuilder.data( uri.toURL() ).build();
                    } catch (java.net.URISyntaxException | java.net.MalformedURLException e) {
                        throw new IllegalArgumentException("invalid data type: '%s'".formatted(dataNode.asString()), e);
                    }
                }
                case STRING -> resultBuilder.data( dataNode.asString() ).build();
            };
        }
    }

}
