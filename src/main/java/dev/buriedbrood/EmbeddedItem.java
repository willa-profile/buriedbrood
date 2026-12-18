package dev.buriedbrood;

import net.minecraft.world.item.ItemStack;

public record EmbeddedItem(ItemStack stack, int required, int progress, long id, EmbeddedPlacement placement, double depth, double resistance) {
    public EmbeddedItem {
        if (stack.isEmpty()) throw new IllegalArgumentException("Embedded stack must not be empty");
        stack = stack.copy();
        if (required < 1 || progress < 0 || progress > required || !Double.isFinite(depth) || !Double.isFinite(resistance)) throw new IllegalArgumentException("Invalid extraction progress");
        depth = ImpactPhysics.clamp(depth, 0, 1); resistance = ImpactPhysics.clamp(resistance, 0, 1);
    }
    public EmbeddedItem(ItemStack stack, int required, int progress, long id) { this(stack, required, progress, id, null, .18, .28); }
    public EmbeddedItem(ItemStack stack, int required, int progress, long id, EmbeddedPlacement placement) { this(stack, required, progress, id, placement, .18, .28); }
    public EmbeddedItem advance() { return new EmbeddedItem(stack, required, progress + 1, id, placement, depth, resistance); }
    public boolean complete() { return progress >= required; }
    @Override public ItemStack stack() { return stack.copy(); }
    public ItemStack copyStack() { return stack.copy(); }
}
