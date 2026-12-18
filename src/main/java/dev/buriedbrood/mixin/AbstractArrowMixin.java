package dev.buriedbrood.mixin;

import dev.buriedbrood.EmbeddedLogic;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AbstractArrow.class)
public abstract class AbstractArrowMixin {
    @Unique private Vec3 buriedbrood$hit;

    @Inject(method = "onHitEntity", at = @At("HEAD"))
    private void buriedbrood$captureHit(EntityHitResult hit, CallbackInfo ci) { this.buriedbrood$hit = hit.getLocation(); }

    @Inject(method = "onHitEntity", at = @At("RETURN"))
    private void buriedbrood$clearHit(EntityHitResult hit, CallbackInfo ci) { this.buriedbrood$hit = null; }

    @Redirect(method = "onHitEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;setArrowCount(I)V"))
    private void buriedbrood$arrowCount(LivingEntity target, int vanillaCount) {
        AbstractArrow arrow = (AbstractArrow) (Object) this;
        if (!EmbeddedLogic.arrow(arrow, target, buriedbrood$hit)) target.setArrowCount(vanillaCount);
    }

    @Inject(method = "onHitEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/arrow/AbstractArrow;doPostHurtEffects(Lnet/minecraft/world/entity/LivingEntity;)V"))
    private void buriedbrood$piercing(EntityHitResult hit, CallbackInfo ci) {
        AbstractArrow arrow = (AbstractArrow) (Object) this;
        if (arrow.getPierceLevel() > 0 && hit.getEntity() instanceof LivingEntity target) EmbeddedLogic.arrow(arrow, target, hit.getLocation());
    }
}
