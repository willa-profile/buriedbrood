package dev.buriedbrood;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Silverfish;

public final class AbsorbBlocksGoal extends Goal {
    private final Silverfish fish;
    private ItemEntity target;
    private int scan;

    public AbsorbBlocksGoal(Silverfish fish) {
        this.fish = fish;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (--scan > 0) return target != null && target.isAlive();
        scan = ModConfig.scanDelay(fish.getRandom());
        double radius = ModConfig.VALUES.scanRadius.get();
        var found = new ArrayList<ItemEntity>();
        fish.level().getEntities(EntityTypes.ITEM, fish.getBoundingBox().inflate(radius), e -> e.isAlive() && !e.isRemoved() && SilverfishLogic.eligible(e.getItem()), found, ModConfig.VALUES.scanLimit.get());
        found.sort(Comparator.comparingDouble(e -> e.distanceToSqr(fish)));
        target = found.stream().filter(e -> fish.distanceToSqr(e) <= radius * radius).findFirst().orElse(null);
        return target != null;
    }

    @Override
    public boolean canContinueToUse() { return target != null && target.isAlive() && !target.isRemoved() && SilverfishLogic.eligible(target.getItem()) && fish.distanceToSqr(target) <= Math.pow(ModConfig.VALUES.scanRadius.get() * 1.5, 2); }

    @Override
    public void start() { if (target != null) fish.getNavigation().moveTo(target, 1.0); }

    @Override
    public void tick() {
        if (target == null || !target.isAlive()) return;
        double capture = ModConfig.VALUES.captureRadius.get();
        if (fish.distanceToSqr(target) <= capture * capture) {
            SilverfishLogic.absorb(fish, target);
            target = null;
            fish.getNavigation().stop();
            return;
        }
        if (fish.getNavigation().isDone() || fish.tickCount % 10 == 0) fish.getNavigation().moveTo(target, (int) Math.ceil(ModConfig.VALUES.navigationRadius.get()), 1.0);
    }

    @Override
    public void stop() { target = null; }
}
