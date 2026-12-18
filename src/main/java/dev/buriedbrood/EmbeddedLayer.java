package dev.buriedbrood;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class EmbeddedLayer<S extends LivingEntityRenderState, M extends EntityModel<? super S>> extends RenderLayer<S, M> {
    private final ItemModelResolver resolver;
    private final ItemStackRenderState render=new ItemStackRenderState();
    private final EmbeddedAnimation.Mutable animation=new EmbeddedAnimation.Mutable();
    private final Vector3f modelPoint=new Vector3f(),axis=new Vector3f(),worldAxis=new Vector3f();

    public EmbeddedLayer(RenderLayerParent<S, M> parent, ItemModelResolver resolver) { super(parent); this.resolver = resolver; }

    @Override
    public void submit(PoseStack pose, SubmitNodeCollector collector, int light, S state, float yRot, float xRot) {
        if (!ModConfig.VALUES.renderEmbedded.get()) return;
        var entity = ClientState.find(state);
        if (entity == null) return;
        var entries = ClientState.entries(entity);
        if (entries.isEmpty()) return;
        var root = getParentModel().root();
        var body = EmbeddedPose.body(root);
        float entityScale = state.scale > 0 ? state.scale : 1.0f;
        float height = (state.boundingBoxHeight > 0 ? state.boundingBoxHeight : 1.0f) / entityScale;
        float width = (state.boundingBoxWidth > 0 ? state.boundingBoxWidth : 0.6f) / entityScale;
        float depth = (float) entity.getBoundingBox().getZsize() / entityScale;
        var modelScale = ClientState.modelScale(state);
        int i = 0;
        for (var entry : entries) {
            if (i++ >= ModConfig.VALUES.renderedItems.get()) break;
            if (!PhysicsClient.worldItemVisible(false, net.minecraft.core.BlockPos.ZERO, entity.getId(), entry.id())) continue;
            var placement = entry.placement();
            if (placement == null) placement = EmbeddedPlacement.fallback(entry.id(), EmbeddedLogic.kind(entry.stackView()));
            var impact = ClientState.animation(entity, entry.id());
            EmbeddedAnimation.sample(placement, impact, impact == null ? 0 : ClientState.elapsed(entity, impact, state), animation);
            var extraction = PhysicsClient.entity(entity, entry.id(), state.ageInTicks - entity.tickCount);
            pose.pushPose();
            EmbeddedPose.followBody(pose, body);
            modelPoint.set(animation.x*width,1.501f-animation.y*height-1.501f,-animation.z*depth);
            if (modelScale != null) modelScale.transformPosition(modelPoint);
            modelPoint.y += 1.501f;
            var direction=placement.direction(); axis.set((float)direction.x,(float)-direction.y,(float)-direction.z); if(axis.lengthSquared()<1e-8f)axis.set(0,0,1); else axis.normalize();
            if (modelScale != null) modelScale.transformDirection(axis).normalize();
            pose.last().pose().transformDirection(axis,worldAxis); if(worldAxis.lengthSquared()<1e-8f) worldAxis.set(0,0,1); else worldAxis.normalize();
            float progress=extraction==null?entry.progress()/(float)Math.max(1,entry.required()):extraction.progress(); float retreat=extraction==null?0:extraction.retreat();
            EmbeddedPose.entity(pose,modelPoint,axis,entry.depth(),placement.kind(),progress,retreat,placement.roll()+(extraction==null?0:extraction.slip()*.12f),animation.tilt+(extraction==null?0:extraction.shake()*.6f),animation.wobble+(extraction==null?0:extraction.shake()));
            resolver.updateForLiving(render,entry.stackView(),ItemDisplayContext.FIXED,entity);
            var mc=Minecraft.getInstance(); PhysicsClient.captureEntity(entity,entry.id(),pose,render,entry.depth(),progress,retreat,worldAxis,mc.gameRenderer.mainCamera().position(),new Vec3(state.x,state.y,state.z),state.bodyRot,mc.level.getGameTime());
            render.submit(pose, collector, light, OverlayTexture.NO_OVERLAY, state.outlineColor);
            pose.popPose();
        }
    }

}
