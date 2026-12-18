package dev.buriedbrood.mixin;

import dev.buriedbrood.EmbeddedLogic;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.EntityHitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ThrownTrident.class)
public abstract class ThrownTridentMixin {
    @Inject(method = "onHitEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/arrow/ThrownTrident;doPostHurtEffects(Lnet/minecraft/world/entity/LivingEntity;)V"))
    private void buriedbrood$hit(EntityHitResult hit, CallbackInfo ci) {
        if (hit.getEntity() instanceof LivingEntity target) EmbeddedLogic.arrow((ThrownTrident) (Object) this, target, hit.getLocation());
    }
}
