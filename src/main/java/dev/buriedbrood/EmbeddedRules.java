package dev.buriedbrood;

import java.util.Random;

public final class EmbeddedRules {
    private EmbeddedRules() {}

    public static boolean chance(Random random, double probability) { return chance(random.nextDouble(), probability); }

    public static boolean chance(double roll, double probability) { return probability > 0 && (probability >= 1 || roll < probability); }

    public static int extractionRequirement(Random random, int min, int max) {
        return min + random.nextInt(Math.max(1, max - min + 1));
    }

    public static boolean removalDrops(boolean killed, boolean discarded) {
        return killed || discarded;
    }

    public static int captureCount(int stack, int capacity) {
        return Math.max(0, Math.min(stack, capacity));
    }

    public static boolean inRange(double x, double y, double z, double radius) {
        return x * x + y * y + z * z <= radius * radius;
    }

    public static boolean validMelee(boolean isPlayer, boolean isAlive, boolean sameItem, boolean itemBroken, boolean canceled) {
        return !isPlayer && isAlive && sameItem && !itemBroken && !canceled;
    }
}
