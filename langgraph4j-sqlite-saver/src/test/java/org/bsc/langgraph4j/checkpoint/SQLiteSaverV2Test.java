package org.bsc.langgraph4j.checkpoint;

import org.bsc.langgraph4j.RunnableConfig;
import org.bsc.langgraph4j.serializer.StateSerializer;
import org.bsc.langgraph4j.serializer.plain_text.jackson.JacksonStateSerializer;
import org.bsc.langgraph4j.serializer.std.ObjectStreamStateSerializer;
import org.bsc.langgraph4j.state.AgentState;
import org.bsc.langgraph4j.utils.SqlResource;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.sqlite.SQLiteDataSource;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

public class SQLiteSaverV2Test extends AbstractCheckpointSaverTest {

    @TempDir
    static Path tempDir;

    static SQLiteDataSource ds;

    @Override
    protected Stream<StateSerializer<State>> stateSerializers() {
        return Stream.of(
                new JacksonStateSerializer<>(State::new),
                new ObjectStreamStateSerializer<>(State::new)
        );
    }

    @BeforeAll
    static void setUp() {
        log.info("tempDir: {}", tempDir);

        tempDir = Path.of( "target");

        ds = new SQLiteDataSource();
        ds.setUrl("jdbc:sqlite:".concat(tempDir.resolve("SQLiteSaverV2Test.db").toString()));
    }

    static SQLiteSaverV2.Builder buildSQLiteSaverWithExistingDS() {
        return SQLiteSaverV2.builder()
                .datasource(ds);
    }

    @Override
    protected BaseCheckpointSaver buildCheckpointSaver(StateSerializer<? extends AgentState> stateSerializer, @Nullable String threadId) throws Exception {
        return buildSQLiteSaverWithExistingDS()
                .stateSerializer(stateSerializer)
                .createTables(true)
                .build();
    }


    @Test
    void testLoadCommandsFromResource() throws Exception {

        var sqlCommandResource = SqlResource.Commands.load("db/v2.0__commands.sql");

        String cmd = sqlCommandResource.get("sqlDropTables");

        assertNotNull(cmd);
        assertEquals("""
                        DROP TABLE IF EXISTS LG4JCheckpoint;
                        DROP TABLE IF EXISTS LG4JThread;
                        DROP TABLE IF EXISTS LG4JThreadTag;

                        """,cmd);

        cmd = sqlCommandResource.get("sqlReleaseThread_insertTag");

        assertNotNull(cmd);
        assertEquals("""
                INSERT INTO LG4JThreadTag (
                    thread_id,
                    thread_name,
                    released_version,
                    parent_thread_id,
                    is_released,
                    is_error,
                    message,
                    created_at
                )
                SELECT
                    t.thread_id,
                    t.thread_name,
                    COALESCE(
                        (
                            SELECT MAX(tag.released_version)
                            FROM LG4JThreadTag AS tag
                            WHERE tag.thread_name = t.thread_name
                        ),
                        0
                    ) + 1,
                    t.parent_thread_id,
                    1,
                    ?,
                    ?,
                    t.created_at
                FROM LG4JThread AS t
                WHERE t.thread_name = ?
                RETURNING thread_id;
                
                """,cmd);

    }

    @Test
    void lastTagLoadsOnlyTheLatestReleaseForTheThread(@TempDir Path directory) throws Exception {
        var saver = SQLiteSaverV2.builder()
                .databasePath(directory.resolve("releases.db").toString())
                .stateSerializer(new ObjectStreamStateSerializer<>(AgentState::new))
                .createTables(true)
                .build();
        var config = RunnableConfig.builder().threadId("support").build();
        var other = RunnableConfig.builder().threadId("other").build();

        assertTrue(saver.lastTag(config).isEmpty());
        for (int version = 1; version <= 2; version++) {
            saver.put(config, Checkpoint.builder().nodeId("start").nextNodeId("answer")
                    .state(Map.of("turn", version)).build());
            saver.put(config, Checkpoint.builder().nodeId("answer").nextNodeId("end")
                    .state(Map.of("turn", version)).build());
            saver.release(config);
        }
        saver.put(other, Checkpoint.builder().nodeId("answer").nextNodeId("end")
                .state(Map.of("turn", 3)).build());
        saver.release(other);

        var latest = saver.lastTag(config).orElseThrow();
        assertEquals(2, latest.version().orElseThrow());
        assertEquals(2, latest.checkpoints().size());
        latest.checkpoints().forEach(checkpoint -> assertEquals(2, checkpoint.state().get("turn")));
        assertEquals(1, saver.tag(config, 1).orElseThrow().lastCheckpoint().orElseThrow().state().get("turn"));
        assertEquals(3, saver.lastTag(other).orElseThrow().lastCheckpoint().orElseThrow().state().get("turn"));
        assertTrue(saver.tag(config, 3).isEmpty());
    }

    @Test
    void tagRespectsTheSelectedThreadRow(@TempDir Path directory) throws Exception {
        var saver = SQLiteSaverV2.builder()
                .databasePath(directory.resolve("selected.db").toString())
                .stateSerializer(new ObjectStreamStateSerializer<>(AgentState::new))
                .createTables(true)
                .build();
        var config = RunnableConfig.builder().threadId("support").build();
        for (int version = 1; version <= 2; version++) {
            saver.put(config, Checkpoint.builder().nodeId("answer").nextNodeId("end")
                    .state(Map.of("turn", version)).build());
            saver.release(config);
        }

        var dashboard = SQLiteSaverV2Dashboard.builder()
                .datasource(saver.datasource())
                .stateSerializer(new ObjectStreamStateSerializer<>(AgentState::new))
                .build();
        var first = dashboard.selectAllTags().stream().filter(tag -> tag.version() == 1).findFirst().orElseThrow();
        var firstRow = dashboard.addThreadRowId(config, first.id());
        assertEquals(1, dashboard.tag(firstRow, 1).orElseThrow().version().orElseThrow());
        assertEquals(1, dashboard.lastTag(firstRow).orElseThrow().version().orElseThrow());
        assertTrue(dashboard.tag(firstRow, 2).isEmpty());
    }

    /**
     * {@code saved_at} has millisecond precision, so checkpoints written in quick succession can share
     * the same value. The ids are deliberately out of order, so sorting by id cannot give the expected
     * result by accident.
     */
    @Test
    void checkpointsSavedInTheSameMillisecondAreListedNewestFirst(@TempDir Path directory) throws Exception {
        var saver = SQLiteSaverV2.builder()
                .databasePath(directory.resolve("same-millisecond.db").toString())
                .stateSerializer(new ObjectStreamStateSerializer<>(AgentState::new))
                .createTables(true)
                .build();
        var config = RunnableConfig.builder().threadId("support").build();

        for (var id : List.of("c", "a", "b")) {
            saver.put(config, Checkpoint.builder().id(id).nodeId("node_" + id).nextNodeId("next")
                    .state(Map.of()).build());
        }
        try (var connection = saver.datasource().getConnection(); var statement = connection.createStatement()) {
            assertEquals(3, statement.executeUpdate(
                    "UPDATE LG4JCheckpoint SET saved_at = '2026-01-01T00:00:00.000Z'"));
        }

        assertEquals(List.of("b", "a", "c"), saver.list(config).stream().map(Checkpoint::id).toList());
        assertEquals("b", saver.get(config).orElseThrow().id());

        saver.release(config);
        var tag = saver.lastTag(config).orElseThrow();
        assertEquals(List.of("b", "a", "c"), tag.checkpoints().stream().map(Checkpoint::id).toList());
        assertEquals("b", tag.lastCheckpoint().orElseThrow().id());
    }

    @Test
    void everyConnectionTheSaverBorrowsIsClosed() throws Exception {
        var ds$ = new TrackingDataSource(ds);
        BaseCheckpointSaver saver = SQLiteSaverV2.builder()
                .datasource(ds$)
                .stateSerializer(new ObjectStreamStateSerializer<>(AgentState::new))
                .createTables(true)
                .build();
        assertEquals(0, ds$.openConnections(), "after build");

        var config = RunnableConfig.builder().threadId("connection-leak-test").build();

        saver.list(config);
        assertEquals(0, ds$.openConnections(), "after list");

        saver.get(config);
        assertEquals(0, ds$.openConnections(), "after get");

        var checkpoint = Checkpoint.builder()
                .state(Map.of("step", 1))
                .nodeId("node")
                .nextNodeId("next")
                .build();
        config = saver.put(config, checkpoint);
        assertEquals(0, ds$.openConnections(), "after put");

        assertTrue(saver.get(config).isPresent());
        assertEquals(0, ds$.openConnections(), "after get of a stored checkpoint");

        saver.release(config);
        assertEquals(0, ds$.openConnections(), "after release");
    }

}
