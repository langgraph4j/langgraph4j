package org.bsc.langgraph4j.serializer.plain_text.jackson;

import com.fasterxml.jackson.databind.DeserializationContext;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.JsonNodeType;

import java.io.IOException;
import java.util.List;

import static org.bsc.langgraph4j.serializer.plain_text.jackson.TypeMapper.TYPE_PROPERTY;

/**
 * A functional interface for deserializing a {@link JsonNode} into an object of type {@code T}.
 * This is used to provide custom deserialization logic within the Jackson framework.
 *
 * @param <T> the type of the object to deserialize to
 */
@FunctionalInterface
public interface JacksonDeserializer<T> {

    /**
     * Deserializes the given {@link JsonNode} into an object of type {@code T}.
     *
     * @param node the JSON node to deserialize
     * @param ctx  the deserialization context
     * @return the deserialized object
     * @throws IOException      if an I/O error occurs
     */
    T deserialize( JsonNode node, DeserializationContext ctx ) throws IOException;


    /**
     * Converts a {@link JsonNode} to a standard Java object based on its node type.
     * This utility method handles the conversion of primitive JSON types, arrays, and objects.
     * For objects, it can perform polymorphic deserialization if a special {@code _type}
     * property is present, using the provided {@link TypeMapper}.
     *
     * @param valueNode      the JSON node to convert
     * @param objectMapper   the Jackson {@link ObjectMapper} to use for data binding
     * @param typeMapper     the {@link TypeMapper} used to resolve custom types for polymorphic deserialization
     * @return the converted Java object (e.g., {@link String}, {@link Number}, {@link Boolean}, {@link List}, {@code byte[]}, or a custom POJO)
     * @throws IOException if the conversion fails due to an I/O error or a data binding issue
     */
    static Object valueFromNode( JsonNode valueNode, ObjectMapper objectMapper, TypeMapper typeMapper ) throws IOException {
        if( valueNode == null ) { // GUARD
            return null;
        }
        return switch( valueNode.getNodeType() ) {
            case JsonNodeType.NULL, JsonNodeType.MISSING -> null;
            case JsonNodeType.ARRAY -> objectMapper.treeToValue(valueNode, List.class);
            case JsonNodeType.OBJECT, JsonNodeType.POJO -> {
                if (valueNode.has(TYPE_PROPERTY)) {
                    var type = valueNode.get(TYPE_PROPERTY).asText();
                    // Deserialize to a specific class
                    var ref = typeMapper.getReference(type)
                            .orElseThrow( () -> new IllegalStateException("Type not found: " + type) );
                    yield objectMapper.treeToValue(valueNode, ref);
                }
                yield objectMapper.treeToValue(valueNode, Object.class);
            }
            case JsonNodeType.BOOLEAN -> valueNode.asBoolean();
            case JsonNodeType.NUMBER -> valueNode.numberValue();
            case JsonNodeType.STRING -> valueNode.asText();
            case JsonNodeType.BINARY -> valueNode.binaryValue();
        };

    }
}