package dev.buriedbrood;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/** Allocation-free elbow/wrist deformation of vanilla arm and sleeve cubes, preserving their UVs. */
public final class ArmRig {
    public static final class Bend {
        float elbow, wrist, twist, side, stretchX, stretchY, stretchZ;
        public Bend(float elbow, float wrist, float twist, float side) { set(elbow, wrist, twist, side); }
        public float elbow() { return elbow; } public float wrist() { return wrist; } public float twist() { return twist; } public float side() { return side; }
        public float stretchX() { return stretchX; } public float stretchY() { return stretchY; } public float stretchZ() { return stretchZ; }
        void set(float elbow, float wrist, float twist, float side) { set(elbow,wrist,twist,side,0,0,0); }
        void set(float elbow, float wrist, float twist, float side, float x, float y, float z) { this.elbow=elbow; this.wrist=wrist; this.twist=twist; this.side=side; stretchX=x; stretchY=y; stretchZ=z; }
    }
    private static final Map<ModelPart, List<ModelPart.Cube>> CUBES = new WeakHashMap<>();
    private static final Map<ModelPart, Bend> PARTS = new WeakHashMap<>();
    private static final Map<ModelPart.Cube, Bend> BENDS = new WeakHashMap<>();
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);
    private static final Bend SOLVER = new Bend(0,0,0,0);
    private static final Bend ZERO = new Bend(0,0,0,0);
    static final float MAX_STRETCH_RATIO = 1.04f;
    private ArmRig() {}

    public static void bind(ModelPart arm, Bend bend) { if (bend == null) bind(arm,0,0,0,0); else bind(arm,bend.elbow,bend.wrist,bend.twist,bend.side,bend.stretchX,bend.stretchY,bend.stretchZ); }
    public static void bind(ModelPart arm, float elbow, float wrist, float twist, float side) { bind(arm,elbow,wrist,twist,side,0,0,0); }
    public static void bind(ModelPart arm, float elbow, float wrist, float twist, float side, float x, float y, float z) {
        var cubes = cubes(arm);
        if (Math.abs(elbow)+Math.abs(wrist)+Math.abs(twist)+Math.abs(side)+Math.abs(x)+Math.abs(y)+Math.abs(z) < 1e-5f) { for (var cube : cubes) BENDS.remove(cube); return; }
        var bend = PARTS.computeIfAbsent(arm, p -> new Bend(0,0,0,0)); bend.set(elbow,wrist,twist,side,x,y,z);
        for (var cube : cubes) BENDS.put(cube,bend);
    }
    public static void clear(ModelPart arm) { var cubes=CUBES.get(arm); if (cubes!=null) for (var cube : cubes) BENDS.remove(cube); }
    public static Bend bend(ModelPart.Cube cube) { return BENDS.get(cube); }
    public static void clear() { BENDS.clear(); CUBES.clear(); PARTS.clear(); }

    static List<ModelPart.Cube> cubes(ModelPart arm) {
        return CUBES.computeIfAbsent(arm, p -> { var cubes = new ArrayList<ModelPart.Cube>(2); p.visit(new PoseStack(), (pose, path, index, cube) -> cubes.add(cube)); return List.copyOf(cubes); });
    }

    public static void render(ModelPart.Cube cube, Bend bend, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
        if (bend == null) { renderPalm(cube,pose,buffer,light,overlay,color); return; }
        var s = SCRATCH.get();
        for (var polygon : cube.polygons) {
            var vertices = polygon.vertices(); float min = Float.POSITIVE_INFINITY, max = Float.NEGATIVE_INFINITY;
            for (var v : vertices) { min=Math.min(min,v.y()); max=Math.max(max,v.y()); }
            if (HandRig.active(cube) && polygon.normal().y() > .9f && min >= 9.5f) continue;
            if (max-min < 1e-5f) { submit(vertices,(min+max)*.5f,polygon.normal(),bend,pose,buffer,light,overlay,color,s); continue; }
            float[] cuts=s.cuts; cuts[0]=min; cuts[1]=4; cuts[2]=8; cuts[3]=max;
            for (int i=0;i<cuts.length-1;i++) {
                float a=cuts[i], b=cuts[i+1]; if (b<=a || b<=min || a>=max) continue;
                int count=copy(vertices,s.a); count=clip(s.a,count,s.b,Math.max(a,min),true); count=clip(s.b,count,s.c,Math.min(b,max),false);
                if (count>=3) submit(s.c,count,(Math.max(a,min)+Math.min(b,max))*.5f,polygon.normal(),bend,pose,buffer,light,overlay,color,s);
            }
        }
    }

    public static void renderPalm(ModelPart.Cube cube, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color) {
        var s=SCRATCH.get();
        for (var polygon : cube.polygons) {
            var vertices=polygon.vertices(); float min=Float.POSITIVE_INFINITY;
            for (var v : vertices) min=Math.min(min,v.y());
            if (HandRig.active(cube) && polygon.normal().y()>.9f && min>=9.5f) continue;
            submit(vertices,min,polygon.normal(),ZERO,pose,buffer,light,overlay,color,s);
        }
    }

    private static int copy(ModelPart.Vertex[] vertices, Point[] out) { for (int i=0;i<vertices.length;i++) { var v=vertices[i]; out[i].set(v.x(),v.y(),v.z(),v.u(),v.v()); } return vertices.length; }
    private static int clip(Point[] vertices, int count, Point[] out, float y, boolean greater) {
        if (count==0) return 0; int size=0; var previous=vertices[count-1]; boolean previousInside=greater ? previous.y>=y-1e-5f : previous.y<=y+1e-5f;
        for (int i=0;i<count;i++) {
            var current=vertices[i]; boolean inside=greater ? current.y>=y-1e-5f : current.y<=y+1e-5f;
            if (inside!=previousInside) { float t=(y-previous.y)/(current.y-previous.y); out[size++].set(previous.x+(current.x-previous.x)*t,y,previous.z+(current.z-previous.z)*t,previous.u+(current.u-previous.u)*t,previous.v+(current.v-previous.v)*t); }
            if (inside) out[size++].set(current);
            previous=current; previousInside=inside;
        }
        return size;
    }

    private static void submit(ModelPart.Vertex[] vertices, float y, Vector3fc original, Bend bend, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color, Scratch s) {
        normal(original,y,bend,s.normal); pose.transformNormal(s.normal,s.normal);
        for (var v : vertices) vertex(v.x(),v.y(),v.z(),v.u(),v.v(),pose,buffer,light,overlay,color,bend,s);
    }
    private static void submit(Point[] vertices, int count, float y, Vector3fc original, Bend bend, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color, Scratch s) {
        normal(original,y,bend,s.normal); pose.transformNormal(s.normal,s.normal);
        if (count==4) { for (int i=0;i<count;i++) vertex(vertices[i],pose,buffer,light,overlay,color,bend,s); return; }
        for (int i=1;i<count-1;i++) { vertex(vertices[0],pose,buffer,light,overlay,color,bend,s); vertex(vertices[i],pose,buffer,light,overlay,color,bend,s); vertex(vertices[i+1],pose,buffer,light,overlay,color,bend,s); vertex(vertices[i+1],pose,buffer,light,overlay,color,bend,s); }
    }
    private static void vertex(Point v, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color, Bend bend, Scratch s) { vertex(v.x,v.y,v.z,v.u,v.v,pose,buffer,light,overlay,color,bend,s); }
    private static void vertex(float x,float y,float z,float u,float v, PoseStack.Pose pose, VertexConsumer buffer, int light, int overlay, int color, Bend bend, Scratch s) {
        s.position.set(x,y,z); position(s.position,bend); s.position.div(16); pose.pose().transformPosition(s.position,s.world);
        buffer.addVertex(s.world.x(),s.world.y(),s.world.z(),color,u,v,overlay,light,s.normal.x(),s.normal.y(),s.normal.z());
    }

    public static void position(Vector3f p, Bend bend) {
        if (bend==null) return;
        float wrist=ExtractionAnimation.smooth((p.y()-8)/2f), elbow=ExtractionAnimation.smooth((p.y()-4)/4f);
        if (wrist>0) { p.sub(0,8,0); p.rotateX(bend.wrist*wrist).rotateY(bend.twist*wrist); p.add(0,8,0); }
        if (elbow>0) { p.sub(0,4,0); p.rotateX(bend.elbow*elbow).rotateZ(bend.side*elbow); p.add(0,4,0); }
        if (elbow>0) p.add(bend.stretchX*elbow,bend.stretchY*elbow,bend.stretchZ*elbow);
    }
    public static void normal(Vector3fc original, float y, Bend bend, Vector3f out) {
        out.set(original); if (bend==null) return;
        float wrist=ExtractionAnimation.smooth((y-8)/2f), elbow=ExtractionAnimation.smooth((y-4)/4f);
        if (wrist>0) out.rotateX(bend.wrist*wrist).rotateY(bend.twist*wrist);
        if (elbow>0) out.rotateX(bend.elbow*elbow).rotateZ(bend.side*elbow);
        float t=ImpactPhysics.clamp((y-4)/4f,0,1), derivative=6*t*(1-t)/4f;
        if (derivative>0 && (bend.stretchX!=0 || bend.stretchY!=0 || bend.stretchZ!=0)) {
            float x=bend.stretchX*derivative,yv=bend.stretchY*derivative,z=bend.stretchZ*derivative;
            float dot=x*out.x+yv*out.y+z*out.z; out.y-=dot/Math.max(.1f,1+yv);
        }
    }
    public static void point(float x,float y,float z,Bend bend,Vector3f out) { out.set(x,y,z); position(out,bend); }

    /** Tiny reach tolerance only; arms must not elastically lengthen or compress to chase a distant target. */
    public static void stretch(float requested, Vector3f endpoint, Vector3f out) {
        float natural=endpoint.length(); if (!Float.isFinite(natural) || natural<1e-5f) { out.zero(); return; }
        float target=ImpactPhysics.clamp(Float.isFinite(requested)?requested:natural,natural,natural*MAX_STRETCH_RATIO);
        out.set(endpoint).mul((target-natural)/natural);
    }

    public static void orientation(Vector3f endpoint, Vector3f to, Vector3f axis, float sign, float elbow, float wrist, float twist, float side, Quaternionf out) {
        var s=SCRATCH.get(); s.direction.set(to); if (s.direction.lengthSquared()<1e-8f) s.direction.set(0,1,0); else s.direction.normalize();
        s.endpoint.set(endpoint); if (s.endpoint.lengthSquared()<1e-8f) s.endpoint.set(0,1,0); else s.endpoint.normalize();
        s.base.rotationTo(s.endpoint,s.direction); s.bend.set(elbow,wrist,twist,side); s.local.set(sign,0,0); normal(s.local,9.5f,s.bend,s.local); s.base.transform(s.local,s.current); project(s.current,s.direction,s.current); project(axis,s.direction,s.desired);
        if (s.current.lengthSquared()>.001f && s.desired.lengthSquared()>.001f) { s.current.normalize(); s.desired.normalize(); s.cross.set(s.current).cross(s.desired); float angle=(float)Math.atan2(s.direction.dot(s.cross),s.current.dot(s.desired)); s.roll.rotationAxis(angle,s.direction); s.roll.mul(s.base,out); return; }
        s.local.set(0,0,-1); normal(s.local,9.5f,s.bend,s.local); s.base.transform(s.local,s.current); s.desired.set(-sign*.60f,.62f,.35f); project(s.current,s.direction,s.current); project(s.desired,s.direction,s.desired);
        if (s.current.lengthSquared()>.001f && s.desired.lengthSquared()>.001f) { s.current.normalize(); s.desired.normalize(); s.cross.set(s.current).cross(s.desired); float angle=(float)Math.atan2(s.direction.dot(s.cross),s.current.dot(s.desired)); s.roll.rotationAxis(angle,s.direction); s.roll.mul(s.base,out); } else out.set(s.base);
    }
    private static void project(Vector3f value,Vector3f axis,Vector3f out) { float dot=value.dot(axis); out.set(value).sub(axis.x*dot,axis.y*dot,axis.z*dot); }

    /** Solve the elbow angle so the palm contact point lies at the requested distance (model pixels). */
    public static float solveElbow(float distance, float wrist, float twist, float side, float contactY, float contactZ, Vector3f out) { return solveElbow(distance,wrist,twist,side,0,contactY,contactZ,out); }
    public static float solveElbow(float distance, float wrist, float twist, float side, float contactX, float contactY, float contactZ, Vector3f out) {
        float low=0, high=1.75f;
        SOLVER.set(0,wrist,twist,side); point(contactX,contactY,contactZ,SOLVER,out); float maximum=out.length();
        SOLVER.set(-high,wrist,twist,side); point(contactX,contactY,contactZ,SOLVER,out); float minimum=out.length();
        if (distance>=maximum) { SOLVER.set(0,wrist,twist,side); point(contactX,contactY,contactZ,SOLVER,out); return 0; }
        if (distance<=minimum) { SOLVER.set(-high,wrist,twist,side); point(contactX,contactY,contactZ,SOLVER,out); return high; }
        for (int i=0;i<11;i++) { float mid=(low+high)*.5f; SOLVER.set(-mid,wrist,twist,side); point(contactX,contactY,contactZ,SOLVER,out); if (out.length()>distance) low=mid; else high=mid; }
        float angle=(low+high)*.5f; SOLVER.set(-angle,wrist,twist,side); point(contactX,contactY,contactZ,SOLVER,out); return angle;
    }

    private static final class Point { float x,y,z,u,v; void set(float x,float y,float z,float u,float v) { this.x=x;this.y=y;this.z=z;this.u=u;this.v=v; } void set(Point p) { set(p.x,p.y,p.z,p.u,p.v); } }
    private static final class Scratch { final Point[] a=new Point[8],b=new Point[8],c=new Point[8]; final Vector3f position=new Vector3f(),world=new Vector3f(),normal=new Vector3f(),direction=new Vector3f(),endpoint=new Vector3f(),local=new Vector3f(),current=new Vector3f(),desired=new Vector3f(),cross=new Vector3f(); final Quaternionf base=new Quaternionf(),roll=new Quaternionf(); final Bend bend=new Bend(0,0,0,0); final float[] cuts=new float[4]; Scratch() { for(int i=0;i<8;i++){a[i]=new Point();b[i]=new Point();c[i]=new Point();} } }
}
