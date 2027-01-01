package org.bsc.langgraph4j.test;

import org.bsc.async.AsyncGenerator;
import org.bsc.async.v5.AsyncGeneratorFlow;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.utils.TryConsumer;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.stream.Stream;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static java.util.concurrent.CompletableFuture.failedFuture;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatNullPointerException;
import static org.bsc.langgraph4j.test.TestGraphs.approval;
import static org.bsc.langgraph4j.test.TestGraphs.parallelSearch;
import static org.bsc.langgraph4j.test.TestGraphs.singleNode;
import static org.bsc.langgraph4j.test.TestGraphs.withCompiledSubgraph;
import static org.bsc.langgraph4j.test.TestGraphs.withMergedSubgraph;

/** Runs real graphs and looks at the data of the run, without {@link GraphRunAssert}. */
class GraphTesterTest {

    @Test
    void shouldThrowWhenGraphIsNull() {
        assertThatNullPointerException().isThrownBy(() -> new GraphTester<>(null)).withMessage("graph cannot be null");
    }

    @Test
    void shouldThrowWhenConfigIsNull() {
        assertThatNullPointerException().isThrownBy(() -> new GraphTester<>(parallelSearch(), null)).withMessage("config cannot be null");
    }

    @Test
    void shouldThrowWhenInitialDataIsNull() {
        assertThatNullPointerException().isThrownBy(() -> new GraphTester<>(parallelSearch()).run(null)).withMessage("initialData cannot be null");
    }

    @Test
    void shouldThrowWhenNewDataIsNull() {
        assertThatNullPointerException().isThrownBy(() -> new GraphTester<>(parallelSearch()).resume(null)).withMessage("newData cannot be null");
    }

    @Test
    void shouldGiveTheInitialDataToTheGraphWhenItRuns() throws Exception {
        assertThat(new GraphTester<>(approval()).run(Map.of("amount", 30)).finalState().data()).isEqualTo(Map.of("amount", 30));
    }

    @Test
    void shouldStopBeforeTheNodeWhenTheGraphIsInterrupted() throws Exception {
        var run = new GraphTester<>(approval()).run(Map.of());

        assertThat(run.interrupted()).isTrue();
        assertThat(run.visitedNodes()).containsExactly("ask");
    }

    @Test
    void shouldVisitOnlyTheRemainingNodesWhenTheGraphIsResumed() throws Exception {
        var graphTester = new GraphTester<>(approval());
        graphTester.run(Map.of());

        var run = graphTester.resume();

        assertThat(run.interrupted()).isFalse();
        assertThat(run.visitedNodes()).containsExactly("pay");
    }

    @Test
    void shouldAddTheNewDataWhenTheGraphIsResumedWithIt() throws Exception {
        var graphTester = new GraphTester<>(approval());
        graphTester.run(Map.of("amount", 500));

        assertThat(graphTester.resume(Map.of("approvedBy", "manager")).finalState().data())
                .isEqualTo(Map.of("amount", 500, "approvedBy", "manager"));
    }

    @Test
    void shouldReturnANewTesterWhenTheConfigChanges() throws Exception {
        var graphTester = new GraphTester<>(approval());
        var config = RunnableConfig.builder().threadId("customer-1").build();

        assertThat(graphTester.withConfig(config)).isEqualTo(new GraphTester<>(graphTester.graph(), config)).isNotEqualTo(graphTester);
    }

    @Test
    void shouldKeepCustomersApartWhenThreadIdsDiffer() throws Exception {
        var customer1 = new GraphTester<>(approval()).withConfig(RunnableConfig.builder().threadId("customer-1").build());
        var customer2 = customer1.withConfig(RunnableConfig.builder().threadId("customer-2").build());
        customer1.run(Map.of("amount", 500));
        customer2.run(Map.of("amount", 30));

        assertThat(customer1.resume().finalState().data()).isEqualTo(Map.of("amount", 500));
    }

    @Test
    void shouldReturnTheErrorWhenANodeFails() throws Exception {
        var bankUnavailable = new IllegalStateException("bank unavailable");

        assertThat(new GraphTester<>(singleNode("pay", (state, config) -> failedFuture(bankUnavailable))).run(Map.of()).failure())
                .containsSame(bankUnavailable);
    }

    @Test
    void shouldReturnTheErrorWhenTheGraphCannotStart() throws Exception {
        assertThat(new GraphTester<>(parallelSearch()).resume().failure())
                .hasValueSatisfying(failure -> assertThat(failure).hasMessageContaining("without a configured checkpoint saver"));
    }

    @Test
    void shouldVisitAStreamingNodeOnceWhenItSendsSeveralChunks() throws Exception {
        var run = new GraphTester<>(singleNode("model", streamingModel())).run(Map.of());

        assertThat(run.visitedNodes()).containsExactly("model");
        assertThat(run.finalState().data()).isEqualTo(Map.of("answer", "42"));
    }

    @Test
    void shouldVisitItsNodesWhenTheSubgraphIsCompiled() throws Exception {
        assertThat(new GraphTester<>(withCompiledSubgraph(singleNode("model", streamingModel()))).run(Map.of()).visitedNodes())
                .containsExactly("model", "agent");
    }

    @Test
    void shouldVisitItsPrefixedNodesWhenTheSubgraphIsMerged() throws Exception {
        assertThat(new GraphTester<>(withMergedSubgraph(singleNode("model", streamingModel()))).run(Map.of()).visitedNodes())
                .containsExactly("agent-model");
    }

    @Test
    void shouldVisitTheParallelStepOnceWhenItHasSeveralBranches() throws Exception {
        var run = new GraphTester<>(parallelSearch()).run(Map.of());

        assertThat(run.visitedNodes()).containsExactly("search", "__PARALLEL__(search)", "merge");
        assertThat(run.finalState().data()).isEqualTo(Map.of("web", "done", "documents", "done"));
    }

    @Test
    void shouldVisitItsNodesWhenAGraphIsCalledInsideANode() throws Exception {
        var inner = singleNode("model", streamingModel());

        assertThat(new GraphTester<>(singleNode("caller", (state, config) -> completedFuture(Map.of("content", inner.stream(Map.of())))))
                .run(Map.of()).visitedNodes())
                .containsExactly("model", "caller");
    }

    private static AsyncNodeActionWithConfig<AgentState> streamingModel() {
        return (state, config) -> completedFuture(Map.of(
                "content", AsyncGeneratorFlow.<NodeOutput<AgentState>>create(TryConsumer.Try(emitter -> {
                    Stream.of("Hello", " big", " world")
                            .map(token -> new StreamingOutput<>(token, "model", state, null))
                            .forEach(TryConsumer.Try(chunk -> emitter.dispatchSync(AsyncGenerator.Data.of(chunk))));
                    emitter.dispatchSync(AsyncGenerator.Data.done(Map.of("answer", "42")));
                }))));
    }
}
