package org.bsc.langgraph4j.test;

import org.bsc.langgraph4j.GraphRunnerException;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.action.InterruptionMetadata;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.bsc.langgraph4j.GraphDefinition.END;
import static org.bsc.langgraph4j.GraphDefinition.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.bsc.langgraph4j.action.AsyncNodeActionWithConfig.of;
import static org.bsc.langgraph4j.test.TestGraphs.singleNode;

class GraphRunTest {

    private static final GraphNodes GRAPH_NODES = new GraphNodes(Set.of("model"), Set.of());
    private static final AgentState STATE = new AgentState(Map.of("answer", "42"));
    private static final IllegalStateException BANK_UNAVAILABLE = new IllegalStateException("bank unavailable");

    @Test
    void shouldThrowWhenGraphNodesIsNull() {
        assertThatNullPointerException()
                .isThrownBy(() -> new GraphRun<>(null, List.of(), STATE, false, Optional.empty()))
                .withMessage("graphNodes cannot be null");
    }

    @Test
    void shouldThrowWhenVisitedNodesIsNull() {
        assertThatNullPointerException()
                .isThrownBy(() -> new GraphRun<>(GRAPH_NODES, null, STATE, false, Optional.empty()))
                .withMessage("visitedNodes cannot be null");
    }

    @Test
    void shouldThrowWhenFinalStateIsNull() {
        assertThatNullPointerException()
                .isThrownBy(() -> new GraphRun<>(GRAPH_NODES, List.of(), null, false, Optional.empty()))
                .withMessage("finalState cannot be null");
    }

    @Test
    void shouldThrowWhenFailureIsNull() {
        assertThatNullPointerException()
                .isThrownBy(() -> new GraphRun<>(GRAPH_NODES, List.of(), STATE, false, null))
                .withMessage("failure cannot be null");
    }

    @Test
    void shouldStayTheSameWhenTheOriginalListIsModified() {
        var nodes = new ArrayList<>(List.of("model"));
        var run = new GraphRun<>(GRAPH_NODES, nodes, STATE, false, Optional.empty());

        nodes.add("other");

        assertThat(run.visitedNodes()).containsExactly("model").isUnmodifiable();
    }

    @Test
    void shouldKeepTheVisitOrderWhenSeveralNodesRan() throws Exception {
        assertThat(runOf(List.of(NodeOutput.of("model", STATE), NodeOutput.of("answer", STATE), NodeOutput.of("review", STATE)), Map.of(), null).visitedNodes())
                .containsExactly("model", "answer", "review");
    }

    @Test
    void shouldIgnoreTheChunksWhenANodeIsStreaming() throws Exception {
        assertThat(runOf(List.of(new StreamingOutput<>("Hello", "model", STATE, null), NodeOutput.of("model", STATE)), Map.of(), null).visitedNodes())
                .containsExactly("model");
    }

    @Test
    void shouldIgnoreStartAndEndWhenTheGraphCompleted() throws Exception {
        assertThat(runOf(List.of(NodeOutput.of(START, STATE), NodeOutput.of("model", STATE), NodeOutput.of(END, STATE)), Map.of(), null).visitedNodes())
                .containsExactly("model");
    }

    @Test
    void shouldKeepTheLastStateWhenSeveralNodesChangedIt() throws Exception {
        assertThat(runOf(List.of(NodeOutput.of(START, new AgentState(Map.of())), NodeOutput.of("model", STATE)), Map.of(), null).finalState())
                .isSameAs(STATE);
    }

    @Test
    void shouldHaveAnEmptyStateWhenTheGraphDidNotStart() throws Exception {
        assertThat(runOf(List.of(), null, BANK_UNAVAILABLE).finalState().data()).isEmpty();
    }

    @Test
    void shouldBeInterruptedWhenTheGraphWaitsToBeResumed() throws Exception {
        assertThat(runOf(List.of(), InterruptionMetadata.builder("model", STATE).build(), null).interrupted()).isTrue();
    }

    @Test
    void shouldNotBeInterruptedWhenTheGraphCompleted() throws Exception {
        assertThat(runOf(List.of(), Map.of(), null).interrupted()).isFalse();
    }

    @Test
    void shouldHaveNoFailureWhenTheGraphCompleted() throws Exception {
        assertThat(runOf(List.of(), Map.of(), null).failure()).isEmpty();
    }

    static Stream<Throwable> wrappedFailures() {
        return Stream.of(
                BANK_UNAVAILABLE,
                new CompletionException(BANK_UNAVAILABLE),
                new ExecutionException(BANK_UNAVAILABLE),
                new CompletionException(new GraphRunnerException(RunnableConfig.empty(), new ExecutionException(BANK_UNAVAILABLE))));
    }

    @ParameterizedTest
    @MethodSource("wrappedFailures")
    void shouldGiveTheOriginalErrorWhenItIsWrapped(Throwable failure) throws Exception {
        assertThat(runOf(List.of(), null, failure).failure()).containsSame(BANK_UNAVAILABLE);
    }

    @Test
    void shouldKeepTheErrorOfTheGraphWhenItHasNoCause() throws Exception {
        var tooManySteps = new GraphRunnerException(RunnableConfig.empty(), "too many steps");

        assertThat(runOf(List.of(), null, new CompletionException(tooManySteps)).failure()).containsSame(tooManySteps);
    }

    private static GraphRun<AgentState> runOf(List<NodeOutput<AgentState>> outputs, Object result, Throwable failure) throws Exception {
        return new GraphRun<>(singleNode("model", of(node_async(state -> Map.of()))), outputs, result, failure);
    }
}
