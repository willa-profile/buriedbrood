package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

/** Pure server-policy tests; intentionally not run in the owner-requested build. */
class MobHoldStepBackTest {
    @Test
    void ownershipIsOneHolderPerMobAndOneItemPerHold() {
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        assertTrue(MobHoldManager.canStart(null, 11, first, 11));
        assertTrue(MobHoldManager.canStart(first, 11, first, 11));
        assertFalse(MobHoldManager.canStart(first, 11, second, 11));
        assertFalse(MobHoldManager.canStart(first, 11, first, 12));
    }

    @Test
    void timeoutUsesElapsedTicksSinceLastSuccessfulInteraction() {
        assertFalse(MobHoldManager.timedOut(100, 199, 100));
        assertTrue(MobHoldManager.timedOut(100, 200, 100));
        assertTrue(MobHoldManager.timedOut(100, 100, 0));
    }

    @Test
    void onlyDamageFromTheHolderAvoidsTheThirdPartyInterruptionRule() {
        UUID holder = UUID.randomUUID();
        assertFalse(MobHoldManager.isNonHolderDamage(holder, holder));
        assertTrue(MobHoldManager.isNonHolderDamage(holder, UUID.randomUUID()));
        assertTrue(MobHoldManager.isNonHolderDamage(holder, null));
    }

    @Test
    void movementGoalsAreStoppedButMeleeAttackGoalIsNot() {
        assertTrue(MobHoldManager.shouldStopMoveGoal(true, true, false));
        assertFalse(MobHoldManager.shouldStopMoveGoal(true, true, true));
        assertFalse(MobHoldManager.shouldStopMoveGoal(false, true, false));
        assertFalse(MobHoldManager.shouldStopMoveGoal(true, false, false));
    }

    @Test
    void stepBackOnlyTriggersForActiveEmbeddedSessionAndAfterCooldown() {
        assertTrue(ExtractionStepBack.shouldTrigger(true, true, 1.49, 1.5, false, true));
        assertFalse(ExtractionStepBack.shouldTrigger(false, true, 1.0, 1.5, false, true));
        assertFalse(ExtractionStepBack.shouldTrigger(true, false, 1.0, 1.5, false, true));
        assertFalse(ExtractionStepBack.shouldTrigger(true, true, 1.5, 1.5, false, true));
        assertFalse(ExtractionStepBack.shouldTrigger(true, true, 1.0, 1.5, false, false));
        assertTrue(ExtractionStepBack.shouldTrigger(true, true, 2.0, 1.5, true, false));
    }

    @Test
    void horizontalDirectionFallbackAndTargetDoNotUseVerticalOffset() {
        var direction = ExtractionStepBack.backwardDirection(new Vec3(1, 20, 0), new Vec3(0, 2, 0), Vec3.ZERO);
        assertEquals(1, direction.x, 1e-8);
        assertEquals(0, direction.y, 1e-8);
        assertEquals(0, direction.z, 1e-8);

        var fallback = ExtractionStepBack.backwardDirection(Vec3.ZERO, Vec3.ZERO, new Vec3(0, 0, -1));
        assertEquals(0, fallback.x, 1e-8);
        assertEquals(1, fallback.z, 1e-8);

        var target = ExtractionStepBack.targetPosition(new Vec3(1, 64, 0), new Vec3(0, 20, 0), direction, 2.5);
        assertEquals(2.5, ExtractionStepBack.horizontalDistance(target, new Vec3(0, 20, 0)), 1e-8);
        assertEquals(64, target.y, 1e-8);
    }

    @Test
    void impulsesAreClampedAndCancelRangeRemainsBeyondTarget() {
        assertEquals(0.18, ExtractionStepBack.boundedSpeed(1.0, 0.18), 1e-8);
        assertEquals(0.05, ExtractionStepBack.boundedSpeed(0.05, 0.18), 1e-8);
        assertEquals(0, ExtractionStepBack.boundedSpeed(-1, 0.18), 1e-8);
        assertTrue(ExtractionStepBack.effectiveMaxRange(2.5, 4.0) > 2.5);
        assertTrue(ExtractionStepBack.effectiveMaxRange(8.0, 4.0) > 8.0);
    }
}
