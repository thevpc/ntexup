package net.thevpc.ntexup.api.renderer;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.eval.NTxValueByType;
import net.thevpc.nuts.elem.NElement;

import java.awt.AlphaComposite;
import java.awt.geom.AffineTransform;
import java.util.ArrayList;
import java.util.List;

/**
 * Reveal of one component while a page is shown: when it starts ({@link #timing}), how far it is
 * ({@link #progress}) and how it is painted ({@link #paint}). See motion-timeline.md.
 *
 * <p>Sequences. A container can reveal its children one after the other without numbering them:
 * {@code reveal-children: delay} starts child <i>i</i> {@code i x reveal-stagger} seconds after the first
 * (default 0.3 s), {@code reveal-children: step} gives every child its own click group in document order, and
 * {@code reveal-skip: n} leaves the first <i>n</i> children out. The children of a table are its body rows. A
 * child that declares {@code reveal-step} or {@code reveal-after} itself is not sequenced. Sequences nest: the
 * children of a child that is itself a sequence continue the numbering (steps) or add their own offset (delay).
 */
public final class NTxReveal {
    private NTxReveal() {
    }

    public record Timing(int group, double delay) {
    }

    /** How much motion is played. The click groups are the same in every mode: only the way they enter changes. */
    public enum Motion {
        /** as authored */
        FULL,
        /** no movement or wipe (a fade instead, at most {@link #REDUCED_FADE} seconds), no delays */
        REDUCED,
        /** every effect is an instant jump on its click, no delays */
        INSTANT;

        public static Motion parse(String name) {
            if (name == null) {
                return null;
            }
            switch (name.strip().toLowerCase()) {
                case "full": case "normal": case "on": return FULL;
                case "reduced": case "reduce": return REDUCED;
                case "instant": case "none": case "off": return INSTANT;
                default: return null;
            }
        }
    }

    /** Capability that sets the viewer's motion mode for one render; see {@link #motion}. */
    public static final String CAPABILITY_MOTION = "motion";
    /** Process-wide viewer setting, used when the render does not give one ({@code --motion}). */
    public static final String SYSTEM_PROPERTY_MOTION = "ntexup.motion";
    public static final String ENV_MOTION = "NTEXUP_MOTION";
    public static final double REDUCED_FADE = 0.2;

    /**
     * The mode in force: the strictest of what the viewer asked for (the render's capability, the system
     * property, the environment) and what the deck declares with its {@code motion} property. Any one of them
     * can reduce motion, none can raise what another reduced.
     */
    public static Motion motion(NTxRendererContext ctx) {
        Object c = ctx.getCapability(CAPABILITY_MOTION);
        Motion[] asked = {
                c == null ? null : c instanceof Motion m ? m : Motion.parse(c.toString()),
                Motion.parse((String) System.getProperties().get(SYSTEM_PROPERTY_MOTION)),
                Motion.parse(System.getenv(ENV_MOTION)),
                declared(ctx)
        };
        Motion result = Motion.FULL;
        for (Motion m : asked) {
            if (m != null && m.ordinal() > result.ordinal()) {
                result = m;
            }
        }
        return result;
    }

    /** The viewer's setting alone (system property, environment), for what happens outside a render. */
    public static Motion viewerMotion() {
        Motion result = Motion.FULL;
        for (Motion m : new Motion[]{Motion.parse((String) System.getProperties().get(SYSTEM_PROPERTY_MOTION)),
                Motion.parse(System.getenv(ENV_MOTION))}) {
            if (m != null && m.ordinal() > result.ordinal()) {
                result = m;
            }
        }
        return result;
    }

    /** The deck's {@code motion}: the nearest declaration on the component or an ancestor, a page's or a group's. */
    private static Motion declared(NTxRendererContext ctx) {
        for (NTxNode n = ctx.node(); n != null; n = n.parent() instanceof NTxNode p ? p : null) {
            NElement v = ctx.engine().<NElement>computePropertyValue(n, NTxPropName.MOTION).orNull();
            Motion m = v == null ? null : Motion.parse(NTxValue.of(v).asStringOrName().orNull());
            if (m != null) {
                return m;
            }
        }
        return null;
    }

    public static final String MODE_DELAY = "delay";
    public static final String MODE_STEP = "step";
    private static final double DEFAULT_STAGGER = 0.3;

    // ---- sequences ----

    private static String mode(NTxRendererContext ctx, NTxNode container) {
        NElement v = ctx.engine().<NElement>computePropertyValue(container, NTxPropName.REVEAL_CHILDREN).orNull();
        String s = v == null ? null : NTxValue.of(v).asStringOrName().orNull();
        if (s == null) {
            return null;
        }
        s = s.strip().toLowerCase();
        return s.equals(MODE_DELAY) || s.equals("stagger") ? MODE_DELAY : s.equals(MODE_STEP) ? MODE_STEP : null;
    }

    private static int skip(NTxRendererContext ctx, NTxNode container) {
        NElement v = ctx.engine().<NElement>computePropertyValue(container, NTxPropName.REVEAL_SKIP).orNull();
        return v == null ? 0 : Math.max(0, NTxValue.of(v).asInt().orElse(0));
    }

    private static double stagger(NTxRendererContext ctx, NTxNode container) {
        NElement v = ctx.engine().<NElement>computePropertyValue(container, NTxPropName.REVEAL_STAGGER).orNull();
        return v == null ? DEFAULT_STAGGER : Math.max(0, NTxValue.of(v).asDouble().orElse(DEFAULT_STAGGER));
    }

    /** The children a sequence acts on: all of them, or the body rows of a table; the skipped ones are left out. */
    private static List<NTxNode> items(NTxRendererContext ctx, NTxNode container) {
        List<NTxNode> all = new ArrayList<>();
        boolean table = NTxNodeType.TABLE.equals(container.type());
        for (NTxNode child : container.children()) {
            if (table) {
                String section = child.getPropertyValue(NTxPropName.SECTION).map(e -> e.asStringValue().orElse("")).orElse("");
                if (!"body".equals(section)) {
                    continue;
                }
            }
            all.add(child);
        }
        int skip = skip(ctx, container);
        return skip >= all.size() ? List.of() : all.subList(skip, all.size());
    }

    private static boolean declares(NTxRendererContext ctx, String name) {
        return ctx.computePropertyValue(name).isPresent();
    }

    /** Next click group number after the items before {@code target} in document order, or -1 when not found. */
    private static int number(NTxRendererContext ctx, NTxNode container, NTxNode target, int[] counter) {
        for (NTxNode item : items(ctx, container)) {
            counter[0]++;
            if (item == target) {
                return counter[0];
            }
            if (MODE_STEP.equals(mode(ctx, item))) {
                int inner = number(ctx, item, target, counter);
                if (inner > 0) {
                    return inner;
                }
            }
        }
        return -1;
    }

    /**
     * Seconds since the click group of this component became active: {@code -1} while it is still hidden,
     * {@link Double#POSITIVE_INFINITY} once that group is over, and also for static output (the printable frame).
     * Components that play once per click (a packet crossing a link) read this instead of the page clock.
     */
    public static double localSeconds(NTxRendererContext ctx) {
        if (!ctx.isAnimate()) {
            return Double.POSITIVE_INFINITY;
        }
        NtxPageLifecycle clock = ctx.pageLifecycle().orNull();
        if (clock == null || !clock.isShowing()) {
            return Double.POSITIVE_INFINITY;
        }
        NtxRevealSteps steps = clock.revealSteps();
        Timing timing = timing(ctx);
        if (steps == null || timing.group() <= 0) {
            return clock.showElapsedSeconds() - timing.delay();
        }
        long local = steps.elapsedMillis(timing.group(), clock.showElapsedMillis());
        if (local < 0) {
            return -1;
        }
        if (local == Long.MAX_VALUE) {
            return Double.POSITIVE_INFINITY;
        }
        return local / 1000.0 - timing.delay();
    }

    /**
     * True once click group {@code group} has been reached (also when it is still entering). Static output and
     * pages that are not being shown give true: the printable frame is the last state. Asking registers the
     * group, so a component that only changes state at that step still gets its click.
     */
    public static boolean reached(NTxRendererContext ctx, int group) {
        if (group <= 0 || !ctx.isAnimate()) {
            return true;
        }
        NtxPageLifecycle clock = ctx.pageLifecycle().orNull();
        if (clock == null || !clock.isShowing()) {
            return true;
        }
        NtxRevealSteps steps = clock.revealSteps();
        if (steps == null) {
            return true;
        }
        return steps.elapsedMillis(group, clock.showElapsedMillis()) >= 0;
    }

    public static Timing timing(NTxRendererContext ctx) {
        NTxNode node = ctx.node();
        boolean ownStep = declares(ctx, NTxPropName.REVEAL_STEP);
        boolean ownDelay = declares(ctx, NTxPropName.REVEAL_AFTER);
        int group = NTxValueByType.getInt(ctx, NTxPropName.REVEAL_STEP).orElse(0);
        double delay = NTxValueByType.getDouble(ctx, NTxPropName.REVEAL_AFTER).orElse(0.0);
        if (!ownStep && node.parent() instanceof NTxNode) {
            // the topmost container of the chain of step sequences holds the numbering
            NTxNode top = null;
            for (NTxNode cur = node; cur.parent() instanceof NTxNode p && MODE_STEP.equals(mode(ctx, p)); cur = p) {
                top = p;
            }
            if (top != null) {
                int n = number(ctx, top, node, new int[1]);
                if (n > 0) {
                    NElement declared = ctx.engine().<NElement>computePropertyValue(top, NTxPropName.REVEAL_STEP).orNull();
                    int base = declared == null ? 0 : NTxValue.of(declared).asInt().orElse(0);
                    group = base + n;
                }
            }
        }
        if (!ownDelay && node.parent() instanceof NTxNode) {
            for (NTxNode cur = node; cur.parent() instanceof NTxNode p && MODE_DELAY.equals(mode(ctx, p)); cur = p) {
                int index = items(ctx, p).indexOf(cur);
                if (index < 0) {
                    break;
                }
                delay += index * stagger(ctx, p);
            }
        }
        return new Timing(group, motion(ctx) == Motion.FULL ? delay : 0);
    }

    // ---- progress ----

    /**
     * 0 while hidden, 1 once shown, in between while entering. Static renders, and pages that are not being
     * shown, always give 1: the printable frame.
     */
    public static double progress(NTxRendererContext ctx) {
        if (!ctx.isAnimate()) {
            return 1;
        }
        NtxPageLifecycle clock = ctx.pageLifecycle().orNull();
        if (clock == null || !clock.isShowing()) {
            return 1;
        }
        double elapsed = clock.showElapsedSeconds();
        NtxRevealSteps steps = clock.revealSteps();
        Timing timing = timing(ctx);
        if (steps != null && timing.group() > 0) {
            long local = steps.elapsedMillis(timing.group(), clock.showElapsedMillis());
            if (local < 0) {
                return 0;
            }
            if (local == Long.MAX_VALUE) {
                return 1;
            }
            elapsed = local / 1000.0;
        }
        double delay = timing.delay();
        double duration = NTxValueByType.getDouble(ctx, NTxPropName.WIPE_DURATION).orElse(0.0);
        Motion motion = motion(ctx);
        if (motion == Motion.INSTANT) {
            duration = 0;
        } else if (motion == Motion.REDUCED) {
            duration = Math.min(duration, REDUCED_FADE);
        }
        if (!(delay > 0 || duration > 0)) {
            return 1;
        }
        // elapsed is already local to the component's group, so the effect itself is group 0
        NTxMotionTimeline.Easing easing = NTxMotionTimeline.Easing.parse(
                NTxValueByType.getStringOrName(ctx, NTxPropName.REVEAL_EASING).orNull());
        double progress = new NTxMotionTimeline.Effect(0, delay, duration, easing).progress(0, elapsed);
        if (progress < 1) {
            clock.requestTransientFrame();
        }
        return progress;
    }

    /**
     * Reports the click groups of everything inside a component that is not shown yet. A hidden component is not
     * painted, so what it contains would otherwise be found only after its own click, and a click that comes
     * before the repaint, or an export that wants every step, would not know those steps exist.
     */
    public static void discoverInside(NTxRendererContext ctx) {
        NtxPageLifecycle clock = ctx.pageLifecycle().orNull();
        NtxRevealSteps steps = clock == null ? null : clock.revealSteps();
        if (steps == null) {
            return;
        }
        discover(ctx, ctx.selfBounds2D(), steps);
    }

    private static void discover(NTxRendererContext ctx, NTxBounds2D box, NtxRevealSteps steps) {
        for (NTxNode child : ctx.node().children()) {
            NTxRendererContext cc = ctx.resolveNode(child, box);
            int group = timing(cc).group();
            if (group > 0) {
                steps.register(group);
            }
            discover(cc, box, steps);
        }
    }

    // ---- painting ----

    /** {@code wipe} (default), {@code fade}, or {@code slide-up/down/left/right}; anything else is a wipe. */
    public static String effect(NTxRendererContext ctx) {
        if (motion(ctx) != Motion.FULL) {
            // reduced motion keeps the information and drops the movement: opacity only
            return "fade";
        }
        String name = NTxValueByType.getStringOrName(ctx, NTxPropName.REVEAL_EFFECT).orNull();
        if (name == null) {
            return "wipe";
        }
        switch (name.strip().toLowerCase()) {
            case "fade": return "fade";
            case "slide-up": case "slide-down": case "slide-left": case "slide-right": return name.strip().toLowerCase();
            default: return "wipe";
        }
    }

    /** What to paint into while a component enters; close it when the component is painted. */
    public static final class Scope implements AutoCloseable {
        private final NTxRendererContext context;
        private final NTxGraphics derived;

        private Scope(NTxRendererContext context, NTxGraphics derived) {
            this.context = context;
            this.derived = derived;
        }

        public NTxRendererContext context() {
            return context;
        }

        @Override
        public void close() {
            if (derived != null) {
                derived.dispose();
            }
        }
    }

    /**
     * The context to paint a component into at {@code progress} (below 1). The final layout is untouched: a
     * wipe crops, a fade changes opacity, a slide changes opacity and shifts the paint position.
     */
    public static Scope paint(NTxRendererContext ctx, double progress, NTxBounds2D box) {
        if (progress >= 1) {
            return new Scope(ctx, null);
        }
        String effect = effect(ctx);
        if ("wipe".equals(effect)) {
            NTxGraphics g = ctx.clippedGraphics(NTxBounds2D.ofWidth(box.minX(), box.minY(), progress * box.widthX(), box.widthY()));
            return new Scope(ctx.withGraphics(g), g);
        }
        NTxGraphics g = ctx.graphics().copy();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, (float) progress));
        if (effect.startsWith("slide-")) {
            double distance = NTxValueByType.getDouble(ctx, NTxPropName.REVEAL_DISTANCE).orElse(25.0) / 100.0;
            double away = (1 - progress) * distance;
            double dx = 0;
            double dy = 0;
            switch (effect) {
                case "slide-right": dx = -away * box.widthX(); break;
                case "slide-left": dx = away * box.widthX(); break;
                case "slide-down": dy = -away * box.widthY(); break;
                default: dy = away * box.widthY(); break;
            }
            g.transform(AffineTransform.getTranslateInstance(dx, dy));
        }
        return new Scope(ctx.withGraphics(g), g);
    }
}
