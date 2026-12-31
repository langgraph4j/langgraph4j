package org.bsc.langgraph4j.test;

import org.bsc.async.AsyncGenerator;
import org.bsc.async.v5.AsyncGeneratorFlow;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.utils.TryConsumer;
import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class GraphRunTest {

    private static CompiledGraph<AgentState> linear() throws Exception {
        return new StateGraph<>(AgentState::new)
                .addNode("a", node_async(state -> Map.of("seen", "a")))
                .addNode("b", node_async(state -> Map.of("seen", "b")))
                .addEdge(START, "a")
                .addEdge("a", "b")
                .addEdge("b", END)
                .compile();
    }

    private static CompiledGraph<AgentState> routed() throws Exception {
        return new StateGraph<>(AgentState::new)
                .addNode("router", node_async(state -> Map.of()))
                .addNode("left", node_async(state -> Map.of("side", "left")))
                .addNode("right", node_async(state -> Map.of("side", "right")))
                .addEdge(START, "router")
                .addConditionalEdges("router",
                        edge_async(state -> state.value("go").map(Object::toString).orElse("right")),
                        Map.of("left", "left", "right", "right"))
                .addEdge("left", END)
                .addEdge("right", END)
                .compile();
    }

    @Test
    public void recordsTheNodesInTheOrderTheyRan() throws Exception {
        var run = GraphRun.of(linear()).invoke(Map.of());

        assertEquals(List.of(START, "a", "b", END), run.nodes());
    }

    @Test
    public void keepsTheFinalState() throws Exception {
        var run = GraphRun.of(linear()).invoke(Map.of());

        assertEquals("b", run.finalState().orElseThrow().value("seen").orElseThrow());
    }

    @Test
    public void followsTheRouteChosenByAConditionalEdge() throws Exception {
        GraphRun.of(routed()).invoke(Map.of("go", "left"))
                .assertVisitedExactly(START, "router", "left", END)
                .assertEndedWith("left");
        GraphRun.of(routed()).invoke(Map.of("go", "right"))
                .assertVisitedInOrder("router", "right")
                .assertEndedWith("right");
    }

    @Test
    public void visitedExactlyFailsWithBothPaths() throws Exception {
        var run = GraphRun.of(linear()).invoke(Map.of());

        var error = assertThrows(AssertionError.class, () -> run.assertVisitedExactly(START, "b", END));
        assertTrue(error.getMessage().contains("[__START__, b, __END__]"), error.getMessage());
        assertTrue(error.getMessage().contains("[__START__, a, b, __END__]"), error.getMessage());
    }

    @Test
    public void visitedInOrderAcceptsGapsButNotAnotherOrder() throws Exception {
        var run = GraphRun.of(linear()).invoke(Map.of());

        run.assertVisitedInOrder(START, "b");
        var error = assertThrows(AssertionError.class, () -> run.assertVisitedInOrder("b", "a"));
        assertTrue(error.getMessage().contains("[b, a]"), error.getMessage());
    }

    @Test
    public void endedWithNamesTheLastNodeBeforeEnd() throws Exception {
        var run = GraphRun.of(linear()).invoke(Map.of());

        run.assertEndedWith("b");
        var error = assertThrows(AssertionError.class, () -> run.assertEndedWith("a"));
        assertTrue(error.getMessage().contains("ended with b"), error.getMessage());
    }

    @Test
    public void runsAsyncNodesToo() throws Exception {
        var graph = new StateGraph<>(AgentState::new)
                .addNode("async", (AsyncNodeAction<AgentState>) state -> completedFuture(Map.of("done", true)))
                .addEdge(START, "async")
                .addEdge("async", END)
                .compile();

        GraphRun.of(graph).invoke(Map.of()).assertVisitedExactly(START, "async", END);
    }

    private static AsyncNodeActionWithConfig<AgentState> streamingModel(int chunks) {
        return (state, config) -> {
            var partialState = new HashMap<String, Object>();
            partialState.put("content", AsyncGeneratorFlow.<NodeOutput<AgentState>>create(TryConsumer.Try($1 -> {
                for (int i = 0; i < chunks; i++) {
                    $1.dispatchSync(AsyncGenerator.Data.of(new StreamingOutput<>("token" + i, "model", state, null)));
                }
                $1.dispatchSync(AsyncGenerator.Data.done(Map.of("answer", "42")));
            })));
            return completedFuture(partialState);
        };
    }

    private static CompiledGraph<AgentState> streaming() throws Exception {
        return new StateGraph<>(AgentState::new)
                .addNode("model", streamingModel(3))
                .addEdge(START, "model")
                .addEdge("model", END)
                .compile();
    }

    @Test
    void a_streaming_node_is_recorded_once_whatever_the_number_of_chunks() throws Exception {
        GraphRun.of(streaming()).invoke(Map.of())
                .assertVisitedExactly(START, "model", END)
                .assertEndedWith("model");
    }

    @Test
    void the_chunks_of_a_streaming_node_do_not_look_like_a_loop() throws Exception {
        GraphRun<AgentState> run = GraphRun.of(streaming()).invoke(Map.of());

        assertThrows(AssertionError.class, () -> run.assertVisitedInOrder("model", "model"));
    }

    @Test
    void a_node_streaming_inside_a_subgraph_is_recorded_once_whatever_the_number_of_chunks() throws Exception {
        var graph = new StateGraph<>(AgentState::new)
                .addNode("agent", streaming())
                .addEdge(START, "agent")
                .addEdge("agent", END)
                .compile();

        GraphRun.of(graph).invoke(Map.of())
                .assertVisitedExactly(START, START, "model", END, "agent", END);
    }
}
