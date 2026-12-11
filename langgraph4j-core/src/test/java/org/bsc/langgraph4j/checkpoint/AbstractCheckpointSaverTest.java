package org.bsc.langgraph4j.checkpoint;

import org.bsc.langgraph4j.*;
import org.bsc.langgraph4j.action.InterruptionMetadata;
import org.bsc.langgraph4j.serializer.StateSerializer;
import org.bsc.langgraph4j.state.AgentState;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.Date;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Stream;

import static org.bsc.langgraph4j.GraphDefinition.END;
import static org.bsc.langgraph4j.GraphDefinition.START;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assertions.assertFalse;

@TestInstance(TestInstance.Lifecycle.PER_CLASS)
public abstract class AbstractCheckpointSaverTest implements LG4JTestUtil, LG4JLoggable {

    protected abstract Stream<StateSerializer<State>> stateSerializers();
    /**
     * Build a checkpoint saver for the given state serializer.
     * This checkpoint saver must not drop table or delete data from the database, as it will be used in multiple tests.
     *
     * @param stateSerializer the state serializer to use for serializing the workflow state
     * @return a new instance of a checkpoint saver
     * @throws Exception if an error occurs while building the checkpoint saver
     */
    protected abstract BaseCheckpointSaver buildCheckpointSaver(StateSerializer<? extends AgentState> stateSerializer, @Nullable String threadId) throws Exception;

    @ParameterizedTest
    @MethodSource("stateSerializers")
    public final void testCheckpointWithInterruption(StateSerializer<State> stateSerializer) throws Exception {

        final var threadId = switch( stateSerializer.contentType() ){
            case "application/json" -> "json-thread-testCheckpointWithInterruption";
            default -> "binary-thread-testCheckpointWithInterruption";
        };

        final var agent1 = CustomNodeAction.of("agent_1");
        final var agent2 = CustomNodeAction.of("agent_2");

        final var graph = new StateGraph<>(State.SCHEMA, stateSerializer)
                .addNode("agent_1", agent1)
                .addNode("agent_2", agent2)
                .addEdge(START, "agent_1")
                .addEdge("agent_1", "agent_2")
                .addEdge("agent_2", END);

        var compileConfig = CompileConfig.builder()
                .interruptBefore("agent_2")
                .build();


        var runnableConfig = RunnableConfig.builder()
                .threadId(threadId)
                .build();

        { // STEP 1
            var saver = buildCheckpointSaver(stateSerializer, threadId);

            var workflow = graph.compile(CompileConfig.builder(compileConfig)
                    .checkpointSaver(saver)
                    .build());

            try {
                workflow.stream(GraphInput.noArgs(), runnableConfig).toCompletableFuture()
                        .thenApply(GraphResult::from)
                        .thenAccept(result -> {
                            assertTrue(result.isInterruptionMetadata());

                            final InterruptionMetadata<State> im = result.asInterruptionMetadata();

                            assertEquals(1, im.state().messages().size());

                            final var value = im.state().lastMessage();
                            assertTrue(value.isPresent());
                            assertEquals("agent_1", value.get());
                        })
                        .join();
            }
            catch (Exception e) {
                saver.releaseOnError(runnableConfig, e);
            }
        }

        { // STEP 2

            var saver = buildCheckpointSaver(stateSerializer, threadId);

            var workflow = graph.compile(CompileConfig.builder(compileConfig)
                    .checkpointSaver(saver)
                    .build());

            try {
                workflow.stream(GraphInput.resume(), runnableConfig).toCompletableFuture()
                        .thenApply(GraphResult::from)
                        .thenAccept(result -> {
                            assertTrue(result.isCheckpointSaverTag());

                            final var im = result.asCheckpointSaverTag()
                                    .checkpoints()
                                    .stream()
                                    .findFirst();
                            assertTrue(im.isPresent());

                            final var state = new State(im.get().state());
                            assertEquals(2, state.messages().size());

                            Optional<String> value = state.lastMinus(1);
                            assertTrue(value.isPresent());
                            assertEquals("agent_1", value.get());
                            value = state.lastMessage();
                            assertTrue(value.isPresent());
                            assertEquals("agent_2", value.get());
                        })
                        .join();
            }
            catch (Exception e) {
                saver.releaseOnError(runnableConfig, e);
                throw e;
            }
        }
    }

    @ParameterizedTest
    @MethodSource("stateSerializers")
    public void testCheckpointWithReleasedThread( StateSerializer stateSerializer ) throws Exception {

        final var saver = buildCheckpointSaver(stateSerializer, null);

        final var agent1 = CustomNodeAction.of("agent_1");

        var graph = new StateGraph<>(State.SCHEMA, State::new)
                .addNode("agent_1", agent1)
                .addEdge(START, "agent_1")
                .addEdge("agent_1", END);

        var compileConfig = CompileConfig.builder()
                .checkpointSaver(saver)
                .build();

        var runnableConfig = RunnableConfig.empty();

        var workflow = graph.compile(compileConfig);

        try {
            var result = workflow.invoke(GraphInput.args(Map.of("input", "test1")), runnableConfig);

            assertTrue(result.isPresent());
            assertTrue(workflow.getStateHistory(runnableConfig).isEmpty());
        }
        catch (Exception e) {
            saver.releaseOnError(runnableConfig, e);
            throw e;
        }
    }

    @ParameterizedTest
    @MethodSource("stateSerializers")
    public final void testCheckpointWithNotReleasedThread(StateSerializer<State> stateSerializer ) throws Exception  {


        final var threadId = switch( stateSerializer.contentType() ){
            case "application/json" -> "json-thread-testCheckpointWithNotReleasedThread";
            default -> "binary-thread-testCheckpointWithNotReleasedThread";
        };

        var saver = buildCheckpointSaver(stateSerializer, threadId);

        final var agent1 = CustomNodeAction.of("agent_1");

        var graph = new StateGraph<>(State.SCHEMA, stateSerializer)
                .addNode("agent_1", agent1)
                .addEdge(START, "agent_1")
                .addEdge("agent_1", END);

        var compileConfig = CompileConfig.builder()
                .checkpointSaver(saver)
                .releaseThread(false)
                .build();

        var runnableConfig = RunnableConfig.builder()
                .threadId(threadId)
                .build();

        var workflow = graph.compile(compileConfig);

        try {
            var result = workflow.invoke(GraphInput.args(Map.of("input", "test1")), runnableConfig);

            assertTrue(result.isPresent());

            var history = workflow.getStateHistory(runnableConfig);

            assertFalse(history.isEmpty());
            assertEquals(2, history.size());

            var lastSnapshot = workflow.lastStateOf(runnableConfig);

            assertTrue(lastSnapshot.isPresent());
            assertEquals("agent_1", lastSnapshot.get().node());
            assertEquals(END, lastSnapshot.get().nextNodeId());

            var updatedConfig = workflow.updateState(lastSnapshot.get().config(runnableConfig), Map.of("update", "update test"));

            var updatedSnapshot = workflow.stateOf(updatedConfig);
            assertTrue(updatedSnapshot.isPresent());
            assertEquals("agent_1", updatedSnapshot.get().node());
            assertTrue(updatedSnapshot.get().state().value("update").isPresent());
            assertEquals("update test", updatedSnapshot.get().state().value("update").get());
            assertEquals(END, updatedSnapshot.get().nextNodeId());

            saver = buildCheckpointSaver(stateSerializer, threadId);

            compileConfig = CompileConfig.builder()
                    .checkpointSaver(saver)
                    .releaseThread(false)
                    .build();

            workflow = graph.compile(compileConfig);

            history = workflow.getStateHistory(runnableConfig);

            assertFalse( history.isEmpty(), "State history should not be empty after reloading the workflow");
            assertEquals(2, history.size());

            updatedSnapshot = workflow.stateOf(updatedConfig);

            assertTrue(updatedSnapshot.isPresent());
            assertEquals("agent_1", updatedSnapshot.get().node());
            assertTrue(updatedSnapshot.get().state().value("update").isPresent());
            assertEquals("update test", updatedSnapshot.get().state().value("update").get());
            assertEquals(END, updatedSnapshot.get().nextNodeId());

            saver.release(runnableConfig);

            assertTrue(workflow.getStateHistory(runnableConfig).isEmpty());

        }
        catch (Exception e) {
            saver.releaseOnError(runnableConfig, e);
            throw e;
        }

    }

    /**
     * refer to issue <a href="https://github.com/langgraph4j/langgraph4j/issues/333">#333<a></a>
     */
    @ParameterizedTest
    @MethodSource("stateSerializers")
    public final void testIssue333( StateSerializer stateSerializer ) throws Exception {

        buildCheckpointSaver(stateSerializer, "idempotent-thread-1");

        buildCheckpointSaver(stateSerializer, "idempotent-thread-1");


    }

    @Test
    public final void testCheckpointSavedAtIsReadBackFromStorage() throws Exception {
        final var threadId = "thread-savedAtIsReadBackFromStorage";

        final var stateSerializer = stateSerializers().findFirst().get();

        final var saver = buildCheckpointSaver(stateSerializer, threadId);

        final var checkpoint = Checkpoint.builder()
                .state(Map.of("step", 1))
                .nodeId("node")
                .nextNodeId("next")
                .savedAt((Date)null)
                .build();

        final var config = RunnableConfig.builder()
                .threadId(threadId)
                .build();

        saver.put(config, checkpoint);

        final var retrievedCheckpoint = saver.get(config);

        assertTrue(retrievedCheckpoint.isPresent());
        assertNotNull(retrievedCheckpoint.get().savedAt(),
                "the 'saved at'  must be read back into the checkpoint");
    }
}
