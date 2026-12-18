package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class EmbeddedAnimationTest {
    private static final Vec3 FINAL = new Vec3(0.2, 0.62, 0.3);
    private static final Vec3 ORIGIN = new Vec3(-0.4, 0.72, 0.9);
    private static final Vec3 DIRECTION = new Vec3(0, 0, -1);

    @Test
    void animationHasShortTravelPenetrationDampingAndExactStaticEnd() {
        var placement = new EmbeddedPlacement(FINAL, DIRECTION, 0.1f, EmbeddedPlacement.Kind.MELEE);
        var impact = new EmbeddedImpact(3, ORIGIN, -1, 8, 100);
        var start = EmbeddedAnimation.sample(placement, impact, 0);
        assertEquals(ORIGIN, start.point());
        var middle = EmbeddedAnimation.sample(placement, impact, 4);
        assertTrue(middle.point().distanceTo(FINAL) < ORIGIN.distanceTo(FINAL));
        var late = EmbeddedAnimation.sample(placement, impact, 6);
        assertTrue(late.point().distanceTo(FINAL) < 0.08);
        var end = EmbeddedAnimation.sample(placement, impact, 8);
        assertEquals(FINAL, end.point());
        assertEquals(0, end.wobble());
        assertEquals(0, end.tilt());
        assertEquals(end, EmbeddedAnimation.sample(placement, impact, 9));
        assertEquals(end, EmbeddedAnimation.sample(placement, null, 0));
    }

    @Test
    void projectilesHaveIndependentTimelinesAndDirection() {
        var first = new EmbeddedPlacement(FINAL, DIRECTION, 0, EmbeddedPlacement.Kind.ARROW);
        var second = new EmbeddedPlacement(new Vec3(-0.3, 0.4, 0.1), new Vec3(1, 0, 0), 0, EmbeddedPlacement.Kind.THROWN);
        var a = new EmbeddedImpact(1, ORIGIN, 41, 6, 20);
        var b = new EmbeddedImpact(2, new Vec3(0.7, 0.8, -0.5), 42, 6, 23);
        var aSample = EmbeddedAnimation.sample(first, a, EmbeddedAnimation.elapsed(a.startTick(), 24, 0.5f));
        var bSample = EmbeddedAnimation.sample(second, b, EmbeddedAnimation.elapsed(b.startTick(), 24, 0.5f));
        assertNotEquals(aSample.point(), bSample.point());
        assertTrue(aSample.point().distanceTo(FINAL) < bSample.point().distanceTo(second.point()));
        assertEquals(0, EmbeddedAnimation.elapsed(a.startTick(), 19, 0.75f));
        assertEquals(0.75f, EmbeddedAnimation.elapsed(a.startTick(), 20, 0.75f));
    }

    @Test
    void placementAndTransientImpactRoundTripSeparately() {
        var placement = new EmbeddedPlacement(FINAL, new Vec3(2, 0, -2), 0.23f, EmbeddedPlacement.Kind.THROWN);
        var saved = placement.save();
        assertFalse(saved.contains("origin"));
        assertFalse(saved.contains("startTick"));
        assertFalse(saved.contains("duration"));
        assertEquals(placement, EmbeddedPlacement.read(saved));
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            placement.encode(buffer);
            var decodedPlacement = EmbeddedPlacement.decode(buffer);
            assertVec(placement.point(), decodedPlacement.point());
            assertVec(placement.direction(), decodedPlacement.direction());
            assertEquals(placement.kind(), decodedPlacement.kind());
            assertEquals(placement.roll(), decodedPlacement.roll());
            var impact = new EmbeddedImpact(4, ORIGIN, 99, 6, 1234);
            impact.encode(buffer);
            var decodedImpact = EmbeddedImpact.decode(buffer);
            assertVec(impact.origin(), decodedImpact.origin());
            assertEquals(impact.itemId(), decodedImpact.itemId());
            assertEquals(impact.projectile(), decodedImpact.projectile());
            assertEquals(impact.duration(), decodedImpact.duration());
            assertEquals(impact.startTick(), decodedImpact.startTick());
        } finally { buffer.release(); }
    }

    private static void assertVec(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x, actual.x, 1e-6);
        assertEquals(expected.y, actual.y, 1e-6);
        assertEquals(expected.z, actual.z, 1e-6);
    }

    @Test
    void placementSpreadIsStablePerItemAndModelFrameIsConsistent() {
        var base = new EmbeddedPlacement(FINAL, DIRECTION, 0, EmbeddedPlacement.Kind.MELEE);
        assertEquals(base.forItem(1), base.forItem(1));
        assertNotEquals(base.forItem(1).point(), base.forItem(2).point());
        assertEquals(base.forItem(0).point(), FINAL);
        var model = EmbeddedPlacement.modelPoint(FINAL, 0.6f, 1.8f);
        assertEquals(0.12, model.x, 1e-6);
        assertEquals(1.501 - 0.62 * 1.8, model.y, 1e-6);
        assertEquals(-0.18, model.z, 1e-6);
        assertEquals(new Vec3(0, 0, 1), EmbeddedPlacement.modelDirection(DIRECTION));
    }
}
