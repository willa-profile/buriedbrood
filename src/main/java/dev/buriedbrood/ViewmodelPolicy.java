package dev.buriedbrood;

/** Pure first-person scope policy; ordinary item use and combat always retain vanilla hands. */
public final class ViewmodelPolicy {
    private ViewmodelPolicy() {}
    public static boolean body(boolean interaction,boolean enabled,boolean continuous,boolean using,boolean scoping,boolean swinging,boolean map,boolean passenger) {
        if(!enabled || using || scoping || swinging || map || passenger)return false;
        return interaction || continuous;
    }
    public static boolean handoff(boolean finish,boolean matchingHeldStack) { return finish && matchingHeldStack; }
}
