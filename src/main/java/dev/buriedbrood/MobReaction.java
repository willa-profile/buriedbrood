package dev.buriedbrood;

/** Pure, bounded reaction curves. Variant choice and cooldowns are server-owned. */
public final class MobReaction {
    private MobReaction() {}

    public record Sample(float body, float head, float arm, float leg, float twist, float reach, float shake) {}
    public static final Sample NONE = new Sample(0, 0, 0, 0, 0, 0, 0);

    public static int variant(long seed, int random) { return Math.floorMod(random + (int) (seed ^ (seed >>> 32)), 4); }
    public static int duration(int variant) { return 22 + Math.floorMod(variant, 3) * 4; }

    public static Sample sample(ExtractionProfile.Target target, int variant, float elapsed, int duration, float locationX, float locationY) {
        float t = ImpactPhysics.clamp(elapsed / Math.max(1, duration), 0, 1);
        if (t <= 0 || t >= 1) return NONE;
        float envelope = ExtractionAnimation.smooth(t / .18f) * (1 - ExtractionAnimation.smooth((t - .65f) / .35f));
        float pulse = (float) Math.sin(t * Math.PI * (variant % 2 == 0 ? 3 : 4));
        float side = Math.abs(locationX) < .08f ? (variant % 2 == 0 ? 1 : -1) : (float) Math.signum(locationX);
        float upper = locationY > .62f ? 1 : .55f;
        float body = 0, head = 0, arm = 0, leg = 0, twist = 0, reach = 0, shake = 0;
        if (target == ExtractionProfile.Target.TURTLE) {
            body = pulse * .07f * envelope; head = -side * .24f * envelope; arm = .42f * envelope * (variant % 2 == 0 ? 1 : .65f) * (.80f + .20f * upper); leg = .28f * envelope; twist = side * .10f * envelope; reach = .60f * envelope * (.75f + .25f * upper); shake = pulse * .08f * envelope;
        } else if (target == ExtractionProfile.Target.HUMANOID) {
            body = -pulse * .08f * envelope; head = side * .22f * envelope; arm = (.68f + .12f * upper) * envelope; leg = .10f * envelope; twist = side * .13f * envelope; reach = .75f * envelope; shake = pulse * .05f * envelope;
        } else if (target == ExtractionProfile.Target.QUADRUPED) {
            body = pulse * .10f * envelope; head = side * .18f * envelope; arm = .18f * envelope; leg = .28f * envelope; twist = side * .09f * envelope; reach = .18f * envelope; shake = pulse * .10f * envelope;
        } else if (target == ExtractionProfile.Target.SMALL) {
            body = pulse * .13f * envelope; head = -side * .18f * envelope; leg = .22f * envelope; twist = side * .12f * envelope; shake = pulse * .12f * envelope;
        } else if (target == ExtractionProfile.Target.LARGE) {
            body = pulse * .045f * envelope; head = side * .12f * envelope; arm = .26f * envelope; leg = .12f * envelope; twist = side * .06f * envelope; reach = .30f * envelope; shake = pulse * .045f * envelope;
        } else {
            body = pulse * .07f * envelope; head = side * .12f * envelope; twist = side * .08f * envelope; shake = pulse * .07f * envelope;
        }
        if (variant == 2) { twist *= -1; head *= -.75f; }
        if (variant == 3) { arm *= .65f; body *= 1.2f; shake *= 1.3f; }
        return new Sample(body, head, arm, leg, twist, reach, shake);
    }
}
