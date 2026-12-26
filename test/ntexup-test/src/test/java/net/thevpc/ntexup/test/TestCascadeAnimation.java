package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NtxAnimationTimer;
import net.thevpc.ntexup.api.renderer.NtxPageLifecycle;
import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestCascadeAnimation {

    private static final String DECK = "page{\n"
            + "  rectangle(name:\"a\", at:(10,40), size:(20,20), background-color:white, draw-contour)\n"
            + "  rectangle(name:\"b\", at:(70,40), size:(20,20), background-color:white, draw-contour)\n"
            + "  connector(\"a\", \"b\", flow:dots(count:3,size:2,period:5), stroke:2)\n"
            + "}\n";

    @BeforeAll
    static void initializeNuts() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @Test
    void connectorThemeChangesRoutingWithoutReplacingNamedEndpoints() {
        var engine = new DefaultNTxEngine();
        String content = """
                page {
                    rectangle(name:"a", at:(10,40), size:(20,20), background-color:white, draw-contour)
                    rectangle(name:"b", at:(70,40), size:(20,20), background-color:white, draw-contour)
                    connector("a@right", "b@left", stroke:2, %s)
                }
                """;
        String routing = "via: (50, 18), route: \"rounded\", bend-radius: 8, label: \"request\"";
        String theme = "styles { @link { " + routing + " } }\n";
        int[] direct = renderPixels(engine, loadPage(engine, content.formatted(routing)), 600, 400, false);
        int[] plain = renderPixels(engine, loadPage(engine, content.formatted("route: sharp")), 600, 400, false);
        assertFalse(Arrays.equals(plain, direct));
        for (String property : new String[]{"role: link", "class: link"}) {
            var page = loadPage(engine, theme + content.formatted(property));
            assertArrayEquals(direct, renderPixels(engine, page, 600, 400, false), property);
        }
        int[] sharp = renderPixels(engine, loadPage(engine, content.formatted(
                routing.replace("rounded", "sharp"))), 600, 400, false);
        assertFalse(Arrays.equals(sharp, direct));
        assertArrayEquals(sharp, renderPixels(engine, loadPage(engine,
                theme + content.formatted("role: link, route: sharp")), 600, 400, false));
    }

    @Test
    void flowFollowsTheSameCascadeOnEveryRoutedPath() {
        var engine = new DefaultNTxEngine();
        String flow = "dots(count: 3, size: 2, period: 5, color: red, static: hide)";
        String theme = "styles { @signal { flow: " + flow + " } }\n";
        for (String path : new String[]{
                "line(from:(10,30), to:(90,70), %s)",
                "polyline((10,30), (50,20), (90,70), %s)",
                "quad-curve(from:(10,30), to:(90,70), ctrl:(40,10), %s)",
                "cubic-curve(from:(10,30), to:(90,70), ctrl1:(30,10), ctrl2:(60,90), %s)",
                "connector((10,30), (90,70), route:orthogonal, %s)"
        }) {
            String deck = "page { " + path + " }";
            var direct = loadPage(engine, deck.formatted("flow: " + flow));
            var themed = loadPage(engine, theme + deck.formatted("role: signal"));
            var clock = new TestLifecycle();
            var config = new NTxNodeRendererConfig(600, 400).withAnimate(true).withPrint(true)
                    .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock);
            int[] first = pixels(engine.renderImage(themed, config));
            assertTrue(countRedPixels(first) > 10, path);
            assertTrue(clock.requestedFrames > 0, path);
            assertArrayEquals(pixels(engine.renderImage(direct, config)), first, path);
            clock.elapsedMillis = 950;
            int[] later = pixels(engine.renderImage(themed, config));
            assertFalse(Arrays.equals(first, later), path);
            assertArrayEquals(pixels(engine.renderImage(direct, config)), later, path);
            var override = loadPage(engine, theme + deck.formatted("class: signal, flow:dots(color:blue)"));
            assertEquals(0, countRedPixels(pixels(engine.renderImage(override, config))), path);
            var still = loadPage(engine, theme + deck.formatted("role: signal, flow:false"));
            int[] printed = renderPixels(engine, themed, 600, 400, false);
            assertArrayEquals(printed, pixels(engine.renderImage(still, config)), path);
            assertEquals(0, countRedPixels(printed), path);
            assertArrayEquals(renderPixels(engine, direct, 600, 400, false), printed, path);
        }
    }

    @Test
    void arrowGeometryAcceptsPairsAndScalarsFromRoles() {
        var engine = new DefaultNTxEngine();
        String deck = "page { arrow(size: (140px,80px), color: red, %s) }";
        String props = "base: (62, 13), hat: 24";
        String theme = "styles { @pointed { " + props + " } }\n";
        int[] direct = renderPixels(engine, loadPage(engine, deck.formatted(props)), 600, 400, false);
        assertTrue(countRedPixels(direct) > 100);
        assertArrayEquals(direct, renderPixels(engine, loadPage(engine, theme + deck.formatted("role: pointed")),
                600, 400, false));
        int[] override = renderPixels(engine, loadPage(engine, theme + deck.formatted("class: pointed, base: 28")),
                600, 400, false);
        assertFalse(Arrays.equals(direct, override));
        assertArrayEquals(renderPixels(engine, loadPage(engine, deck.formatted("base: 28, hat: 24")),
                600, 400, false), override);
    }

    @Test
    void animatedFramesTrackVirtualTimeAndRemainDeterministicAtTheSameTime() {
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledPage page = engine.loadDocument(new ByteArrayInputStream(
                DECK.getBytes(StandardCharsets.UTF_8))).page(0).get();
        TestLifecycle lifecycle = new TestLifecycle();
        NTxNodeRendererConfig config = new NTxNodeRendererConfig(600, 400)
                .withAnimate(true)
                .withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, lifecycle);

        lifecycle.elapsedMillis = 0;
        int[] frame0 = pixels(engine.renderImage(page, config));
        int framesRequestedAt0 = lifecycle.requestedFrames;
        int[] repeatedFrame0 = pixels(engine.renderImage(page, config));
        assertArrayEquals(frame0, repeatedFrame0, "same animation time must render identically");
        assertTrue(framesRequestedAt0 > 0, "animated connector should request another frame");

        lifecycle.elapsedMillis = 1_000;
        int[] frame1 = pixels(engine.renderImage(page, config));
        lifecycle.elapsedMillis = 2_000;
        int[] frame2 = pixels(engine.renderImage(page, config));
        assertFalse(Arrays.equals(frame0, frame1), "animation frame at t=1 should differ from t=0");
        assertFalse(Arrays.equals(frame1, frame2), "animation frame at t=2 should differ from t=1");
    }

    @Test
    void themeControlsDelayedWipesWithoutMovingContentOrHidingThePrintedAnswer() {
        var engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream("""
                styles {
                    @answer { reveal-after: 1, wipe-duration: 0.6 }
                }
                page(background-color: white) {
                    rectangle(class: answer, size: (100px, 40px), background-color: "#ff0000")
                    rectangle(position: (60, 70), size: (100px, 40px), background-color: "#ff0000")
                }
                """.getBytes(StandardCharsets.UTF_8)));
        var page = doc.page(0).get();
        var clock = new TestLifecycle();
        var cfg = new NTxNodeRendererConfig(600, 400).withAnimate(true).withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock);
        clock.elapsedMillis = 400;
        assertEquals(4000, countRedPixels(pixels(engine.renderImage(page, cfg))), 100);
        assertTrue(clock.requestedFrames > 0);
        clock.elapsedMillis = 1300;
        int[] half = pixels(engine.renderImage(page, cfg));
        assertEquals(6000, countRedPixels(half), 100);
        assertArrayEquals(half, pixels(engine.renderImage(page, cfg)));
        clock.elapsedMillis = 2000;
        clock.requestedFrames = 0;
        int[] last = pixels(engine.renderImage(page, cfg));
        assertEquals(8000, countRedPixels(last), 100);
        assertEquals(0, clock.requestedFrames);
        assertArrayEquals(last, renderPixels(engine, page, 600, 400, false));
    }

    @Test
    void clickGroupsShareOneStepSkipGapsAndRestoreThePriorFrame() {
        NTxEngine engine = new DefaultNTxEngine();
        var page = loadPage(engine, """
                styles {
                    @answer { reveal-step: 2 }
                    @reason { reveal-step: 9, reveal-after: 0.2, wipe-duration: 0.4 }
                }
                page(background-color: white) {
                    rectangle(role: answer, size: (100px, 40px), background-color: "#ff0000")
                    rectangle(role: answer, position: (50, 35), size: (100px, 40px), background-color: "#ff0000")
                    rectangle(role: reason, position: (50, 70), size: (100px, 40px), background-color: "#ff0000")
                }
                """);
        var clock = new TestLifecycle();
        var config = new NTxNodeRendererConfig(600, 400).withAnimate(true).withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock);
        clock.elapsedMillis = 2500;
        int[] initial = pixels(engine.renderImage(page, config));
        assertEquals(0, countRedPixels(initial));
        assertEquals(0, clock.requestedFrames, "a hidden click group should idle");
        assertTrue(clock.steps.next(clock.elapsedMillis));
        int[] answer = pixels(engine.renderImage(page, config));
        assertEquals(8000, countRedPixels(answer), 100);
        assertTrue(clock.steps.next(clock.elapsedMillis));
        assertArrayEquals(answer, pixels(engine.renderImage(page, config)));
        clock.elapsedMillis += 400;
        assertEquals(10000, countRedPixels(pixels(engine.renderImage(page, config))), 130);
        clock.elapsedMillis += 400;
        assertArrayEquals(renderPixels(engine, page, 600, 400, false), pixels(engine.renderImage(page, config)));
        assertFalse(clock.steps.next(clock.elapsedMillis));
        assertTrue(clock.steps.previous());
        assertArrayEquals(answer, pixels(engine.renderImage(page, config)));
        assertTrue(clock.steps.previous());
        assertArrayEquals(initial, pixels(engine.renderImage(page, config)));
        assertFalse(clock.steps.previous());
    }

    @Test
    void roleClassAndInlineRulesPaintIdenticallyDuringWrappingAndReveal() {
        NTxEngine engine = new DefaultNTxEngine();
        String content = """
                page(background-color: white) {
                    grid(%s) {
                        text("When can we ship?", %s)
                        text("When the build passes and the checks are green.", %s)
                    }
                }
                """;
        String layout = "columns: 1, rows: 2, size: (480px, 250px), rows-weight: [1, 2]";
        String question = "font-bold, font-size: 26px, color: navy";
        String answer = "width: 210px, text-wrap: wrap, padding: 6px, font-size: 19px, "
                + "background-color: yellow, reveal-after: 1, wipe-duration: 0.6";
        String theme = """
                styles {
                    @quiz { %s }
                    @question { %s }
                    @answer { %s }
                }
                """.formatted(layout, question, answer);
        var inline = loadPage(engine, content.formatted(layout, question, answer));
        var classes = loadPage(engine, theme + content.formatted("class: quiz", "class: question", "class: answer"));
        var roles = loadPage(engine, theme + content.formatted("role: quiz", "role: question", "role: answer"));
        TestLifecycle clock = new TestLifecycle();
        var config = new NTxNodeRendererConfig(600, 400).withAnimate(true).withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock);
        int[] previous = null;
        for (int time : new int[]{0, 1300, 1800}) {
            clock.elapsedMillis = time;
            int[] expected = pixels(engine.renderImage(inline, config));
            if (previous != null) {
                assertFalse(Arrays.equals(previous, expected), "reveal must advance at " + time);
            }
            previous = expected;
            assertArrayEquals(expected, pixels(engine.renderImage(classes, config)), "class at " + time);
            assertArrayEquals(expected, pixels(engine.renderImage(roles, config)), "role at " + time);
        }
        assertArrayEquals(previous, renderPixels(engine, roles, 600, 400, false));
    }

    private static NTxCompiledPage loadPage(NTxEngine engine, String source) {
        return engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))).page(0).get();
    }

    @Test
    void staticRenderingDoesNotDependOnVirtualAnimationTime() {
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledPage page = engine.loadDocument(new ByteArrayInputStream(
                DECK.getBytes(StandardCharsets.UTF_8))).page(0).get();
        TestLifecycle lifecycle = new TestLifecycle();
        NTxNodeRendererConfig config = new NTxNodeRendererConfig(600, 400)
                .withAnimate(false)
                .withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, lifecycle);

        lifecycle.elapsedMillis = 0;
        int[] first = pixels(engine.renderImage(page, config));
        lifecycle.elapsedMillis = 2_000;
        int[] later = pixels(engine.renderImage(page, config));
        assertArrayEquals(first, later, "static output must use a deterministic frame");
        assertEquals(0, lifecycle.requestedFrames);
    }

    @Test
    void pageRelativeSizesAreRecomputedForEachRenderSize() {
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledPage page = engine.loadDocument(new ByteArrayInputStream(
                ("page{rectangle(at:(10,10), size:(25%P,25%P), background-color:red)}")
                        .getBytes(StandardCharsets.UTF_8))).page(0).get();

        int[] small = renderPixels(engine, page, 600, 400, false);
        int[] large = renderPixels(engine, page, 1200, 800, false);

        int smallRedPixels = countRedPixels(small);
        int largeRedPixels = countRedPixels(large);
        assertTrue(smallRedPixels > 0, "page-relative rectangle must render");
        assertTrue(largeRedPixels > smallRedPixels * 3,
                "doubling render dimensions should grow page-relative area; got "
                        + smallRedPixels + " -> " + largeRedPixels);

        int[] legacyLarge;
        String oldLegacy = System.getProperty("ntexup.style.legacy");
        try {
            System.setProperty("ntexup.style.legacy", "true");
            legacyLarge = renderPixels(engine, page, 1200, 800, false);
        } finally {
            if (oldLegacy == null) {
                System.clearProperty("ntexup.style.legacy");
            } else {
                System.setProperty("ntexup.style.legacy", oldLegacy);
            }
        }
        assertArrayEquals(legacyLarge, large,
                "resized page-relative rendering must match the legacy resolver");
    }

    private static int[] renderPixels(NTxEngine engine, NTxCompiledPage page,
                                     int width, int height, boolean animate) {
        return pixels(engine.renderImage(page, new NTxNodeRendererConfig(width, height)
                .withAnimate(animate).withPrint(true)));
    }

    private static int[] pixels(BufferedImage image) {
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }

    private static int countRedPixels(int[] pixels) {
        int count = 0;
        for (int pixel : pixels) {
            if ((pixel & 0x00ffffff) == 0x00ff0000) {
                count++;
            }
        }
        return count;
    }

    private static final class TestLifecycle implements NtxPageLifecycle {
        private long elapsedMillis;
        private int requestedFrames;
        private final NtxRevealSteps steps = new NtxRevealSteps();

        @Override
        public NtxRevealSteps revealSteps() {
            return steps;
        }

        @Override
        public int pageIndex() {
            return 0;
        }

        @Override
        public boolean isShowing() {
            return true;
        }

        @Override
        public long showStartTime() {
            return System.currentTimeMillis() - elapsedMillis;
        }

        @Override
        public long showElapsedMillis() {
            return elapsedMillis;
        }

        @Override
        public void requestFrame() {
            requestedFrames++;
        }

        @Override
        public NtxAnimationTimer newTimer(Object owner, long periodMs, Runnable tick) {
            return NtxAnimationTimer.NONE;
        }
    }
}
