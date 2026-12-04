package org.bsc.langgraph4j;

import org.bsc.async.AsyncGenerator;
import org.bsc.async.v5.AsyncGeneratorFlow;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.node.ParallelNode;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;
import org.bsc.langgraph4j.streaming.StreamingOutput;
import org.bsc.langgraph4j.utils.TryConsumer;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncNodeAction.node_async;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * Regression tests for streaming branches inside a {@link ParallelNode}.
 *
 * <p>A streaming branch (e.g. a node returning a {@code StreamingChatGenerator})
 * emits chunk outputs whose state is the branch's <em>starting</em> state, plus a
 * final result value (the {@code Data.done(...)} payload, e.g. the
 * {@code mapResult} output). {@code ParallelNode} used to merge every chunk's
 * full state snapshot into the branch result, turning it into a full-state map
 * that {@code apply()} then merged <em>as a delta</em>. That caused two defects:
 *
 * <ul>
 *   <li>sibling branches' writes were reverted to the parent values whenever the
 *       streaming branch was merged after them (order-dependent clobbering);</li>
 *   <li>with an allow-duplicates appender channel, the pre-existing list content
 *       was appended again (duplication).</li>
 * </ul>
 *
 * <p>The serial path ({@code CompiledGraph.embedGenerator}) only merges the
 * generator's final result value; the parallel path now does the same.
 */
public class ParallelStreamingBranchTest {

    static class State extends AgentState {
        static final Map<String, Channel<?>> SCHEMA = Map.of(
                "a", Channels.base(() -> ""),
                "b", Channels.base(() -> ""));
        State(Map<String, Object> initData) { super(initData); }
    }

    static class AppenderState extends AgentState {
        static final Map<String, Channel<?>> SCHEMA = Map.of(
                "messages", Channels.appenderWithDuplicate(ArrayList::new));
        AppenderState(Map<String, Object> initData) { super(initData); }
    }

    /** A streaming node action like StreamingChatGenerator: chunks carry the starting state,
     * the business update is only in the final result value. */
    private static <S extends AgentState> AsyncNodeActionWithConfig<S> streamingAction(String key, Object value) {
        return (state, config) -> {
            final var generator = AsyncGeneratorFlow.<NodeOutput<S>>create(TryConsumer.Try($1 -> {
                for (String chunk : List.of("chunk-1", "chunk-2")) {
                    $1.dispatchSync(AsyncGenerator.Data.of(new StreamingOutput<>(chunk, "streaming", state, null)));
                }
                $1.dispatchSync(AsyncGenerator.Data.done(Map.of(key, value)));
            }));
            return completedFuture(Map.of("content", generator));
        };
    }

    private static <S extends AgentState> AsyncNodeActionWithConfig<S> parallelAction(
            ParallelNode<S> parallelNode) throws Exception {
        return parallelNode.actionFactory().apply(CompileConfig.builder().build());
    }

    @Test
    void streamingBranchDoesNotClobberSiblingBranchWrites() throws Exception {
        AsyncNodeActionWithConfig<State> normalAction =
                (state, config) -> completedFuture(Map.of("a", "from-a"));

        var actions = List.<AsyncNodeActionWithConfig<State>>of(
                normalAction,
                streamingAction("b", "from-stream"));

        var result = parallelAction(new ParallelNode<>("p", actions, State.SCHEMA))
                .apply(new State(Map.of("a", "orig-a", "b", "orig-b")),
                        RunnableConfig.builder().build())
                .join();

        assertEquals("from-a", result.get("a"), "sibling branch write must survive the streaming branch merge");
        assertEquals("from-stream", result.get("b"), "streaming branch final result must be applied");
    }

    @Test
    void streamingBranchDoesNotClobberSiblingBranchWritesReversedOrder() throws Exception {
        AsyncNodeActionWithConfig<State> normalAction =
                (state, config) -> completedFuture(Map.of("a", "from-a"));

        // streaming branch first: must still not clobber, and its own update must survive
        var actions = List.<AsyncNodeActionWithConfig<State>>of(
                streamingAction("b", "from-stream"),
                normalAction);

        var result = parallelAction(new ParallelNode<>("p", actions, State.SCHEMA))
                .apply(new State(Map.of("a", "orig-a", "b", "orig-b")),
                        RunnableConfig.builder().build())
                .join();

        assertEquals("from-a", result.get("a"));
        assertEquals("from-stream", result.get("b"));
    }

    @Test
    void streamingBranchDoesNotDuplicateAppenderContent() throws Exception {
        var actions = List.<AsyncNodeActionWithConfig<AppenderState>>of(
                streamingAction("messages", "ai-msg"));

        var result = parallelAction(new ParallelNode<>("p", actions, AppenderState.SCHEMA))
                .apply(new AppenderState(Map.of("messages", new ArrayList<>(List.of("m0")))),
                        RunnableConfig.builder().build())
                .join();

        assertEquals(List.of("m0", "ai-msg"), result.get("messages"),
                "appender content must be applied exactly once");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nodeOutputProgressRetainsPartialStateBesideGenerator(boolean useSubtype) throws Exception {
        AsyncNodeActionWithConfig<State> stream = (state, config) -> {
            var generator = new AsyncGenerator.Base<NodeOutput<State>>() {
                private boolean emitted;

                @Override
                public Data<NodeOutput<State>> next() {
                    if (!emitted) {
                        emitted = true;
                        NodeOutput<State> output = useSubtype
                                ? new StreamingOutput<>("chunk", "stream", state, null)
                                : NodeOutput.of("stream", state);
                        return Data.of(output);
                    }
                    return Data.done(Map.of("b", "from-stream"));
                }
            };
            return completedFuture(Map.of("a", "from-partial-state", "content", generator));
        };

        var result = parallelAction(new ParallelNode<>("p", List.of(stream), State.SCHEMA))
                .apply(new State(Map.of("a", "orig-a", "b", "orig-b")), RunnableConfig.empty())
                .join();

        assertEquals("from-partial-state", result.get("a"),
                "progress output must not discard the branch's accompanying partial state");
        assertEquals("from-stream", result.get("b"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void streamingBranchEndToEnd(boolean useGeneratorFlow) throws Exception {
        AsyncNodeActionWithConfig<State> stream = useGeneratorFlow
                ? streamingAction("b", "from-stream")
                : (state, config) -> {
                    var chunks = List.of("chunk-1", "chunk-2").iterator();
                    var generator = new AsyncGenerator.Base<NodeOutput<State>>() {
                        @Override
                        public Data<NodeOutput<State>> next() {
                            if (chunks.hasNext()) {
                                return Data.of(new StreamingOutput<>(chunks.next(), "stream", state, null));
                            }
                            return Data.done(Map.of("b", "from-stream"));
                        }
                    };
                    return completedFuture(Map.of("content", generator));
                };
        var app = new StateGraph<>(State.SCHEMA, State::new)
                .addNode("init", node_async(state -> Map.of("a", "orig-a", "b", "orig-b")))
                .addNode("normal", node_async(state -> Map.of("a", "from-a")))
                .addNode("stream", stream)
                .addNode("join", node_async(state -> Map.of()))
                .addEdge(START, "init")
                .addEdge("init", "normal")
                .addEdge("init", "stream")
                .addEdge("normal", "join")
                .addEdge("stream", "join")
                .addEdge("join", END)
                .compile();

        var result = app.invoke(GraphInput.noArgs(), RunnableConfig.empty()).orElseThrow();

        assertEquals("from-a", result.<String>value("a").orElseThrow());
        assertEquals("from-stream", result.<String>value("b").orElseThrow());
    }

    /** A streaming node action that also removes {@code removedKey}: a {@code null} value marks it for removal. */
    private static AsyncNodeActionWithConfig<State> streamingActionRemoving(String removedKey, String key, Object value) {
        return (state, config) -> {
            final var generator = AsyncGeneratorFlow.<NodeOutput<State>>create(TryConsumer.Try($1 -> {
                $1.dispatchSync(AsyncGenerator.Data.of(new StreamingOutput<>("chunk-1", "stream", state, null)));
                $1.dispatchSync(AsyncGenerator.Data.done(Map.of(key, value)));
            }));
            final var partialState = new HashMap<String, Object>();
            partialState.put("content", generator);
            partialState.put(removedKey, null);
            return completedFuture(partialState);
        };
    }

    @Test
    void nullValueBesideGeneratorInParallelBranchMatchesSerialNode() throws Exception {
        var serial = new StateGraph<>(State.SCHEMA, State::new)
                .addNode("init", node_async(state -> Map.of("a", "orig-a", "b", "orig-b")))
                .addNode("stream", streamingActionRemoving("a", "b", "from-stream"))
                .addEdge(START, "init")
                .addEdge("init", "stream")
                .addEdge("stream", END)
                .compile();
        var parallel = new StateGraph<>(State.SCHEMA, State::new)
                .addNode("init", node_async(state -> Map.of("a", "orig-a", "b", "orig-b")))
                .addNode("other", node_async(state -> Map.of()))
                .addNode("stream", streamingActionRemoving("a", "b", "from-stream"))
                .addNode("join", node_async(state -> Map.of()))
                .addEdge(START, "init")
                .addEdge("init", "other")
                .addEdge("init", "stream")
                .addEdge("other", "join")
                .addEdge("stream", "join")
                .addEdge("join", END)
                .compile();

        var serialResult = serial.invoke(GraphInput.noArgs(), RunnableConfig.empty()).orElseThrow();
        var parallelResult = parallel.invoke(GraphInput.noArgs(), RunnableConfig.empty()).orElseThrow();

        assertEquals("from-stream", parallelResult.<String>value("b").orElseThrow());
        // the removed key is back to its channel default on both paths
        assertNotEquals(Optional.of("orig-a"), serialResult.value("a"));
        assertEquals(serialResult.value("a"), parallelResult.value("a"));
    }

    static Stream<Arguments> markers() {
        return Stream.of(
                Arguments.of("MARK_FOR_REMOVAL", AgentState.MARK_FOR_REMOVAL),
                Arguments.of("MARK_FOR_RESET", AgentState.MARK_FOR_RESET),
                Arguments.of("null", null));
    }

    /** A parallel branch that returns {@code marker} for {@code key}, next to a generator or not. */
    private static Map<String, Object> runParallelBranchMarking(String key, Object marker, boolean streaming) throws Exception {
        final AsyncNodeActionWithConfig<AppenderState> branch = (state, config) -> {
            final var partialState = new HashMap<String, Object>();
            if (streaming) {
                partialState.put("content", AsyncGeneratorFlow.<NodeOutput<AppenderState>>create(TryConsumer.Try($1 -> {
                    $1.dispatchSync(AsyncGenerator.Data.of(new StreamingOutput<>("chunk-1", "branch", state, null)));
                    $1.dispatchSync(AsyncGenerator.Data.done(Map.of("answer", "42")));
                })));
            } else {
                partialState.put("answer", "42");
            }
            partialState.put(key, marker);
            return completedFuture(partialState);
        };
        return new StateGraph<>(AppenderState.SCHEMA, AppenderState::new)
                .addNode("init", node_async(state -> Map.of("draft", "first draft", "messages", "hello")))
                .addNode("other", node_async(state -> Map.of()))
                .addNode("branch", branch)
                .addNode("join", node_async(state -> Map.of()))
                .addEdge(START, "init")
                .addEdge("init", "other")
                .addEdge("init", "branch")
                .addEdge("other", "join")
                .addEdge("branch", "join")
                .addEdge("join", END)
                .compile()
                .invoke(GraphInput.noArgs(), RunnableConfig.empty())
                .orElseThrow()
                .data();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("markers")
    void markerBesideGeneratorInParallelBranchMatchesPlainBranch(String name, Object marker) throws Exception {
        final var draft = runParallelBranchMarking("draft", marker, true);
        assertFalse(draft.containsKey("draft"));
        assertEquals("42", draft.get("answer"));
        assertEquals(runParallelBranchMarking("draft", marker, false), draft);

        final var messages = runParallelBranchMarking("messages", marker, true);
        // removed, or reset to the channel's default
        assertEquals(marker == AgentState.MARK_FOR_REMOVAL ? null : List.of(), messages.get("messages"));
        assertEquals(runParallelBranchMarking("messages", marker, false), messages);
    }
}
