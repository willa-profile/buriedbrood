package dev.buriedbrood;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.event.entity.living.LivingConversionEvent;
import net.minecraftforge.event.entity.living.LivingDamageEvent;
import net.minecraftforge.event.entity.living.LivingDropsEvent;
import net.minecraftforge.event.entity.living.LivingEvent;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.player.PlayerInteractEvent;
import net.minecraftforge.event.level.BlockEvent;

public final class ServerEvents {
    private ServerEvents() {}

    public static void register() {
        EntityJoinLevelEvent.BUS.addListener(net.minecraftforge.eventbus.api.listener.Priority.LOWEST, ServerEvents::join);
        EntityLeaveLevelEvent.BUS.addListener(ServerEvents::leave);
        LivingEvent.LivingTickEvent.BUS.addListener(ServerEvents::tick);
        AttackEntityEvent.BUS.addListener(net.minecraftforge.eventbus.api.listener.Priority.LOWEST, ServerEvents::attack);
        LivingDamageEvent.BUS.addListener(net.minecraftforge.eventbus.api.listener.Priority.LOWEST, ServerEvents::damage);
        TickEvent.PlayerTickEvent.Post.BUS.addListener(ServerEvents::playerTick);
        TickEvent.ServerTickEvent.Post.BUS.addListener(event -> { PendingMelee.finishAll(); for (var level : event.server().getAllLevels()) MobHoldManager.tickAll(level); ExtractionManager.tickAll(); if (event.server().getTickCount() % 20 == 0) for (var level : event.server().getAllLevels()) validateBlocks(level); });
        PlayerInteractEvent.EntityInteractSpecific.BUS.addListener((java.util.function.Predicate<PlayerInteractEvent.EntityInteractSpecific>) ServerEvents::interact);
        PlayerInteractEvent.RightClickBlock.BUS.addListener((java.util.function.Predicate<PlayerInteractEvent.RightClickBlock>) ServerEvents::interactBlock);
        PlayerInteractEvent.LeftClickBlock.BUS.addListener((java.util.function.Predicate<PlayerInteractEvent.LeftClickBlock>) ServerEvents::hitBlock);
        PlayerEvent.StartTracking.BUS.addListener(ServerEvents::tracking);
        PlayerEvent.PlayerLoggedOutEvent.BUS.addListener(event -> { PendingMelee.clear(event.getEntity()); if (event.getEntity() instanceof ServerPlayer player) { ExtractionManager.cancel(player, MobHoldManager.Reason.DISCONNECT); MobHoldManager.releaseByPlayer(player, MobHoldManager.Reason.DISCONNECT); } });
        net.minecraftforge.event.level.ChunkWatchEvent.Watch.BUS.addListener(event -> { if (event.getLevel() instanceof ServerLevel level) for (var pos : BlockEmbeds.get(level).positions(event.getPos())) { PhysicsSync.snapshot(event.getPlayer(), pos); ExtractionManager.snapshotBlock(event.getPlayer(), pos); } });
        net.minecraftforge.event.level.ChunkWatchEvent.UnWatch.BUS.addListener(event -> { if (event.getLevel() instanceof ServerLevel level) for (var pos : BlockEmbeds.get(level).positions(event.getPos())) if (event.getPlayer().connection != null) PhysicsSync.CHANNEL.send(new PhysicsSync.BlockPacket(pos, java.util.List.of()), net.minecraftforge.network.PacketDistributor.PLAYER.with(event.getPlayer())); });
        PlayerEvent.PlayerChangedDimensionEvent.BUS.addListener(event -> { if (event.getEntity() instanceof ServerPlayer player) ExtractionManager.cancel(player, MobHoldManager.Reason.CANCELLED); });
        LivingConversionEvent.Post.BUS.addListener(event -> { if (!event.getEntity().level().isClientSide()) EmbeddedState.dropAll(event.getEntity()); });
        LivingDropsEvent.BUS.addListener(net.minecraftforge.eventbus.api.listener.Priority.LOWEST, event -> { if (!event.getEntity().level().isClientSide()) drops(event); });
        BlockEvent.BreakEvent.BUS.addListener(net.minecraftforge.eventbus.api.listener.Priority.LOWEST, ServerEvents::breakBlock);
        net.minecraftforge.event.level.ExplosionEvent.Detonate.BUS.addListener(event -> { if (event.getLevel() instanceof ServerLevel level) for (var pos : event.getAffectedBlocks()) removeBlock(level, pos); });
        net.minecraftforge.event.entity.living.LivingDeathEvent.BUS.addListener(event -> { if (event.getEntity() instanceof ServerPlayer player) ExtractionManager.cancel(player, MobHoldManager.Reason.DEATH); else if (event.getEntity().level() instanceof ServerLevel level) ExtractionManager.cancelEntity(level, event.getEntity(), MobHoldManager.Reason.DEATH); });
        net.minecraftforge.event.server.ServerStoppedEvent.BUS.addListener(event -> ExtractionManager.clear());
    }

    private static void join(EntityJoinLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof Silverfish fish) || fish.getType() != EntityTypes.SILVERFISH) return;
        SilverfishLogic.initialize(fish);
        if (fish.goalSelector.getAvailableGoals().stream().noneMatch(goal -> goal.getGoal() instanceof AbsorbBlocksGoal)) fish.goalSelector.addGoal(2, new AbsorbBlocksGoal(fish));
        SilverfishLogic.disableMerge(fish, EmbeddedState.read(fish));
    }

    private static void leave(EntityLeaveLevelEvent event) {
        if (event.getLevel().isClientSide() || !(event.getEntity() instanceof LivingEntity entity)) return;
        var reason = entity.getRemovalReason();
        if (entity.level() instanceof ServerLevel level) ExtractionManager.cancelEntity(level, entity, reason == net.minecraft.world.entity.Entity.RemovalReason.KILLED ? MobHoldManager.Reason.DEATH : MobHoldManager.Reason.UNLOAD);
        if (reason != null && EmbeddedRules.removalDrops(removalCause(reason))) EmbeddedState.dropAll(entity);
    }

    private static void tick(LivingEvent.LivingTickEvent event) {
        if (event.getEntity().level().isClientSide()) return;
        MobReactions.tick(event.getEntity());
        if (!(event.getEntity() instanceof Silverfish fish) || fish.getType() != EntityTypes.SILVERFISH) return;
        var state = EmbeddedState.read(fish);
        SilverfishLogic.disableMerge(fish, state);
    }

    private static void attack(AttackEntityEvent event) {
        if (event.getEntity().level().isClientSide() || !(event.getEntity() instanceof Player player)) return;
        if (player instanceof ServerPlayer serverPlayer && event.getTarget() instanceof LivingEntity target
                && MobHoldManager.isHeldBy(target, player.getUUID())) {
            ExtractionManager.cancel(serverPlayer, MobHoldManager.Reason.CANCELLED);
        }
        PendingMelee.begin(player, event.getTarget());
    }

    private static void damage(LivingDamageEvent event) {
        if (event.getAmount() <= 0 || event.getEntity().level().isClientSide()) return;
        if (event.getSource().getDirectEntity() instanceof Player player && event.getSource().getEntity() == player) PendingMelee.damaged(player, event.getEntity());
        var holder = MobHoldManager.holderOf(event.getEntity());
        var damageOwner = event.getSource().getEntity();
        if (holder != null && MobHoldManager.isNonHolderDamage(holder, damageOwner == null ? null : damageOwner.getUUID())
                && event.getEntity().level() instanceof ServerLevel level) {
            // The holder's own damage is not a third-party interruption; ownerless and other-entity damage is.
            ExtractionManager.cancelEntity(level, event.getEntity(), MobHoldManager.Reason.DAMAGE);
        }
    }

    private static void playerTick(TickEvent.PlayerTickEvent.Post event) {
        if (event.side() == net.minecraftforge.fml.LogicalSide.SERVER) { PendingMelee.finish(event.player()); if (event.player() instanceof ServerPlayer player) ExtractionManager.tick(player); }
    }

    private static boolean interact(PlayerInteractEvent.EntityInteractSpecific event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player) || !(event.getTarget() instanceof LivingEntity target)) return false;
        if (!ExtractionManager.interactEntity(player, target)) return false;
        event.setCancellationResult(InteractionResult.SUCCESS_SERVER);
        return true;
    }

    private static boolean interactBlock(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof ServerPlayer player)) return false;
        if (!ExtractionManager.interactBlock(player, event.getPos(), event.getHitVec().getLocation())) return false;
        event.setUseBlock(net.minecraftforge.common.util.Result.DENY); event.setUseItem(net.minecraftforge.common.util.Result.DENY); event.setCancellationResult(InteractionResult.SUCCESS_SERVER); return true;
    }

    private static boolean hitBlock(PlayerInteractEvent.LeftClickBlock event) {
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START || !(event.getEntity() instanceof ServerPlayer player)) return false;
        if (!WeaponCollision.directBlock(player, event.getPos(), event.getFace())) return false;
        event.setUseBlock(net.minecraftforge.common.util.Result.DENY); event.setUseItem(net.minecraftforge.common.util.Result.DENY); return true;
    }

    private static void tracking(PlayerEvent.StartTracking event) {
        if (event.getEntity() instanceof ServerPlayer player && event.getTarget() instanceof LivingEntity target && !target.level().isClientSide()) { EmbeddedSync.sendTo(target, player); ExtractionManager.snapshotEntity(player, target); MobReactions.snapshot(player, target); }
    }

    private static void drops(LivingDropsEvent event) {
        var entity = event.getEntity();
        for (var stack : EmbeddedState.drainForDrops(entity)) {
            var item = new net.minecraft.world.entity.item.ItemEntity(entity.level(), entity.getX(), entity.getY() + entity.getBbHeight() * 0.5, entity.getZ(), stack);
            item.setDefaultPickUpDelay();
            event.getDrops().add(item);
        }
    }

    private static EmbeddedRules.RemovalCause removalCause(net.minecraft.world.entity.Entity.RemovalReason reason) {
        return switch (reason) {
            case KILLED -> EmbeddedRules.RemovalCause.KILLED;
            case DISCARDED -> EmbeddedRules.RemovalCause.DISCARDED;
            case UNLOADED_TO_CHUNK -> EmbeddedRules.RemovalCause.UNLOADED_TO_CHUNK;
            case UNLOADED_WITH_PLAYER -> EmbeddedRules.RemovalCause.UNLOADED_WITH_PLAYER;
            case CHANGED_DIMENSION -> EmbeddedRules.RemovalCause.CHANGED_DIMENSION;
        };
    }

    private static void removeBlock(ServerLevel level, BlockPos pos) {
        var removed = BlockEmbeds.get(level).removeBlock(pos);
        if (!removed.isEmpty()) { ExtractionManager.cancel(level, pos); PhysicsSync.sendBlock(level, pos); for (var item : removed) WeaponCollision.drop(level, item.stack(), Vec3.atCenterOf(pos).add(0, 0.5, 0)); }
    }

    private static void validateBlocks(ServerLevel level) {
        var data = BlockEmbeds.get(level); for (var pos : data.positions()) if (level.hasChunkAt(pos) && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) removeBlock(level, pos);
    }

    private static void breakBlock(BlockEvent.BreakEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || event.getResult().isDenied()) return;
        var player = event.getPlayer();
        removeBlock(level, event.getPos());
        var mode = player instanceof ServerPlayer serverPlayer ? serverPlayer.gameMode.getGameModeForPlayer() : player.gameMode();
        if (mode != GameType.SURVIVAL && mode != GameType.ADVENTURE) return;
        var pos = event.getPos().immutable();
        var original = event.getState();
        if (pos.getY() >= ModConfig.VALUES.spawnY.get() || !original.typeHolder().is(ModTags.SPAWNS_SILVERFISH)) return;
        if (!EmbeddedRules.chance(level.getRandom().nextDouble(), ModConfig.VALUES.spawnChance.get())) return;
        var server = level.getServer();
        server.schedule(server.wrapRunnable(() -> {
            var current = level.getBlockState(pos);
            if (current == original || !current.getCollisionShape(level, pos).isEmpty()) return;
            var fish = EntityTypes.SILVERFISH.create(level, net.minecraft.world.entity.EntitySpawnReason.TRIGGERED);
            if (fish == null) return;
            fish.snapTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 0.0F, 0.0F);
            if (level.addFreshEntity(fish)) fish.spawnAnim();
        }));
    }
}
