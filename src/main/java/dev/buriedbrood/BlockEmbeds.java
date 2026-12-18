package dev.buriedbrood;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

public final class BlockEmbeds extends SavedData {
    private static final Codec<BlockEmbeds> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.LONG.optionalFieldOf("next", 0L).forGetter(d -> d.next), BlockEmbedded.CODEC.listOf().optionalFieldOf("items", List.of()).forGetter(d -> new ArrayList<>(d.entries.values()))).apply(i, BlockEmbeds::new));
    public static final SavedDataType<BlockEmbeds> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath(BuriedBrood.ID, "block_embeds"), BlockEmbeds::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);
    private final Map<Long, BlockEmbedded> entries = new LinkedHashMap<>();
    private final Map<Long, Map<BlockPos, List<Long>>> chunks = new LinkedHashMap<>();
    private long next;

    public BlockEmbeds() {}
    private BlockEmbeds(long next, List<BlockEmbedded> entries) { this.next = Math.max(0, next); for (var item : entries) if (item.valid() && !this.entries.containsKey(item.id())) { this.entries.put(item.id(), item); index(item); this.next = Math.max(this.next, item.id() + 1); } }
    public static BlockEmbeds get(ServerLevel level) { return level.getDataStorage().computeIfAbsent(TYPE); }

    public synchronized Optional<BlockEmbedded> add(ServerLevel level, BlockEmbedded entry) {
        if (!entry.valid() || at(entry.pos()).size() >= 8) return Optional.empty();
        var item = new BlockEmbedded(next++, entry.pos(), entry.stack(), entry.point(), entry.direction(), entry.face(), entry.depth(), entry.material(), level.getGameTime(), entry.progress(), entry.required(), entry.last());
        entries.put(item.id(), item); index(item); setDirty(); return Optional.of(item);
    }

    public synchronized List<BlockEmbedded> at(BlockPos pos) {
        var chunk = chunks.get(ChunkPos.pack(pos));
        if (chunk == null || !chunk.containsKey(pos)) return List.of();
        return chunk.get(pos).stream().map(entries::get).filter(java.util.Objects::nonNull).toList();
    }

    public synchronized List<BlockPos> positions(ChunkPos chunk) { var value = chunks.get(chunk.pack()); return value == null ? List.of() : List.copyOf(value.keySet()); }
    public synchronized Optional<BlockEmbedded> find(long id) { return Optional.ofNullable(entries.get(id)); }

    public synchronized Optional<BlockEmbedded> progress(long id, boolean advance, long now) {
        var item = entries.get(id); if (item == null) return Optional.empty();
        int progress = item.progress() + (advance ? 1 : 0);
        if (progress >= item.required()) return Optional.empty();
        var updated = item.withProgress(progress, now); entries.put(id, updated); setDirty(); return Optional.of(updated);
    }

    public synchronized void clearCooldown(long id, long expected) { var item = entries.get(id); if (item != null && item.last() == expected) { entries.put(id, item.withLast(Long.MIN_VALUE)); setDirty(); } }

    public synchronized Optional<BlockEmbedded> remove(long id) {
        var item = entries.remove(id); if (item == null) return Optional.empty();
        long key = ChunkPos.pack(item.pos()); var chunk = chunks.get(key);
        if (chunk != null) { var list = chunk.get(item.pos()); if (list != null) { list.remove(id); if (list.isEmpty()) chunk.remove(item.pos()); } if (chunk.isEmpty()) chunks.remove(key); }
        setDirty(); return Optional.of(item);
    }

    public synchronized List<BlockEmbedded> removeBlock(BlockPos pos) { var list = at(pos); for (var item : list) remove(item.id()); return list; }

    private void index(BlockEmbedded item) { chunks.computeIfAbsent(ChunkPos.pack(item.pos()), ignored -> new LinkedHashMap<>()).computeIfAbsent(item.pos(), ignored -> new ArrayList<>()).add(item.id()); }
    public synchronized java.util.Set<BlockPos> positions() { return entries.values().stream().map(BlockEmbedded::pos).collect(java.util.stream.Collectors.toSet()); }
    public synchronized int size() { return entries.size(); }
    public static Codec<BlockEmbeds> codec() { return CODEC; }
}
