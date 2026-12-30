package org.bsc.langgraph4j.subgraph;

import org.bsc.langgraph4j.HasMetadata;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.streaming.StreamingOutput;

import static java.lang.String.format;

/**
 * Represents a chunk streamed by a node that runs inside a subgraph.
 *
 * @param <State> the type of the agent state
 */
public final class SubGraphStreamingOutput<State extends AgentState> extends SubGraphOutput<State> {

    private final StreamingOutput<State> streamingOutput;

    public SubGraphStreamingOutput(StreamingOutput<State> output, String subGraphId, HasMetadata metadataProvider) {
        super(output, subGraphId, metadataProvider);
        this.streamingOutput = output;
    }

    /**
     * Returns the output streamed by the node, as emitted inside the subgraph.
     * @return the original streaming output
     */
    public StreamingOutput<State> streamingOutput() {
        return streamingOutput;
    }

    public String chunk() {
        return streamingOutput.chunk();
    }

    public boolean isStreamingEnd() {
        return streamingOutput.isStreamingEnd();
    }

    @Override
    public String toString() {
        return format("SubGraphStreamingOutput{node=%s, subGraphId=%s, chunk=%s, state=%s}",
                node(),
                subGraphId(),
                chunk(),
                state());
    }

}
