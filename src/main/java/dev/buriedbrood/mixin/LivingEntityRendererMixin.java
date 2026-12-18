package dev.buriedbrood.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.buriedbrood.ClientState;
import dev.buriedbrood.PhysicsClient;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntityRenderer.class)
public abstract class LivingEntityRendererMixin {
    private static final String SCALE = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;scale(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;)V";

    @Inject(method = "submit", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V", shift = At.Shift.AFTER))
    private void buriedbrood$afterSetup(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        PhysicsClient.applyModel(((LivingEntityRenderer<?, ?, ?>) (Object) this).getModel(), state, pose.last().pose());
    }

    @Inject(method = "submit", at = @At(value = "INVOKE", target = SCALE))
    private void buriedbrood$beforeScale(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        ClientState.beforeScale(state, pose.last().pose());
    }

    @Inject(method = "submit", at = @At(value = "INVOKE", target = SCALE, shift = At.Shift.AFTER))
    private void buriedbrood$afterScale(LivingEntityRenderState state, PoseStack pose, SubmitNodeCollector collector, CameraRenderState camera, CallbackInfo ci) {
        ClientState.afterScale(state, pose.last().pose());
    }
}
