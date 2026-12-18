package dev.buriedbrood;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;

/** Cosmetic, server-timed reactions. Never edits or removes an embedded item. */
public final class MobReactions {
    private MobReactions() {}

    public static void onEmbed(LivingEntity target, long item) { if (target.level() instanceof ServerLevel level) trigger(target, item, level.getGameTime() + 4, false); }

    public static void onExtraction(LivingEntity target, long item) {
        if (!(target.level() instanceof ServerLevel level)) return;
        var state = EmbeddedState.read(target); long now = level.getGameTime();
        if (state.reactionStart() == Long.MIN_VALUE || now - state.reactionStart() >= 28) trigger(target, item, now + 2, false);
    }

    public static void tick(LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level) || !ModConfig.VALUES.mobReactions.get() || !target.isAlive() || target.isDeadOrDying() || target.tickCount % 10 != 0 || !EmbeddedState.present(target)) return;
        var state = EmbeddedState.read(target); if (state.items().isEmpty()) return;
        long now = level.getGameTime();
        if (state.reactionNext() == Long.MIN_VALUE) { state.reaction(now + cooldown(target), state.reactionStart(), state.reactionVariant(), state.reactionDuration(), state.reactionItem()); state.save(target); return; }
        if (now >= state.reactionNext()) trigger(target, state.selected().orElseThrow().id(), now + 2, false);
    }

    public static boolean trigger(LivingEntity target, long item, long start, boolean force) {
        if (!(target.level() instanceof ServerLevel level) || !ModConfig.VALUES.mobReactions.get() || !target.isAlive() || target.isDeadOrDying()) return false;
        var state = EmbeddedState.read(target); var entry = state.items().stream().filter(i -> i.id() == item).findFirst().orElse(null); if (entry == null) return false;
        long now = level.getGameTime();
        if (!force && state.reactionStart() != Long.MIN_VALUE && now - state.reactionStart() < 28) return false;
        int variant = MobReaction.variant(item, target.getRandom().nextInt(4));
        if (variant == state.reactionVariant() && state.reactionStart() != Long.MIN_VALUE) variant = (variant + 1) % 4;
        int duration = MobReaction.duration(variant);
        state.reaction(now + cooldown(target), start, variant, duration, item); state.save(target);
        PhysicsSync.reaction(target, packet(target, entry, start, variant, duration)); return true;
    }

    public static void snapshot(ServerPlayer player, LivingEntity target) {
        if (!(target.level() instanceof ServerLevel level)) return;
        var state = EmbeddedState.read(target); if (state.items().isEmpty() || state.reactionStart() == Long.MIN_VALUE || level.getGameTime() - state.reactionStart() >= state.reactionDuration()) return;
        var entry = state.items().stream().filter(i -> i.id() == state.reactionItem()).findFirst().orElse(state.items().getFirst());
        PhysicsSync.reactionTo(player, packet(target, entry, state.reactionStart(), state.reactionVariant(), state.reactionDuration()));
    }

    private static PhysicsSync.ReactionPacket packet(LivingEntity target, EmbeddedItem item, long start, int variant, int duration) {
        var p = item.placement() == null ? EmbeddedPlacement.fallback(item.id(), EmbeddedLogic.kind(item.stack())) : item.placement();
        return new PhysicsSync.ReactionPacket(target.getId(), item.id(), start, duration, variant, ExtractionProfile.target(target), (float) p.point().x, (float) p.point().y);
    }

    private static int cooldown(LivingEntity target) { int min = Math.max(20, ModConfig.VALUES.reactionCooldownMin.get()); int max = Math.max(min, ModConfig.VALUES.reactionCooldownMax.get()); return min + target.getRandom().nextInt(max - min + 1); }
}
