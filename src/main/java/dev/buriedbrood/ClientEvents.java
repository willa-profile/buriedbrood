package dev.buriedbrood;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.registries.ForgeRegistries;

public final class ClientEvents {
    private ClientEvents() {}

    public static void register() {
        EntityRenderersEvent.AddLayers.BUS.addListener(ClientEvents::layers);
        net.minecraftforge.event.entity.EntityLeaveLevelEvent.BUS.addListener(event -> {
            if (!event.getLevel().isClientSide()) return;
            if (event.getEntity() instanceof LivingEntity entity) { ClientState.remove(entity); PhysicsClient.removeEntity(entity); }
            ClientState.removeProjectile(event.getEntity().getId());
        });
        net.minecraftforge.client.event.ClientPlayerNetworkEvent.LoggingOut.BUS.addListener(event -> { ClientState.clear(); PhysicsClient.clear(); });
        net.minecraftforge.client.event.RenderHandEvent.BUS.addListener((java.util.function.Predicate<net.minecraftforge.client.event.RenderHandEvent>) PhysicsClient::hand);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void layers(EntityRenderersEvent.AddLayers event) {
        InteractionViewmodel.equipment(event.getContext().getEquipmentRenderer());
        for (var type : ForgeRegistries.ENTITY_TYPES.getValues()) {
            var renderer = event.getEntityRenderer((EntityType<? extends LivingEntity>) type);
            if (renderer instanceof LivingEntityRenderer<?, ?, ?> living) add((LivingEntityRenderer) living, event);
        }
    }

    private static <T extends LivingEntity, S extends LivingEntityRenderState, M extends EntityModel<? super S>> void add(LivingEntityRenderer<T, S, M> renderer, EntityRenderersEvent.AddLayers event) {
        renderer.addLayer(new EmbeddedLayer<>(renderer, event.getContext().getItemModelResolver()));
    }
}
