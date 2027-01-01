package org.bsc.langgraph4j.test.samples;

import org.bsc.langgraph4j.CompileConfig;
import org.bsc.langgraph4j.CompiledGraph;
import org.bsc.langgraph4j.GraphStateException;
import org.bsc.langgraph4j.StateGraph;
import org.bsc.langgraph4j.action.NodeAction;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.state.AgentState;

import java.util.Map;

import static org.bsc.langgraph4j.GraphDefinition.END;
import static org.bsc.langgraph4j.GraphDefinition.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/** Customer refunds: up to 100 they are paid at once, above a manager has to approve them first. */
final class RefundGraph {

    static final String CHECK_AMOUNT = "checkAmount";
    static final String ASK_MANAGER_APPROVAL = "askManagerApproval";
    static final String PAY_CUSTOMER = "payCustomer";

    private RefundGraph() {
    }

    static CompiledGraph<AgentState> build() throws GraphStateException {
        return build(state -> Map.of("answer", "Refund paid"));
    }

    static CompiledGraph<AgentState> build(NodeAction<AgentState> payCustomer) throws GraphStateException {
        return new StateGraph<>(AgentState::new)
                .addNode(CHECK_AMOUNT, node_async(state -> Map.of()))
                .addNode(ASK_MANAGER_APPROVAL, node_async(state -> Map.of()))
                .addNode(PAY_CUSTOMER, node_async(payCustomer))
                .addEdge(START, CHECK_AMOUNT)
                .addConditionalEdges(CHECK_AMOUNT,
                        edge_async(state -> state.<Integer>value("amount").orElseThrow() <= 100 ? "small" : "large"),
                        Map.of("small", PAY_CUSTOMER, "large", ASK_MANAGER_APPROVAL))
                .addEdge(ASK_MANAGER_APPROVAL, PAY_CUSTOMER)
                .addEdge(PAY_CUSTOMER, END)
                .compile(CompileConfig.builder()
                        .checkpointSaver(new MemorySaver())
                        .interruptBefore(ASK_MANAGER_APPROVAL)
                        .build());
    }
}
