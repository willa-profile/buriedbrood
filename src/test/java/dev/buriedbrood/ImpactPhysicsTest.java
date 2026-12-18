package dev.buriedbrood;

import static org.junit.jupiter.api.Assertions.*;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class ImpactPhysicsTest {
    private static final ImpactPhysics.Weapon SWORD = new ImpactPhysics.Weapon(1, 1, .85, false);
    private static final ImpactPhysics.Weapon MACE = new ImpactPhysics.Weapon(1.05, 1.7, .15, true);

    @Test void crushingUsesBothSizesAndForce() {
        assertTrue(ImpactPhysics.crush(new ImpactPhysics.Target(.4,.3,.36,.27), SWORD, 1.1, 2, .8));
        assertTrue(ImpactPhysics.crush(new ImpactPhysics.Target(.4,.3,.36,.27), MACE, 1.1, 2, .8));
        assertFalse(ImpactPhysics.crush(new ImpactPhysics.Target(.4,.3,.36,.27), SWORD, .4, 2, .8));
        assertFalse(ImpactPhysics.crush(new ImpactPhysics.Target(.6,1.8,.6,1.8), SWORD, 1.1, 2, .8));
        assertFalse(ImpactPhysics.crush(new ImpactPhysics.Target(.4,.3,.8,.8), SWORD, 1.1, 2, .8));
        assertTrue(ImpactPhysics.crush(new ImpactPhysics.Target(.5,.9,.325,.54), new ImpactPhysics.Weapon(1.4,1,1,false), 1.1, 2, .8));
        assertEquals(ImpactPhysics.EntityResult.EMBED, ImpactPhysics.entity(new ImpactPhysics.Target(4,3,4,3), SWORD, 1.1, 2, .8));
    }

    @Test void sharpWeaponsPierceMediumTargetsButNotLargeOnes() {
        var spear = new ImpactPhysics.Weapon(1.4, 1, 1, false);
        assertEquals(ImpactPhysics.EntityResult.CONTINUE, ImpactPhysics.entity(new ImpactPhysics.Target(.6,1.8,.6,1.8), spear, 1.2, 2, .8));
        assertEquals(ImpactPhysics.EntityResult.EMBED, ImpactPhysics.entity(new ImpactPhysics.Target(2,3,2,3), spear, 1.2, 2, .8));
        assertEquals(ImpactPhysics.EntityResult.EMBED, ImpactPhysics.entity(new ImpactPhysics.Target(.6,1.8,.6,1.8), SWORD, 1.2, 2, .8));
    }

    @Test void materialAngleAndForceDetermineDepth() {
        var loose = ImpactPhysics.block(ImpactPhysics.Material.LOOSE,.5,1.2,1,SWORD);
        var wood = ImpactPhysics.block(ImpactPhysics.Material.WOOD,2,1.2,1,SWORD);
        var stone = ImpactPhysics.block(ImpactPhysics.Material.STONE,1.5,1.2,1,SWORD);
        assertTrue(loose.embeds() && wood.embeds() && stone.embeds());
        assertTrue(loose.depth() > wood.depth() && wood.depth() > stone.depth());
        assertFalse(ImpactPhysics.block(ImpactPhysics.Material.STONE,1.5,.3,1,SWORD).embeds());
        assertFalse(ImpactPhysics.block(ImpactPhysics.Material.LOOSE,.5,1.2,.05,SWORD).embeds());
        assertFalse(ImpactPhysics.block(ImpactPhysics.Material.UNSUPPORTED,0,1.2,1,SWORD).embeds());
        assertTrue(ImpactPhysics.block(ImpactPhysics.Material.STONE,1.5,1.2,.8,SWORD).embeds());
        assertFalse(ImpactPhysics.block(ImpactPhysics.Material.STONE,1.5,1.2,1,MACE).embeds());
    }

    @Test void sequentialForceDecreasesButCanReachAnotherSurface() {
        double after = ImpactPhysics.afterEntity(SWORD, new ImpactPhysics.Target(.4,.3,.4,.3), 1.3);
        assertTrue(after > .7 && after < 1.3);
        assertTrue(ImpactPhysics.block(ImpactPhysics.Material.LOOSE,.5,after,1,SWORD).embeds());
        assertTrue(ImpactPhysics.force(1,.3,7,1) > ImpactPhysics.force(.2,0,4,1));
        assertEquals(1, ImpactPhysics.angle(new Vec3(0,-1,0),new Vec3(0,1,0)),1e-8);
        assertEquals(0, ImpactPhysics.angle(new Vec3(1,0,0),new Vec3(0,1,0)),1e-8);
    }

    @Test void extractionPhasesAreSmoothAndMaterialSensitive() {
        var start = ExtractionAnimation.sample(0,24,.3,.3); var middle = ExtractionAnimation.sample(12,24,.3,.3); var end = ExtractionAnimation.sample(24,24,.3,.3);
        assertEquals(0,start.reach()); assertEquals(0,start.pull()); assertEquals(0,start.grip());
        assertTrue(middle.reach() > .99 && middle.grip() > .99 && middle.pull() > 0 && middle.pull() < 1);
        assertEquals(1,end.pull()); assertEquals(1,end.retreat()); assertEquals(0,end.shake());
        assertTrue(ExtractionAnimation.sample(14,24,.3,.2).pull() > ExtractionAnimation.sample(14,24,.3,.8).pull());
    }
}
