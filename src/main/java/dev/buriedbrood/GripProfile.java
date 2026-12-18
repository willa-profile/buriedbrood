package dev.buriedbrood;

import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/** Handle-space presentation data. Distances are measured from the rendered model origin towards the pommel. */
public final class GripProfile {
    public enum Kind { OTHER, SWORD, AXE, KNIFE, PICKAXE, TOOL, SPEAR, TRIDENT, MACE, ARROW }
    public record Profile(Kind kind, float main, float support, float radius, float curl, float spread, float thumb) {
        public float handle(boolean mainHand) { return mainHand ? main : support; }
        public float separation() { return support - main; }
    }

    private static final Profile OTHER = new Profile(Kind.OTHER, .29f, .44f, .045f, .92f, .15f, .78f);
    private static final Profile SWORD = new Profile(Kind.SWORD, .28f, .46f, .043f, .96f, .13f, .87f);
    private static final Profile AXE = new Profile(Kind.AXE, .29f, .50f, .060f, .88f, .21f, .80f);
    private static final Profile KNIFE = new Profile(Kind.KNIFE, .26f, .37f, .033f, 1.00f, .08f, .96f);
    private static final Profile PICKAXE = new Profile(Kind.PICKAXE, .29f, .48f, .052f, .91f, .18f, .82f);
    private static final Profile TOOL = new Profile(Kind.TOOL, .30f, .49f, .048f, .88f, .20f, .78f);
    private static final Profile SPEAR = new Profile(Kind.SPEAR, .28f, .48f, .040f, .92f, .15f, .82f);
    private static final Profile TRIDENT = new Profile(Kind.TRIDENT, .28f, .48f, .045f, .92f, .15f, .84f);
    private static final Profile MACE = new Profile(Kind.MACE, .29f, .45f, .058f, .89f, .19f, .80f);
    private static final Profile ARROW = new Profile(Kind.ARROW, .27f, .38f, .019f, .72f, .10f, .75f);

    private GripProfile() {}

    public static Profile of(ExtractionProfile.Weapon weapon, ItemStack stack) { return of(weapon, stack.isEmpty() ? "" : BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath()); }
    public static Profile of(ExtractionProfile.Weapon weapon, String id) {
        String path = id == null ? "" : id.substring(id.lastIndexOf(':') + 1).toLowerCase(Locale.ROOT);
        if (weapon == ExtractionProfile.Weapon.SWORD) return SWORD;
        if (weapon == ExtractionProfile.Weapon.AXE) return AXE;
        if (weapon == ExtractionProfile.Weapon.KNIFE) return KNIFE;
        if (weapon == ExtractionProfile.Weapon.SPEAR) return SPEAR;
        if (weapon == ExtractionProfile.Weapon.TRIDENT) return TRIDENT;
        if (weapon == ExtractionProfile.Weapon.MACE) return MACE;
        if (weapon == ExtractionProfile.Weapon.ARROW) return ARROW;
        if (path.contains("pickaxe") || path.contains("pick_axe") || path.contains("pick-axe")) return PICKAXE;
        if (path.contains("knife") || path.contains("dagger") || path.contains("shiv") || path.contains("stiletto")) return KNIFE;
        if (path.contains("sword") || path.contains("sabre") || path.contains("saber") || path.contains("blade")) return SWORD;
        if (path.contains("axe")) return AXE;
        if (path.contains("trident")) return TRIDENT;
        if (path.contains("spear") || path.contains("lance")) return SPEAR;
        if (path.contains("mace") || path.contains("club")) return MACE;
        if (path.contains("shovel") || path.contains("spade") || path.contains("hoe") || path.contains("hammer") || path.contains("wrench") || path.contains("tool")) return TOOL;
        return OTHER;
    }

    public static boolean twoHanded(ItemStack stack, double depth) {
        if (ExtractionProfile.twoHanded(ExtractionProfile.weapon(stack), depth)) return true;
        if (stack.isEmpty()) return false; var kind=of(ExtractionProfile.Weapon.OTHER, stack).kind(); return kind==Kind.PICKAXE || kind==Kind.AXE || kind==Kind.SPEAR || kind==Kind.TRIDENT;
    }

    public static float scale(EmbeddedPlacement.Kind kind) { return kind == EmbeddedPlacement.Kind.MELEE ? .68f : .72f; }

    /** Raw model coordinates: generated sprites use 0..1, special entity models use model-block units. */
    public static void socket(Profile profile, boolean main, boolean special, Vector3f out) {
        if (special) {
            if (profile.kind() == Kind.TRIDENT) out.set(0, main ? 1.00f : 1.25f, 0);
            else out.set(0, profile.handle(main), 0);
        } else {
            float diagonal = profile.handle(main) * 0.70710678f;
            out.set(.5f - diagonal, .5f - diagonal, .5f);
        }
    }

    public static void axis(Profile profile, boolean special, Vector3f out) {
        if (special) out.set(0, 1, 0);
        else out.set(-0.70710678f, -0.70710678f, 0);
    }

    public static void normal(boolean special, Vector3f out) { out.set(0, 0, 1); }

    public static float originOffset(boolean block, double physicalDepth, EmbeddedPlacement.Kind kind) {
        return block ? (float) (.22 - ImpactPhysics.clamp(physicalDepth, 0, 1) * .30) : kind == EmbeddedPlacement.Kind.MELEE ? .15f : .20f;
    }
    public static float pull(boolean block, double physicalDepth, float progress, float retreat) {
        // Retreat belongs to the hand, not to a second unconfirmed weapon step.
        return (float) ((block ? 1.0 : .30) * ImpactPhysics.clamp(physicalDepth, 0, 1) * ImpactPhysics.clamp(progress, 0, 1));
    }
    public static float anchorDistance(Profile profile, boolean main, boolean block, double physicalDepth, EmbeddedPlacement.Kind kind, float progress, float retreat) {
        return originOffset(block, physicalDepth, kind) + scale(kind) * profile.handle(main) + pull(block, physicalDepth, progress, retreat);
    }
    public static boolean safeHandle(Profile profile, float value) { return value >= .20f && value <= .50f; }
}
