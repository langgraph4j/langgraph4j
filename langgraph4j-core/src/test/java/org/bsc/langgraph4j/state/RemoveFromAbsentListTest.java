package org.bsc.langgraph4j.state;

import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.GraphResult;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A removal identifier sent to an appender channel that holds no list yet (for example
 * after the key was removed with {@link AgentState#MARK_FOR_REMOVAL}) has nothing to remove.
 * It must not be stored in the state as if it were a value.
 */
public class RemoveFromAbsentListTest {

    private static final Map<String, Channel<?>> CHANNELS = Map.of(
            "messages", Channels.appender(ArrayList::new));

    @Test
    public void removingFromAnAbsentListLeavesTheKeyAbsent() {

        final var updated = AgentState.updateState(
                Map.of(), Map.of("messages", RemoveByHash.of("a")), CHANNELS);

        assertFalse(updated.containsKey("messages"), () -> "messages: " + updated.get("messages"));
    }

    @Test
    public void removingFromAnAbsentListStillAppendsTheOtherValues() {

        final var updated = AgentState.updateState(
                Map.of(), Map.of("messages", List.of("b", RemoveEquals.of("a"))), CHANNELS);

        assertEquals(List.of("b"), updated.get("messages"));
    }

    @Test
    public void removingAfterTheKeyWasRemovedDoesNotBreakTheGraph() throws Exception {

        final var graph = new StateGraph<>(CHANNELS, AgentState::new)
                .addNode("drop", node_async(state -> Map.of("messages", AgentState.MARK_FOR_REMOVAL)))
                .addNode("remove", node_async(state -> Map.of("messages", RemoveByHash.of("a"))))
                .addEdge(START, "drop")
                .addEdge("drop", "remove")
                .addEdge("remove", END)
                .compile();

        final var input = GraphInput.args(Map.of("messages", List.of("a", "b")));
        final var result = graph.invoke(input, RunnableConfig.empty());

        assertFalse(result.orElseThrow().data().containsKey("messages"));
    }
}
