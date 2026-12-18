package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;
import org.junit.jupiter.api.Test;

class EmbeddedRulesTest {
    @Test
    void chanceAndCaptureAreBounded() {
        assertTrue(EmbeddedRules.chance(0.0, 0.2));
        assertFalse(EmbeddedRules.chance(0.2, 0.2));
        assertFalse(EmbeddedRules.chance(0.0, 0.0));
        assertTrue(EmbeddedRules.chance(0.99, 1.0));
        assertEquals(3, EmbeddedRules.captureCount(64, 3));
        assertEquals(0, EmbeddedRules.captureCount(64, 0));
    }

    @Test
    void extractionRangeAndRemovalRules() {
        var random = new Random(42);
        for (int i = 0; i < 100; i++) {
            int value = EmbeddedRules.extractionRequirement(random, 2, 3);
            assertTrue(value == 2 || value == 3);
        }
        assertTrue(EmbeddedRules.removalDrops(true, false));
        assertTrue(EmbeddedRules.removalDrops(false, true));
        assertFalse(EmbeddedRules.removalDrops(false, false));
    }

    @Test
    void meleeValidationAndRadius() {
        assertTrue(EmbeddedRules.validMelee(false, true, true, false, false));
        assertFalse(EmbeddedRules.validMelee(true, true, true, false, false));
        assertFalse(EmbeddedRules.validMelee(false, false, true, false, false));
        assertFalse(EmbeddedRules.validMelee(false, true, false, false, false));
        assertFalse(EmbeddedRules.validMelee(false, true, true, true, false));
        assertFalse(EmbeddedRules.validMelee(false, true, true, false, true));
        assertTrue(EmbeddedRules.inRange(1, 1, 1, 2));
        assertFalse(EmbeddedRules.inRange(2, 2, 2, 2));
    }
}
