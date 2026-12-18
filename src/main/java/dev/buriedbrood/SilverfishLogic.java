package dev.buriedbrood;

import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;

public final class SilverfishLogic {
    private static final Identifier SPEED = Identifier.fromNamespaceAndPath(BuriedBrood.ID, "silverfish_speed");

    private SilverfishLogic() {}

    public static boolean eligible(ItemStack stack) {
        if (stack.isEmpty() || !(stack.getItem() instanceof BlockItem) || stack.is(ModTags.CANNOT_BE_ABSORBED)) return false;
        ItemContainerContents contents = stack.get(DataComponents.CONTAINER);
        if (contents != null && contents.nonEmptyItemCopyStream().findAny().isPresent()) return false;
        return !stack.has(DataComponents.CONTAINER_LOOT);
    }

    public static void initialize(Silverfish fish) {
        var state = EmbeddedState.read(fish);
        int stage = ModConfig.stages().stage(state.progress());
        if (stage != state.stage() || !fish.getPersistentData().getCompoundOrEmpty(BuriedBrood.ID).contains("stage")) {
            state.setStage(stage);
            state.save(fish);
        }
        apply(fish, state, false);
    }

    public static void apply(Silverfish fish, EmbeddedState state, boolean heal) {
        var rules = ModConfig.stages();
        int stage = rules.stage(state.progress());
        var health = fish.getAttribute(Attributes.MAX_HEALTH);
        var attack = fish.getAttribute(Attributes.ATTACK_DAMAGE);
        var speed = fish.getAttribute(Attributes.MOVEMENT_SPEED);
        if (health != null) {
            double before = health.getValue();
            health.setBaseValue(rules.health(stage));
            if (heal && stage > state.stage()) fish.heal((float) Math.max(0, rules.health(stage) - before));
            if (fish.getHealth() <= 0 || fish.getHealth() > fish.getMaxHealth()) fish.setHealth(fish.getMaxHealth());
        }
        if (attack != null) attack.setBaseValue(rules.attack(stage));

        if (speed != null) {
            speed.removeModifier(SPEED);
            if (rules.speed(stage) != 1.0) speed.addPermanentModifier(new AttributeModifier(SPEED, rules.speed(stage) - 1.0, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
        state.setStage(stage);
    }

    public static boolean absorb(Silverfish fish, ItemEntity item) {
        if (!item.isAlive() || item.isRemoved() || !eligible(item.getItem())) return false;
        var state = EmbeddedState.read(fish);
        var stack = item.getItem();
        int count = EmbeddedRules.captureCount(stack.getCount(), Integer.MAX_VALUE - state.progress());
        if (count <= 0) return false;
        int previous = state.stage();
        state.addProgress(count);
        apply(fish, state, true);
        if (count == stack.getCount()) item.discard(); else item.setItem(stack.copyWithCount(stack.getCount() - count));
        state.save(fish);
        EmbeddedSync.send(fish, state);
        disableMerge(fish, state);
        fish.level().playSound(null, fish.getX(), fish.getY(), fish.getZ(), net.minecraft.sounds.SoundEvents.SILVERFISH_HURT, net.minecraft.sounds.SoundSource.HOSTILE, 0.5f, 1.4f);
        if (previous != state.stage()) fish.level().broadcastEntityEvent(fish, (byte) 7);
        return true;
    }

    public static void disableMerge(Silverfish fish, EmbeddedState state) {
        if (state.progress() <= 0 && state.items().isEmpty()) return;
        fish.goalSelector.removeAllGoals(goal -> goal.getClass().getSimpleName().equals("SilverfishMergeWithStoneGoal"));
    }

    public static boolean sameEntity(Entity a, Entity b) { return a != null && b != null && a.getUUID().equals(b.getUUID()); }
}
