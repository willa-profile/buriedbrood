package dev.buriedbrood;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** One atomic owner per extraction session. Progress is persistent; interruption never removes an item. */
public final class ExtractionManager {
    private static final Map<UUID, Session> PLAYERS = new HashMap<>();
    private static final Map<Key, UUID> OWNERS = new HashMap<>();

    private record Key(boolean block, BlockPos pos, int entity, long item) {}

    private static final class Session {
        final ServerPlayer player;
        final ServerLevel level;
        final Key key;
        final ItemStack stack;
        final Vec3 point;
        final Vec3 direction;
        final double depth, resistance;
        final ExtractionProfile.Weapon weapon;
        final ExtractionProfile.Target target;
        final ExtractionProfile.Material material;
        int duration, progress, required, previous, attempt;
        boolean twoHanded, brace, finishing, animationActive;
        long start;
        ExtractionAnimation.Action action;

        Session(ServerPlayer player, ServerLevel level, Key key, ItemStack stack, Vec3 point, Vec3 direction,
                double depth, double resistance, ExtractionProfile.Weapon weapon,
                ExtractionProfile.Target target, ExtractionProfile.Material material) {
            this.player = player;
            this.level = level;
            this.key = key;
            this.stack = stack.copy();
            this.point = point;
            this.direction = direction;
            this.depth = depth;
            this.resistance = resistance;
            this.weapon = weapon;
            this.target = target;
            this.material = material;
        }
    }

    private ExtractionManager() {}

    public static boolean busy(ServerPlayer player) { return PLAYERS.containsKey(player.getUUID()); }

    public static boolean interactEntity(ServerPlayer player, LivingEntity target) {
        if (!target.isAlive() || target.isDeadOrDying() || target.level().isClientSide()) return false;
        if (ModConfig.VALUES.extractionShift.get() && !player.isSecondaryUseActive()) return false;
        if (!player.getMainHandItem().isEmpty()) return false;
        var state = EmbeddedState.read(target);
        var item = state.selected().orElse(null);
        if (item == null || player.distanceToSqr(target) > 36) return false;

        var key = new Key(false, BlockPos.ZERO, target.getId(), item.id());
        var existing = PLAYERS.get(player.getUUID());
        boolean holdable = target instanceof net.minecraft.world.entity.Mob;
        if (holdable && !MobHoldManager.canStart(target, player.getUUID(), item.id())) {
            MobHoldManager.reject(player, target);
            return true;
        }
        if (existing != null && !existing.key.equals(key)) return true;
        long now = target.level().getGameTime();
        if (state.last() != Long.MIN_VALUE && now - state.last() < ModConfig.VALUES.extractionCooldown.get()) return true;
        var owner = OWNERS.get(key);
        if (owner != null && !owner.equals(player.getUUID())) return true;

        boolean deep = ExtractionProfile.deep(item.depth());
        if (deep && ModConfig.VALUES.deepRequiresOffhand.get() && !player.getOffhandItem().isEmpty()) {
            player.sendOverlayMessage(Component.translatable("message.buriedbrood.free_offhand"));
            return true;
        }
        var placement = item.placement() == null
                ? EmbeddedPlacement.fallback(item.id(), EmbeddedLogic.kind(item.stack()))
                : item.placement();
        Vec3 point = worldPoint(target, placement.point());
        if (holdable) {
            double maxRange = ExtractionStepBack.effectiveMaxRange(ExtractionStepBack.targetDistance(), ModConfig.VALUES.extractMaxRange.get());
            if (ExtractionStepBack.horizontalDistance(player.position(), point) > maxRange) return false;
        }
        Vec3 direction = placement.direction().yRot(-target.getVisualRotationYInDegrees() * (float) (Math.PI / 180));
        Session session = existing;
        if (session == null) {
            session = new Session(player, (ServerLevel) target.level(), key, item.copyStack(), point, direction,
                    item.depth(), item.resistance(), ExtractionProfile.weapon(item.stack()),
                    ExtractionProfile.target(target), ExtractionProfile.entityMaterial(target, placement));
        }

        int previous = item.progress();
        boolean finishing = previous + 1 >= item.required();
        if (!finishing) {
            var updated = state.advance(item.id()).orElse(null);
            if (updated == null) return false;
            // This is the first point at which the interaction is known to be successful.
            if (holdable && !MobHoldManager.startOrTouch(player, target, item.id(), now)) return true;
            state.setLast(now);
            state.save(target);
            EmbeddedSync.send(target, state);
            player.sendOverlayMessage(Component.translatable("message.buriedbrood.extraction_progress",
                    updated.progress(), updated.required(), state.items().size()));
            session.progress = updated.progress();
        } else {
            if (holdable && !MobHoldManager.startOrTouch(player, target, item.id(), now)) return true;
            state.setLast(now);
            state.save(target);
            EmbeddedSync.send(target, state);
            session.progress = previous;
        }
        session.required = item.required();
        session.previous = previous;
        session.finishing = finishing;
        session.attempt = previous + 1;
        session.twoHanded = GripProfile.twoHanded(session.stack, session.depth) && (deep || player.getOffhandItem().isEmpty());
        session.brace = ExtractionProfile.brace(session.target, session.depth) && player.onGround();
        session.action = ExtractionProfile.action(session.attempt, finishing, deep);
        begin(session, now, existing == null ? PhysicsSync.Phase.START : PhysicsSync.Phase.PULSE);
        MobReactions.onExtraction(target, item.id());
        return true;
    }

    public static boolean interactBlock(ServerPlayer player, BlockPos pos, Vec3 hit) {
        if (!(player.level() instanceof ServerLevel level) || !player.getMainHandItem().isEmpty() || !player.isAlive()) return false;
        var entries = BlockEmbeds.get(level).at(pos);
        if (entries.isEmpty()) return false;
        BlockEmbedded selected = null;
        double best = 1.2 * 1.2;
        for (var entry : entries) {
            var key = new Key(true, pos.immutable(), -1, entry.id());
            var owner = OWNERS.get(key);
            double distance = entry.worldPoint().distanceToSqr(hit);
            if (distance < best && (owner == null || owner.equals(player.getUUID()))) {
                selected = entry;
                best = distance;
            }
        }
        if (selected == null) return false;
        if (player.distanceToSqr(selected.worldPoint()) > 36) return false;
        var key = new Key(true, pos.immutable(), -1, selected.id());
        var existing = PLAYERS.get(player.getUUID());
        if (existing != null && !existing.key.equals(key)) return true;
        long now = level.getGameTime();
        if (selected.last() != Long.MIN_VALUE && now - selected.last() < ModConfig.VALUES.extractionCooldown.get()) return true;
        double depth = selected.difficulty();
        boolean deep = ExtractionProfile.deep(depth);
        if (deep && ModConfig.VALUES.deepRequiresOffhand.get() && !player.getOffhandItem().isEmpty()) {
            player.sendOverlayMessage(Component.translatable("message.buriedbrood.free_offhand"));
            return true;
        }
        Session session = existing;
        if (session == null) {
            session = new Session(player, level, key, selected.stack(), selected.worldPoint(), selected.direction(), depth,
                    ExtractionProfile.blockResistance(selected.material(), selected.depth()),
                    ExtractionProfile.weapon(selected.stack()), ExtractionProfile.Target.BLOCK,
                    ExtractionProfile.blockMaterial(selected.material()));
        }
        int previous = selected.progress();
        boolean finishing = previous + 1 >= selected.required();
        var data = BlockEmbeds.get(level);
        if (!finishing) {
            var updated = data.progress(selected.id(), true, now).orElse(null);
            if (updated == null) return false;
            session.progress = updated.progress();
            PhysicsSync.sendBlock(level, pos);
            player.sendOverlayMessage(Component.translatable("message.buriedbrood.extraction_progress",
                    updated.progress(), updated.required(), entries.size()));
        } else {
            data.progress(selected.id(), false, now);
            session.progress = previous;
            PhysicsSync.sendBlock(level, pos);
        }
        session.required = selected.required();
        session.previous = previous;
        session.finishing = finishing;
        session.attempt = previous + 1;
        session.twoHanded = GripProfile.twoHanded(session.stack, depth) && (deep || player.getOffhandItem().isEmpty());
        session.brace = ExtractionProfile.brace(session.target, depth) && player.onGround();
        session.action = ExtractionProfile.action(session.attempt, finishing, deep);
        begin(session, now, existing == null ? PhysicsSync.Phase.START : PhysicsSync.Phase.PULSE);
        return true;
    }

    private static void begin(Session session, long now, PhysicsSync.Phase phase) {
        session.start = now;
        session.animationActive = true;
        session.duration = Math.min(100, ModConfig.VALUES.extractionDuration.get()
                + (ExtractionProfile.deep(session.depth) ? 8 : 0)
                + (session.action == ExtractionAnimation.Action.SLIP ? 4 : 0));
        PLAYERS.put(session.player.getUUID(), session);
        OWNERS.put(session.key, session.player.getUUID());
        var packet = packet(session, phase);
        if (!session.key.block() && session.level.getEntity(session.key.entity()) instanceof LivingEntity target) {
            MobHoldManager.rememberPacket(target, packet);
        }
        PhysicsSync.extraction(session.level, packet);
        Vec3 point = point(session);
        session.level.playSound(null, point.x, point.y, point.z, SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS,
                0.30f, session.action == ExtractionAnimation.Action.SLIP ? .65f : .82f);
    }

    public static void tick(ServerPlayer player) {
        var session = PLAYERS.get(player.getUUID());
        if (session == null) return;
        if (!player.isAlive() || player.level() != session.level || !valid(session)
                || !player.getMainHandItem().isEmpty() || player.isUsingItem()) {
            cancel(player, player.isAlive() ? MobHoldManager.Reason.CANCELLED : MobHoldManager.Reason.DEATH);
            return;
        }

        if (session.key.block()) {
            if (player.distanceToSqr(point(session)) > 49) {
                cancel(player, MobHoldManager.Reason.CANCELLED);
                return;
            }
        } else {
            var entity = session.level.getEntity(session.key.entity());
            if (!(entity instanceof LivingEntity target)) {
                cancel(player, MobHoldManager.Reason.CANCELLED);
                return;
            }
            Vec3 point = point(session);
            if (target instanceof net.minecraft.world.entity.Mob) {
                if (!MobHoldManager.isHeldBy(target, player.getUUID())) {
                    cancel(player, MobHoldManager.Reason.CANCELLED);
                    return;
                }
                double maxRange = ExtractionStepBack.effectiveMaxRange(ExtractionStepBack.targetDistance(), ModConfig.VALUES.extractMaxRange.get());
                if (ExtractionStepBack.horizontalDistance(player.position(), point) > maxRange) {
                    cancel(player, MobHoldManager.Reason.CANCELLED);
                    return;
                }
                if (MobHoldManager.timedOut(MobHoldManager.lastInteraction(target), session.level.getGameTime(),
                        ModConfig.VALUES.holdTimeoutTicks.get())) {
                    cancel(player, MobHoldManager.Reason.TIMEOUT);
                    return;
                }
                // Only a successful, still-embedded mob session can trigger the player-side step-back.
                ExtractionStepBack.tick(player, point, session.level.getGameTime());
            } else if (player.distanceToSqr(point) > 49) {
                cancel(player, MobHoldManager.Reason.CANCELLED);
                return;
            }
        }

        if (!session.animationActive || session.level.getGameTime() - session.start < session.duration) return;
        if (!session.finishing) {
            var release = packet(session, PhysicsSync.Phase.RELEASE);
            PhysicsSync.extraction(session.level, release);
            if (session.key.block()) finishMap(player);
            else if (session.level.getEntity(session.key.entity()) instanceof net.minecraft.world.entity.Mob target
                    && MobHoldManager.isHeldBy(target, player.getUUID())) {
                session.animationActive = false;
                MobHoldManager.rememberPacket(target, release);
            } else finishMap(player);
            return;
        }

        if (session.key.block()) {
            var data = BlockEmbeds.get(session.level);
            var item = data.find(session.key.item()).orElse(null);
            if (item == null || !ItemStack.isSameItemSameComponents(item.stack(), session.stack)
                    || item.progress() + 1 != item.required()) {
                cancel(player);
                return;
            }
            data.remove(item.id());
            PhysicsSync.sendBlock(session.level, item.pos());
            give(player, item.stack(), item.worldPoint());
        } else {
            var target = session.level.getEntity(session.key.entity());
            if (!(target instanceof LivingEntity living)) {
                cancel(player);
                return;
            }
            var state = EmbeddedState.read(living);
            var item = state.items().stream().filter(entry -> entry.id() == session.key.item()).findFirst().orElse(null);
            if (item == null || !ItemStack.isSameItemSameComponents(item.stack(), session.stack)
                    || item.progress() + 1 != item.required()) {
                cancel(player);
                return;
            }
            var updated = state.advance(item.id()).orElse(null);
            if (updated == null || !updated.complete()) {
                cancel(player);
                return;
            }
            state.setLast(session.level.getGameTime());
            state.save(living);
            EmbeddedSync.send(living, state);
            Vec3 dropPoint = living.position().add(0, living.getBbHeight() * .5, 0);
            if (session.weapon == ExtractionProfile.Weapon.ARROW) giveToInventory(player, updated.copyStack(), dropPoint, state.items().size());
            else give(player, updated.copyStack(), dropPoint);
            MobHoldManager.release(living, MobHoldManager.Reason.COMPLETED, false);
        }
        session.progress = session.required;
        PhysicsSync.extraction(session.level, packet(session, PhysicsSync.Phase.FINISH));
        finishMap(player);
    }

    private static void give(ServerPlayer player, ItemStack stack, Vec3 point) {
        if (!(player.getMainHandItem().isEmpty() && player.getInventory().add(player.getInventory().getSelectedSlot(), stack.copy()))
                && !player.getInventory().add(stack.copy())) {
            var drop = new net.minecraft.world.entity.item.ItemEntity(player.level(), point.x, point.y, point.z, stack.copy());
            drop.setDefaultPickUpDelay();
            player.level().addFreshEntity(drop);
        }
        player.sendOverlayMessage(Component.translatable("message.buriedbrood.extracted", stack.getHoverName(), ""));
    }

    private static void giveToInventory(ServerPlayer player, ItemStack stack, Vec3 point, int remaining) {
        if (!player.getInventory().add(stack.copy())) {
            var drop = new net.minecraft.world.entity.item.ItemEntity(player.level(), point.x, point.y, point.z, stack.copy());
            drop.setDefaultPickUpDelay();
            player.level().addFreshEntity(drop);
        }
        player.sendOverlayMessage(Component.translatable("message.buriedbrood.extracted", stack.getHoverName(), remaining));
    }

    private static boolean valid(Session session) {
        if (session.key.block()) {
            var level = session.level;
            var pos = session.key.pos();
            var state = level.getBlockState(pos);
            return !state.getCollisionShape(level, pos).isEmpty() && BlockEmbeds.get(level).find(session.key.item()).isPresent();
        }
        var target = session.level.getEntity(session.key.entity());
        return target instanceof LivingEntity living && living.isAlive() && !living.isDeadOrDying()
                && EmbeddedState.read(living).items().stream().anyMatch(item -> item.id() == session.key.item());
    }

    public static void cancel(ServerPlayer player) { cancel(player, MobHoldManager.Reason.CANCELLED); }

    public static void cancel(ServerPlayer player, MobHoldManager.Reason reason) {
        var session = PLAYERS.get(player.getUUID());
        if (session == null) {
            MobHoldManager.releaseByPlayer(player, reason);
            ExtractionStepBack.clear(player);
            return;
        }
        if (session.finishing) {
            if (session.key.block()) {
                BlockEmbeds.get(session.level).clearCooldown(session.key.item(), session.start);
            } else if (session.level.getEntity(session.key.entity()) instanceof LivingEntity target) {
                var state = EmbeddedState.read(target);
                if (state.last() == session.start) {
                    state.setLast(Long.MIN_VALUE);
                    state.save(target);
                }
            }
        }
        if (!session.key.block() && session.level.getEntity(session.key.entity()) instanceof LivingEntity target) {
            MobHoldManager.release(target, reason, false);
        } else if (!session.key.block()) {
            MobHoldManager.releaseByPlayer(player, reason);
        }
        if (player.level() == session.level) PhysicsSync.extraction(session.level, packet(session, PhysicsSync.Phase.CANCEL));
        else PhysicsSync.toPlayer(player, packet(session, PhysicsSync.Phase.CANCEL));
        finishMap(player);
    }

    public static void cancel(ServerLevel level, BlockPos pos) {
        for (var session : java.util.List.copyOf(PLAYERS.values())) {
            if (session.level == level && session.key.block() && session.key.pos().equals(pos)) cancel(session.player);
        }
    }

    public static void cancelEntity(ServerLevel level, LivingEntity target) {
        cancelEntity(level, target, MobHoldManager.Reason.CANCELLED);
    }

    public static void cancelEntity(ServerLevel level, LivingEntity target, MobHoldManager.Reason reason) {
        boolean found = false;
        for (var session : java.util.List.copyOf(PLAYERS.values())) {
            if (session.level == level && !session.key.block() && session.key.entity() == target.getId()) {
                found = true;
                cancel(session.player, reason);
            }
        }
        if (!found) MobHoldManager.release(target, reason);
    }

    private static void finishMap(ServerPlayer player) {
        var session = PLAYERS.remove(player.getUUID());
        if (session != null) OWNERS.remove(session.key, player.getUUID());
        ExtractionStepBack.clear(player);
    }

    public static void snapshotBlock(ServerPlayer player, BlockPos pos) {
        for (var session : PLAYERS.values()) {
            if (session.level == player.level() && session.key.block() && session.key.pos().equals(pos)) {
                PhysicsSync.toPlayer(player, packet(session, session.animationActive ? PhysicsSync.Phase.START : PhysicsSync.Phase.RELEASE));
            }
        }
    }

    public static void snapshotEntity(ServerPlayer player, LivingEntity target) {
        for (var session : PLAYERS.values()) {
            if (session.level == player.level() && !session.key.block() && session.key.entity() == target.getId()) {
                PhysicsSync.toPlayer(player, packet(session, session.animationActive ? PhysicsSync.Phase.START : PhysicsSync.Phase.RELEASE));
                return;
            }
        }
        MobHoldManager.snapshot(player, target);
    }

    private static Vec3 point(Session session) {
        if (session.key.block()) return session.point;
        var entity = session.level.getEntity(session.key.entity());
        if (!(entity instanceof LivingEntity target)) return session.point;
        var item = EmbeddedState.read(target).items().stream().filter(entry -> entry.id() == session.key.item()).findFirst().orElse(null);
        return item == null || item.placement() == null ? session.point : worldPoint(target, item.placement().point());
    }

    public static void tickAll() {
        for (var player : java.util.List.copyOf(PLAYERS.keySet())) {
            var session = PLAYERS.get(player);
            if (session != null) tick(session.player);
        }
    }

    public static void clear() {
        PLAYERS.clear();
        OWNERS.clear();
        MobHoldManager.clear();
        ExtractionStepBack.clearAll();
    }

    public static PhysicsSync.ExtractionPacket packet(Session session, PhysicsSync.Phase phase) {
        var context = new ExtractionAnimation.Context(session.weapon, session.target, session.material,
                session.depth, session.resistance, session.progress, session.required, session.previous,
                session.attempt, session.twoHanded, session.brace, session.finishing, session.action);
        boolean held = !session.key.block()
                && session.level.getEntity(session.key.entity()) instanceof LivingEntity target
                && MobHoldManager.isHeldBy(target, session.player.getUUID());
        return new PhysicsSync.ExtractionPacket(session.key.block(), session.key.pos(), session.key.entity(),
                session.key.item(), session.player.getUUID(), session.stack, point(session), session.direction,
                session.depth, session.resistance, session.duration, session.start, phase, context, held);
    }

    public static Vec3 worldPoint(LivingEntity target, Vec3 point) {
        var box = target.getBoundingBox();
        return new Vec3(target.getX() + point.x * box.getXsize(), box.minY + point.y * box.getYsize(),
                target.getZ() + point.z * box.getZsize()).subtract(target.position())
                .yRot(-target.getVisualRotationYInDegrees() * (float) (Math.PI / 180)).add(target.position());
    }
}
