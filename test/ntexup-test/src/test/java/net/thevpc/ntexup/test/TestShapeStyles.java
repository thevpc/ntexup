package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class TestShapeStyles {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @Test
    void cylinderFacesAndSegmentsFollowTheCascade() {
        assertCascade("cylinder", "background-color: \"#336699\", top-color: red, "
                + "ellipse-height: 25, segment-count: 3, stroke: 3", "top-color: green");
    }

    @Test
    void donutGeometryAndPaletteFollowTheCascade() {
        assertCascade("donut", "inner-radius: 70, start-angle: 35, extent-angle: 245, "
                + "dash: 8, slice-count: 4, colors: [\"red\", \"blue\"]", "inner-radius: 25");
    }

    @Test
    void weightedSlicesKeepTheirProportionsInBothShapes() {
        for (String shape : new String[]{"donut", "pie"}) {
            String props = "slices: [3, 1], colors: [\"red\", \"blue\"]";
            assertCascade(shape, props, "slices: [1, 3]");
            int[] pixels = render("", shape, props);
            long red = Arrays.stream(pixels).filter(p -> p == 0xffff0000).count();
            long blue = Arrays.stream(pixels).filter(p -> p == 0xff0000ff).count();
            assertTrue(blue > 0);
            assertEquals(3.0, (double) red / blue, 0.08, shape);
        }
    }

    private void assertCascade(String shape, String properties, String override) {
        String styles = "styles { @sample { " + properties + " } }";
        int[] direct = render("", shape, properties);
        assertFalse(Arrays.equals(render("", shape, ""), direct), shape);
        assertArrayEquals(direct, render(styles, shape, "class: sample"), shape);
        assertArrayEquals(direct, render(styles, shape, "role: sample"), shape);
        int[] changed = render(styles, shape, "role: sample, " + override);
        assertFalse(Arrays.equals(direct, changed), override);
        assertArrayEquals(render(styles, shape, "class: sample, " + override), changed);
    }

    private int[] render(String styles, String shape, String properties) {
        var engine = new DefaultNTxEngine();
        String source = styles + "\npage(background-color: white) { " + shape
                + "(size: (160px, 160px)" + (properties.isEmpty() ? "" : ", " + properties) + ") }";
        var page = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)))
                .page(0).get();
        var image = engine.renderImage(page, new NTxNodeRendererConfig(240, 240).withPrint(true));
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }
}
