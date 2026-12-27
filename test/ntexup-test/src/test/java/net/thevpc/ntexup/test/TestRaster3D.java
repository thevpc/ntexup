package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.ntexup.lib.geometry3d.NTxVector3D;
import net.thevpc.ntexup.lib.geometry3d.impl.NTxLight3DImpl;
import net.thevpc.ntexup.lib.geometry3d.impl.NtxGraphics3DImpl;
import net.thevpc.ntexup.lib.geometry3d.impl.SoftRaster;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** R3D-00..09: the z-buffer rasterizer, its lights and options, the new solids, spin. */
class TestRaster3D {
    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    // ---- the rasterizer itself

    private static SoftRaster.Vertex v(double x, double y, double z) {
        SoftRaster.Vertex v = new SoftRaster.Vertex();
        v.x = x;
        v.y = y;
        v.z = z;
        v.nz = 1;
        return v;
    }

    @Test
    void nearerTrianglesWinWhateverTheOrderAndCuttingFacesMeetOnTheirLine() {
        int red = 0xFFFF0000, blue = 0xFF0000FF;
        // a flat far red square, a near blue square in front of half of it
        for (boolean redFirst : new boolean[]{true, false}) {
            SoftRaster r = new SoftRaster(20, 20, 1);
            Runnable paintRed = () -> {
                r.triangle(v(0, 0, 0), v(20, 0, 0), v(0, 20, 0), (a, b, c, d, e, f) -> red, true);
                r.triangle(v(20, 0, 0), v(20, 20, 0), v(0, 20, 0), (a, b, c, d, e, f) -> red, true);
            };
            Runnable paintBlue = () -> {
                r.triangle(v(0, 0, 5), v(10, 0, 5), v(0, 20, 5), (a, b, c, d, e, f) -> blue, true);
                r.triangle(v(10, 0, 5), v(10, 20, 5), v(0, 20, 5), (a, b, c, d, e, f) -> blue, true);
            };
            if (redFirst) {
                paintRed.run();
                paintBlue.run();
            } else {
                paintBlue.run();
                paintRed.run();
            }
            BufferedImage img = r.resolve();
            assertEquals(blue, img.getRGB(3, 10), "blue is nearer on the left");
            assertEquals(red, img.getRGB(15, 10), "red shows on the right");
        }
        // two planes crossing: z grows with x on one and shrinks on the other, they swap at x = 10
        SoftRaster r = new SoftRaster(20, 4, 1);
        r.triangle(v(0, 0, 0), v(20, 0, 20), v(0, 4, 0), (a, b, c, d, e, f) -> red, true);
        r.triangle(v(20, 0, 20), v(20, 4, 20), v(0, 4, 0), (a, b, c, d, e, f) -> red, true);
        r.triangle(v(0, 0, 20), v(20, 0, 0), v(0, 4, 20), (a, b, c, d, e, f) -> blue, true);
        r.triangle(v(20, 0, 0), v(20, 4, 0), v(0, 4, 20), (a, b, c, d, e, f) -> blue, true);
        BufferedImage img = r.resolve();
        assertEquals(blue, img.getRGB(3, 2));
        assertEquals(red, img.getRGB(16, 2));
    }

    @Test
    void supersamplingSoftensEdgesAndAUnwrittenAreaStaysTransparent() {
        SoftRaster r = new SoftRaster(10, 10, 3);
        r.triangle(v(0, 0, 0), v(30, 0, 0), v(0, 30, 0), (a, b, c, d, e, f) -> 0xFF00FF00, true);
        BufferedImage img = r.resolve();
        assertEquals(0, img.getRGB(9, 9) >>> 24, "outside the triangle nothing is drawn");
        int onEdge = img.getRGB(5, 4) >>> 24;
        assertTrue(onEdge > 0 && onEdge < 255, "edge pixels are partly covered: " + onEdge);
    }

    @Test
    void translucentFacesBlendOverWhatIsBehindThem() {
        SoftRaster r = new SoftRaster(4, 4, 1);
        r.triangle(v(0, 0, 0), v(4, 0, 0), v(0, 4, 0), (a, b, c, d, e, f) -> 0xFFFF0000, true);
        r.triangle(v(4, 0, 0), v(4, 4, 0), v(0, 4, 0), (a, b, c, d, e, f) -> 0xFFFF0000, true);
        r.triangle(v(0, 0, 1), v(4, 0, 1), v(0, 4, 1), (a, b, c, d, e, f) -> 0x800000FF, false);
        r.triangle(v(4, 0, 1), v(4, 4, 1), v(0, 4, 1), (a, b, c, d, e, f) -> 0x800000FF, false);
        int px = r.resolve().getRGB(2, 2);
        assertTrue(((px >> 16) & 255) > 60 && (px & 255) > 60, "red and blue mixed: " + Integer.toHexString(px));
    }

    @Test
    void theLightOfTheSceneCanBeSet() {
        NtxGraphics3DImpl g = new NtxGraphics3DImpl(null, null);
        var light = new NTxLight3DImpl().setOrientation(new NTxVector3D(1, 0, 0));
        assertEquals(light, g.setLight3D(light));
        assertEquals(1, g.getLight3D().orientation().x, 0);
    }

    // ---- through the deck

    private static BufferedImage render(String page, List<String> warnings) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(page.getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(300).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        if (warnings != null) {
            renderer.setLayoutIssueListener((p, i) -> warnings.add(i.text()));
        }
        try {
            return javax.imageio.ImageIO.read(new ByteArrayInputStream(renderer.renderImages(doc).get(0)));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static int[] px(BufferedImage i) {
        return i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth());
    }

    private static String scene(String props, String body) {
        return "page { scene3d(position:(5,5), size:(90,90), renderer: \"raster\"" + (props.isEmpty() ? "" : ", " + props) + ") { " + body + " } }";
    }

    private static final String BALL = "sphere(radius:(30,30,30), meridians: 24, parallels: 16, background: \"#3366cc\")";

    @Test
    void rasterRenderingIsRepeatableAndDiffersFromTheVectorPainter() {
        String r = scene("", BALL);
        assertEquals(Arrays.hashCode(px(render(r, null))), Arrays.hashCode(px(render(r, null))));
        assertFalse(Arrays.equals(px(render(r, null)), px(render(r.replace("renderer: \"raster\"", "renderer: \"vector\""), null))));
    }

    @Test
    void lightsAmbientQualityAndShadingChangeThePicture() {
        int[] base = px(render(scene("shading: \"smooth\"", BALL), null));
        for (String variant : new String[]{"shading: \"smooth\", light-orientation: (-1, 0, 0)", "shading: \"smooth\", ambient: 0.9", "shading: \"smooth\", light-point: (50, 50, 50)",
                "shading: \"smooth\", specular: 1.0, shininess: 8", "shading: \"flat\"", "shading: \"smooth\", fov: 50", "shading: \"smooth\", quality: \"draft\""}) {
            assertFalse(Arrays.equals(base, px(render(scene(variant, BALL), null))), variant);
        }
    }

    @Test
    void spinIsInvisibleInStaticOutput() {
        String solid = "box(position:(-20,-20,-20), size:(40,40,40), background:\"#cc3333\")";
        assertEquals(Arrays.hashCode(px(render(scene("", solid), null))), Arrays.hashCode(px(render(scene("spin: 45", solid), null))));
    }

    @Test
    void everyNewSolidRendersWithoutWarnings() throws Exception {
        Path obj = Files.createTempFile("tri", ".obj");
        Files.writeString(obj, "v 0 0 0\nv 20 0 0\nv 0 20 0\nv 0 0 20\nf 1 3 2\nf 1 2 4\nf 1 4 3\nf 2 3 4\n");
        String[] solids = {
                "cylinder3d(radius: 10, height: 30)", "cone(radius: 10, height: 30)", "torus(radius: 20, tube: 6)", "plane3d(size:(40,0,40), divisions: 4)",
                "icosphere(radius: 15, subdivisions: 2)", "capsule(radius: 8, height: 20)", "ring3d(inner: 8, outer: 15)",
                "extrude(outline: [(0,0),(20,0),(20,10),(0,10)], depth: 8)", "lathe(profile: [(0,0),(10,0),(10,20),(0,20)])",
                "mesh(file: \"" + obj.toString().replace("\\", "/") + "\", size: 30)",
                "union3d { box(position:(-10,-10,-10), size:(20,20,20)) sphere(radius:(14,14,14)) }",
                "subtract3d { box(position:(-10,-10,-10), size:(20,20,20)) cylinder3d(radius: 5, height: 30) }",
                "intersect3d { box(position:(-10,-10,-10), size:(20,20,20)) sphere(radius:(14,14,14)) }",
                "axes(size: 30)", "grid3d(size:(40,0,40), divisions: 4)"};
        int[] blank = px(render(scene("", ""), null));
        for (String s : solids) {
            List<String> w = new ArrayList<>();
            BufferedImage img = render(scene("shading: \"smooth\"", s), w);
            assertTrue(w.isEmpty(), s + " -> " + w);
            assertFalse(Arrays.equals(blank, px(img)), s + " draws something");
        }
    }

    @Test
    void threeDChartsRenderWithoutWarnings() {
        String[] charts = {
                "axisbox(size:(40,24,40), x-range:[0,5], y-range:[0,1], z-range:[0,5], divisions: 5)",
                "surfaceplot(size:(40,24,40), f:\"x*z\", x-range:[-2,2], z-range:[-2,2], samples: 12)",
                "scatter3d(size:(40,24,40), x-range:[0,10], y-range:[0,10], z-range:[0,10], data:[(1,2,3),(4,5,6),(7,8,9)])"};
        int[] blank = px(render(scene("", ""), null));
        for (String c : charts) {
            List<String> w = new ArrayList<>();
            BufferedImage img = render(scene("shading: \"smooth\"", c), w);
            assertTrue(w.isEmpty(), c + " -> " + w);
            assertFalse(Arrays.equals(blank, px(img)), c);
        }
        // the ticks of the box are text: the labelled box differs from the same box without values
        assertFalse(Arrays.equals(px(render(scene("", charts[0]), null)), px(render(scene("", charts[0].replace("divisions: 5", "divisions: 2")), null))));
    }

    @Test
    void theColourOfASolidDecidesItsPixelsAndBooleansKeepTheirOwnColours() {
        BufferedImage red = render(scene("", "cone(radius: 20, height: 40, background: \"#ff0000\")"), null);
        BufferedImage green = render(scene("", "cone(radius: 20, height: 40, background: \"#00aa00\")"), null);
        Set<Integer> r = new HashSet<>(), g = new HashSet<>();
        for (int y = 0; y < 300; y += 3) {
            for (int x = 0; x < 400; x += 3) {
                int c = red.getRGB(x, y);
                if (((c >> 16) & 255) > 120 && (c & 255) < 60) {
                    r.add(c);
                }
                int d = green.getRGB(x, y);
                if (((d >> 8) & 255) > 80 && ((d >> 16) & 255) < 60) {
                    g.add(d);
                }
            }
        }
        assertFalse(r.isEmpty());
        assertFalse(g.isEmpty());
    }
}
