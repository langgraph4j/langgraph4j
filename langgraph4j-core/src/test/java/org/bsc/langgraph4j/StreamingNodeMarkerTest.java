package org.bsc.langgraph4j;

import org.bsc.async.AsyncGenerator;
import org.bsc.async.v5.AsyncGeneratorFlow;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.utils.TryConsumer;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/**
 * A node that returns a streaming generator together with other values must update
 * the state with those values as it would without the generator, including the
 * values that remove or reset a key.
 */
public class StreamingNodeMarkerTest {

    static class State extends AgentState {
        static final Map<String, Channel<?>> SCHEMA = Map.of(
                "messages", Channels.appender(ArrayList::new));

        State(Map<String, Object> initData) {
            super(initData);
        }
    }

    static Stream<Arguments> markers() {
        return Stream.of(
                Arguments.of("MARK_FOR_REMOVAL", AgentState.MARK_FOR_REMOVAL),
                Arguments.of("MARK_FOR_RESET", AgentState.MARK_FOR_RESET),
                Arguments.of("null", null));
    }

    private static AsyncNodeActionWithConfig<State> node(String key, Object marker, boolean streaming) {
        return (state, config) -> {
            final var partialState = new HashMap<String, Object>();
            if (streaming) {
                partialState.put("content", AsyncGeneratorFlow.<NodeOutput<State>>create(TryConsumer.Try($1 -> {
                    $1.dispatchSync(AsyncGenerator.Data.of(new StreamingOutput<>("chunk", "node", state, null)));
                    $1.dispatchSync(AsyncGenerator.Data.done(Map.of("answer", "42")));
                })));
            } else {
                partialState.put("answer", "42");
            }
            partialState.put(key, marker);
            return completedFuture(partialState);
        };
    }

    private static Map<String, Object> run(String key, Object marker, boolean streaming) throws Exception {
        return new StateGraph<>(State.SCHEMA, State::new)
                .addNode("init", node_async(state -> Map.of("draft", "first draft", "messages", "hello")))
                .addNode("node", node(key, marker, streaming))
                .addEdge(START, "init")
                .addEdge("init", "node")
                .addEdge("node", END)
                .compile()
                .invoke(GraphInput.noArgs(), RunnableConfig.empty())
                .orElseThrow()
                .data();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("markers")
    void markerBesideGeneratorRemovesKeyWithoutChannel(String name, Object marker) throws Exception {
        final var withGenerator = run("draft", marker, true);

        assertFalse(withGenerator.containsKey("draft"));
        assertEquals("42", withGenerator.get("answer"));
        assertEquals(run("draft", marker, false), withGenerator);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("markers")
    void markerBesideGeneratorUpdatesKeyWithChannel(String name, Object marker) throws Exception {
        final var withGenerator = run("messages", marker, true);

        // removed, or reset to the channel's default
        assertEquals(marker == AgentState.MARK_FOR_REMOVAL ? null : List.of(), withGenerator.get("messages"));
        assertEquals("42", withGenerator.get("answer"));
        assertEquals(run("messages", marker, false), withGenerator);
    }
}
