package org.bsc.langgraph4j;

import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;

/** Credential-free simulation used by the CI/CD notebook, not a deployment service. */
public class CiCdWorkflow {
    public static class PipelineState extends AgentState {
        static final Map<String, Channel<?>> SCHEMA = Map.of(
                "attempts", Channels.base(() -> 0),
                "tests_passed", Channels.base(() -> false),
                "deployed", Channels.base(() -> false),
                "events", Channels.appenderWithDuplicate(ArrayList::new)
        );

        public PipelineState(Map<String, Object> data) { super(data); }
        public int attempts() { return this.<Integer>value("attempts").orElse(0); }
        public boolean testsPassed() { return this.<Boolean>value("tests_passed").orElse(false); }
        public boolean deployed() { return this.<Boolean>value("deployed").orElse(false); }
        public List<String> events() { return this.<List<String>>value("events").orElse(List.of()); }
    }

    public static CompiledGraph<PipelineState> create(List<Boolean> testResults, int maxAttempts)
            throws GraphStateException {
        if (maxAttempts < 1) {
            throw new IllegalArgumentException("maxAttempts must be positive");
        }
        var results = List.copyOf(testResults);
        return new StateGraph<>(PipelineState.SCHEMA, PipelineState::new)
                .addNode("build", node_async(state -> {
                    int attempt = state.attempts() + 1;
                    return Map.of("attempts", attempt, "events", List.of("build:" + attempt));
                }))
                .addNode("test", node_async(state -> {
                    int index = state.attempts() - 1;
                    boolean passed = index < results.size() && results.get(index);
                    return Map.of("tests_passed", passed,
                            "events", List.of(passed ? "test:pass" : "test:fail"));
                }))
                .addNode("deploy", node_async(state -> Map.of(
                        "deployed", true, "events", List.of("deploy:simulated"))))
                .addEdge(START, "build")
                .addEdge("build", "test")
                .addConditionalEdges("test", edge_async(state -> {
                    if (state.testsPassed()) { return "ready"; }
                    return state.attempts() < maxAttempts ? "retry" : "stop";
                }), Map.of("ready", "deploy", "retry", "build", "stop", END))
                .addEdge("deploy", END)
                .compile(CompileConfig.builder()
                        .checkpointSaver(new MemorySaver())
                        .interruptBefore("deploy")
                        .build());
    }
}
