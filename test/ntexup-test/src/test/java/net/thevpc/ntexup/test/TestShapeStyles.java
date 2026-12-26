package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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

    @Test
    void polygonSidesAndAspectRatioCanBeThemed() {
        assertCascade("polygon", "count: 7, background-color: red", "count: 4");
        String props = "size: (180px, 80px), background-color: red";
        String theme = "styles { @badge { preserve-aspect-ratio: false } }";
        int[] stretched = render("", "hexagon", props + ", preserve-aspect-ratio: false");
        assertFalse(Arrays.equals(stretched, render("", "hexagon", props)));
        assertArrayEquals(stretched, render(theme, "hexagon", props + ", role: badge"));
    }

    @Test
    void sceneCameraAndSolidTransformFollowTheCascade() {
        String scene = """
                page(background-color: white) {
                    scene3d(size:(200px,180px), real-position:(-20,-15,-10), real-size:(40,30,20), %s) {
                        box(position:(-14,-9,-5), size:(28,18,10), background-color: red, %s)
                    }
                }
                """;
        String camera = "camera: \"isometric-z\"";
        String appearance = "scale: (0.78,0.65,0.8), rotate: (15,0,25), mesh-visible: true, mesh-precision: 20";
        String theme = "styles { @view { " + camera + " } @solid { " + appearance + " } }";
        int[] direct = renderDeck(scene.formatted(camera, appearance));
        assertTrue(Arrays.stream(direct).anyMatch(p -> (p & 0xffffff) == 0xff0000));
        assertArrayEquals(direct, renderDeck(theme + scene.formatted("role: view", "class: solid")));
        assertArrayEquals(direct, renderDeck(theme + scene.formatted("class: view", "role: solid")));
        int[] reset = renderDeck(scene.formatted(camera, appearance.replace("(15,0,25)", "(0,0,0)")));
        assertFalse(Arrays.equals(direct, reset));
        assertArrayEquals(reset, renderDeck(theme + scene.formatted("role: view", "role: solid, rotate:(0,0,0)")));
        assertFalse(Arrays.equals(direct, renderDeck(scene.formatted("camera: isometric", appearance))));
    }

    @Test
    void plotInkAndDiagramBoxFollowThemeAndOverride() {
        String plot = "plot2d(x:dtimes(0,10,50), %s) { curve { f(x): x*x } }";
        int[] red = assertStyledBox(plot, "size:(185px,145px), line-color:red, stroke:3", "line-color:blue");
        assertTrue(Arrays.stream(red).anyMatch(pixel -> (pixel & 0xffffff) == 0xff0000));
        String series = plot.replace("curve {", "curve { color: red, stroke: 3,");
        String theme = "styles { @blue { line-color: blue, stroke: 1 } }";
        assertArrayEquals(red, renderDeck(theme + "\npage(background-color: white) { "
                + series.formatted("size:(185px,145px), role:blue") + " }"));
        assertStyledBox("uml(\"Client -> Server : hello\", %s)",
                "size:(210px,125px), background-color: \"#ecfeff\"", "size:(115px,100px)");
    }

    @Test
    void lines3dAppearanceFollowsTheCascade() {
        String[] lines = {
                "line(from:(-14,-9,-5), to:(14,9,5)"
        };
        for (String line : lines) {
            String scene = "page(background-color: white) { scene3d(size:(200px,180px), "
                    + "real-position:(-20,-15,-10), real-size:(40,30,20), camera:\"isometric-z\") { "
                    + line + ", %s) } }";
            int[] direct = renderDeck(scene.formatted("line-color: red, stroke: 4"));
            String theme = "styles { @ink { line-color: red, stroke: 4 } }";
            assertTrue(Arrays.stream(direct).anyMatch(p -> (p & 0xffffff) == 0xff0000), line);
            assertArrayEquals(direct, renderDeck(theme + scene.formatted("role: ink")), line);
            assertArrayEquals(direct, renderDeck(theme + scene.formatted("class: ink")), line);
            assertFalse(Arrays.equals(direct, renderDeck(theme + scene.formatted("role: ink, line-color: blue"))), line);
        }
    }

    @Test
    void imageSizeAndAspectFollowThemeWithTheSameAsset(@TempDir Path dir)
            throws IOException {
        var raster = new BufferedImage(60, 20, BufferedImage.TYPE_INT_RGB);
        var g = raster.createGraphics();
        g.setColor(Color.RED);
        g.fillRect(0, 0, 60, 20);
        g.dispose();
        for (String format : new String[]{"png", "gif", "svg"}) {
            var asset = dir.resolve("sample." + format);
            if ("svg".equals(format)) {
                Files.writeString(asset, """
                        <svg xmlns="http://www.w3.org/2000/svg" width="60" height="20" viewBox="0 0 60 20">
                          <rect width="60" height="20" fill="#ff0000"/>
                        </svg>
                        """);
            } else {
                assertTrue(ImageIO.write(raster, format, asset.toFile()));
            }
            String image = "image(\"" + asset.toUri() + "\", %s)";
            int[] result = assertStyledBox(image, "size:(180px,120px), preserve-aspect-ratio: true",
                    "size:(90px,60px)");
            assertTrue(Arrays.stream(result).filter(c -> (c & 0xffffff) == 0xff0000).count() > 200, format);
        }
    }

    @Test
    void lineFamilyAppearanceFollowsTheCascade() {
        String[] lines = {
                "line(from:(10,10), to:(90,80), %s)",
                "polyline(points:[(10,10),(50,90),(90,20)], %s)",
                "quad-curve(from:(10,10), to:(90,80), ctrl:(80,10), %s)",
                "cubic-curve(from:(10,10), to:(90,80), ctrl1:(80,10), ctrl2:(10,80), %s)"
        };
        for (String line : lines) {
            int[] red = assertStyledBox(line, "line-color: red, stroke: 4", "line-color: blue");
            assertTrue(Arrays.stream(red).anyMatch(p -> (p & 0xffffff) == 0xff0000), line);
        }
    }

    @Test
    void connectorRouteAndArrowFollowTheCascadeWithFixedEndpoints() {
        String deck = """
                page(background-color: white) {
                    rectangle(name:"a", at:(10,10), size:(15,15), background-color:white, draw-contour)
                    rectangle(name:"b", at:(70,60), size:(15,15), background-color:white, draw-contour)
                    connector("a", "b", %s)
                }
                """;
        String props = "via: [(60,20)], route: \"orthogonal\", bend-radius: 4, end-arrow: simple(), line-color: red, stroke: 3";
        String theme = "styles { @wire { " + props + " } }";
        int[] direct = renderDeck(deck.formatted(props));
        assertTrue(Arrays.stream(direct).anyMatch(p -> (p & 0xffffff) == 0xff0000));
        assertFalse(Arrays.equals(direct, renderDeck(deck.formatted("route: \"straight\", " + props.replace("route: \"orthogonal\", ", "")))));
        assertArrayEquals(direct, renderDeck(theme + deck.formatted("role: wire")));
        assertArrayEquals(direct, renderDeck(theme + deck.formatted("class: wire")));
        assertFalse(Arrays.equals(direct, renderDeck(theme + deck.formatted("role: wire, route: \"straight\""))));
    }

    @Test
    void basicShapesAppearanceFollowsTheCascade() {
        for (String shape : new String[]{"rectangle", "square", "circle", "ellipse", "triangle", "rhombus",
                "trapezoid", "parallelogram", "pentagon", "hexagon", "heptagon", "octagon", "nonagon",
                "decagon"}) {
            assertCascade(shape, "background-color: red, stroke: 3, draw-contour: true, line-color: blue",
                    "background-color: green");
        }
    }

    @Test
    void arcAndArrowAppearanceFollowTheCascade() {
        for (String shape : new String[]{"arc(size:(160px,120px), from:20, to:250", "arrow(from:(10,10), to:(90,80)"}) {
            int[] red = assertStyledBox(shape + ", %s)", "line-color: red, stroke: 4", "line-color: blue");
            assertTrue(Arrays.stream(red).anyMatch(p -> (p & 0xffffff) == 0xff0000), shape);
        }
    }

    @Test
    void solids3dAppearanceFollowsTheCascade() {
        String[] solids = {
                "prism(position:(-14,-9,-5), region:[(0,0),(28,0),(28,18),(0,18)], thickness:10",
                "pyramid(position:(-14,-9,-5), size:(28,18,10)",
                "uvsphere(position:(-14,-9,-5), size:(28,18,10)"
        };
        for (String solid : solids) {
            String scene = "page(background-color: white) { scene3d(size:(200px,180px), "
                    + "real-position:(-20,-15,-10), real-size:(40,30,20), camera:\"isometric-z\") { "
                    + solid + ", background-color: red, %s) } }";
            String theme = "styles { @solid { rotate: (15,0,25), scale: (0.8,0.7,0.8) } }";
            int[] direct = renderDeck(scene.formatted("rotate: (15,0,25), scale: (0.8,0.7,0.8)"));
            assertTrue(Arrays.stream(direct).anyMatch(p -> (p & 0xffffff) == 0xff0000), solid);
            assertArrayEquals(direct, renderDeck(theme + scene.formatted("role: solid")), solid);
            assertArrayEquals(direct, renderDeck(theme + scene.formatted("class: solid")), solid);
            assertFalse(Arrays.equals(direct, renderDeck(theme + scene.formatted("role: solid, rotate: (0,0,0)"))), solid);
        }
    }

    @Test
    void otherDiagramTypesFollowSizeFromTheCascade() {
        String[][] diagrams = {
                {"mindmap", "* root\n** child"},
                {"wbs", "* root\n** child"},
                {"regex", "a(b|c)*"},
                {"gantt", "[Task] lasts 5 days"},
                {"ebnf", "a = b, c;"},
                {"chen", "entity A {\n a : INTEGER <<key>>\n}\nentity B {\n b\n}\nA -1- B"},
                {"nwdiag", "network dmz {\n web01 [address = \"10.0.0.1\"];\n}"},
                {"wireframe", "{\n[OK]\n}"},
                {"ditaa", "+--+\n|  |\n+--+"}
        };
        for (String[] d : diagrams) {
            // real line breaks: an escaped \n would reach PlantUML as one line and give its random error page
            assertStyledBox(d[0] + "(%s, \"\"\"\n" + d[1] + "\n\"\"\")", "size:(210px,125px), background-color: \"#ecfeff\"", "size:(115px,100px)");
        }
    }

    @Test
    void polygonTriangleAndHelix3dFollowTheCascade() {
        String[] elements = {
                "polygon(points:[(-14,-9,-5),(14,-9,-5),(14,9,5),(-14,9,5)], background-color: red, line-color: red",
                "triangle(points:[(-14,-9,-5),(14,-9,-5),(0,9,5)], background-color: red, line-color: red",
                "helix(position:(0,-9,0), size:(0,18,0), turns:3, line-color: red, stroke: 3"
        };
        for (String element : elements) {
            String scene = "page(background-color: white) { scene3d(size:(200px,180px), "
                    + "real-position:(-20,-15,-10), real-size:(40,30,20), camera:\"isometric-z\") { "
                    + element + ", %s) } }";
            String theme = "styles { @solid { rotate: (15,0,25), scale: (0.8,0.7,0.8) } }";
            int[] direct = renderDeck(scene.formatted("rotate: (15,0,25), scale: (0.8,0.7,0.8)"));
            assertArrayEquals(direct, renderDeck(scene.formatted("rotate: (15,0,25), scale: (0.8,0.7,0.8)")), element);
            assertTrue(Arrays.stream(direct).anyMatch(p -> (p & 0xffffff) == 0xff0000), element);
            assertArrayEquals(direct, renderDeck(theme + scene.formatted("role: solid")), element);
            assertArrayEquals(direct, renderDeck(theme + scene.formatted("class: solid")), element);
            assertFalse(Arrays.equals(direct, renderDeck(theme + scene.formatted("role: solid, rotate: (0,0,0)"))), element);
        }
    }

    @Test
    void connectorFlowStaticFrameFollowsTheCascade() {
        String deck = """
                page(background-color: white) {
                    rectangle(name:"a", at:(10,40), size:(15,15), background-color:white, draw-contour)
                    rectangle(name:"b", at:(80,40), size:(15,15), background-color:white, draw-contour)
                    connector("a", "b", line-color: gray, %s)
                }
                """;
        String flow = "flow: dots(count:3, size:5, period:2, color:red)";
        String theme = "styles { @pulse { " + flow + " } }";
        int[] direct = renderDeck(deck.formatted(flow));
        assertTrue(Arrays.stream(direct).anyMatch(p -> (p & 0xffffff) == 0xff0000), "flow dots should paint");
        assertFalse(Arrays.equals(direct, renderDeck(deck.formatted(""))));
        assertArrayEquals(direct, renderDeck(theme + deck.formatted("role: pulse")));
        assertArrayEquals(direct, renderDeck(theme + deck.formatted("class: pulse")));
        int[] blue = renderDeck(theme + deck.formatted("role: pulse, flow: dots(count:3, size:5, period:2, color:blue)"));
        assertFalse(Arrays.equals(direct, blue));
        assertTrue(Arrays.stream(blue).noneMatch(p -> (p & 0xffffff) == 0xff0000));
    }

    private int[] assertStyledBox(String component, String props, String override) {
        String theme = "styles { @demo { " + props + " } }";
        String page = "\npage(background-color: white) { " + component + " }";
        int[] direct = renderDeck(page.formatted(props));
        assertArrayEquals(direct, renderDeck(page.formatted(props)), "nondeterministic: " + component);
        assertArrayEquals(direct, renderDeck(theme + page.formatted("role: demo")), component);
        assertArrayEquals(direct, renderDeck(theme + page.formatted("class: demo")), component);
        int[] changed = renderDeck(theme + page.formatted("role: demo, " + override));
        assertFalse(Arrays.equals(direct, changed), component);
        return direct;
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
        String source = styles + "\npage(background-color: white) { " + shape
                + "(size: (160px, 160px)" + (properties.isEmpty() ? "" : ", " + properties) + ") }";
        return renderDeck(source);
    }

    private int[] renderDeck(String source) {
        var engine = new DefaultNTxEngine();
        var page = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)))
                .page(0).get();
        var image = engine.renderImage(page, new NTxNodeRendererConfig(240, 240).withPrint(true));
        return image.getRGB(0, 0, image.getWidth(), image.getHeight(), null, 0, image.getWidth());
    }
}
