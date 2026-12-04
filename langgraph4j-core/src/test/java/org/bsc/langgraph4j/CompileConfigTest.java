package org.bsc.langgraph4j;

import org.bsc.langgraph4j.state.AgentState;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.assertEquals;

class CompileConfigTest {

    @Test
    void reusingBuilderKeepsEachGraphsCompileOptions() throws Exception {
        var builder = CompileConfig.builder().interruptBefore("first").recursionLimit(8);
        var firstConfig = builder.build();
        var secondConfig = builder.interruptBefore("second").recursionLimit(16).build();

        var firstGraph = graphWithNode("first").compile(firstConfig);
        var secondGraph = graphWithNode("second").compile(secondConfig);

        assertEquals(Set.of("first"), firstGraph.compileConfig.interruptsBefore());
        assertEquals(8, firstGraph.compileConfig.recursionLimit());
        assertEquals(Set.of("second"), secondGraph.compileConfig.interruptsBefore());
        assertEquals(16, secondGraph.compileConfig.recursionLimit());
    }

    private StateGraph<AgentState> graphWithNode(String node) throws GraphStateException {
        return new StateGraph<>(AgentState::new)
                .addNode(node, node_async(state -> Map.of()))
                .addEdge(START, node)
                .addEdge(node, END);
    }
}
