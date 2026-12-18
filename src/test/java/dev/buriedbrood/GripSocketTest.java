package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

class GripSocketTest {
    @Test void rawSocketsStayDistinctAndUseModelCoordinates() {
        var main=new Vector3f(); var support=new Vector3f(); var axis=new Vector3f();
        for(var p:new GripProfile.Profile[]{GripProfile.of(ExtractionProfile.Weapon.SWORD,"iron_sword"),GripProfile.of(ExtractionProfile.Weapon.AXE,"iron_axe"),GripProfile.of(ExtractionProfile.Weapon.KNIFE,"steel_knife"),GripProfile.of(ExtractionProfile.Weapon.OTHER,"mod:steel_pickaxe"),GripProfile.of(ExtractionProfile.Weapon.OTHER,"mod:mystery_widget")}) {
            GripProfile.socket(p,true,false,main); GripProfile.socket(p,false,false,support); GripProfile.axis(p,false,axis);
            assertEquals(.5f,main.z,1e-6f); assertTrue(main.distance(support)>.08f); assertEquals(1,axis.length(),1e-6f); assertTrue(main.x<.5f && main.y<.5f); assertTrue(support.x<main.x && support.y<main.y);
            GripProfile.socket(p,true,true,main); GripProfile.socket(p,false,true,support); assertTrue(support.y>main.y); assertEquals(0,main.x,1e-6f); assertEquals(0,main.z,1e-6f);
        }
        assertEquals(GripProfile.Kind.OTHER,GripProfile.of(ExtractionProfile.Weapon.OTHER,"thirdparty:mystery_widget").kind());
        assertEquals(GripProfile.Kind.KNIFE,GripProfile.of(ExtractionProfile.Weapon.OTHER,"thirdparty:obsidian_dagger").kind());
        assertEquals(GripProfile.Kind.PICKAXE,GripProfile.of(ExtractionProfile.Weapon.OTHER,"thirdparty:steel_pick-axe").kind());
        assertEquals(GripProfile.Kind.TOOL,GripProfile.of(ExtractionProfile.Weapon.OTHER,"thirdparty:steel_hammer").kind());
    }

    @Test void pullUsesOnlyConfirmedProgressAndNeverRetreat() {
        var p=GripProfile.of(ExtractionProfile.Weapon.SWORD,"iron_sword");
        for(boolean block:new boolean[]{false,true}) {
            assertEquals(0,GripProfile.pull(block,.8,0,1),1e-6f); assertEquals(GripProfile.pull(block,.8,.5f,0),GripProfile.pull(block,.8,.5f,1),1e-6f); assertEquals(GripProfile.pull(block,.8,1,0),GripProfile.pull(block,.8,2,0),1e-6f); assertEquals(GripProfile.pull(block,.8,0,0),GripProfile.pull(block,.8,-1,0),1e-6f);
            assertTrue(GripProfile.anchorDistance(p,true,block,.8,EmbeddedPlacement.Kind.MELEE,.5f,1)>GripProfile.anchorDistance(p,true,block,.8,EmbeddedPlacement.Kind.MELEE,0,1));
        }
        var pending=new ExtractionAnimation.Context(ExtractionProfile.Weapon.SWORD,ExtractionProfile.Target.OTHER,ExtractionProfile.Material.FLESH,.8,.5,10,11,10,11,true,false,true,ExtractionAnimation.Action.SUCCESS_DEEP);
        assertEquals(10f/11f,ExtractionAnimation.progress(pending,1,1),1e-6f); assertEquals(0,ExtractionAnimation.sample(pending,24,24).retreat(),1e-6f);
        var failed=new ExtractionAnimation.Context(ExtractionProfile.Weapon.SWORD,ExtractionProfile.Target.OTHER,ExtractionProfile.Material.FLESH,.8,.5,10,11,10,11,true,false,false,ExtractionAnimation.Action.DEEP);
        assertEquals(10f/11f,ExtractionAnimation.progress(failed,1,1),1e-6f);
    }

    @Test void regripAndSlipKeepBothSpatialContacts() {
        for(var action:new ExtractionAnimation.Action[]{ExtractionAnimation.Action.REGRIP,ExtractionAnimation.Action.SLIP}) {
            var c=new ExtractionAnimation.Context(ExtractionProfile.Weapon.SWORD,ExtractionProfile.Target.TURTLE,ExtractionProfile.Material.SHELL,.92,.72,3,11,2,3,true,true,false,action);
            var sample=ExtractionAnimation.sample(c,12,24); assertEquals(1,HandMotion.reach(sample),1e-6f); assertTrue(HandMotion.support(sample,false)>.99f); assertTrue(HandMotion.closure(sample,true)<1); assertTrue(HandMotion.closure(sample,false)<1);
        }
    }

    @Test void projectionPreservesScreenPositionAndCameraBobIsCompensated() {
        var view=new Matrix4f().rotationY(.4f); var relative=new Vector3f(.2f,-.3f,-3); var camera=new Vector3f(); var out=new Vector3f();
        assertTrue(EmbeddedPose.cameraPoint(relative,view,70,80,camera)); var transformed=new Vector3f(); view.transformPosition(relative,transformed); float expected=(float)(Math.tan(Math.toRadians(80)*.5)/Math.tan(Math.toRadians(70)*.5)); assertEquals(transformed.x/-transformed.z*expected,camera.x/-camera.z,1e-6f); assertEquals(transformed.y/-transformed.z*expected,camera.y/-camera.z,1e-6f); assertTrue(-camera.z<=1.101f);
        var event=new Matrix4f(view).invert().translate(.04f,-.03f,0).rotateZ(.08f); EmbeddedPose.eventPoint(camera,view,event,out); var restored=new Vector3f(); view.mul(event,new Matrix4f()).transformPosition(out,restored); assertEquals(camera.x,restored.x,1e-6f); assertEquals(camera.y,restored.y,1e-6f); assertEquals(camera.z,restored.z,1e-6f);
        assertFalse(EmbeddedPose.cameraPoint(new Vector3f(0,0,1),new Matrix4f(),70,70,out));
    }

    @Test void heldAlignmentPinsMainSocketAndKeepsSupportSpacing() {
        var p=GripProfile.of(ExtractionProfile.Weapon.SWORD,"iron_sword"); var item=new Matrix4f().translate(-.5f,-.5f,-.5f); var target=new Vector3f(.2f,-.3f,-.8f); var axis=new Vector3f(0,1,0); var normal=new Vector3f(0,0,1); var aligned=new Matrix4f();
        assertTrue(EmbeddedPose.align(p,item,false,target,axis,normal,.12f,aligned)); var main=new Vector3f(); var support=new Vector3f(); GripProfile.socket(p,true,false,main); item.transformPosition(main); aligned.transformPosition(main); GripProfile.socket(p,false,false,support); item.transformPosition(support); aligned.transformPosition(support); assertEquals(0,target.distance(main),1e-5f); assertEquals(.12f,main.distance(support),1e-5f);
        var end=new Matrix4f().translate(.4f,-.5f,-.7f); var interpolated=new Matrix4f(); EmbeddedPose.interpolate(aligned,end,0,interpolated); assertEquals(0,aligned.getTranslation(new Vector3f()).distance(interpolated.getTranslation(new Vector3f())),1e-5f); EmbeddedPose.interpolate(aligned,end,1,interpolated); assertEquals(0,end.getTranslation(new Vector3f()).distance(interpolated.getTranslation(new Vector3f())),1e-5f);
    }

    @Test void heldHandoffRequiresConfirmedFinishAndMatchingStack() {
        assertTrue(ViewmodelPolicy.handoff(true,true)); assertFalse(ViewmodelPolicy.handoff(false,true)); assertFalse(ViewmodelPolicy.handoff(true,false)); assertFalse(ViewmodelPolicy.handoff(false,false));
    }

    @Test void handContactsAreMirroredAndRadiusAware() {
        var p=GripProfile.of(ExtractionProfile.Weapon.AXE,"iron_axe"); assertEquals(-HandRig.contactX(HumanoidArm.RIGHT,false),HandRig.contactX(HumanoidArm.LEFT,false),1e-6f); assertTrue(HandRig.contactZ(p,.5f)<HandRig.contactZ(p,1)); assertTrue(HandRig.contactZ(p,.5f)>-5);
    }
}
