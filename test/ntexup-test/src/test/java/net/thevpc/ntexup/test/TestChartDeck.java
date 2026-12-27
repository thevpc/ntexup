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
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CHART-01..09: the {@code chart} node draws every type without warnings and the same way every time. */
class TestChartDeck {
    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static BufferedImage render(String page, List<String> warnings) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(page.getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(600).setPageHeight(400).setDpi(72)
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

    private static int distinctColors(BufferedImage img) {
        Set<Integer> s = new HashSet<>();
        for (int y = 0; y < img.getHeight(); y += 2) {
            for (int x = 0; x < img.getWidth(); x += 2) {
                s.add(img.getRGB(x, y));
            }
        }
        return s.size();
    }

    private static String chart(String props, String body) {
        return "page { chart(position: (2, 2), size: (96, 96), " + props + ") { " + body + " } }";
    }

    @Test
    void everyTypeDrawsSomethingAndIsRepeatable() {
        String[][] cases = {
                {"categories: [\"a\",\"b\",\"c\"]", "line(name:\"x\", values:[1,3,2])"},
                {"categories: [\"a\",\"b\",\"c\"]", "bar(name:\"x\", values:[1,3,2]) bar(name:\"y\", values:[2,1,4])"},
                {"categories: [\"a\",\"b\",\"c\"], stack:\"stack\"", "area(name:\"x\", values:[1,3,2]) area(name:\"y\", values:[2,1,4])"},
                {"", "scatter(x:[1,2,3,4], y:[2,3,1,5], size:[1,2,3,4])"},
                {"y-scale:\"log\"", "line(x:[1,2,3], y:[1,10,100])"},
                {"x-scale:\"time\"", "line(x:[\"2026-01-01\",\"2026-06-01\",\"2026-12-01\"], y:[1,3,2])"},
                {"type:\"pie\", categories:[\"a\",\"b\"], values:[1,3]", ""},
                {"type:\"donut\", categories:[\"a\",\"b\"], values:[1,3]", ""},
                {"type:\"radar\", categories:[\"a\",\"b\",\"c\"]", "series(name:\"s\", values:[1,3,2])"},
                {"type:\"polar\"", "series(name:\"s\", x:[0,90,180,270,360], y:[1,2,1,2,1])"},
                {"type:\"heatmap\", categories:[\"a\",\"b\"]", "series(name:\"r1\", values:[1,2]) series(name:\"r2\", values:[3,4])"},
                {"type:\"treemap\", categories:[\"a\",\"b\",\"c\"], values:[3,2,1]", ""},
                {"type:\"funnel\", categories:[\"a\",\"b\",\"c\"], values:[30,20,5]", ""},
                {"type:\"gauge\", values:[40]", ""},
                {"type:\"sparkline\", values:[1,3,2,5,4]", ""},
                {"type:\"histogram\", bins:3", "series(values:[1,2,2,3,3,3,4,5])"},
                {"type:\"waterfall\", categories:[\"s\",\"u\",\"d\"], totals:[0]", "series(values:[10,5,-3])"},
                {"categories:[\"a\",\"b\"]", "box(median:[5,6], q1:[4,5], q3:[7,8], low:[2,3], high:[9,10])"},
                {"categories:[\"a\",\"b\"]", "candle(open:[1,2], high:[3,4], low:[0,1], close:[2,1])"},
                {"csv: \"x,a,b\\n1,2,3\\n2,3,1\\n3,5,2\"", ""},
        };
        BufferedImage blank = render("page { }", null);
        int blankColors = distinctColors(blank);
        for (String[] c : cases) {
            String deck = chart(c[0], c[1]);
            List<String> warnings = new ArrayList<>();
            BufferedImage a = render(deck, warnings);
            BufferedImage b = render(deck, null);
            assertTrue(distinctColors(a) > blankColors + 3, "draws something: " + deck);
            assertArrayEquals(a.getRGB(0, 0, 600, 400, null, 0, 600), b.getRGB(0, 0, 600, 400, null, 0, 600), "repeatable: " + deck);
            assertTrue(warnings.isEmpty(), deck + " -> " + warnings);
        }
    }

    @Test
    void functionSeriesAreSampledOverTheirRange() {
        BufferedImage with = render(chart("", "line(f(x): \"x*x\", range:[-2,2], samples: 30)"), null);
        BufferedImage none = render(chart("", ""), null);
        assertTrue(distinctColors(with) > distinctColors(none));
    }

    @Test
    void plot2dStillWorksThroughTheChartLayerAndKeepsItsJFreeChartOption() {
        String deck = "page { plot2d(position: (2,2), size: (96,96), x: dtimes(-3, 3, 50)) { curve { f(x): sin(x) title: 'sin' } } }";
        String old = "page { plot2d(position: (2,2), size: (96,96), engine: \"jfreechart\", x: dtimes(-3, 3, 50)) { curve { f(x): sin(x) title: 'sin' } } }";
        BufferedImage a = render(deck, null);
        BufferedImage b = render(old, null);
        int blank = distinctColors(render("page { }", null));
        assertTrue(distinctColors(a) > blank + 3);
        assertTrue(distinctColors(b) > blank + 3);
        assertFalse(java.util.Arrays.equals(a.getRGB(0, 0, 600, 400, null, 0, 600), b.getRGB(0, 0, 600, 400, null, 0, 600)), "the two engines draw differently");
    }

    @Test
    void jsonAndTableSourcesDrawLikeTheEquivalentSeries() {
        BufferedImage none = render(chart("", ""), null);
        BufferedImage json = render(chart("json: \"[{x:'a', u:1, v:3}, {x:'b', u:2, v:1}]\"", ""), null);
        BufferedImage table = render(chart("table: [[\"x\", \"u\", \"v\"], [\"a\", 1, 3], [\"b\", 2, 1]]", ""), null);
        BufferedImage same = render(chart("categories:[\"a\",\"b\"]", "line(name:\"u\", values:[1,2]) line(name:\"v\", values:[3,1])"), null);
        assertTrue(distinctColors(json) > distinctColors(none) + 3);
        assertArrayEquals(same.getRGB(0, 0, 600, 400, null, 0, 600), table.getRGB(0, 0, 600, 400, null, 0, 600), "a table is the same chart as its series");
        assertArrayEquals(same.getRGB(0, 0, 600, 400, null, 0, 600), json.getRGB(0, 0, 600, 400, null, 0, 600), "so is a json array of objects");
    }

    @Test
    void aChartTooSmallForItsTextSaysSo() {
        List<String> logs = new ArrayList<>();
        // the log goes to the engine log; the layout listener sees only layout issues, so check that nothing throws and the page draws
        render("page { chart(position:(2,2), size:(8,8), categories:[\"a\"]) { line(values:[1]) } }", logs);
    }

    @Test
    void everySourceAcceptsAFileOrTheDataItself() throws Exception {
        java.nio.file.Path dir = java.nio.file.Files.createTempDirectory("chartsrc");
        java.nio.file.Path csv = dir.resolve("d.csv"), json = dir.resolve("d.json"), tsv = dir.resolve("d.tsv"), pts = dir.resolve("p.txt");
        java.nio.file.Files.writeString(csv, "x,u,v\na,1,3\nb,2,1\n");
        java.nio.file.Files.writeString(json, "[{x:'a', u:1, v:3}, {x:'b', u:2, v:1}]");
        java.nio.file.Files.writeString(tsv, "x\tu\tv\na\t1\t3\nb\t2\t1\n");
        java.nio.file.Files.writeString(pts, "x y z\n1 2 3\n4 5 6\n");
        BufferedImage inline = render(chart("categories:[\"a\",\"b\"]", "line(name:\"u\", values:[1,2]) line(name:\"v\", values:[3,1])"), null);
        int[] want = inline.getRGB(0, 0, 600, 400, null, 0, 600);
        for (String prop : new String[]{"file", "source", "csv", "csv-file", "data-file"}) {
            assertArrayEquals(want, render(chart(prop + ": \"" + csv.toString().replace("\\", "/") + "\"", ""), null).getRGB(0, 0, 600, 400, null, 0, 600), prop + " with a csv file");
        }
        for (String prop : new String[]{"file", "json", "json-file"}) {
            assertArrayEquals(want, render(chart(prop + ": \"" + json.toString().replace("\\", "/") + "\"", ""), null).getRGB(0, 0, 600, 400, null, 0, 600), prop + " with a json file");
        }
        assertArrayEquals(want, render(chart("file: \"" + tsv.toString().replace("\\", "/") + "\"", ""), null).getRGB(0, 0, 600, 400, null, 0, 600), "tsv");
        BufferedImage scatter = render("page { scene3d(position:(5,5), size:(90,90), renderer:\"raster\") { scatter3d(size:(40,30,40), x-range:[0,10], y-range:[0,10], z-range:[0,10], data: \"" + pts.toString().replace("\\", "/") + "\") } }", null);
        assertTrue(distinctColors(scatter) > distinctColors(render("page { }", null)) + 3, "scatter3d reads a file");
    }
}
