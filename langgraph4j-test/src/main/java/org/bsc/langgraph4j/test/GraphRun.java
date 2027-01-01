package org.bsc.langgraph4j.test;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphInput;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.subgraph.SubGraphStreamingOutput;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static java.util.Objects.requireNonNull;
import static java.util.stream.Collectors.filtering;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.reducing;
import static java.util.stream.Collectors.teeing;
import static java.util.stream.Collectors.toList;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;

/**
 * The result of running a compiled graph in a test: the nodes it went through, in order, and its final state.
 *
 * <pre>{@code
 * // refunds above 100 need the approval of a manager
 * GraphRun.invoke(refundGraph, Map.of("amount", 500))
 *         .assertVisitedExactly(START, "check", "ask_manager", END);
 * }</pre>
 *
 * @param visitedNodes the node ids in the order they ran, {@code START} and {@code END} included
 * @param finalState the state of the last output, never {@code null}
 * @param <State> the graph state
 */
public record GraphRun<State extends AgentState>(List<String> visitedNodes, State finalState) {

    public GraphRun {
        visitedNodes = List.copyOf(visitedNodes);
        requireNonNull(finalState, "finalState cannot be null");
    }

    /**
     * Runs the graph from the given data until it ends or is interrupted.
     *
     * @param graph the compiled graph
     * @param initialData the data the graph starts with, read by its nodes and conditional edges
     * @param <State> the graph state
     * @return the recorded run
     */
    public static <State extends AgentState> GraphRun<State> invoke(CompiledGraph<State> graph, Map<String, Object> initialData) {
        return invoke(graph, initialData, RunnableConfig.builder().build());
    }

    /**
     * Runs the graph with a configuration, for example a thread id for a graph compiled with a checkpoint saver.
     *
     * @param graph the compiled graph
     * @param initialData the data the graph starts with, read by its nodes and conditional edges
     * @param config the configuration of the run
     * @param <State> the graph state
     * @return the recorded run
     */
    public static <State extends AgentState> GraphRun<State> invoke(CompiledGraph<State> graph, Map<String, Object> initialData, RunnableConfig config) {
        return graph.stream(GraphInput.args(initialData), config).stream()
                .collect(teeing(
                        filtering(output -> !isStreamingChunk(output), mapping(NodeOutput::node, toList())),
                        reducing((previous, output) -> output),
                        (visitedNodes, lastOutput) -> new GraphRun<>(visitedNodes, lastOutput.orElseThrow().state())));
    }

    private static List<String> removeIfNext(List<String> missingNodes, String visitedNode) {
        return missingNodes.indexOf(visitedNode) == 0 ? missingNodes.subList(1, missingNodes.size()) : missingNodes;
    }

    private static boolean isStreamingChunk(NodeOutput<?> output) {
        return output instanceof StreamingOutput<?> || output instanceof SubGraphStreamingOutput<?>;
    }

    /**
     * Checks that the graph went through exactly these nodes, in this order.
     *
     * @param expectedNodes the expected node ids, {@code START} and {@code END} included
     * @return this run
     * @throws AssertionError when the path differs
     */
    public GraphRun<State> assertVisitedExactly(String... expectedNodes) {
        return Optional.of(this)
                .filter(run -> visitedNodes.equals(List.of(expectedNodes)))
                .orElseThrow(() -> new AssertionError("expected path %s but was %s".formatted(List.of(expectedNodes), visitedNodes)));
    }

    /**
     * Checks that the graph went through these nodes in this order, other nodes allowed in between.
     *
     * @param expectedNodes the expected node ids, in order
     * @return this run
     * @throws AssertionError when one of them is missing or out of order
     */
    public GraphRun<State> assertVisitedInOrder(String... expectedNodes) {
        return Optional.of(visitedNodes.stream().reduce(List.of(expectedNodes), GraphRun::removeIfNext, (previous, missing) -> missing))
                .filter(List::isEmpty)
                .map(missing -> this)
                .orElseThrow(() -> new AssertionError("expected nodes %s in this order in %s".formatted(List.of(expectedNodes), visitedNodes)));
    }

    /**
     * Checks the last node that ran before {@code END}.
     *
     * @param expectedNode the expected node id
     * @return this run
     * @throws AssertionError when the run ended with another node
     */
    public GraphRun<State> assertEndedWith(String expectedNode) {
        return visitedNodes.stream()
                .filter(node -> !START.equals(node) && !END.equals(node))
                .reduce((previous, node) -> node)
                .filter(expectedNode::equals)
                .map(node -> this)
                .orElseThrow(() -> new AssertionError("expected the path to end with %s but was %s".formatted(expectedNode, visitedNodes)));
    }
}
