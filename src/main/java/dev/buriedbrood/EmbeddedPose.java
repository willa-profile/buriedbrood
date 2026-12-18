package dev.buriedbrood;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.buriedbrood.mixin.ItemLayerRenderStateAccessor;
import dev.buriedbrood.mixin.ItemStackRenderStateAccessor;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** The renderer-owned embedded transform and the handle sockets derived from that exact transform. */
public final class EmbeddedPose {
    private static final Vector3f UP = new Vector3f(0, 1, 0);
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);
    private EmbeddedPose() {}

    public static void entity(PoseStack pose, Vector3f point, Vector3f axis, double depth, EmbeddedPlacement.Kind kind,
                               float progress, float retreat, float roll, float tilt, float wobble) {
        float offset = GripProfile.originOffset(false, depth, kind) + GripProfile.pull(false, depth, progress, retreat);
        pose.translate(point.x - axis.x * offset, point.y - axis.y * offset, point.z - axis.z * offset);
        var s = SCRATCH.get(); s.orientation.rotationTo(UP, axis); pose.rotate(s.orientation);
        pose.rotate(Axis.YP, roll); pose.rotate(Axis.XP, tilt); pose.rotate(Axis.ZP, wobble);
        pose.rotateDegrees(Axis.ZP, -45.0f);
        float scale = GripProfile.scale(kind); pose.scale(scale, scale, scale);
    }

    public static void block(PoseStack pose, Vec3 point, Vec3 camera, Vector3f axis, double depth, EmbeddedPlacement.Kind kind) {
        pose.translate(point.x - camera.x, point.y - camera.y, point.z - camera.z);
        var s = SCRATCH.get(); s.orientation.rotationTo(UP, axis); pose.rotate(s.orientation);
        pose.rotateDegrees(Axis.ZP, -45.0f);
        pose.translate(0, -GripProfile.originOffset(true, depth, kind), 0);
        float scale = GripProfile.scale(kind); pose.scale(scale, scale, scale);
    }

    public static ModelPart body(ModelPart root) {
        if (root.hasChild("body")) return root.getChild("body");
        if (root.hasChild("torso")) return root.getChild("torso");
        if (root.hasChild("body1")) return root.getChild("body1");
        if (root.hasChild("segment2")) return root.getChild("segment2");
        return null;
    }

    public static void followBody(PoseStack pose, ModelPart body) {
        if (body == null) return;
        var initial = body.getInitialPose(); var s = SCRATCH.get();
        pose.translate(body.x / 16.0f, body.y / 16.0f, body.z / 16.0f);
        if (body.xRot != initial.xRot() || body.yRot != initial.yRot() || body.zRot != initial.zRot()) {
            s.bodyRotation.rotationZYX(body.zRot,body.yRot,body.xRot); s.initialRotation.rotationZYX(initial.zRot(),initial.yRot(),initial.xRot()).invert(); s.bodyRotation.mul(s.initialRotation); pose.rotate(s.bodyRotation);
        }
        pose.translate(-initial.x() / 16.0f, -initial.y() / 16.0f, -initial.z() / 16.0f);
    }

    public static boolean modelTransform(ItemStackRenderState state, Matrix4f out) {
        if (state == null || state.isEmpty()) return false;
        var outer = (ItemStackRenderStateAccessor) (Object) state;
        if (outer.buriedbrood$activeLayerCount() == 0) return false;
        var layer = outer.buriedbrood$layers()[0];
        var pose = SCRATCH.get().itemPose; pose.setIdentity();
        ((ItemLayerRenderStateAccessor) (Object) layer).buriedbrood$applyTransform(pose);
        out.set(pose.pose()); return true;
    }

    public static boolean special(ItemStackRenderState state) {
        if (state == null || state.isEmpty()) return false;
        var outer = (ItemStackRenderStateAccessor) (Object) state;
        if (outer.buriedbrood$activeLayerCount() == 0) return false;
        return ((ItemLayerRenderStateAccessor) (Object) outer.buriedbrood$layers()[0]).buriedbrood$specialRenderer() != null;
    }

    public static final class Frame {
        private final Matrix4f outer = new Matrix4f(), item = new Matrix4f();
        private final Vector3f pull = new Vector3f();
        private GripProfile.Profile profile;
        private boolean special, block, captured;
        private double depth;
        private float progress, retreat, yaw;
        private long tick = Long.MIN_VALUE;
        private Vec3 camera = Vec3.ZERO, entityPosition = Vec3.ZERO;

        public boolean captured() { return captured; }
        public long tick() { return tick; }
        public boolean block() { return block; }
        public boolean special() { return special; }
        public GripProfile.Profile profile() { return profile; }
        public Vec3 camera() { return camera; }
        public Vec3 entityPosition() { return entityPosition; }
        public float yaw() { return yaw; }
        public void copy(Frame other) {
            if (other == null || !other.captured) return;
            outer.set(other.outer); item.set(other.item); pull.set(other.pull); profile = other.profile; special = other.special; block = other.block; depth = other.depth; progress = other.progress; retreat = other.retreat; tick = other.tick; camera = other.camera; entityPosition = other.entityPosition; yaw = other.yaw; captured = true;
        }
        public void capture(PoseStack pose, ItemStackRenderState render, GripProfile.Profile profile, boolean block, double depth,
                            float progress, float retreat, Vector3f pullDirection, Vec3 camera, Vec3 entityPosition, float yaw, long tick) {
            if (!modelTransform(render, item)) return;
            outer.set(pose.last().pose()); pull.set(pullDirection); if (pull.lengthSquared() < 1e-8f) pull.set(0, 0, 1); else pull.normalize();
            this.profile = profile; this.special = EmbeddedPose.special(render); this.block = block; this.depth = depth; this.progress = progress; this.retreat = retreat; this.camera = camera; this.entityPosition = entityPosition == null ? Vec3.ZERO : entityPosition; this.yaw = yaw; this.tick = tick; captured = true;
        }
        public void socket(boolean main, float progress, float retreat, Vector3f out) {
            if (!captured) { out.zero(); return; }
            GripProfile.socket(profile, main, special, out); item.transformPosition(out); outer.transformPosition(out);
            float delta = GripProfile.pull(block, depth, progress, retreat) - GripProfile.pull(block, depth, this.progress, this.retreat);
            out.add(-pull.x * delta, -pull.y * delta, -pull.z * delta);
        }
        public void axis(Vector3f out) {
            if (!captured) { out.set(0, 0, 1); return; }
            GripProfile.axis(profile, special, out); item.transformDirection(out); outer.transformDirection(out); if (out.lengthSquared() < 1e-8f) out.set(0, 0, 1); else out.normalize();
        }
        public void normal(Vector3f out) {
            if (!captured) { out.set(0, 0, 1); return; }
            GripProfile.normal(special, out); item.transformDirection(out); outer.transformDirection(out); if (out.lengthSquared() < 1e-8f) out.set(0, 0, 1); else out.normalize();
        }
        public void modelMatrix(float progress, float retreat, Matrix4f out) {
            out.set(outer); float delta = GripProfile.pull(block, depth, progress, retreat) - GripProfile.pull(block, depth, this.progress, this.retreat);
            out.setTranslation(out.m30()-pull.x*delta,out.m31()-pull.y*delta,out.m32()-pull.z*delta); out.mul(item);
        }
    }

    public static boolean align(GripProfile.Profile profile, Matrix4fc heldItem, boolean special, Vector3f socket, Vector3f axis, Vector3f normal,
                                float separation, Matrix4f out) {
        var s = SCRATCH.get();
        GripProfile.socket(profile, true, special, s.localMain); heldItem.transformPosition(s.localMain, s.heldMain);
        GripProfile.socket(profile, false, special, s.localSupport); heldItem.transformPosition(s.localSupport, s.heldSupport);
        GripProfile.axis(profile, special, s.localAxis); heldItem.transformDirection(s.localAxis, s.heldAxis);
        GripProfile.normal(special, s.localNormal); heldItem.transformDirection(s.localNormal, s.heldNormal);
        float heldSeparation = s.heldMain.distance(s.heldSupport);
        if (heldSeparation < 1e-5f || s.heldAxis.lengthSquared() < 1e-8f || axis.lengthSquared() < 1e-8f) return false;
        float scale = separation < 1e-5f ? .50f : ImpactPhysics.clamp(separation / heldSeparation, .20f, 2.5f);
        s.heldAxis.normalize(); s.desiredAxis.set(axis).normalize(); s.base.rotationTo(s.heldAxis, s.desiredAxis);
        s.base.transform(s.heldNormal, s.currentNormal); project(s.currentNormal, s.desiredAxis, s.currentNormal); project(normal, s.desiredAxis, s.desiredNormal);
        if (s.currentNormal.lengthSquared() > 1e-5f && s.desiredNormal.lengthSquared() > 1e-5f) {
            s.currentNormal.normalize(); s.desiredNormal.normalize(); s.cross.set(s.currentNormal).cross(s.desiredNormal);
            float angle = (float) Math.atan2(s.desiredAxis.dot(s.cross), s.currentNormal.dot(s.desiredNormal));
            s.roll.rotationAxis(angle, s.desiredAxis); s.roll.mul(s.base, s.rotation);
        } else s.rotation.set(s.base);
        out.identity().translate(socket).rotate(s.rotation).scale(scale, scale, scale).translate(-s.heldMain.x, -s.heldMain.y, -s.heldMain.z);
        return true;
    }

    public static void interpolate(Matrix4fc from, Matrix4fc to, float t, Matrix4f out) {
        t = ImpactPhysics.clamp(t, 0, 1); var s = SCRATCH.get();
        from.getTranslation(s.fromPosition); to.getTranslation(s.toPosition); from.getScale(s.fromScale); to.getScale(s.toScale);
        s.fromRotation.setFromUnnormalized(from).normalize(); s.toRotation.setFromUnnormalized(to).normalize(); s.fromRotation.slerp(s.toRotation, t, s.rotation);
        s.fromPosition.lerp(s.toPosition, t); s.fromScale.lerp(s.toScale, t);
        out.identity().translate(s.fromPosition).rotate(s.rotation).scale(s.fromScale.x, s.fromScale.y, s.fromScale.z);
    }

    public static float presentationDepth(float distance) {
        if (distance <= .90f) return Math.max(.12f, distance);
        return .90f + .20f * (1.0f - (float) Math.exp(-(distance - .90f) / .75f));
    }

    public static float handScale(float distance) {
        return 1.0f - .42f * ExtractionAnimation.smooth((distance - 1.10f) / 2.8f);
    }

    public static boolean cameraPoint(Vector3f relative, Matrix4fc view, float worldFov, float hudFov, Vector3f out) {
        view.transformPosition(relative, out); if (out.z >= -.10f) return false;
        float distance = -out.z, depth = presentationDepth(distance);
        float world = (float) Math.tan(Math.toRadians(worldFov) * .5f), hud = (float) Math.tan(Math.toRadians(hudFov) * .5f);
        float ratio = depth / distance * (world > 1e-4f && hud > 1e-4f ? hud / world : 1.0f);
        out.x *= ratio; out.y *= ratio; out.z = -depth; return true;
    }

    public static void cameraDirection(Vector3f relative, Matrix4fc view, Vector3f out) {
        view.transformDirection(relative, out); if (out.lengthSquared() < 1e-8f) out.set(0, 0, 1); else out.normalize();
    }

    public static void eventPoint(Vector3f cameraPoint, Matrix4fc view, Matrix4fc event, Vector3f out) {
        var s = SCRATCH.get(); s.eventTransform.set(view).mul(event); if (Math.abs(s.eventTransform.determinant()) < 1e-8f) { out.set(cameraPoint); return; } s.eventTransform.invert().transformPosition(cameraPoint, out);
    }

    public static void eventDirection(Vector3f cameraDirection, Matrix4fc view, Matrix4fc event, Vector3f out) {
        var s = SCRATCH.get(); s.eventTransform.set(view).mul(event); if (Math.abs(s.eventTransform.determinant()) < 1e-8f) { out.set(cameraDirection); return; } s.eventTransform.invert().transformDirection(cameraDirection, out); if (out.lengthSquared() < 1e-8f) out.set(0, 0, 1); else out.normalize();
    }

    private static void project(Vector3f value, Vector3f axis, Vector3f out) { float dot = value.dot(axis); out.set(value).sub(axis.x * dot, axis.y * dot, axis.z * dot); }

    private static final class Scratch {
        final Quaternionf orientation = new Quaternionf(), base = new Quaternionf(), roll = new Quaternionf(), rotation = new Quaternionf(), fromRotation = new Quaternionf(), toRotation = new Quaternionf(), bodyRotation = new Quaternionf(), initialRotation = new Quaternionf();
        final PoseStack.Pose itemPose = new PoseStack.Pose();
        final Matrix4f eventTransform = new Matrix4f();
        final Vector3f localMain = new Vector3f(), localSupport = new Vector3f(), heldMain = new Vector3f(), heldSupport = new Vector3f(), localAxis = new Vector3f(), heldAxis = new Vector3f(), desiredAxis = new Vector3f(), localNormal = new Vector3f(), heldNormal = new Vector3f(), currentNormal = new Vector3f(), desiredNormal = new Vector3f(), cross = new Vector3f(), fromPosition = new Vector3f(), toPosition = new Vector3f(), fromScale = new Vector3f(), toScale = new Vector3f();
    }
}
