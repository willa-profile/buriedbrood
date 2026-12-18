package dev.buriedbrood;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

public final class PhysicsSync {
    public static final SimpleChannel CHANNEL = ChannelBuilder.named(Identifier.fromNamespaceAndPath(BuriedBrood.ID, "physics")).networkProtocolVersion(3).optional().simpleChannel();
    public enum Phase { START, PULSE, RELEASE, FINISH, CANCEL }
    public record BlockPacket(BlockPos pos, List<BlockEmbedded> entries) { public BlockPacket { pos = pos.immutable(); entries = List.copyOf(entries); } }
    public record ExtractionPacket(boolean block, BlockPos pos, int entity, long item, UUID player, ItemStack stack, Vec3 point, Vec3 direction, double depth, double resistance, int duration, long start, Phase phase, ExtractionAnimation.Context context, boolean held) {
        public ExtractionPacket { pos = pos == null ? BlockPos.ZERO : pos.immutable(); stack = stack.copy(); }
        public ExtractionPacket(boolean block, BlockPos pos, int entity, long item, UUID player, ItemStack stack, Vec3 point, Vec3 direction, double depth, double resistance, int duration, long start, Phase phase) { this(block, pos, entity, item, player, stack, point, direction, depth, resistance, duration, start, phase, ExtractionAnimation.Context.simple(depth, resistance), false); }
        public ExtractionPacket(boolean block, BlockPos pos, int entity, long item, UUID player, ItemStack stack, Vec3 point, Vec3 direction, double depth, double resistance, int duration, long start, Phase phase, ExtractionAnimation.Context context) { this(block, pos, entity, item, player, stack, point, direction, depth, resistance, duration, start, phase, context, false); }
        public ExtractionPacket withHold(boolean value, Phase newPhase) { return new ExtractionPacket(block, pos, entity, item, player, stack, point, direction, depth, resistance, duration, start, newPhase, context, value); }
        @Override public ItemStack stack() { return stack.copy(); }
    }
    public record ReactionPacket(int entity, long item, long start, int duration, int variant, ExtractionProfile.Target anatomy, float x, float y) {}
    public static final StreamCodec<RegistryFriendlyByteBuf, BlockPacket> BLOCK = StreamCodec.of(PhysicsSync::writeBlock, PhysicsSync::readBlock);
    public static final StreamCodec<RegistryFriendlyByteBuf, ExtractionPacket> EXTRACTION = StreamCodec.of(PhysicsSync::writeExtraction, PhysicsSync::readExtraction);
    public static final StreamCodec<RegistryFriendlyByteBuf, ReactionPacket> REACTION = StreamCodec.of(PhysicsSync::writeReaction, PhysicsSync::readReaction);

    private PhysicsSync() {}
    public static void register() {
        CHANNEL.play().clientbound().addMain(BlockPacket.class, BLOCK, (p, c) -> PhysicsClient.blocks(p))
                .addMain(ExtractionPacket.class, EXTRACTION, (p, c) -> PhysicsClient.extraction(p))
                .addMain(ReactionPacket.class, REACTION, (p, c) -> PhysicsClient.reaction(p)).build();
    }

    private static void writeBlock(RegistryFriendlyByteBuf b, BlockPacket p) { b.writeBlockPos(p.pos()); b.writeVarInt(p.entries().size()); for (var item : p.entries()) item.encode(b); }
    private static BlockPacket readBlock(RegistryFriendlyByteBuf b) { var pos = b.readBlockPos(); int n = b.readVarInt(); if (n < 0 || n > 8) throw new IllegalArgumentException("Invalid embedded block size"); var list = new ArrayList<BlockEmbedded>(n); for (int i = 0; i < n; i++) list.add(BlockEmbedded.decode(b)); return new BlockPacket(pos, list); }
    private static void writeExtraction(RegistryFriendlyByteBuf b, ExtractionPacket p) {
        b.writeBoolean(p.block()); b.writeBlockPos(p.pos()); b.writeVarInt(p.entity()); b.writeVarLong(p.item()); b.writeUUID(p.player()); ItemStack.OPTIONAL_STREAM_CODEC.encode(b, p.stack()); Vec3.STREAM_CODEC.encode(b, p.point()); Vec3.STREAM_CODEC.encode(b, p.direction()); b.writeDouble(p.depth()); b.writeDouble(p.resistance()); b.writeVarInt(p.duration()); b.writeVarLong(p.start()); b.writeByte(p.phase().ordinal());
        var c = p.context(); b.writeByte(c.weapon().ordinal()); b.writeByte(c.target().ordinal()); b.writeByte(c.material().ordinal()); b.writeDouble(c.depth()); b.writeDouble(c.resistance()); b.writeVarInt(c.progress()); b.writeVarInt(c.required()); b.writeVarInt(c.previous()); b.writeVarInt(c.attempt()); b.writeBoolean(c.twoHanded()); b.writeBoolean(c.brace()); b.writeBoolean(c.finishing()); b.writeByte(c.action().ordinal()); b.writeBoolean(p.held());
    }
    private static ExtractionPacket readExtraction(RegistryFriendlyByteBuf b) {
        boolean block = b.readBoolean(); var pos = b.readBlockPos(); int entity = b.readVarInt(); long item = b.readVarLong(); UUID player = b.readUUID(); var stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(b); var point = Vec3.STREAM_CODEC.decode(b); var direction = Vec3.STREAM_CODEC.decode(b); double depth = b.readDouble(); double resistance = b.readDouble(); int duration = b.readVarInt(); long start = b.readVarLong(); int phase = b.readUnsignedByte();
        int weapon = b.readUnsignedByte(), target = b.readUnsignedByte(), material = b.readUnsignedByte(); double cDepth = b.readDouble(), cResistance = b.readDouble(); int progress = b.readVarInt(), required = b.readVarInt(), previous = b.readVarInt(), attempt = b.readVarInt(); boolean two = b.readBoolean(), brace = b.readBoolean(), finishing = b.readBoolean(); int action = b.readUnsignedByte(); boolean held = b.readBoolean();
        if (duration < 1 || duration > 200 || phase >= Phase.values().length || !point.isFinite() || !direction.isFinite() || !Double.isFinite(resistance) || resistance < 0 || resistance > 1 || !Double.isFinite(depth) || depth < 0 || depth > 1 || weapon >= ExtractionProfile.Weapon.values().length || target >= ExtractionProfile.Target.values().length || material >= ExtractionProfile.Material.values().length || action >= ExtractionAnimation.Action.values().length || !Double.isFinite(cDepth) || cDepth < 0 || cDepth > 1 || !Double.isFinite(cResistance) || cResistance < 0 || cResistance > 1 || required < 1 || required > 100 || progress < 0 || progress > required || previous < 0 || previous > progress || attempt < 0 || attempt > 1000) throw new IllegalArgumentException("Invalid extraction packet");
        var context = new ExtractionAnimation.Context(ExtractionProfile.Weapon.values()[weapon], ExtractionProfile.Target.values()[target], ExtractionProfile.Material.values()[material], cDepth, cResistance, progress, required, previous, attempt, two, brace, finishing, ExtractionAnimation.Action.values()[action]);
        return new ExtractionPacket(block, pos, entity, item, player, stack, point, direction, depth, resistance, duration, start, Phase.values()[phase], context, held);
    }
    private static void writeReaction(RegistryFriendlyByteBuf b, ReactionPacket p) { b.writeVarInt(p.entity()); b.writeVarLong(p.item()); b.writeVarLong(p.start()); b.writeVarInt(p.duration()); b.writeVarInt(p.variant()); b.writeByte(p.anatomy().ordinal()); b.writeFloat(p.x()); b.writeFloat(p.y()); }
    private static ReactionPacket readReaction(RegistryFriendlyByteBuf b) { int entity=b.readVarInt(); long item=b.readVarLong(); long start=b.readVarLong(); int duration=b.readVarInt(), variant=b.readVarInt(), anatomy=b.readUnsignedByte(); float x=b.readFloat(), y=b.readFloat(); if (duration < 1 || duration > 100 || variant < 0 || variant > 3 || anatomy >= ExtractionProfile.Target.values().length || !Float.isFinite(x) || !Float.isFinite(y)) throw new IllegalArgumentException("Invalid reaction packet"); return new ReactionPacket(entity,item,start,duration,variant,ExtractionProfile.Target.values()[anatomy],x,y); }

    public static void sendBlock(ServerLevel level, BlockPos pos) { var packet = new BlockPacket(pos, BlockEmbeds.get(level).at(pos)); for (var player : level.players()) if (player.connection != null && player.distanceToSqr(Vec3.atCenterOf(pos)) <= 128 * 128) CHANNEL.send(packet, PacketDistributor.PLAYER.with(player)); }
    public static void snapshot(ServerPlayer player, BlockPos pos) { if (player.connection != null && player.level() instanceof ServerLevel level) CHANNEL.send(new BlockPacket(pos, BlockEmbeds.get(level).at(pos).stream().map(e -> new BlockEmbedded(e.id(), e.pos(), e.stack(), e.point(), e.direction(), e.face(), e.depth(), e.material(), 0, e.progress(), e.required(), e.last())).toList()), PacketDistributor.PLAYER.with(player)); }
    public static void extraction(ServerLevel level, ExtractionPacket packet) { for (var player : level.players()) if (player.connection != null && player.distanceToSqr(packet.point()) <= 128 * 128) CHANNEL.send(packet, PacketDistributor.PLAYER.with(player)); }
    public static void toPlayer(ServerPlayer player, ExtractionPacket packet) { if (player.connection != null) CHANNEL.send(packet, PacketDistributor.PLAYER.with(player)); }
    public static void reaction(LivingEntity entity, ReactionPacket packet) { if (entity.level() instanceof ServerLevel) CHANNEL.send(packet, PacketDistributor.TRACKING_ENTITY.with(entity)); }
    public static void reactionTo(ServerPlayer player, ReactionPacket packet) { if (player.connection != null) CHANNEL.send(packet, PacketDistributor.PLAYER.with(player)); }
}
