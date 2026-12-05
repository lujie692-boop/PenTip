package cn.bijian.assistant;

/** Pixel geometry only; never creates a display-sized touch window. */
public final class OverlayGeometry {
    private OverlayGeometry() {}
    public static int clamp(int pos, int content, int available) {
        return Math.max(0, Math.min(pos, Math.max(0, available - content)));
    }
    public static int panelWidth(int available, float density) {
        return Math.min(Math.round(280 * density), Math.max(1, available - Math.round(24 * density)));
    }
    public static int bubbleSize(int availableWidth, int availableHeight, float density) {
        return Math.max(1, Math.min(Math.round(52 * density), Math.min(availableWidth, availableHeight)));
    }
}