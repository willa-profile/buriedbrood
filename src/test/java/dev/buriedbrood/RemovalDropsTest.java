package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class RemovalDropsTest {
    @Test
    void onlyDeathAndDiscardAreDropReasons() {
        assertTrue(EmbeddedRules.removalDrops(EmbeddedRules.RemovalCause.KILLED));
        assertTrue(EmbeddedRules.removalDrops(EmbeddedRules.RemovalCause.DISCARDED));
        assertFalse(EmbeddedRules.removalDrops(EmbeddedRules.RemovalCause.UNLOADED_TO_CHUNK));
        assertFalse(EmbeddedRules.removalDrops(EmbeddedRules.RemovalCause.UNLOADED_WITH_PLAYER));
        assertFalse(EmbeddedRules.removalDrops(EmbeddedRules.RemovalCause.CHANGED_DIMENSION));
    }

    @Test
    void deathDropsThenLeaveDoesNotDuplicateEmbeddedItems() {
        assertExactlyOnce(false);
    }

    @Test
    void leaveThenDropsDoesNotDuplicateEmbeddedItems() {
        assertExactlyOnce(true);
    }

    private static void assertExactlyOnce(boolean leaveFirst) {
        var stored = new ArrayList<>(List.of("embedded-sword"));
        var dropped = new ArrayList<String>();

        if (leaveFirst) {
            onLeaveEvent(dropped, stored);
            onDeathDropsEvent(dropped, stored);
        } else {
            onDeathDropsEvent(dropped, stored);
            onLeaveEvent(dropped, stored);
        }

        assertEquals(List.of("embedded-sword"), dropped);
        assertTrue(stored.isEmpty());
    }

    private static void onDeathDropsEvent(List<String> dropped, List<String> stored) {
        dropped.addAll(EmbeddedRules.drainOnce(stored));
    }

    private static void onLeaveEvent(List<String> dropped, List<String> stored) {
        dropped.addAll(EmbeddedRules.drainOnce(stored));
    }
}
