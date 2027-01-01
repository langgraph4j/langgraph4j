package org.bsc.langgraph4j.test;

import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.state.AgentState;

import java.util.Map;

import static org.bsc.langgraph4j.GraphDefinition.END;
import static org.bsc.langgraph4j.GraphDefinition.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/** The small graphs used by the tests of this module. */
final class TestGraphs {

    private TestGraphs() {
    }

    static CompiledGraph<AgentState> singleNode(String node, AsyncNodeActionWithConfig<AgentState> action) throws GraphStateException {
        return new StateGraph<>(AgentState::new)
                .addNode(node, action)
                .addEdge(START, node)
                .addEdge(node, END)
                .compile();
    }

    /** ask, then an interruption before pay. */
    static CompiledGraph<AgentState> approval() throws GraphStateException {
        return new StateGraph<>(AgentState::new)
                .addNode("ask", node_async(state -> Map.of()))
                .addNode("pay", node_async(state -> Map.of()))
                .addEdge(START, "ask")
                .addEdge("ask", "pay")
                .addEdge("pay", END)
                .compile(CompileConfig.builder().checkpointSaver(new MemorySaver()).interruptBefore("pay").build());
    }

    /** search, then web and documents at the same time, then merge. */
    static CompiledGraph<AgentState> parallelSearch() throws GraphStateException {
        return new StateGraph<>(AgentState::new)
                .addNode("search", node_async(state -> Map.of()))
                .addNode("web", node_async(state -> Map.of("web", "done")))
                .addNode("documents", node_async(state -> Map.of("documents", "done")))
                .addNode("merge", node_async(state -> Map.of()))
                .addEdge(START, "search")
                .addEdge("search", "web")
                .addEdge("search", "documents")
                .addEdge("web", "merge")
                .addEdge("documents", "merge")
                .addEdge("merge", END)
                .compile();
    }

    /** An "agent" node that is a compiled subgraph: its nodes keep their ids. */
    static CompiledGraph<AgentState> withCompiledSubgraph(CompiledGraph<AgentState> subgraph) throws GraphStateException {
        return new StateGraph<>(AgentState::new)
                .addNode("agent", subgraph)
                .addEdge(START, "agent")
                .addEdge("agent", END)
                .compile();
    }

    /** An "agent" node that is a subgraph merged into its parent: its nodes are prefixed with "agent-". */
    static CompiledGraph<AgentState> withMergedSubgraph(CompiledGraph<AgentState> subgraph) throws GraphStateException {
        return new StateGraph<>(AgentState::new)
                .addNode("agent", subgraph.stateGraph)
                .addEdge(START, "agent")
                .addEdge("agent", END)
                .compile();
    }

    /** search, then an "agent" subgraph and documents at the same time. */
    static CompiledGraph<AgentState> withSubgraphAsBranch(CompiledGraph<AgentState> subgraph) throws GraphStateException {
        return new StateGraph<>(AgentState::new)
                .addNode("search", node_async(state -> Map.of()))
                .addNode("agent", subgraph)
                .addNode("documents", node_async(state -> Map.of()))
                .addEdge(START, "search")
                .addEdge("search", "agent")
                .addEdge("search", "documents")
                .addEdge("agent", END)
                .addEdge("documents", END)
                .compile();
    }
}
