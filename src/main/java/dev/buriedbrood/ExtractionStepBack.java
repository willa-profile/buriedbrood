package dev.buriedbrood;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

/** Player-side, server-authoritative too-close step-back. */
public final class ExtractionStepBack {
    private static final Map<UUID, Long> COOLDOWN_UNTIL = new HashMap<>();
    private static final Map<UUID, Long> LAST_STEP_TICK = new HashMap<>();
    private static final Set<UUID> STEPPING = new HashSet<>();
    private static final double STOP_EPSILON = 0.035;
    private static final double MAX_STEP_SPEED = 0.18;

    private ExtractionStepBack() {}

    /** Horizontal distance, matching the horizontal step-back and cancel range. */
    public static double horizontalDistance(Vec3 player, Vec3 point) {
        double dx = player.x - point.x;
        double dz = player.z - point.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Backward horizontal direction from the extraction point toward the player. */
    public static Vec3 backwardDirection(Vec3 player, Vec3 point, Vec3 look) {
        double dx = player.x - point.x;
        double dz = player.z - point.z;
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-4) {
            double lx = -look.x;
            double lz = -look.z;
            double lookLength = Math.sqrt(lx * lx + lz * lz);
            if (lookLength < 1e-4) return new Vec3(0, 0, 1);
            return new Vec3(lx / lookLength, 0, lz / lookLength);
        }
        return new Vec3(dx / len, 0, dz / len);
    }

    /** Geometric target for a horizontal step-back, preserving player height. */
    public static Vec3 targetPosition(Vec3 player, Vec3 point, Vec3 direction, double targetDistance) {
        return new Vec3(point.x + direction.x * targetDistance, player.y, point.z + direction.z * targetDistance);
    }

    /** Runtime min is clamped below target so the configured relation remains valid. */
    public static double minDistance() {
        double target = ModConfig.VALUES.extractTargetDistance.get();
        return Math.min(ModConfig.VALUES.extractMinDistance.get(), Math.max(0.1, target - 0.1));
    }

    public static double targetDistance() {
        return Math.max(0.5, ModConfig.VALUES.extractTargetDistance.get());
    }

    /** Effective max is always strictly above target, even if config values conflict. */
    public static double effectiveMaxRange(double targetDistance, double maxRange) {
        return Math.max(maxRange, targetDistance + 0.5);
    }

    /** Trigger only for an embedded weapon in a real session, below minimum distance and outside cooldown. */
    public static boolean shouldTrigger(boolean extractionActive, boolean weaponEmbedded, double distance,
                                        double minimum, boolean stepping, boolean cooldownReady) {
        return extractionActive && weaponEmbedded && (stepping || (cooldownReady && distance < minimum));
    }

    /** Bounds one horizontal impulse by the remaining target distance. */
    public static double boundedSpeed(double remaining, double maxSpeed) {
        return Math.max(0, Math.min(Math.max(0, remaining), Math.max(0, maxSpeed)));
    }

    public static void clear(ServerPlayer player) {
        if (player == null) return;
        UUID id = player.getUUID();
        COOLDOWN_UNTIL.remove(id);
        LAST_STEP_TICK.remove(id);
        STEPPING.remove(id);
    }

    public static void clearAll() {
        COOLDOWN_UNTIL.clear();
        LAST_STEP_TICK.clear();
        STEPPING.clear();
    }

    /**
     * Called only by a live mob extraction session. Uses a short horizontal
     * velocity impulse and vanilla collision, never a position teleport. Each
     * impulse is bounded by remaining distance; movement/collision is measured
     * again on the next server tick, so it stops within a few centimeters of
     * the target and cannot overshoot it.
     */
    public static boolean tick(ServerPlayer player, Vec3 point, long now) {
        if (player == null || point == null || !(player.level() instanceof ServerLevel level)) return false;
        UUID id = player.getUUID();
        if (LAST_STEP_TICK.getOrDefault(id, Long.MIN_VALUE) == now) return false;
        LAST_STEP_TICK.put(id, now);

        double target = targetDistance();
        double min = minDistance();
        long cooldownUntil = COOLDOWN_UNTIL.getOrDefault(id, Long.MIN_VALUE);
        boolean stepping = STEPPING.contains(id);
        double distance = horizontalDistance(player.position(), point);
        if (!shouldTrigger(true, true, distance, min, stepping, now >= cooldownUntil)) return false;
        if (distance >= target - STOP_EPSILON) {
            finish(player, now, true);
            return false;
        }

        Vec3 direction = backwardDirection(player.position(), point, player.getLookAngle());
        double remaining = Math.max(0, target - distance);
        double speed = boundedSpeed(remaining, MAX_STEP_SPEED);
        Vec3 step = direction.scale(speed);
        Vec3 candidate = player.position().add(step);
        if (!canMove(level, player, candidate, step)) {
            finish(player, now, stepping);
            return false;
        }

        STEPPING.add(id);
        Vec3 motion = player.getDeltaMovement();
        player.setDeltaMovement(direction.x * speed, motion.y, direction.z * speed);
        syncMotion(player);
        return true;
    }

    private static void finish(ServerPlayer player, long now, boolean stopImpulse) {
        UUID id = player.getUUID();
        boolean wasStepping = STEPPING.remove(id);
        if (stopImpulse && wasStepping) {
            Vec3 motion = player.getDeltaMovement();
            player.setDeltaMovement(0, motion.y, 0);
            syncMotion(player);
        }
        COOLDOWN_UNTIL.put(id, now + Math.max(1, ModConfig.VALUES.stepBackCooldownTicks.get()));
    }

    private static void syncMotion(ServerPlayer player) {
        player.syncVelocity = true;
        player.needsSync = true;
        if (player.connection != null) player.connection.send(new ClientboundSetEntityMotionPacket(player));
    }

    /**
     * Safety check for the full player footprint: collision-free body space,
     * no vanilla damage hazards in or directly beneath the footprint, ground
     * under every occupied column within two blocks, and no move below minY.
     */
    public static boolean canMove(ServerLevel level, ServerPlayer player, Vec3 candidate, Vec3 displacement) {
        return isSafe(level, player, candidate)
                && level.noCollision(player, player.getBoundingBox().move(displacement.x, 0, displacement.z));
    }

    public static boolean isSafe(ServerLevel level, ServerPlayer player, Vec3 candidate) {
        if (level == null || player == null || candidate == null || !candidate.isFinite()
                || candidate.y < level.getMinY() + 1) return false;
        var body = player.getBoundingBox().move(candidate.x - player.getX(), candidate.y - player.getY(),
                candidate.z - player.getZ());
        var min = BlockPos.containing(body.minX + 1.0e-7, body.minY + 1.0e-7, body.minZ + 1.0e-7);
        var max = BlockPos.containing(body.maxX - 1.0e-7, body.maxY - 1.0e-7, body.maxZ - 1.0e-7);
        for (int y = min.getY(); y <= max.getY(); y++) {
            for (int x = min.getX(); x <= max.getX(); x++) {
                for (int z = min.getZ(); z <= max.getZ(); z++) {
                    var pos = new BlockPos(x, y, z);
                    var state = level.getBlockState(pos);
                    if (!state.getCollisionShape(level, pos).isEmpty()
                            || state.getFluidState().is(Fluids.LAVA) || isHazard(state.getBlock())) return false;
                }
            }
        }
        for (int x = min.getX(); x <= max.getX(); x++) {
            for (int z = min.getZ(); z <= max.getZ(); z++) {
                boolean supported = false;
                for (int drop = 1; drop <= 2; drop++) {
                    var ground = new BlockPos(x, min.getY() - drop, z);
                    var state = level.getBlockState(ground);
                    if (state.getFluidState().is(Fluids.LAVA) || isHazard(state.getBlock())) return false;
                    if (!state.getCollisionShape(level, ground).isEmpty()) {
                        supported = true;
                        break;
                    }
                }
                if (!supported) return false;
            }
        }
        return true;
    }

    private static boolean isHazard(net.minecraft.world.level.block.Block block) {
        return block == Blocks.FIRE || block == Blocks.SOUL_FIRE || block == Blocks.LAVA
                || block == Blocks.CACTUS || block == Blocks.MAGMA_BLOCK
                || block == Blocks.SWEET_BERRY_BUSH || block == Blocks.WITHER_ROSE
                || block == Blocks.CAMPFIRE || block == Blocks.SOUL_CAMPFIRE
                || block == Blocks.POWDER_SNOW;
    }
}
