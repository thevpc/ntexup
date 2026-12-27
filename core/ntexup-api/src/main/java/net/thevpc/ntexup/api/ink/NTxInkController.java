package net.thevpc.ntexup.api.ink;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Turns pointer input, already mapped to slide fractions by {@link NTxInkView}, into edits of one slide's marks.
 * No window toolkit is involved: the Swing overlay only forwards events and paints {@link #preview()}.
 *
 * <p>Tools: marker and pen (freehand, simplified when the button is released), line (shift snaps to 0, 45 and 90
 * degrees), curve (a line whose middle can be dragged into a quadratic curve), eraser (drag across marks to remove
 * them, one undo step) and move (drag a mark, or the control point of a curve).
 */
public final class NTxInkController {
    public enum Tool {MARKER, PEN, LINE, CURVE, ERASER, MOVE}

    /** Distance, in fractions of the slide height, within which the pointer grabs a mark. */
    public static final double GRAB = 0.015;
    private static final double MIN_STEP = 0.0015;
    private static final double SIMPLIFY = 0.0012;

    private final NTxInkSession session;
    private NTxInkPage page;
    private double aspect = 16.0 / 9;
    private Tool tool = Tool.PEN;
    private int argb = 0xFFD62828;
    private double width = 0.004;

    // gesture state
    private NTxInkStroke preview;
    private List<Double> trail;
    private double startX, startY;
    private NTxInkStroke dragged;
    private int draggedPoint = -1;
    private List<NTxInkStroke> before;
    private Set<String> erased;

    public NTxInkController(NTxInkSession session) {
        this.session = session;
    }

    /** Switches to another slide: the marks of the slide being shown are the ones edited. */
    public void showSlide(int slideNumber, double aspect, String title) {
        cancel();
        this.page = session.page(slideNumber);
        this.aspect = aspect > 0 ? aspect : this.aspect;
        session.setTitle(slideNumber, title);
    }

    public NTxInkPage page() {
        return page;
    }

    public Tool tool() {
        return tool;
    }

    public void setTool(Tool tool) {
        cancel();
        this.tool = tool;
    }

    public void setColor(int argb) {
        this.argb = argb;
    }

    public int color() {
        return argb;
    }

    public void setWidth(double width) {
        this.width = Math.max(0.001, Math.min(0.03, width));
    }

    public double width() {
        return width;
    }

    /** The mark being drawn, for the overlay to paint above the committed ones; null when no gesture runs. */
    public NTxInkStroke preview() {
        return preview;
    }

    public boolean isDrawing() {
        return preview != null || dragged != null || erased != null;
    }

    public void press(double x, double y) {
        if (page == null) {
            return;
        }
        startX = x;
        startY = y;
        switch (tool) {
            case MARKER:
            case PEN: {
                trail = new ArrayList<>(List.of(x, y));
                preview = freehand();
                break;
            }
            case LINE: {
                preview = new NTxInkStroke(session.newId(), NTxInkStroke.Kind.LINE, argb, width, new double[]{x, y, x, y});
                break;
            }
            case CURVE: {
                // a press on the control handle of an existing curve edits it; elsewhere it starts a new one
                NTxInkStroke curve = curveWithHandleNear(x, y);
                if (curve != null) {
                    beginDrag(curve, 1);
                } else {
                    preview = new NTxInkStroke(session.newId(), NTxInkStroke.Kind.CURVE, argb, width, new double[]{x, y, x, y, x, y});
                }
                break;
            }
            case ERASER: {
                erased = new LinkedHashSet<>();
                eraseAt(x, y);
                break;
            }
            case MOVE: {
                NTxInkStroke curve = curveWithHandleNear(x, y);
                if (curve != null) {
                    beginDrag(curve, 1);
                } else {
                    NTxInkStroke hit = page.hit(x, y, aspect, GRAB);
                    if (hit != null) {
                        beginDrag(hit, -1);
                    }
                }
                break;
            }
        }
    }

    private void beginDrag(NTxInkStroke stroke, int point) {
        dragged = stroke;
        draggedPoint = point;
        before = page.strokes();
    }

    private NTxInkStroke curveWithHandleNear(double x, double y) {
        List<NTxInkStroke> all = page.strokes();
        for (int i = all.size() - 1; i >= 0; i--) {
            NTxInkStroke s = all.get(i);
            if (s.kind() == NTxInkStroke.Kind.CURVE && s.pointCount() == 3
                    && Math.hypot((x - s.x(1)) * aspect, y - s.y(1)) <= GRAB * 1.6) {
                return s;
            }
        }
        return null;
    }

    private NTxInkStroke freehand() {
        double[] p = new double[trail.size()];
        for (int i = 0; i < p.length; i++) {
            p[i] = trail.get(i);
        }
        return new NTxInkStroke(preview == null ? session.newId() : preview.id(),
                tool == Tool.MARKER ? NTxInkStroke.Kind.MARKER : NTxInkStroke.Kind.PEN, argb, width, p);
    }

    public void drag(double x, double y, boolean snap) {
        if (page == null) {
            return;
        }
        if (dragged != null) {
            if (draggedPoint >= 0) {
                dragged = dragged.withPoint(draggedPoint, x, y);
            } else {
                double dx = x - startX;
                double dy = y - startY;
                dragged = dragged.moved(dx, dy);
                startX = x;
                startY = y;
            }
            page.replaceTransient(dragged);
            return;
        }
        if (erased != null) {
            eraseAt(x, y);
            return;
        }
        if (preview == null) {
            return;
        }
        switch (tool) {
            case MARKER:
            case PEN: {
                int n = trail.size();
                if (Math.hypot((x - trail.get(n - 2)) * aspect, y - trail.get(n - 1)) >= MIN_STEP) {
                    trail.add(x);
                    trail.add(y);
                    preview = freehand();
                }
                break;
            }
            case LINE: {
                double[] end = snap ? snapped(startX, startY, x, y) : new double[]{x, y};
                preview = preview.withPoints(new double[]{startX, startY, end[0], end[1]});
                break;
            }
            case CURVE: {
                preview = preview.withPoints(new double[]{startX, startY, (startX + x) / 2, (startY + y) / 2, x, y});
                break;
            }
            default:
                break;
        }
    }

    private double[] snapped(double ax, double ay, double bx, double by) {
        double dx = (bx - ax) * aspect;
        double dy = by - ay;
        double len = Math.hypot(dx, dy);
        if (len == 0) {
            return new double[]{bx, by};
        }
        double step = Math.PI / 4;
        double angle = Math.round(Math.atan2(dy, dx) / step) * step;
        return new double[]{ax + Math.cos(angle) * len / aspect, ay + Math.sin(angle) * len};
    }

    private void eraseAt(double x, double y) {
        NTxInkStroke hit = page.hit(x, y, aspect, GRAB);
        if (hit != null) {
            erased.add(hit.id());
        }
    }

    public void release() {
        if (page == null) {
            return;
        }
        if (dragged != null) {
            // one undo step for the whole drag
            page.commit(before);
            dragged = null;
            draggedPoint = -1;
            before = null;
            return;
        }
        if (erased != null) {
            page.removeAll(erased);
            erased = null;
            return;
        }
        if (preview == null) {
            return;
        }
        NTxInkStroke done = preview;
        preview = null;
        if (tool == Tool.MARKER || tool == Tool.PEN) {
            done = done.withPoints(simplify(done.points()));
            trail = null;
        } else if (Math.hypot((done.x(done.pointCount() - 1) - done.x(0)) * aspect, done.y(done.pointCount() - 1) - done.y(0)) < MIN_STEP) {
            return; // a click without a drag draws no line
        }
        page.add(done);
    }

    /** Drops the gesture in progress (a slide change, a tool change, Escape). */
    public void cancel() {
        if (dragged != null && before != null) {
            // put the mark back where it was before the drag
            for (NTxInkStroke s : before) {
                if (s.id().equals(dragged.id()) && page != null) {
                    page.replaceTransient(s);
                }
            }
        }
        preview = null;
        trail = null;
        dragged = null;
        draggedPoint = -1;
        before = null;
        erased = null;
    }

    /** Ramer-Douglas-Peucker on the sampled points. */
    private double[] simplify(double[] pts) {
        int n = pts.length / 2;
        if (n <= 2) {
            return pts;
        }
        boolean[] keep = new boolean[n];
        keep[0] = true;
        keep[n - 1] = true;
        rdp(pts, 0, n - 1, keep);
        List<Double> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            if (keep[i]) {
                out.add(pts[2 * i]);
                out.add(pts[2 * i + 1]);
            }
        }
        double[] r = new double[out.size()];
        for (int i = 0; i < r.length; i++) {
            r[i] = out.get(i);
        }
        return r;
    }

    private void rdp(double[] p, int a, int b, boolean[] keep) {
        double max = 0;
        int index = -1;
        for (int i = a + 1; i < b; i++) {
            double d = distance(p[2 * i] * aspect, p[2 * i + 1], p[2 * a] * aspect, p[2 * a + 1], p[2 * b] * aspect, p[2 * b + 1]);
            if (d > max) {
                max = d;
                index = i;
            }
        }
        if (index >= 0 && max > SIMPLIFY) {
            keep[index] = true;
            rdp(p, a, index, keep);
            rdp(p, index, b, keep);
        }
    }

    private static double distance(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax;
        double dy = by - ay;
        double len2 = dx * dx + dy * dy;
        if (len2 == 0) {
            return Math.hypot(px - ax, py - ay);
        }
        double t = Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / len2));
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }
}
