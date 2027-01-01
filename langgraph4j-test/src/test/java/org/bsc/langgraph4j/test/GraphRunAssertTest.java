package org.bsc.langgraph4j.test;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;

/** {@code GraphRunAssert} is the class under test: AssertJ decides whether each check passed or failed. */
class GraphRunAssertTest {

    private static final IllegalStateException BANK_UNAVAILABLE = new IllegalStateException("bank unavailable");
    private static final GraphNodes GRAPH_NODES = new GraphNodes(Set.of("first", "second", "third", "notVisited", "web"), Set.of("web"));

    private static final GraphRun<AgentState> COMPLETED = runOf(List.of("first", "second", "third"), false, null);
    private static final GraphRun<AgentState> INTERRUPTED = runOf(List.of("first"), true, null);
    private static final GraphRun<AgentState> FAILED = runOf(List.of("first"), false, BANK_UNAVAILABLE);

    @Test
    void isCompletedShouldPassWhenTheGraphCompleted() {
        assertPasses(() -> GraphRunAssert.assertThat(COMPLETED).isCompleted());
    }

    @Test
    void isCompletedShouldFailWhenTheGraphWasInterrupted() {
        assertFails(() -> GraphRunAssert.assertThat(INTERRUPTED).isCompleted(),
                "Expected the graph to complete, but it was interrupted after nodes [first]");
    }

    @Test
    void isInterruptedShouldPassWhenTheGraphWasInterrupted() {
        assertPasses(() -> GraphRunAssert.assertThat(INTERRUPTED).isInterrupted());
    }

    @Test
    void isInterruptedShouldFailWhenTheGraphCompleted() {
        assertFails(() -> GraphRunAssert.assertThat(COMPLETED).isInterrupted(),
                "Expected the graph to be interrupted, but it completed after nodes [first, second, third]");
    }

    @Test
    void failureShouldGiveTheErrorWhenTheGraphFailed() {
        assertPasses(() -> GraphRunAssert.assertThat(FAILED).failure().isSameAs(BANK_UNAVAILABLE));
    }

    @Test
    void failureShouldFailWhenTheGraphDidNotFail() {
        assertFails(() -> GraphRunAssert.assertThat(COMPLETED).failure(),
                "Expected the graph to fail, but it did not fail after nodes [first, second, third]");
    }

    @Test
    void visitedExactlyShouldPassWhenThePathIsTheSame() {
        assertPasses(() -> GraphRunAssert.assertThat(COMPLETED).visitedExactly("first", "second", "third"));
    }

    @Test
    void visitedExactlyShouldFailWhenANodeIsMissing() {
        assertFails(() -> GraphRunAssert.assertThat(COMPLETED).visitedExactly("first", "third"), "visited nodes", "[\"first\", \"second\", \"third\"]");
    }

    @Test
    void visitedInOrderShouldPassWhenOtherNodesAreInBetween() {
        assertPasses(() -> GraphRunAssert.assertThat(COMPLETED).visitedInOrder("first", "third"));
    }

    @Test
    void visitedInOrderShouldFailWhenTheOrderIsDifferent() {
        assertFails(() -> GraphRunAssert.assertThat(COMPLETED).visitedInOrder("third", "first"), "visited nodes", "[\"first\", \"second\", \"third\"]");
    }

    @Test
    void visitedShouldPassWhenTheOrderIsDifferent() {
        assertPasses(() -> GraphRunAssert.assertThat(COMPLETED).visited("third", "first"));
    }

    @Test
    void visitedShouldFailWhenTheNodeWasNotVisited() {
        assertFails(() -> GraphRunAssert.assertThat(COMPLETED).visited("notVisited"), "visited nodes", "[\"first\", \"second\", \"third\"]");
    }

    @Test
    void didNotVisitShouldPassWhenTheNodeWasNotVisited() {
        assertPasses(() -> GraphRunAssert.assertThat(COMPLETED).didNotVisit("notVisited"));
    }

    @Test
    void didNotVisitShouldFailWhenTheNodeWasVisited() {
        assertFails(() -> GraphRunAssert.assertThat(COMPLETED).didNotVisit("second"), "visited nodes", "[\"first\", \"second\", \"third\"]");
    }

    @Test
    void hasStateShouldPassWhenTheValueIsTheSame() {
        assertPasses(() -> GraphRunAssert.assertThat(COMPLETED).hasState("answer", "Refund paid"));
    }

    @Test
    void hasStateShouldFailWhenTheValueIsDifferent() {
        assertFails(() -> GraphRunAssert.assertThat(COMPLETED).hasState("answer", "Refund refused"), "final state", "Refund paid", "Refund refused");
    }

    static Stream<Consumer<GraphRunAssert>> everyCheckExceptFailure() {
        return Stream.of(
                GraphRunAssert::isCompleted,
                GraphRunAssert::isInterrupted,
                check -> check.visitedExactly("first"),
                check -> check.visitedInOrder("first"),
                check -> check.visited("first"),
                check -> check.didNotVisit("notVisited"),
                check -> check.hasState("answer", "Refund paid"));
    }

    @ParameterizedTest
    @MethodSource("everyCheckExceptFailure")
    void everyCheckShouldFailWithTheErrorWhenTheGraphFailed(Consumer<GraphRunAssert> check) {
        assertThatExceptionOfType(AssertionError.class)
                .isThrownBy(() -> check.accept(GraphRunAssert.assertThat(FAILED)))
                .withMessage("The graph failed after nodes [first]: java.lang.IllegalStateException: bank unavailable")
                .withCause(BANK_UNAVAILABLE);
    }

    static Stream<Consumer<GraphRunAssert>> everyCheckOfAMisspelledNode() {
        return Stream.of(
                check -> check.visitedExactly("frist"),
                check -> check.visitedInOrder("frist"),
                check -> check.visited("frist"),
                check -> check.didNotVisit("frist"));
    }

    @ParameterizedTest
    @MethodSource("everyCheckOfAMisspelledNode")
    void everyCheckOfANodeShouldListTheKnownNodesWhenItIsUnknown(Consumer<GraphRunAssert> check) {
        assertFails(() -> check.accept(GraphRunAssert.assertThat(COMPLETED)),
                "Unknown node \"frist\". Nodes of this graph: first, notVisited, second, third, web");
    }

    @Test
    void didNotVisitShouldFailWhenTheNodeIsAHiddenParallelBranch() {
        assertFails(() -> GraphRunAssert.assertThat(COMPLETED).didNotVisit("web"),
                "Node \"web\" is a branch of a parallel step: its visit is not visible and cannot be checked");
    }

    @Test
    void visitedShouldPassWhenTheParallelBranchWasReachedDirectly() {
        assertPasses(() -> GraphRunAssert.assertThat(runOf(List.of("web"), false, null)).visited("web"));
    }

    @Test
    void visitedShouldPassWhenTheNodeBelongsToAGraphCalledInsideANode() {
        assertPasses(() -> GraphRunAssert.assertThat(runOf(List.of("innerNode", "first"), false, null)).visited("innerNode"));
    }

    private static GraphRun<AgentState> runOf(List<String> visitedNodes, boolean interrupted, Throwable failure) {
        return new GraphRun<>(GRAPH_NODES, visitedNodes, new AgentState(Map.of("answer", "Refund paid")), interrupted, Optional.ofNullable(failure));
    }

    private static void assertPasses(ThrowingCallable check) {
        assertThatCode(check).doesNotThrowAnyException();
    }

    private static void assertFails(ThrowingCallable check, String... messageParts) {
        assertThatExceptionOfType(AssertionError.class).isThrownBy(check).withMessageContainingAll(messageParts);
    }
}
