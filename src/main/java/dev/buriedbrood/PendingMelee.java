package dev.buriedbrood;

import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class PendingMelee {
    private static final String KEY = "buriedbrood_pending";
    private static final Map<Player, Capture> CAPTURES = new WeakHashMap<>();
    private record Capture(LivingEntity target, int tick, float health, double force, WeaponCollision.Ray ray, EmbeddedImpact.Capture impact) {}

    private PendingMelee() {}

    public static void begin(Player player, Entity target) {
        clear(player);
        if (!(target instanceof LivingEntity living) || !EmbeddedLogic.allowed(living)) return;
        var stack = player.getMainHandItem();
        if (stack.isEmpty() || stack.isBroken() || !EmbeddedLogic.melee(player, stack)) return;
        var tag = new CompoundTag();
        tag.putInt("target", target.getId()); tag.putInt("tick", player.tickCount); tag.putInt("slot", player.getInventory().getSelectedSlot()); tag.putInt("identity", System.identityHashCode(stack));
        tag.store("stack", ItemStack.CODEC, player.registryAccess().createSerializationContext(NbtOps.INSTANCE), stack.copy());
        player.getPersistentData().put(KEY, tag);
        var ray = WeaponCollision.ray(player, living);
        CAPTURES.put(player, new Capture(living, player.tickCount, living.getHealth(), WeaponCollision.force(player, stack), ray, EmbeddedImpact.melee(living, player, 0, ray)));
    }

    public static void damaged(Player player, LivingEntity target) {
        var tag = player.getPersistentData().getCompoundOrEmpty(KEY);
        if (tag.getIntOr("target", -1) != target.getId() || player.tickCount - tag.getIntOr("tick", -100) > 1 || tag.getBooleanOr("damaged", false)) return;
        tag.putBoolean("damaged", true);
        if (player.level() instanceof net.minecraft.server.level.ServerLevel level) {
            var server = level.getServer(); server.schedule(server.wrapRunnable(() -> finish(player)));
        }
    }

    public static void finish(Player player) {
        var tag = player.getPersistentData().getCompoundOrEmpty(KEY); var capture = CAPTURES.remove(player);
        if (tag.isEmpty()) return;
        player.getPersistentData().remove(KEY);
        if (!tag.getBooleanOr("damaged", false) || player.tickCount - tag.getIntOr("tick", -100) > 2) return;
        if (player.getInventory().getSelectedSlot() != tag.getIntOr("slot", -1)) return;
        var current = player.getMainHandItem(); if (current.isEmpty() || current.isBroken()) return;
        var snapshot = tag.read("stack", ItemStack.CODEC, player.registryAccess().createSerializationContext(NbtOps.INSTANCE)).orElse(ItemStack.EMPTY);
        if (snapshot.isEmpty() || System.identityHashCode(current) != tag.getIntOr("identity", 0) || !ItemStack.matchesIgnoringComponents(current, snapshot, component -> component == net.minecraft.core.component.DataComponents.DAMAGE) || current.getCount() != snapshot.getCount()) return;
        if (!(player.level() instanceof net.minecraft.server.level.ServerLevel level)) return;
        LivingEntity target = level.getEntity(tag.getIntOr("target", -1)) instanceof LivingEntity found ? found : capture == null ? null : capture.target();
        if (target == null || !EmbeddedLogic.allowed(target)) return;
        if (capture != null && (capture.target().getId() != target.getId() || target.getHealth() >= capture.health())) return;
        if (ModConfig.VALUES.crushEnabled.get() && capture != null && ImpactPhysics.crush(ImpactGeometry.target(target), ImpactGeometry.weapon(current), capture.force(), ModConfig.VALUES.crushSizeRatio.get(), ModConfig.VALUES.crushMinimumForce.get())) {
            if (target.isAlive()) { target.setInvulnerableTime(0); target.hurtServer(level, player.damageSources().playerAttack(player), Float.MAX_VALUE); }
            if (target.isDeadOrDying() && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
                if (WeaponCollision.afterCrush(serverPlayer, target, current, capture.ray(), capture.force())) current.shrink(1);
            }
            return;
        }
        if (capture != null && ImpactPhysics.pierce(ImpactGeometry.target(target), ImpactGeometry.weapon(current), capture.force()) && player instanceof net.minecraft.server.level.ServerPlayer serverPlayer) {
            if (WeaponCollision.afterCrush(serverPlayer, target, current, capture.ray(), capture.force())) current.shrink(1);
            return;
        }
        if (!target.isAlive() || target.isDeadOrDying()) return;
        if (EmbeddedRules.chance(player.getRandom().nextDouble(), ModConfig.VALUES.meleeChance.get()) && EmbeddedLogic.embed(target, current, capture == null ? null : capture.impact(), capture == null ? .72 : capture.force())) current.shrink(1);
    }

    public static void finishAll() { for (var player : java.util.List.copyOf(CAPTURES.keySet())) finish(player); }
    public static void clear(Player player) { player.getPersistentData().remove(KEY); CAPTURES.remove(player); }
}
