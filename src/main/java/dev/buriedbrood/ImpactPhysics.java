package dev.buriedbrood;

import net.minecraft.world.phys.Vec3;

/** Shared, deterministic collision rules. No client, random state or item mutation belongs here. */
public final class ImpactPhysics {
    private ImpactPhysics() {}

    public enum Material { LOOSE, WOOD, STONE, OTHER, UNSUPPORTED }
    public enum EntityResult { EMBED, CRUSH, CONTINUE }

    public record Weapon(double size, double mass, double point, boolean blunt) {}
    public record Target(double width, double height, double modelWidth, double modelHeight) {
        public double effectiveWidth() { return Math.max(0.01, modelWidth > 0 ? Math.max(modelWidth, width * 0.65) : width); }
        public double effectiveHeight() { return Math.max(0.01, modelHeight > 0 ? Math.max(modelHeight, height * 0.65) : height); }
    }
    public record BlockResult(boolean embeds, double depth, double remaining) {}

    public static boolean crush(Target target, Weapon weapon, double force, double threshold, double minimumForce) {
        if (weapon.size() <= 0 || force < minimumForce) return false;
        double width = target.effectiveWidth(), height = target.effectiveHeight();
        double largest = Math.max(width, height);
        return width <= 0.55 && height <= 0.65 && weapon.size() >= largest * threshold && force >= 0.75;
    }

    public static EntityResult entity(Target target, Weapon weapon, double force, double threshold, double minimumForce) {
        if (crush(target, weapon, force, threshold, minimumForce)) return EntityResult.CRUSH;
        if (pierce(target, weapon, force)) return EntityResult.CONTINUE;
        return EntityResult.EMBED;
    }

    public static boolean pierce(Target target, Weapon weapon, double force) { return weapon.point() >= 0.95 && force >= 1.05 && target.effectiveWidth() <= 0.85 && target.effectiveHeight() <= 2.0; }

    public static double afterEntity(Weapon weapon, Target target, double force) {
        double resistance = Math.min(0.60, 0.13 + target.effectiveWidth() * 0.22 + target.effectiveHeight() * 0.12);
        return Math.max(0, force * (1 - resistance) * (0.78 + Math.min(0.22, weapon.mass() * 0.12)));
    }

    public static double force(double attackStrength, double speed, double damage, double mass) {
        double strength = clamp(attackStrength, 0, 1);
        return clamp(0.28 + 0.72 * strength + Math.min(0.30, Math.max(0, speed) * 0.10) + Math.min(0.22, Math.max(0, damage - 4) * 0.025) + Math.min(0.10, Math.max(0, mass - 1) * 0.05), 0, 1.60);
    }

    public static BlockResult block(Material material, double hardness, double force, double angle, Weapon weapon) {
        if (material == Material.UNSUPPORTED || !Double.isFinite(force) || force <= 0 || weapon.size() <= 0) return new BlockResult(false, 0, force);
        double normal = clamp(angle, 0, 1);
        if (normal < 0.20) return new BlockResult(false, 0, force * 0.65);
        double resistance = switch (material) {
            case LOOSE -> 0.16;
            case WOOD -> 0.31;
            case STONE -> 0.72;
            case OTHER -> 0.42;
            default -> 1.0;
        };
        if (material == Material.STONE || material == Material.OTHER) resistance += Math.min(0.35, Math.max(0, hardness - 1.5) * 0.055);
        resistance *= 1.15 - Math.min(0.28, weapon.point() * 0.25);
        double impact = force * (0.30 + 0.70 * normal) * (0.85 + Math.min(0.30, weapon.mass() * 0.13));
        if (impact < resistance || (material == Material.STONE && weapon.blunt())) return new BlockResult(false, 0, force * 0.35);
        double penetration = (impact - resistance) * switch (material) { case LOOSE -> 0.72; case WOOD -> 0.53; case STONE -> 0.29; case OTHER -> 0.32; default -> 0; };
        double minimum = switch (material) { case LOOSE -> 0.19; case WOOD -> 0.13; case STONE -> 0.07; case OTHER -> 0.09; default -> 0; };
        double maximum = switch (material) { case LOOSE -> 0.52; case WOOD -> 0.38; case STONE -> 0.22; case OTHER -> 0.28; default -> 0; };
        double strong = clamp((force - 1.2) / 0.4, 0, 1);
        maximum += strong * switch (material) { case LOOSE -> 0.23; case WOOD -> 0.22; case STONE -> 0.23; case OTHER -> 0.22; default -> 0; };
        penetration += strong * switch (material) { case STONE -> 0.14; case WOOD -> 0.10; case LOOSE -> 0.08; case OTHER -> 0.10; default -> 0; };
        return new BlockResult(true, clamp(minimum + penetration, minimum, maximum), 0);
    }

    public static double angle(Vec3 direction, Vec3 normal) {
        if (direction == null || normal == null || direction.lengthSqr() < 1e-8 || normal.lengthSqr() < 1e-8) return 0;
        return Math.abs(direction.normalize().dot(normal.normalize()));
    }

    public static double clamp(double x, double min, double max) { return Math.max(min, Math.min(max, x)); }
    public static float clamp(float x, float min, float max) { return Math.max(min, Math.min(max, x)); }
}
