package org.bsc.langgraph4j.test;

import org.assertj.core.api.AbstractObjectAssert;
import org.assertj.core.api.AbstractThrowableAssert;
import org.assertj.core.api.Assertions;
import org.assertj.core.api.ListAssert;

import java.util.Arrays;
import java.util.Optional;
import java.util.TreeSet;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * AssertJ checks for a {@link GraphRun}.
 * <p>
 * When the graph failed, every check fails with the exception of the graph, except {@link #failure()}. A node id that
 * the graph does not have is refused, and so is a branch of a parallel step, because its visit is not visible.
 */
public class GraphRunAssert extends AbstractObjectAssert<GraphRunAssert, GraphRun<?>> {

    private GraphRunAssert(GraphRun<?> actual) {
        super(actual, GraphRunAssert.class);
    }

    /**
     * Starts the checks of a run.
     *
     * @param actual the run to check
     * @return its checks
     */
    public static GraphRunAssert assertThat(GraphRun<?> actual) {
        return new GraphRunAssert(actual);
    }

    /**
     * Checks that the graph ran to its end, without interruption or failure.
     *
     * @return this assertion
     */
    public GraphRunAssert isCompleted() {
        return hasNotFailed()
                .verify(run -> !run.interrupted(), run -> "Expected the graph to complete, but it was interrupted after nodes %s".formatted(run.visitedNodes()));
    }

    /**
     * Checks that the graph was interrupted and waits to be resumed.
     *
     * @return this assertion
     */
    public GraphRunAssert isInterrupted() {
        return hasNotFailed()
                .verify(GraphRun::interrupted, run -> "Expected the graph to be interrupted, but it completed after nodes %s".formatted(run.visitedNodes()));
    }

    /**
     * Checks that the graph failed, and continues with the checks of its exception.
     *
     * @return the assertion on the exception thrown by the node, edge or graph
     */
    public AbstractThrowableAssert<?, ? extends Throwable> failure() {
        return Assertions.assertThat(
                verify(run -> run.failure().isPresent(), run -> "Expected the graph to fail, but it did not fail after nodes %s".formatted(run.visitedNodes()))
                        .actual.failure().orElseThrow());
    }

    /**
     * Checks that the graph visited exactly these nodes, in this order.
     *
     * @param nodes the node ids, without {@code START} and {@code END}
     * @return this assertion
     */
    public GraphRunAssert visitedExactly(String... nodes) {
        return verifyVisitedNodes(nodes, visitedNodes -> visitedNodes.containsExactly(nodes));
    }

    /**
     * Checks that the graph visited these nodes in this order, with other nodes allowed in between.
     *
     * @param nodes the node ids, without {@code START} and {@code END}
     * @return this assertion
     */
    public GraphRunAssert visitedInOrder(String... nodes) {
        return verifyVisitedNodes(nodes, visitedNodes -> visitedNodes.containsSubsequence(nodes));
    }

    /**
     * Checks that the graph visited at least these nodes, in any order.
     *
     * @param nodes the node ids, without {@code START} and {@code END}
     * @return this assertion
     */
    public GraphRunAssert visited(String... nodes) {
        return verifyVisitedNodes(nodes, visitedNodes -> visitedNodes.contains(nodes));
    }

    /**
     * Checks that the graph visited none of these nodes.
     * <p>
     * Known limit: when a branch of a parallel step is a compiled subgraph, itself inside a merged subgraph, the nodes of
     * that compiled subgraph are not recognized as hidden, and this check passes even if they ran.
     *
     * @param nodes the node ids, without {@code START} and {@code END}
     * @return this assertion
     */
    public GraphRunAssert didNotVisit(String... nodes) {
        return verifyVisitedNodes(nodes, visitedNodes -> visitedNodes.doesNotContain(nodes));
    }

    /**
     * Checks a value of the final state.
     *
     * @param key the key in the state
     * @param value the expected value
     * @return this assertion
     */
    public GraphRunAssert hasState(String key, Object value) {
        return hasNotFailed()
                .check(run -> Assertions.assertThat(run.finalState().data()).as("final state").containsEntry(key, value));
    }

    private GraphRunAssert verifyVisitedNodes(String[] nodes, Consumer<ListAssert<String>> check) {
        return hasNotFailed()
                .hasOnlyCheckableNodes(nodes)
                .check(run -> check.accept(Assertions.assertThat(run.visitedNodes()).as("visited nodes")));
    }

    private GraphRunAssert hasNotFailed() {
        return check(run -> run.failure().ifPresent(failure -> {
            throw new AssertionError("The graph failed after nodes %s: %s".formatted(run.visitedNodes(), failure), failure);
        }));
    }

    private GraphRunAssert hasOnlyCheckableNodes(String... nodes) {
        return verify(run -> firstNode(nodes, node -> !isKnown(run, node)).isEmpty(),
                        run -> "Unknown node \"%s\". Nodes of this graph: %s".formatted(
                                firstNode(nodes, node -> !isKnown(run, node)).orElseThrow(), String.join(", ", new TreeSet<>(run.graphNodes().all()))))
                .verify(run -> firstNode(nodes, node -> isHiddenBranch(run, node)).isEmpty(),
                        run -> "Node \"%s\" is a branch of a parallel step: its visit is not visible and cannot be checked".formatted(
                                firstNode(nodes, node -> isHiddenBranch(run, node)).orElseThrow()));
    }

    private GraphRunAssert verify(Predicate<GraphRun<?>> condition, Function<GraphRun<?>, String> message) {
        return check(run -> Optional.of(run)
                .filter(condition)
                .orElseThrow(() -> new AssertionError(message.apply(run))));
    }

    private GraphRunAssert check(Consumer<GraphRun<?>> check) {
        isNotNull();
        check.accept(actual);
        return this;
    }

    private static Optional<String> firstNode(String[] nodes, Predicate<String> condition) {
        return Arrays.stream(nodes).filter(condition).findFirst();
    }

    private static boolean isKnown(GraphRun<?> run, String node) {
        return run.graphNodes().all().contains(node) || run.visitedNodes().contains(node);
    }

    private static boolean isHiddenBranch(GraphRun<?> run, String node) {
        return run.graphNodes().parallelBranches().contains(node) && !run.visitedNodes().contains(node);
    }
}
