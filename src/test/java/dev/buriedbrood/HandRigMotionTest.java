package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.*;
import org.joml.Vector3f;
import net.minecraft.world.entity.HumanoidArm;
import org.junit.jupiter.api.Test;

class HandRigMotionTest {
    private static ExtractionAnimation.Context context(ExtractionAnimation.Action action,boolean two) {
        return new ExtractionAnimation.Context(ExtractionProfile.Weapon.SWORD,ExtractionProfile.Target.TURTLE,ExtractionProfile.Material.SHELL,.92,.72,2,11,1,3,two,true,action==ExtractionAnimation.Action.SUCCESS_DEEP,action);
    }

    @Test void profilesKeepBothHandsOnDistinctHandleZones() {
        var sword=GripProfile.of(ExtractionProfile.Weapon.SWORD,"iron_sword"); var axe=GripProfile.of(ExtractionProfile.Weapon.AXE,"iron_axe"); var knife=GripProfile.of(ExtractionProfile.Weapon.KNIFE,"steel_knife"); var pick=GripProfile.of(ExtractionProfile.Weapon.OTHER,"mod:iron_pickaxe"); var tool=GripProfile.of(ExtractionProfile.Weapon.OTHER,"mod:iron_shovel");
        assertEquals(GripProfile.Kind.PICKAXE,pick.kind()); assertEquals(GripProfile.Kind.TOOL,tool.kind()); assertEquals(GripProfile.Kind.SWORD,GripProfile.of(ExtractionProfile.Weapon.OTHER,"mod:steel_sword").kind()); assertEquals(GripProfile.Kind.AXE,GripProfile.of(ExtractionProfile.Weapon.OTHER,"mod:war_axe").kind()); assertEquals(GripProfile.Kind.PICKAXE,GripProfile.of(ExtractionProfile.Weapon.OTHER,"mod:iron_pick_axe").kind()); assertTrue(axe.radius()>sword.radius()); assertTrue(knife.radius()<sword.radius());
        for(var p:new GripProfile.Profile[]{sword,axe,knife,pick,tool}) { assertTrue(GripProfile.safeHandle(p,p.main())); assertTrue(GripProfile.safeHandle(p,p.support())); assertTrue(p.support()>p.main()); assertFalse(GripProfile.safeHandle(p,.10f)); assertFalse(GripProfile.safeHandle(p,.60f)); assertTrue(GripProfile.safeHandle(p,.20f)); assertTrue(GripProfile.safeHandle(p,.50f)); }
        assertTrue(GripProfile.anchorDistance(axe,true,false,.8,EmbeddedPlacement.Kind.MELEE,.5f,0)>GripProfile.anchorDistance(axe,true,false,.8,EmbeddedPlacement.Kind.MELEE,0,0));
    }

    @Test void gripClosesBeforeTensionAndSupportHasItsOwnTiming() {
        var c=context(ExtractionAnimation.Action.DEEP,true); var onset=ExtractionAnimation.sample(c,24*.23f,24); var tension=ExtractionAnimation.sample(c,24*.27f,24); var profile=GripProfile.of(c.weapon(),"iron_sword");
        assertTrue(onset.grip()>.99f); assertEquals(0,onset.tension(),1e-5f); assertTrue(tension.tension()>0); assertTrue(tension.support()>.99f); assertTrue(HandMotion.closure(tension,true)>.99f); assertTrue(HandMotion.closure(tension,false)>.99f);
        var early=ExtractionAnimation.sample(c,24*.15f,24); assertTrue(HandMotion.closure(early,true)>HandMotion.closure(early,false)); assertTrue(HandMotion.spread(early,profile,true)>HandMotion.spread(tension,profile,true)); assertTrue(HandMotion.thumb(tension,profile,true)>HandMotion.thumb(early,profile,true));
    }

    @Test void slipRecoveryAndReleaseRemainBounded() {
        var c=context(ExtractionAnimation.Action.SLIP,true); var slip=ExtractionAnimation.sample(c,12,24); var recovery=ExtractionAnimation.sample(c,20,24); var end=ExtractionAnimation.sample(c,24,24); var profile=GripProfile.of(c.weapon(),"iron_sword");
        assertTrue(slip.slip()>.7f); assertTrue(HandMotion.closure(slip,true)<.5f); assertTrue(recovery.recovery()>.9f); assertEquals(1,end.retreat(),1e-5f); assertEquals(0,HandMotion.closure(end,true),1e-5f); assertEquals(1,HandMotion.release(end),1e-5f); assertTrue(Math.abs(HandMotion.micro(slip,true))<.1f); assertTrue(HandMotion.squeeze(slip,profile,true,.72f)>=0);
    }

    @Test void outputBlendAndSnapshotsDoNotAlias() {
        var a=ExtractionAnimation.sample(context(ExtractionAnimation.Action.DEEP,true),6,24); var b=ExtractionAnimation.sample(context(ExtractionAnimation.Action.REGRIP,true),18,24); var saved=a.copy(); var out=a.copy(); ExtractionAnimation.blend(a,b,0,out); assertEquals(a,out); ExtractionAnimation.blend(a,b,1,out); assertEquals(b,out); assertNotEquals(saved,b); a.set(b); assertNotEquals(a,saved); assertEquals(b,a); ExtractionAnimation.blend(a,b,0,a); assertEquals(b,a);
    }

    @Test void armIkSolvesReachWithoutChangingTheHandleZone() {
        var out=new Vector3f(); for(float distance:new float[]{5f,6f,7f,8f,9f}) { float angle=ArmRig.solveElbow(distance,-.12f,.08f,.05f,-1,9.5f,-3,out); assertTrue(angle>=0 && angle<=1.75f); assertTrue(Math.abs(out.length()-distance)<.35f); }
    }

    @Test void armOnlyAllowsTinyReachToleranceAndNeverCompressesLikeElastic() {
        var endpoint=new Vector3f(0,8,6); var stretch=new Vector3f(); float natural=endpoint.length();
        ArmRig.stretch(natural*10,endpoint,stretch);
        assertTrue(stretch.length()<=natural*(ArmRig.MAX_STRETCH_RATIO-1)+1e-5f);
        ArmRig.stretch(natural*.25f,endpoint,stretch);
        assertEquals(0,stretch.length(),1e-6f);
    }

    @Test void fiveDigitsUseTheNearbySkinTexelOnEveryFace() {
        assertEquals(5,HandRig.DIGITS); assertEquals(3,HandRig.SEGMENTS);
        for(boolean slim:new boolean[]{false,true}) for(var arm:HumanoidArm.values()) for(int finger=0;finger<HandRig.DIGITS;finger++) for(int segment=0;segment<HandRig.SEGMENTS;segment++) {
            boolean right=arm==HumanoidArm.RIGHT; int x=HandRig.skinX(right,slim,finger),y=HandRig.skinY(right,segment); int width=slim?3:4; assertTrue(x>=(right?44:36) && x<(right?44:36)+width); assertTrue(y>=(right?29:61) && y<=(right?30:62));
            var cube=HandRig.digit(slim,arm,finger,segment); assertEquals(6,cube.polygons.length); for(var polygon:cube.polygons) for(var vertex:polygon.vertices()) { assertEquals((x+.5f)/64f,vertex.u(),1e-6f); assertEquals((y+.5f)/64f,vertex.v(),1e-6f); }
        }
    }

    @Test void continuousBodyIsOptInAndOrdinaryUseIsUntouched() {
        assertTrue(ModConfig.CLIENT.firstPersonBody.getDefault()); assertFalse(ModConfig.CLIENT.continuousFirstPersonBody.getDefault());
        assertTrue(ViewmodelPolicy.body(true,true,false,false,false,false,false,false)); assertFalse(ViewmodelPolicy.body(true,false,true,false,false,false,false,false)); assertFalse(ViewmodelPolicy.body(false,true,false,false,false,false,false,false)); assertTrue(ViewmodelPolicy.body(false,true,true,false,false,false,false,false));
        assertFalse(ViewmodelPolicy.body(true,true,true,true,false,false,false,false)); assertFalse(ViewmodelPolicy.body(true,true,true,false,true,false,false,false)); assertFalse(ViewmodelPolicy.body(true,true,true,false,false,true,false,false)); assertFalse(ViewmodelPolicy.body(true,true,true,false,false,false,true,false)); assertFalse(ViewmodelPolicy.body(true,true,true,false,false,false,false,true));
    }
}
