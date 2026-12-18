package dev.buriedbrood.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.buriedbrood.PhysicsClient;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Forge 26.3 has no world-feature submission event; use the vanilla feature collector, not an ItemEntity. */
@Mixin(LevelRenderer.class)
public abstract class LevelRendererMixin {
    @Inject(method = "submitFeatures", at = @At("HEAD"))
    private void buriedbrood$worldItems(LevelRenderState state, SubmitNodeCollector collector, boolean outline, CallbackInfo ci) {
        PhysicsClient.render(new PoseStack(), collector, state);
    }
}
