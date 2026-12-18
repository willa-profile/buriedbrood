package dev.buriedbrood;

public record StageStats(double health, double attack, double speed) {
    public StageStats {
        if (health <= 0 || attack < 0 || speed <= 0) throw new IllegalArgumentException("Invalid silverfish stage stats");
    }
}
