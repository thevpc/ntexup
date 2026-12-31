package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NtxAnimationTimer;
import net.thevpc.ntexup.api.renderer.NtxPageLifecycle;
import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.renderer.htmlstatic.HtmlStaticDocumentRenderer;
import java.nio.file.Files;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MOTION-03: fade and directional movement with a stable layout. A 100 x 40 px red rectangle with its top-left at
 * (120, 80) on a 600 x 400 page enters over one second. Start, midpoint and end frames are sampled.
 */
class TestRevealMotion {
    private static final int LEFT = 120, TOP = 80, W = 100, H = 40;

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private final DefaultNTxEngine engine = new DefaultNTxEngine();

    private NTxCompiledPage page(String effectProps) {
        String source = "styles { @enter { wipe-duration: 1, reveal-after: 0" + effectProps + " } }\n"
                + "page(background-color: white) { rectangle(class: enter, position: (20, 20), origin: top-left, "
                + "size: (100px, 40px), background-color: \"#ff0000\") }";
        return engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))).page(0).get();
    }

    private BufferedImage frame(NTxCompiledPage page, long millis) {
        Clock clock = new Clock();
        clock.elapsedMillis = millis;
        return engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(true).withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock));
    }

    private static int rgb(BufferedImage image, int x, int y) {
        return image.getRGB(x, y) & 0xffffff;
    }

    private static void assertColor(int expected, int actual, int tolerance, String what) {
        for (int shift : new int[]{16, 8, 0}) {
            int e = (expected >> shift) & 0xff;
            int a = (actual >> shift) & 0xff;
            assertTrue(Math.abs(e - a) <= tolerance, what + ": expected #" + Integer.toHexString(expected) + " but was #" + Integer.toHexString(actual));
        }
    }

    private static final int WHITE = 0xffffff, RED = 0xff0000, HALF = 0xff8080;

    @Test
    void fadeBlendsInPlaceAndNeverMoves() {
        var page = page(", reveal-effect: fade");
        var start = frame(page, 0);
        var mid = frame(page, 500);
        var end = frame(page, 3000);
        assertColor(WHITE, rgb(start, 170, 100), 0, "start");
        assertColor(HALF, rgb(mid, 170, 100), 3, "midpoint");
        assertColor(RED, rgb(end, 170, 100), 0, "end");
        // the same pixels at the midpoint: nothing outside the final box is painted
        assertColor(WHITE, rgb(mid, LEFT - 3, 100), 0, "left of the box");
        assertColor(WHITE, rgb(mid, LEFT + W + 3, 100), 0, "right of the box");
        assertColor(WHITE, rgb(mid, 170, TOP - 3), 0, "above the box");
        assertColor(WHITE, rgb(mid, 170, TOP + H + 3), 0, "below the box");
    }

    @Test
    void slideRightEntersFromTheLeftOverAQuarterOfItsWidthAndFadesIn() {
        var page = page(", reveal-effect: slide-right");
        var mid = frame(page, 500);
        // at half way it is 12.5 px short of its place and half opaque
        assertColor(HALF, rgb(mid, 170, 100), 3, "body");
        assertColor(HALF, rgb(mid, LEFT - 6, 100), 3, "sticks out on the left");
        assertColor(WHITE, rgb(mid, LEFT + W - 6, 100), 0, "the right edge has not arrived");
        assertColor(WHITE, rgb(frame(page, 0), 170, 100), 0, "start");
        assertColor(RED, rgb(frame(page, 3000), LEFT + W - 1, 100), 0, "end: the right edge is in place");
        assertColor(WHITE, rgb(frame(page, 3000), LEFT - 2, 100), 0, "end: nothing left of the box");
    }

    @Test
    void slideLeftUpAndDownUseTheirOwnAxisAndExtent() {
        // up: enters from below over a quarter of its height, 5 px at half way
        var up = frame(page(", reveal-effect: slide-up"), 500);
        assertColor(WHITE, rgb(up, 170, TOP + 2), 0, "slide-up: the top is not there yet");
        assertColor(HALF, rgb(up, 170, TOP + H + 3), 3, "slide-up: sticks out below");
        var down = frame(page(", reveal-effect: slide-down"), 500);
        assertColor(HALF, rgb(down, 170, TOP - 3), 3, "slide-down: sticks out above");
        assertColor(WHITE, rgb(down, 170, TOP + H - 2), 0, "slide-down: the bottom has not arrived");
        var left = frame(page(", reveal-effect: slide-left"), 500);
        assertColor(HALF, rgb(left, LEFT + W + 6, 100), 3, "slide-left: sticks out on the right");
        assertColor(WHITE, rgb(left, LEFT + 6, 100), 0, "slide-left: the left edge has not arrived");
    }

    @Test
    void theDistanceAndTheEasingComeFromTheStyle() {
        // distance 50 percent of the width: 50 px short at the start of the motion, 25 px at half way
        var far = frame(page(", reveal-effect: slide-right, reveal-distance: 50, reveal-easing: ease-out"), 500);
        // ease-out at 0.5 is 0.75: opacity 0.75, 50 * 0.25 = 12.5 px short
        assertColor(0xff4040, rgb(far, 170, 100), 4, "ease-out opacity");
        assertColor(0xff4040, rgb(far, LEFT - 6, 100), 4, "12.5 px short");
    }

    @Test
    void anInlineEffectOverridesTheClass() {
        String source = "styles { @enter { wipe-duration: 1, reveal-effect: slide-right } }\n"
                + "page(background-color: white) {"
                + " rectangle(class: enter, position: (20, 20), origin: top-left, size: (100px, 40px), background-color: \"#ff0000\")"
                + " rectangle(class: enter, position: (20, 60), origin: top-left, size: (100px, 40px), background-color: \"#ff0000\", reveal-effect: fade) }";
        var page = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))).page(0).get();
        var mid = frame(page, 500);
        assertColor(HALF, rgb(mid, LEFT - 6, 100), 3, "class: slides");
        assertColor(WHITE, rgb(mid, LEFT - 6, 260), 0, "inline fade: stays in its box");
        assertColor(HALF, rgb(mid, 170, 260), 3, "inline fade: half opaque in place");
    }

    @Test
    void thePrintedFrameIsTheFinalLayoutWhateverTheEffect() {
        for (String effect : new String[]{"", ", reveal-effect: fade", ", reveal-effect: slide-up", ", reveal-effect: slide-left"}) {
            var page = page(effect);
            var printed = engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(false).withPrint(true));
            var played = frame(page, 5000);
            for (int y = 0; y < 400; y++) {
                for (int x = 0; x < 600; x++) {
                    assertEquals(rgb(printed, x, y), rgb(played, x, y), "'" + effect + "' at " + x + "," + y);
                }
            }
            assertColor(RED, rgb(printed, 170, 100), 0, "printed");
        }
    }

    /** Bakes one page for the HTML player at 250 ms and returns its json without whitespace. */
    private String bake(String effectProps) throws Exception {
        String src = "page(background-color: white) { rectangle(position: (20, 20), origin: top-left, size: (100px, 40px), "
                + "background-color: \"#ff0000\", wipe-duration: 1" + effectProps + ") }";
        var doc = engine.loadDocument(new ByteArrayInputStream(src.getBytes(StandardCharsets.UTF_8)));
        var renderer = (HtmlStaticDocumentRenderer) engine.newStreamRenderer("html-static").get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(300).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        renderer.setProperty(HtmlStaticDocumentRenderer.PROP_PERIOD, 250);
        renderer.setProperty(HtmlStaticDocumentRenderer.PROP_WIDTH, 400);
        renderer.setProperty(HtmlStaticDocumentRenderer.PROP_PRETTY, Boolean.TRUE);
        NPath folder = NPath.of(Files.createTempDirectory("reveal-motion").toString());
        renderer.writeBundle(doc, folder);
        return new String(folder.resolve("pages/page-001.json").readBytes(), StandardCharsets.UTF_8).replaceAll("\\s+", "");
    }

    @Test
    void theHtmlPlayerReceivesTheStartMidpointAndEndFramesOfASlide() throws Exception {
        String json = bake(", reveal-effect: slide-right");
        // frames at 0, 250, 500, 750 and 1000 ms: nothing but the background, then the rectangle arriving
        assertTrue(json.contains("\"frames\":[{\"t\":0,\"ops\":[{\"$\":0}]},{\"t\":250,\"ops\":[{\"$\":0},{\"$\":2}]}"), json);
        int a = json.indexOf("\"alpha\":0.25");
        int b = json.indexOf("\"alpha\":0.5");
        int c = json.indexOf("\"alpha\":0.75");
        assertTrue(a > 0 && b > a && c > b, "opacity rises with time: " + json);
        // the offsets are the same 25 percent of 100 px, shrinking to nothing: -18.75, -12.5, -6.25
        for (String tx : new String[]{"-18.75,0.0]", "-12.5,0.0]", "-6.25,0.0]"}) {
            assertTrue(json.contains(tx), tx + " " + json);
        }
        // the last frame is the settled rectangle: no alpha, no transform, at the final layout
        assertTrue(json.contains("{\"k\":\"fillRect\",\"x\":80.0,\"y\":60.0,\"width\":100.0,\"height\":40.0,\"paint\":\"#ff0000\"}],"
                + "\"frames\":[{\"t\":0,\"ops\":[{\"$\":0}]},{\"t\":250,\"ops\":[{\"$\":0},{\"$\":2}]},{\"t\":500,\"ops\":[{\"$\":0},{\"$\":4}]},"
                + "{\"t\":750,\"ops\":[{\"$\":0},{\"$\":6}]},{\"t\":1000,\"ops\":[{\"$\":0},{\"$\":7}]}]"), json);
        // after the frames the page declares what the player needs to run them: how long, and that it is animated
        assertTrue(json.contains("\"durationMs\":1000"), json);
        assertTrue(json.contains("\"animated\":true"), json);
        assertTrue(json.endsWith("}"), json);
    }

    @Test
    void theHtmlPlayerFadeKeepsTheBoxStillAndOnlyChangesOpacity() throws Exception {
        String json = bake(", reveal-effect: fade");
        assertTrue(json.contains("\"alpha\":0.25") && json.contains("\"alpha\":0.5") && json.contains("\"alpha\":0.75"), json);
        assertTrue(!json.contains("\"transform\""), "a fade has no translation: " + json);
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
