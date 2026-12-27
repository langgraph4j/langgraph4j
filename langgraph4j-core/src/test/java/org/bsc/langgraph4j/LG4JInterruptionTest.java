package org.bsc.langgraph4j;

import org.bsc.langgraph4j.action.Command;
import org.bsc.langgraph4j.checkpoint.BaseCheckpointSaver;
import org.bsc.langgraph4j.checkpoint.FileSystemSaver;
import org.bsc.langgraph4j.checkpoint.MemorySaver;
import org.bsc.langgraph4j.serializer.std.ObjectStreamStateSerializer;
import org.bsc.langgraph4j.utils.EdgeMappings;
import org.bsc.langgraph4j.utils.TryConsumer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static org.bsc.langgraph4j.StateGraph.END;
import static org.bsc.langgraph4j.StateGraph.START;
import static org.bsc.langgraph4j.action.AsyncCommandAction.command_async;
import static org.bsc.langgraph4j.action.AsyncEdgeAction.edge_async;
import static org.bsc.langgraph4j.utils.CollectionsUtils.lastOf;
import static org.junit.jupiter.api.Assertions.*;

public class LG4JInterruptionTest implements LG4JTestUtil{

    enum CheckpointSaverEnum {
        MEMORY,
        FILE_SYSTEM_BIN {
            @Override
            public FileSystemSaver saver() {
                return new FileSystemSaver(rootPath, new ObjectStreamStateSerializer<>(State::new));
            }
        }
        ;

        public BaseCheckpointSaver saver() {
            return new MemorySaver();
        };
    }

    static final Path rootPath = Paths.get( "target", "checkpoint" );

    @BeforeAll
    static void init() throws IOException {

        if( Files.exists(rootPath) ) {
            try(var stream = Files.list(rootPath)) {
                stream.filter( Files::isRegularFile )
                        .forEach(TryConsumer.Try(Files::delete));
            }
        }
    }

    @ParameterizedTest
    @EnumSource( CheckpointSaverEnum.class )
    void interruptAfterEdgeEvaluation( CheckpointSaverEnum saverEnum ) throws Exception {
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);

        var runnableConfig = RunnableConfig.empty();

        try {
            var workflow = new StateGraph<>( State.SCHEMA, stateSerializer)
                    .addNode("A", CustomNodeAction.of("A"))
                    .addNode("B", CustomNodeAction.of("B"))
                    .addNode("C", CustomNodeAction.of("C"))
                    .addNode("D", CustomNodeAction.of("D"))
                    .addConditionalEdges("B",
                            edge_async(state -> {
                                var message = state.lastMessage().orElse( END );
                                return message.equals("B") ? "D" : message ;
                            }),
                            EdgeMappings.builder()
                                    .to("A")
                                    .to( "C" )
                                    .to( "D" )
                                    .toEND()
                                    .build())
                    .addEdge( START, "A" )
                    .addEdge("A", "B")
                    .addEdge("C", END)
                    .addEdge("D", END)
                    .compile(CompileConfig.builder()
                            .checkpointSaver(saverEnum.saver())
                            .interruptAfter("B")
                            .build());

            var results = workflow.stream(GraphInput.noArgs(), runnableConfig)
                    .stream()
                    .peek(System.out::println)
                    .map(NodeOutput::node)
                    .toList();

            assertIterableEquals(List.of(
                    START,
                    "A",
                    "B"
            ), results);

            var generator  = workflow.stream(GraphInput.resume(), runnableConfig );

            results = generator.stream()
                    .peek(System.out::println)
                    .map(NodeOutput::node)
                    .toList();
            assertIterableEquals(List.of(
                    "D",
                    END
            ), results );

            final var result = GraphResult.from(generator);
            assertTrue(result.isCheckpointSaverTag());

            final var tag = result.asCheckpointSaverTag();
            assertNotNull(tag);

            final var checkpoint = tag.checkpoints().stream()
                    .filter( c -> Objects.equals(c.nodeId(),"B") )
                    .findFirst()
                    .orElseThrow()
                    .updateState(Map.of("messages", List.of("C")), workflow.stateGraph.schema());


            results = workflow.stream(GraphInput.resume(checkpoint), runnableConfig )
                .stream()
                .peek(System.out::println)
                .map(NodeOutput::node)
                .toList();
            assertIterableEquals(List.of(
                    "D",
                    END
            ), results);

        } catch (Exception e) {
            saverEnum.saver().releaseOnError(runnableConfig, e);
        }
    }

    @ParameterizedTest
    @EnumSource( CheckpointSaverEnum.class )
    void interruptAfterEdgeEvaluationWithOutputMapper( CheckpointSaverEnum saverEnum ) throws Exception {
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);

        var runnableConfig = RunnableConfig.builder().threadId("output-mapper").build();

        try {
            var workflow = new StateGraph<>( State.SCHEMA, stateSerializer)
                    .withOutputMapper( data -> {
                        final var lastMessage = lastOf((List<?>)data.get("messages"));

                        return lastMessage.map(message -> Map.<String,Object>of("messages", List.of(message)))
                                .orElseGet(Map::of);
                    })
                    .addNode("A", CustomNodeAction.of("A"))
                    .addNode("B", CustomNodeAction.of("B"))
                    .addNode("C", CustomNodeAction.of("C"))
                    .addNode("D", CustomNodeAction.of("D"))
                    .addConditionalEdges("B",
                            edge_async(state -> {
                                var message = state.lastMessage().orElse( END );
                                return message.equals("B") ? "D" : message ;
                            }),
                            EdgeMappings.builder()
                                    .to("A")
                                    .to( "C" )
                                    .to( "D" )
                                    .toEND()
                                    .build())
                    .addEdge( START, "A" )
                    .addEdge("A", "B")
                    .addEdge("C", END)
                    .addEdge("D", END)
                    .compile(CompileConfig.builder()
                            .checkpointSaver(saverEnum.saver())
                            .interruptAfter("B")
                            .build());

            var generator = workflow.stream(GraphInput.noArgs(), runnableConfig);

            generator.reduce( new ArrayList<String>(), (steps, output) -> {
                        steps.add(output.node());
                        return steps;
                    })
                    .thenAccept(steps -> {
                        assertIterableEquals(List.of(
                                START,
                                "A",
                                "B"
                        ), steps);
                    }).join();
            var result = GraphResult.from(generator);
            assertTrue(result.isInterruptionMetadata());
            assertEquals( List.of("A", "B"), result.<State>asInterruptionMetadata().state().messages() );

            generator = workflow.stream(GraphInput.resume(), runnableConfig );

            generator.reduce( new ArrayList<String>(), (steps, output) -> {
                        steps.add(output.node());
                        return steps;
                    })
                    .thenAccept(steps -> {
                        assertIterableEquals(List.of(
                                "D",
                                END
                        ), steps);
                    }).join();

            result = GraphResult.from(generator);
            assertTrue(result.isStateData());
            assertEquals( List.of("D"), result.<State>asState().messages() );

            final var tag = result.asCheckpointSaverTag();
            assertNotNull(tag);

            final var checkpoint = tag.checkpoints().stream()
                    .filter( c -> Objects.equals(c.nodeId(),"B") )
                    .findFirst()
                    .orElseThrow()
                    .updateState(Map.of("messages", List.of("C")), workflow.stateGraph.schema());

            generator = workflow.stream(GraphInput.resume(checkpoint), runnableConfig );

            generator.reduce( new ArrayList<String>(), (steps, output) -> {
                        steps.add(output.node());
                        return steps;
                    })
                    .thenAccept(steps -> {
                        assertIterableEquals(List.of(
                                "D",
                                END
                        ), steps);
                    }).join();
            result = GraphResult.from(generator);
            assertTrue(result.isStateData());
            assertEquals( List.of("D"), result.<State>asState().messages() );

        } catch (Exception e) {
            saverEnum.saver().releaseOnError(runnableConfig, e);
            fail(e);
        }
    }

    @ParameterizedTest
    @EnumSource( CheckpointSaverEnum.class )
    void interruptBeforeEdgeEvaluation( CheckpointSaverEnum saverEnum ) throws Exception {
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);

        var runnableConfig = RunnableConfig.empty();

        try {
            var workflow = new StateGraph<>( State.SCHEMA, stateSerializer)
                    .addNode("A", CustomNodeAction.of("A"))
                    .addNode("B", CustomNodeAction.of("B"))
                    .addNode("C", CustomNodeAction.of("C"))
                    .addConditionalEdges("B",
                            edge_async(state ->
                                    state.lastMessage().orElse(END)),
                            EdgeMappings.builder()
                                    .to("A")
                                    .to("C")
                                    .toEND()
                                    .build())
                    .addEdge(START, "A")
                    .addEdge("A", "B")
                    .addEdge("C", END)
                    .compile(CompileConfig.builder()
                            .checkpointSaver(saverEnum.saver())
                            .interruptAfter("B")
                            .interruptBeforeEdge(true)
                            .build());

            var results = workflow.stream(GraphInput.noArgs(), runnableConfig)
                    .stream()
                    .peek(System.out::println)
                    .map(NodeOutput::node)
                    .toList();

            assertIterableEquals(List.of(
                    START,
                    "A",
                    "B"
            ), results);

            // use GraphInput.resume(Map) instead
            // runnableConfig = workflow.updateState( runnableConfig, Map.of( "messages", "C"));
            results = workflow.stream(GraphInput.resume(Map.of("messages", "C")), runnableConfig)
                    .stream()
                    .peek(System.out::println)
                    .map(NodeOutput::node)
                    .toList();
            assertIterableEquals(List.of(
                    "C",
                    END
            ), results);
        }
        finally {
            saverEnum.saver().release(runnableConfig);
        }
    }


    @ParameterizedTest
    @CsvSource({"MEMORY, true", "MEMORY, false", "FILE_SYSTEM_BIN, true", "FILE_SYSTEM_BIN, false"})
    void resumeBeforeEdgeCanFinishTheGraph(CheckpointSaverEnum saverEnum, boolean releaseThread) throws Exception {
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);

        var saver = saverEnum.saver();
        var config = RunnableConfig.builder().threadId("resume-to-end").build();

        try {
            var workflow = new StateGraph<>(State.SCHEMA, stateSerializer)
                    .addNode("review", CustomNodeAction.of("review"))
                    .addNode("revise", CustomNodeAction.of("revise"))
                    .addEdge(START, "review")
                    .addConditionalEdges("review", command_async((state, runConfig) ->
                            state.lastMessage().filter("approve"::equals).isPresent()
                                    ? new Command(END, Map.of("messages", "accepted"))
                                    : new Command("revise")),
                            EdgeMappings.builder().to("revise").toEND().build())
                    .addEdge("revise", END)
                    .compile(CompileConfig.builder()
                            .checkpointSaver(saver)
                            .interruptAfter("review")
                            .interruptBeforeEdge(true)
                            .releaseThread(releaseThread)
                            .build());

            assertTrue(workflow.invokeSync(GraphInput.noArgs(), config).isInterruptionMetadata());
            var interrupted = workflow.getState(config);
            assertEquals(List.of("review"), interrupted.state().messages());

            var resumed = workflow.stream(GraphInput.resume(Map.of("messages", "approve")), config);
            var steps = resumed.reduce(new ArrayList<String>(), (nodes, output) -> {
                nodes.add(output.node());
                return nodes;
            }).join();
            assertEquals(List.of(END), steps);
            var result = GraphResult.from(resumed);
            var expectedMessages = List.of("review", "approve", "accepted");
            assertEquals(expectedMessages, result.<State>asState().messages());

            var checkpoints = releaseThread ? result.asCheckpointSaverTag().checkpoints() : saver.list(config);
            var completed = checkpoints.iterator().next();
            assertEquals(END, completed.nextNodeId());
            assertEquals(expectedMessages, completed.state().get("messages"));
            var savedInterruption = checkpoints.stream()
                    .filter(checkpoint -> checkpoint.id().equals(interrupted.checkpointId()))
                    .findFirst()
                    .orElseThrow();
            assertEquals(List.of("review"), savedInterruption.state().get("messages"));
        } finally {
            saver.release(config);
        }
    }

    @ParameterizedTest
    @EnumSource( CheckpointSaverEnum.class )
    void dynamicInterruption( CheckpointSaverEnum saverEnum ) throws Exception {
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);

        var workflow = new StateGraph<>( State.SCHEMA, stateSerializer)
                .addNode("A", CustomNodeAction.of("A"))
                .addNode("B", CustomNodeAction.of("B"))
                .addNode("C", CustomNodeAction.builder()
                                    .message("C")
                                    .interruptable()
                                    .build())
                .addEdge( START, "A" )
                .addEdge("A", "B")
                .addEdge("B", "C")
                .addEdge("C", END)
                .compile(CompileConfig.builder()
                        .checkpointSaver(saverEnum.saver())
                        .build());

        var runnableConfig = RunnableConfig.empty();

        var results = workflow.stream(GraphInput.noArgs(), runnableConfig)
                .stream()
                .peek(System.out::println)
                .map(NodeOutput::node)
                .toList();

        assertIterableEquals(List.of(
                START,
                "A",
                "B"
        ), results);

        results = workflow.stream( GraphInput.resume( Map.of(State.RESUME, true)), runnableConfig )
                .stream()
                .peek(System.out::println)
                .map(NodeOutput::node)
                .toList();
        assertIterableEquals(List.of(
                "C",
                END
        ), results );

    }

    @ParameterizedTest
    @EnumSource( CheckpointSaverEnum.class )
    void interruptWithException(  CheckpointSaverEnum saverEnum ) throws Exception {
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);

        var workflow = new StateGraph<>( State.SCHEMA, stateSerializer)
                .addNode("A", CustomNodeAction.of("A"))
                .addNode("B", CustomNodeAction.of("B"))
                .addNode("C", CustomNodeAction.builder()
                        .message("raise exception in node C")
                        .interruptWithException()
                        .build())
                .addEdge( START, "A" )
                .addEdge("A", "B")
                .addEdge("B", "C")
                .addEdge("C", END)
                .compile(CompileConfig.builder()
                        .checkpointSaver( saverEnum.saver() )
                        .build());

        var runnableConfig = RunnableConfig.empty();

        var results = workflow.stream(GraphInput.noArgs(), runnableConfig)
                .stream()
                .peek(System.out::println)
                .map(NodeOutput::node)
                .toList();

        assertIterableEquals(List.of(
                START,
                "A",
                "B"
        ), results);

        results = workflow.stream( GraphInput.resume( Map.of(State.RESUME, true)), runnableConfig )
                .stream()
                .peek(System.out::println)
                .map(NodeOutput::node)
                .toList();

        assertIterableEquals(List.of(
                "C",
                END
        ), results );

    }


    /**
     * refer to issue <a href="https://github.com/langgraph4j/langgraph4j/issues/343">#309<a></a>
     */
    @ParameterizedTest
    @EnumSource( CheckpointSaverEnum.class )
    void nodeOutputAfterStreaming( CheckpointSaverEnum saverEnum ) throws Exception {

        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);
        var workflow = new StateGraph<>( State.SCHEMA, stateSerializer)
                .addNode("A", CustomNodeAction.builder().message("A").streaming().build() )
                .addNode("B", CustomNodeAction.builder().message("B").build())
                .addEdge( START, "A" )
                .addEdge("A", "B")
                .addEdge("B", END)
                .compile(CompileConfig.builder()
                        .checkpointSaver(saverEnum.saver())
                        .interruptBefore("A", "B")
                        .build());

        var runnableConfig = RunnableConfig.empty();

        var results = workflow.stream(GraphInput.noArgs(), runnableConfig)
                .stream()
                .peek(System.out::println)
                .map(NodeOutput::node)
                .toList();

        assertIterableEquals(List.of(
                START
        ), results);

        results = workflow.stream(GraphInput.resume(), runnableConfig )
                .stream()
                .peek(System.out::println)
                .map(NodeOutput::node)
                .toList();
        assertIterableEquals(List.of(
                "A",
                "A",
                "A"
        ), results );

        results = workflow.stream(GraphInput.resume(), runnableConfig )
                .stream()
                .peek(System.out::println)
                .map(NodeOutput::node)
                .toList();
        assertIterableEquals(List.of(
                "B",
                END
        ), results );
    }

    @ParameterizedTest
    @EnumSource( CheckpointSaverEnum.class )
    void interruptAfterNodeRoutingToEndAppliesOutputMapperOnce(CheckpointSaverEnum saverEnum) throws Exception {
        var saver = saverEnum.saver();
        var config = RunnableConfig.builder().threadId("interrupt-after-to-end-output-mapper").build();
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);
        try {
            var workflow = new StateGraph<>(State.SCHEMA, stateSerializer)
                    .withOutputMapper(data -> Map.of("summary", "S(" + data.get("messages") + ")"))
                    .addNode("review", CustomNodeAction.of("review"))
                    .addEdge(START, "review")
                    .addEdge("review", END)
                    .compile(CompileConfig.builder()
                            .checkpointSaver(saver)
                            .interruptAfter("review")
                            .build());

            var input = GraphInput.args(Map.of("messages", "in"));
            assertTrue(workflow.invokeSync(input, config).isInterruptionMetadata());
            assertEquals(List.of("in", "review"), workflow.getState(config).state().messages());

            var result = workflow.invokeSync(GraphInput.resume(), config);
            assertTrue(result.isStateData());
            assertEquals("S([in, review])", result.<State>asState().data().get("summary"));
        } finally {
            saver.release(config);
        }
    }

    @ParameterizedTest
    @CsvSource({"MEMORY, true", "MEMORY, false", "FILE_SYSTEM_BIN, true", "FILE_SYSTEM_BIN, false"})
    void interruptAfterNodeRoutingToEndSavesResumeData(CheckpointSaverEnum saverEnum, boolean releaseThread) throws Exception {
        var saver = saverEnum.saver();
        var config = RunnableConfig.builder().threadId("interrupt-after-to-end-resume-data").build();
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);
        try {
            var workflow = new StateGraph<>(State.SCHEMA, stateSerializer)
                    .addNode("review", CustomNodeAction.of("review"))
                    .addEdge(START, "review")
                    .addEdge("review", END)
                    .compile(CompileConfig.builder()
                            .checkpointSaver(saver)
                            .interruptAfter("review")
                            .releaseThread(releaseThread)
                            .build());

            assertTrue(workflow.invokeSync(GraphInput.args(Map.of("messages", "in")), config).isInterruptionMetadata());

            var resumed = workflow.stream(GraphInput.resume(Map.of("messages", "edit")), config);
            resumed.forEach(output -> {});
            var result = GraphResult.from(resumed);
            var expectedMessages = List.of("in", "review", "edit");

            var checkpoints = releaseThread ? result.asCheckpointSaverTag().checkpoints() : saver.list(config);
            var completed = checkpoints.iterator().next();
            assertEquals(END, completed.nextNodeId());
            assertEquals(expectedMessages, completed.state().get("messages"));
            if (!releaseThread) {
                assertEquals(expectedMessages, result.<State>asState().messages());
                assertEquals(expectedMessages, workflow.getState(config).state().messages());
            }
        } finally {
            saver.release(config);
        }
    }

    @ParameterizedTest
    @EnumSource( CheckpointSaverEnum.class )
    void interruptAfterNodeRoutingToEnd(CheckpointSaverEnum saverEnum) throws Exception {
        var saver = saverEnum.saver();
        var config = RunnableConfig.builder().threadId("interrupt-after-to-end").build();
        final var stateSerializer = new ObjectStreamStateSerializer<>(State::new);
        try {
            var workflow = new StateGraph<>(State.SCHEMA, stateSerializer)
                    .addNode("review", CustomNodeAction.of("review"))
                    .addNode("revise", CustomNodeAction.of("revise"))
                    .addEdge(START, "review")
                    .addConditionalEdges("review",
                            edge_async(state -> state.messages().contains("approve") ? END : "revise"),
                            EdgeMappings.builder().to("revise").toEND().build())
                    .addEdge("revise", "review")
                    .compile(CompileConfig.builder()
                            .checkpointSaver(saver)
                            .interruptAfter("review")
                            .build());

            var generator = workflow.stream(GraphInput.args(Map.of("messages", "approve")), config);
            var steps = generator.reduce(new ArrayList<String>(), (nodes, output) -> {
                nodes.add(output.node());
                return nodes;
            }).join();
            assertEquals(List.of(START, "review"), steps);

            var result = GraphResult.from(generator);
            assertTrue(result.isInterruptionMetadata());
            assertEquals("review", result.asInterruptionMetadata().nodeId());

            var interrupted = workflow.getState(config);
            assertEquals(END, interrupted.nextNodeId());
            assertEquals(List.of("approve", "review"), interrupted.state().messages());

            generator = workflow.stream(GraphInput.resume(), config);
            steps = generator.reduce(new ArrayList<String>(), (nodes, output) -> {
                nodes.add(output.node());
                return nodes;
            }).join();
            assertEquals(List.of(END), steps);

            result = GraphResult.from(generator);
            assertTrue(result.isStateData());
            assertEquals(List.of("approve", "review"), result.<State>asState().messages());
        } finally {
            saver.release(config);
        }
    }


}

