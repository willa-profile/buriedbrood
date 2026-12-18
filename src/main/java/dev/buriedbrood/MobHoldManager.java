package dev.buriedbrood;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.MeleeAttackGoal;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.phys.Vec3;

/** Server-owned per-mob extraction hold and movement suppression. */
public final class MobHoldManager {
    public enum Reason { COMPLETED, CANCELLED, TIMEOUT, DEATH, DAMAGE, DISCONNECT, UNLOAD }

    private record Hold(UUID holder, long item, long start, long lastInteraction, int entityId,
                        ServerLevel level, ServerPlayer player, PhysicsSync.ExtractionPacket snapshot) {}

    private static final Map<UUID, Hold> HOLDS = new HashMap<>();

    private MobHoldManager() {}

    public static boolean isHeld(LivingEntity target) {
        return target != null && HOLDS.containsKey(target.getUUID());
    }

    public static boolean isHeldBy(LivingEntity target, UUID player) {
        if (target == null || player == null) return false;
        var hold = HOLDS.get(target.getUUID());
        return hold != null && hold.holder().equals(player);
    }

    public static boolean isHeldByOther(LivingEntity target, UUID player) {
        if (target == null || player == null) return false;
        var hold = HOLDS.get(target.getUUID());
        return hold != null && !hold.holder().equals(player);
    }

    public static UUID holderOf(LivingEntity target) {
        if (target == null) return null;
        var hold = HOLDS.get(target.getUUID());
        return hold == null ? null : hold.holder();
    }

    public static long lastInteraction(LivingEntity target) {
        if (target == null) return Long.MIN_VALUE;
        var hold = HOLDS.get(target.getUUID());
        return hold == null ? Long.MIN_VALUE : hold.lastInteraction();
    }

    /** Damage interrupts only when its responsible entity is not the holder; ownerless damage is external. */
    public static boolean isNonHolderDamage(UUID holder, UUID damageOwner) {
        return holder == null || damageOwner == null || !holder.equals(damageOwner);
    }

    /** Late tracking snapshot for a mob whose animation pulse has ended but whose hold remains active. */
    public static void snapshot(ServerPlayer player, LivingEntity target) {
        if (player == null || target == null) return;
        var hold = HOLDS.get(target.getUUID());
        if (hold == null || hold.snapshot() == null || hold.level() != player.level()) return;
        PhysicsSync.toPlayer(player, hold.snapshot().withHold(true, PhysicsSync.Phase.RELEASE));
    }

    /** True only when the mob is free or already held for this player and item. */
    public static boolean canStart(LivingEntity target, UUID player, long item) {
        if (target == null || player == null) return false;
        var hold = HOLDS.get(target.getUUID());
        return hold == null || canStart(hold.holder(), hold.item(), player, item);
    }

    /** Pure ownership checks kept independent of the world for unit tests. */
    public static boolean canStart(UUID existingHolder, UUID player) {
        return existingHolder == null || existingHolder.equals(player);
    }

    public static boolean canStart(UUID existingHolder, long existingItem, UUID player, long item) {
        return existingHolder == null || (existingHolder.equals(player) && existingItem == item);
    }

    /** Movement goals are suppressed except for the attack goal. */
    public static boolean shouldStopMoveGoal(boolean running, boolean hasMoveFlag, boolean meleeAttackGoal) {
        return running && hasMoveFlag && !meleeAttackGoal;
    }

    public static boolean timedOut(long lastInteraction, long now, int timeoutTicks) {
        return now - lastInteraction >= Math.max(1, timeoutTicks);
    }

    /**
     * Start after a successful extraction interaction or refresh its activity
     * tick. Server interaction handlers run on the main thread, so checking and
     * updating this UUID-keyed map is atomic relative to competing players.
     */
    public static boolean startOrTouch(ServerPlayer player, LivingEntity target, long item, long now) {
        var existing = HOLDS.get(target.getUUID());
        if (existing != null && (!existing.holder().equals(player.getUUID()) || existing.item() != item)) return false;
        if (existing == null) {
            HOLDS.put(target.getUUID(), new Hold(player.getUUID(), item, now, now, target.getId(),
                    (ServerLevel) target.level(), player, null));
        } else {
            HOLDS.put(target.getUUID(), new Hold(existing.holder(), existing.item(), existing.start(), now,
                    existing.entityId(), existing.level(), player, existing.snapshot()));
        }
        return true;
    }

    /** Keep the last extraction packet so observers joining between interaction pulses get hold state. */
    public static void rememberPacket(LivingEntity target, PhysicsSync.ExtractionPacket packet) {
        if (target == null || packet == null) return;
        var hold = HOLDS.get(target.getUUID());
        if (hold == null || !hold.holder().equals(packet.player()) || hold.item() != packet.item()) return;
        HOLDS.put(target.getUUID(), new Hold(hold.holder(), hold.item(), hold.start(), hold.lastInteraction(),
                hold.entityId(), hold.level(), hold.player(), packet));
    }

    /** Rejects another extractor with feedback without changing progress or hold ownership. */
    public static void reject(ServerPlayer player, LivingEntity target) {
        player.sendOverlayMessage(Component.translatable("message.buriedbrood.mob_held"));
        target.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_PICKUP,
                SoundSource.PLAYERS, 0.4f, 0.55f);
    }

    public static boolean release(LivingEntity target, Reason reason) {
        return release(target, reason, true);
    }

    /** Release with optional state packet; ExtractionManager sends its current animation packet when it owns a session. */
    public static boolean release(LivingEntity target, Reason reason, boolean sendState) {
        if (target == null) return false;
        var hold = HOLDS.remove(target.getUUID());
        if (hold == null) return false;
        if (sendState) sendReleaseState(hold, reason);
        notifyRelease(hold, target, reason);
        return true;
    }

    public static void releaseByPlayer(ServerPlayer player, Reason reason) {
        if (player == null) return;
        var entries = java.util.List.copyOf(HOLDS.entrySet());
        for (var entry : entries) {
            var hold = entry.getValue();
            if (!hold.holder().equals(player.getUUID())) continue;
            HOLDS.remove(entry.getKey(), hold);
            sendReleaseState(hold, reason);
            notifyRelease(hold, hold.level().getEntity(hold.entityId()) instanceof LivingEntity living ? living : null, reason);
        }
    }

    private static void sendReleaseState(Hold hold, Reason reason) {
        var cached = hold.snapshot();
        if (cached == null) return;
        var phase = reason == Reason.COMPLETED ? PhysicsSync.Phase.FINISH : PhysicsSync.Phase.CANCEL;
        PhysicsSync.extraction(hold.level(), cached.withHold(false, phase));
    }

    private static void notifyRelease(Hold hold, LivingEntity target, Reason reason) {
        if (reason == Reason.COMPLETED) return;
        var player = hold.player();
        if (player != null && player.connection != null) {
            player.sendOverlayMessage(Component.translatable("message.buriedbrood.hold_released"));
        }
        var point = target == null ? (hold.snapshot() == null ? Vec3.ZERO : hold.snapshot().point())
                : new Vec3(target.getX(), target.getY(), target.getZ());
        hold.level().playSound(null, point.x, point.y, point.z, SoundEvents.BLOCK_CHEST_OPEN,
                SoundSource.PLAYERS, 0.35f, 1.4f);
    }

    /** Called from the server tick to release stale, invalid or timed-out holds. */
    public static void tickAll(ServerLevel level) {
        if (level == null) return;
        long now = level.getGameTime();
        for (var entry : java.util.List.copyOf(HOLDS.entrySet())) {
            var hold = entry.getValue();
            if (hold.level() != level) continue;
            Entity raw = level.getEntity(hold.entityId());
            if (!(raw instanceof LivingEntity target) || !target.getUUID().equals(entry.getKey())) {
                releaseMissing(entry.getKey(), hold, Reason.UNLOAD);
                continue;
            }
            if (!target.isAlive() || target.isDeadOrDying() || target.isRemoved()) {
                ExtractionManager.cancelEntity(level, target, Reason.DEATH);
                continue;
            }
            var player = hold.player();
            if (player == null || player.connection == null) {
                release(target, Reason.DISCONNECT);
                continue;
            }
            if (!player.isAlive() || player.level() != level || !player.getMainHandItem().isEmpty() || player.isUsingItem()) {
                ExtractionManager.cancel(player, player.isAlive() ? Reason.CANCELLED : Reason.DEATH);
                continue;
            }
            Vec3 point = extractionPoint(target, hold.item());
            double targetDistance = ExtractionStepBack.targetDistance();
            double maxRange = ExtractionStepBack.effectiveMaxRange(targetDistance, ModConfig.VALUES.extractMaxRange.get());
            if (ExtractionStepBack.horizontalDistance(player.position(), point) > maxRange) {
                ExtractionManager.cancel(player, Reason.CANCELLED);
                continue;
            }
            if (timedOut(hold.lastInteraction(), now, ModConfig.VALUES.holdTimeoutTicks.get())) {
                ExtractionManager.cancel(player, Reason.TIMEOUT);
                continue;
            }
            if (now > hold.start() && (now - hold.start()) % 40 == 0) {
                level.playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_PICKUP,
                        SoundSource.PLAYERS, 0.12f, 0.72f);
            }
        }
    }

    private static void releaseMissing(UUID mob, Hold hold, Reason reason) {
        if (!HOLDS.remove(mob, hold)) return;
        sendReleaseState(hold, reason);
        notifyRelease(hold, null, reason);
    }

    public static Vec3 extractionPoint(LivingEntity target, long itemId) {
        var item = EmbeddedState.read(target).items().stream().filter(entry -> entry.id() == itemId).findFirst().orElse(null);
        if (item == null || item.placement() == null) return target.position().add(0, target.getBbHeight() * 0.5, 0);
        return ExtractionManager.worldPoint(target, item.placement().point());
    }

    /** Post-goal movement enforcement, injected at the end of serverAiStep. */
    public static void enforceMovement(Mob mob) {
        if (mob == null || mob.level().isClientSide() || !HOLDS.containsKey(mob.getUUID())) return;
        boolean meleeRunning = false;
        for (WrappedGoal wrapped : mob.goalSelector.getAvailableGoals()) {
            boolean melee = wrapped.getGoal() instanceof MeleeAttackGoal;
            if (melee && wrapped.isRunning()) meleeRunning = true;
            if (shouldStopMoveGoal(wrapped.isRunning(), wrapped.getFlags().contains(Goal.Flag.MOVE), melee)) wrapped.stop();
        }
        // Keep the melee path alive so MeleeAttackGoal can continue aiming and attacking.
        // Clear only AI-generated commands; preserve delta movement so external knockback
        // and the mob's ordinary vertical/buoyancy physics remain intact.
        if (!meleeRunning) mob.getNavigation().stop();
        mob.getMoveControl().setWait();
        mob.setSpeed(0);
        mob.setXxa(0);
        mob.setZza(0);
    }

    public static void clear() {
        HOLDS.clear();
    }
}
