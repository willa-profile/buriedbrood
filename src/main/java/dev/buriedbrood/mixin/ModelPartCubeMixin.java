package dev.buriedbrood.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.buriedbrood.ArmRig;
import dev.buriedbrood.HandRig;
import net.minecraft.client.model.geom.ModelPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ModelPart.Cube.class)
public abstract class ModelPartCubeMixin {
    @Inject(method = "compile", at = @At("HEAD"), cancellable = true)
    private void buriedbrood$articulatedArm(PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color, CallbackInfo ci) {
        var cube=(ModelPart.Cube)(Object)this; var bend=ArmRig.bend(cube); var hand=HandRig.pose(cube);
        if(bend!=null) { ArmRig.render(cube,bend,pose,buffer,light,overlay,color); ci.cancel(); }
        else if(HandRig.active(hand)) { ArmRig.renderPalm(cube,pose,buffer,light,overlay,color); ci.cancel(); }
        if(HandRig.primary(cube,hand)) HandRig.render(cube,hand,pose,buffer,light,overlay,color);
    }
}
