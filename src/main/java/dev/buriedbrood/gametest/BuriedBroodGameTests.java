package dev.buriedbrood.gametest;

import dev.buriedbrood.EmbeddedImpact;
import dev.buriedbrood.BlockEmbeds;
import dev.buriedbrood.BlockEmbedded;
import dev.buriedbrood.ExtractionManager;
import dev.buriedbrood.ExtractionStepBack;
import dev.buriedbrood.MobHoldManager;
import dev.buriedbrood.ExtractionAnimation;
import dev.buriedbrood.ExtractionProfile;
import dev.buriedbrood.MobReactions;
import dev.buriedbrood.MobReaction;
import dev.buriedbrood.ImpactGeometry;
import dev.buriedbrood.ImpactPhysics;
import dev.buriedbrood.PhysicsSync;
import dev.buriedbrood.WeaponCollision;
import dev.buriedbrood.EmbeddedLogic;
import dev.buriedbrood.EmbeddedPlacement;
import dev.buriedbrood.EmbeddedState;
import dev.buriedbrood.EmbeddedSync;
import dev.buriedbrood.PendingMelee;
import dev.buriedbrood.ModConfig;
import dev.buriedbrood.ModTags;
import dev.buriedbrood.SilverfishLogic;
import io.netty.channel.ChannelHandler;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityProcessor;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.entity.projectile.arrow.Arrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.gametest.ForgeGameTestHooks;
import net.minecraftforge.gametest.GameTest;
import net.minecraftforge.gametest.GameTestDontPrefix;
import net.minecraftforge.gametest.GameTestNamespace;
import net.minecraftforge.event.entity.player.AttackEntityEvent;
import net.minecraftforge.eventbus.api.listener.Priority;
import net.minecraftforge.registries.RegisterEvent;

@GameTestNamespace("buriedbrood")
@GameTestDontPrefix
public final class BuriedBroodGameTests {
    public static void register(RegisterEvent event) {
        event.register(net.minecraft.core.registries.Registries.TEST_FUNCTION, helper ->
                ForgeGameTestHooks.gatherTests(BuriedBroodGameTests.class, null)
                        .forEach((id, test) -> helper.register(id, test.consumer())));
    }

    @GameTest
    public static void silverfishInitialAndAbsorption(GameTestHelper helper) {
        var fish = helper.spawn(EntityTypes.SILVERFISH, 1, 1, 1);
        SilverfishLogic.initialize(fish);
        helper.assertTrue(fish.getHealth() == 4.0f, "initial health must be 4");
        var item = new ItemEntity(helper.getLevel(), fish.getX(), fish.getY(), fish.getZ(), new ItemStack(Items.STONE, 8));
        helper.getLevel().addFreshEntity(item);
        helper.assertTrue(SilverfishLogic.absorb(fish, item), "stone stack must be absorbed");
        var state = EmbeddedState.read(fish);
        helper.assertTrue(state.progress() == 8 && state.stage() == 2, "8 blocks must reach stage II");
        helper.assertTrue(fish.getMaxHealth() == 8.0f, "stage II health must be 8");
        helper.succeed();
    }

    @GameTest
    public static void embeddedStatePreservesComponents(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        var stack = new ItemStack(Items.DIAMOND_SWORD);
        stack.setDamageValue(7);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Buried"));
        helper.assertTrue(EmbeddedLogic.embed(zombie, stack), "item must embed");
        var state = EmbeddedState.read(zombie);
        helper.assertTrue(state.items().size() == 1, "one item must be stored");
        helper.assertTrue(ItemStack.isSameItemSameComponents(stack, state.items().getFirst().stack()), "components must survive persistence");
        helper.succeed();
    }

    @GameTest(maxTicks = 80)
    public static void extractionUsesSharedProgress(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        var player = helper.makeMockServerPlayerInLevel();
        player.snapTo(zombie.position());
        player.setShiftKeyDown(true);
        helper.assertTrue(EmbeddedLogic.embed(zombie, new ItemStack(Items.IRON_SWORD)), "item must embed");
        var initial = EmbeddedState.read(zombie).items().getFirst();
        if (initial.required() != 2) {
            var state = EmbeddedState.read(zombie);
            state.drain();
            state.add(new ItemStack(Items.IRON_SWORD), 2);
            state.save(zombie);
        }
        helper.assertTrue(EmbeddedLogic.extract(player, zombie), "first interaction must succeed");
        helper.assertTrue(EmbeddedState.read(zombie).items().getFirst().progress() == 1, "progress must be shared");
        helper.runAfterDelay(ModConfig.VALUES.extractionCooldown.get() + 1, () -> {
            helper.assertTrue(EmbeddedLogic.extract(player, zombie), "second interaction must succeed");
            helper.assertTrue(EmbeddedState.read(zombie).items().isEmpty(), "item must be removed after two interactions");
            helper.assertTrue(!EmbeddedLogic.extract(player, zombie), "a third interaction must not return a duplicate");
            helper.succeed();
        });
    }

    @GameTest
    public static void arrowPickupPolicy(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        var arrow = new Arrow(helper.getLevel(), zombie.getX(), zombie.getY(), zombie.getZ(), new ItemStack(Items.ARROW), new ItemStack(Items.BOW));
        arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        helper.assertTrue(!EmbeddedLogic.arrow(arrow, zombie), "creative arrow must not embed");
        arrow.pickup = AbstractArrow.Pickup.ALLOWED;
        helper.assertTrue(EmbeddedLogic.arrow(arrow, zombie), "pickup arrow must embed");
        helper.assertTrue(EmbeddedState.read(zombie).items().size() == 1, "one arrow must be stored");
        helper.succeed();
    }

    @GameTest
    public static void discardedEntityDropsItems(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        helper.assertTrue(EmbeddedLogic.embed(zombie, new ItemStack(Items.IRON_SWORD)), "item must embed");
        EmbeddedState.dropAll(zombie);
        helper.assertTrue(EmbeddedState.read(zombie).items().isEmpty(), "drop must drain atomically");
        helper.succeed();
    }

    @GameTest(maxTicks = 120)
    public static void meleeRealAttack(GameTestHelper helper) {
        double oldChance = ModConfig.VALUES.meleeChance.get();
        ModConfig.VALUES.meleeChance.set(1.0);
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        var player = survivalPlayer(helper);
        player.snapTo(zombie.position().add(0, 0, 1));
        var stack = new ItemStack(Items.DIAMOND_SWORD);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("real attack"));
        stack.setDamageValue(7);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(AttackEntityEvent.BUS.hasListeners(), "the attack event must have an ordinary listener");
        helper.assertTrue(net.minecraftforge.event.entity.living.LivingDamageEvent.BUS.hasListeners(), "the damage event must have an ordinary listener");
        float health = zombie.getHealth();
        player.attack(zombie);
        helper.assertTrue(zombie.getHealth() < health, "a real player attack must damage the mob");
        var immediate = player.getPersistentData().getCompoundOrEmpty("buriedbrood_pending");
        helper.assertTrue(immediate.getBooleanOr("damaged", false), "the real damage event must mark the pending attack: " + immediate);
        int durabilityAfterAttack = stack.getDamageValue();
        helper.assertTrue(durabilityAfterAttack == 8, "diamond sword durability must increase from 7 to 8 after the real attack; got " + durabilityAfterAttack);
        helper.runAfterDelay(3, () -> {
            var state = EmbeddedState.read(zombie);
            var pending = player.getPersistentData().getCompoundOrEmpty("buriedbrood_pending");
            helper.assertTrue(state.items().size() == 1, "real melee must embed exactly once; pending=" + pending + "; hand=" + player.getMainHandItem() + "; tick=" + player.tickCount);
            helper.assertTrue(player.getMainHandItem().isEmpty(), "embedded weapon must disappear from the hand");
            helper.assertTrue(state.items().getFirst().stack().is(Items.DIAMOND_SWORD), "the weapon itself must be embedded");
            helper.assertTrue(state.items().getFirst().stack().get(DataComponents.CUSTOM_NAME) != null, "weapon components must survive");
            helper.assertTrue(state.items().getFirst().stack().getDamageValue() == durabilityAfterAttack, "the embedded weapon must retain the actual post-attack durability");
            var fatal = helper.spawn(EntityTypes.ZOMBIE, 2, 1, 1);
            fatal.setNoAi(true);
            fatal.setHealth(0.5f);
            var fatalSword = new ItemStack(Items.DIAMOND_SWORD);
            player.setItemInHand(InteractionHand.MAIN_HAND, fatalSword);
            player.snapTo(fatal.position().add(0, 0, 1));
            player.doTick();
            player.attack(fatal);
            helper.assertTrue(!fatal.isAlive(), "a real fatal attack must kill the target; health=" + fatal.getHealth() + "; invulnerable=" + fatal.isInvulnerable() + "; hand=" + player.getMainHandItem() + "; attack=" + player.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) + "; strength=" + player.getAttackStrengthScale(0.5f));
            helper.runAfterDelay(3, () -> {
                helper.assertTrue(player.getMainHandItem() == fatalSword && !fatalSword.isEmpty(), "a fatal hit must not remove the weapon");
                var full = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 2);
                full.setNoAi(true);
                var fullState = EmbeddedState.read(full);
                for (int i = 0; i < ModConfig.VALUES.maxEmbedded.get(); i++) fullState.add(new ItemStack(Items.STONE), 2);
                fullState.save(full);
                var fullSword = new ItemStack(Items.DIAMOND_SWORD);
                player.setItemInHand(InteractionHand.MAIN_HAND, fullSword);
                player.snapTo(full.position().add(0, 0, 1));
                player.doTick();
                float fullHealth = full.getHealth();
                player.attack(full);
                helper.assertTrue(full.getHealth() < fullHealth, "the full-limit target must still receive real damage");
                helper.runAfterDelay(3, () -> {
                    helper.assertTrue(player.getMainHandItem() == fullSword && !fullSword.isEmpty(), "a full embedded limit must not remove the weapon");
                    helper.assertTrue(EmbeddedState.read(full).items().size() == ModConfig.VALUES.maxEmbedded.get(), "a full limit must not add another item");
                    var canceledTarget = helper.spawn(EntityTypes.ZOMBIE, 2, 1, 2);
                    canceledTarget.setNoAi(true);
                    var canceledSword = new ItemStack(Items.DIAMOND_SWORD);
                    player.setItemInHand(InteractionHand.MAIN_HAND, canceledSword);
                    player.snapTo(canceledTarget.position().add(0, 0, 1));
                    player.doTick();
                    AtomicBoolean canceled = new AtomicBoolean();
                    var listener = AttackEntityEvent.BUS.addListener(Priority.HIGHEST, (Predicate<AttackEntityEvent>) event -> {
                        if (event.getEntity() == player && event.getTarget() == canceledTarget) { canceled.set(true); return true; }
                        return false;
                    });
                    float before = canceledTarget.getHealth();
                    try { player.attack(canceledTarget); } finally { AttackEntityEvent.BUS.removeListener(listener); }
                    helper.assertTrue(canceled.get(), "the real Forge attack event must be observed and canceled");
                    helper.assertTrue(canceledTarget.getHealth() == before, "a canceled attack must not damage the target");
                    helper.runAfterDelay(3, () -> {
                        helper.assertTrue(player.getMainHandItem() == canceledSword && !canceledSword.isEmpty(), "a canceled attack must not remove the weapon");
                        helper.assertTrue(EmbeddedState.read(canceledTarget).items().isEmpty(), "a canceled attack must not embed anything");
                        ModConfig.VALUES.meleeChance.set(oldChance);
                        helper.succeed();
                    });
                });
            });
        });
    }

    @GameTest(maxTicks = 80)
    public static void miningRealBlockBreak(GameTestHelper helper) {
        double oldChance = ModConfig.VALUES.spawnChance.get();
        int oldY = ModConfig.VALUES.spawnY.get();
        ModConfig.VALUES.spawnChance.set(1.0);
        ModConfig.VALUES.spawnY.set(30);
        var player = survivalPlayer(helper);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.DIAMOND_PICKAXE));
        BlockPos origin = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos first = origin.atY(13);
        BlockPos second = origin.offset(4, 0, 0).atY(-8);
        BlockPos below = origin.offset(-4, 0, 0).atY(29);
        BlockPos boundary = origin.offset(0, 0, 4).atY(30);
        BlockPos above = origin.offset(0, 0, -4).atY(31);
        BlockPos wrongTag = origin.offset(4, 0, 4).atY(13);
        BlockPos nonPlayer = origin.offset(-4, 0, -4).atY(13);
        BlockPos creative = origin.offset(-4, 0, 4).atY(13);
        BlockPos canceled = origin.offset(4, 0, -4).atY(13);
        helper.assertTrue(net.minecraftforge.event.level.BlockEvent.BreakEvent.BUS.hasListeners(), "block-break event must have an ordinary listener");
        helper.assertTrue(Blocks.STONE.defaultBlockState().is(ModTags.SPAWNS_SILVERFISH), "stone must belong to the mod's mining tag");
        helper.assertTrue(Blocks.DEEPSLATE.defaultBlockState().is(ModTags.SPAWNS_SILVERFISH), "deepslate must belong to the mod's mining tag");
        helper.assertTrue(!Blocks.DIRT.defaultBlockState().is(ModTags.SPAWNS_SILVERFISH), "dirt must not belong to the mining tag");
        mineStone(helper, player, first, Blocks.STONE.defaultBlockState());
        mineStone(helper, player, second, Blocks.DEEPSLATE.defaultBlockState());
        mineStone(helper, player, below, Blocks.STONE.defaultBlockState());
        mineStone(helper, player, boundary, Blocks.STONE.defaultBlockState());
        mineStone(helper, player, above, Blocks.STONE.defaultBlockState());
        mineStone(helper, player, wrongTag, Blocks.DIRT.defaultBlockState());
        placeBlock(helper, nonPlayer, Blocks.STONE.defaultBlockState());
        var unsuitableBreaker = helper.spawn(EntityTypes.ZOMBIE, 2, 1, 1);
        unsuitableBreaker.setNoAi(true);
        helper.assertTrue(helper.getLevel().destroyBlock(nonPlayer, false, unsuitableBreaker, 3), "a non-player entity destruction must remove the block");
        placeBlock(helper, canceled, Blocks.STONE.defaultBlockState());
        player.snapTo(canceled.getX() + 0.5, canceled.getY() + 1, canceled.getZ() + 0.5);
        AtomicBoolean breakCanceled = new AtomicBoolean();
        var breakListener = net.minecraftforge.event.level.BlockEvent.BreakEvent.BUS.addListener(Priority.HIGHEST, (Predicate<net.minecraftforge.event.level.BlockEvent.BreakEvent>) event -> {
            if (event.getPlayer() == player && event.getPos().equals(canceled)) { breakCanceled.set(true); event.setResult(net.minecraftforge.common.util.Result.DENY); return true; }
            return false;
        });
        try { helper.assertTrue(!player.gameMode.destroyBlock(canceled), "a canceled Forge break must fail"); }
        finally { net.minecraftforge.event.level.BlockEvent.BreakEvent.BUS.removeListener(breakListener); }
        helper.assertTrue(breakCanceled.get(), "the real Forge block-break event must be observed and canceled");
        helper.assertTrue(helper.getLevel().getBlockState(canceled).is(Blocks.STONE), "a canceled break must leave the block in place");
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        mineStone(helper, player, creative, Blocks.STONE.defaultBlockState());
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(!fishNear(helper, first).isEmpty(), "a silverfish must spawn when mining at Y13");
            helper.assertTrue(fishNear(helper, first).getFirst().getHealth() == 4.0f, "the registered join event must initialize the spawned silverfish to 4 HP");
            helper.assertTrue(!fishNear(helper, second).isEmpty(), "a silverfish must spawn when mining at Y-8; nearby="+helper.getLevel().getEntitiesOfClass(Silverfish.class,new AABB(second).inflate(8)).size()+"; state="+helper.getLevel().getBlockState(second)+"; chance="+ModConfig.VALUES.spawnChance.get()+"; y="+ModConfig.VALUES.spawnY.get());
            helper.assertTrue(!fishNear(helper, below).isEmpty(), "Y29 must be below the configured boundary");
            helper.assertTrue(fishNear(helper, boundary).isEmpty(), "Y30 must not spawn at the exclusive boundary");
            helper.assertTrue(fishNear(helper, above).isEmpty(), "Y31 must not spawn above the boundary");
            helper.assertTrue(fishNear(helper, wrongTag).isEmpty(), "a block outside the tag must not spawn");
            helper.assertTrue(fishNear(helper, nonPlayer).isEmpty(), "destruction by a non-player entity must not spawn");
            helper.assertTrue(fishNear(helper, creative).isEmpty(), "creative destruction must not spawn");
            helper.assertTrue(fishNear(helper, canceled).isEmpty(), "a canceled block break must not spawn");
            ModConfig.VALUES.spawnChance.set(oldChance);
            ModConfig.VALUES.spawnY.set(oldY);
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 80)
    public static void arrowRealCollision(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        var player = survivalPlayer(helper);
        var bow = new ItemStack(Items.BOW);
        var ammo = new ItemStack(Items.ARROW);
        ammo.set(DataComponents.CUSTOM_NAME, Component.literal("real collision"));
        float health = zombie.getHealth();
        var arrow = shootArrow(helper, player, zombie, bow, ammo);
        helper.assertTrue(arrow.pickup == AbstractArrow.Pickup.ALLOWED, "an ordinary player-fired arrow must be pickup-allowed");
        helper.assertTrue(player.getItemInHand(InteractionHand.OFF_HAND).isEmpty(), "the vanilla bow must consume the arrow");
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(zombie.getHealth() < health, "the real projectile must damage the mob; arrow=" + arrow.position() + " velocity=" + arrow.getDeltaMovement() + " tick=" + arrow.tickCount + " removed=" + arrow.isRemoved() + " target=" + zombie.position());
            var state = EmbeddedState.read(zombie);
            helper.assertTrue(state.items().size() == 1, "real bow collision must embed exactly once; arrowCount=" + zombie.getArrowCount() + "; arrowRemoved=" + arrow.isRemoved() + "; pickup=" + arrow.pickup);
            helper.assertTrue(state.items().getFirst().stack().is(Items.ARROW), "the arrow itself must be embedded");
            helper.assertTrue(state.items().getFirst().stack().get(DataComponents.CUSTOM_NAME) != null, "arrow components must survive");
            helper.assertTrue(zombie.getArrowCount() == 0, "the vanilla arrow counter must not duplicate the embedded arrow");
            helper.assertTrue(player.getMainHandItem().is(Items.BOW), "the firing bow must remain in the hand");
            helper.runAfterDelay(12, () -> {
                zombie.setDeltaMovement(Vec3.ZERO);
                var secondAmmo = new ItemStack(Items.ARROW);
                secondAmmo.set(DataComponents.CUSTOM_NAME, Component.literal("second real collision"));
                var second = shootArrow(helper, player, zombie, bow, secondAmmo);
                helper.assertTrue(second.pickup == AbstractArrow.Pickup.ALLOWED, "second real arrow must initially allow pickup; got "+second.pickup);
                helper.runAfterDelay(8, () -> {
                    helper.assertTrue(EmbeddedState.read(zombie).items().size() == 2, "two real arrows must produce two embedded items, not duplicates; pickup=" + second.pickup + "; second=" + second.position() + "; removed=" + second.isRemoved() + "; target=" + zombie.position() + "; cooldown=" + zombie.damageCooldownTime + "; state=" + EmbeddedState.read(zombie).items().size() + "; chance=" + ModConfig.VALUES.arrowChance.get());
                    helper.assertTrue(zombie.getArrowCount() == 0, "the vanilla counter must stay zero after repeated real collisions");
                    helper.succeed();
                });
            });
        });
    }

    @GameTest(maxTicks = 60)
    public static void arrowInfinityVanilla(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        var player = survivalPlayer(helper);
        var bow = new ItemStack(Items.BOW);
        bow.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.INFINITY), 1);
        var ammo = new ItemStack(Items.ARROW);
        float health = zombie.getHealth();
        var arrow = shootArrow(helper, player, zombie, bow, ammo);
        helper.assertTrue(arrow.pickup == AbstractArrow.Pickup.CREATIVE_ONLY, "Infinity must preserve vanilla creative-only pickup");
        helper.assertTrue(player.getItemInHand(InteractionHand.OFF_HAND).getCount() == 1, "Infinity must not consume vanilla ammo");
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(zombie.getHealth() < health, "an Infinity arrow must still damage the mob");
            helper.assertTrue(EmbeddedState.read(zombie).items().isEmpty(), "Infinity arrows must not embed");
            helper.assertTrue(zombie.getArrowCount() == 1, "Infinity must retain the vanilla arrow counter");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 60)
    public static void arrowCreativeVanilla(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        var player = survivalPlayer(helper);
        player.gameMode.changeGameModeForPlayer(GameType.CREATIVE);
        var bow = new ItemStack(Items.BOW);
        var ammo = new ItemStack(Items.ARROW);
        float health = zombie.getHealth();
        var arrow = shootArrow(helper, player, zombie, bow, ammo);
        helper.assertTrue(arrow.pickup == AbstractArrow.Pickup.CREATIVE_ONLY, "Creative must preserve vanilla creative-only pickup");
        helper.assertTrue(player.getItemInHand(InteractionHand.OFF_HAND).getCount() == 1, "Creative must not consume vanilla ammo");
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(zombie.getHealth() < health, "a Creative arrow must still damage the mob");
            helper.assertTrue(EmbeddedState.read(zombie).items().isEmpty(), "Creative arrows must not embed");
            helper.assertTrue(zombie.getArrowCount() == 1, "Creative must retain the vanilla arrow counter");
            helper.succeed();
        });
    }

    @GameTest(maxTicks = 120)
    public static void arrowPersistence(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        var player = survivalPlayer(helper);
        var bow = new ItemStack(Items.BOW);
        var ammo = new ItemStack(Items.ARROW);
        ammo.set(DataComponents.CUSTOM_NAME, Component.literal("saved arrow"));
        shootArrow(helper, player, zombie, bow, ammo);
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(EmbeddedState.read(zombie).items().size() == 1, "the real arrow must embed before persistence");
            var output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, helper.getLevel().registryAccess());
            helper.assertTrue(zombie.save(output), "the vanilla entity save path must succeed");
            Path path;
            try {
                path = Files.createTempFile("buriedbrood-arrow-", ".nbt");
                NbtIo.writeCompressed(output.buildResult(), path);
                var data = NbtIo.readCompressed(path, NbtAccounter.unlimitedHeap());
                Files.deleteIfExists(path);
                zombie.remove(Entity.RemovalReason.UNLOADED_TO_CHUNK);
                helper.runAfterDelay(2, () -> {
                    var restored = (Zombie) EntityType.loadEntityRecursive(EntityTypes.ZOMBIE, data, helper.getLevel(), EntitySpawnReason.LOAD, EntityProcessor.NOP);
                    helper.assertTrue(restored != null, "vanilla entity loading must restore the zombie");
                    helper.assertTrue(helper.getLevel().addFreshEntity(restored), "the restored entity must enter the world");
                    restored.setNoAi(true);
                    var state = EmbeddedState.read(restored);
                    helper.assertTrue(state.items().size() == 1, "the arrow must survive vanilla disk serialization and loading");
                    helper.assertTrue(state.items().getFirst().stack().get(DataComponents.CUSTOM_NAME) != null, "the saved arrow components must survive");
                    player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
                    player.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
                    player.snapTo(restored.position().add(0, 0, 1));
                    player.setShiftKeyDown(true);
                    extractThroughEvent(helper, player, restored, state.items().getFirst().required());
                });
            } catch (IOException e) {
                helper.fail("vanilla entity disk serialization failed: " + e);
            }
        });
    }

    @GameTest
    public static void meleeAxeRealAttack(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        var player = survivalPlayer(helper);
        player.snapTo(zombie.position().add(0, 0, 1));
        var axe = new ItemStack(Items.DIAMOND_AXE);
        axe.set(DataComponents.CUSTOM_NAME, Component.literal("real axe"));
        player.setItemInHand(InteractionHand.MAIN_HAND, axe);
        double old = ModConfig.VALUES.meleeChance.get();
        ModConfig.VALUES.meleeChance.set(1.0);
        try {
            float health = zombie.getHealth();
            player.attack(zombie);
            helper.assertTrue(zombie.getHealth() < health, "a real axe attack must damage the target");
            PendingMelee.finish(player);
        } finally { ModConfig.VALUES.meleeChance.set(old); }
        var state = EmbeddedState.read(zombie);
        helper.assertTrue(state.items().size() == 1, "the real axe must embed exactly once");
        helper.assertTrue(state.items().getFirst().stack().is(Items.DIAMOND_AXE), "the axe itself must be embedded");
        helper.assertTrue(state.items().getFirst().stack().get(DataComponents.CUSTOM_NAME) != null, "axe components must survive");
        helper.assertTrue(state.items().getFirst().placement().kind() == EmbeddedPlacement.Kind.MELEE, "the axe must use a melee placement");
        helper.assertTrue(player.getMainHandItem().isEmpty(), "the embedded axe must leave the hand");
        helper.succeed();
    }

    @GameTest(maxTicks = 60)
    public static void embeddingAnimationState(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        var player = survivalPlayer(helper);
        player.snapTo(zombie.position().add(0, 0, 1));
        var first = new ItemStack(Items.DIAMOND_SWORD);
        first.setDamageValue(7);
        var capture = EmbeddedImpact.melee(zombie, player, 0);
        helper.assertTrue(EmbeddedLogic.embed(zombie, first, capture), "the first server-confirmed item must embed");
        var second = new ItemStack(Items.IRON_AXE);
        helper.assertTrue(EmbeddedLogic.embed(zombie, second, EmbeddedImpact.melee(zombie, player, 0)), "a successive item must embed independently");
        var state = EmbeddedState.read(zombie);
        helper.assertTrue(state.items().size() == 2, "successive embeddings must not overwrite each other");
        var a = state.items().get(0);
        var b = state.items().get(1);
        helper.assertTrue(a.id() != b.id(), "successive embeddings need distinct IDs");
        helper.assertTrue(!a.placement().point().equals(b.placement().point()), "successive embeddings need distinct final positions");
        var root = zombie.getPersistentData().getCompoundOrEmpty("buriedbrood");
        var list = root.getListOrEmpty("items");
        var saved = list.getCompound(0).orElseThrow();
        helper.assertTrue(saved.contains("placement"), "the final placement must persist");
        helper.assertTrue(!saved.contains("origin") && !saved.contains("duration") && !saved.contains("startTick") && !saved.contains("impact"), "transient animation data must not persist");
        var impact = capture.forItem(b.id()).impact().started(helper.getLevel().getGameTime());
        var packet = EmbeddedSync.packet(zombie, state, impact);
        helper.assertTrue(packet.impact() != null && packet.impact().itemId() == b.id(), "only the confirmed item may carry an impact");
        var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
        try {
            EmbeddedSync.CODEC.encode(buffer, packet);
            var decoded = EmbeddedSync.CODEC.decode(buffer);
            helper.assertTrue(decoded.entries().size() == 2 && decoded.impact().itemId() == b.id(), "network snapshots must preserve independent IDs and impact");
            helper.assertTrue(decoded.entries().getFirst().placement() != null, "network snapshots must preserve final placement");
        } finally { buffer.release(); }
        var staticPacket = EmbeddedSync.packet(zombie, state, null);
        helper.assertTrue(staticPacket.impact() == null && staticPacket.entries().size() == 2, "a late tracker must receive final placements without an animation");
        zombie.kill(helper.getLevel());
        helper.assertTrue(!zombie.isAlive(), "death must stop an in-progress embedding");
        helper.assertTrue(EmbeddedState.read(zombie).items().isEmpty(), "death must drain embedded state exactly once");
        var drops = helper.getLevel().getEntitiesOfClass(ItemEntity.class, zombie.getBoundingBox().inflate(3), item -> item.getItem().is(Items.DIAMOND_SWORD) || item.getItem().is(Items.IRON_AXE));
        helper.assertTrue(drops.size() == 2, "death must drop each embedded item once; got " + drops.size());
        helper.succeed();
    }

    @GameTest(maxTicks = 60)
    public static void tridentRealThrow(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        zombie.setNoGravity(true);
        var player = survivalPlayer(helper);
        player.snapTo(zombie.getX(), zombie.getY(), zombie.getZ() + 1.25, 180.0f, 0.0f);
        var stack = new ItemStack(Items.TRIDENT);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("real trident"));
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        helper.assertTrue(stack.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND).consumesAction(), "the real trident use path must start charging");
        int remaining = stack.getItem().getUseDuration(stack, player) - 10;
        helper.assertTrue(stack.getItem().releaseUsing(stack, helper.getLevel(), player, remaining), "the real trident release path must throw it");
        player.stopUsingItem();
        var projectiles = helper.getLevel().getEntitiesOfClass(net.minecraft.world.entity.projectile.arrow.ThrownTrident.class, zombie.getBoundingBox().inflate(6), trident -> trident.getOwner() == player);
        helper.assertTrue(projectiles.size() == 1, "the real trident must spawn exactly one projectile");
        var trident = projectiles.getFirst();
        helper.assertTrue(trident.pickup == AbstractArrow.Pickup.ALLOWED, "a survival trident must retain vanilla pickup policy");
        float health = zombie.getHealth();
        helper.runAfterDelay(4, () -> {
            helper.assertTrue(zombie.getHealth() < health, "the real trident must damage the mob; position=" + trident.position() + "; velocity=" + trident.getDeltaMovement());
            var state = EmbeddedState.read(zombie);
            helper.assertTrue(state.items().size() == 1, "the real trident must embed exactly once");
            helper.assertTrue(state.items().getFirst().stack().is(Items.TRIDENT), "the thrown trident itself must be embedded");
            helper.assertTrue(state.items().getFirst().placement().kind() == EmbeddedPlacement.Kind.THROWN, "the trident must use a thrown placement");
            helper.assertTrue(trident.isRemoved(), "the vanilla projectile must be removed after embedding");
            helper.succeed();
        });
    }

    @GameTest
    public static void renderedLimitKeepsNewestAndFifo(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        var state = EmbeddedState.read(zombie);
        helper.assertTrue(state.add(new ItemStack(Items.IRON_SWORD), 2), "the first FIFO item must be stored");
        helper.assertTrue(state.add(new ItemStack(Items.IRON_AXE), 2), "the second FIFO item must be stored");
        helper.assertTrue(state.add(new ItemStack(Items.DIAMOND_SWORD), 2), "the third FIFO item must be stored");
        state.save(zombie);
        int old = ModConfig.VALUES.renderedItems.get();
        ModConfig.VALUES.renderedItems.set(1);
        try {
            var latest = state.items().getLast();
            var packet = EmbeddedSync.packet(zombie, state, null);
            helper.assertTrue(packet.entries().size() == 1 && packet.entries().getFirst().id() == latest.id(), "the visual cap must prioritize the newest item");
            var older = state.items().getFirst();
            var impact = new EmbeddedImpact(older.id(), new Vec3(0, 0.6, 0.5), -1, 8, 10);
            var withImpact = EmbeddedSync.packet(zombie, state, impact);
            helper.assertTrue(withImpact.entries().size() == 1 && withImpact.entries().getFirst().id() == older.id() && withImpact.impact().itemId() == older.id(), "an explicitly confirmed impact must never be filtered out");
        } finally { ModConfig.VALUES.renderedItems.set(old); }
        helper.assertTrue(state.selected().orElseThrow().id() == state.items().getFirst().id(), "FIFO gameplay extraction must remain unchanged");
        helper.assertTrue(state.items().size() == 3, "the rendering cap must not remove stored gameplay items");
        helper.succeed();
    }

    @GameTest
    public static void trackingSnapshots(GameTestHelper helper) {
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 1, 1, 1);
        zombie.setNoAi(true);
        var first = trackingPlayer(helper);
        var second = trackingPlayer(helper);
        var stack = new ItemStack(Items.DIAMOND_SWORD);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("tracked"));
        helper.assertTrue(EmbeddedLogic.embed(zombie, stack), "the target must hold a server-confirmed item");
        drainPayloads(first.channel()); drainPayloads(second.channel());
        EmbeddedSync.sendTo(zombie, first.player());
        EmbeddedSync.sendTo(zombie, second.player());
        var a = readPayload(helper, first.channel());
        var b = readPayload(helper, second.channel());
        helper.assertTrue(a != null && b != null, "both tracking connections must receive a snapshot");
        helper.assertTrue(a.impact() == null && b.impact() == null, "late tracking snapshots must not replay animation");
        helper.assertTrue(a.entries().size() == 1 && b.entries().size() == 1, "both tracking snapshots must contain exactly one item");
        helper.assertTrue(a.entries().getFirst().id() == b.entries().getFirst().id(), "tracking snapshots must use the same stable item ID");
        helper.assertTrue(a.entries().getFirst().placement() != null && b.entries().getFirst().placement() != null, "both tracking snapshots must include final placement");
        helper.succeed();
    }

    @GameTest(maxTicks = 80)
    public static void largeEntityPlacement(GameTestHelper helper) {
        var slime = helper.spawn(EntityTypes.SLIME, 1, 1, 1); slime.setNoAi(true); slime.setSize(8, true);
        var player = survivalPlayer(helper); player.snapTo(slime.position().add(0, 0, 5), 180, 0);
        var ray = WeaponCollision.ray(player, slime); var capture = EmbeddedImpact.melee(slime, player, 0, ray);
        helper.assertTrue(EmbeddedLogic.embed(slime, new ItemStack(Items.DIAMOND_SWORD), capture), "a large slime must accept a weapon");
        var stored = EmbeddedState.read(slime).items().getFirst().placement();
        helper.assertTrue(stored != null && stored.point().isFinite() && stored.direction().lengthSqr() > .99, "large hitbox placement must be finite and oriented");
        helper.assertTrue(Math.abs(stored.point().x) > .35 || Math.abs(stored.point().z) > .35 || stored.point().y > .85 || stored.point().y < .15, "large placement must stay at the hitbox surface");
        var before = ExtractionManager.worldPoint(slime, stored.point()); Vec3 move = new Vec3(2, 0, 1); slime.snapTo(slime.position().add(move));
        var after = ExtractionManager.worldPoint(slime, stored.point()); helper.assertTrue(after.subtract(before).distanceTo(move) < 1e-6, "placement must follow translation");
        slime.setYRot(90); slime.yBodyRot = 90; var rotated = ExtractionManager.worldPoint(slime, stored.point());
        helper.assertTrue(rotated.distanceTo(slime.position()) > .5, "large rotated point must remain offset from the center");
        helper.assertTrue(EmbeddedState.read(slime).items().getFirst().placement().equals(stored), "motion must not rewrite stored local placement");
        var zombie = helper.spawn(EntityTypes.ZOMBIE, 2, 1, 1); zombie.setNoAi(true); helper.assertTrue(EmbeddedLogic.embed(zombie, new ItemStack(Items.IRON_SWORD)), "ordinary targets must still embed");
        helper.succeed();
    }

    @GameTest(maxTicks = 100)
    public static void crushContinuesToGround(GameTestHelper helper) {
        double oldBlock = ModConfig.VALUES.blockChance.get();
        ModConfig.VALUES.blockChance.set(0.0);
        var fish = helper.spawn(EntityTypes.SILVERFISH, 1, 1, 1); fish.setNoAi(true); fish.setNoGravity(true); var level = helper.getLevel();
        BlockPos floor = fish.blockPosition().below(), behind = floor.north(); level.setBlockAndUpdate(floor, Blocks.DIRT.defaultBlockState()); level.setBlockAndUpdate(behind, Blocks.DIRT.defaultBlockState()); level.setBlockAndUpdate(behind.above(), Blocks.AIR.defaultBlockState());
        var player = survivalPlayer(helper); player.snapTo(fish.position().add(0,0,1.2),180,50); var sword = new ItemStack(Items.DIAMOND_SWORD); sword.set(DataComponents.CUSTOM_NAME, Component.literal("one physical sword")); player.setItemInHand(InteractionHand.MAIN_HAND,sword); for (int i=0;i<30;i++) player.doTick();
        player.attack(fish);
        helper.runAfterDelay(3, () -> {
            helper.assertTrue(fish.isDeadOrDying(), "a strong large sword must crush a tiny mob; health="+fish.getHealth()+"; hand="+player.getMainHandItem()+"; pending="+player.getPersistentData().getCompoundOrEmpty("buriedbrood_pending")+"; strength="+player.getAttackStrengthScale(.5f)+"; force="+WeaponCollision.force(player,sword)+"; pos="+fish.position()+"; player="+player.position());
            helper.assertTrue(EmbeddedState.read(fish).items().isEmpty(), "a crushed target must not retain the sword");
            var entries = BlockEmbeds.get(level).at(behind); var floorEntries = BlockEmbeds.get(level).at(floor); helper.assertTrue(entries.size() + floorEntries.size() == 1, "the same sword must continue into ground exactly once");
            helper.assertTrue(player.getMainHandItem().isEmpty(), "the detached weapon must not automatically return to the player");
            var saved = entries.isEmpty() ? floorEntries.getFirst() : entries.getFirst(); helper.assertTrue(saved.stack().get(DataComponents.CUSTOM_NAME) != null, "the continued weapon must retain components");
            ModConfig.VALUES.blockChance.set(oldBlock); helper.succeed();
        });
    }

    @GameTest(maxTicks = 80)
    public static void blockMaterialsAndAngles(GameTestHelper helper) {
        var level = helper.getLevel(); var player = survivalPlayer(helper); var origin = helper.absolutePos(new BlockPos(1,1,1));
        var dirt = origin.offset(3,0,0); var wood = origin.offset(5,0,0); var stone = origin.offset(7,0,0); var bad = origin.offset(9,0,0);
        level.setBlockAndUpdate(dirt,Blocks.DIRT.defaultBlockState()); level.setBlockAndUpdate(wood,Blocks.OAK_PLANKS.defaultBlockState()); level.setBlockAndUpdate(stone,Blocks.STONE.defaultBlockState()); level.setBlockAndUpdate(bad,Blocks.OBSIDIAN.defaultBlockState());
        for (var pos : new BlockPos[]{dirt,wood,stone,bad}) level.setBlockAndUpdate(pos.above(),Blocks.AIR.defaultBlockState());
        var stack = new ItemStack(Items.DIAMOND_SWORD); var down = new Vec3(0,-1,0);
        helper.assertTrue(WeaponCollision.block(level,player,stack,hit(dirt),down,1.2,true), "dirt must accept a strong impact");
        helper.assertTrue(WeaponCollision.block(level,player,stack,hit(wood),down,1.2,true), "wood must accept a strong impact");
        helper.assertTrue(WeaponCollision.block(level,player,stack,hit(stone),down,1.2,true), "stone must accept a strong perpendicular impact");
        helper.assertTrue(BlockEmbeds.get(level).at(dirt).getFirst().depth() > BlockEmbeds.get(level).at(wood).getFirst().depth(), "loose material must allow deeper penetration than wood");
        helper.assertTrue(BlockEmbeds.get(level).at(wood).getFirst().depth() > BlockEmbeds.get(level).at(stone).getFirst().depth(), "wood must allow deeper penetration than stone");
        helper.assertTrue(!WeaponCollision.block(level,player,stack,hit(stone),down,.2,true), "weak impact must not penetrate stone");
        helper.assertTrue(!WeaponCollision.block(level,player,stack,hit(dirt),new Vec3(1,-.05,0),1.2,true), "grazing impact must not embed");
        helper.assertTrue(!WeaponCollision.block(level,player,stack,hit(bad),down,1.6,true), "unsupported material must reject embedding");
        var slab = origin.offset(11,0,0); level.setBlockAndUpdate(slab,Blocks.OAK_SLAB.defaultBlockState()); level.setBlockAndUpdate(slab.above(),Blocks.AIR.defaultBlockState()); var slabHit = new Vec3(slab.getX()+.5,slab.getY()+.5,slab.getZ()+.5); helper.assertTrue(ImpactGeometry.surface(level,slab,slabHit,net.minecraft.core.Direction.UP).y == slab.getY()+.5,"slab surface must use its actual half-height shape"); helper.assertTrue(WeaponCollision.block(level,player,stack,new net.minecraft.world.phys.BlockHitResult(slabHit,net.minecraft.core.Direction.UP,slab,false),down,1.2,true),"a wooden slab must accept a weapon on its actual top surface");
        helper.succeed();
    }

    @GameTest(maxTicks = 120)
    public static void blockExtractionSync(GameTestHelper helper) {
        var level = helper.getLevel(); var pos = helper.absolutePos(new BlockPos(1,1,1)); level.setBlockAndUpdate(pos,Blocks.OAK_PLANKS.defaultBlockState()); level.setBlockAndUpdate(pos.above(),Blocks.AIR.defaultBlockState());
        var a = trackingPlayer(helper); var b = trackingPlayer(helper); a.player().snapTo(Vec3.atCenterOf(pos).add(0,1,0)); b.player().snapTo(Vec3.atCenterOf(pos).add(0,1,0));
        var stack = new ItemStack(Items.IRON_SWORD); stack.set(DataComponents.CUSTOM_NAME,Component.literal("tracked extraction"));
        helper.assertTrue(WeaponCollision.block(level,a.player(),stack,hit(pos),new Vec3(0,-1,0),1.2,true),"test item must embed");
        var entry = BlockEmbeds.get(level).at(pos).getFirst(); drainPhysics(a.channel()); drainPhysics(b.channel()); PhysicsSync.snapshot(a.player(),pos); PhysicsSync.snapshot(b.player(),pos);
        helper.assertTrue(readPhysicsBlock(helper,a.channel()).entries().getFirst().created() == 0,"late block snapshots must not replay embedding"); helper.assertTrue(readPhysicsBlock(helper,b.channel()).entries().getFirst().id() == entry.id(),"both observers must see the same stable ID");
        helper.assertTrue(ExtractionManager.interactBlock(a.player(),pos,entry.worldPoint()),"first extraction must start"); helper.assertTrue(ExtractionManager.busy(a.player()),"server must reserve the extraction");
        helper.assertTrue(ExtractionManager.interactBlock(a.player(),pos,entry.worldPoint()),"repeat interaction must not start another extraction"); helper.assertTrue(!ExtractionManager.interactBlock(b.player(),pos,entry.worldPoint()),"second player must not extract the same item concurrently");
        drainPhysics(b.channel()); ExtractionManager.snapshotBlock(b.player(),pos); var late = readPhysicsExtraction(helper,b.channel()); helper.assertTrue(late != null && late.item() == entry.id() && late.phase() == PhysicsSync.Phase.START,"late observer must receive the active extraction snapshot");
        var startA = readPhysicsExtraction(helper,a.channel()); var startB = late; helper.assertTrue(startA != null && startB != null && startA.phase() == PhysicsSync.Phase.START && startA.item() == startB.item(),"both clients must receive the same start");
        ExtractionManager.cancel(a.player()); helper.assertTrue(BlockEmbeds.get(level).at(pos).size() == 1,"cancel must keep the item"); helper.assertTrue(!ExtractionManager.busy(a.player()),"cancel must release the owner");
        helper.assertTrue(ExtractionManager.interactBlock(b.player(),pos,entry.worldPoint()),"another player must be able to retry after cancel");
        helper.runAfterDelay(ModConfig.VALUES.extractionDuration.get()+2, () -> { helper.assertTrue(BlockEmbeds.get(level).at(pos).isEmpty(),"completion must remove the item atomically"); helper.assertTrue(inventoryCount(b.player(),Items.IRON_SWORD) == 1 && inventoryCount(a.player(),Items.IRON_SWORD) == 0,"only the completing player must receive one weapon"); helper.assertTrue(b.player().getMainHandItem().is(Items.IRON_SWORD),"completed extraction must return to the empty selected hand"); helper.assertTrue(!ExtractionManager.interactBlock(b.player(),pos,entry.worldPoint()),"repeat extraction after completion must fail"); helper.succeed(); });
    }

    @GameTest(maxTicks = 80)
    public static void blockPersistence(GameTestHelper helper) throws IOException {
        var level = helper.getLevel(); var player = survivalPlayer(helper); var pos = helper.absolutePos(new BlockPos(1,1,1)); level.setBlockAndUpdate(pos,Blocks.STONE.defaultBlockState()); level.setBlockAndUpdate(pos.above(),Blocks.AIR.defaultBlockState());
        var stack = new ItemStack(Items.DIAMOND_SWORD); stack.set(DataComponents.CUSTOM_NAME,Component.literal("persistent block")); stack.setDamageValue(9);
        helper.assertTrue(WeaponCollision.block(level,player,stack,hit(pos),new Vec3(0,-1,0),1.2,true),"test item must embed"); var item = BlockEmbeds.get(level).at(pos).getFirst();
        Path temp = Files.createTempDirectory("buriedbrood-saved-"); var storage = new net.minecraft.world.level.storage.SavedDataStorage(temp,level.getServer().getFixerUpper(),level.registryAccess()); storage.set(BlockEmbeds.TYPE,BlockEmbeds.get(level)); storage.saveAndJoin(); var restored = new net.minecraft.world.level.storage.SavedDataStorage(temp,level.getServer().getFixerUpper(),level.registryAccess()).get(BlockEmbeds.TYPE);
        helper.assertTrue(restored != null && restored.at(pos).size() == 1,"saved data must restore from disk"); var copy = restored.at(pos).getFirst(); helper.assertTrue(ItemStack.isSameItemSameComponents(item.stack(),copy.stack()),"components must survive restart"); helper.assertTrue(copy.point().equals(item.point()) && copy.depth() == item.depth(),"final placement and depth must survive"); helper.assertTrue(copy.created() == 0,"transient animation timing must not survive restart"); storage.close(); helper.succeed();
    }

    @GameTest(maxTicks = 100)
    public static void sequentialCollisions(GameTestHelper helper) {
        var level = helper.getLevel(); var first = helper.spawn(EntityTypes.SILVERFISH,1,1,2); var second = helper.spawn(EntityTypes.ENDERMITE,1,1,1); first.setNoAi(true); second.setNoAi(true); var player = survivalPlayer(helper); player.snapTo(first.position().add(0,0,1));
        BlockPos wall = second.blockPosition().north(); level.setBlockAndUpdate(wall,Blocks.OAK_PLANKS.defaultBlockState()); level.setBlockAndUpdate(wall.south(),Blocks.AIR.defaultBlockState());
        var stack = new ItemStack(Items.DIAMOND_SWORD); var ray = new WeaponCollision.Ray(first.position().add(0,.1,0),new Vec3(0,0,-1));
        helper.assertTrue(WeaponCollision.afterCrush(player,first,stack,ray,1.6),"sequential traversal must consume exactly one weapon");
        helper.assertTrue(second.isDeadOrDying(),"a second small target must be crushed when remaining force qualifies"); helper.assertTrue(BlockEmbeds.get(level).at(wall).size() == 1,"the same weapon must then embed in wood"); helper.assertTrue(EmbeddedState.read(first).items().isEmpty() && EmbeddedState.read(second).items().isEmpty(),"crushed entities must not store duplicate weapons"); helper.succeed();
    }

    @GameTest(maxTicks = 120)
    public static void extractionMaterials(GameTestHelper helper) {
        var level = helper.getLevel(); var origin = helper.absolutePos(new BlockPos(1,1,1)); var positions = new BlockPos[]{origin.offset(3,0,0),origin.offset(5,0,0),origin.offset(7,0,0)}; var blocks = new net.minecraft.world.level.block.Block[]{Blocks.DIRT,Blocks.OAK_PLANKS,Blocks.STONE};
        var players = new ServerPlayer[]{survivalPlayer(helper),survivalPlayer(helper),survivalPlayer(helper)};
        for (int i=0;i<3;i++) { var pos=positions[i]; level.setBlockAndUpdate(pos,blocks[i].defaultBlockState()); level.setBlockAndUpdate(pos.above(),Blocks.AIR.defaultBlockState()); players[i].snapTo(Vec3.atCenterOf(pos).add(0,1,0)); var stack=new ItemStack(Items.IRON_SWORD); stack.set(DataComponents.CUSTOM_NAME,Component.literal("material "+i)); helper.assertTrue(WeaponCollision.block(level,players[i],stack,hit(pos),new Vec3(0,-1,0),1.2,true),"material must accept weapon"); var entry=BlockEmbeds.get(level).at(pos).getFirst(); helper.assertTrue(ExtractionManager.interactBlock(players[i],pos,entry.worldPoint()),"extraction must start for material "+i); }
        helper.runAfterDelay(ModConfig.VALUES.extractionDuration.get()+2, () -> { for (int i=0;i<3;i++) { helper.assertTrue(BlockEmbeds.get(level).at(positions[i]).isEmpty(),"material item must be removed after completion"); helper.assertTrue(inventoryCount(players[i],Items.IRON_SWORD)==1,"material item must return once"); } helper.succeed(); });
    }

    @GameTest(maxTicks = 220)
    public static void deepTurtleExtraction(GameTestHelper helper) {
        var turtle = helper.spawn(EntityTypes.TURTLE, 1, 1, 1); turtle.setNoAi(true); turtle.setNoGravity(true);
        var a = trackingPlayer(helper); var b = trackingPlayer(helper); a.player().snapTo(turtle.position().add(0,0,1)); b.player().snapTo(turtle.position().add(0,0,1)); a.player().setOnGround(true); a.player().setShiftKeyDown(true); b.player().setShiftKeyDown(true);
        var stack = new ItemStack(Items.DIAMOND_SWORD); stack.setDamageValue(11); stack.set(DataComponents.CUSTOM_NAME,Component.literal("turtle blade")); stack.enchant(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS),2);
        var placement = new EmbeddedPlacement(new Vec3(0,.82,.25),new Vec3(0,-1,0),0,EmbeddedPlacement.Kind.MELEE); var capture = new EmbeddedImpact.Capture(placement,new EmbeddedImpact(0,new Vec3(0,.9,.8),-1,8,0));
        helper.assertTrue(EmbeddedLogic.embed(turtle,stack,capture,1.6),"strong sword must embed in turtle shell"); var item=EmbeddedState.read(turtle).items().getFirst(); helper.assertTrue(item.depth()>=.85 && item.required()>=10 && item.required()<=12,"extreme turtle shell embedding must require 10-12 interactions");
        drainPhysics(a.channel()); drainPhysics(b.channel()); helper.assertTrue(ExtractionManager.interactEntity(a.player(),turtle),"deep extraction must start"); helper.assertTrue(ExtractionManager.busy(a.player()),"deep extraction must reserve owner"); helper.assertTrue(EmbeddedState.read(turtle).items().getFirst().progress()==1,"first successful interaction must persist progress");
        var packet=readPhysicsExtraction(helper,a.channel()); helper.assertTrue(packet!=null && packet.context().twoHanded() && packet.context().brace() && packet.context().action()==ExtractionAnimation.Action.BRACE,"turtle extraction must synchronize bracing and both hands");
        ExtractionManager.snapshotEntity(b.player(),turtle); var snapshot=readPhysicsExtraction(helper,b.channel()); helper.assertTrue(snapshot!=null && snapshot.context().progress()==1 && snapshot.context().required()==item.required(),"late observer must receive current progress and requirement");
        deepEntityClicks(helper,a.player(),turtle,item.required()-1);
    }

    @GameTest(maxTicks = 220)
    public static void deepBlockExtraction(GameTestHelper helper) {
        var level=helper.getLevel(); var pos=helper.absolutePos(new BlockPos(1,1,1)); level.setBlockAndUpdate(pos,Blocks.OAK_PLANKS.defaultBlockState()); level.setBlockAndUpdate(pos.above(),Blocks.AIR.defaultBlockState()); var a=trackingPlayer(helper); a.player().snapTo(Vec3.atCenterOf(pos).add(0,1,0)); a.player().setOnGround(true);
        var stack=new ItemStack(Items.IRON_AXE); stack.setDamageValue(4); stack.set(DataComponents.CUSTOM_NAME,Component.literal("deep block axe")); helper.assertTrue(WeaponCollision.block(level,a.player(),stack,hit(pos),new Vec3(0,-1,0),1.6,true),"strong axe must embed deeply in wood"); var item=BlockEmbeds.get(level).at(pos).getFirst(); helper.assertTrue(item.required()>=10 && item.required()<=12,"extreme block depth must require 10-12 interactions");
        drainPhysics(a.channel()); helper.assertTrue(ExtractionManager.interactBlock(a.player(),pos,item.worldPoint()),"deep block extraction must start"); var packet=readPhysicsExtraction(helper,a.channel()); helper.assertTrue(packet!=null && packet.context().twoHanded() && packet.context().brace() && packet.context().progress()==1,"block extraction must synchronize two hands and bracing");
        deepBlockClicks(helper,a.player(),pos,item.id(),item.required()-1);
    }

    @GameTest(maxTicks = 100)
    public static void interruptedDeepExtraction(GameTestHelper helper) {
        var turtle=helper.spawn(EntityTypes.TURTLE,1,1,1); turtle.setNoAi(true); var a=trackingPlayer(helper); var b=trackingPlayer(helper); a.player().snapTo(turtle.position().add(0,0,1)); b.player().snapTo(turtle.position().add(0,0,1)); a.player().setShiftKeyDown(true); b.player().setShiftKeyDown(true); a.player().setOnGround(true); b.player().setOnGround(true);
        var state=EmbeddedState.read(turtle); var stack=new ItemStack(Items.IRON_SWORD); stack.set(DataComponents.CUSTOM_NAME,Component.literal("interrupted")); state.add(stack,10,new EmbeddedPlacement(new Vec3(0,.82,.25),new Vec3(0,-1,0),0,EmbeddedPlacement.Kind.MELEE),.92,.72); state.save(turtle);
        a.player().setItemInHand(InteractionHand.OFF_HAND,new ItemStack(Items.SHIELD)); helper.assertTrue(ExtractionManager.interactEntity(a.player(),turtle),"offhand rejection must consume the interaction"); helper.assertTrue(!ExtractionManager.busy(a.player()) && EmbeddedState.read(turtle).items().getFirst().progress()==0,"occupied offhand must not start or advance deep extraction"); a.player().setItemInHand(InteractionHand.OFF_HAND,ItemStack.EMPTY);
        helper.assertTrue(ExtractionManager.interactEntity(a.player(),turtle),"empty hands must start extraction"); helper.assertTrue(EmbeddedState.read(turtle).items().getFirst().progress()==1,"accepted click must be durable"); ExtractionManager.cancel(a.player()); helper.assertTrue(!ExtractionManager.busy(a.player()) && EmbeddedState.read(turtle).items().size()==1,"interruption must retain item and release owner");
        helper.runAfterDelay(ModConfig.VALUES.extractionCooldown.get()+1,() -> { helper.assertTrue(ExtractionManager.interactEntity(b.player(),turtle),"second player must resume shared progress"); helper.assertTrue(EmbeddedState.read(turtle).items().getFirst().progress()==2,"second player must continue the same progress"); helper.assertTrue(ItemStack.isSameItemSameComponents(stack,EmbeddedState.read(turtle).items().getFirst().stack()),"interruption must preserve components"); ExtractionManager.cancel(b.player()); helper.succeed(); });
    }

    @GameTest(maxTicks = 100)
    public static void mobReactionCooldown(GameTestHelper helper) {
        var turtle=helper.spawn(EntityTypes.TURTLE,1,1,1); turtle.setNoAi(true); var large=helper.spawn(EntityTypes.SLIME,2,1,1); large.setNoAi(true); large.setSize(8,true); var tracking=trackingPlayer(helper); tracking.player().snapTo(turtle.position().add(0,0,1));
        var stack=new ItemStack(Items.IRON_SWORD); stack.set(DataComponents.CUSTOM_NAME,Component.literal("reaction blade")); helper.assertTrue(EmbeddedLogic.embed(turtle,stack),"turtle must hold item"); var id=EmbeddedState.read(turtle).items().getFirst().id(); var before=EmbeddedState.read(turtle); helper.assertTrue(before.reactionStart()!=Long.MIN_VALUE && before.reactionItem()==id,"embedding must schedule a reaction for the correct item"); helper.assertTrue(before.reactionNext()-helper.getLevel().getGameTime()>=80 && before.reactionNext()-helper.getLevel().getGameTime()<=160,"autonomous cooldown must be randomized in configured range"); var box=turtle.getBoundingBox(); var health=turtle.getHealth();
        helper.assertTrue(!MobReactions.trigger(turtle,id,helper.getLevel().getGameTime()+1,false),"reaction cooldown must reject immediate repeat"); helper.assertTrue(ItemStack.isSameItemSameComponents(stack,EmbeddedState.read(turtle).items().getFirst().stack()),"reaction must not modify item"); helper.assertTrue(turtle.getBoundingBox().equals(box) && turtle.getHealth()==health && turtle.isNoAi(),"reaction must not mutate hitbox, health or AI");
        drainPhysics(tracking.channel()); MobReactions.snapshot(tracking.player(),turtle); var packet=readPhysicsReaction(helper,tracking.channel()); helper.assertTrue(packet!=null && packet.anatomy()==ExtractionProfile.Target.TURTLE && packet.item()==id,"late observer must receive turtle reaction snapshot");
        helper.assertTrue(EmbeddedLogic.embed(large,new ItemStack(Items.IRON_AXE)),"large target must accept item"); var largeId=EmbeddedState.read(large).items().getFirst().id(); helper.assertTrue(MobReactions.trigger(large,largeId,helper.getLevel().getGameTime()+1,true),"large target reaction must be safe");
        helper.runAfterDelay(35,() -> { int old=EmbeddedState.read(turtle).reactionVariant(); helper.assertTrue(MobReactions.trigger(turtle,id,helper.getLevel().getGameTime()+1,false),"reaction must recover after animation cooldown"); helper.assertTrue(EmbeddedState.read(turtle).reactionVariant()!=old,"reaction variant must not repeat immediately"); helper.assertTrue(EmbeddedState.read(turtle).items().size()==1,"reaction must never remove item"); helper.succeed(); });
    }

    @GameTest(maxTicks = 80)
    public static void heldMobKeepsMeleeGoalAndStopsWalking(GameTestHelper helper) {
        var zombie=helper.spawn(EntityTypes.ZOMBIE,1,1,1); var player=survivalPlayer(helper); player.snapTo(zombie.position().add(0,0,2.6)); player.setShiftKeyDown(true); zombie.setTarget(player);
        var melee=zombie.goalSelector.getAvailableGoals().stream().filter(goal -> goal.getGoal() instanceof net.minecraft.world.entity.ai.goal.MeleeAttackGoal).findFirst().orElse(null);
        helper.assertTrue(melee!=null,"vanilla melee attack goal must remain installed");
        var state=EmbeddedState.read(zombie); state.add(new ItemStack(Items.IRON_SWORD),3,new EmbeddedPlacement(new Vec3(0,.5,.2),new Vec3(0,0,1),0,EmbeddedPlacement.Kind.MELEE),.4,.3); state.save(zombie);
        helper.assertTrue(ExtractionManager.interactEntity(player,zombie) && MobHoldManager.isHeld(zombie),"successful extraction must acquire the zombie"); var start=zombie.position();
        helper.runAfterDelay(6,() -> { helper.assertTrue(zombie.goalSelector.getAvailableGoals().contains(melee),"hold must not remove the melee goal"); helper.assertTrue(!MobHoldManager.shouldStopMoveGoal(melee.isRunning(),melee.getFlags().contains(net.minecraft.world.entity.ai.goal.Goal.Flag.MOVE),true),"movement suppression must not stop a running melee goal"); double dx=zombie.getX()-start.x, dz=zombie.getZ()-start.z; helper.assertTrue(dx*dx+dz*dz<.02,"mob's own horizontal movement must be suppressed"); ExtractionManager.cancel(player); helper.succeed(); });
    }

    @GameTest(maxTicks = 100)
    public static void mobHoldOwnershipAndCancellation(GameTestHelper helper) {
        var turtle=helper.spawn(EntityTypes.TURTLE,1,1,1); turtle.setNoAi(true); turtle.setNoGravity(true);
        var a=survivalPlayer(helper); var b=survivalPlayer(helper); a.snapTo(turtle.position().add(0,0,2.6)); b.snapTo(turtle.position().add(0,0,2.6)); a.setShiftKeyDown(true); b.setShiftKeyDown(true);
        helper.assertTrue(!ExtractionManager.interactEntity(a,turtle) && !MobHoldManager.isHeld(turtle),"an unsuccessful probe with no embedded item must not start a hold");
        var state=EmbeddedState.read(turtle); var stack=new ItemStack(Items.IRON_SWORD); var placement=new EmbeddedPlacement(new Vec3(0,.5,.2),new Vec3(0,0,1),0,EmbeddedPlacement.Kind.MELEE); state.add(stack,3,placement,.4,.3); state.save(turtle); long item=state.items().getFirst().id();
        helper.assertTrue(ExtractionManager.interactEntity(a,turtle),"first successful interaction must start extraction"); helper.assertTrue(MobHoldManager.isHeldBy(turtle,a.getUUID()),"hold must begin only after progress advances"); helper.assertTrue(EmbeddedState.read(turtle).items().getFirst().progress()==1,"first successful click must persist progress");
        helper.assertTrue(ExtractionManager.interactEntity(b,turtle),"competing interaction must be consumed with rejection feedback"); helper.assertTrue(MobHoldManager.holderOf(turtle).equals(a.getUUID()) && EmbeddedState.read(turtle).items().getFirst().progress()==1,"a second player must not take the hold or advance progress");
        ExtractionManager.cancel(a); helper.assertTrue(!MobHoldManager.isHeld(turtle) && !ExtractionManager.busy(a),"explicit cancellation must release the hold immediately"); helper.assertTrue(MobHoldManager.canStart(turtle,b.getUUID(),item),"release must make the mob available to another player");
        helper.runAfterDelay(ModConfig.VALUES.extractionCooldown.get()+1,() -> { helper.assertTrue(ExtractionManager.interactEntity(b,turtle),"new player must resume after the existing item cooldown"); helper.assertTrue(MobHoldManager.isHeldBy(turtle,b.getUUID()),"new extraction must acquire the released mob"); ExtractionManager.cancel(b); helper.assertTrue(!MobHoldManager.isHeld(turtle),"cleanup cancellation must release the new hold"); helper.succeed(); });
    }

    @GameTest(maxTicks = 120)
    public static void mobHoldTimeoutReleasesWithoutAnotherInteraction(GameTestHelper helper) {
        int oldTimeout=ModConfig.VALUES.holdTimeoutTicks.get(); ModConfig.VALUES.holdTimeoutTicks.set(20);
        var zombie=helper.spawn(EntityTypes.ZOMBIE,1,1,1); zombie.setNoAi(true); var player=survivalPlayer(helper); player.snapTo(zombie.position().add(0,0,2.6)); player.setShiftKeyDown(true);
        var state=EmbeddedState.read(zombie); state.add(new ItemStack(Items.IRON_SWORD),3,new EmbeddedPlacement(new Vec3(0,.5,.2),new Vec3(0,0,1),0,EmbeddedPlacement.Kind.MELEE),.4,.3); state.save(zombie);
        helper.assertTrue(ExtractionManager.interactEntity(player,zombie) && MobHoldManager.isHeld(zombie),"successful interaction must start a hold");
        helper.runAfterDelay(21,() -> { helper.assertTrue(!MobHoldManager.isHeld(zombie) && !ExtractionManager.busy(player),"no successful interaction for the configured timeout must cancel and release"); ModConfig.VALUES.holdTimeoutTicks.set(oldTimeout); helper.succeed(); });
    }

    @GameTest(maxTicks = 120)
    public static void mobHoldReleasesOnDamageAndDeath(GameTestHelper helper) {
        var level=helper.getLevel(); var player=survivalPlayer(helper); player.setShiftKeyDown(true);
        var damaged=helper.spawn(EntityTypes.ZOMBIE,1,1,1); damaged.setNoAi(true); player.snapTo(damaged.position().add(0,0,2.6));
        var state=EmbeddedState.read(damaged); state.add(new ItemStack(Items.IRON_SWORD),3,new EmbeddedPlacement(new Vec3(0,.5,.2),new Vec3(0,0,1),0,EmbeddedPlacement.Kind.MELEE),.4,.3); state.save(damaged);
        helper.assertTrue(ExtractionManager.interactEntity(player,damaged) && MobHoldManager.isHeld(damaged),"successful extraction must hold the mob");
        damaged.hurtServer(level,level.damageSources().generic(),1.0f);
        helper.assertTrue(!MobHoldManager.isHeld(damaged) && !ExtractionManager.busy(player),"positive third-party damage must cancel the hold");
        var dead=helper.spawn(EntityTypes.ZOMBIE,2,1,1); dead.setNoAi(true); player.snapTo(dead.position().add(0,0,2.6));
        var deadState=EmbeddedState.read(dead); deadState.add(new ItemStack(Items.IRON_SWORD),3,new EmbeddedPlacement(new Vec3(0,.5,.2),new Vec3(0,0,1),0,EmbeddedPlacement.Kind.MELEE),.4,.3); deadState.save(dead);
        helper.assertTrue(ExtractionManager.interactEntity(player,dead) && MobHoldManager.isHeld(dead),"another mob can be held after damage release");
        dead.kill(level);
        helper.assertTrue(!MobHoldManager.isHeld(dead) && !ExtractionManager.busy(player),"mob death must release the hold immediately");
        var disconnect=helper.spawn(EntityTypes.ZOMBIE,3,1,1); disconnect.setNoAi(true); player.snapTo(disconnect.position().add(0,0,2.6));
        var disconnectState=EmbeddedState.read(disconnect); disconnectState.add(new ItemStack(Items.IRON_SWORD),3,new EmbeddedPlacement(new Vec3(0,.5,.2),new Vec3(0,0,1),0,EmbeddedPlacement.Kind.MELEE),.4,.3); disconnectState.save(disconnect);
        helper.assertTrue(ExtractionManager.interactEntity(player,disconnect) && MobHoldManager.isHeld(disconnect),"disconnect path fixture must acquire the mob");
        ExtractionManager.cancel(player,MobHoldManager.Reason.DISCONNECT);
        helper.assertTrue(!MobHoldManager.isHeld(disconnect),"disconnect cancellation path must release the hold immediately"); helper.succeed();
    }

    @GameTest
    public static void stepBackSafetyRejectsHazardsAndLedges(GameTestHelper helper) {
        var level=helper.getLevel(); var player=survivalPlayer(helper); var feet=helper.absolutePos(new BlockPos(2,2,2));
        level.setBlockAndUpdate(feet.below(),Blocks.STONE.defaultBlockState()); level.setBlockAndUpdate(feet,Blocks.AIR.defaultBlockState()); level.setBlockAndUpdate(feet.above(),Blocks.AIR.defaultBlockState());
        var clear=new Vec3(feet.getX()+.5,feet.getY(),feet.getZ()+.5); player.snapTo(clear);
        helper.assertTrue(ExtractionStepBack.isSafe(level,player,clear),"a clear position with ground is safe"); helper.assertTrue(ExtractionStepBack.canMove(level,player,clear,Vec3.ZERO),"a collision-free grounded step is allowed");
        var wall=feet.east(); level.setBlockAndUpdate(wall,Blocks.STONE.defaultBlockState()); var wallPoint=new Vec3(wall.getX()+.5,wall.getY(),wall.getZ()+.5); helper.assertTrue(!ExtractionStepBack.canMove(level,player,wallPoint,wallPoint.subtract(clear)),"a wall must block movement before a step is applied"); level.setBlockAndUpdate(wall,Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(feet,Blocks.STONE.defaultBlockState()); helper.assertTrue(!ExtractionStepBack.isSafe(level,player,clear),"solid blocks must block the step-back");
        level.setBlockAndUpdate(feet,Blocks.LAVA.defaultBlockState()); helper.assertTrue(!ExtractionStepBack.isSafe(level,player,clear),"lava must block the step-back");
        level.setBlockAndUpdate(feet,Blocks.FIRE.defaultBlockState()); helper.assertTrue(!ExtractionStepBack.isSafe(level,player,clear),"fire must block the step-back");
        level.setBlockAndUpdate(feet,Blocks.AIR.defaultBlockState()); level.setBlockAndUpdate(feet.below(),Blocks.MAGMA_BLOCK.defaultBlockState()); helper.assertTrue(!ExtractionStepBack.isSafe(level,player,clear),"magma footing must block the step-back");
        level.setBlockAndUpdate(feet.below(),Blocks.AIR.defaultBlockState());
        helper.assertTrue(!ExtractionStepBack.isSafe(level,player,clear),"a ledge or void without nearby ground must block the step-back"); helper.succeed();
    }

    @GameTest(maxTicks = 100)
    public static void finalClickInterruption(GameTestHelper helper) {
        var turtle=helper.spawn(EntityTypes.TURTLE,1,1,1); turtle.setNoAi(true); var a=survivalPlayer(helper); var b=survivalPlayer(helper); a.snapTo(turtle.position().add(0,0,1)); b.snapTo(turtle.position().add(0,0,1)); a.setShiftKeyDown(true); b.setShiftKeyDown(true);
        var stack=new ItemStack(Items.IRON_SWORD); stack.setDamageValue(7); stack.set(DataComponents.CUSTOM_NAME,Component.literal("final click")); var state=EmbeddedState.read(turtle); state.add(stack,2,new EmbeddedPlacement(new Vec3(0,.8,.25),new Vec3(0,-1,0),0,EmbeddedPlacement.Kind.MELEE),.8,.72); var id=state.items().getFirst().id(); state.advance(id); state.save(turtle);
        helper.assertTrue(ExtractionManager.interactEntity(a,turtle),"final interaction must start"); helper.assertTrue(MobHoldManager.isHeldBy(turtle,a.getUUID()),"the mob must remain held through the finishing animation"); helper.assertTrue(EmbeddedState.read(turtle).items().size()==1 && EmbeddedState.read(turtle).items().getFirst().progress()==1,"final click must not remove item before animation"); ExtractionManager.cancel(a); helper.assertTrue(!MobHoldManager.isHeld(turtle),"final-click cancellation must release the hold"); helper.assertTrue(EmbeddedState.read(turtle).last()==Long.MIN_VALUE,"final-click cancellation must clear temporary cooldown"); helper.assertTrue(ItemStack.isSameItemSameComponents(stack,EmbeddedState.read(turtle).items().getFirst().stack()),"final-click interruption must preserve stack"); helper.assertTrue(ExtractionManager.interactEntity(b,turtle),"another player must retry final click immediately"); helper.assertTrue(MobHoldManager.isHeldBy(turtle,b.getUUID()),"retry must acquire the released mob"); helper.runAfterDelay(ModConfig.VALUES.extractionDuration.get()+12,() -> { helper.assertTrue(EmbeddedState.read(turtle).items().isEmpty() && inventoryCount(b,Items.IRON_SWORD)==1 && inventoryCount(a,Items.IRON_SWORD)==0,"retry must transfer exactly one item to the completing player"); helper.assertTrue(!MobHoldManager.isHeld(turtle),"successful completion must release the mob"); helper.succeed(); });
    }

    @GameTest(maxTicks = 80)
    public static void weaponDepthProfiles(GameTestHelper helper) {
        var turtle=helper.spawn(EntityTypes.TURTLE,1,1,1); var zombie=helper.spawn(EntityTypes.ZOMBIE,2,1,1); var slime=helper.spawn(EntityTypes.SLIME,1,1,2); slime.setSize(8,true); var fish=helper.spawn(EntityTypes.SILVERFISH,2,1,2); turtle.setNoAi(true); zombie.setNoAi(true); slime.setNoAi(true); fish.setNoAi(true);
        var shell=new EmbeddedPlacement(new Vec3(0,.82,.25),new Vec3(0,-1,0),0,EmbeddedPlacement.Kind.MELEE); var flesh=new EmbeddedPlacement(new Vec3(0,.3,.25),new Vec3(0,-1,0),0,EmbeddedPlacement.Kind.MELEE);
        helper.assertTrue(ExtractionProfile.target(turtle)==ExtractionProfile.Target.TURTLE && ExtractionProfile.target(zombie)==ExtractionProfile.Target.HUMANOID && ExtractionProfile.target(slime)==ExtractionProfile.Target.LARGE && ExtractionProfile.target(fish)==ExtractionProfile.Target.SMALL,"known anatomy classes must be distinct");
        helper.assertTrue(ExtractionProfile.weapon(new ItemStack(Items.IRON_SWORD))==ExtractionProfile.Weapon.SWORD && ExtractionProfile.weapon(new ItemStack(Items.IRON_AXE))==ExtractionProfile.Weapon.AXE && ExtractionProfile.weapon(new ItemStack(Items.TRIDENT))==ExtractionProfile.Weapon.TRIDENT && ExtractionProfile.weapon(new ItemStack(Items.MACE))==ExtractionProfile.Weapon.MACE && ExtractionProfile.weapon(new ItemStack(Items.ARROW))==ExtractionProfile.Weapon.ARROW,"vanilla weapon classes must be recognized");
        helper.assertTrue(ExtractionProfile.entityDepth(new ItemStack(Items.IRON_SWORD),turtle,shell,1.6)>ExtractionProfile.entityDepth(new ItemStack(Items.IRON_SWORD),turtle,flesh,1.6),"shell must increase depth"); helper.assertTrue(ExtractionProfile.entityDepth(new ItemStack(Items.IRON_SWORD),zombie,flesh,1.6)>ExtractionProfile.entityDepth(new ItemStack(Items.IRON_SWORD),zombie,flesh,.3),"force must affect depth"); helper.assertTrue(ExtractionProfile.entityDepth(new ItemStack(Items.IRON_SWORD),zombie,flesh,1.6)>ExtractionProfile.entityDepth(new ItemStack(Items.IRON_AXE),zombie,flesh,1.6),"weapon geometry must affect depth"); helper.assertTrue(ExtractionProfile.entityDepth(new ItemStack(Items.IRON_SWORD),zombie,flesh,1.6)>=.85 && ExtractionProfile.entityDepth(new ItemStack(Items.IRON_AXE),zombie,flesh,1.6)>=.85,"maximum force must allow extreme depth for swords and axes"); helper.succeed();
    }

    private static void deepEntityClicks(GameTestHelper helper, ServerPlayer player, LivingEntity target, int remaining) {
        if (remaining <= 0) { helper.runAfterDelay(ModConfig.VALUES.extractionDuration.get()+12,() -> { helper.assertTrue(EmbeddedState.read(target).items().isEmpty(),"deep entity item must finish exactly once"); helper.assertTrue(inventoryCount(player,Items.DIAMOND_SWORD)==1,"deep item must return once"); var stack=player.getMainHandItem(); helper.assertTrue(stack.getDamageValue()==11 && stack.get(DataComponents.CUSTOM_NAME)!=null && stack.getEnchantments().getLevel(helper.getLevel().registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(Enchantments.SHARPNESS))==2,"deep extraction must preserve damage, components and enchantment"); helper.succeed(); }); return; }
        helper.runAfterDelay(ModConfig.VALUES.extractionCooldown.get()+1,() -> { helper.assertTrue(ExtractionManager.interactEntity(player,target),"subsequent deep click must be accepted"); deepEntityClicks(helper,player,target,remaining-1); });
    }

    private static void deepBlockClicks(GameTestHelper helper, ServerPlayer player, BlockPos pos, long id, int remaining) {
        if (remaining <= 0) { helper.runAfterDelay(ModConfig.VALUES.extractionDuration.get()+12,() -> { helper.assertTrue(BlockEmbeds.get(helper.getLevel()).find(id).isEmpty(),"deep block item must finish exactly once"); helper.assertTrue(inventoryCount(player,Items.IRON_AXE)==1,"deep block item must return once"); helper.assertTrue(player.getMainHandItem().getDamageValue()==4 && player.getMainHandItem().get(DataComponents.CUSTOM_NAME)!=null,"deep block extraction must preserve components"); helper.succeed(); }); return; }
        helper.runAfterDelay(ModConfig.VALUES.extractionCooldown.get()+1,() -> { var item=BlockEmbeds.get(helper.getLevel()).find(id).orElseThrow(); helper.assertTrue(ExtractionManager.interactBlock(player,pos,item.worldPoint()),"subsequent block click must be accepted"); deepBlockClicks(helper,player,pos,id,remaining-1); });
    }

    private static net.minecraft.world.phys.BlockHitResult hit(BlockPos pos) { return new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(pos).add(0,.5,0),net.minecraft.core.Direction.UP,pos,false); }
    private static int inventoryCount(ServerPlayer player, net.minecraft.world.item.Item item) { int count=0; for (int i=0;i<player.getInventory().getContainerSize();i++) if (player.getInventory().getItem(i).is(item)) count += player.getInventory().getItem(i).getCount(); return count; }
    private static void drainPhysics(EmbeddedChannel channel) { channel.runPendingTasks(); while (channel.readOutbound()!=null) {} }
    private static PhysicsSync.BlockPacket readPhysicsBlock(GameTestHelper helper, EmbeddedChannel channel) { channel.runPendingTasks(); Object message; while ((message=channel.readOutbound())!=null) if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket packet && packet.payload() instanceof net.minecraftforge.network.ForgePayload payload && payload.id().equals(net.minecraft.resources.Identifier.fromNamespaceAndPath("buriedbrood","physics"))) { var b=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),helper.getLevel().registryAccess()); try { payload.write(b); int id=b.readVarInt(); if (id==0) return PhysicsSync.BLOCK.decode(b); } finally { b.release(); } } return null; }
    private static PhysicsSync.ExtractionPacket readPhysicsExtraction(GameTestHelper helper, EmbeddedChannel channel) { channel.runPendingTasks(); Object message; while ((message=channel.readOutbound())!=null) if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket packet && packet.payload() instanceof net.minecraftforge.network.ForgePayload payload && payload.id().equals(net.minecraft.resources.Identifier.fromNamespaceAndPath("buriedbrood","physics"))) { var b=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),helper.getLevel().registryAccess()); try { payload.write(b); int id=b.readVarInt(); if (id==1) return PhysicsSync.EXTRACTION.decode(b); } finally { b.release(); } } return null; }

    private static PhysicsSync.ReactionPacket readPhysicsReaction(GameTestHelper helper, EmbeddedChannel channel) { channel.runPendingTasks(); Object message; while ((message=channel.readOutbound())!=null) if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket packet && packet.payload() instanceof net.minecraftforge.network.ForgePayload payload && payload.id().equals(net.minecraft.resources.Identifier.fromNamespaceAndPath("buriedbrood","physics"))) { var b=new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),helper.getLevel().registryAccess()); try { payload.write(b); int id=b.readVarInt(); if (id==2) return PhysicsSync.REACTION.decode(b); } finally { b.release(); } } return null; }

    private record TrackingPlayer(ServerPlayer player, EmbeddedChannel channel) {}

    private static TrackingPlayer trackingPlayer(GameTestHelper helper) {
        var player = (ServerPlayer) helper.makeMockServerPlayer(GameType.SURVIVAL);
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(new ChannelHandler[] {connection});
        var cookie = CommonListenerCookie.createInitial(player.getGameProfile(), false);
        helper.getLevel().getServer().getPlayerList().placeNewPlayer(connection, player, cookie);
        player.gameMode.changeGameModeForPlayer(GameType.SURVIVAL);
        return new TrackingPlayer(player, channel);
    }

    private static ServerPlayer survivalPlayer(GameTestHelper helper) { return trackingPlayer(helper).player(); }

    private static void drainPayloads(EmbeddedChannel channel) {
        channel.runPendingTasks();
        while (channel.readOutbound() != null) {}
    }

    private static EmbeddedSync.Packet readPayload(GameTestHelper helper, EmbeddedChannel channel) {
        channel.runPendingTasks();
        Object message;
        while ((message = channel.readOutbound()) != null) {
            if (message instanceof net.minecraft.network.protocol.common.ClientboundCustomPayloadPacket packet && packet.payload() instanceof net.minecraftforge.network.ForgePayload payload && payload.id().equals(net.minecraft.resources.Identifier.fromNamespaceAndPath("buriedbrood", "embedded"))) {
                var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), helper.getLevel().registryAccess());
                try {
                    payload.write(buffer);
                    buffer.readVarInt();
                    return EmbeddedSync.CODEC.decode(buffer);
                } finally { buffer.release(); }
            }
        }
        return null;
    }

    private static void placeBlock(GameTestHelper helper, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        var level = helper.getLevel();
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.above(), Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(pos, state);
    }

    private static void mineStone(GameTestHelper helper, ServerPlayer player, BlockPos pos, net.minecraft.world.level.block.state.BlockState state) {
        placeBlock(helper, pos, state);
        player.snapTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5);
        helper.assertTrue(player.gameMode.destroyBlock(pos), "the real player block-break path must succeed at Y" + pos.getY());
        helper.assertTrue(helper.getLevel().getBlockState(pos).isAir(), "mined block must be removed at Y" + pos.getY());
    }

    private static java.util.List<Silverfish> fishNear(GameTestHelper helper, BlockPos pos) {
        return helper.getLevel().getEntitiesOfClass(Silverfish.class, new AABB(pos).inflate(1.5), fish -> fish.isAlive());
    }

    private static Arrow shootArrow(GameTestHelper helper, ServerPlayer player, LivingEntity target, ItemStack bow, ItemStack ammo) {
        target.setNoGravity(true);
        player.snapTo(target.getX(), target.getY(), target.getZ() + 1.25, 180.0f, 0.0f);
        player.setItemInHand(InteractionHand.MAIN_HAND, bow);
        player.setItemInHand(InteractionHand.OFF_HAND, ammo);
        helper.assertTrue(bow.getItem().use(helper.getLevel(), player, InteractionHand.MAIN_HAND).consumesAction(), "the real bow use path must start drawing");
        helper.assertTrue(player.isUsingItem(), "the player must be drawing the bow");
        int remaining = bow.getItem().getUseDuration(bow, player) - 20;
        helper.assertTrue(bow.getItem().releaseUsing(bow, helper.getLevel(), player, remaining), "the real bow release path must fire an arrow");
        player.stopUsingItem();
        var arrows = helper.getLevel().getEntitiesOfClass(Arrow.class, target.getBoundingBox().inflate(6), arrow -> arrow.getOwner() == player);
        helper.assertTrue(arrows.size() == 1, "the real bow must spawn exactly one arrow owned by the player; got " + arrows.size());
        var arrow = arrows.getFirst();
        helper.assertTrue(arrow.getDeltaMovement().z < -2.0, "the real bow must aim toward the target; movement=" + arrow.getDeltaMovement());
        return arrow;
    }

    private static void extractThroughEvent(GameTestHelper helper, ServerPlayer player, LivingEntity target, int remaining) {
        helper.assertTrue(player.interactOn(target, InteractionHand.MAIN_HAND, Vec3.ZERO).consumesAction(), "the registered Forge interaction event must extract the saved arrow");
        if (remaining > 1) {
            helper.runAfterDelay(ModConfig.VALUES.extractionCooldown.get() + 1, () -> extractThroughEvent(helper, player, target, remaining - 1));
            return;
        }
        helper.assertTrue(EmbeddedState.read(target).items().isEmpty(), "the saved arrow must be extractable after reloading");
        boolean found = false;
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            var stack = player.getInventory().getItem(i);
            if (stack.is(Items.ARROW) && stack.get(DataComponents.CUSTOM_NAME) != null) found = true;
        }
        helper.assertTrue(found, "the extracted saved arrow must return to the player's inventory with components");
        helper.succeed();
    }
}
