package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** FLOW-01 / CLOCK-01: marker shapes, one-shot packets, and the clock variables in static output. */
class TestFlowMarkers {
    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static BufferedImage render(String source) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(200).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        try { return javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(renderer.renderImages(doc).get(0))); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    private static int[] pixels(BufferedImage img) {
        return img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth());
    }

    private static String line(String flow) {
        return "page { line(from: (10, 50), to: (90, 50), line-color: black" + (flow.isEmpty() ? "" : ", flow: " + flow) + ") }";
    }

    @Test
    void everyMarkerShapeDrawsSomethingAndTheyDiffer() {
        int[] plain = pixels(render(line("")));
        int[][] shapes = new int[5][];
        String[] names = {"circle", "square", "diamond", "packet", "arrow"};
        for (int i = 0; i < names.length; i++) {
            shapes[i] = pixels(render(line("dots(count: 1, size: 3, shape: \"" + names[i] + "\", color: red)")));
            assertFalse(java.util.Arrays.equals(plain, shapes[i]), names[i] + " draws a marker");
        }
        for (int i = 1; i < names.length; i++) {
            assertFalse(java.util.Arrays.equals(shapes[0], shapes[i]), names[i] + " differs from the round marker");
        }
    }

    @Test
    void oncePacketsAreShownMidFlightInStaticOutputAndRepeatably() {
        int[] plain = pixels(render(line("")));
        int[] a = pixels(render(line("dots(count: 2, size: 3, once, color: red)")));
        int[] b = pixels(render(line("dots(count: 2, size: 3, once, color: red)")));
        assertArrayEquals(a, b, "static output is identical on every render");
        assertFalse(java.util.Arrays.equals(plain, a), "the packets are visible in static output");
    }

    @Test
    void clockVariablesAreZeroInStaticOutput() {
        // the box is 100 high (the whole page) only if both clocks are 0; the pixel is in its lower half
        String box = "page { rectangle(position: (0, 0), size: (100, %s), background-color: black) }";
        assertTrue((render(String.format(box, "50")).getRGB(200, 150) & 0xFFFFFF) != 0, "control: a half-high box leaves the lower half white");
        assertTrue((render(String.format(box, "100")).getRGB(200, 150) & 0xFFFFFF) == 0, "control: a full box covers it");
        assertTrue((render(String.format(box, "100 - clock * 1000 - stepClock * 1000")).getRGB(200, 150) & 0xFFFFFF) == 0, "both clocks are 0 in static output");
    }
}
