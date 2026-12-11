package org.bsc.langgraph4j.serializer.jackson3;

import org.bsc.langgraph4j.checkpoint.Checkpoint;
import org.bsc.langgraph4j.state.AgentState;
import org.jspecify.annotations.Nullable;
import tools.jackson.core.JsonGenerator;
import tools.jackson.core.JsonParser;
import tools.jackson.core.exc.JacksonIOException;
import tools.jackson.databind.DeserializationContext;
import tools.jackson.databind.SerializationContext;
import tools.jackson.databind.deser.std.StdDeserializer;
import tools.jackson.databind.node.ObjectNode;
import tools.jackson.databind.ser.std.StdSerializer;

import java.io.IOException;
import java.time.Instant;

public record CheckpointHandler(StdSerializer<Checkpoint> serializer, StdDeserializer<Checkpoint>  deserializer )  {

    public <State extends AgentState> CheckpointHandler(JacksonStateSerializer<State> stateSerializer ) {
            this( new Serializer<>(stateSerializer), new Deserializer<>(stateSerializer) );
    }

    private static class Serializer<State extends AgentState> extends StdSerializer<Checkpoint> {
        final JacksonStateSerializer<State> stateSerializer;

        public Serializer( JacksonStateSerializer<State> stateSerializer ) {
            super(Checkpoint.class);
            this.stateSerializer = stateSerializer;
        }

        @Override
        public void serialize(Checkpoint cp, JsonGenerator gen, SerializationContext provider) {
            gen.writeStartObject();
            gen.writeStringProperty("@type", Checkpoint.class.getName());
            gen.writeStringProperty( "id", cp.id());
            gen.writeStringProperty("nodeId", cp.nodeId());
            gen.writeStringProperty("nextNodeId", cp.nextNodeId());
            writeSavedAt(cp, gen);
            gen.writeName("state");
            try {
                gen.writeRawValue(stateSerializer.writeDataAsString(cp.state()));
            }
            catch( IOException e ) {
                throw JacksonIOException.construct(e);
            }
            gen.writeEndObject();
        }

        /**
         * Writes the saved-at time, or nothing at all when the storage did not
         * supply one, so that a payload can always be read back into a checkpoint
         * whose saved-at time is {@code null}.
         */
        private void writeSavedAt(Checkpoint cp, JsonGenerator gen)  {

            final var savedAt = cp.savedAt();
            if( savedAt == null ) {
                gen.writeNullProperty("savedAt");
                return;
            }
            gen.writeStringProperty("savedAt", savedAt.toString());
        }
    }

    private static class Deserializer<State extends AgentState>  extends StdDeserializer<Checkpoint> {
        final JacksonStateSerializer<State> stateSerializer;

        protected Deserializer( JacksonStateSerializer<State> stateSerializer ) {
            super(Checkpoint.class);
            this.stateSerializer = stateSerializer;
        }

        @Override
        public Checkpoint deserialize(JsonParser jsonParser, DeserializationContext ctx)  {
            final ObjectNode root = jsonParser.objectReadContext().readTree(jsonParser);

            final var resultBuilder = Checkpoint.builder();

            resultBuilder.id(root.get("id").asString());
            resultBuilder.nodeId( root.get("nodeId").asString() );
            resultBuilder.nextNodeId( root.get("nextNodeId").asString() );

            // savedAt is optional, and payloads written before the rename still carry it
            // under its former name, so read both before falling back to the builder default.
            final var savedAt = readSavedAt(root);
            if( savedAt != null ) {
                resultBuilder.savedAt( savedAt );
            }

            final var stateJson = root.get("state").toString();

            try {
                resultBuilder.state(stateSerializer.readDataFromString(stateJson));
            }
            catch( IOException e ) {
                throw JacksonIOException.construct(e);
            }

            return resultBuilder.build();
        }

        /**
         * Reads the saved-at time, preferring the current name and falling back to
         * {@code createdAt}, the name it carried in 1.9.6 and 1.9.7. Returns null
         * when neither is present nor usable, which leaves the builder to decide.
         */
        private @Nullable Instant readSavedAt(ObjectNode root) {
            var savedAt = root.get("savedAt");
            if( savedAt == null || savedAt.isNull() ) {
                savedAt = root.get("createdAt");
            }
            if( savedAt == null || savedAt.isNull() ) {
                return null;
            }
            return Instant.parse(savedAt.asString());
        }

    }

}
