package dev.buriedbrood;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

public final class ClientState {
    private static final Map<LivingEntity, View> VIEWS = new WeakHashMap<>();
    private static final Map<LivingEntityRenderState, WeakReference<LivingEntity>> BOUND = new WeakHashMap<>();
    private static final Map<LivingEntity, WeakReference<LivingEntityRenderState>> STATES = new WeakHashMap<>();
    private static final Map<LivingEntityRenderState, Matrix4f> BEFORE_SCALE = new WeakHashMap<>();
    private static final Map<LivingEntityRenderState, Matrix4f> MODEL_SCALES = new WeakHashMap<>();
    private static final Map<Integer, Long> HIDDEN_PROJECTILES = new HashMap<>();
    private static Object levelIdentity;

    private static final class View {
        long sequence = Long.MIN_VALUE;
        int stage;
        int progress;
        final Map<Long, EmbeddedSync.Entry> entries = new LinkedHashMap<>();
        List<EmbeddedSync.Entry> snapshot = List.of();
        final Map<Long, EmbeddedImpact> animations = new HashMap<>();
    }

    private ClientState() {}

    private static void level(Object level) {
        if (levelIdentity != level) {
            clear(); levelIdentity = level;
        }
    }

    public static void bind(LivingEntityRenderState state, LivingEntity entity) { BOUND.put(state, new WeakReference<>(entity)); STATES.put(entity, new WeakReference<>(state)); }
    public static LivingEntityRenderState state(LivingEntity entity) { var reference=STATES.get(entity); return reference==null?null:reference.get(); }

    public static void beforeScale(LivingEntityRenderState state, Matrix4fc pose) { BEFORE_SCALE.put(state, new Matrix4f(pose)); }

    public static void afterScale(LivingEntityRenderState state, Matrix4fc pose) {
        var before = BEFORE_SCALE.remove(state);
        if (before == null) return;
        var delta = new Matrix4f(before).invert().mul(pose);
        if (Math.abs(delta.determinant()) > 1.0E-8f) MODEL_SCALES.put(state, delta.invert());
    }

    public static Matrix4f modelScale(LivingEntityRenderState state) { return MODEL_SCALES.get(state); }

    public static void apply(EmbeddedSync.Packet packet) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        level(level);
        if (!(level.getEntity(packet.entity()) instanceof LivingEntity entity)) return;
        var view = VIEWS.computeIfAbsent(entity, ignored -> new View());
        if (packet.sequence() <= view.sequence) return;
        view.sequence = packet.sequence(); view.stage = packet.stage(); view.progress = packet.progress();
        view.entries.clear();
        for (var entry : packet.entries()) if (!entry.stack().isEmpty()) view.entries.put(entry.id(), entry);
        view.snapshot = List.copyOf(view.entries.values());
        view.animations.keySet().retainAll(view.entries.keySet());
        if (packet.impact() != null && view.entries.containsKey(packet.impact().itemId())) {
            var impact = packet.impact();
            long now = level.getGameTime();
            if (impact.startTick() != now) impact = impact.started(now);
            view.animations.putIfAbsent(impact.itemId(), impact);
            if (impact.projectile() >= 0) HIDDEN_PROJECTILES.put(impact.projectile(), now + 40);
        }
    }

    public static List<EmbeddedSync.Entry> entries(LivingEntity entity) {
        if (entity == null || entity.isRemoved() || !entity.isAlive() || entity.isDeadOrDying()) { if (entity != null) remove(entity); return List.of(); }
        var view = VIEWS.get(entity);
        return view == null ? List.of() : view.snapshot;
    }

    public static EmbeddedSync.Entry entry(LivingEntity entity, long id) { if(entity==null || entity.isRemoved() || !entity.isAlive() || entity.isDeadOrDying())return null; var view=VIEWS.get(entity); return view==null?null:view.entries.get(id); }

    public static EmbeddedImpact animation(LivingEntity entity, long id) {
        var view = VIEWS.get(entity);
        if (view == null) return null;
        var impact = view.animations.get(id);
        if (impact == null) return null;
        var level = Minecraft.getInstance().level;
        if (level == null || level.getGameTime() - impact.startTick() >= impact.duration()) { view.animations.remove(id); return null; }
        return impact;
    }

    public static float elapsed(LivingEntity entity, EmbeddedImpact impact, LivingEntityRenderState state) {
        var level = Minecraft.getInstance().level;
        if (level == null) return impact.duration();
        float partial = state.ageInTicks - entity.tickCount;
        return EmbeddedAnimation.elapsed(impact.startTick(), level.getGameTime(), partial);
    }

    public static boolean hiddenProjectile(int id) {
        var level = Minecraft.getInstance().level;
        if (level == null) return false;
        level(level);
        Long until = HIDDEN_PROJECTILES.get(id);
        if (until == null) return false;
        if (level.getGameTime() >= until) { HIDDEN_PROJECTILES.remove(id); return false; }
        return true;
    }

    public static void remove(LivingEntity entity) { VIEWS.remove(entity); STATES.remove(entity); }
    public static void removeProjectile(int id) { HIDDEN_PROJECTILES.remove(id); }
    public static void clear() { VIEWS.clear(); BOUND.clear(); STATES.clear(); BEFORE_SCALE.clear(); MODEL_SCALES.clear(); HIDDEN_PROJECTILES.clear(); levelIdentity = null; }

    public static LivingEntity find(LivingEntityRenderState state) {
        var level = Minecraft.getInstance().level;
        if (level == null || state.entityType == null) return null;
        level(level);
        var bound = BOUND.get(state);
        if (bound != null && bound.get() != null) return bound.get();
        double x = state.x, y = state.y, z = state.z;
        var nearby = level.getEntities((Entity) null, new AABB(x - 0.75, y - 0.75, z - 0.75, x + 0.75, y + 0.75, z + 0.75), e -> e instanceof LivingEntity && e.getType() == state.entityType && VIEWS.containsKey(e));
        float partial = state.ageInTicks - (int) state.ageInTicks;
        LivingEntity best = null; double bestDistance = Double.MAX_VALUE;
        for (var entity : nearby) {
            double d = entity.getPosition(partial).distanceToSqr(x, y, z);
            if (d < bestDistance) { best = (LivingEntity) entity; bestDistance = d; }
        }
        return bestDistance < 0.04 ? best : null;
    }
}
