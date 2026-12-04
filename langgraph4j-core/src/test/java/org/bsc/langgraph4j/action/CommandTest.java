package org.bsc.langgraph4j.action;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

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
}
