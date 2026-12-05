package cn.bijian.assistant;

/** First-version size filter, used ONLY by the app's own test canvas. */
public final class TouchFilter {
    public enum Decision { ACCEPT, REJECT, UNKNOWN }
    private TouchFilter() {}
    public static Decision decide(float majorDp, int threshold, int strength,
                                  boolean stylus, boolean enabled) {
        if (!enabled || stylus) return Decision.ACCEPT;
        if (!Float.isFinite(majorDp) || majorDp <= 0) return Decision.UNKNOWN;
        float factor = strength == 0 ? 1.2f : strength == 2 ? 0.8f : 1f;
        return majorDp > threshold * factor ? Decision.REJECT : Decision.ACCEPT;
    }
}