package dev.buriedbrood;

import net.minecraft.world.entity.EntityType;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.DeferredRegister;
import net.minecraftforge.registries.ForgeRegistries;

/**
 * Registration point for Buried Brood entity types.
 *
 * Keep entity-type registration centralized here as the brood creatures are added.
 */
public final class ModEntities {
    private static final DeferredRegister<EntityType<?>> ENTITY_TYPES =
            DeferredRegister.create(ForgeRegistries.ENTITY_TYPES, BuriedBrood.ID);

    private ModEntities() {}

    public static void register(FMLJavaModLoadingContext context) {
        ENTITY_TYPES.register(context.getModBusGroup());
    }
}
