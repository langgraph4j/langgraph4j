package org.bsc.langgraph4j.test;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.state.AgentState;

import java.util.Map;
import java.util.stream.Stream;

import static java.util.Objects.requireNonNull;
import static java.util.concurrent.CompletableFuture.completedFuture;

/**
 * Runs a compiled graph in a test and returns what happened as a {@link GraphRun}.
 *
 * <pre>{@code
 * var graphTester = new GraphTester<>(buildRefundGraph());
 *
 * assertThat(graphTester.run(Map.of("amount", 30)))
 *         .isCompleted()
 *         .visitedExactly(CHECK_AMOUNT, PAY_CUSTOMER);
 * }</pre>
 *
 * {@code assertThat} is {@link GraphRunAssert#assertThat(GraphRun)}.
 *
 * @param graph the graph under test
 * @param config the configuration of every run, for example its thread id
 * @param <State> the graph state
 */
public record GraphTester<State extends AgentState>(CompiledGraph<State> graph, RunnableConfig config) {

    public GraphTester {
        requireNonNull(graph, "graph cannot be null");
        requireNonNull(config, "config cannot be null");
    }

    /**
     * Creates a tester with an empty configuration.
     *
     * @param graph the graph under test
     */
    public GraphTester(CompiledGraph<State> graph) {
        this(graph, RunnableConfig.builder().build());
    }

    /**
     * Returns a tester for the same graph with another configuration.
     *
     * @param config the configuration of every run
     * @return the new tester
     */
    public GraphTester<State> withConfig(RunnableConfig config) {
        return new GraphTester<>(graph, config);
    }

    /**
     * Runs the graph until it ends, is interrupted or fails. A failure is not thrown, it is part of the result.
     *
     * @param initialData the data the graph starts with, read by its nodes and conditional edges
     * @return the result of the run
     */
    public GraphRun<State> run(Map<String, Object> initialData) {
        return execute(GraphInput.args(requireNonNull(initialData, "initialData cannot be null")));
    }

    /**
     * Resumes an interrupted graph. The graph needs a checkpoint saver.
     *
     * @return the result of the run, with only the nodes visited since the interruption
     */
    public GraphRun<State> resume() {
        return execute(GraphInput.resume());
    }

    /**
     * Resumes an interrupted graph with new data, for example the answer of a user. The graph needs a checkpoint saver.
     *
     * @param newData the data added to the state
     * @return the result of the run, with only the nodes visited since the interruption
     */
    public GraphRun<State> resume(Map<String, Object> newData) {
        return execute(GraphInput.resume(requireNonNull(newData, "newData cannot be null")));
    }

    private GraphRun<State> execute(GraphInput input) {
        var outputs = Stream.<NodeOutput<State>>builder();
        return completedFuture(input)
                .thenCompose(graphInput -> graph.stream(graphInput, config).forEachAsync(outputs))
                .handle((result, failure) -> new GraphRun<>(graph, outputs.build().toList(), result, failure))
                .join();
    }
}
