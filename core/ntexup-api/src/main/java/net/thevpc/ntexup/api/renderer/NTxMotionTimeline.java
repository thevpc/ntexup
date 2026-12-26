package net.thevpc.ntexup.api.renderer;

/**
 * The timeline of one component's effects: an enter, an emphasis and an exit, each with a click group, a delay,
 * a duration and an easing. It is a pure function of (current group, seconds since that group was activated), so
 * a frame is the same however it is reached: playing forward, stepping back, jumping to a page or replaying.
 * See {@code documentation/todo/presentation-engine/motion-timeline.md} for the specification.
 *
 * <p>Time base. Group 0 is activated when the page is shown; group n when the n-th Next action happens (gaps
 * between group numbers are skipped, see {@link NtxRevealSteps}). An effect of group g runs from its delay after
 * g is activated. Effects of earlier groups are settled, effects of later groups have not started.
 */
public final class NTxMotionTimeline {
    public enum Easing {
        LINEAR, EASE_IN, EASE_OUT, EASE_IN_OUT, STEP;

        public static Easing parse(String name) {
            if (name == null || name.isBlank()) {
                return LINEAR;
            }
            switch (name.strip().toLowerCase().replace('_', '-')) {
                case "ease-in": return EASE_IN;
                case "ease-out": return EASE_OUT;
                case "ease-in-out": return EASE_IN_OUT;
                case "step": return STEP;
                default: return LINEAR;
            }
        }

        /** Maps linear progress in [0,1] to eased progress in [0,1]; 0 maps to 0 and 1 to 1. */
        public double apply(double t) {
            double x = Math.max(0, Math.min(1, t));
            switch (this) {
                case EASE_IN: return x * x;
                case EASE_OUT: return 1 - (1 - x) * (1 - x);
                case EASE_IN_OUT: return x < 0.5 ? 2 * x * x : 1 - 2 * (1 - x) * (1 - x);
                case STEP: return x >= 1 ? 1 : 0;
                default: return x;
            }
        }
    }

    /** One effect. A group of 0 means "with the page"; seconds are never negative. */
    public record Effect(int group, double delay, double duration, Easing easing) {
        public Effect {
            group = Math.max(0, group);
            delay = Math.max(0, delay);
            duration = Math.max(0, duration);
            easing = easing == null ? Easing.LINEAR : easing;
        }

        /** Eased progress, 0 before the effect starts and 1 once it is over; a zero duration is an instant jump. */
        public double progress(int currentGroup, double elapsed) {
            if (currentGroup < group) {
                return 0;
            }
            if (currentGroup > group) {
                return 1;
            }
            double t = elapsed - delay;
            if (t < 0) {
                return 0;
            }
            if (duration <= 0 || t >= duration) {
                return 1;
            }
            return easing.apply(t / duration);
        }

        public boolean running(int currentGroup, double elapsed) {
            return currentGroup == group && elapsed >= delay && duration > 0 && elapsed < delay + duration;
        }
    }

    /**
     * What to paint. {@code enter} and {@code exit} are 0 to 1; {@code emphasis} rises from 0 to 1 and back to 0
     * (a pulse), so it is 0 at rest. The content is {@link #visible()} while it has entered and has not left.
     */
    public record Frame(double enter, double emphasis, double exit, boolean animating) {
        public boolean visible() {
            return enter > 0 && exit < 1;
        }
    }

    private final Effect enter;
    private final Effect emphasis;
    private final Effect exit;

    public NTxMotionTimeline(Effect enter, Effect emphasis, Effect exit) {
        this.enter = enter;
        this.emphasis = emphasis;
        this.exit = exit;
    }

    public static NTxMotionTimeline enterOnly(Effect enter) {
        return new NTxMotionTimeline(enter, null, null);
    }

    /** The frame while {@code currentGroup} is the active group and {@code elapsed} seconds have passed in it. */
    public Frame at(int currentGroup, double elapsed) {
        double in = enter == null ? 1 : enter.progress(currentGroup, elapsed);
        double pulse = 0;
        boolean animating = false;
        if (emphasis != null) {
            double p = emphasis.progress(currentGroup, elapsed);
            // rest (0) before, during a triangle pulse, and rest again after
            pulse = p <= 0 || p >= 1 ? 0 : 1 - Math.abs(2 * p - 1);
            animating |= emphasis.running(currentGroup, elapsed);
        }
        double out = exit == null ? 0 : exit.progress(currentGroup, elapsed);
        animating |= enter != null && enter.running(currentGroup, elapsed);
        animating |= exit != null && exit.running(currentGroup, elapsed);
        return new Frame(in, pulse, out, animating);
    }

    /**
     * The first frame of a page visit: group 0 just activated, no time elapsed. Anything with a click group above
     * 0, or a delay, is not shown yet; the space it will occupy is reserved because layout never depends on it.
     */
    public Frame initial() {
        return at(0, 0);
    }

    /**
     * The printable frame, used by every static output: all enters complete, no emphasis in progress, and exits
     * not applied, because a printed page must keep the information that an exit would remove from the screen.
     */
    public Frame printable() {
        return new Frame(1, 0, 0, false);
    }

    /** The settled frame after the last effect of group {@code group} and all before it. */
    public Frame settledAt(int group) {
        return at(group, Double.MAX_VALUE / 4);
    }
}
