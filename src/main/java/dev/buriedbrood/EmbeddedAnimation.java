package dev.buriedbrood;

import net.minecraft.world.phys.Vec3;

public final class EmbeddedAnimation {
    private EmbeddedAnimation() {}
    public record Sample(Vec3 point, float wobble, float tilt) {}

    public static final class Mutable { public float x,y,z,wobble,tilt; }

    public static void sample(EmbeddedPlacement placement, EmbeddedImpact impact, float elapsed, Mutable out) {
        if (impact == null || elapsed >= impact.duration()) { out.x=(float)placement.point().x; out.y=(float)placement.point().y; out.z=(float)placement.point().z; out.wobble=0; out.tilt=0; return; }
        float t=clamp(elapsed/impact.duration(),0,1); float travel=smoothstep(clamp(t/.55f,0,1)); float after=clamp((t-.48f)/.52f,0,1); float envelope=(float)(Math.sin(Math.PI*after)*Math.sin(Math.PI*after)*Math.exp(-2.2*after)); float wave=(float)Math.sin(after*Math.PI*2.5); boolean melee=placement.kind()==EmbeddedPlacement.Kind.MELEE; out.wobble=(melee?.055f:.028f)*wave*envelope; out.tilt=(melee?.30f:.09f)*(1-travel)+(melee?.11f:.055f)*wave*envelope; float penetration=(melee?.075f:.055f)*envelope; out.x=(float)(impact.origin().x+(placement.point().x-impact.origin().x)*travel+placement.direction().x*penetration); out.y=(float)(impact.origin().y+(placement.point().y-impact.origin().y)*travel+placement.direction().y*penetration); out.z=(float)(impact.origin().z+(placement.point().z-impact.origin().z)*travel+placement.direction().z*penetration);
    }

    public static Sample sample(EmbeddedPlacement placement, EmbeddedImpact impact, float elapsed) {
        if (impact == null || elapsed >= impact.duration()) return new Sample(placement.point(), 0, 0);
        float t = clamp(elapsed / impact.duration(), 0, 1);
        float travel = smoothstep(clamp(t / 0.55f, 0, 1));
        float after = clamp((t - 0.48f) / 0.52f, 0, 1);
        float envelope = (float) (Math.sin(Math.PI * after) * Math.sin(Math.PI * after) * Math.exp(-2.2 * after));
        float wave = (float) Math.sin(after * Math.PI * 2.5);
        boolean melee = placement.kind() == EmbeddedPlacement.Kind.MELEE;
        float wobble = (melee ? 0.055f : 0.028f) * wave * envelope;
        float tilt = (melee ? 0.30f : 0.09f) * (1 - travel) + (melee ? 0.11f : 0.055f) * wave * envelope;
        float penetration = (melee ? 0.075f : 0.055f) * envelope;
        Vec3 point = impact.origin().lerp(placement.point(), travel).add(placement.direction().scale(penetration));
        return new Sample(point, wobble, tilt);
    }

    public static float elapsed(long start, long current, float partial) { return Math.max(0, current - start + clamp(partial, 0, 1)); }
    public static float smoothstep(float t) { t = clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    private static float clamp(float value, float min, float max) { return Math.max(min, Math.min(max, value)); }
}
