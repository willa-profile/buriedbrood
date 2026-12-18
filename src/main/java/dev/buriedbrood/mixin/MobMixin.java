package dev.buriedbrood.mixin;

import dev.buriedbrood.MobHoldManager;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Applies the hold after goal, navigation and move-control ticks but before travel. */
@Mixin(Mob.class)
public abstract class MobMixin {
    @Inject(method = "serverAiStep", at = @At("TAIL"))
    private void buriedbrood$enforceExtractionHold(CallbackInfo ci) {
        MobHoldManager.enforceMovement((Mob) (Object) this);
    }
}
