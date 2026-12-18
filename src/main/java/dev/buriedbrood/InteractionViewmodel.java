package dev.buriedbrood;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.ArmorModelSet;
import net.minecraft.client.renderer.entity.layers.EquipmentLayerRenderer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.EquipmentClientInfo;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Unit;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.player.PlayerModelPart;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Cropped camera-space body plus a two-bone arm rig. No head and no ordinary third-person model is submitted. */
public final class InteractionViewmodel {
    public static final float ARM_SCALE=.64f;
    private static final float BODY_SCALE=ARM_SCALE;
    private static final Vector3f REST_RIGHT=new Vector3f(.42f,-.58f,-.62f),REST_LEFT=new Vector3f(-.42f,-.58f,-.62f);
    private static final ThreadLocal<Scratch> SCRATCH=ThreadLocal.withInitial(Scratch::new);
    private static View wide,slim;
    private static EquipmentLayerRenderer equipment;
    private InteractionViewmodel() {}

    public static void equipment(EquipmentLayerRenderer renderer) { equipment=renderer; }
    public static void clear() { if(wide!=null) wide.clear(); if(slim!=null) slim.clear(); }
    public static void clear(AbstractClientPlayer player) { var view=player.getSkin().model()==PlayerModelType.SLIM?slim:wide; if(view!=null) view.clear(); }

    public static void body(RenderHandEvent event, AbstractClientPlayer player, ExtractionAnimation.Sample sample, float fade, boolean block) {
        if(!ModConfig.CLIENT.firstPersonBody.get() || fade<=0) return;
        boolean slimModel=player.getSkin().model()==PlayerModelType.SLIM; var view=get(slimModel); var pose=event.getPoseStack(); var collector=event.getNodeCollector(); int light=event.getPackedLight(); int tint=tint(fade);
        view.body.resetPose(); view.leftLeg.resetPose(); view.rightLeg.resetPose(); view.jacket.visible=player.isModelPartShown(PlayerModelPart.JACKET); view.leftPants.visible=player.isModelPartShown(PlayerModelPart.LEFT_PANTS_LEG); view.rightPants.visible=player.isModelPartShown(PlayerModelPart.RIGHT_PANTS_LEG);
        view.body.xRot=-sample.torso()*.22f; view.body.z+=sample.lean()*1.2f; view.body.y+=sample.weight()*.6f;
        boolean bracing=sample.foot()>0; float foot=sample.foot();
        var bracingLeg=player.getMainArm()==HumanoidArm.RIGHT?view.leftLeg:view.rightLeg; var planted=player.getMainArm()==HumanoidArm.RIGHT?view.rightLeg:view.leftLeg;
        if(bracing) { bracingLeg.xRot=(block?-.42f:-.78f)*foot; bracingLeg.y-=(block?.5f:1.2f)*foot; bracingLeg.z-=(block?.8f:1.8f)*foot; planted.xRot=(block?.30f:.18f)*foot; planted.z+=(block?.7f:.35f)*foot; }
        pose.pushPose(); bodyTransform(pose,sample);
        var skin=player.getSkin().body().texturePath(); var type=RenderTypes.entityTranslucent(skin);
        collector.submitModel(view.bodyModel,Unit.INSTANCE,pose,type,light,OverlayTexture.NO_OVERLAY,tint,null,0);
        collector.submitModel(view.leftLegModel,Unit.INSTANCE,pose,type,light,OverlayTexture.NO_OVERLAY,tint,null,0);
        collector.submitModel(view.rightLegModel,Unit.INSTANCE,pose,type,light,OverlayTexture.NO_OVERLAY,tint,null,0);
        if(fade>.08f && equipment!=null) {
            copy(view.body,view.armor.chest().body); copy(view.leftLeg,view.armor.legs().leftLeg); copy(view.rightLeg,view.armor.legs().rightLeg); copy(view.leftLeg,view.armor.feet().leftLeg); copy(view.rightLeg,view.armor.feet().rightLeg);
            armor(view.armor.chest().body,view.armor.chest().bodyModel,player.getItemBySlot(EquipmentSlot.CHEST),EquipmentSlot.CHEST,pose,collector,light);
            armor(view.armor.legs().leftLeg,view.armor.legs().leftLegModel,player.getItemBySlot(EquipmentSlot.LEGS),EquipmentSlot.LEGS,pose,collector,light);
            armor(view.armor.legs().rightLeg,view.armor.legs().rightLegModel,player.getItemBySlot(EquipmentSlot.LEGS),EquipmentSlot.LEGS,pose,collector,light);
            armor(view.armor.feet().leftLeg,view.armor.feet().leftLegModel,player.getItemBySlot(EquipmentSlot.FEET),EquipmentSlot.FEET,pose,collector,light);
            armor(view.armor.feet().rightLeg,view.armor.feet().rightLegModel,player.getItemBySlot(EquipmentSlot.FEET),EquipmentSlot.FEET,pose,collector,light);
        }
        pose.popPose();
    }

    public static void arm(RenderHandEvent event, AbstractClientPlayer player, HumanoidArm arm, boolean main, GripProfile.Profile profile, ExtractionAnimation.Sample sample, Vector3f target, Vector3f axis, float fade, double resistance, boolean attached) {
        boolean slimModel=player.getSkin().model()==PlayerModelType.SLIM; var view=get(slimModel); var part=arm==HumanoidArm.RIGHT?view.rightArm:view.leftArm; var sleeve=arm==HumanoidArm.RIGHT?view.rightSleeve:view.leftSleeve; var model=arm==HumanoidArm.RIGHT?view.rightArmModel:view.leftArmModel;
        part.resetPose(); part.x=0; part.y=0; part.z=0; part.visible=true; sleeve.visible=player.isModelPartShown(arm==HumanoidArm.RIGHT?PlayerModelPart.RIGHT_SLEEVE:PlayerModelPart.LEFT_SLEEVE);
        var s=SCRATCH.get(); float sign=arm==HumanoidArm.RIGHT?1:-1; if(ModConfig.CLIENT.firstPersonBody.get()) shoulder(arm,sample,s.shoulder); else s.shoulder.set(sign*.52f,-.64f,-.70f); var rest=arm==HumanoidArm.RIGHT?REST_RIGHT:REST_LEFT; float reach=HandMotion.reach(sample)*HandMotion.support(sample,main);
        s.target.set(rest).lerp(target,attached?1:reach);
        s.to.set(s.target).sub(s.shoulder); float distance=s.to.length(); if(distance<.001f) { s.to.set(sign*.15f,.12f,-.35f); distance=s.to.length(); }
        float armScale=ARM_SCALE; float grip=attached?1:HandMotion.closure(sample,main); float wrist=-.08f-.10f*grip-.03f*sample.tension()+sample.wrist()*.15f; float twist=sign*(.08f+sample.wrist()*.30f); float side=sign*(.06f+sample.shoulder()*.25f); float contactX=HandRig.contactX(arm,slimModel); float contactZ=HandRig.contactZ(profile,armScale);
        float elbow=ArmRig.solveElbow(distance*16/armScale,wrist,twist,side,contactX,9.5f,contactZ,s.endpoint); ArmRig.stretch(distance*16/armScale,s.endpoint,s.stretch); ArmRig.bind(part,-elbow,wrist,twist,side,s.stretch.x,s.stretch.y,s.stretch.z);
        HandRig.bind(part,arm,slimModel,profile,sample,main,armScale,true,resistance,attached);
        ArmRig.orientation(s.endpoint,s.to,axis,sign,-elbow,wrist,twist,side,s.orientation);
        var pose=event.getPoseStack(); pose.pushPose(); pose.translate(s.shoulder.x,s.shoulder.y,s.shoulder.z); pose.rotate(s.orientation); pose.scale(armScale,armScale,armScale);
        int tint=tint(fade); var skin=player.getSkin().body().texturePath(); event.getNodeCollector().submitModel(model,Unit.INSTANCE,pose,RenderTypes.entityTranslucent(skin),event.getPackedLight(),OverlayTexture.NO_OVERLAY,tint,null,0);
        if(fade>.08f && equipment!=null) {
            var armorPart=arm==HumanoidArm.RIGHT?view.armor.chest().rightArm:view.armor.chest().leftArm; var armorModel=arm==HumanoidArm.RIGHT?view.armor.chest().rightArmModel:view.armor.chest().leftArmModel;
            if(armorPart!=null && armorModel!=null) {
                armorPart.resetPose(); armorPart.x=0; armorPart.y=0; armorPart.z=0; armorPart.visible=true; ArmRig.bind(armorPart,-elbow,wrist,twist,side,s.stretch.x,s.stretch.y,s.stretch.z); HandRig.bind(armorPart,arm,slimModel,profile,sample,main,armScale,false,resistance,attached);
                armor(armorPart,armorModel,player.getItemBySlot(EquipmentSlot.CHEST),EquipmentSlot.CHEST,pose,event.getNodeCollector(),event.getPackedLight());
            }
        }
        pose.popPose();
    }

    public static void shoulder(HumanoidArm arm,ExtractionAnimation.Sample sample,Vector3f out) { var s=SCRATCH.get(); bodyMatrix(sample,s.body); s.body.translate(0,sample.weight()*.6f/16,sample.lean()*1.2f/16).rotateX(-sample.torso()*.22f); s.body.transformPosition(arm==HumanoidArm.RIGHT?-5f/16:5f/16,2f/16,0,out); }
    private static void bodyTransform(PoseStack pose,ExtractionAnimation.Sample sample) { pose.translate(0,rootY(sample),rootZ(sample)); pose.rotate(Axis.XP,sample.torso()*.18f); pose.rotate(Axis.ZP,sample.lean()*.12f); pose.scale(-BODY_SCALE,-BODY_SCALE,-BODY_SCALE); }
    private static void bodyMatrix(ExtractionAnimation.Sample sample,Matrix4f matrix) { matrix.identity().translate(0,rootY(sample),rootZ(sample)).rotateX(sample.torso()*.18f).rotateZ(sample.lean()*.12f).scale(-BODY_SCALE,-BODY_SCALE,-BODY_SCALE); }
    private static float rootY(ExtractionAnimation.Sample sample) { return -.42f-sample.weight()*.04f; }
    private static float rootZ(ExtractionAnimation.Sample sample) { return -.78f-sample.lean()*.08f; }
    private static int tint(float fade) { return (Math.round(255*ImpactPhysics.clamp(fade,0,1))<<24)|0xffffff; }

    private static void armor(ModelPart part,Model<Unit> model,ItemStack stack,EquipmentSlot slot,PoseStack pose,SubmitNodeCollector collector,int light) {
        if(part==null || model==null || part.isEmpty() || stack.isEmpty() || equipment==null) return; var equippable=stack.get(DataComponents.EQUIPPABLE); if(equippable==null || equippable.assetId().isEmpty() || equippable.slot()!=slot) return;
        part.visible=true; equipment.renderLayers(slot==EquipmentSlot.LEGS?EquipmentClientInfo.LayerType.HUMANOID_LEGGINGS:EquipmentClientInfo.LayerType.HUMANOID,equippable.assetId().orElseThrow(),model,Unit.INSTANCE,stack,pose,collector,light,0);
    }

    private static View get(boolean slimModel) { if(slimModel) { if(slim==null) slim=new View(true); return slim; } if(wide==null) wide=new View(false); return wide; }

    private static final class View {
        final ModelPart root,body,jacket,leftLeg,rightLeg,leftPants,rightPants,leftArm,rightArm,leftSleeve,rightSleeve; final Model<Unit> bodyModel,leftLegModel,rightLegModel,leftArmModel,rightArmModel; final ArmorModelSet<ArmorParts> armor;
        View(boolean slim) {
            root=PlayerModel.createMesh(CubeDeformation.NONE,slim).getRoot().bake(64,64); body=root.getChild("body"); jacket=body.getChild("jacket"); leftLeg=root.getChild("left_leg"); rightLeg=root.getChild("right_leg"); leftPants=leftLeg.getChild("left_pants"); rightPants=rightLeg.getChild("right_pants"); leftArm=root.getChild("left_arm"); rightArm=root.getChild("right_arm"); leftSleeve=leftArm.getChild("left_sleeve"); rightSleeve=rightArm.getChild("right_sleeve");
            bodyModel=model(body); leftLegModel=model(leftLeg); rightLegModel=model(rightLeg); leftArmModel=model(leftArm); rightArmModel=model(rightArm);
            armor=PlayerModel.createArmorMeshSet(new CubeDeformation(.5f),new CubeDeformation(1f)).map(mesh->new ArmorParts(mesh.getRoot().bake(64,32)));
        }
        void clear() { ArmRig.clear(leftArm); ArmRig.clear(rightArm); HandRig.clear(leftArm); HandRig.clear(rightArm); if(armor.chest().leftArm!=null) { ArmRig.clear(armor.chest().leftArm); HandRig.clear(armor.chest().leftArm); } if(armor.chest().rightArm!=null) { ArmRig.clear(armor.chest().rightArm); HandRig.clear(armor.chest().rightArm); } }
    }
    private static final class ArmorParts { final ModelPart body,leftLeg,rightLeg,leftArm,rightArm; final Model<Unit> bodyModel,leftLegModel,rightLegModel,leftArmModel,rightArmModel; ArmorParts(ModelPart root) { body=optional(root,"body"); leftLeg=optional(root,"left_leg"); rightLeg=optional(root,"right_leg"); leftArm=optional(root,"left_arm"); rightArm=optional(root,"right_arm"); bodyModel=model(body); leftLegModel=model(leftLeg); rightLegModel=model(rightLeg); leftArmModel=model(leftArm); rightArmModel=model(rightArm); } }
    private static Model<Unit> model(ModelPart part) { return part==null?null:new Model.Simple(part,RenderTypes::entityTranslucent); }
    private static ModelPart optional(ModelPart root,String name) { return root.hasChild(name)?root.getChild(name):null; }
    private static void copy(ModelPart source,ModelPart target) { if(source==null || target==null) return; target.resetPose(); target.x=source.x; target.y=source.y; target.z=source.z; target.xRot=source.xRot; target.yRot=source.yRot; target.zRot=source.zRot; target.visible=true; }
    private static final class Scratch { final Vector3f shoulder=new Vector3f(),target=new Vector3f(),to=new Vector3f(),endpoint=new Vector3f(),stretch=new Vector3f(); final Quaternionf orientation=new Quaternionf(); final Matrix4f body=new Matrix4f(); }
}
