package net.thevpc.ntexup.api.ink;

/**
 * Where a slide sits in a window and how a pointer position maps to the slide. The slide keeps its aspect ratio
 * inside the window (bars on the sides or above and below), and can be zoomed around a focus point. A mark is
 * stored as a fraction of the slide, so every size, zoom and pan of the window gives the same place on the slide.
 */
public final class NTxInkView {
    private final double windowW;
    private final double windowH;
    private final double aspect;
    private final double zoom;
    private final double focusX;
    private final double focusY;

    /**
     * @param windowW width of the window in pixels
     * @param windowH height of the window in pixels
     * @param aspect  slide width over slide height
     * @param zoom    1 shows the whole slide; 2 shows a quarter of it, around the focus
     * @param focusX  slide fraction kept at the middle of the window when zoomed
     * @param focusY  likewise
     */
    public NTxInkView(double windowW, double windowH, double aspect, double zoom, double focusX, double focusY) {
        this.windowW = windowW;
        this.windowH = windowH;
        this.aspect = aspect <= 0 ? 16.0 / 9 : aspect;
        this.zoom = Math.max(1, zoom);
        this.focusX = focusX;
        this.focusY = focusY;
    }

    public static NTxInkView fit(double windowW, double windowH, double aspect) {
        return new NTxInkView(windowW, windowH, aspect, 1, 0.5, 0.5);
    }

    public double aspect() {
        return aspect;
    }

    /** Pixel size of the whole slide at this zoom. */
    public double slideWidth() {
        double fitW = Math.min(windowW, windowH * aspect);
        return fitW * zoom;
    }

    public double slideHeight() {
        return slideWidth() / aspect;
    }

    private double left() {
        return zoom == 1 ? (windowW - slideWidth()) / 2 : windowW / 2 - focusX * slideWidth();
    }

    private double top() {
        return zoom == 1 ? (windowH - slideHeight()) / 2 : windowH / 2 - focusY * slideHeight();
    }

    /** Window pixel to slide fraction (may fall outside 0..1 on the bars). */
    public double[] toSlide(double px, double py) {
        return new double[]{(px - left()) / slideWidth(), (py - top()) / slideHeight()};
    }

    /** Slide fraction to window pixel. */
    public double[] toWindow(double x, double y) {
        return new double[]{left() + x * slideWidth(), top() + y * slideHeight()};
    }

    public boolean inside(double px, double py) {
        double[] s = toSlide(px, py);
        return s[0] >= 0 && s[0] <= 1 && s[1] >= 0 && s[1] <= 1;
    }
}
