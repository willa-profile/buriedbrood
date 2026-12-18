package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

class AdvancedExtractionTest {
    private static ExtractionAnimation.Context context(ExtractionAnimation.Action action, boolean two, boolean brace, int progress, int required, int previous) {
        return new ExtractionAnimation.Context(ExtractionProfile.Weapon.SWORD, ExtractionProfile.Target.TURTLE, ExtractionProfile.Material.SHELL, .92, .72, progress, required, previous, 3, two, brace, action == ExtractionAnimation.Action.SUCCESS || action == ExtractionAnimation.Action.SUCCESS_DEEP, action);
    }

    private static int required(double depth, RandomSource random, boolean block) { var c=ModConfig.VALUES; return ExtractionProfile.required(depth,random,block,c.extractionMin.getDefault(),c.extractionMax.getDefault(),c.deepThreshold.getDefault(),c.extremeThreshold.getDefault(),c.deepExtractionMin.getDefault(),c.deepExtractionMax.getDefault()); }

    @Test void depthDeterminesDifficultyAndExtremeRequiresTenToTwelve() {
        var random = RandomSource.create(123);
        for (int i=0;i<30;i++) { int shallow=required(.20,random,false); assertTrue(shallow>=2 && shallow<=3); int extreme=required(.92,random,false); assertTrue(extreme>=10 && extreme<=12); assertEquals(1,required(.20,random,true)); int block=required(.92,random,true); assertTrue(block>=10 && block<=12); }
        assertTrue(required(.70,random,false) > 3);
        assertTrue(required(.70,random,false) < 10);
        assertTrue(ExtractionProfile.blockDifficulty(1,.60) > ExtractionProfile.blockDifficulty(1,.38));
        assertFalse(ExtractionProfile.deep(ExtractionProfile.blockDifficulty(1,.38),ModConfig.VALUES.deepThreshold.getDefault()));
        assertTrue(ExtractionProfile.deep(ExtractionProfile.blockDifficulty(1,.60),ModConfig.VALUES.deepThreshold.getDefault()));
    }

    @Test void distinctActionsHaveDistinctCurvesAndSupport() {
        var light=ExtractionAnimation.sample(context(ExtractionAnimation.Action.LIGHT,false,false,0,1,0),12,24);
        var brace=ExtractionAnimation.sample(context(ExtractionAnimation.Action.BRACE,true,true,1,11,0),12,24);
        var regrip=ExtractionAnimation.sample(context(ExtractionAnimation.Action.REGRIP,true,true,2,11,1),12,24);
        var slip=ExtractionAnimation.sample(context(ExtractionAnimation.Action.SLIP,true,true,3,11,2),12,24);
        assertEquals(0,light.support()); assertTrue(brace.support() > .9); assertTrue(brace.foot() > .9); assertTrue(brace.lean() < light.lean());
        assertTrue(regrip.grip() < brace.grip()); assertTrue(regrip.wrist() > brace.wrist()); assertTrue(slip.slip() > .5); assertTrue(slip.grip() < brace.grip());
        assertTrue(ExtractionAnimation.sample(context(ExtractionAnimation.Action.SLIP,true,true,3,11,2),20,24).recovery() > .9);
        assertEquals(ExtractionAnimation.Action.BRACE,ExtractionProfile.action(1,false,true)); assertEquals(ExtractionAnimation.Action.REGRIP,ExtractionProfile.action(2,false,true)); assertEquals(ExtractionAnimation.Action.SLIP,ExtractionProfile.action(3,false,true)); assertEquals(ExtractionAnimation.Action.SUCCESS_DEEP,ExtractionProfile.action(10,true,true));
    }

    @Test void pendingFinalNeverMovesAheadAndConfirmedFinishCanReachOne() {
        var c=context(ExtractionAnimation.Action.SUCCESS_DEEP,true,true,10,11,10);
        float a=ExtractionAnimation.sample(c,8,24).progress(), b=ExtractionAnimation.sample(c,16,24).progress(), d=ExtractionAnimation.sample(c,24,24).progress();
        assertEquals(10f/11f,a,1e-6f); assertEquals(10f/11f,b,1e-6f); assertEquals(10f/11f,d,1e-6f); assertEquals(0,ExtractionAnimation.sample(c,24,24).retreat());
        var intermediate=context(ExtractionAnimation.Action.DEEP,true,true,3,11,2);
        assertTrue(ExtractionAnimation.sample(intermediate,0,24).progress() >= 2f/11f-1e-6); assertTrue(ExtractionAnimation.sample(intermediate,24,24).progress() <= 3f/11f+1e-6);
        var confirmed=context(ExtractionAnimation.Action.SUCCESS_DEEP,true,true,11,11,10);
        assertEquals(1,ExtractionAnimation.sample(confirmed,24,24).progress(),1e-6f); assertEquals(1,ExtractionAnimation.sample(confirmed,24,24).retreat(),1e-6f);
    }

    @Test void weaponPathsRecognizeKnivesAndFallback() { assertEquals(ExtractionProfile.Weapon.KNIFE,ExtractionProfile.weapon("example:steel_knife")); assertEquals(ExtractionProfile.Weapon.KNIFE,ExtractionProfile.weapon("dagger")); assertEquals(ExtractionProfile.Weapon.OTHER,ExtractionProfile.weapon("example:tool")); }

    @Test void reactionsAreAnatomySpecificBoundedAndNotLooped() {
        var turtle=MobReaction.sample(ExtractionProfile.Target.TURTLE,0,12,24,.2f,.8f); var large=MobReaction.sample(ExtractionProfile.Target.LARGE,0,12,24,.2f,.8f); var humanoid=MobReaction.sample(ExtractionProfile.Target.HUMANOID,0,12,24,.2f,.8f);
        assertTrue(turtle.reach() > large.reach()); assertTrue(humanoid.arm() > large.arm()); assertTrue(Math.abs(turtle.shake()) < .1); assertEquals(MobReaction.NONE,MobReaction.sample(ExtractionProfile.Target.TURTLE,0,24,24,.2f,.8f));
        assertNotEquals(MobReaction.variant(1,0),MobReaction.variant(1,1)); assertTrue(MobReaction.duration(3) >= 22 && MobReaction.duration(3) <= 30);
    }
}
