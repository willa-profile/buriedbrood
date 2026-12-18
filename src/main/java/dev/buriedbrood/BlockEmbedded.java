package dev.buriedbrood;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** Persistent, non-entity item. Position is relative to the block; direction points into it. */
public record BlockEmbedded(long id, BlockPos pos, ItemStack stack, Vec3 point, Vec3 direction, Direction face, double depth, int material, long created, int progress, int required, long last) {
    public static final Codec<BlockEmbedded> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.fieldOf("id").forGetter(BlockEmbedded::id), BlockPos.CODEC.fieldOf("pos").forGetter(BlockEmbedded::pos),
            ItemStack.CODEC.fieldOf("stack").forGetter(BlockEmbedded::stack), Vec3.CODEC.fieldOf("point").forGetter(BlockEmbedded::point),
            Vec3.CODEC.fieldOf("direction").forGetter(BlockEmbedded::direction), Direction.CODEC.fieldOf("face").forGetter(BlockEmbedded::face),
            Codec.DOUBLE.fieldOf("depth").forGetter(BlockEmbedded::depth), Codec.INT.fieldOf("material").forGetter(BlockEmbedded::material),
            Codec.LONG.optionalFieldOf("created", 0L).forGetter(e -> 0L), Codec.INT.optionalFieldOf("progress", 0).forGetter(BlockEmbedded::progress),
            Codec.INT.optionalFieldOf("required", 1).forGetter(BlockEmbedded::required), Codec.LONG.optionalFieldOf("last", Long.MIN_VALUE).forGetter(BlockEmbedded::last)).apply(i, BlockEmbedded::new));

    public BlockEmbedded { pos = pos.immutable(); stack = stack.copyWithCount(1); }
    public BlockEmbedded(long id, BlockPos pos, ItemStack stack, Vec3 point, Vec3 direction, Direction face, double depth, int material, long created) { this(id, pos, stack, point, direction, face, depth, material, created, 0, 1, Long.MIN_VALUE); }
    @Override public ItemStack stack() { return stack.copy(); }
    public ItemStack stackView() { return stack; }
    public Vec3 worldPoint() { return Vec3.atLowerCornerOf(pos).add(point); }
    public boolean valid() { return id >= 0 && !stack.isEmpty() && point.isFinite() && direction.isFinite() && direction.lengthSqr() > 1e-8 && depth > 0 && depth <= 1 && required >= 1 && progress >= 0 && progress < required && material >= 0 && material <= 4; }
    public double difficulty() { return ExtractionProfile.blockDifficulty(material, depth); }
    public BlockEmbedded withProgress(int value, long now) { return new BlockEmbedded(id, pos, stack, point, direction, face, depth, material, created, value, required, now); }
    public BlockEmbedded withLast(long now) { return withProgress(progress, now); }

    public void encode(RegistryFriendlyByteBuf b) {
        b.writeVarLong(id); b.writeBlockPos(pos); ItemStack.OPTIONAL_STREAM_CODEC.encode(b, stack); Vec3.STREAM_CODEC.encode(b, point); Vec3.STREAM_CODEC.encode(b, direction); Direction.STREAM_CODEC.encode(b, face); b.writeDouble(depth); b.writeVarInt(material); b.writeVarLong(created); b.writeVarInt(progress); b.writeVarInt(required); b.writeVarLong(last);
    }

    public static BlockEmbedded decode(RegistryFriendlyByteBuf b) {
        long id = b.readVarLong(); var pos = b.readBlockPos(); var stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(b); var point = Vec3.STREAM_CODEC.decode(b); var direction = Vec3.STREAM_CODEC.decode(b); var face = Direction.STREAM_CODEC.decode(b); double depth = b.readDouble(); int material = b.readVarInt(); long created = b.readVarLong();
        int progress = b.readVarInt(); int required = b.readVarInt(); long last = b.readVarLong();
        var value = new BlockEmbedded(id, pos, stack, point, direction, face, depth, material, created, progress, required, last);
        if (!value.valid()) throw new IllegalArgumentException("Invalid block embedded item");
        return value;
    }
}
