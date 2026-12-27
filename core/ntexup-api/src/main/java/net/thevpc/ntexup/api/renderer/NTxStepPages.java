package net.thevpc.ntexup.api.renderer;

import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.engine.NTxEngine;

import java.util.ArrayList;
import java.util.List;

/**
 * Static export of the reveal steps of a page. By default a static output shows the finished page. With the
 * opt-in, a page that has click groups is exported once per step: step 1 is the page with only its first group of
 * content (group 0, what is there before any click), step <i>k</i> the state after the <i>k - 1</i>-th click, and
 * the last step is the finished page, identical to the default output. A page without click groups is exported
 * once, unlabelled, as before. Steps follow their page, so the order is the order of the presentation.
 */
public final class NTxStepPages {
    private NTxStepPages() {
    }

    /**
     * One exported page: which click group it shows settled, and its place among the steps ({@code steps == 1}
     * for a page that does not build).
     */
    public record Entry(NTxCompiledPage page, int group, int step, int steps) {
        public boolean isStep() {
            return steps > 1;
        }

        /** {@code step 2/4}, or empty for a page that does not build. */
        public String label() {
            return isStep() ? "step " + step + "/" + steps : "";
        }
    }

    private static final long SETTLED_MILLIS = 10L * 60 * 1000;

    /** A page's clock frozen after the clicks up to one group: every effect finished, later groups hidden. */
    private static final class Frozen implements NtxPageLifecycle {
        private final NtxRevealSteps steps = new NtxRevealSteps();
        private final long elapsed;

        Frozen(int group, long elapsed) {
            this.elapsed = elapsed;
            steps.settleAt(group);
        }

        @Override public NtxRevealSteps revealSteps() { return steps; }
        @Override public int pageIndex() { return 0; }
        @Override public boolean isShowing() { return true; }
        @Override public long showStartTime() { return System.currentTimeMillis() - elapsed; }
        @Override public long showElapsedMillis() { return elapsed; }
        @Override public void requestFrame() { }
        @Override public NtxAnimationTimer newTimer(Object owner, long periodMs, Runnable tick) { return NtxAnimationTimer.NONE; }
    }

    /** The click groups of a page: {@code 0} first, then every group above it that something belongs to. */
    public static List<Integer> groups(NTxEngine engine, NTxCompiledPage page) {
        Frozen probe = new Frozen(0, 0);
        // one small paint reports the groups: components ask for their group's state while they are painted
        engine.renderImage(page, new NTxNodeRendererConfig(320, 240).withAnimate(true).withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, probe));
        List<Integer> groups = probe.steps.groups();
        groups.removeIf(g -> g < 0);
        if (groups.isEmpty() || groups.get(0) != 0) {
            groups.add(0, 0);
        }
        return groups;
    }

    /** The pages to export for one page: itself, or one per step when enabled and the page builds. */
    public static List<Entry> expand(NTxEngine engine, NTxCompiledPage page, boolean enabled) {
        List<Entry> result = new ArrayList<>();
        List<Integer> groups = enabled ? groups(engine, page) : List.of(0);
        if (groups.size() <= 1) {
            result.add(new Entry(page, Integer.MAX_VALUE, 1, 1));
            return result;
        }
        for (int i = 0; i < groups.size(); i++) {
            // the last step is the finished page: exactly what the default export draws
            boolean last = i == groups.size() - 1;
            result.add(new Entry(page, last ? Integer.MAX_VALUE : groups.get(i), i + 1, groups.size()));
        }
        return result;
    }

    /** The render configuration that draws {@code entry}: the same as {@code base}, with the step's frozen clock. */
    public static NTxNodeRendererConfig configure(NTxNodeRendererConfig base, Entry entry) {
        if (!entry.isStep() || entry.step() == entry.steps()) {
            // the configuration object is reused from one page to the next: leave no step clock behind
            return base.withAnimate(false).setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, null);
        }
        return base.withAnimate(true).setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE,
                new Frozen(entry.group(), SETTLED_MILLIS));
    }
}
