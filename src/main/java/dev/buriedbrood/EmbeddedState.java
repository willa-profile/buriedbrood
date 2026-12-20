package dev.buriedbrood;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

public final class EmbeddedState {
    private static final String ROOT = "buriedbrood";
    private static final String ITEMS = "items";
    private static final String NEXT = "next";
    private static final String LAST = "last";
    private static final String PROGRESS = "progress";
    private static final String STAGE = "stage";
    private static final String REACTION_NEXT = "reactionNext";
    private static final String REACTION_START = "reactionStart";
    private static final String REACTION_VARIANT = "reactionVariant";
    private static final String REACTION_DURATION = "reactionDuration";
    private static final String REACTION_ITEM = "reactionItem";
    private final List<EmbeddedItem> items = new ArrayList<>();
    private long next;
    private long last;
    private int progress;
    private int stage;
    private long reactionNext = Long.MIN_VALUE, reactionStart = Long.MIN_VALUE;
    private int reactionVariant, reactionDuration;
    private long reactionItem = -1;

    private EmbeddedState() {}

    public static boolean present(Entity entity) { return entity.getPersistentData().contains(ROOT); }

    public static EmbeddedState read(Entity entity) {
        var state = new EmbeddedState();
        var root = entity.getPersistentData().getCompoundOrEmpty(ROOT);
        state.next = root.getLongOr(NEXT, 0L);
        state.last = root.getLongOr(LAST, Long.MIN_VALUE);
        state.progress = Math.max(0, root.getIntOr(PROGRESS, 0));
        state.stage = Math.max(1, Math.min(4, root.getIntOr(STAGE, 1)));
        state.reactionNext = root.getLongOr(REACTION_NEXT, Long.MIN_VALUE);
        state.reactionStart = root.getLongOr(REACTION_START, Long.MIN_VALUE);
        state.reactionVariant = Math.max(0, root.getIntOr(REACTION_VARIANT, 0));
        state.reactionDuration = Math.max(0, root.getIntOr(REACTION_DURATION, 0));
        state.reactionItem = root.getLongOr(REACTION_ITEM, -1L);
        var ops = entity.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        ListTag list = root.getListOrEmpty(ITEMS);
        for (int i = 0; i < list.size(); i++) {
            list.getCompound(i).ifPresent(tag -> {
                ItemStack stack = tag.read("stack", ItemStack.CODEC, ops).orElse(ItemStack.EMPTY);
                int required = Math.max(1, tag.getIntOr("required", 2));
                int done = Math.max(0, tag.getIntOr("progress", 0));
                if (!stack.isEmpty() && done < required) {
                    long id = tag.getLongOr("id", -1L);
                    if (id < 0) id = state.next++;
                    if (id < Long.MAX_VALUE) state.next = Math.max(state.next, id + 1);
                    var placement = tag.getCompound("placement").map(EmbeddedPlacement::read).orElse(null);
                    state.items.add(new EmbeddedItem(stack, required, done, id, placement, tag.getDoubleOr("depth", .18), tag.getDoubleOr("resistance", .28)));
                }
            });
        }
        return state;
    }

    public void save(Entity entity) {
        var root = new CompoundTag();
        root.putInt(PROGRESS, progress); root.putInt(STAGE, stage); root.putLong(NEXT, next); root.putLong(LAST, last);
        root.putLong(REACTION_NEXT, reactionNext); root.putLong(REACTION_START, reactionStart); root.putInt(REACTION_VARIANT, reactionVariant); root.putInt(REACTION_DURATION, reactionDuration); root.putLong(REACTION_ITEM, reactionItem);
        var ops = entity.registryAccess().createSerializationContext(net.minecraft.nbt.NbtOps.INSTANCE);
        var list = new ListTag();
        for (var item : items) {
            var tag = new CompoundTag();
            tag.store("stack", ItemStack.CODEC, ops, item.stack());
            tag.putInt("required", item.required()); tag.putInt("progress", item.progress()); tag.putLong("id", item.id());
            tag.putDouble("depth", item.depth()); tag.putDouble("resistance", item.resistance());
            if (item.placement() != null) tag.put("placement", item.placement().save());
            list.add(tag);
        }
        root.put(ITEMS, list); entity.getPersistentData().put(ROOT, root);
    }

    public List<EmbeddedItem> items() { return List.copyOf(items); }
    public int progress() { return progress; }
    public int stage() { return stage; }
    public long last() { return last; }
    public long next() { return next; }
    public long reactionNext() { return reactionNext; }
    public long reactionStart() { return reactionStart; }
    public int reactionVariant() { return reactionVariant; }
    public int reactionDuration() { return reactionDuration; }
    public long reactionItem() { return reactionItem; }
    public void reaction(long next, long start, int variant, int duration, long item) { reactionNext = next; reactionStart = start; reactionVariant = variant; reactionDuration = duration; reactionItem = item; }
    public void setLast(long value) { last = value; }
    public void setStage(int value) { stage = value; }
    public void addProgress(int value) { progress = (int) Math.min(Integer.MAX_VALUE, (long) progress + value); }

    public boolean add(ItemStack stack, int required) { return add(stack, required, null); }

    public boolean add(ItemStack stack, int required, EmbeddedPlacement placement) { return add(stack, required, placement, .18, .28); }

    public boolean add(ItemStack stack, int required, EmbeddedPlacement placement, double depth, double resistance) {
        if (stack.isEmpty() || items.size() >= ModConfig.VALUES.maxEmbedded.get()) return false;
        items.add(new EmbeddedItem(stack.copyWithCount(1), required, 0, next++, placement, depth, resistance));
        return true;
    }

    public Optional<EmbeddedItem> advance(long id) {
        for (int i = 0; i < items.size(); i++) {
            var item = items.get(i);
            if (item.id() != id) continue;
            if (item.complete()) { items.remove(i); return Optional.of(item); }
            var updated = item.advance();
            if (updated.complete()) items.remove(i); else items.set(i, updated);
            return Optional.of(updated);
        }
        return Optional.empty();
    }

    public Optional<EmbeddedItem> selected() { return items.stream().findFirst(); }

    public List<ItemStack> drain() {
        return EmbeddedRules.drainOnce(items).stream().map(EmbeddedItem::copyStack).toList();
    }

    /**
     * Persists the empty state before returning the detached stacks. Both the
     * death-drop event and the entity-leave event use this method, so whichever
     * runs first consumes the stored items and the second becomes a no-op.
     */
    public static List<ItemStack> drainForDrops(LivingEntity entity) {
        var state = read(entity);
        if (state.items.isEmpty()) return List.of();
        var copies = state.drain();
        state.save(entity);
        EmbeddedSync.send(entity, state);
        return copies;
    }

    public static void dropAll(LivingEntity entity) {
        for (var stack : drainForDrops(entity)) {
            var item = new net.minecraft.world.entity.item.ItemEntity(entity.level(), entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(), stack);
            item.setDefaultPickUpDelay();
            entity.level().addFreshEntity(item);
        }
    }
}
