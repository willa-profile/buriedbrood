package dev.buriedbrood;

/** Deterministic, frame-independent motion curves; no entity or item mutation. */
public final class ExtractionAnimation {
    private ExtractionAnimation() {}

    public enum Action { LIGHT, BRACE, DEEP, REGRIP, SLIP, SUCCESS, SUCCESS_DEEP }

    public record Context(ExtractionProfile.Weapon weapon, ExtractionProfile.Target target, ExtractionProfile.Material material,
                          double depth, double resistance, int progress, int required, int previous, int attempt,
                          boolean twoHanded, boolean brace, boolean finishing, Action action) {
        public static Context simple(double depth, double resistance) { return new Context(ExtractionProfile.Weapon.SWORD, ExtractionProfile.Target.OTHER, ExtractionProfile.Material.FLESH, depth, resistance, 1, 1, 0, 1, false, false, true, depth >= .58 ? Action.SUCCESS_DEEP : Action.LIGHT); }
    }

    /** Mutable only through the explicit output overload; snapshots are copied at packet transitions. */
    public static final class Sample {
        private float reach, grip, pull, retreat, shake, support, lean, torso, shoulder, elbow, wrist, weight, foot, separation, slip, recovery, progress, anticipation, tension, micro;
        public Sample(float reach, float grip, float pull, float retreat, float shake, float support, float lean, float torso, float shoulder, float elbow, float wrist, float weight, float foot, float separation, float slip, float recovery, float progress, float anticipation) { this(reach, grip, pull, retreat, shake, support, lean, torso, shoulder, elbow, wrist, weight, foot, separation, slip, recovery, progress, anticipation, 0, 0); }
        public Sample(float reach, float grip, float pull, float retreat, float shake, float support, float lean, float torso, float shoulder, float elbow, float wrist, float weight, float foot, float separation, float slip, float recovery, float progress, float anticipation, float tension, float micro) { set(reach, grip, pull, retreat, shake, support, lean, torso, shoulder, elbow, wrist, weight, foot, separation, slip, recovery, progress, anticipation, tension, micro); }
        public float reach() { return reach; } public float grip() { return grip; } public float pull() { return pull; } public float retreat() { return retreat; } public float shake() { return shake; } public float support() { return support; } public float lean() { return lean; } public float torso() { return torso; } public float shoulder() { return shoulder; } public float elbow() { return elbow; } public float wrist() { return wrist; } public float weight() { return weight; } public float foot() { return foot; } public float separation() { return separation; } public float slip() { return slip; } public float recovery() { return recovery; } public float progress() { return progress; } public float anticipation() { return anticipation; } public float tension() { return tension; } public float micro() { return micro; }
        public Sample copy() { return new Sample(reach, grip, pull, retreat, shake, support, lean, torso, shoulder, elbow, wrist, weight, foot, separation, slip, recovery, progress, anticipation, tension, micro); }
        public void setProgress(float value) { progress = value; }
        public void set(Sample other) { set(other.reach, other.grip, other.pull, other.retreat, other.shake, other.support, other.lean, other.torso, other.shoulder, other.elbow, other.wrist, other.weight, other.foot, other.separation, other.slip, other.recovery, other.progress, other.anticipation, other.tension, other.micro); }
        public void set(float reach, float grip, float pull, float retreat, float shake, float support, float lean, float torso, float shoulder, float elbow, float wrist, float weight, float foot, float separation, float slip, float recovery, float progress, float anticipation, float tension, float micro) { this.reach=reach; this.grip=grip; this.pull=pull; this.retreat=retreat; this.shake=shake; this.support=support; this.lean=lean; this.torso=torso; this.shoulder=shoulder; this.elbow=elbow; this.wrist=wrist; this.weight=weight; this.foot=foot; this.separation=separation; this.slip=slip; this.recovery=recovery; this.progress=progress; this.anticipation=anticipation; this.tension=tension; this.micro=micro; }
        @Override public boolean equals(Object other) { if (this == other) return true; if (!(other instanceof Sample s)) return false; return Float.compare(reach,s.reach)==0 && Float.compare(grip,s.grip)==0 && Float.compare(pull,s.pull)==0 && Float.compare(retreat,s.retreat)==0 && Float.compare(shake,s.shake)==0 && Float.compare(support,s.support)==0 && Float.compare(lean,s.lean)==0 && Float.compare(torso,s.torso)==0 && Float.compare(shoulder,s.shoulder)==0 && Float.compare(elbow,s.elbow)==0 && Float.compare(wrist,s.wrist)==0 && Float.compare(weight,s.weight)==0 && Float.compare(foot,s.foot)==0 && Float.compare(separation,s.separation)==0 && Float.compare(slip,s.slip)==0 && Float.compare(recovery,s.recovery)==0 && Float.compare(progress,s.progress)==0 && Float.compare(anticipation,s.anticipation)==0 && Float.compare(tension,s.tension)==0 && Float.compare(micro,s.micro)==0; }
        @Override public int hashCode() { int h=1; for (float f : new float[]{reach,grip,pull,retreat,shake,support,lean,torso,shoulder,elbow,wrist,weight,foot,separation,slip,recovery,progress,anticipation,tension,micro}) h=31*h+Float.hashCode(f); return h; }
        @Override public String toString() { return "Sample[reach="+reach+", grip="+grip+", pull="+pull+", retreat="+retreat+", tension="+tension+", micro="+micro+"]"; }
    }

    public static Sample sample(float elapsed, int duration, double depth, double resistance) { return sample(Context.simple(depth, resistance), elapsed, duration); }
    public static Sample sample(Context c, float elapsed, int duration) { var out = new Sample(0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0); sample(c, elapsed, duration, out); return out; }

    public static void sample(Context c, float elapsed, int duration, Sample out) {
        float t = ImpactPhysics.clamp(elapsed / Math.max(1, duration), 0, 1);
        boolean deep = c.action() == Action.BRACE || c.action() == Action.DEEP || c.action() == Action.REGRIP || c.action() == Action.SLIP || c.action() == Action.SUCCESS_DEEP;
        float reach = smooth(t / 0.22f);
        float grip = smooth((t - 0.10f) / 0.13f);
        float support = c.twoHanded() ? smooth((t - 0.12f) / 0.12f) : 0;
        float pull = resistanceCurve((t - 0.31f) / 0.49f, c.resistance());
        float retreat = smooth((t - 0.82f) / 0.18f);
        float anticipation = bell(t, .04f, .29f);
        float slip = 0, recovery = 0, regrip = 0;
        if (c.action() == Action.REGRIP) {
            regrip = bell(t, .22f, .65f);
            grip *= 1 - .30f * regrip;
        } else if (c.action() == Action.SLIP) {
            slip = bell(t, .35f, .62f);
            recovery = smooth((t - .48f) / .29f);
            grip *= 1 - .72f * slip;
            pull *= 1 - .26f * slip;
        } else if (c.action() == Action.BRACE) {
            anticipation *= 1.35f;
            reach = smooth((t - .03f) / .21f);
        } else if (c.action() == Action.SUCCESS || c.action() == Action.SUCCESS_DEEP) {
            pull = resistanceCurve((t - .27f) / .46f, c.resistance());
            retreat = smooth((t - .69f) / .31f);
        }
        if (c.finishing() && c.progress() < c.required()) retreat = 0;
        float tension = smooth((t - .23f) / .12f) * (1 - retreat) * (1 - .65f * slip);
        float effort = (deep ? .75f : .30f) + (float) c.resistance() * .30f;
        float envelope = bell(t, .29f, .83f);
        float shake = (float) Math.sin((t - .29f) * (deep ? 66 : 48)) * envelope * (.004f + (float) c.depth() * .011f + (float) c.resistance() * .006f);
        if (c.action() == Action.SLIP) shake += slip * (float) Math.sin(t * 92) * .010f;
        float lean = (anticipation * .06f - pull * effort * .19f) * (1 - retreat * .80f);
        float torso = lean * (deep ? 1.10f : .55f);
        float shoulder = (c.twoHanded() ? .10f : .035f) * grip + (float) c.resistance() * .05f * pull;
        float elbow = (deep ? .34f : .17f) * reach * (1 - retreat) + regrip * .16f - slip * .20f;
        float wrist = (float) Math.sin(t * Math.PI) * .07f + grip * .10f + regrip * .18f - slip * .22f;
        float weight = (deep ? .15f : .035f) * pull * (1 - retreat);
        float foot = c.brace() ? smooth((t - .10f) / .22f) * (1 - smooth((t - .78f) / .22f)) : 0;
        float separation = c.twoHanded() ? .07f + .08f * (1 - support) + regrip * .09f + slip * .13f : .18f;
        if (c.weapon() == ExtractionProfile.Weapon.AXE || c.weapon() == ExtractionProfile.Weapon.MACE) { elbow += .06f * grip; wrist -= .04f * grip; }
        if (c.weapon() == ExtractionProfile.Weapon.KNIFE) { wrist += .07f * grip; separation *= .75f; }
        if (c.weapon() == ExtractionProfile.Weapon.SPEAR || c.weapon() == ExtractionProfile.Weapon.TRIDENT) { shoulder += .05f * support; separation += .05f; }
        if (c.target() == ExtractionProfile.Target.TURTLE) foot *= 1.20f;
        float micro = (float) Math.sin(t * 31.0) * bell(t, .20f, .78f) * (.008f + (float) c.resistance() * .012f) + regrip * .025f - slip * .04f;
        float progress = progress(c, pull, retreat);
        out.set(reach, grip, pull, retreat, shake, support, lean, torso, shoulder, elbow, wrist, weight, foot, separation, slip, recovery, progress, anticipation, tension, micro);
    }

    public static float progress(Context c, float pull, float retreat) {
        int required = Math.max(1, c.required());
        int previous = Math.max(0, Math.min(required, c.previous()));
        int current = Math.max(previous, Math.min(required, c.progress()));
        float base = previous / (float) required;
        float delta = (current - previous) / (float) required;
        return ImpactPhysics.clamp(base + delta * ImpactPhysics.clamp(pull, 0, 1), 0, 1);
    }

    public static void blend(Sample a, Sample b, float t, Sample out) {
        float x = smooth(t);
        out.set(mix(a.reach,b.reach,x),mix(a.grip,b.grip,x),mix(a.pull,b.pull,x),mix(a.retreat,b.retreat,x),mix(a.shake,b.shake,x),mix(a.support,b.support,x),mix(a.lean,b.lean,x),mix(a.torso,b.torso,x),mix(a.shoulder,b.shoulder,x),mix(a.elbow,b.elbow,x),mix(a.wrist,b.wrist,x),mix(a.weight,b.weight,x),mix(a.foot,b.foot,x),mix(a.separation,b.separation,x),mix(a.slip,b.slip,x),mix(a.recovery,b.recovery,x),mix(a.progress,b.progress,x),mix(a.anticipation,b.anticipation,x),mix(a.tension,b.tension,x),mix(a.micro,b.micro,x));
    }
    private static float mix(float a, float b, float t) { return a + (b-a)*t; }
    public static float smooth(float t) { t = ImpactPhysics.clamp(t, 0, 1); return t * t * (3 - 2 * t); }
    public static float bell(float t, float start, float end) { if (t <= start || t >= end) return 0; return (float) Math.sin(Math.PI * (t - start) / (end - start)); }
    public static float resistanceCurve(float t, double resistance) { t = ImpactPhysics.clamp(t, 0, 1); double exponent = 1.0 + ImpactPhysics.clamp(resistance, 0, 1) * 1.25; return (float) (t < 0.15 ? 0.15 * Math.pow(t / 0.15, 2) : 0.15 + 0.85 * Math.pow((t - 0.15) / 0.85, exponent)); }
    public static float elapsed(long start, long now, float partial) { return Math.max(0, now - start + ImpactPhysics.clamp(partial, 0, 1)); }
    public static float blend(float a, float b, float t) { return a + (b - a) * smooth(t); }
}
