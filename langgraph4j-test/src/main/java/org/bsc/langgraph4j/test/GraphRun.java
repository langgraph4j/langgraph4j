package org.bsc.langgraph4j.test;

import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphRunnerException;
import org.bsc.langgraph4j.NodeOutput;
import org.bsc.langgraph4j.action.InterruptionMetadata;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.subgraph.SubGraphStreamingOutput;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.stream.Stream;

import static java.util.Objects.requireNonNull;
import static java.util.function.Predicate.not;

/**
 * What happened when a {@link GraphTester} ran a graph.
 *
 * @param graphNodes the nodes of the graph that ran
 * @param visitedNodes the visited node ids in order, without {@code START} and {@code END}. A parallel step is a single
 *        entry, {@code __PARALLEL__(source)}: its branches are not visible
 * @param finalState the last state of the run, never {@code null}
 * @param interrupted whether the run is waiting to be resumed
 * @param failure the exception that stopped the run, if any, without the exceptions the graph wraps it in
 * @param <State> the graph state
 */
public record GraphRun<State extends AgentState>(GraphNodes graphNodes,
                                                 List<String> visitedNodes,
                                                 State finalState,
                                                 boolean interrupted,
                                                 Optional<Throwable> failure) {

    public GraphRun {
        requireNonNull(graphNodes, "graphNodes cannot be null");
        visitedNodes = List.copyOf(requireNonNull(visitedNodes, "visitedNodes cannot be null"));
        requireNonNull(finalState, "finalState cannot be null");
        requireNonNull(failure, "failure cannot be null");
    }

    /**
     * Reads what the graph returned.
     *
     * @param graph the graph that ran
     * @param outputs every output of the graph, streaming chunks included
     * @param result the result of the graph, {@code null} when it failed
     * @param failure the exception of the graph, {@code null} when it did not fail
     */
    GraphRun(CompiledGraph<State> graph, List<NodeOutput<State>> outputs, Object result, Throwable failure) {
        this(new GraphNodes(graph),
                visitedNodes(outputs),
                lastState(outputs).orElseGet(() -> graph.stateFactory().apply(Map.of())),
                result instanceof InterruptionMetadata<?>,
                originalError(failure));
    }

    private static <State extends AgentState> List<String> visitedNodes(List<NodeOutput<State>> outputs) {
        return outputs.stream()
                .filter(not(GraphRun::isStreamingChunk))
                .filter(output -> !output.isSTART() && !output.isEND())
                .map(NodeOutput::node)
                .toList();
    }

    private static <State extends AgentState> Optional<State> lastState(List<NodeOutput<State>> outputs) {
        return outputs.stream()
                .reduce((previous, output) -> output)
                .map(NodeOutput::state);
    }

    private static Optional<Throwable> originalError(Throwable failure) {
        return Stream.iterate(failure, Objects::nonNull, Throwable::getCause)
                .filter(not(GraphRun::isWrapper))
                .findFirst();
    }

    private static boolean isStreamingChunk(NodeOutput<?> output) {
        return output instanceof StreamingOutput<?> || output instanceof SubGraphStreamingOutput<?>;
    }

    private static boolean isWrapper(Throwable failure) {
        return failure.getCause() != null
                && (failure instanceof GraphRunnerException || failure instanceof CompletionException || failure instanceof ExecutionException);
    }
}
