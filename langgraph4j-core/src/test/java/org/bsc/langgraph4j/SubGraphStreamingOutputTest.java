package org.bsc.langgraph4j;

import org.bsc.async.AsyncGenerator;
import org.bsc.async.v5.AsyncGeneratorFlow;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;
import org.bsc.langgraph4j.state.StateSnapshot;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.subgraph.SubGraphOutput;
import org.bsc.langgraph4j.subgraph.SubGraphSnapshotOutput;
import org.bsc.langgraph4j.utils.TryConsumer;
import org.bsc.langgraph4j.utils.TypeRef;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.*;

class SubGraphStreamingOutputTest {

    static class State extends AgentState {
        static final Map<String, Channel<?>> SCHEMA = Map.of(
                "messages", Channels.appenderWithDuplicate(ArrayList::new));

        State(Map<String, Object> initData) {
            super(initData);
        }

        List<String> messages() {
            return this.<List<String>>value("messages").orElseGet(List::of);
        }
    }

    private static final List<String> CHUNKS = List.of("chunk-1", "chunk-2", "chunk-3");

    private static AsyncNodeActionWithConfig<State> streamingModel() {
        return (state, config) -> completedFuture(Map.of("content",
                AsyncGeneratorFlow.<NodeOutput<State>>create(TryConsumer.Try($1 -> {
                    for (var chunk : CHUNKS) {
                        $1.dispatchSync(AsyncGenerator.Data.of(new StreamingOutput<>(chunk, "model", state, null)));
                    }
                    $1.dispatchSync(AsyncGenerator.Data.done(Map.of("messages", "answer")));
                }))));
    }

    private static StateGraph<State> modelGraph(AsyncNodeActionWithConfig<State> model) throws GraphStateException {
        return new StateGraph<>(State.SCHEMA, State::new)
                .addNode("model", model)
                .addEdge(START, "model")
                .addEdge("model", END);
    }

    private static CompiledGraph<State> parentOf(CompiledGraph<State> subGraph) throws GraphStateException {
        return new StateGraph<>(State.SCHEMA, State::new)
                .addNode("sub", subGraph)
                .addEdge(START, "sub")
                .addEdge("sub", END)
                .compile();
    }

    private static List<NodeOutput<State>> run(CompiledGraph<State> app, GraphInput input, RunnableConfig config) {
        return app.stream(input, config).stream().toList();
    }

    private static List<SubGraphOutput<State>> subGraphOutputs(List<NodeOutput<State>> outputs, String node) {
        return outputs.stream()
                .filter(output -> output instanceof SubGraphOutput<State> && output.node().equals(node))
                .map(output -> (SubGraphOutput<State>) output)
                .toList();
    }

    private static List<String> chunks(List<NodeOutput<State>> outputs) {
        return outputs.stream()
                .filter(output -> output instanceof SubGraphOutput<State>)
                .map(output -> (SubGraphOutput<State>) output)
                .flatMap(output -> output.streamingOutput().stream())
                .map(StreamingOutput::chunk)
                .toList();
    }

    @Test
    void subGraphOutputTellsChunksApartFromTheNodeFinalOutput() throws Exception {
        final var outputs = run(parentOf(modelGraph(streamingModel()).compile()), GraphInput.noArgs(), RunnableConfig.empty());

        final var model = subGraphOutputs(outputs, "model");
        assertEquals(4, model.size());
        assertEquals(CHUNKS, chunks(outputs));

        final var streamed = model.stream().filter(output -> output.streamingOutput().isPresent()).toList();
        assertEquals(3, streamed.size());
        streamed.forEach(output -> {
            assertEquals("sub", output.subGraphId());
            assertInstanceOf(StreamingOutput.class, output.output());
            assertEquals("model", output.output().node());
            assertSame(output.output(), output.streamingOutput().orElseThrow());
        });
        assertTrue(streamed.get(0).toString().contains("chunk=chunk-1"), streamed.get(0)::toString);

        final var finalOutput = model.stream().filter(output -> output.streamingOutput().isEmpty()).toList();
        assertEquals(1, finalOutput.size());
        assertFalse(finalOutput.get(0).output() instanceof StreamingOutput);
        assertEquals(List.of("answer"), finalOutput.get(0).state().messages());
        assertTrue(finalOutput.get(0).toString().startsWith("SubGraphOutput{node=model, subGraphId=sub, state="), finalOutput.get(0)::toString);
    }

    @ParameterizedTest
    @ValueSource(ints = {2, 3})
    void nestedSubGraphKeepsTheChunks(int depth) throws Exception {
        var graph = modelGraph(streamingModel()).compile();
        for (int level = 1; level < depth; level++) {
            graph = new StateGraph<>(State.SCHEMA, State::new)
                    .addNode("sub" + level, graph)
                    .addEdge(START, "sub" + level)
                    .addEdge("sub" + level, END)
                    .compile();
        }

        final var outputs = run(parentOf(graph), GraphInput.noArgs(), RunnableConfig.empty());

        assertEquals(CHUNKS, chunks(outputs));
        final var streamed = subGraphOutputs(outputs, "model").stream()
                .filter(output -> output.streamingOutput().isPresent())
                .toList();
        assertEquals(3, streamed.size());
        streamed.forEach(output -> {
            final var nodePath = output.metadata(RunnableConfig.GRAPH_NODE_PATH, new TypeRef<GraphPath>() {}).orElseThrow();
            assertEquals(depth + 1, nodePath.elementCount(), nodePath::toString);
            assertEquals("model", nodePath.lastElement().orElseThrow());
        });
        assertEquals(List.of("answer"), outputs.get(outputs.size() - 1).state().messages());
    }

    @Test
    void streamingSubGraphInParallelBranchMergesItsResultOnce() throws Exception {
        final var app = new StateGraph<>(State.SCHEMA, State::new)
                .addNode("sub", modelGraph(streamingModel()).compile())
                .addNode("other", node_async(state -> Map.of("messages", "other")))
                .addNode("join", node_async(state -> Map.of()))
                .addEdge(START, "sub")
                .addEdge(START, "other")
                .addEdge("sub", "join")
                .addEdge("other", "join")
                .addEdge("join", END)
                .compile();

        final var outputs = run(app, GraphInput.noArgs(), RunnableConfig.empty());

        final var messages = outputs.get(outputs.size() - 1).state().messages();
        assertEquals(2, messages.size(), messages::toString);
        assertTrue(messages.containsAll(List.of("answer", "other")), messages::toString);
        assertTrue(outputs.stream().noneMatch(output -> output instanceof StreamingOutput), outputs::toString);
    }

    @ParameterizedTest
    @EnumSource(CompiledGraph.StreamMode.class)
    void chunksAreKeptWhenTheSubGraphResumesAfterAnInterruption(CompiledGraph.StreamMode streamMode) throws Exception {
        final var saver = new MemorySaver();
        final var subGraph = new StateGraph<>(State.SCHEMA, State::new)
                .addNode("prepare", node_async(state -> Map.of("messages", "prepared")))
                .addNode("model", streamingModel())
                .addEdge(START, "prepare")
                .addEdge("prepare", "model")
                .addEdge("model", END)
                .compile(CompileConfig.builder()
                        .checkpointSaver(saver)
                        .interruptBefore("model")
                        .build());
        final var app = new StateGraph<>(State.SCHEMA, State::new)
                .addNode("sub", subGraph)
                .addEdge(START, "sub")
                .addEdge("sub", END)
                .compile(CompileConfig.builder().checkpointSaver(saver).build());
        final var config = RunnableConfig.builder()
                .threadId("issue-550")
                .streamMode(streamMode)
                .build();

        final var beforeInterruption = app.stream(GraphInput.noArgs(), config);
        assertEquals(List.of(), chunks(beforeInterruption.stream().toList()));
        assertTrue(GraphResult.from(beforeInterruption).isInterruptionMetadata());

        final var afterResume = run(app, GraphInput.resume(), config);

        assertEquals(CHUNKS, chunks(afterResume));
        final var snapshots = afterResume.stream()
                .filter(output -> output instanceof SubGraphSnapshotOutput<State>)
                .map(output -> (SubGraphSnapshotOutput<State>) output)
                .toList();
        assertFalse(snapshots.isEmpty());
        snapshots.forEach(snapshot -> {
            assertInstanceOf(StateSnapshot.class, snapshot.output());
            assertTrue(snapshot.streamingOutput().isEmpty());
        });
        assertEquals(List.of("prepared", "answer"), afterResume.get(afterResume.size() - 1).state().messages());
    }

    @Test
    void nonStreamingSubGraphOutputWrapsTheNodeOutput() throws Exception {
        final var outputs = run(parentOf(modelGraph((state, config) -> completedFuture(Map.of("messages", "answer"))).compile()),
                GraphInput.noArgs(), RunnableConfig.empty());

        final var subGraphOutputs = outputs.stream()
                .filter(output -> output instanceof SubGraphOutput<State>)
                .map(output -> (SubGraphOutput<State>) output)
                .toList();
        assertEquals(List.of(START, "model", END), subGraphOutputs.stream().map(NodeOutput::node).toList());
        subGraphOutputs.forEach(output -> {
            assertTrue(output.streamingOutput().isEmpty());
            assertEquals(output.node(), output.output().node());
            assertSame(output.state(), output.output().state());
        });
        assertEquals(List.of("answer"), outputs.get(outputs.size() - 1).state().messages());
    }

    @Test
    void streamingNodeOutsideSubGraphStillEmitsStreamingOutput() throws Exception {
        final var outputs = run(modelGraph(streamingModel()).compile(), GraphInput.noArgs(), RunnableConfig.empty());

        assertTrue(outputs.stream().noneMatch(output -> output instanceof SubGraphOutput));
        assertEquals(CHUNKS, outputs.stream()
                .filter(output -> output instanceof StreamingOutput<State>)
                .map(output -> ((StreamingOutput<State>) output).chunk())
                .toList());
        assertEquals(List.of("answer"), outputs.get(outputs.size() - 1).state().messages());
    }
}
