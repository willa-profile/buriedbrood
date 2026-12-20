package dev.buriedbrood;

import java.util.List;
import java.util.Random;

public final class EmbeddedRules {
    private EmbeddedRules() {}

    public static boolean chance(Random random, double probability) { return chance(random.nextDouble(), probability); }

    public static boolean chance(double roll, double probability) { return probability > 0 && (probability >= 1 || roll < probability); }

    public static int extractionRequirement(Random random, int min, int max) {
        return min + random.nextInt(Math.max(1, max - min + 1));
    }

    public enum RemovalCause {
        KILLED,
        DISCARDED,
        UNLOADED_TO_CHUNK,
        UNLOADED_WITH_PLAYER,
        CHANGED_DIMENSION
    }

    public static boolean removalDrops(RemovalCause cause) {
        return cause == RemovalCause.KILLED || cause == RemovalCause.DISCARDED;
    }

    /**
     * Takes a snapshot of the current entries and clears the source collection.
     * Repeated calls therefore return entries only once, regardless of which
     * removal event reaches the shared drain path first.
     */
    public static <T> List<T> drainOnce(List<T> entries) {
        var drained = List.copyOf(entries);
        entries.clear();
        return drained;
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
