package org.bsc.langgraph4j.action;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandTest {

    @Test
    void withMergedUpdateOverridesExistingKeys() {
        final var command = new Command("next", Map.of("a", 1, "b", 2))
                .withMergedUpdate(Map.of("b", 3, "c", 4));

        assertEquals("next", command.gotoNode());
        assertEquals(Map.of("a", 1, "b", 3, "c", 4), command.update());
    }

    @Test
    void withMergedUpdateAppliesTheMergeFunction() {
        final var command = new Command("next", Map.of("a", 1, "b", 2))
                .withMergedUpdate(Map.of("b", 3), (current, incoming) -> current);

        assertEquals(Map.of("a", 1, "b", 2), command.update());
    }

    @Test
    void withMergedUpdateKeepsNullValues() {
        // a null value resets the channel to its default, so it is a valid update value
        final var update = new HashMap<String, Object>();
        update.put("a", null);

        final var command = new Command("next", update)
                .withMergedUpdate(Map.of("b", 1));

        assertTrue(command.update().containsKey("a"));
        assertNull(command.update().get("a"));
        assertEquals(1, command.update().get("b"));
    }
}
