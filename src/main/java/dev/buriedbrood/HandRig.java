package dev.buriedbrood;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.lang.ref.WeakReference;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Five independently articulated digits; geometry is baked once and samples the real skin UV near the hand. */
public final class HandRig {
    static final int DIGITS=5, SEGMENTS=3;
    private static final Set<Direction> FACES=EnumSet.allOf(Direction.class);
    private static final Map<ModelPart, Pose> PARTS=new WeakHashMap<>();
    private static final Map<ModelPart.Cube, Pose> ACTIVE=new WeakHashMap<>();
    private static final ThreadLocal<Scratch> SCRATCH=ThreadLocal.withInitial(Scratch::new);
    private static final float[] SPREAD={.75f,.22f,-.28f,-.78f};
    private static final float[] LENGTH={1.36f,1.06f,.78f};
    private static final float[] THUMB_LENGTH={1.20f,.98f,.72f};
    private static final class GeometryCache { static final Geometry[][] VALUES={{new Geometry(false,HumanoidArm.RIGHT),new Geometry(false,HumanoidArm.LEFT)},{new Geometry(true,HumanoidArm.RIGHT),new Geometry(true,HumanoidArm.LEFT)}}; }
    private HandRig() {}

    public static final class Pose {
        boolean draw, slim; HumanoidArm arm; WeakReference<ModelPart.Cube> primary; float grip, spread, thumb, squeeze, release, micro, radiusPixels, curl, reach; float cachedRadius=Float.NaN; Geometry cachedGeometry;
        final float[] targetCurl=new float[DIGITS];
        void set(HumanoidArm arm, boolean slim, boolean draw, GripProfile.Profile profile, ExtractionAnimation.Sample sample, boolean main, float scale, double resistance, boolean attached) {
            this.arm=arm; this.slim=slim; this.draw=draw; this.grip=attached?1:HandMotion.closure(sample,main); this.spread=attached?0:HandMotion.spread(sample,profile,main); this.thumb=attached?profile.thumb():HandMotion.thumb(sample,profile,main); this.squeeze=attached?profile.curl():HandMotion.squeeze(sample,profile,main,resistance); this.release=attached?0:HandMotion.release(sample); this.micro=attached?0:HandMotion.micro(sample,main); this.radiusPixels=profile.radius()*16/Math.max(.1f,scale); this.curl=profile.curl(); this.reach=attached?1:HandMotion.reach(sample)*HandMotion.support(sample,main);
            var g=geometry(slim,arm); if(g!=cachedGeometry || Float.compare(cachedRadius,radiusPixels)!=0) { for(int i=0;i<DIGITS;i++) targetCurl[i]=i==4 ? 1 : solveCurl(g.fingers[i],radiusPixels); cachedGeometry=g; cachedRadius=radiusPixels; }
        }
    }

    public static void bind(ModelPart armPart, HumanoidArm arm, boolean slim, GripProfile.Profile profile, ExtractionAnimation.Sample sample, boolean main, float scale, boolean draw, double resistance) { bind(armPart,arm,slim,profile,sample,main,scale,draw,resistance,false); }
    public static void bind(ModelPart armPart, HumanoidArm arm, boolean slim, GripProfile.Profile profile, ExtractionAnimation.Sample sample, boolean main, float scale, boolean draw, double resistance, boolean attached) {
        var cubes=ArmRig.cubes(armPart); if(cubes.isEmpty()) return;
        var pose=PARTS.computeIfAbsent(armPart,p->new Pose()); pose.set(arm,slim,draw,profile,sample,main,scale,resistance,attached);
        for(var cube:cubes) ACTIVE.put(cube,pose);
        if(!draw) pose.primary=null; else if(pose.primary==null || pose.primary.get()!=cubes.getFirst()) pose.primary=new WeakReference<>(cubes.getFirst());
    }
    public static void clear(ModelPart arm) { var pose=PARTS.get(arm); if(pose==null) return; pose.primary=null; var cubes=ArmRig.cubes(arm); for(var cube:cubes) ACTIVE.remove(cube); }
    public static boolean active(ModelPart.Cube cube) { return active(ACTIVE.get(cube)); }
    public static boolean active(Pose pose) { return pose!=null && pose.draw && pose.reach>.005f; }
    public static Pose pose(ModelPart.Cube cube) { return ACTIVE.get(cube); }
    public static boolean primary(ModelPart.Cube cube,Pose pose) { return pose!=null && pose.primary!=null && pose.primary.get()==cube && pose.draw; }
    public static float contactX(HumanoidArm arm, boolean slim) { return arm==HumanoidArm.RIGHT?(slim?-.5f:-1):(slim?.5f:1); }
    public static float contactZ(GripProfile.Profile profile,float scale) { return -2-profile.radius()*16/Math.max(.1f,scale); }
    public static void clear() { PARTS.clear(); ACTIVE.clear(); }

    public static void render(ModelPart.Cube cube, Pose pose, PoseStack.Pose global, VertexConsumer buffer, int light, int overlay, int color) {
        if(pose==null || !pose.draw || pose.reach<.005f) return;
        var g=geometry(pose.slim,pose.arm); var s=SCRATCH.get(); var bend=ArmRig.bend(cube); float inner=pose.arm==HumanoidArm.RIGHT ? 1 : -1;
        for(int i=0;i<4;i++) {
            var finger=g.fingers[i]; float spread=-inner*SPREAD[i]*(pose.spread+pose.release*.12f); float curl=.10f+(pose.targetCurl[i]-.10f)*pose.grip; curl=ImpactPhysics.clamp(curl+(pose.squeeze-pose.grip)*.015f,0,1.05f); float micro=pose.micro*(i%2==0 ? 1 : -.65f);
            s.m[0].identity().translate(finger.x,finger.y,finger.z).rotateZ(spread).rotateX(-(.78f*curl+micro));
            draw(finger.cubes[0],s.m[0],finger.length[0],bend,global,buffer,light,overlay,color,s);
            s.m[1].set(s.m[0]).translate(0,finger.length[0],0).rotateX(-(.88f*curl+micro*.6f));
            draw(finger.cubes[1],s.m[1],finger.length[1],bend,global,buffer,light,overlay,color,s);
            s.m[2].set(s.m[1]).translate(0,finger.length[1],0).rotateX(-(.62f*curl+micro*.4f));
            draw(finger.cubes[2],s.m[2],finger.length[2],bend,global,buffer,light,overlay,color,s);
        }
        var thumb=g.fingers[4]; float opposition=pose.thumb; float thumbCurl=.12f+.78f*pose.grip*pose.curl*(.90f+.10f*pose.squeeze); float baseZ=inner*(.38f+.48f*opposition); float baseX=-.14f-.58f*opposition;
        s.m[0].identity().translate(thumb.x,thumb.y,thumb.z).rotateZ(baseZ).rotateX(baseX+pose.micro*.4f);
        draw(thumb.cubes[0],s.m[0],thumb.length[0],bend,global,buffer,light,overlay,color,s);
        s.m[1].set(s.m[0]).translate(0,thumb.length[0],0).rotateX(-thumbCurl).rotateZ(inner*.10f*opposition);
        draw(thumb.cubes[1],s.m[1],thumb.length[1],bend,global,buffer,light,overlay,color,s);
        s.m[2].set(s.m[1]).translate(0,thumb.length[1],0).rotateX(-(.48f+.30f*pose.grip));
        draw(thumb.cubes[2],s.m[2],thumb.length[2],bend,global,buffer,light,overlay,color,s);
    }

    private static void draw(ModelPart.Cube cube, Matrix4f local, float length, ArmRig.Bend bend, PoseStack.Pose global, VertexConsumer buffer, int light, int overlay, int color, Scratch s) {
        float centerY=local.m31()+length*.5f;
        for(var polygon:cube.polygons) {
            local.transformDirection(polygon.normal(),s.normal); ArmRig.normal(s.normal,centerY,bend,s.normal); global.transformNormal(s.normal,s.normal);
            for(var v:polygon.vertices()) {
                local.transformPosition(v.x(),v.y(),v.z(),s.position); ArmRig.position(s.position,bend); s.position.div(16); global.pose().transformPosition(s.position,s.world);
                buffer.addVertex(s.world.x(),s.world.y(),s.world.z(),color,v.u(),v.v(),overlay,light,s.normal.x(),s.normal.y(),s.normal.z());
            }
        }
    }

    private static float solveCurl(Finger finger,float radiusPixels) {
        float target=-2.0f-Math.min(2.0f,radiusPixels)*.68f; float wanted=target-finger.z; float low=0,high=1.05f;
        for(int i=0;i<9;i++) { float mid=(low+high)*.5f; float z=tipZ(finger,mid); if(z>wanted) low=mid; else high=mid; }
        return ImpactPhysics.clamp((low+high)*.5f,.58f,1.05f);
    }
    private static float tipZ(Finger finger,float curl) { float a=.78f*curl,b=.88f*curl,c=.62f*curl; return finger.length[0]*(float)Math.sin(-a)+finger.length[1]*(float)Math.sin(-a-b)+finger.length[2]*(float)Math.sin(-a-b-c); }
    private static Geometry geometry(boolean slim,HumanoidArm arm) { return GeometryCache.VALUES[slim?1:0][arm==HumanoidArm.RIGHT?0:1]; }

    private static final class Finger { final float x,y,z; final float[] length; final ModelPart.Cube[] cubes; Finger(float x,float y,float z,float[] length,ModelPart.Cube[] cubes) { this.x=x;this.y=y;this.z=z;this.length=length;this.cubes=cubes; } }
    private static final class Geometry {
        final Finger[] fingers=new Finger[DIGITS];
        Geometry(boolean slim,HumanoidArm arm) {
            boolean right=arm==HumanoidArm.RIGHT; float inner=right?1:-1; float center=right?(slim?-.5f:-1):(slim?.5f:1); float width=slim?3:4; float spacing=slim?.66f:.84f; float first=slim?.99f:1.26f;
            for(int i=0;i<4;i++) {
                float x=center+inner*(first-i*spacing); float fingerWidth=slim?.60f:.76f; float depth=.72f; float y=9.55f+(i==1?-.10f:i==3?.15f:0); float z=-.45f;
                var cubes=new ModelPart.Cube[SEGMENTS]; for(int j=0;j<SEGMENTS;j++) cubes[j]=cube(-fingerWidth/2,0,-depth/2,fingerWidth,LENGTH[j],depth,right,slim,i,j);
                fingers[i]=new Finger(x,y,z,LENGTH,cubes);
            }
            float thumbWidth=slim?.76f:.88f; var thumb=new ModelPart.Cube[SEGMENTS]; for(int j=0;j<SEGMENTS;j++) thumb[j]=cube(-thumbWidth/2,0,-.42f,thumbWidth,THUMB_LENGTH[j],.84f,right,slim,4,j);
            fingers[4]=new Finger(center+inner*(width/2-.22f),8.25f,-.55f,THUMB_LENGTH,thumb);
        }
    }
    private static ModelPart.Cube cube(float x,float y,float z,float w,float h,float d,boolean right,boolean slim,int finger,int segment) {
        int sampleX=skinX(right,slim,finger),sampleY=skinY(right,segment);
        var cube=new ModelPart.Cube(0,0,x,y,z,w,h,d,0,0,0,false,64,64,FACES); float u=(sampleX+.5f)/64f,v=(sampleY+.5f)/64f;
        for(var polygon:cube.polygons) for(int i=0;i<polygon.vertices().length;i++) { var vertex=polygon.vertices()[i]; polygon.vertices()[i]=vertex.remap(u,v); }
        return cube;
    }
    static int skinX(boolean right,boolean slim,int finger) { int width=slim?3:4; int index=finger==DIGITS-1?(right?width-1:0):(right?finger:width-1-finger); return (right?44:36)+Math.max(0,Math.min(width-1,index)); }
    static int skinY(boolean right,int segment) { return (right?29:61)+(segment==2?1:0); }
    static ModelPart.Cube digit(boolean slim,HumanoidArm arm,int finger,int segment) { return geometry(slim,arm).fingers[finger].cubes[segment]; }
    private static final class Scratch { final Matrix4f[] m={new Matrix4f(),new Matrix4f(),new Matrix4f()}; final Vector3f position=new Vector3f(),world=new Vector3f(),normal=new Vector3f(); }
}
