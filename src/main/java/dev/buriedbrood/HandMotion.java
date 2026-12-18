package dev.buriedbrood;

/** Pure, deterministic hand channels shared by first and third person. */
public final class HandMotion {
    private HandMotion() {}

    public static float reach(ExtractionAnimation.Sample sample) { return sample.reach() * (1 - sample.retreat()); }
    public static float closure(ExtractionAnimation.Sample sample, boolean main) {
        float grip = sample.grip() * (main ? 1 : sample.support()) * (1 - sample.retreat());
        return ImpactPhysics.clamp(grip, 0, 1);
    }
    public static float spread(ExtractionAnimation.Sample sample, GripProfile.Profile profile, boolean main) {
        float grip = closure(sample, main);
        return ImpactPhysics.clamp(profile.spread() * (1 - grip) + sample.slip() * .20f + sample.anticipation() * .07f, 0, .42f);
    }
    public static float thumb(ExtractionAnimation.Sample sample, GripProfile.Profile profile, boolean main) {
        float grip = closure(sample, main);
        return ImpactPhysics.clamp(profile.thumb() * (.24f + .76f * grip) + sample.slip() * .15f, 0, 1.1f);
    }
    public static float squeeze(ExtractionAnimation.Sample sample, GripProfile.Profile profile, boolean main, double resistance) {
        float grip = closure(sample, main);
        return ImpactPhysics.clamp(grip * profile.curl() * (.82f + .18f * (float) resistance) + sample.tension() * .08f * grip - sample.slip() * .18f, 0, 1.15f);
    }
    public static float release(ExtractionAnimation.Sample sample) { return ImpactPhysics.clamp(sample.retreat() + sample.slip() * .25f, 0, 1); }
    public static float micro(ExtractionAnimation.Sample sample, boolean main) { return sample.micro() * (main ? 1 : -.72f) + sample.shake() * .20f; }
    public static float support(ExtractionAnimation.Sample sample, boolean main) { return main ? 1 : sample.support(); }
}
