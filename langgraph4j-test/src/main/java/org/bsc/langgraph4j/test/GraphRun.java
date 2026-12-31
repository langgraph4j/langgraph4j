package org.bsc.langgraph4j.test;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.subgraph.SubGraphStreamingOutput;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;

/**
 * The result of running a compiled graph in a test: the nodes it went through, in order, and its final state.
 *
 * <pre>{@code
 * GraphRun.of(graph).invoke(Map.of("go", "left"))
 *         .assertVisitedExactly(START, "router", "left", END)
 *         .assertEndedWith("left");
 * }</pre>
 *
 * @param <State> the graph state
 */
public final class GraphRun<State extends AgentState> {

    private final List<String> nodes;
    private final State finalState;

    private GraphRun(List<String> nodes, State finalState) {
        this.nodes = List.copyOf(nodes);
        this.finalState = finalState;
    }

    /**
     * Starts a run of the given graph.
     *
     * @param graph the compiled graph
     * @param <State> the graph state
     * @return a runner for that graph
     */
    public static <State extends AgentState> Runner<State> of(CompiledGraph<State> graph) {
        return new Runner<>(Objects.requireNonNull(graph, "graph cannot be null"));
    }

    /**
     * Runs a graph and records each node output.
     *
     * @param <State> the graph state
     */
    public static final class Runner<State extends AgentState> {

        private final CompiledGraph<State> graph;
        private RunnableConfig config = RunnableConfig.builder().build();

        private Runner(CompiledGraph<State> graph) {
            this.graph = graph;
        }

        /**
         * Uses the given configuration, for example a thread id for a graph compiled with a checkpoint saver.
         *
         * @param config the configuration of the run
         * @return this runner
         */
        public Runner<State> config(RunnableConfig config) {
            this.config = Objects.requireNonNull(config, "config cannot be null");
            return this;
        }

        /**
         * Streams the graph with the given inputs until it ends or is interrupted.
         *
         * @param inputs the graph inputs
         * @return the recorded run
         */
        public GraphRun<State> invoke(Map<String, Object> inputs) {
            List<String> nodes = new ArrayList<>();
            State last = null;
            for (NodeOutput<State> output : graph.stream(inputs, config)) {
                if (!(output instanceof StreamingOutput) && !(output instanceof SubGraphStreamingOutput)) {
                    nodes.add(output.node());
                }
                last = output.state();
            }
            return new GraphRun<>(nodes, last);
        }
    }

    /**
     * @return the node ids in the order they ran, {@code __START__} and {@code __END__} included
     */
    public List<String> nodes() {
        return nodes;
    }

    /**
     * @return the state of the last node output, empty when the graph produced none
     */
    public Optional<State> finalState() {
        return Optional.ofNullable(finalState);
    }

    /**
     * Checks that the graph went through exactly these nodes, in this order.
     *
     * @param expected the expected node ids, {@code START} and {@code END} included
     * @return this run
     * @throws AssertionError when the path differs
     */
    public GraphRun<State> assertVisitedExactly(String... expected) {
        if (!nodes.equals(Arrays.asList(expected))) {
            throw new AssertionError("expected path " + Arrays.toString(expected) + " but was " + nodes);
        }
        return this;
    }

    /**
     * Checks that the graph went through these nodes in this order, other nodes allowed in between.
     *
     * @param expected the expected node ids, in order
     * @return this run
     * @throws AssertionError when one of them is missing or out of order
     */
    public GraphRun<State> assertVisitedInOrder(String... expected) {
        int next = 0;
        for (String node : nodes) {
            if (next < expected.length && node.equals(expected[next])) {
                next++;
            }
        }
        if (next < expected.length) {
            throw new AssertionError("expected nodes " + Arrays.toString(expected) + " in this order in " + nodes);
        }
        return this;
    }

    /**
     * Checks the last node that ran before {@code END}.
     *
     * @param expected the expected node id
     * @return this run
     * @throws AssertionError when the run ended with another node
     */
    public GraphRun<State> assertEndedWith(String expected) {
        String lastNode = nodes.stream()
                .filter(node -> !END.equals(node) && !START.equals(node))
                .reduce((first, second) -> second)
                .orElse(START);
        if (!lastNode.equals(expected)) {
            throw new AssertionError("expected the run to end with " + expected + " but it ended with " + lastNode
                    + " " + nodes);
        }
        return this;
    }
}
