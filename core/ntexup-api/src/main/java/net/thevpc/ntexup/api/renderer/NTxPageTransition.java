package net.thevpc.ntexup.api.renderer;

import java.awt.AlphaComposite;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;

/**
 * Slide transitions: how the view moves from one page to the next. A transition belongs to the page being entered
 * ({@code transition: slide-left}), is played by the view, and knows nothing about the effects inside the pages:
 * the page before is shown as it was left, the page after as its initial frame, and the incoming page's own clock
 * starts when the transition ends. Everything here is pure; the desktop view only feeds it time and paints
 * {@link #paint}.
 *
 * <p>A transition is a position {@code p} along the edge between two consecutive pages: 0 shows the earlier page,
 * 1 the later one. Going forward moves towards 1 using the later page's transition; going back moves towards 0,
 * using the same transition played in reverse. Because the position is continuous, going back while a forward
 * transition runs simply turns around from where it is.
 */
public final class NTxPageTransition {
    private NTxPageTransition() {
    }

    public enum Kind {
        NONE, FADE, SLIDE_LEFT, SLIDE_RIGHT, SLIDE_UP, SLIDE_DOWN;

        /** {@code none} when the name is missing or unknown. */
        public static Kind parse(String name) {
            if (name == null) {
                return NONE;
            }
            switch (name.strip().toLowerCase().replace('_', '-')) {
                case "fade": return FADE;
                case "slide-left": return SLIDE_LEFT;
                case "slide-right": return SLIDE_RIGHT;
                case "slide-up": return SLIDE_UP;
                case "slide-down": return SLIDE_DOWN;
                default: return NONE;
            }
        }
    }

    public static final double DEFAULT_DURATION = 0.4;

    public record Spec(Kind kind, double duration, NTxMotionTimeline.Easing easing) {
        public static final Spec NONE = new Spec(Kind.NONE, 0, NTxMotionTimeline.Easing.LINEAR);

        public Spec {
            kind = kind == null ? Kind.NONE : kind;
            duration = Math.max(0, duration);
            easing = easing == null ? NTxMotionTimeline.Easing.EASE_IN_OUT : easing;
        }

        public boolean animated() {
            return kind != Kind.NONE && duration > 0;
        }

        /** What the viewer's motion mode allows: reduced is a short fade, instant is none. */
        public Spec under(NTxReveal.Motion motion) {
            if (motion == NTxReveal.Motion.INSTANT || kind == Kind.NONE) {
                return NONE;
            }
            if (motion == NTxReveal.Motion.REDUCED) {
                return new Spec(Kind.FADE, Math.min(duration, NTxReveal.REDUCED_FADE), easing);
            }
            return this;
        }
    }

    /**
     * Where each page is drawn, as fractions of the page size, and with what opacity. {@code later} is the page
     * with the higher index.
     */
    public record Frame(double earlierX, double earlierY, double earlierAlpha,
                        double laterX, double laterY, double laterAlpha) {
    }

    private static double neg(double v) {
        return v == 0 ? 0 : -v;
    }

    /** The frame at eased position {@code p} (0 shows only the earlier page, 1 only the later one). */
    public static Frame frame(Kind kind, double p) {
        double x = Math.max(0, Math.min(1, p));
        switch (kind) {
            case FADE:
                // the later page fades in over the earlier one
                return new Frame(0, 0, 1, 0, 0, x);
            case SLIDE_LEFT:
                return new Frame(neg(x), 0, 1, 1 - x, 0, 1);
            case SLIDE_RIGHT:
                return new Frame(x, 0, 1, neg(1 - x), 0, 1);
            case SLIDE_UP:
                return new Frame(0, neg(x), 1, 0, 1 - x, 1);
            case SLIDE_DOWN:
                return new Frame(0, x, 1, 0, neg(1 - x), 1);
            default:
                return x < 1 ? new Frame(0, 0, 1, 0, 0, 0) : new Frame(0, 0, 0, 0, 0, 1);
        }
    }

    /**
     * The running transition between two consecutive pages. Not thread safe: the view drives it from one thread.
     */
    public static final class Run {
        private final int earlier;
        private final Spec spec;
        private double position;
        private double target;

        private Run(int earlier, Spec spec, double position, double target) {
            this.earlier = earlier;
            this.spec = spec;
            this.position = position;
            this.target = target;
        }

        /** Index of the earlier page of the edge; the later one is {@code earlier() + 1}. */
        public int earlier() {
            return earlier;
        }

        public Spec spec() {
            return spec;
        }

        /** Linear position along the edge, 0 to 1. */
        public double position() {
            return position;
        }

        public boolean forward() {
            return target >= 1;
        }

        public boolean done() {
            return position == target;
        }

        /** The page index the view is heading to. */
        public int destination() {
            return target >= 1 ? earlier + 1 : earlier;
        }

        /** Moves by {@code seconds} of the transition's duration towards the target. */
        public void advance(double seconds) {
            if (done()) {
                return;
            }
            double step = spec.duration() <= 0 ? 1 : Math.max(0, seconds) / spec.duration();
            position = target >= 1 ? Math.min(1, position + step) : Math.max(0, position - step);
        }

        public void finish() {
            position = target;
        }

        public Frame frame() {
            return NTxPageTransition.frame(spec.kind(), spec.easing().apply(position));
        }

        /** Whether the earlier page is still on screen (so its image is needed). */
        public boolean showsEarlier() {
            return position < 1 || target < 1;
        }
    }

    /**
     * Decides what a move from page {@code from} to page {@code to} does.
     *
     * @param running    the transition in flight, or null
     * @param enteredSpec the transition of the later page of the edge {@code min(from, to)}.. {@code max}, resolved
     *                   by the caller under the viewer's motion mode
     * @return the transition to run from now on, or null when the move is immediate; a transition that was
     * running and is not continued is finished (snapped to its end) first
     */
    public static Run navigate(Run running, int from, int to, Spec enteredSpec) {
        if (from == to) {
            return running;
        }
        boolean adjacent = Math.abs(from - to) == 1;
        int earlier = Math.min(from, to);
        if (running != null && !running.done()) {
            if (adjacent && running.earlier() == earlier) {
                // the same edge: turn around from where it is, so the motion stays continuous
                return new Run(earlier, running.spec(), running.position(), to > from ? 1 : 0);
            }
            running.finish();
        }
        if (!adjacent || enteredSpec == null || !enteredSpec.animated()) {
            return null;
        }
        boolean forward = to > from;
        return new Run(earlier, enteredSpec, forward ? 0 : 1, forward ? 1 : 0);
    }

    /** Paints a transition frame; either image may be null (not rendered yet), and is then left blank. */
    public static void paint(Graphics2D g, BufferedImage earlier, BufferedImage later, Frame f, int width, int height) {
        paintOne(g, earlier, f.earlierX(), f.earlierY(), f.earlierAlpha(), width, height);
        paintOne(g, later, f.laterX(), f.laterY(), f.laterAlpha(), width, height);
    }

    private static void paintOne(Graphics2D g, BufferedImage img, double fx, double fy, double alpha, int w, int h) {
        if (img == null || alpha <= 0) {
            return;
        }
        var old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) Math.min(1, alpha)));
        g.drawImage(img, (int) Math.round(fx * w), (int) Math.round(fy * h), w, h, null);
        g.setComposite(old);
    }
}
