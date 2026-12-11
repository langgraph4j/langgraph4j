package org.bsc.langgraph4j;

import org.junit.jupiter.api.Test;
import java.util.List;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.junit.jupiter.api.Assertions.*;

class CiCdOrchestratorStubTest {
    @Test
    void successfulChecksPauseBeforeDeploymentAndResumeWithoutRebuilding() throws Exception {
        var graph = CiCdWorkflow.create(List.of(true), 2);
        var config = RunnableConfig.builder().threadId("success").build();
        assertTrue(graph.invoke(GraphInput.noArgs(), config).isEmpty());
        var paused = graph.getState(config).state();
        assertTrue(paused.testsPassed());
        assertFalse(paused.deployed());
        assertEquals("deploy", graph.getState(config).nextNodeId());
        assertEquals(List.of("build:1", "test:pass"), paused.events());
        var completed = graph.invoke(GraphInput.resume(), config).orElseThrow();
        assertTrue(completed.deployed());
        assertEquals(1, completed.attempts());
        assertEquals(List.of("build:1", "test:pass", "deploy:simulated"), completed.events());
    }

    @Test
    void failedCheckRetriesThenPausesForApproval() throws Exception {
        var graph = CiCdWorkflow.create(List.of(false, true), 2);
        var config = RunnableConfig.builder().threadId("retry").build();
        assertTrue(graph.invoke(GraphInput.noArgs(), config).isEmpty());
        var paused = graph.getState(config).state();
        assertEquals(2, paused.attempts());
        assertTrue(paused.testsPassed());
        assertFalse(paused.deployed());
        assertEquals(List.of("build:1", "test:fail", "build:2", "test:pass"), paused.events());
        var completed = graph.invoke(GraphInput.resume(), config).orElseThrow();
        assertTrue(completed.deployed());
        assertEquals(List.of("build:1", "test:fail", "build:2", "test:pass", "deploy:simulated"), completed.events());
    }

    @Test
    void failureAtTheBudgetEndsWithoutDeployingEvenIfTheNextOutcomeWouldPass() throws Exception {
        var graph = CiCdWorkflow.create(List.of(false, false, true), 2);
        var outputs = graph.stream(GraphInput.noArgs(), RunnableConfig.empty()).stream().toList();
        assertEquals(END, outputs.get(outputs.size() - 1).node());
        var state = outputs.get(outputs.size() - 1).state();
        assertEquals(2, state.attempts());
        assertFalse(state.testsPassed());
        assertFalse(state.deployed());
        assertEquals(List.of("build:1", "test:fail", "build:2", "test:fail"), state.events());
        assertFalse(state.events().contains("deploy:simulated"));
    }

    @Test
    void missingStubOutcomesFailClosedWithinTheBudget() throws Exception {
        var graph = CiCdWorkflow.create(List.of(), 1);
        var result = graph.invoke(GraphInput.noArgs(), RunnableConfig.empty()).orElseThrow();
        assertEquals(1, result.attempts());
        assertFalse(result.testsPassed());
        assertFalse(result.deployed());
    }

    @Test
    void checkpointThreadsKeepIndependentApprovalAndAttemptState() throws Exception {
        var graph = CiCdWorkflow.create(List.of(false, true), 2);
        var first = RunnableConfig.builder().threadId("first-run").build();
        var second = RunnableConfig.builder().threadId("second-run").build();
        assertTrue(graph.invoke(GraphInput.noArgs(), first).isEmpty());
        assertTrue(graph.invoke(GraphInput.noArgs(), second).isEmpty());
        assertTrue(graph.invoke(GraphInput.resume(), first).orElseThrow().deployed());
        var waiting = graph.getState(second);
        assertEquals("deploy", waiting.nextNodeId());
        assertFalse(waiting.state().deployed());
        assertEquals(2, waiting.state().attempts());
    }

    @Test
    void attemptBudgetMustBePositive() {
        assertThrows(IllegalArgumentException.class, () -> CiCdWorkflow.create(List.of(true), 0));
        assertThrows(IllegalArgumentException.class, () -> CiCdWorkflow.create(List.of(true), -1));
    }
}
