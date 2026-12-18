package dev.buriedbrood;

import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Bounded, ordered physical traversal for a single weapon instance. */
public final class WeaponCollision {
    private WeaponCollision() {}
    public record Ray(Vec3 hit, Vec3 direction) {}

    public static double force(Player player, ItemStack stack) {
        var weapon = ImpactGeometry.weapon(stack);
        double speed = player.getDeltaMovement().horizontalDistance() + Math.min(0.30, Math.abs(player.getDeltaMovement().y) * 0.5);
        double damage = player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE);
        return ImpactPhysics.force(player.getAttackStrengthScale(0.5f), speed, damage, weapon.mass());
    }

    public static Ray ray(Player player, LivingEntity target) {
        Vec3 center = target.position().add(0, target.getBbHeight() * 0.60, 0), from = player.getEyePosition(), look = player.getLookAngle();
        if (!look.isFinite() || look.lengthSqr() < 1e-8) look = center.subtract(from);
        if (look.lengthSqr() < 1e-8) look = new Vec3(0, 0, 1); look = look.normalize();
        var aimed = target.getBoundingBox().clip(from, from.add(look.scale(Math.max(8, center.distanceTo(from) + 2))));
        Vec3 direction = aimed.isPresent() ? look : center.subtract(from); if (direction.lengthSqr() < 1e-8) direction = look; direction = direction.normalize();
        Vec3 end = center.add(direction.scale(Math.max(0.5, target.getBbWidth()))); Vec3 fallback = direction;
        Vec3 hit = aimed.orElseGet(() -> target.getBoundingBox().clip(from, end).orElse(ImpactGeometry.project(target.getBoundingBox(), center, fallback)));
        return new Ray(hit, direction);
    }

    public static boolean directBlock(ServerPlayer player, BlockPos pos, Direction face) {
        if (!ModConfig.VALUES.blockEmbedding.get() || player.isCreative() || player.isSpectator()) return false;
        ItemStack stack = player.getMainHandItem(); if (!EmbeddedLogic.melee(player, stack)) return false;
        if (!(player.level() instanceof ServerLevel level)) return false;
        Vec3 from = player.getEyePosition(), dir = player.getLookAngle(); if (dir.lengthSqr() < 1e-8) return false; dir = dir.normalize();
        var clip = level.clip(new ClipContext(from, from.add(dir.scale(6.0)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        if (clip.getType() != HitResult.Type.BLOCK || !clip.getBlockPos().equals(pos)) return false;
        if (face != null && clip.getDirection() != face) return false;
        var result = block(level, player, stack, clip, dir, force(player, stack), false);
        if (result) stack.shrink(1);
        return result;
    }

    public static boolean afterCrush(ServerPlayer player, LivingEntity first, ItemStack stack, Ray ray, double force) {
        if (!(player.level() instanceof ServerLevel level)) return false;
        Set<Integer> visited = new HashSet<>(); visited.add(first.getId());
        Vec3 start = ray.hit().add(ray.direction().scale(0.08)); Vec3 direction = ray.direction();
        double remaining = ImpactPhysics.afterEntity(ImpactGeometry.weapon(stack), ImpactGeometry.target(first), force);
        double travel = 2.5 + Math.min(0.8, remaining);
        for (int i = 0; i < 3 && remaining > 0.12; i++) {
            Vec3 end = start.add(direction.scale(travel));
            var block = level.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
            double blockDistance = block.getType() == HitResult.Type.BLOCK ? start.distanceToSqr(block.getLocation()) : Double.MAX_VALUE;
            LivingEntity closest = null; Vec3 hit = null; double entityDistance = Double.MAX_VALUE;
            for (var entity : level.getEntities(player, new AABB(start, end).inflate(0.4), e -> e instanceof LivingEntity living && living != first && !visited.contains(living.getId()) && EmbeddedLogic.allowed(living) && living.isAlive())) {
                if (!(entity instanceof LivingEntity target)) continue;
                var point = target.getBoundingBox().clip(start, end); if (point.isEmpty()) continue; double d = start.distanceToSqr(point.get());
                if (d < entityDistance) { closest = target; hit = point.get(); entityDistance = d; }
            }
            if (block.getType() == HitResult.Type.BLOCK && blockDistance <= entityDistance) {
                if (block(level, player, stack, block, direction, remaining, true)) return true;
                drop(level, stack, block.getLocation().add(ImpactGeometry.normal(block.getDirection()).scale(0.18))); return true;
            }
            if (closest == null) break;
            visited.add(closest.getId());
            float damage = (float) Math.max(1, remaining * 7); boolean hurt = closest.hurtServer(level, player.damageSources().playerAttack(player), damage);
            if (!hurt) { drop(level, stack, hit.subtract(direction.scale(0.18))); return true; }
            if (ImpactPhysics.crush(ImpactGeometry.target(closest), ImpactGeometry.weapon(stack), remaining, ModConfig.VALUES.crushSizeRatio.get(), ModConfig.VALUES.crushMinimumForce.get()) && ModConfig.VALUES.crushEnabled.get()) {
                if (closest.isAlive()) { closest.setInvulnerableTime(0); closest.hurtServer(level, player.damageSources().playerAttack(player), Float.MAX_VALUE); }
                remaining = ImpactPhysics.afterEntity(ImpactGeometry.weapon(stack), ImpactGeometry.target(closest), remaining); start = hit.add(direction.scale(0.08)); travel = Math.max(0.4, travel - Math.sqrt(entityDistance)); continue;
            }
            if (closest.isAlive() && ImpactPhysics.pierce(ImpactGeometry.target(closest), ImpactGeometry.weapon(stack), remaining)) { remaining = ImpactPhysics.afterEntity(ImpactGeometry.weapon(stack), ImpactGeometry.target(closest), remaining); start = hit.add(direction.scale(0.08)); travel = Math.max(0.4, travel - Math.sqrt(entityDistance)); continue; }
            if (closest.isAlive() && EmbeddedLogic.embed(closest, stack, EmbeddedImpact.melee(closest, player, 0, new Ray(hit, direction)), remaining)) return true;
            if (!closest.isAlive()) { remaining = ImpactPhysics.afterEntity(ImpactGeometry.weapon(stack), ImpactGeometry.target(closest), remaining); start = hit.add(direction.scale(0.08)); travel = Math.max(0.4, travel - Math.sqrt(entityDistance)); continue; }
            drop(level, stack, hit.subtract(direction.scale(0.18))); return true;
        }
        drop(level, stack, start.add(direction.scale(Math.min(1.0, travel)))); return true;
    }

    public static boolean block(ServerLevel level, Player player, ItemStack stack, BlockHitResult hit, Vec3 direction, double force, boolean continuation) {
        if (!ModConfig.VALUES.blockEmbedding.get() || stack.isEmpty() || stack.isBroken() || !EmbeddedLogic.melee(stack)) return false;
        BlockPos pos = hit.getBlockPos().immutable(); var state = level.getBlockState(pos); var material = ImpactGeometry.material(state);
        if (state.getCollisionShape(level, pos).isEmpty()) return false;
        var weapon = ImpactGeometry.weapon(stack); var normal = ImpactGeometry.normal(hit.getDirection());
        var result = ImpactPhysics.block(material, state.getDestroySpeed(level, pos), force, ImpactPhysics.angle(direction, normal), weapon);
        if (!result.embeds()) return false;
        Vec3 surface = ImpactGeometry.surface(level, pos, hit.getLocation(), hit.getDirection());
        if (!ImpactGeometry.clearOutside(level, pos, surface, normal, 0.55)) return false;
        if (!continuation && !EmbeddedRules.chance(player.getRandom().nextDouble(), ModConfig.VALUES.blockChance.get())) return false;
        Vec3 point = surface.subtract(Vec3.atLowerCornerOf(pos));
        int required = ExtractionProfile.required(ExtractionProfile.blockDifficulty(material.ordinal(), result.depth()), player.getRandom(), true);
        var entry = new BlockEmbedded(0, pos, stack, point, direction.normalize(), hit.getDirection(), result.depth(), material.ordinal(), level.getGameTime(), 0, required, Long.MIN_VALUE);
        if (BlockEmbeds.get(level).add(level, entry).isEmpty()) return false;
        PhysicsSync.sendBlock(level, pos); return true;
    }

    public static void drop(ServerLevel level, ItemStack stack, Vec3 point) {
        if (stack.isEmpty()) return;
        var item = new net.minecraft.world.entity.item.ItemEntity(level, point.x, point.y, point.z, stack.copyWithCount(1)); item.setDefaultPickUpDelay(); level.addFreshEntity(item);
    }
}
