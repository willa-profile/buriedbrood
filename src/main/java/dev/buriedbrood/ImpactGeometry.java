package dev.buriedbrood;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ImpactGeometry {
    private ImpactGeometry() {}

    public static ImpactPhysics.Weapon weapon(ItemStack stack) {
        if (stack.isEmpty()) return new ImpactPhysics.Weapon(0, 0, 0, false);
        if (stack.is(Items.MACE)) return new ImpactPhysics.Weapon(1.05, 1.7, 0.15, true);
        if (stack.is(Items.TRIDENT)) return new ImpactPhysics.Weapon(1.35, 1.15, 1.0, false);
        if (stack.is(net.minecraft.tags.ItemTags.AXES)) return new ImpactPhysics.Weapon(0.92, 1.30, 0.65, false);
        if (stack.is(net.minecraft.tags.ItemTags.SPEARS)) return new ImpactPhysics.Weapon(1.40, 1.0, 1.0, false);
        if (stack.is(net.minecraft.tags.ItemTags.SWORDS)) return new ImpactPhysics.Weapon(1.0, 1.0, 0.85, false);
        return new ImpactPhysics.Weapon(0.75, 0.85, 0.55, false);
    }

    public static ImpactPhysics.Target target(LivingEntity target) {
        var box = target.getBoundingBox();
        double width = Math.max(box.getXsize(), box.getZsize()), height = box.getYsize();
        double modelWidth = width, modelHeight = height;
        // Minecraft does not expose renderer/model geometry to the dedicated server. These vanilla
        // model adjustments are authoritative there; unknown models fall back to their actual hitbox.
        if (target instanceof Silverfish) { modelWidth = width * 0.90; modelHeight = height * 0.90; }
        else if (target instanceof AbstractCubeMob cube) { modelWidth = width * 0.98; modelHeight = height * 0.97; }
        else if (target.getType() == net.minecraft.world.entity.EntityTypes.BAT) { modelWidth = width * 0.65; modelHeight = height * 0.60; }
        else if (target.getType() == net.minecraft.world.entity.EntityTypes.ENDERMITE) { modelWidth = width * 0.90; modelHeight = height * 0.90; }
        return new ImpactPhysics.Target(width, height, modelWidth, modelHeight);
    }

    public static ImpactPhysics.Material material(BlockState state) {
        if (state.isAir() || !state.getFluidState().isEmpty() || state.is(Blocks.BEDROCK) || state.is(Blocks.BARRIER) || state.is(Blocks.OBSIDIAN) || state.is(Blocks.CRYING_OBSIDIAN)) return ImpactPhysics.Material.UNSUPPORTED;
        if (state.is(BlockTags.SAND) || state.is(BlockTags.DIRT) || state.is(BlockTags.MUD) || state.is(Blocks.GRAVEL) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW) || state.is(Blocks.CLAY) || state.is(Blocks.SOUL_SAND) || state.is(Blocks.SOUL_SOIL)) return ImpactPhysics.Material.LOOSE;
        if (state.is(BlockTags.LOGS) || state.is(BlockTags.PLANKS) || state.is(BlockTags.WOODEN_SLABS) || state.is(BlockTags.WOODEN_STAIRS) || state.is(BlockTags.WOODEN_FENCES) || state.is(BlockTags.WOODEN_DOORS) || state.is(BlockTags.WOODEN_TRAPDOORS) || state.is(BlockTags.WOODEN_BUTTONS) || state.is(BlockTags.WOODEN_PRESSURE_PLATES)) return ImpactPhysics.Material.WOOD;
        if (state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.STONE_ORE_REPLACEABLES) || state.is(BlockTags.STONE_BRICKS) || state.is(BlockTags.STONE_BUTTONS) || state.is(Blocks.COBBLESTONE) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.COBBLED_DEEPSLATE) || state.is(Blocks.SANDSTONE) || state.is(Blocks.RED_SANDSTONE) || state.is(Blocks.BLACKSTONE) || state.is(Blocks.NETHERRACK) || state.is(Blocks.BASALT) || state.is(Blocks.END_STONE)) return ImpactPhysics.Material.STONE;
        if (state.is(BlockTags.WOOL) || state.is(BlockTags.LEAVES) || state.is(BlockTags.MOSS_BLOCKS) || state.is(Blocks.HAY_BLOCK) || state.is(Blocks.DRIED_KELP_BLOCK) || state.is(Blocks.SPONGE) || state.is(Blocks.WET_SPONGE)) return ImpactPhysics.Material.OTHER;
        return ImpactPhysics.Material.UNSUPPORTED;
    }

    public static Vec3 normal(Direction direction) { return Vec3.atLowerCornerOf(direction.getUnitVec3i()); }

    public static Vec3 surface(Level level, BlockPos pos, Vec3 hit, Direction face) {
        var shape = level.getBlockState(pos).getCollisionShape(level, pos);
        if (shape.isEmpty()) return hit;
        double best = Double.POSITIVE_INFINITY; Vec3 result = null;
        for (var part : shape.toAabbs()) {
            var box = part.move(pos); double plane = switch (face) { case UP -> box.maxY; case DOWN -> box.minY; case EAST -> box.maxX; case WEST -> box.minX; case SOUTH -> box.maxZ; case NORTH -> box.minZ; };
            double coordinate = switch (face.getAxis()) { case X -> hit.x; case Y -> hit.y; case Z -> hit.z; };
            boolean inside = switch (face.getAxis()) { case X -> hit.y >= box.minY - 1e-5 && hit.y <= box.maxY + 1e-5 && hit.z >= box.minZ - 1e-5 && hit.z <= box.maxZ + 1e-5; case Y -> hit.x >= box.minX - 1e-5 && hit.x <= box.maxX + 1e-5 && hit.z >= box.minZ - 1e-5 && hit.z <= box.maxZ + 1e-5; case Z -> hit.x >= box.minX - 1e-5 && hit.x <= box.maxX + 1e-5 && hit.y >= box.minY - 1e-5 && hit.y <= box.maxY + 1e-5; };
            double d = Math.abs(coordinate - plane) + (inside ? 0 : 4);
            if (d < best) { best = d; result = switch (face.getAxis()) { case X -> new Vec3(plane, hit.y, hit.z); case Y -> new Vec3(hit.x, plane, hit.z); case Z -> new Vec3(hit.x, hit.y, plane); }; }
        }
        return result == null ? hit : result;
    }

    public static boolean clearOutside(Level level, BlockPos pos, Vec3 hit, Vec3 normal, double distance) {
        for (double d = 0.05; d <= distance; d += 0.08) {
            Vec3 p = hit.add(normal.scale(d));
            BlockPos other = BlockPos.containing(p);
            var state = level.getBlockState(other);
            if (!state.getCollisionShape(level, other).isEmpty() && state.getCollisionShape(level, other).move(other).toAabbs().stream().anyMatch(box -> box.inflate(1e-6).contains(p))) return false;
        }
        return true;
    }

    public static Vec3 project(AABB box, Vec3 hit, Vec3 direction) {
        double dx = (hit.x - box.getCenter().x) / Math.max(0.01, box.getXsize() * 0.5);
        double dz = (hit.z - box.getCenter().z) / Math.max(0.01, box.getZsize() * 0.5);
        double dy = (hit.y - box.getCenter().y) / Math.max(0.01, box.getYsize() * 0.5);
        double x = Math.abs(dx), z = Math.abs(dz), y = Math.abs(dy);
        if (Math.max(Math.max(x, z), y) >= 0.90) return hit;
        if (direction != null && direction.lengthSqr() > 1e-8) {
            double reach = Math.max(1, Math.max(box.getXsize(), Math.max(box.getYsize(), box.getZsize())) + 1);
            var along = box.clip(hit.subtract(direction.scale(reach)), hit.add(direction.scale(reach)));
            if (along.isPresent()) return along.get();
        }
        if (x >= z && x >= y) return new Vec3(dx >= 0 ? box.maxX : box.minX, hit.y, hit.z);
        if (z >= y) return new Vec3(hit.x, hit.y, dz >= 0 ? box.maxZ : box.minZ);
        return new Vec3(hit.x, dy >= 0 ? box.maxY : box.minY, hit.z);
    }
}
