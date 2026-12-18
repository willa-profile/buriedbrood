package dev.buriedbrood;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public final class ModTags {
    public static final TagKey<Block> SPAWNS_SILVERFISH = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(BuriedBrood.ID, "spawns_silverfish"));
    public static final TagKey<Item> CANNOT_BE_ABSORBED = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(BuriedBrood.ID, "cannot_be_absorbed"));
    public static final TagKey<Item> MELEE_WEAPONS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(BuriedBrood.ID, "melee_weapons"));
    public static final TagKey<EntityType<?>> CANNOT_EMBED = TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(BuriedBrood.ID, "cannot_embed"));

    private ModTags() {}
}
