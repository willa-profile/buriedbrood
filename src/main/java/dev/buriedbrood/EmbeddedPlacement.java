package dev.buriedbrood;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Final attachment in the entity's body frame. X/Z are hitbox-width units; Y is measured from the feet. */
public record EmbeddedPlacement(Vec3 point, Vec3 direction, float roll, Kind kind) {
    public enum Kind { MELEE, ARROW, THROWN }

    public EmbeddedPlacement {
        if (!point.isFinite() || !direction.isFinite() || !Float.isFinite(roll)) throw new IllegalArgumentException("Non-finite embedded placement");
        if (Math.abs(point.x) > 16 || Math.abs(point.z) > 16 || Math.abs(point.y) > 16) throw new IllegalArgumentException("Embedded point out of range");
        double length = direction.lengthSqr();
        if (length < 1.0E-8) direction = new Vec3(0, 0, 1);
        else if (Math.abs(length - 1.0) > 1.0E-12) direction = direction.normalize();
    }

    public static EmbeddedPlacement fallback(long id, Kind kind) {
        double angle = (id % 7) * 2.39996323 + (id % 3) * 0.21;
        double x = Math.cos(angle) * 0.36;
        double z = Math.sin(angle) * 0.36;
        return new EmbeddedPlacement(new Vec3(x, 0.55 + (id % 3) * 0.10, z), new Vec3(-x, 0, -z).normalize(), (float) (angle * 0.3), kind);
    }

    public static EmbeddedPlacement at(LivingEntity target, Vec3 hit, Vec3 direction, long id, Kind kind) {
        var box = target.getBoundingBox();
        var center = target.position().add(0, target.getBbHeight() * 0.5, 0);
        if (hit == null || !hit.isFinite()) hit = center;
        if (direction == null || !direction.isFinite() || direction.lengthSqr() < 1.0E-8) direction = center.subtract(hit);
        if (direction.lengthSqr() < 1.0E-8) direction = new Vec3(0, 0, 1);
        direction = direction.normalize();
        double width = Math.max(0.01, box.getXsize());
        double depth = Math.max(0.01, box.getZsize());
        double height = Math.max(0.01, box.getYsize());
        float yaw = target.getVisualRotationYInDegrees() * (float) (Math.PI / 180.0);
        Vec3 surface = ImpactGeometry.project(box, hit, direction);
        Vec3 point = normalize(surface, target, box, width, depth, height).yRot(yaw);
        Vec3 localDirection = direction.yRot(yaw).normalize();
        return new EmbeddedPlacement(point, localDirection, 0, kind).forItem(id);
    }

    public EmbeddedPlacement forItem(long id) {
        int slot = (int) Math.floorMod(id, 8);
        Vec3 result = point;
        if (slot != 0) {
            double spread = 0.10 * (1 + slot / 4);
            double angle = slot * 2.39996323;
            double x = Math.cos(angle) * spread;
            double z = Math.sin(angle) * spread;
            double y = Math.sin(angle * 1.7) * 0.065;
            double px = clamp(point.x + x, -0.49, 0.49), pz = clamp(point.z + z, -0.49, 0.49), py = clamp(point.y + y, 0.10, 0.90);
            if (Math.abs(point.x) >= 0.42 && Math.abs(point.x) >= Math.abs(point.z)) px = Math.copySign(0.49, point.x);
            else if (Math.abs(point.z) >= 0.42 && Math.abs(point.z) >= Math.abs(point.x)) pz = Math.copySign(0.49, point.z);
            result = new Vec3(px, py, pz);
        }
        return new EmbeddedPlacement(result, direction, (float) (Math.sin(id * 1.61803399) * 0.24), kind);
    }

    public static Vec3 localPoint(LivingEntity target, Vec3 worldPoint) {
        var box = target.getBoundingBox();
        double width = Math.max(0.01, box.getXsize());
        double depth = Math.max(0.01, box.getZsize());
        double height = Math.max(0.01, box.getYsize());
        return normalize(worldPoint, target, box, width, depth, height).yRot(target.getVisualRotationYInDegrees() * (float) (Math.PI / 180.0));
    }

    public static Vec3 modelPoint(Vec3 point, float width, float height) { return modelPoint(point, width, height, width); }

    public static Vec3 modelPoint(Vec3 point, float width, float height, float depth) {
        // LivingEntityRenderer has already applied (-1,-1,1) and translated by -1.501 in model coordinates.
        return new Vec3(point.x * width, 1.501 - point.y * height, -point.z * depth);
    }

    public static Vec3 modelDirection(Vec3 direction) { return new Vec3(direction.x == 0 ? 0 : direction.x, direction.y == 0 ? 0 : -direction.y, direction.z == 0 ? 0 : -direction.z); }

    private static Vec3 normalize(Vec3 hit, LivingEntity target, AABB box, double width, double depth, double height) {
        double x = (hit.x - target.getX()) / width;
        double y = (hit.y - box.minY) / height;
        double z = (hit.z - target.getZ()) / depth;
        return new Vec3(x, y, z);
    }

    private static double clamp(double value, double min, double max) { return Math.max(min, Math.min(max, value)); }

    public CompoundTag save() {
        var tag = new CompoundTag();
        put(tag, "point", point);
        put(tag, "direction", direction);
        tag.putFloat("roll", roll);
        tag.putInt("kind", kind.ordinal());
        return tag;
    }

    public static EmbeddedPlacement read(CompoundTag tag) {
        if (tag == null || tag.isEmpty()) return null;
        var point = get(tag, "point");
        var direction = get(tag, "direction");
        if (point == null || direction == null) return null;
        int kind = tag.getIntOr("kind", 0);
        if (kind < 0 || kind >= Kind.values().length) return null;
        try { return new EmbeddedPlacement(point, direction, tag.getFloatOr("roll", 0), Kind.values()[kind]); }
        catch (IllegalArgumentException ignored) { return null; }
    }

    private static void put(CompoundTag tag, String key, Vec3 value) {
        var v = new CompoundTag();
        v.putDouble("x", value.x); v.putDouble("y", value.y); v.putDouble("z", value.z);
        tag.put(key, v);
    }

    private static Vec3 get(CompoundTag tag, String key) {
        var v = tag.getCompound(key).orElse(null);
        if (v == null) return null;
        return new Vec3(v.getDoubleOr("x", 0), v.getDoubleOr("y", 0), v.getDoubleOr("z", 0));
    }

    public void encode(FriendlyByteBuf buffer) {
        writeVec(buffer, point); writeVec(buffer, direction); buffer.writeFloat(roll); buffer.writeByte(kind.ordinal());
    }

    public static EmbeddedPlacement decode(FriendlyByteBuf buffer) {
        Vec3 point = readVec(buffer), direction = readVec(buffer);
        float roll = buffer.readFloat();
        int kind = buffer.readUnsignedByte();
        if (kind >= Kind.values().length) throw new IllegalArgumentException("Invalid embedded kind");
        return new EmbeddedPlacement(point, direction, roll, Kind.values()[kind]);
    }

    public static void writeVec(FriendlyByteBuf buffer, Vec3 value) {
        buffer.writeFloat((float) value.x); buffer.writeFloat((float) value.y); buffer.writeFloat((float) value.z);
    }

    public static Vec3 readVec(FriendlyByteBuf buffer) {
        Vec3 value = new Vec3(buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
        if (!value.isFinite() || value.lengthSqr() > 1024) throw new IllegalArgumentException("Invalid embedded vector");
        return value;
    }
}
