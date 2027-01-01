package org.bsc.langgraph4j.spring.ai.serializer.jackson;

import com.fasterxml.jackson.core.JacksonException;
import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.core.JsonParser;
import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.SerializerProvider;
import com.fasterxml.jackson.databind.deser.std.StdDeserializer;
import com.fasterxml.jackson.databind.ser.std.StdSerializer;
import org.springframework.ai.content.Media;
import org.springframework.util.MimeType;

import java.io.IOException;
import java.net.URL;

import static java.util.Optional.ofNullable;

public interface MediaHandler {

    // Tells how to read the "data" field when it isn't a byte array.
    // It's absent for a byte array, as in the media written by the previous versions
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
        public void serialize(Media media, JsonGenerator gen, SerializerProvider serializerProvider) throws IOException {

            gen.writeStartObject();
            gen.writeStringField("@type", Media.class.getName()); // nullable
            gen.writeStringField("id", media.getId()); // nullable
            gen.writeStringField("name", media.getName()); // nullable
            gen.writeStringField("mimetype", "%s/%s".formatted( media.getMimeType().getType(),
                                                                            media.getMimeType().getSubtype()));
            // the data is a byte array, a string (URI or base64) or a URL
            final var data = media.getData();
            if( data instanceof byte[] bytes ) {
                //gen.writeStringField( DATA_TYPE_FIELD, DataTypeValue.BINARY.name() );
                gen.writeBinaryField( "data", bytes );
            }
            else if( data instanceof java.net.URL url ) {
                gen.writeStringField( DATA_TYPE_FIELD, DataTypeValue.URL.name() );
                gen.writeStringField( "data", url.toString() );
            }
            else {
                gen.writeStringField( DATA_TYPE_FIELD, DataTypeValue.STRING.name() );
                gen.writeStringField( "data", data.toString() );
            }
            gen.writeEndObject();
        }
    }

    class Deserializer extends StdDeserializer<Media> {

        protected Deserializer() {
            super(Media.class);
        }

        @Override
        public Media deserialize(JsonParser p, DeserializationContext deserializationContext) throws IOException, JacksonException {
            final JsonNode node = p.getCodec().readTree(p);

            var idNode = node.get("id");
            var nameNode = node.get("name");
            var mimeType = node.get("mimetype").asText();
            var dataNode = node.get("data");
            var dataTypeNode = ofNullable(node.get(DATA_TYPE_FIELD))
                    .map(n -> DataTypeValue.valueOf(n.asText()))
                    .orElse(DataTypeValue.BINARY);

            var resultBuilder = Media.builder()
                    .id( idNode.isNull() ? null : idNode.asText())
                    .name( nameNode.isNull() ? null : nameNode.asText())
                    .mimeType(MimeType.valueOf(mimeType));
            return switch( dataTypeNode ) {
                case BINARY -> resultBuilder.data( dataNode.binaryValue() ).build();
                case URL -> {
                    try {
                        final var uri = new java.net.URI(dataNode.asText());
                        yield resultBuilder.data( uri.toURL() ).build();
                    } catch (java.net.URISyntaxException | java.net.MalformedURLException e) {
                        throw new IllegalArgumentException("invalid data type: '%s'".formatted(dataNode.asText()), e);
                    }
                }
                case STRING -> resultBuilder.data( dataNode.asText() ).build();
            };
        }
    }

}
