package org.bsc.langgraph4j.subgraph;

import org.bsc.langgraph4j.HasMetadata;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.streaming.StreamingOutput;

import java.util.Optional;

import static java.lang.String.format;
import static java.util.Objects.requireNonNull;

/**
 * Represents the output of a subgraph node.
 * This class is sealed and permits {@link SubGraphSnapshotOutput} subclasses.
 *
 * @param <State> the type of the agent state
 */
public sealed class SubGraphOutput<State extends AgentState> extends NodeOutput<State> permits SubGraphSnapshotOutput {

    /**
     * subgraph node id
     */
    private final String subGraphId;

    private final NodeOutput<State> output;

    /**
     * Returns the ID of the subgraph.
     * @return the subgraph ID
     */
    public String subGraphId() {
        return subGraphId;

    }

    public NodeOutput<State> output() {
        return output;
    }

    public Optional<StreamingOutput<State>> streamingOutput() {
        return (output instanceof StreamingOutput<State> streaming) ?
                Optional.of(streaming) :
                Optional.empty();
    }

    public SubGraphOutput(NodeOutput<State> output, String subGraphId, HasMetadata metadataProvider) {
        super( output.node(), output.state(), metadataProvider );
        this.subGraphId = requireNonNull(subGraphId, "subGraphId cannot be null");
        this.output = output;
    }

    @Override
    public String toString() {
        return streamingOutput()
                .map( streaming -> format("SubGraphOutput{node=%s, subGraphId=%s, chunk=%s, state=%s}",
                        node(),
                        subGraphId(),
                        streaming.chunk(),
                        state()))
                .orElseGet( () -> format("SubGraphOutput{node=%s, subGraphId=%s, state=%s}",
                        node(),
                        subGraphId(),
                        state()));
    }

}
