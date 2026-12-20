package org.bsc.langgraph4j.test;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;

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
}
