package dev.buriedbrood.mixin;

import net.minecraft.client.renderer.item.ItemStackRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ItemStackRenderState.class)
public interface ItemStackRenderStateAccessor {
    @Accessor("layers") ItemStackRenderState.LayerRenderState[] buriedbrood$layers();
    @Accessor("activeLayerCount") int buriedbrood$activeLayerCount();
}
