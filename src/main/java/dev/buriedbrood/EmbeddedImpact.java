package dev.buriedbrood;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.phys.Vec3;

/** A transient event; only the final placement is persisted in EmbeddedItem. */
public record EmbeddedImpact(long itemId, Vec3 origin, int projectile, int duration, long startTick) {
    public static final int MELEE_TICKS = 8;
    public static final int PROJECTILE_TICKS = 6;
    public static final int NO_PROJECTILE = -1;

    public EmbeddedImpact {
        if (itemId < 0 || !origin.isFinite() || origin.lengthSqr() > 1024 || duration < 6 || duration > 10 || projectile < -1) throw new IllegalArgumentException("Invalid embedded impact");
    }

    public record Capture(EmbeddedPlacement base, EmbeddedImpact impact) {
        public EmbeddedPlacement placement() { return base.forItem(impact.itemId()); }
        public Capture forItem(long id) { return new Capture(base, new EmbeddedImpact(id, impact.origin(), impact.projectile(), impact.duration(), impact.startTick())); }
    }

    public static Capture melee(LivingEntity target, Player player, long id) {
        var center = target.position().add(0, target.getBbHeight() * 0.60, 0);
        Vec3 from = player.getEyePosition();
        Vec3 look = player.getLookAngle();
        if (!look.isFinite() || look.lengthSqr() < 1.0E-8) look = center.subtract(from);
        if (look.lengthSqr() < 1.0E-8) look = new Vec3(0, 0, 1);
        look = look.normalize();
        var aimed = target.getBoundingBox().clip(from, from.add(look.scale(Math.max(8.0, center.distanceTo(from) + 2.0))));
        Vec3 direction = aimed.isPresent() ? look : center.subtract(from);
        if (direction.lengthSqr() < 1.0E-8) direction = look;
        direction = direction.normalize();
        Vec3 fallbackEnd = center.add(direction.scale(Math.max(0.5, target.getBbWidth())));
        Vec3 hit = aimed.orElseGet(() -> target.getBoundingBox().clip(from, fallbackEnd).orElse(center));
        Vec3 finalHit = hit.add(direction.scale(Math.min(0.10, target.getBbWidth() * 0.20)));
        var placement = EmbeddedPlacement.at(target, finalHit, direction, 0, EmbeddedPlacement.Kind.MELEE);
        Vec3 origin = hit.subtract(direction.scale(Math.min(0.72, Math.max(0.25, target.getBbWidth() * 1.25))));
        return new Capture(placement, new EmbeddedImpact(id, EmbeddedPlacement.localPoint(target, origin), NO_PROJECTILE, MELEE_TICKS, 0));
    }

    public static Capture melee(LivingEntity target, Player player, long id, WeaponCollision.Ray ray) {
        Vec3 hit = ray.hit(), direction = ray.direction();
        Vec3 finalHit = hit.add(direction.scale(Math.min(0.10, target.getBbWidth() * 0.20)));
        var placement = EmbeddedPlacement.at(target, finalHit, direction, 0, EmbeddedPlacement.Kind.MELEE);
        Vec3 origin = hit.subtract(direction.scale(Math.min(0.72, Math.max(0.25, target.getBbWidth() * 1.25))));
        return new Capture(placement, new EmbeddedImpact(id, EmbeddedPlacement.localPoint(target, origin), NO_PROJECTILE, MELEE_TICKS, 0));
    }

    public static Capture projectile(AbstractArrow arrow, LivingEntity target, Vec3 hit, long id) {
        if (hit == null || !hit.isFinite()) hit = arrow.position();
        Vec3 direction = arrow.getDeltaMovement();
        if (direction.lengthSqr() < 1.0E-8) direction = target.position().add(0, target.getBbHeight() * 0.5, 0).subtract(hit);
        if (direction.lengthSqr() < 1.0E-8) direction = new Vec3(0, 0, 1);
        direction = direction.normalize();
        var kind = arrow instanceof ThrownTrident ? EmbeddedPlacement.Kind.THROWN : EmbeddedPlacement.Kind.ARROW;
        Vec3 origin = arrow.getPosition(0.0f);
        if (!origin.isFinite() || origin.distanceToSqr(hit) > 2.25 || origin.distanceToSqr(hit) < 0.01) origin = hit.subtract(direction.scale(0.35));
        else if (origin.subtract(hit).dot(direction) > -0.08) origin = hit.subtract(direction.scale(0.35));
        Vec3 finalHit = hit.add(direction.scale(Math.min(0.15, target.getBbWidth() * 0.28)));
        var placement = EmbeddedPlacement.at(target, finalHit, direction, 0, kind);
        return new Capture(placement, new EmbeddedImpact(id, EmbeddedPlacement.localPoint(target, origin), arrow.getId(), PROJECTILE_TICKS, 0));
    }

    public EmbeddedImpact started(long tick) { return new EmbeddedImpact(itemId, origin, projectile, duration, tick); }

    public void encode(FriendlyByteBuf buffer) {
        buffer.writeVarLong(itemId); EmbeddedPlacement.writeVec(buffer, origin); buffer.writeVarInt(projectile); buffer.writeVarInt(duration); buffer.writeVarLong(startTick);
    }

    public static EmbeddedImpact decode(FriendlyByteBuf buffer) {
        long id = buffer.readVarLong();
        Vec3 origin = EmbeddedPlacement.readVec(buffer);
        int projectile = buffer.readVarInt();
        int duration = buffer.readVarInt();
        long start = buffer.readVarLong();
        return new EmbeddedImpact(id, origin, projectile, duration, start);
    }
}
