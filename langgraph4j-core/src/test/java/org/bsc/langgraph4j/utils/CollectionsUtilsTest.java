package org.bsc.langgraph4j.utils;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.bsc.langgraph4j.utils.CollectionsUtils.mergeMap;
import static org.bsc.langgraph4j.utils.CollectionsUtils.mergeMapAllowingNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CollectionsUtilsTest {

    private static Map<String, Object> mapWithNullValue(String key) {
        final var map = new HashMap<String, Object>();
        map.put(key, null);
        return map;
    }

    @Test
    void mergeMapKeepsNullValues() {
        final var merged = mergeMapAllowingNull(mapWithNullValue("a"), Map.of("b", 1));

        assertEquals(2, merged.size());
        assertTrue(merged.containsKey("a"));
        assertNull(merged.get("a"));
        assertEquals(1, merged.get("b"));
    }

    @Test
    void mergeMapStillRejectsDuplicateKeys() {
        assertThrows(IllegalStateException.class,
                () -> mergeMapAllowingNull(mapWithNullValue("a"), Map.of("a", 1, "b", 2)));
    }

    @Test
    void mergeMapWithMergeFunctionKeepsNullValues() {
        final var merged = mergeMapAllowingNull(Map.<String, Object>of("a", 1, "b", 2), mapWithNullValue("b"),
                (current, incoming) -> incoming);

        assertEquals(1, merged.get("a"));
        assertTrue(merged.containsKey("b"));
        assertNull(merged.get("b"));
    }
}
