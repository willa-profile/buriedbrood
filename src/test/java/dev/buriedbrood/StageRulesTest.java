package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

class StageRulesTest {
    @Test
    void boundariesAndSaturation() {
        var rules = StageRules.defaults();
        assertEquals(1, rules.stage(0));
        assertEquals(1, rules.stage(7));
        assertEquals(2, rules.stage(8));
        assertEquals(2, rules.stage(23));
        assertEquals(3, rules.stage(24));
        assertEquals(3, rules.stage(47));
        assertEquals(4, rules.stage(48));
        assertEquals(4, rules.stage(Integer.MAX_VALUE));
    }

    @Test
    void thresholdsMustIncrease() {
        assertThrows(IllegalArgumentException.class, () -> new StageRules(8, 8, 48));
        assertThrows(IllegalArgumentException.class, () -> new StageRules(0, 24, 48));
    }

    @Test
    void initialHealthIsExactlyFour() {
        assertEquals(4.0, StageRules.defaults().health(1));
    }
}
