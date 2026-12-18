package dev.buriedbrood.mixin;

import dev.buriedbrood.ClientState;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntityRenderer.class)
public abstract class EntityRendererMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void buriedbrood$hideCapturedProjectile(Entity entity, Frustum frustum, double x, double y, double z, float partial, CallbackInfoReturnable<Boolean> ci) {
        if (entity instanceof AbstractArrow && ClientState.hiddenProjectile(entity.getId())) ci.setReturnValue(false);
    }

    @Inject(method = "extractRenderState", at = @At("TAIL"))
    private void buriedbrood$bindLivingState(Entity entity, EntityRenderState state, float partial, CallbackInfo ci) {
        if (entity instanceof LivingEntity living && state instanceof LivingEntityRenderState livingState) ClientState.bind(livingState, living);
    }
}
