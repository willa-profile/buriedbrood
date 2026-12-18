package dev.buriedbrood;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.Enchantments;

public final class EmbeddedLogic {
    private EmbeddedLogic() {}

    public static boolean allowed(LivingEntity target) {
        return target != null && !(target instanceof Player) && !target.getType().builtInRegistryHolder().is(ModTags.CANNOT_EMBED);
    }

    public static boolean melee(ItemStack stack) {
        if (stack.isEmpty() || stack.isBroken() || stack.getItem() instanceof net.minecraft.world.item.BowItem || stack.getItem() instanceof net.minecraft.world.item.CrossbowItem) return false;
        return stack.is(ModTags.MELEE_WEAPONS) || stack.is(net.minecraft.tags.ItemTags.SWORDS) || stack.is(net.minecraft.tags.ItemTags.AXES) || stack.is(net.minecraft.tags.ItemTags.SPEARS) || stack.is(Items.MACE) || stack.is(Items.TRIDENT);
    }

    public static boolean melee(Player player, ItemStack stack) {
        if (!melee(stack)) return false;
        if (stack.is(Items.TRIDENT)) {
            var holder = player.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOYALTY);
            if (EnchantmentHelper.getItemEnchantmentLevel(holder, stack) > 0) return false;
        }
        return true;
    }

    public static boolean embed(LivingEntity target, ItemStack stack) { return embed(target, stack, null); }

    public static boolean embed(LivingEntity target, ItemStack stack, EmbeddedImpact.Capture capture) { return embed(target, stack, capture, .72); }

    public static boolean embed(LivingEntity target, ItemStack stack, EmbeddedImpact.Capture capture, double force) {
        if (!allowed(target) || target.level().isClientSide() || target.isRemoved() || !target.isAlive() || target.isDeadOrDying() || stack.isEmpty() || stack.isBroken()) return false;
        var state = EmbeddedState.read(target);
        if (state.items().size() >= ModConfig.VALUES.maxEmbedded.get()) return false;
        long id = state.next();
        if (capture != null) capture = capture.forItem(id);
        var placement = capture != null ? capture.placement() : EmbeddedPlacement.fallback(id, kind(stack));
        double depth = ExtractionProfile.entityDepth(stack, target, placement, force);
        double resistance = ExtractionProfile.entityResistance(target, placement);
        int required = ExtractionProfile.weapon(stack) == ExtractionProfile.Weapon.ARROW ? ModConfig.extraction(target.getRandom()) : ExtractionProfile.required(depth, target.getRandom(), false);
        if (!state.add(stack, required, placement, depth, resistance)) return false;
        state.save(target);
        EmbeddedSync.send(target, state, capture == null ? null : capture.impact().started(target.level().getGameTime()));
        if (target instanceof net.minecraft.world.entity.monster.Silverfish fish) SilverfishLogic.disableMerge(fish, state);
        MobReactions.onEmbed(target, id);
        return true;
    }

    public static EmbeddedPlacement.Kind kind(ItemStack stack) {
        if (stack.is(Items.TRIDENT)) return EmbeddedPlacement.Kind.THROWN;
        if (stack.getItem() instanceof net.minecraft.world.item.ArrowItem) return EmbeddedPlacement.Kind.ARROW;
        return EmbeddedPlacement.Kind.MELEE;
    }

    public static boolean arrow(AbstractArrow arrow, LivingEntity target) { return arrow(arrow, target, arrow.position()); }

    public static boolean arrow(AbstractArrow arrow, LivingEntity target, net.minecraft.world.phys.Vec3 hit) {
        if (arrow.level().isClientSide() || arrow.isRemoved() || !allowed(target) || target.isRemoved()) return false;
        if (arrow.getOwner() instanceof Player owner && owner.isCreative()) return false;
        if (arrow instanceof ThrownTrident) {
            if (arrow.pickup == AbstractArrow.Pickup.CREATIVE_ONLY || (arrow.pickup == AbstractArrow.Pickup.DISALLOWED && !(arrow.getOwner() instanceof Player))) return false;
        } else if (arrow.pickup != AbstractArrow.Pickup.ALLOWED) return false;
        ItemStack stack = arrow.getPickupItemStackOrigin();
        if (arrow instanceof ThrownTrident) {
            if ((stack == null || stack.isEmpty()) && arrow.getWeaponItem() != null && arrow.getWeaponItem().is(Items.TRIDENT)) stack = arrow.getWeaponItem();
            if (stack == null || stack.isEmpty() || !stack.is(Items.TRIDENT)) return false;
            var holder = arrow.level().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.LOYALTY);
            if (EnchantmentHelper.getItemEnchantmentLevel(holder, stack) > 0) return false;
        } else if (stack == null || stack.isEmpty() || stack.getItem() instanceof net.minecraft.world.item.BowItem || stack.getItem() instanceof net.minecraft.world.item.CrossbowItem) return false;
        if (!EmbeddedRules.chance(arrow.getRandom().nextDouble(), ModConfig.VALUES.arrowChance.get())) return false;
        if (target.isDeadOrDying()) {
            if (target.level() instanceof ServerLevel level) {
                var item = new net.minecraft.world.entity.item.ItemEntity(level, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), stack.copyWithCount(1));
                item.setDefaultPickUpDelay();
                level.addFreshEntity(item);
            }
            arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
            arrow.discard();
            return true;
        }
        var capture = EmbeddedImpact.projectile(arrow, target, hit, 0);
        double force = arrow instanceof ThrownTrident ? Math.min(1.6, .65 + arrow.getDeltaMovement().length() * .15) : .72;
        if (!embed(target, stack, capture, force)) return false;
        arrow.pickup = AbstractArrow.Pickup.DISALLOWED;
        arrow.discard();
        return true;
    }

    public static boolean extract(ServerPlayer player, LivingEntity target) {
        if (!target.isAlive() || target.isDeadOrDying() || target.level().isClientSide()) return false;
        if (ModConfig.VALUES.extractionShift.get() && !player.isSecondaryUseActive()) return false;
        if (!player.getMainHandItem().isEmpty()) return false;
        var state = EmbeddedState.read(target);
        if (state.items().isEmpty()) return false;
        if (player.distanceToSqr(target) > 36.0) return false;
        long now = target.level().getGameTime();
        if (state.last() != Long.MIN_VALUE && now - state.last() < ModConfig.VALUES.extractionCooldown.get()) return true;
        var selected = state.selected().orElseThrow();
        MobReactions.onExtraction(target, selected.id());
        state = EmbeddedState.read(target);
        state.setLast(now);
        var updated = state.advance(selected.id()).orElseThrow();
        if (updated.complete()) {
            state.save(target);
            EmbeddedSync.send(target, state);
            var stack = updated.copyStack();
            if (!player.getInventory().add(stack.copy())) {
                var drop = new net.minecraft.world.entity.item.ItemEntity(target.level(), target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), stack);
                drop.setDefaultPickUpDelay();
                target.level().addFreshEntity(drop);
            }
            player.sendOverlayMessage(Component.translatable("message.buriedbrood.extracted", stack.getHoverName(), state.items().size()));
        } else {
            state.save(target);
            EmbeddedSync.send(target, state);
            player.sendOverlayMessage(Component.translatable("message.buriedbrood.extraction_progress", updated.progress(), updated.required(), state.items().size()));
        }
        target.level().playSound(null, target.getX(), target.getY(), target.getZ(), SoundEvents.ITEM_PICKUP, SoundSource.PLAYERS, 0.5f, 1.2f);
        if (target.level() instanceof ServerLevel level) level.sendParticles(ParticleTypes.HAPPY_VILLAGER, target.getX(), target.getY() + target.getBbHeight() * 0.5, target.getZ(), 5, 0.25, 0.25, 0.25, 0.02);
        return true;
    }
}
