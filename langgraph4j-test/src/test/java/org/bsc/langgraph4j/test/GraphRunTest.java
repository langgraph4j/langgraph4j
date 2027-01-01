package org.bsc.langgraph4j.test;

import org.bsc.async.AsyncGenerator;
import org.bsc.async.v5.AsyncGeneratorFlow;
import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.utils.TryConsumer;
import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GraphRunTest {

    private static CompiledGraph<AgentState> linear() throws Exception {
        return new StateGraph<>(AgentState::new)
                .addNode("a", node_async(state -> Map.of("seen", "a")))
                .addNode("b", node_async(state -> Map.of("seen", "b")))
                .addEdge(START, "a")
                .addEdge("a", "b")
                .addEdge("b", END)
                .compile();
    }

    /** Refunds up to 100 are paid at once, a manager decides for the others. */
    private static StateGraph<AgentState> refundDefinition() throws Exception {
        return new StateGraph<>(AgentState::new)
                .addNode("check", node_async(state -> Map.of("checked", true)))
                .addNode("pay", node_async(state -> Map.of("answer", "Refund paid")))
                .addNode("ask_manager", node_async(state -> Map.of("answer", "Waiting for a manager")))
                .addEdge(START, "check")
                .addConditionalEdges("check",
                        edge_async(state -> state.<Integer>value("amount").orElseThrow() <= 100 ? "small" : "large"),
                        Map.of("small", "pay", "large", "ask_manager"))
                .addEdge("pay", END)
                .addEdge("ask_manager", END);
    }

    private static CompiledGraph<AgentState> refund() throws Exception {
        return refundDefinition().compile();
    }

    private static CompiledGraph<AgentState> refundWithSavedState() throws Exception {
        return refundDefinition().compile(CompileConfig.builder()
                .checkpointSaver(new MemorySaver())
                .releaseThread(false)
                .build());
    }

    @Test
    void recordsTheNodesInTheOrderTheyRan() throws Exception {
        var run = GraphRun.invoke(linear(), Map.of());

        assertEquals(List.of(START, "a", "b", END), run.visitedNodes());
    }

    @Test
    void keepsTheFinalState() throws Exception {
        var run = GraphRun.invoke(linear(), Map.of());

        assertEquals("b", run.finalState().value("seen").orElseThrow());
    }

    @Test
    void followsTheRouteChosenByAConditionalEdge() throws Exception {
        GraphRun.invoke(refund(), Map.of("amount", 30))
                .assertVisitedExactly(START, "check", "pay", END);
        GraphRun.invoke(refund(), Map.of("amount", 500))
                .assertVisitedExactly(START, "check", "ask_manager", END);
    }

    @Test
    void visitedExactlyFailsWithBothPaths() throws Exception {
        var run = GraphRun.invoke(linear(), Map.of());

        var error = assertThrows(AssertionError.class, () -> run.assertVisitedExactly(START, "b", END));
        assertTrue(error.getMessage().contains("[__START__, b, __END__]"), error.getMessage());
        assertTrue(error.getMessage().contains("[__START__, a, b, __END__]"), error.getMessage());
    }

    @Test
    void visitedInOrderAcceptsGapsButNotAnotherOrder() throws Exception {
        var run = GraphRun.invoke(linear(), Map.of());

        run.assertVisitedInOrder(START, "b");
        var error = assertThrows(AssertionError.class, () -> run.assertVisitedInOrder("b", "a"));
        assertTrue(error.getMessage().contains("[b, a]"), error.getMessage());
    }

    @Test
    void endedWithNamesTheLastNodeBeforeEnd() throws Exception {
        var run = GraphRun.invoke(linear(), Map.of());

        run.assertEndedWith("b");
        var error = assertThrows(AssertionError.class, () -> run.assertEndedWith("a"));
        assertEquals("expected the path to end with a but was [__START__, a, b, __END__]", error.getMessage());
    }

    @Test
    void runsAsyncNodesToo() throws Exception {
        var graph = new StateGraph<>(AgentState::new)
                .addNode("async", (AsyncNodeAction<AgentState>) state -> completedFuture(Map.of("done", true)))
                .addEdge(START, "async")
                .addEdge("async", END)
                .compile();

        GraphRun.invoke(graph, Map.of()).assertVisitedExactly(START, "async", END);
    }

    private static AsyncNodeActionWithConfig<AgentState> streamingModel(int chunks) {
        return (state, config) -> {
            var partialState = new HashMap<String, Object>();
            partialState.put("content", AsyncGeneratorFlow.<NodeOutput<AgentState>>create(TryConsumer.Try(emitter -> {
                IntStream.range(0, chunks)
                        .mapToObj(i -> new StreamingOutput<>("token" + i, "model", state, null))
                        .forEach(TryConsumer.Try(chunk -> emitter.dispatchSync(AsyncGenerator.Data.of(chunk))));
                emitter.dispatchSync(AsyncGenerator.Data.done(Map.of("answer", "42")));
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
    void recordsAStreamingNodeOnceWhateverTheNumberOfChunks() throws Exception {
        GraphRun.invoke(streaming(), Map.of())
                .assertVisitedExactly(START, "model", END)
                .assertEndedWith("model");
    }

    @Test
    void doesNotTakeTheChunksOfAStreamingNodeForALoop() throws Exception {
        var run = GraphRun.invoke(streaming(), Map.of());

        assertThrows(AssertionError.class, () -> run.assertVisitedInOrder("model", "model"));
    }

    @Test
    void recordsANodeStreamingInsideASubgraphOnceWhateverTheNumberOfChunks() throws Exception {
        var graph = new StateGraph<>(AgentState::new)
                .addNode("agent", streaming())
                .addEdge(START, "agent")
                .addEdge("agent", END)
                .compile();

        GraphRun.invoke(graph, Map.of())
                .assertVisitedExactly(START, START, "model", END, "agent", END);
    }

    @Test
    void runsWithTheGivenConfiguration() throws Exception {
        var graph = refundWithSavedState();
        var customer = RunnableConfig.builder().threadId("customer-1").build();
        var otherCustomer = RunnableConfig.builder().threadId("customer-2").build();

        GraphRun.invoke(graph, Map.of("amount", 500), customer)
                .assertVisitedExactly(START, "check", "ask_manager", END);

        assertEquals("Waiting for a manager", graph.getState(customer).state().value("answer").orElseThrow());
        assertTrue(graph.stateOf(otherCustomer).isEmpty());
    }

    @Test
    void rejectsANullFinalState() {
        var error = assertThrows(NullPointerException.class, () -> new GraphRun<>(List.of(), null));

        assertEquals("finalState cannot be null", error.getMessage());
    }

    @Test
    void theRecordedPathCannotBeModified() {
        var nodes = new ArrayList<>(List.of(START, "a", END));
        var run = new GraphRun<>(nodes, new AgentState(Map.of()));

        nodes.add("b");

        assertEquals(List.of(START, "a", END), run.visitedNodes());
        assertThrows(UnsupportedOperationException.class, () -> run.visitedNodes().add("b"));
    }
}
