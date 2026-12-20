package dev.buriedbrood;

import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.fml.loading.FMLEnvironment;

@Mod(BuriedBrood.ID)
public final class BuriedBrood {
    public static final String ID = "buriedbrood";

    public BuriedBrood(FMLJavaModLoadingContext context) {
        ModConfig.register(context);
        ModEntities.register(context);
        EmbeddedSync.register();
        PhysicsSync.register();
        ServerEvents.register();
        if (net.minecraftforge.gametest.ForgeGameTestHooks.isGametestEnabled()) {
            net.minecraftforge.registries.RegisterEvent.getBus(context.getModBusGroup())
                    .addListener(dev.buriedbrood.gametest.BuriedBroodGameTests::register);
        }
        net.minecraftforge.event.entity.EntityAttributeModificationEvent.BUS.addListener(event -> {
            if (!event.has(net.minecraft.world.entity.EntityTypes.SILVERFISH, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE)) {
                event.add(net.minecraft.world.entity.EntityTypes.SILVERFISH, net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE, 1.0);
            }
        });
        if (FMLEnvironment.dist == Dist.CLIENT) ClientEvents.register();
    }
}
