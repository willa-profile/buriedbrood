package dev.buriedbrood;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.player.PlayerModel;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.AvatarRenderState;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderHandEvent;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

public final class PhysicsClient {
    private static final Map<BlockPos,List<BlockEmbedded>> BLOCKS=new LinkedHashMap<>();
    private static final Map<Key,Active> EXTRACTIONS=new HashMap<>();
    private static final Map<Key,Active> FINISHED=new HashMap<>();
    private static final Map<UUID,Key> PLAYERS=new HashMap<>();
    private static final Map<Key,Long> REMOVED=new HashMap<>();
    private static final Map<Long,Long> BLOCK_IMPACTS=new HashMap<>();
    private static final Map<Integer,PhysicsSync.ReactionPacket> REACTIONS=new HashMap<>();
    private record HeldMob(UUID player,long item) {}
    private static final Map<Integer,HeldMob> HELD_MOBS=new HashMap<>();
    private static final Map<Integer,Long> HELD_CUE_TICKS=new HashMap<>();
    private static final Key LOOKUP=new Key(false,BlockPos.ZERO,-1,0);
    private static final Vector3f WORLD_MAIN=new Vector3f(),WORLD_OFF=new Vector3f(),CAMERA_MAIN=new Vector3f(),CAMERA_OFF=new Vector3f(),AXIS_WORLD=new Vector3f(),AXIS_CAMERA=new Vector3f(),NORMAL_WORLD=new Vector3f(),NORMAL_CAMERA=new Vector3f();
    private static final Vector3f MODEL_TARGET=new Vector3f(),MODEL_TO=new Vector3f(),MODEL_ENDPOINT=new Vector3f(),MODEL_EULER=new Vector3f(),MODEL_AXIS=new Vector3f(),MODEL_STRETCH=new Vector3f(),MODEL_POINT=new Vector3f(),MODEL_DIRECTION=new Vector3f(),MODEL_ROOT_POINT=new Vector3f();
    private static final Matrix4f MODEL_INVERSE=new Matrix4f(),ROOT=new Matrix4f(),ROOT_INVERSE=new Matrix4f(),HELD_ITEM_MATRIX=new Matrix4f(),HELD_START=new Matrix4f(),HELD_END=new Matrix4f(),HELD_POSE=new Matrix4f();
    private static final Vector3f HELD_RAW=new Vector3f(),HELD_TARGET=new Vector3f(),HELD_AXIS=new Vector3f(),HELD_NORMAL=new Vector3f();
    private static final Quaternionf MODEL_ORIENTATION=new Quaternionf();
    private static final ItemStackRenderState BLOCK_ITEM=new ItemStackRenderState(),HELD_ITEM=new ItemStackRenderState(),FALLBACK_ITEM=new ItemStackRenderState();
    private static final EmbeddedAnimation.Mutable FALLBACK_ANIMATION=new EmbeddedAnimation.Mutable();
    private static Object levelIdentity;

    private static final class Key {
        boolean block; BlockPos pos; int entity; long item;
        Key(boolean block,BlockPos pos,int entity,long item) { set(block,pos,entity,item); }
        void set(boolean block,BlockPos pos,int entity,long item) { this.block=block; this.pos=pos; this.entity=entity; this.item=item; }
        @Override public boolean equals(Object other) { if(this==other)return true; if(!(other instanceof Key k))return false; return block==k.block && entity==k.entity && item==k.item && pos.equals(k.pos); }
        @Override public int hashCode() { int h=Boolean.hashCode(block); h=31*h+pos.hashCode(); h=31*h+entity; return 31*h+Long.hashCode(item); }
        boolean block() { return block; } int entity() { return entity; }
    }
    private static final class Active {
        final PhysicsSync.ExtractionPacket packet; final long localStart,end,transitionStart; final ExtractionAnimation.Sample from,cached,scratch; final GripProfile.Profile profile; final EmbeddedPlacement.Kind kind; final ItemStack stack; final EmbeddedPose.Frame frame=new EmbeddedPose.Frame(); long cachedTick=Long.MIN_VALUE; float cachedPartial=Float.NaN;
        Active(PhysicsSync.ExtractionPacket packet,long localStart,long end,ExtractionAnimation.Sample from,long transitionStart,EmbeddedPose.Frame frame) { this.packet=packet; this.localStart=localStart; this.end=end; this.from=from==null?null:from.copy(); this.transitionStart=transitionStart; this.stack=packet.stack(); this.profile=GripProfile.of(packet.context().weapon(),stack); this.kind=EmbeddedLogic.kind(stack); this.cached=new ExtractionAnimation.Sample(0,0,0,1,0,0,0,0,0,0,0,0,0,0,0,0,0,0); this.scratch=cached.copy(); this.frame.copy(frame); }
    }
    private static final ExtractionAnimation.Sample IDLE=new ExtractionAnimation.Sample(0,0,0,1,0,0,0,0,0,0,0,0,0,0,0,0,0,0);
    private PhysicsClient() {}

    private static void level(Object value) { if(levelIdentity!=value) { clear(); levelIdentity=value; } }
    public static void clear() { BLOCKS.clear(); EXTRACTIONS.clear(); FINISHED.clear(); PLAYERS.clear(); REMOVED.clear(); BLOCK_IMPACTS.clear(); REACTIONS.clear(); HELD_MOBS.clear(); HELD_CUE_TICKS.clear(); ArmRig.clear(); HandRig.clear(); InteractionViewmodel.clear(); levelIdentity=null; }
    public static void removeEntity(LivingEntity entity) { REACTIONS.remove(entity.getId()); HELD_MOBS.remove(entity.getId()); HELD_CUE_TICKS.remove(entity.getId()); EXTRACTIONS.keySet().removeIf(k->!k.block && k.entity==entity.getId()); FINISHED.keySet().removeIf(k->!k.block && k.entity==entity.getId()); PLAYERS.entrySet().removeIf(e->!e.getValue().block && e.getValue().entity==entity.getId()); if(entity instanceof Player player) { var key=PLAYERS.remove(player.getUUID()); if(key!=null) { var active=EXTRACTIONS.get(key); if(active!=null && active.packet.player().equals(player.getUUID())) EXTRACTIONS.remove(key); var finished=FINISHED.get(key); if(finished!=null && finished.packet.player().equals(player.getUUID())) FINISHED.remove(key); } } }

    public static void blocks(PhysicsSync.BlockPacket packet) {
        var level=Minecraft.getInstance().level; if(level==null)return; level(level); var previous=BLOCKS.getOrDefault(packet.pos(),List.of());
        for(var item:previous) if(packet.entries().stream().noneMatch(entry->entry.id()==item.id())) { var key=new Key(true,packet.pos(),-1,item.id()); BLOCK_IMPACTS.remove(item.id()); var active=EXTRACTIONS.get(key); if(active==null || !active.packet.context().finishing()) EXTRACTIONS.remove(key); if(!EXTRACTIONS.containsKey(key) && !FINISHED.containsKey(key)) PLAYERS.values().removeIf(key::equals); }
        if(packet.entries().isEmpty()) BLOCKS.remove(packet.pos()); else { for(var entry:packet.entries()) if(entry.created()>0 && level.getGameTime()-entry.created()<=8 && previous.stream().noneMatch(e->e.id()==entry.id())) BLOCK_IMPACTS.put(entry.id(),level.getGameTime()); BLOCKS.put(packet.pos(),packet.entries()); }
    }

    public static void extraction(PhysicsSync.ExtractionPacket packet) {
        var level=Minecraft.getInstance().level; if(level==null)return; level(level); var key=new Key(packet.block(),packet.pos(),packet.entity(),packet.item()); long now=level.getGameTime();
        if(!packet.block()) {
            var current=HELD_MOBS.get(packet.entity());
            if(packet.held()) HELD_MOBS.put(packet.entity(),new HeldMob(packet.player(),packet.item()));
            else if(current!=null && current.player().equals(packet.player()) && current.item()==packet.item()) { HELD_MOBS.remove(packet.entity()); HELD_CUE_TICKS.remove(packet.entity()); }
        }
        if(packet.phase()==PhysicsSync.Phase.FINISH) REMOVED.put(key,now);
        var oldKey=PLAYERS.get(packet.player()); if(oldKey!=null && !oldKey.equals(key) && (packet.phase()==PhysicsSync.Phase.START || packet.phase()==PhysicsSync.Phase.PULSE)) { var old=EXTRACTIONS.get(oldKey); if(old!=null && old.packet.player().equals(packet.player())) EXTRACTIONS.remove(oldKey); var finished=FINISHED.get(oldKey); if(finished!=null && finished.packet.player().equals(packet.player())) FINISHED.remove(oldKey); }
        if(packet.phase()==PhysicsSync.Phase.START || packet.phase()==PhysicsSync.Phase.PULSE) {
            var current=EXTRACTIONS.get(key); if(current!=null && current.packet.player().equals(packet.player()) && current.packet.start()==packet.start() && (current.packet.phase()==PhysicsSync.Phase.START || current.packet.phase()==PhysicsSync.Phase.PULSE)) return;
            ExtractionAnimation.Sample from=current==null?null:sample(current,0); if(current!=null && !current.packet.player().equals(packet.player())) from=null;
            EXTRACTIONS.put(key,new Active(packet,packet.start()>0 && packet.start()<=now?packet.start():now,0,from,now,current==null?null:current.frame)); FINISHED.remove(key); PLAYERS.put(packet.player(),key);
        } else {
            var current=EXTRACTIONS.get(key);
            if(current==null || !current.packet.player().equals(packet.player())) {
                if(packet.phase()==PhysicsSync.Phase.FINISH && Minecraft.getInstance().player!=null && packet.player().equals(Minecraft.getInstance().player.getUUID())) { FINISHED.put(key,new Active(packet,now,now+8,null,now,null)); PLAYERS.put(packet.player(),key); }
                return;
            }
            var from=sample(current,0);
            if(packet.phase()==PhysicsSync.Phase.CANCEL) FINISHED.put(key,new Active(packet,now,now+5,from,now,current.frame)); else FINISHED.put(key,new Active(packet,current.localStart,now+8,from,now,current.frame)); EXTRACTIONS.remove(key);
        }
    }
    public static void reaction(PhysicsSync.ReactionPacket packet) { var level=Minecraft.getInstance().level; if(level==null)return; level(level); var old=REACTIONS.get(packet.entity()); if(old==null || packet.start()>=old.start()) REACTIONS.put(packet.entity(),packet); }

    public static ExtractionAnimation.Sample entity(LivingEntity target,long item,float partial) { LOOKUP.set(false,BlockPos.ZERO,target.getId(),item); var active=EXTRACTIONS.get(LOOKUP); if(active==null) active=FINISHED.get(LOOKUP); return active==null?null:sample(active,partial); }
    private static ExtractionAnimation.Sample sample(Active active,float partial) {
        var level=Minecraft.getInstance().level; if(level==null)return null; long tick=level.getGameTime(); if(active.cachedTick==tick && active.cachedPartial==partial)return active.cached; active.cachedTick=tick; active.cachedPartial=partial;
        if(active.packet.phase()==PhysicsSync.Phase.CANCEL || active.packet.phase()==PhysicsSync.Phase.RELEASE || active.packet.phase()==PhysicsSync.Phase.FINISH) {
            float duration=Math.max(1,active.end-active.transitionStart); float t=ExtractionAnimation.elapsed(active.transitionStart,tick,partial)/duration; var from=active.from==null?IDLE:active.from; ExtractionAnimation.blend(from,IDLE,t,active.cached);
            float start=active.from==null?active.packet.context().previous()/(float)Math.max(1,active.packet.context().required()):from.progress(); float target=active.packet.phase()==PhysicsSync.Phase.FINISH?1:active.packet.context().progress()/(float)Math.max(1,active.packet.context().required()); active.cached.setProgress(ExtractionAnimation.blend(start,target,t)); return active.cached;
        }
        ExtractionAnimation.sample(active.packet.context(),ExtractionAnimation.elapsed(active.localStart,tick,partial),active.packet.duration(),active.scratch);
        if(active.from!=null && active.packet.phase()==PhysicsSync.Phase.PULSE) ExtractionAnimation.blend(active.from,active.scratch,ExtractionAnimation.elapsed(active.transitionStart,tick,partial)/4f,active.cached); else active.cached.set(active.scratch);
        return active.cached;
    }
    private static Active player(UUID player) { var key=PLAYERS.get(player); if(key==null)return null; var active=EXTRACTIONS.get(key); if(active!=null)return active; active=FINISHED.get(key); var level=Minecraft.getInstance().level; if(active==null || level==null || level.getGameTime()>active.end) { FINISHED.remove(key); PLAYERS.remove(player,key); return null; } return active; }
    private static Active local() { var mc=Minecraft.getInstance(); return mc.player==null?null:player(mc.player.getUUID()); }

    public static boolean hand(RenderHandEvent event) {
        var mc=Minecraft.getInstance(); if(mc.player==null || mc.level==null || !mc.player.isAlive())return false; var player=mc.player; boolean main=event.getHand()==InteractionHand.MAIN_HAND; var active=local();
        if(active==null) { InteractionViewmodel.clear(player); if(main && continuous(player,event)) InteractionViewmodel.body(event,player,IDLE,1,false); return false; }
        if(player.isUsingItem() || player.isScoping() || player.isPassenger() || player.isSleeping() || event.getSwingProgress()>.015f) { InteractionViewmodel.clear(player); return false; }
        boolean finishingHeld=ViewmodelPolicy.handoff(active.packet.phase()==PhysicsSync.Phase.FINISH,!player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(player.getMainHandItem(),active.stack));
        if(!player.getMainHandItem().isEmpty() && !finishingHeld) { InteractionViewmodel.clear(player); return false; }
        if(!main && !active.packet.context().twoHanded()) return false;
        if(!main && !player.getOffhandItem().isEmpty()) return false;
        var sample=sample(active,event.getPartialTick()); if(sample==null)return false; if(!main && sample.support()<=.001f && !finishingHeld)return false;
        float fade=active.end==0?1:1-ExtractionAnimation.smooth(ExtractionAnimation.elapsed(active.transitionStart,mc.level.getGameTime(),event.getPartialTick())/Math.max(1,active.end-active.transitionStart));
        if(fade<=0) return false;
        var frame=frame(active,sample,event.getPartialTick()); if(frame==null) return false;
        var camera=mc.gameRenderer.mainCamera(); var view=camera.getViewRotationMatrix(new Matrix4f()); float worldFov=camera.getFov()>0?camera.getFov():70; float hudFov=mc.gameRenderer.gameRenderState().levelRenderState.cameraRenderState.hudFov; if(hudFov<=0)hudFov=70;
        frame.socket(true,sample.progress(),sample.retreat(),WORLD_MAIN); frame.socket(false,sample.progress(),sample.retreat(),WORLD_OFF); relative(frame,WORLD_MAIN); relative(frame,WORLD_OFF);
        boolean validMain=EmbeddedPose.cameraPoint(WORLD_MAIN,view,worldFov,hudFov,CAMERA_MAIN); boolean validOff=EmbeddedPose.cameraPoint(WORLD_OFF,view,worldFov,hudFov,CAMERA_OFF); if(!validMain || !validOff) return false;
        if(main) InteractionViewmodel.body(event,player,sample,fade,active.packet.context().target()==ExtractionProfile.Target.BLOCK);
        frame.axis(AXIS_WORLD); EmbeddedPose.cameraDirection(AXIS_WORLD,view,AXIS_CAMERA); if(AXIS_CAMERA.lengthSquared()<1e-6f) { AXIS_CAMERA.set(CAMERA_OFF).sub(CAMERA_MAIN); if(AXIS_CAMERA.lengthSquared()>1e-8f)AXIS_CAMERA.normalize(); }
        frame.normal(NORMAL_WORLD); EmbeddedPose.cameraDirection(NORMAL_WORLD,view,NORMAL_CAMERA);
        var eventPose=event.getPoseStack().last().pose(); EmbeddedPose.eventPoint(CAMERA_MAIN,view,eventPose,CAMERA_MAIN); EmbeddedPose.eventPoint(CAMERA_OFF,view,eventPose,CAMERA_OFF); EmbeddedPose.eventDirection(AXIS_CAMERA,view,eventPose,AXIS_CAMERA); EmbeddedPose.eventDirection(NORMAL_CAMERA,view,eventPose,NORMAL_CAMERA);
        var arm=main?player.getMainArm():player.getMainArm().getOpposite();
        if(finishingHeld) {
            float transition=ExtractionAnimation.smooth(ExtractionAnimation.elapsed(active.transitionStart,mc.level.getGameTime(),event.getPartialTick())/Math.max(1,active.end-active.transitionStart));
            heldPose(event,player,player.getMainArm(),active,frame,CAMERA_MAIN,CAMERA_OFF,AXIS_CAMERA,NORMAL_CAMERA,transition,main);
            if(main) { CAMERA_MAIN.set(HELD_TARGET); AXIS_CAMERA.set(HELD_AXIS); } else { CAMERA_OFF.set(HELD_TARGET); AXIS_CAMERA.set(HELD_AXIS); }
        }
        InteractionViewmodel.arm(event,player,arm,main,active.profile,sample,main?CAMERA_MAIN:CAMERA_OFF,AXIS_CAMERA,fade,active.packet.context().resistance(),finishingHeld);
        if(main && finishingHeld) submitHeld(event);
        return true;
    }

    private static void heldPose(RenderHandEvent event,Player player,HumanoidArm arm,Active active,EmbeddedPose.Frame frame,Vector3f main,Vector3f support,Vector3f axis,Vector3f normal,float transition,boolean mainHand) {
        var display=arm==HumanoidArm.RIGHT?ItemDisplayContext.FIRST_PERSON_RIGHT_HAND:ItemDisplayContext.FIRST_PERSON_LEFT_HAND;
        Minecraft.getInstance().getItemModelResolver().updateForLiving(HELD_ITEM,player.getMainHandItem(),display,player);
        boolean special=EmbeddedPose.special(HELD_ITEM); if(!EmbeddedPose.modelTransform(HELD_ITEM,HELD_ITEM_MATRIX)) { HELD_ITEM_MATRIX.identity().translate(-.5f,-.5f,-.5f); }
        float separation=main.distance(support); boolean aligned=EmbeddedPose.align(active.profile,HELD_ITEM_MATRIX,special,main,axis,normal,separation,HELD_START);
        var hands=Minecraft.getInstance().gameRenderer.gameRenderState().levelRenderState.playerRenderState.firstPersonHandsAndItems; float equip=mainHand?event.getEquipProgress():hands.mainHandSwapScale*(1-(hands.oldMainHandHeight+(hands.mainHandHeight-hands.oldMainHandHeight)*event.getPartialTick()));
        float sign=arm==HumanoidArm.RIGHT?1:-1; HELD_END.identity().translate(sign*.56f,-.52f-.6f*equip,-.72f);
        if(!aligned) HELD_START.set(HELD_END);
        EmbeddedPose.interpolate(HELD_START,HELD_END,transition,HELD_POSE);
        GripProfile.socket(active.profile,mainHand,special,HELD_RAW); HELD_ITEM_MATRIX.transformPosition(HELD_RAW); HELD_POSE.transformPosition(HELD_RAW,HELD_TARGET);
        GripProfile.axis(active.profile,special,HELD_RAW); HELD_ITEM_MATRIX.transformDirection(HELD_RAW); HELD_POSE.transformDirection(HELD_RAW,HELD_AXIS); if(HELD_AXIS.lengthSquared()<1e-8f)HELD_AXIS.set(axis); else HELD_AXIS.normalize();
    }
    private static void submitHeld(RenderHandEvent event) { var pose=event.getPoseStack(); pose.pushPose(); pose.mulPose(HELD_POSE); HELD_ITEM.submit(pose,event.getNodeCollector(),event.getPackedLight(),OverlayTexture.NO_OVERLAY,0); pose.popPose(); }
    private static boolean continuous(Player player,RenderHandEvent event) { return ViewmodelPolicy.body(false,ModConfig.CLIENT.firstPersonBody.get(),ModConfig.CLIENT.continuousFirstPersonBody.get(),player.isUsingItem(),player.isScoping(),event.getSwingProgress()>=.01f,player.getMainHandItem().has(DataComponents.MAP_ID)||player.getOffhandItem().has(DataComponents.MAP_ID),player.isPassenger()||player.isSleeping()); }

    public static void applyModel(Model<?> model,Object state) { applyModel(model,state,null); }
    public static void applyModel(Model<?> model,Object state,Matrix4fc parent) {
        if(!(state instanceof LivingEntityRenderState livingState))return; LivingEntity entity=null;
        if(state instanceof AvatarRenderState avatar && Minecraft.getInstance().level!=null && Minecraft.getInstance().level.getEntity(avatar.id) instanceof LivingEntity found) entity=found; else entity=ClientState.find(livingState);
        if(state instanceof AvatarRenderState avatar && entity instanceof Player player && model instanceof HumanoidModel<?> humanoid) { applyPlayer(humanoid,avatar,player,parent); return; }
        if(entity!=null && !(entity instanceof Player)) applyReaction(model,entity,livingState);
    }

    private static void applyPlayer(HumanoidModel<?> model,AvatarRenderState state,Player player,Matrix4fc parent) {
        var active=player(player.getUUID()); if(active==null) { ArmRig.clear(model.rightArm); ArmRig.clear(model.leftArm); HandRig.clear(model.rightArm); HandRig.clear(model.leftArm); return; }
        float partial=state.ageInTicks-player.tickCount; var sample=sample(active,partial); if(sample==null)return; float alpha=HandMotion.reach(sample); boolean two=active.packet.context().twoHanded(); float sign=player.getMainArm()==HumanoidArm.RIGHT?1:-1;
        if(two && player.getOffhandItem().isEmpty() && (active.packet.phase()==PhysicsSync.Phase.START || active.packet.phase()==PhysicsSync.Phase.PULSE)) { if(player.getMainArm()==HumanoidArm.RIGHT) state.leftHandItemState.clear(); else state.rightHandItemState.clear(); }
        boolean skin=model instanceof PlayerModel && model==Minecraft.getInstance().getEntityRenderDispatcher().getRenderer(state).getModel(); boolean slim=state.skin.model()==PlayerModelType.SLIM;
        model.body.xRot=l(model.body.xRot,model.body.xRot-sample.torso()*.75f,alpha); model.body.z+=sample.lean()*1.8f*alpha; model.head.z+=sample.lean()*1.2f*alpha; model.head.xRot+=sample.torso()*.25f*alpha; model.body.y+=sample.weight()*.8f*alpha; model.head.y+=sample.weight()*.6f*alpha;
        model.rightArm.z+=sample.lean()*1.8f*alpha; model.leftArm.z+=sample.lean()*1.8f*alpha; model.rightArm.y+=sample.weight()*.8f*alpha; model.leftArm.y+=sample.weight()*.8f*alpha;
        if(active.packet.context().brace()) { var bracing=player.getMainArm()==HumanoidArm.RIGHT?model.leftLeg:model.rightLeg; var planted=player.getMainArm()==HumanoidArm.RIGHT?model.rightLeg:model.leftLeg; float foot=sample.foot(); boolean both=active.packet.context().target()==ExtractionProfile.Target.BLOCK; bracing.xRot=l(bracing.xRot,both?-.42f:-.78f,foot); bracing.y-=(both?.5f:1.2f)*foot; bracing.z-=(both?.8f:1.8f)*foot; planted.xRot=l(planted.xRot,both?.30f:.18f,foot); planted.z+=(both?.7f:.35f)*foot; }
        var frame=frame(active,sample,partial); if(frame==null) return;
        frame.socket(true,sample.progress(),sample.retreat(),WORLD_MAIN); frame.socket(false,sample.progress(),sample.retreat(),WORLD_OFF); relative(frame,WORLD_MAIN); relative(frame,WORLD_OFF); frame.axis(AXIS_WORLD);
        applyArm(model,player.getMainArm(),sign,alpha,sample,true,player,active,slim,skin,true,WORLD_MAIN,AXIS_WORLD,parent,partial);
        applyArm(model,player.getMainArm().getOpposite(),-sign,alpha*sample.support(),sample,two && player.getOffhandItem().isEmpty(),player,active,slim,skin,false,WORLD_OFF,AXIS_WORLD,parent,partial);
    }

    private static void applyArm(HumanoidModel<?> model,HumanoidArm arm,float sign,float alpha,ExtractionAnimation.Sample sample,boolean used,Player player,Active active,boolean slim,boolean skin,boolean main,Vector3f worldTarget,Vector3f worldAxis,Matrix4fc parent,float partial) {
        var part=model.getArm(arm); if(!used || alpha<=.001f) { ArmRig.clear(part); HandRig.clear(part); return; }
        modelPoint(model,parent,worldTarget,player,partial,MODEL_TARGET); modelDirection(model,parent,worldAxis,player,partial,MODEL_AXIS);
        MODEL_TO.set(MODEL_TARGET).sub(part.x,part.y,part.z); float distance=MODEL_TO.length(); if(distance<.001f) { MODEL_TO.set(sign*.3f,4,-6); distance=MODEL_TO.length(); }
        boolean attached=ViewmodelPolicy.handoff(active.packet.phase()==PhysicsSync.Phase.FINISH,!player.getMainHandItem().isEmpty() && ItemStack.isSameItemSameComponents(player.getMainHandItem(),active.stack)); float grip=attached?1:HandMotion.closure(sample,main); float wrist=-.08f-.08f*grip+sample.wrist()*.15f,twist=sign*sample.wrist()*.55f,side=sign*sample.shoulder()*.25f; float contactX=HandRig.contactX(arm,slim); float contactZ=HandRig.contactZ(active.profile,1);
        float elbow=ArmRig.solveElbow(distance,wrist,twist,side,contactX,9.5f,contactZ,MODEL_ENDPOINT); ArmRig.stretch(distance,MODEL_ENDPOINT,MODEL_STRETCH); ArmRig.orientation(MODEL_ENDPOINT,MODEL_TO,MODEL_AXIS,sign,-elbow,wrist,twist,side,MODEL_ORIENTATION); MODEL_ORIENTATION.getEulerAnglesZYX(MODEL_EULER);
        part.xRot=l(part.xRot,MODEL_EULER.x,alpha); part.yRot=l(part.yRot,MODEL_EULER.y,alpha); part.zRot=l(part.zRot,MODEL_EULER.z,alpha);
        ArmRig.bind(part,-elbow*alpha,wrist*alpha,twist*alpha,side*alpha,MODEL_STRETCH.x*alpha,MODEL_STRETCH.y*alpha,MODEL_STRETCH.z*alpha); HandRig.bind(part,arm,slim,active.profile,sample,main,1,skin,active.packet.context().resistance(),attached);
    }

    private static void modelPoint(Model<?> model,Matrix4fc parent,Vector3f relative,Player player,float partial,Vector3f out) {
        if(parent!=null && Math.abs(parent.determinant())>1e-8f) { parent.invert(MODEL_INVERSE); MODEL_INVERSE.transformPosition(relative,out); root(model.root(),ROOT); ROOT.invert(ROOT_INVERSE); ROOT_INVERSE.transformPosition(out); out.mul(16); return; }
        var mc=Minecraft.getInstance(); var camera=mc.gameRenderer.mainCamera().position(); Vec3 pos=player.getPosition(partial); float yaw=player.getPreciseBodyRotation(partial)*(float)(Math.PI/180); float c=(float)Math.cos(yaw),s=(float)Math.sin(yaw); float dx=(float)(camera.x+relative.x-pos.x),dy=(float)(camera.y+relative.y-pos.y),dz=(float)(camera.z+relative.z-pos.z); out.set((dx*c+dz*s)*16,(1.501f-dy)*16,-(dz*c-dx*s)*16);
    }
    private static void modelDirection(Model<?> model,Matrix4fc parent,Vector3f relative,Player player,float partial,Vector3f out) {
        if(parent!=null && Math.abs(parent.determinant())>1e-8f) { parent.invert(MODEL_INVERSE); MODEL_INVERSE.transformDirection(relative,out); root(model.root(),ROOT); ROOT.invert(ROOT_INVERSE); ROOT_INVERSE.transformDirection(out); if(out.lengthSquared()<1e-8f)out.set(0,0,1); else out.normalize(); return; }
        float yaw=player.getPreciseBodyRotation(partial)*(float)(Math.PI/180); float c=(float)Math.cos(yaw),s=(float)Math.sin(yaw); out.set(relative.x*c+relative.z*s,-relative.y,-(relative.z*c-relative.x*s)); if(out.lengthSquared()<1e-8f)out.set(0,0,1); else out.normalize();
    }
    private static void root(ModelPart root,Matrix4f out) { out.identity().translate(root.x/16,root.y/16,root.z/16); if(root.xRot!=0 || root.yRot!=0 || root.zRot!=0)out.rotateZYX(root.zRot,root.yRot,root.xRot); if(root.xScale!=1 || root.yScale!=1 || root.zScale!=1)out.scale(root.xScale,root.yScale,root.zScale); }

    private static void applyReaction(Model<?> model,LivingEntity entity,LivingEntityRenderState state) {
        var packet=REACTIONS.get(entity.getId()); var level=Minecraft.getInstance().level; if(packet==null || level==null)return; float elapsed=ExtractionAnimation.elapsed(packet.start(),level.getGameTime(),state.ageInTicks-entity.tickCount); if(elapsed>=packet.duration()) { REACTIONS.remove(entity.getId()); return; } var sample=MobReaction.sample(packet.anatomy(),packet.variant(),elapsed,packet.duration(),packet.x(),packet.y()); var root=model.root(); var body=part(root,"body","torso","body1","segment2"); if(body!=null) { body.xRot+=sample.body(); body.zRot+=sample.twist(); body.yRot+=sample.shake(); } else root.zRot+=sample.shake()*.30f; var head=part(root,"head","head1"); if(head!=null) { head.yRot+=sample.head(); head.xRot+=sample.body()*.35f; } boolean left=packet.x()>=0; var near=part(root,left?"left_arm":"right_arm",left?"left_front_leg":"right_front_leg"); var far=part(root,left?"right_arm":"left_arm",left?"right_front_leg":"left_front_leg"); if(near!=null) { near.xRot-=sample.arm()*.70f; near.zRot+=(left?-.35f:.35f)*sample.arm(); if(packet.anatomy()==ExtractionProfile.Target.HUMANOID) ArmRig.bind(near,-sample.reach()*.35f,sample.reach()*.15f,0,0); } if(far!=null) { far.xRot-=sample.arm()*.22f; far.zRot+=(left?.18f:-.18f)*sample.arm(); } var hind=part(root,"left_hind_leg","right_hind_leg"); if(hind!=null)hind.xRot+=sample.leg();
    }
    private static ModelPart part(ModelPart root,String... names) { for(var name:names) if(root.hasChild(name))return root.getChild(name); return null; }
    private static float l(float a,float b,float t) { return a+(b-a)*t; }

    private static BlockEmbedded blockEntry(Active active) { var list=BLOCKS.get(active.packet.pos()); if(list==null)return null; for(var entry:list) if(entry.id()==active.packet.item())return entry; return null; }
    private static Active active(boolean block,BlockPos pos,int entity,long item) { LOOKUP.set(block,pos,entity,item); var active=EXTRACTIONS.get(LOOKUP); return active==null?FINISHED.get(LOOKUP):active; }
    public static boolean worldItemVisible(boolean block,BlockPos pos,int entity,long item) { LOOKUP.set(block,pos,entity,item); var level=Minecraft.getInstance().level; Long removed=REMOVED.get(LOOKUP); if(removed!=null && level!=null && level.getGameTime()-removed<200)return false; return true; }
    public static void captureEntity(LivingEntity entity,long item,PoseStack pose,ItemStackRenderState render,double depth,float progress,float retreat,Vector3f pull,Vec3 camera,Vec3 position,float yaw,long tick) { var active=active(false,BlockPos.ZERO,entity.getId(),item); if(active!=null) active.frame.capture(pose,render,active.profile,false,depth,progress,retreat,pull,camera,position,yaw,tick); }
    private static void captureBlock(BlockEmbedded entry,PoseStack pose,ItemStackRenderState render,float progress,float retreat,Vector3f pull,Vec3 camera,long tick) { var active=active(true,entry.pos(),-1,entry.id()); if(active!=null) active.frame.capture(pose,render,active.profile,true,entry.depth(),progress,retreat,pull,camera,Vec3.ZERO,0,tick); }

    private static EmbeddedPose.Frame frame(Active active,ExtractionAnimation.Sample sample,float partial) {
        var mc=Minecraft.getInstance(); if(mc.level==null)return null; if(active.frame.captured() && (active.packet.block() || active.packet.phase()==PhysicsSync.Phase.FINISH || active.frame.tick()==mc.level.getGameTime())) return active.frame;
        fallback(active,sample,partial); return active.frame.captured()?active.frame:null;
    }
    private static void relative(EmbeddedPose.Frame frame,Vector3f out) { var camera=Minecraft.getInstance().gameRenderer.mainCamera().position(); var old=frame.camera(); out.x+=(float)(old.x-camera.x); out.y+=(float)(old.y-camera.y); out.z+=(float)(old.z-camera.z); }

    private static void fallback(Active active,ExtractionAnimation.Sample sample,float partial) {
        var mc=Minecraft.getInstance(); if(mc.level==null)return; var camera=mc.gameRenderer.mainCamera().position(); var pose=new PoseStack(); var packet=active.packet; float progress=sample==null?packet.context().progress()/(float)Math.max(1,packet.context().required()):sample.progress(); float retreat=sample==null?0:sample.retreat();
        if(packet.block()) {
            var entry=blockEntry(active); Vec3 point=entry==null?packet.point():entry.worldPoint(); Vec3 direction=entry==null?packet.direction():entry.direction(); double depth=entry==null?packet.depth():entry.depth(); var kind=entry==null?active.kind:EmbeddedLogic.kind(entry.stackView());
            point=point.subtract(direction.scale(GripProfile.pull(true,depth,progress,retreat))); MODEL_DIRECTION.set((float)direction.x,(float)direction.y,(float)direction.z); if(MODEL_DIRECTION.lengthSquared()<1e-8f)MODEL_DIRECTION.set(0,0,1); else MODEL_DIRECTION.normalize(); EmbeddedPose.block(pose,point,camera,MODEL_DIRECTION,depth,kind);
            mc.getItemModelResolver().updateForTopItem(FALLBACK_ITEM,active.stack,ItemDisplayContext.FIXED,mc.level,null,(int)packet.item()); active.frame.capture(pose,FALLBACK_ITEM,active.profile,true,depth,progress,retreat,MODEL_DIRECTION,camera,Vec3.ZERO,0,mc.level.getGameTime()); return;
        }
        var target=mc.level.getEntity(packet.entity()) instanceof LivingEntity living?living:null; var entry=target==null?null:ClientState.entry(target,packet.item());
        if(target!=null && entry!=null) {
            var placement=entry.placement()==null?EmbeddedPlacement.fallback(entry.id(),EmbeddedLogic.kind(entry.stackView())):entry.placement(); var state=ClientState.state(target); float scale=state!=null && state.scale>0?state.scale:target.getScale(); float yaw=state==null?target.getPreciseBodyRotation(partial):state.bodyRot; Vec3 position=state==null?target.getPosition(partial):new Vec3(state.x,state.y,state.z); var box=target.getBoundingBox(); float width=(state!=null && state.boundingBoxWidth>0?state.boundingBoxWidth:(float)box.getXsize())/scale; float height=(state!=null && state.boundingBoxHeight>0?state.boundingBoxHeight:(float)box.getYsize())/scale; float depth=(float)box.getZsize()/scale; var modelScale=state==null?null:ClientState.modelScale(state);
            pose.translate(position.x-camera.x,position.y-camera.y,position.z-camera.z); pose.scale(scale,scale,scale); pose.rotateDegrees(Axis.YP,180-yaw); pose.scale(-1,-1,1); if(modelScale!=null) { var inverse=new Matrix4f(modelScale).invert(); pose.mulPose(inverse); } pose.translate(0,-1.501f,0);
            var renderer=mc.getEntityRenderDispatcher().getRenderer(target); if(renderer instanceof LivingEntityRenderer<?,?,?> livingRenderer) EmbeddedPose.followBody(pose,EmbeddedPose.body(livingRenderer.getModel().root()));
            var impact=ClientState.animation(target,entry.id()); EmbeddedAnimation.sample(placement,impact,impact==null?0:EmbeddedAnimation.elapsed(impact.startTick(),mc.level.getGameTime(),partial),FALLBACK_ANIMATION);
            MODEL_POINT.set(FALLBACK_ANIMATION.x*width,-FALLBACK_ANIMATION.y*height,-FALLBACK_ANIMATION.z*depth); if(modelScale!=null)modelScale.transformPosition(MODEL_POINT); MODEL_POINT.y+=1.501f;
            var direction=placement.direction(); MODEL_DIRECTION.set((float)direction.x,(float)-direction.y,(float)-direction.z); if(MODEL_DIRECTION.lengthSquared()<1e-8f)MODEL_DIRECTION.set(0,0,1); else MODEL_DIRECTION.normalize(); if(modelScale!=null)modelScale.transformDirection(MODEL_DIRECTION).normalize(); pose.last().pose().transformDirection(MODEL_DIRECTION,MODEL_ROOT_POINT); if(MODEL_ROOT_POINT.lengthSquared()<1e-8f)MODEL_ROOT_POINT.set(0,0,1); else MODEL_ROOT_POINT.normalize();
            EmbeddedPose.entity(pose,MODEL_POINT,MODEL_DIRECTION,entry.depth(),placement.kind(),progress,retreat,placement.roll()+(sample==null?0:sample.slip()*.12f),FALLBACK_ANIMATION.tilt+(sample==null?0:sample.shake()*.6f),FALLBACK_ANIMATION.wobble+(sample==null?0:sample.shake()));
            mc.getItemModelResolver().updateForLiving(FALLBACK_ITEM,entry.stackView(),ItemDisplayContext.FIXED,target); active.frame.capture(pose,FALLBACK_ITEM,active.profile,false,entry.depth(),progress,retreat,MODEL_ROOT_POINT,camera,position,yaw,mc.level.getGameTime()); return;
        }
        Vec3 direction=packet.direction(); MODEL_DIRECTION.set((float)direction.x,(float)direction.y,(float)direction.z); if(MODEL_DIRECTION.lengthSquared()<1e-8f)MODEL_DIRECTION.set(0,0,1); else MODEL_DIRECTION.normalize(); MODEL_POINT.set((float)(packet.point().x-camera.x),(float)(packet.point().y-camera.y),(float)(packet.point().z-camera.z)); EmbeddedPose.entity(pose,MODEL_POINT,MODEL_DIRECTION,packet.depth(),active.kind,progress,retreat,0,0,0); mc.getItemModelResolver().updateForTopItem(FALLBACK_ITEM,active.stack,ItemDisplayContext.FIXED,mc.level,null,(int)packet.item()); active.frame.capture(pose,FALLBACK_ITEM,active.profile,false,packet.depth(),progress,retreat,MODEL_DIRECTION,camera,target==null?Vec3.ZERO:target.getPosition(partial),target==null?0:target.getPreciseBodyRotation(partial),mc.level.getGameTime());
    }

    private static void renderHeldCue(net.minecraft.client.multiplayer.ClientLevel level) {
        long now=level.getGameTime();
        for(var entry:java.util.List.copyOf(HELD_MOBS.entrySet())) {
            Long last=HELD_CUE_TICKS.get(entry.getKey());
            if(last!=null && now-last<12) continue;
            if(!(level.getEntity(entry.getKey()) instanceof LivingEntity target) || !target.isAlive() || target.isRemoved()) {
                HELD_MOBS.remove(entry.getKey()); HELD_CUE_TICKS.remove(entry.getKey()); continue;
            }
            HELD_CUE_TICKS.put(entry.getKey(),now);
            var random=target.getRandom();
            level.addParticle(ParticleTypes.CLOUD,target.getX()+(random.nextDouble()-.5)*target.getBbWidth()*.55,
                    target.getY()+target.getBbHeight()*.56,target.getZ()+(random.nextDouble()-.5)*target.getBbWidth()*.55,
                    (random.nextDouble()-.5)*.008,0.008,(random.nextDouble()-.5)*.008);
        }
    }

    public static boolean held(int entityId) { return HELD_MOBS.containsKey(entityId); }

    public static void render(PoseStack pose,SubmitNodeCollector collector,LevelRenderState state) {
        var mc=Minecraft.getInstance(); if(mc.level==null)return; renderHeldCue(mc.level); if(BLOCKS.isEmpty())return; var camera=state.cameraRenderState.pos;
        for(var entries:BLOCKS.values()) for(var entry:entries) {
            if(!worldItemVisible(true,entry.pos(),-1,entry.id()))continue; Vec3 world=entry.worldPoint(); if(world.distanceToSqr(camera)>128*128 || mc.level.getBlockState(entry.pos()).getCollisionShape(mc.level,entry.pos()).isEmpty())continue;
            var active=active(true,entry.pos(),-1,entry.id()); var animation=active==null?null:sample(active,state.worldPartialTicks); Vec3 point=world; Long impact=BLOCK_IMPACTS.get(entry.id()); if(impact!=null) { float t=ExtractionAnimation.elapsed(impact,mc.level.getGameTime(),state.worldPartialTicks)/8f; if(t>=1)BLOCK_IMPACTS.remove(entry.id()); else point=point.subtract(entry.direction().scale(.60*(1-ExtractionAnimation.smooth(t)))); }
            float progress=animation==null?entry.progress()/(float)Math.max(1,entry.required()):animation.progress(); float retreat=animation==null?0:animation.retreat(); point=point.subtract(entry.direction().scale(GripProfile.pull(true,entry.depth(),progress,retreat)));
            pose.pushPose(); MODEL_DIRECTION.set((float)entry.direction().x,(float)entry.direction().y,(float)entry.direction().z); if(MODEL_DIRECTION.lengthSquared()<1e-8f)MODEL_DIRECTION.set(0,0,1); else MODEL_DIRECTION.normalize(); EmbeddedPose.block(pose,point,camera,MODEL_DIRECTION,entry.depth(),EmbeddedLogic.kind(entry.stackView())); mc.getItemModelResolver().updateForTopItem(BLOCK_ITEM,entry.stackView(),ItemDisplayContext.FIXED,mc.level,null,(int)entry.id()); captureBlock(entry,pose,BLOCK_ITEM,progress,retreat,MODEL_DIRECTION,camera,mc.level.getGameTime()); BLOCK_ITEM.submit(pose,collector,LightCoordsUtil.getLightCoords(mc.level,BlockPos.containing(world.add(ImpactGeometry.normal(entry.face()).scale(.15)))),OverlayTexture.NO_OVERLAY,0); pose.popPose();
        }
    }
}
