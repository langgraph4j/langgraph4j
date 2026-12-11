package org.bsc.langgraph4j.hook;

import org.bsc.langgraph4j.*;
import org.bsc.langgraph4j.action.AsyncCommandAction;
import org.bsc.langgraph4j.action.AsyncNodeActionWithConfig;
import org.bsc.langgraph4j.action.Command;
import org.bsc.langgraph4j.node.Node;
import org.bsc.langgraph4j.prebuilt.MessagesState;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.state.AgentStateFactory;
import org.bsc.langgraph4j.state.Channel;
import org.bsc.langgraph4j.state.Channels;
import org.bsc.langgraph4j.state.Reducer;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import static java.util.concurrent.CompletableFuture.completedFuture;
import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.utils.CollectionsUtils.mergeMap;
import static org.junit.jupiter.api.Assertions.*;

public class HookTest implements LG4JLoggable {


    static class State extends MessagesState<String> {

        public State(Map<String, Object> initData) {
            super(initData);
        }

        public Optional<Integer> nodeAfterCalls() {
            return value(NestedNodeHook.AFTER_CALL_ATTRIBUTE);
        }

        public Optional<Map<String, List<String>>> nodeHooks() {
            return this.value( NestedNodeHook.HOOKS_ATTRIBUTE );
        }

        public Optional<Integer> edgeAfterCalls() {
            return value(NestedEdgeHook.AFTER_CALL_ATTRIBUTE);
        }

        public Optional<Map<String, List<String>>> edgeHooks() {
            return this.value( NestedEdgeHook.HOOKS_ATTRIBUTE );
        }
    }

    static class SumValueChannel implements Channel<Integer> {

        @Override
        public Optional<Reducer<Integer>> getReducer() {
            return Optional.of(Integer::sum);
        }

        @Override
        public Optional<Supplier<Integer>> getDefault() {
            return Optional.of(() -> 0);
        }
    }

    static class NodeActionBuilder {
        String nodeId;

        public NodeActionBuilder nodeId(String nodeId ) {
            this.nodeId = nodeId;
            return this;
        }

        public Node.ActionFactory<State> build() {
            assertNotNull( nodeId );
            return ( CompileConfig compileConfig ) ->

                    (state,config) -> {

                        assertEquals(nodeId, config.nodeId());

                        return completedFuture( Map.of("messages", nodeId ));

                    };

        }

        public AsyncNodeActionWithConfig<State> buildAction(CompileConfig config ) throws GraphStateException {
            return build().apply(config);
        }

        static NodeActionBuilder of() {
            return new NodeActionBuilder();
        }

    }

    static class EdgeActionBuilder {
        String sourceId;
        String target;

        public EdgeActionBuilder sourceId(String nodeId ) {
            this.sourceId = nodeId;
            return this;
        }

        public EdgeActionBuilder target( String target ) {
            this.target = target;
            return this;
        }

        public AsyncCommandAction<State> build() {
            assertNotNull(sourceId, "nodeId cannot be null" );
            assertNotNull( target, "nodeId cannot be null" );
            return (state,config) ->
                    completedFuture(new Command( target ));

        }

        static EdgeActionBuilder of() {
            return new EdgeActionBuilder();
        }

    }

    AgentStateFactory<State> stateFactory() {
        return State::new;
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testNodeHooks() throws Exception {
        final Map<String, Channel<?>> schema = mergeMap( MessagesState.SCHEMA,
                Map.of( NestedNodeHook.HOOKS_ATTRIBUTE, new RegisterHookChannel(),
                        NestedNodeHook.AFTER_CALL_ATTRIBUTE, new SumValueChannel() ));

        final var sourceId = "node_1";

        var action = NodeActionBuilder.of().nodeId("node_1").buildAction(CompileConfig.builder().build());

        var hook1 = NestedNodeHook.<State>of("level1");
        var hook2 = NestedNodeHook.<State>of("level2");
        
        var state = stateFactory().apply(Map.of());

        final var nodeId = "node_1";
        var config = RunnableConfig.builder().putMetadata(RunnableConfig.NODE_ID, nodeId).build();

        var hooks = new NodeHooks<State>();

        hooks.beforeCalls.add( hook1.applyBeforeHook(  schema) );
        hooks.beforeCalls.add( hook2.applyBeforeHook(  schema) );
        hooks.wrapCalls.add( hook1.applyWrapHook() );
        hooks.wrapCalls.add( hook2.applyWrapHook() );
        hooks.afterCalls.add( hook1.applyAfterHook( schema ) );
        hooks.afterCalls.add( hook2.applyAfterHook( schema ) );

        final var beforeCallResultState = hooks.beforeCalls.apply( nodeId, state, config, State::new, schema  ).join();

        assertNotNull( beforeCallResultState );
        final var beforeCallResult = beforeCallResultState.data();

        assertEquals( 1, beforeCallResult.size() );
        assertTrue( beforeCallResult.containsKey(NestedNodeHook.HOOKS_ATTRIBUTE));
        var hooksValue = beforeCallResult.get(NestedNodeHook.HOOKS_ATTRIBUTE);
        assertInstanceOf( Map.class,  hooksValue );
        var hooksValueMap = (Map<String,Object>)beforeCallResult.get(NestedNodeHook.HOOKS_ATTRIBUTE);
        assertTrue( hooksValueMap.containsKey(nodeId));
        assertIterableEquals( List.of( "level2", "level1"),  (Iterable<?>) hooksValueMap.get(nodeId) );

        var afterCallResult = hooks.afterCalls.apply( nodeId, state, config, Map.of() ).join();
        assertFalse( afterCallResult.isEmpty() );
        assertTrue( afterCallResult.containsKey(NestedNodeHook.AFTER_CALL_ATTRIBUTE) );
        assertInstanceOf( Integer.class, afterCallResult.get(NestedNodeHook.AFTER_CALL_ATTRIBUTE) );
        assertEquals( 2, afterCallResult.get(NestedNodeHook.AFTER_CALL_ATTRIBUTE) );

        var wrapCallResult = hooks.wrapCalls.apply( nodeId, state, config, action ).join();

        assertFalse( wrapCallResult.isEmpty() );
        assertEquals( 2, wrapCallResult.size() );
        assertTrue( wrapCallResult.containsKey("messages"));
        assertTrue( wrapCallResult.containsKey(NestedNodeHook.HOOKS_ATTRIBUTE));
        hooksValue = beforeCallResult.get(NestedNodeHook.HOOKS_ATTRIBUTE);
        assertInstanceOf( Map.class,  hooksValue );
        hooksValueMap = (Map<String,Object>)beforeCallResult.get(NestedNodeHook.HOOKS_ATTRIBUTE);
        assertTrue( hooksValueMap.containsKey(nodeId));
        assertIterableEquals( List.of( "level2", "level1"),  (Iterable<?>) hooksValueMap.get(nodeId) );
    }

    @Test
    @SuppressWarnings("unchecked")
    public void testEdgeHooks() throws Exception {
        final Map<String, Channel<?>> schema = mergeMap( MessagesState.SCHEMA,
                Map.of( NestedEdgeHook.HOOKS_ATTRIBUTE, new RegisterHookChannel(),
                        NestedEdgeHook.AFTER_CALL_ATTRIBUTE, new SumValueChannel() ));

        final var sourceId = "node_1";

        var action = EdgeActionBuilder.of()
                        .sourceId(sourceId)
                        .target( StateGraph.END)
                        .build();

        var hook1 = NestedEdgeHook.<State>of("level1");
        var hook2 = NestedEdgeHook.<State>of("level2");

        var state = stateFactory().apply(Map.of());

        var config = RunnableConfig.empty();

        var hooks = new EdgeHooks<State>();

        hooks.beforeCalls.add( hook1.applyBeforeHook() );
        hooks.beforeCalls.add( hook2.applyBeforeHook() );
        hooks.wrapCalls.add( hook1.applyWrapHook() );
        hooks.wrapCalls.add( hook2.applyWrapHook() );
        hooks.afterCalls.add( hook1.applyAfterHook( schema ) );
        hooks.afterCalls.add( hook2.applyAfterHook( schema ) );

        final var beforeCallResultState = hooks.beforeCalls.apply( sourceId, state, config, State::new, schema  ).join();

        assertNotNull( beforeCallResultState );

        final var beforeCallResult = beforeCallResultState.data();

        assertEquals( 1, beforeCallResult.size() );
        assertTrue( beforeCallResult.containsKey(NestedEdgeHook.HOOKS_ATTRIBUTE));
        var hooksValue = beforeCallResult.get(NestedEdgeHook.HOOKS_ATTRIBUTE);
        assertInstanceOf( Map.class,  hooksValue );
        var hooksValueMap = (Map<String,Object>)beforeCallResult.get(NestedEdgeHook.HOOKS_ATTRIBUTE);
        assertTrue( hooksValueMap.containsKey(sourceId));
        assertIterableEquals( List.of( "level2", "level1"),  (Iterable<?>) hooksValueMap.get(sourceId) );

        var afterCallResult = hooks.afterCalls.apply( sourceId, state, config, new Command( StateGraph.END )).join();
        assertFalse( afterCallResult.update().isEmpty() );
        assertTrue( afterCallResult.update().containsKey(NestedEdgeHook.AFTER_CALL_ATTRIBUTE) );
        assertInstanceOf( Integer.class, afterCallResult.update().get(NestedEdgeHook.AFTER_CALL_ATTRIBUTE) );
        assertEquals( 2, afterCallResult.update().get(NestedEdgeHook.AFTER_CALL_ATTRIBUTE) );

        var wrapCallResult = hooks.wrapCalls.apply( sourceId, state, config, action ).join();

        assertFalse( wrapCallResult.update().isEmpty() );
        assertEquals( 1, wrapCallResult.update().size() );
        assertTrue( wrapCallResult.update().containsKey(NestedEdgeHook.HOOKS_ATTRIBUTE));
        hooksValue = beforeCallResult.get(NestedEdgeHook.HOOKS_ATTRIBUTE);
        assertInstanceOf( Map.class,  hooksValue );
        hooksValueMap = (Map<String,Object>)beforeCallResult.get(NestedEdgeHook.HOOKS_ATTRIBUTE);
        assertTrue( hooksValueMap.containsKey("node_1"));
        assertIterableEquals( List.of( "level2", "level1"),  (Iterable<?>) hooksValueMap.get("node_1") );
    }

    @Test
    public void testEdgeBeforeCallHookDoesNotDuplicateExistingChannels() {
        final Map<String, Channel<?>> schema = mergeMap( MessagesState.SCHEMA,
                Map.of( NestedEdgeHook.AFTER_CALL_ATTRIBUTE, new SumValueChannel(),
                        "events", Channels.appenderWithDuplicate(ArrayList::new) ));

        var state = stateFactory().apply(Map.of(
                MessagesState.MESSAGES, new ArrayList<>(List.of("m1")),
                "events", new ArrayList<>(List.of("e1")),
                NestedEdgeHook.AFTER_CALL_ATTRIBUTE, 5
        ));

        var hooks = new EdgeHooks<State>();
        hooks.beforeCalls.add((sourceId, s, cfg) ->
                completedFuture(new Command(Map.of("tag", "audited"))));

        var resultState = hooks.beforeCalls.apply("node_1", state, RunnableConfig.empty(), State::new, schema).join();

        assertIterableEquals(List.of("m1"), resultState.messages());
        assertIterableEquals(List.of("e1"), resultState.<List<String>>value("events").orElseThrow());
        assertEquals(Optional.of(5), resultState.edgeAfterCalls());
        assertEquals(Optional.of("audited"), resultState.value("tag"));
    }

    @Test
    public void testEdgeBeforeCallHooksApplyReducersOnceInLifoOrder() {
        final Map<String, Channel<?>> schema = mergeMap( MessagesState.SCHEMA,
                Map.of( NestedEdgeHook.AFTER_CALL_ATTRIBUTE, new SumValueChannel() ));

        var state = stateFactory().apply(Map.of(
                MessagesState.MESSAGES, new ArrayList<>(List.of("init")),
                NestedEdgeHook.AFTER_CALL_ATTRIBUTE, 5
        ));

        var hooks = new EdgeHooks<State>();
        hooks.beforeCalls.add((sourceId, s, cfg) ->
                completedFuture(new Command(Map.of(
                        MessagesState.MESSAGES, "h1",
                        NestedEdgeHook.AFTER_CALL_ATTRIBUTE, 2
                ))));
        hooks.beforeCalls.add((sourceId, s, cfg) ->
                completedFuture(new Command(Map.of(
                        MessagesState.MESSAGES, "h2",
                        NestedEdgeHook.AFTER_CALL_ATTRIBUTE, 1
                ))));

        var resultState = hooks.beforeCalls.apply("node_1", state, RunnableConfig.empty(), State::new, schema).join();

        assertIterableEquals(List.of("init", "h2", "h1"), resultState.messages());
        assertEquals(Optional.of(8), resultState.edgeAfterCalls());
    }

    @Test
    public void testEdgeBeforeCallHookHonorsRemovalAndResetMarkers() {
        var state = stateFactory().apply(Map.of(
                MessagesState.MESSAGES, new ArrayList<>(List.of("old")),
                "temp", "ephemeral"
        ));

        var hooks = new EdgeHooks<State>();
        hooks.beforeCalls.add((sourceId, s, cfg) ->
                completedFuture(new Command(Map.of(
                        "temp", AgentState.MARK_FOR_REMOVAL,
                        MessagesState.MESSAGES, AgentState.MARK_FOR_RESET
                ))));

        var resultState = hooks.beforeCalls.apply("node_1", state, RunnableConfig.empty(), State::new, MessagesState.SCHEMA).join();

        assertFalse(resultState.data().containsKey("temp"));
        assertIterableEquals(List.of(), resultState.messages());
    }

    @Test
    public void testCompiledGraphConditionalEdgeSeesSingleAppliedBeforeCallHookState() throws Exception {
        final Map<String, Channel<?>> schema = mergeMap( MessagesState.SCHEMA,
                Map.of( NestedEdgeHook.AFTER_CALL_ATTRIBUTE, new SumValueChannel() ));

        var workflow = new StateGraph<>(schema, State::new)
                .addNode("step1", (state, config) -> completedFuture(Map.of(
                        MessagesState.MESSAGES, "from-step1",
                        NestedEdgeHook.AFTER_CALL_ATTRIBUTE, 5
                )))
                .addNode("ok", (state, config) -> completedFuture(Map.of("route", "ok")))
                .addNode("corrupted", (state, config) -> completedFuture(Map.of("route", "corrupted")))
                .addEdge(START, "step1")
                .addBeforeCallEdgeHook("step1", (sourceId, state, config) -> completedFuture(new Command(Map.of(
                        NestedEdgeHook.AFTER_CALL_ATTRIBUTE, 1,
                        "tag", "checked"
                ))))
                .addConditionalEdges("step1",
                        state -> {
                            boolean valid = List.of("from-step1").equals(state.messages())
                                    && state.edgeAfterCalls().equals(Optional.of(6))
                                    && state.value("tag").equals(Optional.of("checked"));
                            return completedFuture(valid ? "ok" : "corrupted");
                        },
                        Map.of("ok", "ok", "corrupted", "corrupted"))
                .addEdge("ok", END)
                .addEdge("corrupted", END)
                .compile();

        var finalState = workflow.invoke(GraphInput.noArgs(), RunnableConfig.empty()).orElseThrow();

        assertEquals(Optional.of("ok"), finalState.value("route"));
    }

}
