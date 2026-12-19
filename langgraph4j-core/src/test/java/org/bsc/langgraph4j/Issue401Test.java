package org.bsc.langgraph4j;

import org.bsc.langgraph4j.action.AsyncNodeAction;
import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

public class Issue401Test {

    private static AsyncNodeAction<AgentState> noop() {
        return AsyncNodeAction.node_async(state -> Map.of());
    }

    @Test
    public void nestedParallelBranchesFailWithExplicitError() throws Exception {
        var graph = new StateGraph<>(Map.of(), AgentState::new)
                .addNode("A", noop())
                .addNode("B", noop())
                .addNode("C", noop())
                .addNode("D", noop())
                .addNode("E", noop())
                .addNode("F", noop())
                .addEdge(START, "A")
                .addEdge("A", "B")
                .addEdge("A", "C")
                .addEdge("B", "D")
                .addEdge("B", "E")
                .addEdge("C", "F")
                .addEdge("D", "F")
                .addEdge("E", "F")
                .addEdge("F", END);

        var exception = assertThrows(GraphStateException.class, graph::compile);

        assertTrue(exception.getMessage().contains("[A]"), exception.getMessage());
        assertTrue(exception.getMessage().contains("[B]"), exception.getMessage());
        assertTrue(exception.getMessage().contains("subgraph"), exception.getMessage());
    }

    @Test
    public void allNestedParallelBranchesAreReported() throws Exception {
        var graph = new StateGraph<>(Map.of(), AgentState::new)
                .addNode("A", noop())
                .addNode("B", noop())
                .addNode("C", noop())
                .addNode("D", noop())
                .addNode("E", noop())
                .addNode("G", noop())
                .addNode("H", noop())
                .addNode("F", noop())
                .addEdge(START, "A")
                .addEdge("A", "B")
                .addEdge("A", "C")
                .addEdge("B", "D")
                .addEdge("B", "E")
                .addEdge("C", "G")
                .addEdge("C", "H")
                .addEdge("D", "F")
                .addEdge("E", "F")
                .addEdge("G", "F")
                .addEdge("H", "F")
                .addEdge("F", END);

        var exception = assertThrows(GraphStateException.class, graph::compile);

        assertTrue(exception.getMessage().contains("[B, C]"), exception.getMessage());
    }

    @Test
    public void nestedParallelBranchesCompileAsSubgraph() throws Exception {
        var subgraphB = new StateGraph<>(Map.of(), AgentState::new)
                .addNode("B", noop())
                .addNode("D", noop())
                .addNode("E", noop())
                .addEdge(START, "B")
                .addEdge("B", "D")
                .addEdge("B", "E")
                .addEdge("D", END)
                .addEdge("E", END)
                .compile();

        var graph = new StateGraph<>(Map.of(), AgentState::new)
                .addNode("A", noop())
                .addNode("BB", subgraphB)
                .addNode("C", noop())
                .addNode("F", noop())
                .addEdge(START, "A")
                .addEdge("A", "BB")
                .addEdge("A", "C")
                .addEdge("BB", "F")
                .addEdge("C", "F")
                .addEdge("F", END);

        assertDoesNotThrow(() -> graph.compile());
    }
}
