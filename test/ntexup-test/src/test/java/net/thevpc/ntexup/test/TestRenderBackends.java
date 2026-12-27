package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.renderer.dump.DumpDocumentRenderer;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRenderer;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Smoke tests that the same connector/decorated deck can be consumed by every
 * non-interactive backend: PDF vector, raster image, HTML and TSON dump.
 */
public class TestRenderBackends {

    private static final String DECK = "page{\n"
            + "  rectangle(name:\"a\", at:(10,10), size:(20,10), background-color:white, draw-contour){\n"
            + "    text(\"A\", at:center)\n"
            + "  }\n"
            + "  rectangle(name:\"b\", at:(70,40), size:(20,10), background-color:white, draw-contour){\n"
            + "    text(\"B\", at:center)\n"
            + "  }\n"
            + "  connector(\"a\", \"b\", end-arrow:simple(), label:\"edge\", flow:dots(count:2))\n"
            + "  quad-curve(from:(10,60), ctrl:(50,80), to:(90,60), label:\"curve\", flow:dots(count:1))\n"
            + "}\n";

    private static final String PADDED_TABLE_DECK = """
            styles {
                @padded {
                    font-size: 5%
                    cell { padding: 1% }
                    header(row: 1, col: 1) { background-color: "#ff0000"; color: "#010203" }
                    header(row: 1, col: 2) { background-color: "#00ff00"; color: "#040506" }
                    header(row: 1, col: 3) { background-color: "#0000ff"; color: "#070809" }
                    cell(row: 1, col: 1) { background-color: "#ff8000"; color: "#0a0b0c" }
                    cell(row: 1, col: 2) { background-color: "#00ff80"; color: "#0d0e0f" }
                    cell(row: 1, col: 3) { background-color: "#8000ff"; color: "#101112" }
                    cell(row: 2, col: 1) { background-color: "#ffff00"; color: "#131415" }
                    cell(row: 2, col: 2) { background-color: "#00ffff"; color: "#161718" }
                    cell(row: 2, col: 3) { background-color: "#ff00ff"; color: "#191a1b" }
                }
            }
            page(background-color: white) {
                table(class: padded, at: (20, 20),
                    header-data: [["H1", "H2", "H3"]],
                    data: [["A1", "A2", "A3"], ["B1", "B2", "B3"]])
            }
            """;

    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @Test
    public void pdfRendererHandlesConnectorsAndDecorations() {
        byte[] bytes = render("pdf");
        assertTrue(bytes.length > 500, "PDF should not be empty, got " + bytes.length + " bytes");
        assertTrue(new String(bytes, 0, 5, StandardCharsets.US_ASCII).equals("%PDF-"),
                "output should be a PDF");
    }

    @Test
    public void layoutCheckIncludesAnonymousComponentsAndSkipsHiddenOnes() {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream("""
                page {
                    rectangle(position:(10,10), origin:top-left, size:(20,20))
                    rectangle(position:(90,90), origin:top-left, size:(20,20))
                    rectangle(position:(95,95), origin:top-left, size:(20,20), visible:false)
                }
                """.getBytes(StandardCharsets.UTF_8)));
        var renderer = (net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig()
                .setPageWidth(600).setPageHeight(400).setDpi(72));
        var warnings = new java.util.ArrayList<Integer>();
        renderer.setOverflowListener((page, placed) -> warnings.add(page));
        renderer.renderImages(doc);
        assertEquals(java.util.List.of(1), warnings);
    }

    @Test
    public void layoutCheckReportsTextCellAndSiblingGeometryWithWinningRules() {
        var warnings = layoutWarnings("""
                styles {
                    @caption { font-size: 19px; text-wrap: wrap }
                    @small(caption) { size: (92px, 16px) }
                    @wide { size: (145px, 32px) }
                }
                page {
                    text("A long caption for two lines", name: "caption", class: small, position: (10, 10), origin: top-left)
                }
                page {
                    grid(2, 1, size: (200px, 100px), at: center) {
                        rectangle(name: "icon", class: wide)
                        text("OK")
                    }
                }
                page {
                    text("First", name: "first", at: center, font-size: 24px)
                    text("Second", name: "second", at: center, font-size: 24px)
                }
                """);
        String report = String.join("\n", warnings);
        assertTrue(report.contains("page 1") && report.contains("caption") && report.contains("content box"), report);
        assertTrue(report.contains("@caption") && report.contains("@small"), report);
        assertTrue(report.contains("page 2") && report.contains("grid cell (row 1, column 1)") && report.contains("@wide"), report);
        assertTrue(report.contains("page 3") && report.contains("first") && report.contains("second")
                && report.contains("overlaps"), report);
        assertEquals(3, warnings.size(), report);
    }

    @Test
    public void recompiledPageKeepsAuthoredTableComponentsInTheirOwnCells() {
        var doc = new DefaultNTxEngine().loadDocument(new ByteArrayInputStream("""
                page { text("A preceding page") }
                page {
                    table(columns:2, draw-grid) {
                        text("Build", rowspan:2, padding:8px)
                        "Compile"
                        "Package"
                        text("Ready for release", colspan:2, color:"#158060")
                    }
                }
                """.getBytes(StandardCharsets.UTF_8)));
        var pages = doc.pages();
        assertEquals(2, pages.size());
        var rows = pages.get(1).compiledPage().children().get(0).children();
        assertEquals(3, rows.size());
        assertEquals(2, rows.get(0).children().size());
        assertEquals(1, rows.get(1).children().size());
        assertEquals(1, rows.get(2).children().size());
        assertEquals("text", rows.get(0).children().get(0).children().get(0).type());
        assertEquals("text", rows.get(2).children().get(0).children().get(0).type());
    }

    @Test
    public void layoutCheckUsesTheActualTableAllocationAfterWeighting() {
        var warnings = layoutWarnings("""
                styles {
                    @tight { columns-weight: [1, 7] }
                }
                page {
                    table(class: tight, at: center, font-size: 16px,
                          header-data: ["ID", "Check"],
                          data: [text("Identifier", name: "label", width: 140px), "Passed"])
                }
                """);
        String report = String.join("\n", warnings);
        assertTrue(report.contains("table cell (row 2, column 1)") && report.contains("label")
                && report.contains("@tight"), report);
    }

    @Test
    public void layoutCheckSkipsHiddenTextAndAllowsDecorativeLayers() {
        var warnings = layoutWarnings("""
                page {
                    rectangle(background-color: navy, size: (90, 90), at: center)
                    text("Foreground", at: center, font-size: 18px)
                    text("Hidden", size: (10px, 5px), at: center, visible: false)
                    text("Footnote", at: bottom, font-size: 12px)
                }
                page {
                    grid(2, 1, size: (320px, 140px), at: center) {
                        text("Owner", at: center, font-size: 14px)
                        text("Reviewer", at: center, font-size: 14px)
                    }
                }
                """);
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    public void layoutCheckExcludesIntentionalOverlaysAndIgnoresBlankCornersBetweenLines() {
        var warnings = layoutWarnings("""
                styles { @overlay { layout: none } }
                page {
                    text("Long heading\\nX", name: "paragraph", position:(10, 10), origin:top-left,
                        width:210px, font-size:20px)
                    text("OK", name:"beside", position:(23, 16), origin:top-left, font-size:14px)
                    text("Overlay", name:"overlay", class: overlay, position:(10, 10), origin:top-left, font-size:18px)
                }
                """);
        assertTrue(warnings.isEmpty(), warnings.toString());
    }

    @Test
    public void layoutCheckIdentifiesOnePairEvenWhenSeveralLinesOverlap() {
        var warnings = layoutWarnings("""
                page {
                    text("First\\nsecond", position:(20,20), origin:top-left, font-size:18px)
                    text("Upper\\nlower", position:(20,20), origin:top-left, font-size:18px)
                }
                """);
        assertEquals(1, warnings.size(), warnings.toString());
        assertTrue(warnings.get(0).contains("overlaps"));
    }

    private static java.util.List<String> layoutWarnings(String source) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var renderer = (net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig()
                .setPageWidth(600).setPageHeight(400).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        var warnings = new java.util.ArrayList<String>();
        renderer.setLayoutWarningListener((page, warning) -> warnings.add("page " + page + " " + warning));
        renderer.renderImages(doc);
        return warnings;
    }

    @Test
    public void rasterRendererHandlesConnectorsAndDecorations() {
        byte[] bytes = render("image");
        assertTrue(bytes.length > 500, "raster image should not be empty, got " + bytes.length + " bytes");
        assertTrue(isPng(bytes), "output should be a PNG");
    }

    @Test
    public void reusableTableClassKeepsEveryPercentageFontCellVisible() throws IOException {
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledDocument doc = engine.loadDocument(new ByteArrayInputStream(
                PADDED_TABLE_DECK.getBytes(StandardCharsets.UTF_8)));
        NTxDocumentStreamRenderer renderer = engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig()
                .setPageWidth(600)
                .setPageHeight(400)
                .setDpi(72)
                .setShowDate(false)
                .setShowFileName(false)
                .setShowPageNumber(false));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.setOutput(out);
        renderer.render(doc);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(out.toByteArray()));

        int[] colors = {
                0xffff0000, 0xff00ff00, 0xff0000ff,
                0xffff8000, 0xff00ff80, 0xff8000ff,
                0xffffff00, 0xff00ffff, 0xffff00ff
        };
        int[] textColors = {
                0xff010203, 0xff040506, 0xff070809,
                0xff0a0b0c, 0xff0d0e0f, 0xff101112,
                0xff131415, 0xff161718, 0xff191a1b
        };
        String[] cells = {
                "header 1/1", "header 1/2", "header 1/3",
                "body 1/1", "body 1/2", "body 1/3",
                "body 2/1", "body 2/2", "body 2/3"
        };
        for (int i = 0; i < colors.length; i++) {
            assertTrue(countColor(image, colors[i]) > 0,
                    cells[i] + " background must remain visible with percentage padding");
            assertTrue(countColor(image, textColors[i]) > 0,
                    cells[i] + " text must remain visible with a percentage font");
        }
    }

    @Test
    public void htmlRendererHandlesConnectorsAndDecorations() {
        byte[] bytes = render("html");
        assertTrue(bytes.length > 500, "HTML package should not be empty, got " + bytes.length + " bytes");
        assertTrue(bytes.length > 4 && bytes[0] == 'P' && bytes[1] == 'K',
                "HTML renderer writes a zip package to a stream");
    }

    @Test
    public void tableRendersModelComponentsAndWrapsChildCells() throws IOException {
        String deck = """
                page(background-color: white) {
                    table(columns: 2, draw-grid, font-size: 16px,
                        header-data: [[text("Item", font-bold), "Status"]],
                        data: [["Model", rectangle(size: (42px, 22px), background-color: "#c02030") { text("A", font-size: 12px) }]],
                        footer-data: [["Total", 3]]) {
                        "Child"
                        rectangle(size: (42px, 22px), background-color: "#2070c0") {
                            text("OK", font-size: 12px, at: center, color: white)
                        }
                        text("Last", color: "#009944")
                    }
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledDocument doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        assertEquals(1, doc.pages().size());
        var table = doc.pages().get(0).compiledPage().children().get(0);
        var rows = table.children();
        assertEquals(5, rows.size());
        assertEquals("rectangle", rows.get(1).children().get(1).children().get(0).type());
        assertEquals("text", rows.get(1).children().get(1).children().get(0).children().get(0).type());
        assertEquals("text", rows.get(2).children().get(0).children().get(0).type());
        assertTrue(rows.get(3).children().get(1).children().isEmpty());
        byte[] pdf = render("pdf", engine, doc);
        assertTrue(pdf.length > 500);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(render("image", engine, doc)));
        assertTrue(countColor(image, 0xffc02030) > 500, "model component");
        assertTrue(countColor(image, 0xff2070c0) > 500, "child component");
        assertTrue(countColor(image, 0xff009944) > 0, "styled child text");
        assertEquals(5, table.children().size());
    }

    @Test
    public void compactGridRendersToPdf() {
        String deck = """
                page {
                    grid(2, 1, grid-fit: both, draw-grid) {
                        text("Name", padding: 6px)
                        text("Status", padding: 6px)
                    }
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        assertTrue(render("pdf", engine, doc).length > 500);
    }

    @Test
    public void componentPropertiesControlCellPlacementAndRendering() throws IOException {
        String deck = """
                page(background-color: white) {
                    table(columns: 3, draw-grid, font-size: 14px,
                        data: [[text("Stage", rowspan: 2, padding: 8px, align: center, background-color: "#eeeecc"),
                                text("Morning", colspan: 2, align: right)],
                               ["Build", "Tests"]]) {
                        rectangle(size: (20px, 10px), colspan: 2, rowspan: 2,
                                  padding: 6px, align: center, background-color: "#208050")
                        "Ready"
                        "Done"
                    }
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledDocument doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var rows = doc.pages().get(0).compiledPage().children().get(0).children();
        assertEquals(4, rows.size());
        var first = rows.get(0).children().get(0);
        assertEquals(2, first.getPropertyValue("rowspan").get().asIntValue().get());
        assertTrue(first.getProperty("padding").isPresent());
        assertEquals(2, rows.get(0).children().size());
        assertEquals(2, rows.get(1).children().get(0).getPropertyValue("col-index").get().asIntValue().get());
        assertEquals(1, rows.get(3).children().size());
        assertEquals(3, rows.get(3).children().get(0).getPropertyValue("col-index").get().asIntValue().get());
        assertTrue(render("pdf", engine, doc).length > 500);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(render("image", engine, doc)));
        assertTrue(countColor(image, 0xff208050) >= 170, "grid must not cut through the centered rectangle");
        assertTrue(countColor(image, 0xffeeeecc) > 900, "text background covers the padded cell");
        // The second row ends above the rectangle. Its first column and
        // the following column define the merged rectangle's horizontal bounds.
        int firstX = image.getWidth();
        int lastX = -1;
        int firstY = image.getHeight();
        int lastY = -1;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) == 0xff208050) {
                    firstX = Math.min(firstX, x);
                    lastX = Math.max(lastX, x);
                    firstY = Math.min(firstY, y);
                    lastY = Math.max(lastY, y);
                }
            }
        }
        int right = lastX + 1;
        while (right < image.getWidth() && image.getRGB(right, firstY) == 0xffffffff) {
            right++;
        }
        assertTrue(firstX >= 6, "left cell padding");
        assertEquals(firstX, right - lastX, 2, "horizontal centering");
        assertEquals(10, lastY - firstY + 1, 1, "shape height");
    }

    @Test
    public void styleInspectionReportsBaseClassSelectorAndInlineWinners() {
        String deck = """
                styles {
                    @base { width: 100px; height: 50px }
                    @card(base) { height: 42px; color: blue }
                    text { color: green }
                }
                page { text("Owner", class: card, padding: 3px) }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var node = doc.pages().get(0).compiledPage().children().get(0);
        var origins = engine.computeStyleOrigins(node);
        assertTrue(origins.get("width").selector().toString().contains("@base"));
        assertTrue(origins.get("height").selector().toString().contains("@card"));
        assertTrue(origins.containsKey("color"), "resolved " + origins.keySet() + " from " + engine.computeProperties(node));
        assertTrue(origins.get("color").selector().toString().contains("text"));
        assertFalse(origins.containsKey("padding"));
        var cfg = new NTxDocumentStreamRendererConfig()
                .setPageWidth(400).setPageHeight(300).setDpi(72);
        var dump = new DumpDocumentRenderer(engine, cfg);
        assertFalse(dump.renderDump(doc).toString().contains("@base"));
        dump.setProperty(DumpDocumentRenderer.PROP_STYLES, true);
        String result = dump.renderDump(doc).toString();
        assertTrue(result.contains("@base"));
        assertTrue(result.contains("@card"));
        assertTrue(result.contains("inline"));
    }

    @Test
    public void roleTableMatchesInlineSizingSpansAndScopedRules() throws IOException {
        String source = """
                styles {
                    @report {
                        columns: 2
                        font-size: 16px
                        cell { padding: 5px }
                        cell(row: even, col: 2) { background-color: "#a7f3d0" }
                    }
                    @stage { rowspan: 2; background-color: "#bfdbfe"; align: center; padding: 9px }
                    @summary { colspan: 2; font-bold; background-color: "#fed7aa" }
                }
                page(background-color: white) {
                    table(%s, draw-grid) {
                        text("Build", %s)
                        "Compile"
                        "Package"
                        text("Complete", %s)
                    }
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        var inline = source.formatted("class: report, columns: 2, font-size: 16px",
                "rowspan: 2, background-color: \"#bfdbfe\", align: center, padding: 9px",
                "colspan: 2, font-bold, background-color: \"#fed7aa\"");
        var roles = source.formatted("class: report", "class: stage", "class: summary");
        var expected = engine.loadDocument(new ByteArrayInputStream(inline.getBytes(StandardCharsets.UTF_8)));
        var actual = engine.loadDocument(new ByteArrayInputStream(roles.getBytes(StandardCharsets.UTF_8)));
        byte[] expectedPng = render("image", engine, expected);
        byte[] actualPng = render("image", engine, actual);
        var image = ImageIO.read(new ByteArrayInputStream(actualPng));
        assertTrue(countColor(image, 0xffa7f3d0) > 100, "role-scoped even body cell");
        assertTrue(countColor(image, 0xffbfdbfe) > 100, "row span");
        assertTrue(countColor(image, 0xfffed7aa) > 100, "column span");
        assertArrayEquals(expectedPng, actualPng);
        var classes = engine.loadDocument(new ByteArrayInputStream(
                roles.replace("class: ", "class:").getBytes(StandardCharsets.UTF_8)));
        assertArrayEquals(expectedPng, render("image", engine, classes));
    }

    @Test
    public void reusableStylesPlaceAndPaintBothModelAndDirectComponents() throws IOException {
        String deck = """
                styles {
                    @baseCell { padding: 8px; align: center }
                    @stage(baseCell) { rowspan: 2; background-color: "#f2db91" }
                    @summary(baseCell) { colspan: 2; background-color: "#158060" }
                }
                page(background-color: white) {
                    table(columns: 2, draw-grid, font-size: 14px,
                          data: [text("Build", class: stage), "Compile", "Package"]) {
                        text("Complete", class: summary, color: white)
                        text("Override", class: summary, colspan: 1, padding: 3px)
                        "Done"
                    }
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var rows = doc.pages().get(0).compiledPage().children().get(0).children();
        assertEquals(4, rows.size());
        assertEquals(1, rows.get(1).children().size());
        assertEquals(2, rows.get(1).children().get(0).getPropertyValue("col-index").get().asIntValue().get());
        assertEquals(1, rows.get(2).children().size());
        assertEquals(2, rows.get(3).children().size());
        assertEquals(3, rows.get(3).children().get(0).getPropertyValue("padding").get().asDoubleValue().get(), 0.01);
        assertTrue(render("pdf", engine, doc).length > 500);
        var image = ImageIO.read(new ByteArrayInputStream(render("image", engine, doc)));
        assertTrue(countColor(image, 0xfff2db91) > 500);
        assertTrue(countColor(image, 0xff158060) > 500);
    }

    @Test
    public void flatTableDataWrapsAtHeaderWidthAndPreservesComponents() throws IOException {
        String deck = """
                page {
                    table(header-data: ["Stage", text("Status", font-bold)],
                          data: ["Build", text("Pass", color: "#16835b"), "Tests"],
                          footer-data: [["Total", 2]])
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var rows = doc.pages().get(0).compiledPage().children().get(0).children();
        assertEquals(4, rows.size());
        assertEquals("header", rows.get(0).getPropertyValue("section").get().asStringValue().get());
        assertEquals(2, rows.get(0).children().size());
        assertEquals("Tests", rows.get(2).children().get(0).getPropertyValue("value").get().asStringValue().get());
        assertTrue(rows.get(2).children().get(1).children().isEmpty());
        assertEquals("footer", rows.get(3).getPropertyValue("section").get().asStringValue().get());
        assertTrue(render("pdf", engine, doc).length > 500);
        var image = ImageIO.read(new ByteArrayInputStream(render("image", engine, doc)));
        assertTrue(countColor(image, 0xff16835b) > 0);
    }

    @Test
    public void tableStyleCanSupplyColumnCountForFlatData() {
        String deck = """
                styles {
                    @pairs { columns: 2 }
                }
                page {
                    table(class: pairs, data: ["A", 1, "B", 2])
                    table(class: pairs, columns: 4, data: ["A", 1, "B", 2])
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var tables = doc.pages().get(0).compiledPage().children();
        assertEquals(2, tables.get(0).children().size());
        assertEquals(1, tables.get(1).children().size());
    }

    @Test
    public void flatDataUsesSpannedHeadersOrExplicitColumnsAndFallsBackToOneRow() {
        String deck = """
                page {
                    table(header-data: [[text("All", colspan: 3)], ["A", "B", "C"]],
                          data: [text("Pair", colspan: 2), 1, 2, 3, 4])
                    table(columns: 2, data: [1, 2, 3])
                    table(data: ["one", "two", "three"])
                    table(header-data: [], data: [])
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var tables = doc.pages().get(0).compiledPage().children();
        var rows = tables.get(0).children();
        assertEquals(4, rows.size());
        assertEquals(2, rows.get(2).children().size());
        assertEquals(3, rows.get(3).children().size());
        assertEquals(2, tables.get(1).children().size());
        assertEquals(1, tables.get(2).children().size());
        assertEquals(3, tables.get(2).children().get(0).children().size());
        assertTrue(tables.get(3).children().isEmpty());
    }

    @Test
    public void childOnlyTableUsesSourceOrderAndEmptyTableHasNoSampleRows() {
        String deck = """
                page {
                    table(columns: 2) {
                        "First"
                        rectangle(size: (32px, 20px))
                        "Third"
                    }
                    table(data: [])
                }
                """;
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledDocument doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var tables = doc.pages().get(0).compiledPage().children();
        var rows = tables.get(0).children();
        assertEquals(2, rows.size());
        assertEquals("rectangle", rows.get(0).children().get(1).children().get(0).type());
        assertEquals("Third", rows.get(1).children().get(0).children().get(0)
                .getPropertyValue("value").get().asStringValue().get());
        assertTrue(tables.get(1).children().isEmpty());
        assertTrue(render("pdf", engine, doc).length > 500);
    }

    private static byte[] render(String type) {
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledDocument doc = engine.loadDocument(
                new ByteArrayInputStream(DECK.getBytes(StandardCharsets.UTF_8)));
        return render(type, engine, doc);
    }

    private static byte[] render(String type, NTxEngine engine, NTxCompiledDocument doc) {
        NTxDocumentStreamRenderer renderer = switch (type) {
            case "pdf" -> engine.newPdfRenderer().get();
            case "html" -> engine.newHtmlRenderer().get();
            case "image" -> engine.newImageRenderer().get();
            default -> engine.newStreamRenderer(type).get();
        };
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig()
                .setPageWidth(400)
                .setPageHeight(300)
                .setDpi(72)
                .setShowDate(false)
                .setShowFileName(false)
                .setShowPageNumber(false));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.setOutput(out);
        renderer.render(doc);
        return out.toByteArray();
    }

    private static boolean isPng(byte[] bytes) {
        return bytes.length > 8
                && (bytes[0] & 0xff) == 0x89
                && bytes[1] == 'P'
                && bytes[2] == 'N'
                && bytes[3] == 'G';
    }

    private static int countColor(BufferedImage image, int color) {
        int count = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if (image.getRGB(x, y) == color) {
                    count++;
                }
            }
        }
        return count;
    }
}
