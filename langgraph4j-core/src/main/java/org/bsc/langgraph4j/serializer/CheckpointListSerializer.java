package org.bsc.langgraph4j.serializer;

import org.bsc.langgraph4j.checkpoint.Checkpoint;
import org.bsc.langgraph4j.state.AgentState;

import java.util.LinkedList;

public interface CheckpointListSerializer {

    static Serializer<LinkedList<Checkpoint>> of( StateSerializer<? extends AgentState> stateSerializer) {
        return stateSerializer.asCheckpointListSerializer();
    }
}
