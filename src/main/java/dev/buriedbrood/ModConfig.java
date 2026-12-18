package dev.buriedbrood;

import net.minecraftforge.common.ForgeConfigSpec;
import net.minecraftforge.fml.config.ModConfig.Type;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;

public final class ModConfig {
    public static final ForgeConfigSpec SPEC;
    public static final Values VALUES;
    public static final ForgeConfigSpec CLIENT_SPEC;
    public static final ClientValues CLIENT;

    static {
        var pair = new ForgeConfigSpec.Builder().configure(Values::new);
        SPEC = pair.getRight();
        VALUES = pair.getLeft();
        var client = new ForgeConfigSpec.Builder().configure(ClientValues::new);
        CLIENT_SPEC = client.getRight(); CLIENT = client.getLeft();
    }

    public static void register(FMLJavaModLoadingContext context) { context.registerConfig(Type.COMMON, SPEC); context.registerConfig(Type.CLIENT, CLIENT_SPEC); }

    public static final class Values {
        public final ForgeConfigSpec.IntValue stage2, stage3, stage4, scanMin, scanMax, scanLimit, maxEmbedded, extractionMin, extractionMax, extractionCooldown, renderedItems, spawnY;
        public final ForgeConfigSpec.DoubleValue scanRadius, captureRadius, navigationRadius, spawnChance, meleeChance, arrowChance, hp1, hp2, hp3, hp4, attack1, attack2, attack3, attack4, speed1, speed2, speed3, speed4;
        public final ForgeConfigSpec.BooleanValue extractionShift, renderEmbedded, crushEnabled, blockEmbedding;
        public final ForgeConfigSpec.DoubleValue crushSizeRatio, crushMinimumForce, blockChance;
        public final ForgeConfigSpec.IntValue extractionDuration, deepExtractionMin, deepExtractionMax, reactionCooldownMin, reactionCooldownMax;
        public final ForgeConfigSpec.DoubleValue deepThreshold, extremeThreshold;
        public final ForgeConfigSpec.BooleanValue deepRequiresOffhand, mobReactions;
        public final ForgeConfigSpec.IntValue holdTimeoutTicks, stepBackCooldownTicks;
        public final ForgeConfigSpec.DoubleValue extractMinDistance, extractTargetDistance, extractMaxRange;

        Values(ForgeConfigSpec.Builder b) {
            b.push("silverfish");
            stage2 = b.defineInRange("stage2Threshold", 8, 1, 1000000);
            stage3 = b.defineInRange("stage3Threshold", 24, 2, 1000000);
            stage4 = b.defineInRange("stage4Threshold", 48, 3, 1000000);
            hp1 = b.defineInRange("stage1Health", 4.0, 1.0, 1024.0);
            hp2 = b.defineInRange("stage2Health", 8.0, 1.0, 1024.0);
            hp3 = b.defineInRange("stage3Health", 14.0, 1.0, 1024.0);
            hp4 = b.defineInRange("stage4Health", 20.0, 1.0, 1024.0);
            attack1 = b.defineInRange("stage1Attack", 1.0, 0.0, 1024.0);
            attack2 = b.defineInRange("stage2Attack", 2.0, 0.0, 1024.0);
            attack3 = b.defineInRange("stage3Attack", 3.0, 0.0, 1024.0);
            attack4 = b.defineInRange("stage4Attack", 4.0, 0.0, 1024.0);
            speed1 = b.defineInRange("stage1SpeedMultiplier", 1.0, 0.01, 10.0);
            speed2 = b.defineInRange("stage2SpeedMultiplier", 1.1, 0.01, 10.0);
            speed3 = b.defineInRange("stage3SpeedMultiplier", 1.2, 0.01, 10.0);
            speed4 = b.defineInRange("stage4SpeedMultiplier", 1.3, 0.01, 10.0);
            scanMin = b.defineInRange("scanMinTicks", 10, 1, 1200);
            scanMax = b.defineInRange("scanMaxTicks", 20, 1, 1200);
            scanLimit = b.defineInRange("maxItemsCheckedPerScan", 64, 1, 1024);
            scanRadius = b.defineInRange("scanRadius", 8.0, 0.1, 64.0);
            captureRadius = b.defineInRange("captureRadius", 2.0, 0.1, 8.0);
            navigationRadius = b.defineInRange("navigationRadius", 1.5, 0.1, 8.0);
            spawnChance = b.defineInRange("spawnChance", 0.08, 0.0, 1.0);
            spawnY = b.defineInRange("spawnBelowY", 30, -2048, 2048);
            b.pop(); b.push("embeddedItems");
            maxEmbedded = b.defineInRange("maxEmbeddedItems", 4, 1, 64);
            meleeChance = b.defineInRange("meleeChance", 0.2, 0.0, 1.0);
            arrowChance = b.defineInRange("arrowChance", 1.0, 0.0, 1.0);
            extractionMin = b.defineInRange("extractionMinInteractions", 2, 1, 100);
            extractionMax = b.defineInRange("extractionMaxInteractions", 3, 1, 100);
            extractionCooldown = b.defineInRange("extractionCooldownTicks", 10, 1, 1200);
            extractionShift = b.define("extractionRequiresShift", true);
            renderEmbedded = b.define("renderEmbeddedItems", true);
            renderedItems = b.defineInRange("maxRenderedItems", 4, 1, 64);
            crushEnabled = b.define("crushSmallCreatures", true);
            crushSizeRatio = b.defineInRange("crushWeaponToTargetRatio", 2.0, 1.0, 8.0);
            crushMinimumForce = b.defineInRange("crushMinimumForce", 0.80, 0.1, 2.0);
            blockEmbedding = b.define("embedInBlocks", true);
            blockChance = b.defineInRange("blockEmbeddingChance", 0.25, 0.0, 1.0);
            extractionDuration = b.defineInRange("extractionAnimationTicks", 24, 12, 80);
            deepThreshold = b.defineInRange("deepEmbeddingThreshold", 0.60, 0.10, 0.95);
            extremeThreshold = b.defineInRange("extremeEmbeddingThreshold", 0.85, 0.20, 1.0);
            deepExtractionMin = b.defineInRange("deepExtractionMinInteractions", 10, 2, 100);
            deepExtractionMax = b.defineInRange("deepExtractionMaxInteractions", 12, 2, 100);
            deepRequiresOffhand = b.define("deepExtractionRequiresEmptyOffhand", true);
            mobReactions = b.define("mobWeaponReactions", true);
            reactionCooldownMin = b.defineInRange("mobReactionCooldownMinTicks", 80, 20, 1200);
            reactionCooldownMax = b.defineInRange("mobReactionCooldownMaxTicks", 160, 20, 1200);
            b.comment("Ticks with no successful extraction interaction before a mob hold times out and is treated as cancelled. The hold persists across normal per-interaction animation releases until this idle timeout.");
            holdTimeoutTicks = b.defineInRange("mobHoldTimeoutTicks", 100, 20, 1200);
            b.comment("Too-close step-back distances (blocks, horizontal distance from player to extraction point). Relation: extractMinDistance < extractTargetDistance < extractMaxRange. The step-back moves the player out to the target distance; extraction is only cancelled beyond the max range, so a completed step-back can never trigger the range cancel. If misconfigured, the effective max range is clamped to at least target + 0.5.");
            extractMinDistance = b.defineInRange("extractMinDistance", 1.5, 0.5, 4.0);
            extractTargetDistance = b.defineInRange("extractTargetDistance", 2.5, 1.0, 8.0);
            extractMaxRange = b.defineInRange("extractMaxRange", 4.0, 2.0, 16.0);
            b.comment("Cooldown (ticks) between step-back triggers so the player is not repeatedly pushed while still moving back.");
            stepBackCooldownTicks = b.defineInRange("stepBackCooldownTicks", 10, 1, 100);
            b.pop();
        }
    }

    public static final class ClientValues {
        public final ForgeConfigSpec.BooleanValue firstPersonBody, continuousFirstPersonBody;
        ClientValues(ForgeConfigSpec.Builder b) {
            b.push("firstPerson");
            b.comment("Cropped interaction-only torso, shoulders, arms and legs; never renders a head. Disable for hand-only extraction.");
            firstPersonBody = b.define("interactionBody", true);
            b.comment("Explicit opt-in: also show the cropped body while idle/walking. Combat, item use and scoping keep vanilla behavior.");
            continuousFirstPersonBody = b.define("continuousBody", false);
            b.pop();
        }
    }

    public static StageRules stages() {
        int a = VALUES.stage2.get(), b = Math.max(a + 1, VALUES.stage3.get()), c = Math.max(b + 1, VALUES.stage4.get());
        return new StageRules(a, b, c, new StageStats(VALUES.hp1.get(), VALUES.attack1.get(), VALUES.speed1.get()), new StageStats(VALUES.hp2.get(), VALUES.attack2.get(), VALUES.speed2.get()), new StageStats(VALUES.hp3.get(), VALUES.attack3.get(), VALUES.speed3.get()), new StageStats(VALUES.hp4.get(), VALUES.attack4.get(), VALUES.speed4.get()));
    }

    public static int scanDelay(net.minecraft.util.RandomSource random) {
        int a = VALUES.scanMin.get(), b = Math.max(a, VALUES.scanMax.get());
        return a + random.nextInt(b - a + 1);
    }

    public static int extraction(net.minecraft.util.RandomSource random) {
        int a = VALUES.extractionMin.get(), b = Math.max(a, VALUES.extractionMax.get());
        return a + random.nextInt(b - a + 1);
    }
}
