package dev.buriedbrood;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Silverfish;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.PacketDistributor;
import net.minecraftforge.network.SimpleChannel;

public final class EmbeddedSync {
    public static final SimpleChannel CHANNEL = ChannelBuilder.named(Identifier.fromNamespaceAndPath(BuriedBrood.ID, "embedded")).networkProtocolVersion(3).optional().simpleChannel();
    private static final AtomicLong SEQUENCE = new AtomicLong();

    public record Entry(long id, ItemStack stack, EmbeddedPlacement placement, double depth, double resistance, int progress, int required) {
        public Entry { if (id < 0 || !Double.isFinite(depth) || depth < 0 || depth > 1 || !Double.isFinite(resistance) || resistance < 0 || resistance > 1 || required < 1 || progress < 0 || progress >= required) throw new IllegalArgumentException("Invalid embedded entry"); stack = stack.copy(); }
        public Entry(long id, ItemStack stack) { this(id, stack, null, .18, .28, 0, 1); }
        public Entry(long id, ItemStack stack, EmbeddedPlacement placement) { this(id, stack, placement, .18, .28, 0, 1); }
        @Override public ItemStack stack() { return stack.copy(); }
        public ItemStack stackView() { return stack; }
    }

    public record Packet(int entity, int stage, int progress, List<Entry> entries, EmbeddedImpact impact, long sequence) {
        public Packet { entries = List.copyOf(entries); }
        public Packet(int entity, int stage, int progress, List<Entry> entries) { this(entity, stage, progress, entries, null, 0); }
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, Packet> CODEC = StreamCodec.of(EmbeddedSync::encode, EmbeddedSync::decode);

    private EmbeddedSync() {}

    public static void register() {
        CHANNEL.play().clientbound().addMain(Packet.class, CODEC, (packet, context) -> ClientState.apply(packet)).build();
    }

    public static Packet packet(LivingEntity entity, EmbeddedState state, EmbeddedImpact impact) {
        int limit = Math.max(1, Math.min(64, ModConfig.VALUES.renderedItems.get()));
        var items = state.items();
        var entries = new ArrayList<Entry>(Math.min(limit, items.size()));
        for (int i = items.size() - 1; i >= 0 && entries.size() < limit; i--) {
            var item = items.get(i);
            entries.add(new Entry(item.id(), item.copyStack(), item.placement(), item.depth(), item.resistance(), item.progress(), item.required()));
        }
        EmbeddedImpact visibleImpact = impact;
        if (visibleImpact != null) {
            long impactId = visibleImpact.itemId();
            if (entries.stream().noneMatch(entry -> entry.id() == impactId)) {
                var matching = items.stream().filter(item -> item.id() == impactId).findFirst();
                if (matching.isPresent()) {
                    var item = matching.get();
                    if (entries.size() == limit) entries.removeLast();
                    entries.addFirst(new Entry(item.id(), item.copyStack(), item.placement(), item.depth(), item.resistance(), item.progress(), item.required()));
                } else visibleImpact = null;
            }
        }
        return new Packet(entity.getId(), state.stage(), state.progress(), entries, visibleImpact, SEQUENCE.incrementAndGet());
    }

    private static void encode(RegistryFriendlyByteBuf buffer, Packet packet) {
        buffer.writeVarInt(packet.entity()); buffer.writeVarInt(packet.stage()); buffer.writeVarInt(packet.progress()); buffer.writeVarLong(packet.sequence());
        buffer.writeVarInt(packet.entries().size());
        for (var entry : packet.entries()) {
            buffer.writeVarLong(entry.id()); ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, entry.stack());
            buffer.writeBoolean(entry.placement() != null);
            if (entry.placement() != null) entry.placement().encode(buffer);
            buffer.writeDouble(entry.depth()); buffer.writeDouble(entry.resistance()); buffer.writeVarInt(entry.progress()); buffer.writeVarInt(entry.required());
        }
        buffer.writeBoolean(packet.impact() != null);
        if (packet.impact() != null) packet.impact().encode(buffer);
    }

    private static Packet decode(RegistryFriendlyByteBuf buffer) {
        int entity = buffer.readVarInt(), stage = buffer.readVarInt(), progress = buffer.readVarInt();
        long sequence = buffer.readVarLong();
        int count = buffer.readVarInt();
        if (stage < 1 || stage > 4 || progress < 0 || count < 0 || count > 64) throw new IllegalArgumentException("Invalid embedded state packet");
        var entries = new ArrayList<Entry>(count);
        for (int i = 0; i < count; i++) {
            long id = buffer.readVarLong();
            var stack = ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer);
            var placement = buffer.readBoolean() ? EmbeddedPlacement.decode(buffer) : null;
            double depth = buffer.readDouble(), resistance = buffer.readDouble(); int itemProgress = buffer.readVarInt(), required = buffer.readVarInt();
            if (!Double.isFinite(depth) || depth < 0 || depth > 1 || !Double.isFinite(resistance) || resistance < 0 || resistance > 1 || required < 1 || itemProgress < 0 || itemProgress >= required) throw new IllegalArgumentException("Invalid embedded extraction data");
            entries.add(new Entry(id, stack, placement, depth, resistance, itemProgress, required));
        }
        var impact = buffer.readBoolean() ? EmbeddedImpact.decode(buffer) : null;
        if (impact != null && entries.stream().noneMatch(entry -> entry.id() == impact.itemId())) throw new IllegalArgumentException("Impact without its embedded entry");
        return new Packet(entity, stage, progress, entries, impact, sequence);
    }

    public static void send(LivingEntity entity, EmbeddedState state) { send(entity, state, null); }

    public static void send(LivingEntity entity, EmbeddedState state, EmbeddedImpact impact) {
        if (entity.level().isClientSide()) return;
        var packet = packet(entity, state, impact);
        CHANNEL.send(packet, PacketDistributor.TRACKING_ENTITY.with(entity));
    }

    public static void sendTo(LivingEntity entity, net.minecraft.server.level.ServerPlayer player) {
        if (player.connection == null) return;
        var state = EmbeddedState.read(entity);
        if (state.items().isEmpty() && !(entity instanceof Silverfish)) return;
        CHANNEL.send(packet(entity, state, null), PacketDistributor.PLAYER.with(player));
    }
}
