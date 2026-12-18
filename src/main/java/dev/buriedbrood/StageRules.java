package dev.buriedbrood;

public record StageRules(int second, int third, int fourth, StageStats one, StageStats two, StageStats three, StageStats four) {
    public StageRules {
        if (second < 1 || third <= second || fourth <= third) throw new IllegalArgumentException("Silverfish stage thresholds must strictly increase");
        if (one == null || two == null || three == null || four == null) throw new IllegalArgumentException("Silverfish stage stats are required");
    }

    public StageRules(int second, int third, int fourth) {
        this(second, third, fourth, new StageStats(4, 1, 1), new StageStats(8, 2, 1.1), new StageStats(14, 3, 1.2), new StageStats(20, 4, 1.3));
    }

    public static StageRules defaults() { return new StageRules(8, 24, 48); }

    public int stage(int progress) {
        if (progress >= fourth) return 4;
        if (progress >= third) return 3;
        if (progress >= second) return 2;
        return 1;
    }

    public double health(int stage) { return stats(stage).health(); }
    public double attack(int stage) { return stats(stage).attack(); }
    public double speed(int stage) { return stats(stage).speed(); }

    private StageStats stats(int stage) { return switch (stage) { case 2 -> two; case 3 -> three; case 4 -> four; default -> one; }; }

    public int target(int stage) { return switch (stage) { case 2 -> second; case 3 -> third; case 4 -> fourth; default -> 0; }; }
    public int maxProgress() { return fourth; }
}
