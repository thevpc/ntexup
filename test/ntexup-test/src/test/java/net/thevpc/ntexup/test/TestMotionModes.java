package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.ntexup.api.renderer.NtxAnimationTimer;
import net.thevpc.ntexup.api.renderer.NtxPageLifecycle;
import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.htmlstatic.HtmlStaticDocumentRenderer;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MOTION-06: reduced-motion and instant playback. The click groups are the same in every mode, so everything the
 * deck says stays reachable through the same navigation steps; only how a group enters changes. Page 600 x 400.
 */
class TestMotionModes {
    private static final int RED = 0xff0000, WHITE = 0xffffff;

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @AfterEach
    void clearViewerSetting() {
        System.clearProperty(NTxReveal.SYSTEM_PROPERTY_MOTION);
    }

    private final DefaultNTxEngine engine = new DefaultNTxEngine();

    private NTxCompiledPage load(String source) {
        return engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))).page(0).get();
    }

    /** Three rectangles that enter on clicks 1, 2 and 3 by sliding in over one second. */
    private static String lesson(String pageProps) {
        StringBuilder sb = new StringBuilder("page(background-color: white" + pageProps + ") { ");
        int[] xs = {10, 40, 70};
        for (int i = 0; i < 3; i++) {
            sb.append("rectangle(position: (").append(xs[i]).append(", 20), origin: top-left, size: (100px, 40px), ")
                    .append("background-color: \"#ff0000\", reveal-step: ").append(i + 1)
                    .append(", wipe-duration: 1, reveal-effect: slide-right) ");
        }
        return sb.append("}").toString();
    }

    private BufferedImage frame(NTxCompiledPage page, Clock clock, Object motion) {
        var cfg = new NTxNodeRendererConfig(600, 400).withAnimate(true).withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock);
        if (motion != null) {
            cfg.setCapability(NTxReveal.CAPABILITY_MOTION, motion);
        }
        return engine.renderImage(page, cfg);
    }

    private static int rgb(BufferedImage i, int x, int y) {
        return i.getRGB(x, y) & 0xffffff;
    }

    private static void assertColor(int expected, int actual, int tolerance, String what) {
        for (int shift : new int[]{16, 8, 0}) {
            assertTrue(Math.abs(((expected >> shift) & 0xff) - ((actual >> shift) & 0xff)) <= tolerance,
                    what + ": expected #" + Integer.toHexString(expected) + " but was #" + Integer.toHexString(actual));
        }
    }

    /** Clicks once and renders {@code after} ms later; the first rectangle's body is at x 110, its left edge at 60. */
    private BufferedImage afterClick(String source, Object motion, long after) {
        var page = load(source);
        var clock = new Clock();
        frame(page, clock, motion); // the first paint reports the groups
        clock.steps.next(0);
        clock.elapsedMillis = after;
        return frame(page, clock, motion);
    }

    @Test
    void fullMotionSlidesAndFadesOverItsDuration() {
        var mid = afterClick(lesson(""), null, 500);
        assertColor(0xff8080, rgb(mid, 110, 100), 3, "half opaque");
        assertColor(0xff8080, rgb(mid, 60 - 6, 100), 3, "and 12.5 px short of its place");
    }

    @Test
    void reducedMotionDropsTheMovementAndShortensTheFade() {
        var early = afterClick(lesson(""), "reduced", 100);
        assertColor(0xff8080, rgb(early, 110, 100), 3, "half way through the 0.2 s fade");
        assertColor(WHITE, rgb(early, 60 - 6, 100), 0, "nothing sticks out: no movement");
        var settled = afterClick(lesson(""), "reduced", 300);
        assertColor(RED, rgb(settled, 110, 100), 0, "done after 0.2 s, not 1 s");
        assertColor(WHITE, rgb(settled, 60 - 3, 100), 0, "in place");
    }

    @Test
    void instantPlaybackJumpsOnTheClick() {
        var at = afterClick(lesson(""), "instant", 0);
        assertColor(RED, rgb(at, 110, 100), 0, "fully there at the click");
        assertColor(WHITE, rgb(at, 290, 100), 0, "the next group still waits for its own click");
        assertColor(WHITE, rgb(at, 60 - 3, 100), 0, "in place");
    }

    @Test
    void everyModeHasTheSameClicksAndShowsTheSameInformationAtTheEnd() {
        for (String mode : new String[]{"full", "reduced", "instant"}) {
            var page = load(lesson(""));
            var clock = new Clock();
            assertColor(WHITE, rgb(frame(page, clock, mode), 110, 100), 0, mode + " initial frame");
            int clicks = 0;
            long now = 0;
            while (clock.steps.next(now)) {
                clicks++;
                now += 10;
            }
            assertEquals(3, clicks, mode + ": three clicks, whatever the mode");
            clock.elapsedMillis = 10_000;
            var end = frame(page, clock, mode);
            for (int x : new int[]{110, 290, 470}) {
                assertColor(RED, rgb(end, x, 100), 0, mode + " final frame, box at " + x);
            }
        }
    }

    @Test
    void theFirstClickStillShowsOnlyItsOwnGroupInEveryMode() {
        for (String mode : new String[]{"full", "reduced", "instant"}) {
            var shown = afterClick(lesson(""), mode, 20_000);
            assertColor(RED, rgb(shown, 110, 100), 0, mode + " group 1");
            assertColor(WHITE, rgb(shown, 290, 100), 0, mode + " group 2 not yet");
            assertColor(WHITE, rgb(shown, 470, 100), 0, mode + " group 3 not yet");
        }
    }

    @Test
    void delaysAreNotWaitedForWhenMotionIsReduced() {
        String source = "page(background-color: white) { group(position: (0, 0), size: (100, 100), origin: top-left, "
                + "reveal-children: delay, reveal-stagger: 2) { "
                + "rectangle(position: (10, 20), origin: top-left, size: (100px, 40px), background-color: \"#ff0000\") "
                + "rectangle(position: (40, 20), origin: top-left, size: (100px, 40px), background-color: \"#ff0000\") } }";
        var page = load(source);
        var clock = new Clock();
        clock.elapsedMillis = 0;
        assertColor(WHITE, rgb(frame(page, clock, null), 290, 100), 0, "full: the second box waits two seconds");
        assertColor(RED, rgb(frame(page, clock, "reduced"), 290, 100), 0, "reduced: no waiting");
        assertColor(RED, rgb(frame(page, clock, "instant"), 290, 100), 0, "instant: no waiting");
    }

    @Test
    void theDeckCanAskForLessAndTheViewerCanAskForLessButNeverForMore() {
        // deck reduced, viewer says nothing
        var deck = afterClick(lesson(", motion: reduced"), null, 100);
        assertColor(WHITE, rgb(deck, 60 - 6, 100), 0, "the deck's reduced motion applies");
        // viewer full does not undo what the deck declared
        var stillReduced = afterClick(lesson(", motion: reduced"), "full", 100);
        assertColor(WHITE, rgb(stillReduced, 60 - 6, 100), 0, "a viewer cannot raise it");
        // viewer instant beats a deck that allows reduced
        var instant = afterClick(lesson(", motion: reduced"), "instant", 0);
        assertColor(RED, rgb(instant, 110, 100), 0, "the stricter of the two wins");
    }

    @Test
    void theProcessWideSettingIsTheDefaultViewerSetting() {
        System.setProperty(NTxReveal.SYSTEM_PROPERTY_MOTION, "instant");
        var viaProperty = afterClick(lesson(""), null, 0);
        assertColor(RED, rgb(viaProperty, 110, 100), 0, "ntexup.motion=instant");
        var explicit = afterClick(lesson(""), "full", 500);
        assertColor(RED, rgb(explicit, 110, 100), 0, "a looser setting given to the render does not undo the property");
        System.setProperty(NTxReveal.SYSTEM_PROPERTY_MOTION, "nonsense");
        var ignored = afterClick(lesson(""), null, 500);
        assertColor(0xff8080, rgb(ignored, 110, 100), 3, "an unknown value means full motion");
    }

    @Test
    void thePrintedFrameIsTheSameInEveryMode() {
        var page = load(lesson(""));
        var reference = engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(false).withPrint(true));
        for (String mode : new String[]{"reduced", "instant"}) {
            var other = engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(false).withPrint(true)
                    .setCapability(NTxReveal.CAPABILITY_MOTION, mode));
            for (int y = 0; y < 400; y += 4) {
                for (int x = 0; x < 600; x += 4) {
                    assertEquals(rgb(reference, x, y), rgb(other, x, y), mode + " " + x + "," + y);
                }
            }
        }
    }

    @Test
    void theHtmlBundleBakesFewerFramesAndNoMovementWhenMotionIsReduced() throws Exception {
        String full = bake(null);
        System.setProperty(NTxReveal.SYSTEM_PROPERTY_MOTION, "reduced");
        String reduced = bake(null);
        System.clearProperty(NTxReveal.SYSTEM_PROPERTY_MOTION);
        assertTrue(full.contains("\"transform\""), "full motion ships the slide offsets");
        assertFalse(reduced.contains("\"transform\""), "reduced motion ships no movement: " + reduced);
        assertTrue(reduced.contains("\"alpha\""), "but still fades");
        assertTrue(frames(reduced) < frames(full), frames(reduced) + " frames instead of " + frames(full));
    }

    private static int frames(String json) {
        return json.split("\"t\":", -1).length - 1;
    }

    private String bake(Object unused) throws Exception {
        String src = "page(background-color: white) { rectangle(position: (20, 20), origin: top-left, size: (100px, 40px), "
                + "background-color: \"#ff0000\", wipe-duration: 1, reveal-effect: slide-right) }";
        var doc = engine.loadDocument(new ByteArrayInputStream(src.getBytes(StandardCharsets.UTF_8)));
        var renderer = (HtmlStaticDocumentRenderer) engine.newStreamRenderer("html-static").get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(300).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        renderer.setProperty(HtmlStaticDocumentRenderer.PROP_PERIOD, 100);
        renderer.setProperty(HtmlStaticDocumentRenderer.PROP_WIDTH, 400);
        renderer.setProperty(HtmlStaticDocumentRenderer.PROP_PRETTY, Boolean.TRUE);
        NPath folder = NPath.of(Files.createTempDirectory("motion-modes").toString());
        renderer.writeBundle(doc, folder);
        return new String(folder.resolve("pages/page-001.json").readBytes(), StandardCharsets.UTF_8).replaceAll("\\s+", "");
    }

    private static final class Clock implements NtxPageLifecycle {
        long elapsedMillis;
        final NtxRevealSteps steps = new NtxRevealSteps();

        @Override public NtxRevealSteps revealSteps() { return steps; }
        @Override public int pageIndex() { return 0; }
        @Override public boolean isShowing() { return true; }
        @Override public long showStartTime() { return System.currentTimeMillis() - elapsedMillis; }
        @Override public long showElapsedMillis() { return elapsedMillis; }
        @Override public void requestFrame() { }
        @Override public NtxAnimationTimer newTimer(Object owner, long periodMs, Runnable tick) { return NtxAnimationTimer.NONE; }
    }
}
