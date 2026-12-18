package dev.buriedbrood;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.turtle.Turtle;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Shared, deterministic extraction difficulty and presentation context. No mutable game state. */
public final class ExtractionProfile {
    private ExtractionProfile() {}

    public enum Weapon { OTHER, SWORD, AXE, KNIFE, SPEAR, TRIDENT, MACE, ARROW }
    public enum Target { OTHER, SMALL, LARGE, HUMANOID, QUADRUPED, TURTLE, BLOCK }
    public enum Material { FLESH, SHELL, ARMORED, LOOSE, WOOD, STONE, OTHER }

    public static Weapon weapon(ItemStack stack) {
        if (stack.isEmpty()) return Weapon.OTHER;
        if (stack.getItem() instanceof net.minecraft.world.item.ArrowItem) return Weapon.ARROW;
        if (stack.is(Items.TRIDENT)) return Weapon.TRIDENT;
        if (stack.is(Items.MACE)) return Weapon.MACE;
        if (stack.is(net.minecraft.tags.ItemTags.AXES)) return Weapon.AXE;
        if (stack.is(net.minecraft.tags.ItemTags.SPEARS)) return Weapon.SPEAR;
        String id = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
        if (weapon(id) == Weapon.KNIFE) return Weapon.KNIFE;
        if (stack.is(net.minecraft.tags.ItemTags.SWORDS)) return Weapon.SWORD;
        return Weapon.OTHER;
    }

    public static Weapon weapon(String id) { String path = id.substring(id.lastIndexOf(':') + 1).toLowerCase(java.util.Locale.ROOT); return path.contains("knife") || path.contains("dagger") || path.contains("shiv") || path.contains("stiletto") ? Weapon.KNIFE : Weapon.OTHER; }

    public static Target target(LivingEntity target) {
        if (target instanceof Turtle) return Target.TURTLE;
        if (target instanceof net.minecraft.world.entity.monster.zombie.Zombie || target instanceof net.minecraft.world.entity.monster.skeleton.AbstractSkeleton || target instanceof net.minecraft.world.entity.monster.piglin.AbstractPiglin || target instanceof net.minecraft.world.entity.npc.villager.Villager || target instanceof net.minecraft.world.entity.monster.warden.Warden) return Target.HUMANOID;
        if (target instanceof net.minecraft.world.entity.animal.Animal && target.getBbHeight() < 1.65 && target.getBbWidth() > 0.55) return Target.QUADRUPED;
        if (Math.max(target.getBbWidth(), target.getBbHeight()) >= 2.0) return Target.LARGE;
        if (target.getBbHeight() <= 0.75 || target.getBbWidth() <= 0.48) return Target.SMALL;
        return Target.OTHER;
    }

    public static Material entityMaterial(LivingEntity target, EmbeddedPlacement placement) {
        if (target instanceof Turtle && placement != null && placement.point().y >= 0.55) return Material.SHELL;
        if (target instanceof net.minecraft.world.entity.animal.armadillo.Armadillo || target instanceof net.minecraft.world.entity.monster.Shulker) return Material.SHELL;
        if (target.getArmorValue() >= 8) return Material.ARMORED;
        return Material.FLESH;
    }

    public static Material blockMaterial(int material) {
        if (material < 0 || material >= ImpactPhysics.Material.values().length) return Material.OTHER;
        return switch (ImpactPhysics.Material.values()[material]) { case LOOSE -> Material.LOOSE; case WOOD -> Material.WOOD; case STONE -> Material.STONE; default -> Material.OTHER; };
    }

    public static double entityDepth(ItemStack stack, LivingEntity target, EmbeddedPlacement placement, double force) {
        if (weapon(stack) == Weapon.ARROW) return 0.18;
        double value = 0.12 + 0.44 * ImpactPhysics.clamp(force, 0, 1.6);
        value += switch (weapon(stack)) { case KNIFE -> 0.13; case SPEAR, TRIDENT -> 0.11; case SWORD -> 0.08; case AXE -> 0.04; default -> 0; };
        if (target instanceof Turtle && placement != null && placement.point().y >= 0.55) value += 0.10;
        if (target.getArmorValue() >= 8) value += 0.04;
        if (target.getBbHeight() > 2.5 || target.getBbWidth() > 1.6) value += 0.05;
        return ImpactPhysics.clamp(value, 0.12, 1.0);
    }

    public static double entityResistance(LivingEntity target, EmbeddedPlacement placement) {
        return switch (entityMaterial(target, placement)) { case SHELL -> .72; case ARMORED -> .60; default -> .28; };
    }

    public static double blockResistance(int material, double depth) {
        double base = switch (blockMaterial(material)) { case LOOSE -> .18; case WOOD -> .38; case STONE -> .82; default -> .30; };
        return ImpactPhysics.clamp(base + depth * .25, 0, 1);
    }

    public static double blockDifficulty(int material, double depth) {
        double threshold = switch (blockMaterial(material)) { case LOOSE -> .58; case WOOD -> .43; case STONE -> .30; default -> .40; };
        double maximum = switch (blockMaterial(material)) { case LOOSE -> .75; case WOOD -> .60; case STONE -> .45; default -> .50; };
        if (depth <= threshold) return ImpactPhysics.clamp(.18 + .40 * depth / threshold, .18, .58);
        return ImpactPhysics.clamp(.60 + .40 * (depth - threshold) / (maximum - threshold), .60, 1.0);
    }

    public static boolean deep(double depth) { return deep(depth, ModConfig.VALUES.deepThreshold.get()); }
    public static boolean deep(double depth, double threshold) { return depth >= threshold; }
    public static boolean twoHanded(Weapon weapon, double depth) { return deep(depth) || weapon == Weapon.AXE || weapon == Weapon.SPEAR || weapon == Weapon.TRIDENT; }
    public static boolean brace(Target target, double depth) { return deep(depth) && (target == Target.BLOCK || target == Target.TURTLE || target == Target.SMALL || target == Target.LARGE); }

    public static int required(double depth, RandomSource random, boolean block) {
        return required(depth, random, block, ModConfig.VALUES.extractionMin.get(), ModConfig.VALUES.extractionMax.get(), ModConfig.VALUES.deepThreshold.get(), ModConfig.VALUES.extremeThreshold.get(), ModConfig.VALUES.deepExtractionMin.get(), ModConfig.VALUES.deepExtractionMax.get());
    }

    public static int required(double depth, RandomSource random, boolean block, int normalMin, int normalMax, double start, double extreme, int min, int max) {
        normalMin = Math.max(1, normalMin); normalMax = Math.max(normalMin, normalMax);
        if (block) { normalMin = 1; normalMax = 1; }
        if (!deep(depth, start)) return normalMin + (normalMax == normalMin ? 0 : random.nextInt(normalMax - normalMin + 1));
        min = Math.max(2, min); max = Math.max(min, max); extreme = Math.max(start + .01, extreme);
        if (depth >= extreme) return min + (max == min ? 0 : random.nextInt(max - min + 1));
        double ratio = (depth - start) / (extreme - start);
        int ceiling = Math.max(3, min - 1);
        int scaled = (int) Math.round(3 + (ceiling - 3) * ratio);
        return Math.max(3, Math.min(ceiling, scaled));
    }

    public static ExtractionAnimation.Action action(int attempt, boolean finishing, boolean deep) {
        if (finishing) return deep ? ExtractionAnimation.Action.SUCCESS_DEEP : ExtractionAnimation.Action.SUCCESS;
        if (!deep) return ExtractionAnimation.Action.LIGHT;
        if (attempt == 1) return ExtractionAnimation.Action.BRACE;
        if (attempt % 3 == 0) return ExtractionAnimation.Action.SLIP;
        if (attempt % 3 == 2) return ExtractionAnimation.Action.REGRIP;
        return ExtractionAnimation.Action.DEEP;
    }
}
