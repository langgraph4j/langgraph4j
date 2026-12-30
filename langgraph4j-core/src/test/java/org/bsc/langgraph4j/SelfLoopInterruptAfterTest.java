package org.bsc.langgraph4j;

import org.bsc.langgraph4j.action.AsyncEdgeAction;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * A node whose outgoing edge routes back to itself ( a self-loop ) must still be
 * interrupted when configured with {@code interruptAfter}.
 */
class SelfLoopInterruptAfterTest {

    private static CompiledGraph<AgentState> selfLoopGraph(AtomicInteger calls, boolean interruptBeforeEdge) throws GraphStateException {

        final AsyncEdgeAction<AgentState> loopOrEnd = state ->
                completedFuture(state.<Integer>value("count").orElse(0) < 2 ? "loop" : END);

        return new StateGraph<>(AgentState::new)
                .addNode("loop", node_async(state -> Map.of("count", calls.incrementAndGet())))
                .addConditionalEdges("loop", loopOrEnd, Map.of("loop", "loop", END, END))
                .addEdge(START, "loop")
                .compile(CompileConfig.builder()
                        .checkpointSaver(new MemorySaver())
                        .interruptAfter("loop")
                        .interruptBeforeEdge(interruptBeforeEdge)
                        .build());
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void interruptAfterShouldPauseSelfLoopingNode( boolean interruptBeforeEdge ) throws Exception {

        final var calls = new AtomicInteger();
        final var workflow = selfLoopGraph(calls, interruptBeforeEdge);
        final var config = RunnableConfig.builder().threadId("t1").build();

        final var result = workflow.invokeSync(GraphInput.noArgs(), config);

        assertEquals(1, calls.get(), "the run must pause after the first execution of 'loop', not loop to the iteration limit");
        assertTrue(result.isInterruptionMetadata(), "expected interruption after 'loop', got: " + result.type());
        assertEquals("loop", result.asInterruptionMetadata().nodeId());
    }

    @Test
    void resumeFromSelfLoopInterruptionContinuesTheLoop() throws Exception {

        final var calls = new AtomicInteger();
        final var workflow = selfLoopGraph(calls, false);
        final var config = RunnableConfig.builder().threadId("t2").build();

        assertTrue(workflow.invokeSync(GraphInput.noArgs(), config).isInterruptionMetadata());
        assertEquals(1, calls.get());

        // resumed run executes 'loop' again and pauses again after it
        final var resumed = workflow.invokeSync(GraphInput.resume(), config);
        assertEquals(2, calls.get());
        assertTrue(resumed.isInterruptionMetadata());
        assertEquals("loop", resumed.asInterruptionMetadata().nodeId());

        // last resume routes to END and completes without running the node again
        final var done = workflow.invokeSync(GraphInput.resume(), config);
        assertEquals(2, calls.get());
        assertTrue(done.isStateData());
        assertEquals(2, done.asStateData().get("count"));
    }

    @Test
    void interruptAfterDoesNotFireBeforeFirstNodeRuns() throws Exception {

        final var calls = new AtomicInteger();

        final var workflow = new StateGraph<>(AgentState::new)
                .addNode("A", node_async(state -> Map.of("count", calls.incrementAndGet())))
                .addEdge(START, "A")
                .addEdge("A", END)
                .compile(CompileConfig.builder()
                        .checkpointSaver(new MemorySaver())
                        .interruptAfter("A")
                        .build());

        final List<String> nodes = new ArrayList<>();
        final var generator = workflow.stream(GraphInput.noArgs(),
                RunnableConfig.builder().threadId("t3").build());
        generator.stream().forEach( o -> nodes.add(o.node()) );

        assertEquals(1, calls.get(), "interruptAfter must pause only after 'A' has run");
        assertEquals(List.of(START, "A"), nodes);

        final var result = GraphResult.from(generator);
        assertTrue(result.isInterruptionMetadata());
        assertEquals("A", result.asInterruptionMetadata().nodeId());
    }
}
