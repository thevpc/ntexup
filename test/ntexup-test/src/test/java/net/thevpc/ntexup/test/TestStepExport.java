package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * EXPORT-02: opt-in static export of each reveal step. The default is unchanged (the finished page); with the
 * opt-in, a page that builds is exported once per step, in order, the last step being the finished page.
 * Page 1 builds in three states (groups 1 and 3: a gap in the numbers makes no empty step); page 2 does not build.
 */
class TestStepExport {
    private static final String DECK = "page(background-color: white) {\n"
            + "  rectangle(position: (10, 20), origin: top-left, size: (100px, 40px), background-color: \"#ff0000\", reveal-step: 1)\n"
            + "  rectangle(position: (40, 20), origin: top-left, size: (100px, 40px), background-color: \"#0000ff\", reveal-step: 3)\n"
            + "}\n"
            + "page(background-color: white) { rectangle(position: (10, 20), origin: top-left, size: (100px, 40px), background-color: \"#00aa00\") }\n";
    // red box centre (110, 100), blue box centre (290, 100) on a 600 x 400 page at 72 dpi

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private final DefaultNTxEngine engine = new DefaultNTxEngine();

    private NTxCompiledDocument load(String source) {
        return engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
    }

    private static NTxDocumentStreamRendererConfig config(boolean steps) {
        return new NTxDocumentStreamRendererConfig().setPageWidth(600).setPageHeight(400).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false).setExportSteps(steps);
    }

    private Path export(String source, boolean steps) throws Exception {
        Path dir = Files.createTempDirectory("step-export");
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(config(steps));
        renderer.renderImages(load(source), NPath.of(dir.toString()));
        return dir;
    }

    private static List<String> names(Path dir) throws Exception {
        try (Stream<Path> files = Files.list(dir)) {
            return files.map(p -> p.getFileName().toString()).sorted().toList();
        }
    }

    private static int rgb(Path dir, String name, int x, int y) throws Exception {
        BufferedImage img = ImageIO.read(dir.resolve(name).toFile());
        return img.getRGB(x, y) & 0xffffff;
    }

    @Test
    void theDefaultExportIsTheFinishedPageOnly() throws Exception {
        Path dir = export(DECK, false);
        assertEquals(List.of("page-01.png", "page-02.png"), names(dir));
        assertEquals(0xff0000, rgb(dir, "page-01.png", 110, 100));
        assertEquals(0x0000ff, rgb(dir, "page-01.png", 290, 100), "both groups are there");
    }

    @Test
    void withTheOptInEachStepIsAPageInThePresentationOrder() throws Exception {
        Path dir = export(DECK, true);
        assertEquals(List.of("page-01-step-01.png", "page-01-step-02.png", "page-01-step-03.png", "page-02.png"), names(dir),
                "groups 0, 1 and 3: the gap in the numbers makes no empty step; a page that does not build keeps its name");
        assertEquals(0xffffff, rgb(dir, "page-01-step-01.png", 110, 100), "before any click");
        assertEquals(0xffffff, rgb(dir, "page-01-step-01.png", 290, 100));
        assertEquals(0xff0000, rgb(dir, "page-01-step-02.png", 110, 100), "after the first click");
        assertEquals(0xffffff, rgb(dir, "page-01-step-02.png", 290, 100), "group 3 is still hidden");
        assertEquals(0xff0000, rgb(dir, "page-01-step-03.png", 110, 100), "earlier steps stay shown");
        assertEquals(0x0000ff, rgb(dir, "page-01-step-03.png", 290, 100));
    }

    @Test
    void theLastStepIsExactlyTheDefaultFinishedPage() throws Exception {
        byte[] defaultBytes = Files.readAllBytes(export(DECK, false).resolve("page-01.png"));
        byte[] last = Files.readAllBytes(export(DECK, true).resolve("page-01-step-03.png"));
        assertArrayEquals(defaultBytes, last, "the final-state default is the last step, byte for byte");
        byte[] plainDefault = Files.readAllBytes(export(DECK, false).resolve("page-02.png"));
        byte[] plainSteps = Files.readAllBytes(export(DECK, true).resolve("page-02.png"));
        assertArrayEquals(plainDefault, plainSteps, "a page that does not build is unchanged by the option");
    }

    @Test
    void aSequenceFromAStyleGivesOneStepPerRowAndLabelsNameThem() throws Exception {
        String deck = "styles { @lesson { reveal-children: step } }\n"
                + "page(background-color: white) { group(class: lesson, position: (0, 0), size: (100, 100), origin: top-left) {\n"
                + "  rectangle(position: (10, 20), origin: top-left, size: (100px, 40px), background-color: \"#ff0000\")\n"
                + "  rectangle(position: (40, 20), origin: top-left, size: (100px, 40px), background-color: \"#0000ff\")\n"
                + "  rectangle(position: (70, 20), origin: top-left, size: (100px, 40px), background-color: \"#00aa00\") } }\n";
        Path dir = export(deck, true);
        assertEquals(List.of("page-01-step-01.png", "page-01-step-02.png", "page-01-step-03.png", "page-01-step-04.png"), names(dir),
                "three children, three clicks, four states");
        assertEquals(0xffffff, rgb(dir, "page-01-step-01.png", 110, 100));
        assertEquals(0x00aa00, rgb(dir, "page-01-step-04.png", 470, 100));
    }

    private Path sheets(boolean steps) throws Exception {
        Path dir = Files.createTempDirectory("step-sheets");
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(config(steps).setGridX(2).setGridY(2));
        renderer.setProperty(ImageDocumentRenderer.PROP_LABELS, Boolean.TRUE);
        renderer.renderImages(load(DECK), NPath.of(dir.toString()));
        return dir;
    }

    @Test
    void stepsInsideAnotherStepsContentAreExportedToo() throws Exception {
        // the inner two rectangles only exist visually after their parent group's click, yet they are steps 3 and 4
        String deck = "styles { @build { reveal-children: step } }\n"
                + "page(background-color: white) { group(class: build, position: (0, 0), size: (100, 100), origin: top-left) {\n"
                + "  rectangle(position: (10, 20), origin: top-left, size: (100px, 40px), background-color: \"#ff0000\")\n"
                + "  group(class: build, position: (0, 0), size: (100, 100), origin: top-left) {\n"
                + "    rectangle(position: (40, 20), origin: top-left, size: (100px, 40px), background-color: \"#0000ff\")\n"
                + "    rectangle(position: (70, 20), origin: top-left, size: (100px, 40px), background-color: \"#00aa00\") } } }\n";
        Path dir = export(deck, true);
        assertEquals(5, names(dir).size(), "initial state, then four clicks: " + names(dir));
        assertEquals(0xffffff, rgb(dir, "page-01-step-03.png", 290, 100), "after the group's click its first child is not there yet");
        assertEquals(0x0000ff, rgb(dir, "page-01-step-04.png", 290, 100));
        assertEquals(0x00aa00, rgb(dir, "page-01-step-05.png", 470, 100));
    }

    @Test
    void labelledContactSheetsHoldEveryStepAndCaptionThem() throws Exception {
        // four exported pages fill one 2 x 2 sheet; without steps the two slides leave two cells empty
        Path withSteps = sheets(true);
        Path plain = sheets(false);
        assertEquals(List.of("sheet-01.png"), names(withSteps));
        assertEquals(List.of("sheet-01.png"), names(plain));
        BufferedImage a = ImageIO.read(withSteps.resolve("sheet-01.png").toFile());
        BufferedImage b = ImageIO.read(plain.resolve("sheet-01.png").toFile());
        assertEquals(a.getWidth(), b.getWidth());
        assertFalse(Arrays.equals(Files.readAllBytes(withSteps.resolve("sheet-01.png")), Files.readAllBytes(plain.resolve("sheet-01.png"))),
                "the step sheet shows the four states, the default sheet two slides");
    }

    private byte[] pdf(boolean steps) {
        var renderer = engine.newStreamRenderer("pdf").get();
        renderer.setStreamRendererConfig(config(steps));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.setOutput(out);
        renderer.render(load(DECK));
        return out.toByteArray();
    }

    @Test
    void thePdfGetsOnePagePerStepAndNamesEachStepOnItsPage() throws Exception {
        try (PDDocument doc = Loader.loadPDF(pdf(false))) {
            assertEquals(2, doc.getNumberOfPages(), "default: one page per slide");
        }
        try (PDDocument doc = Loader.loadPDF(pdf(true))) {
            assertEquals(4, doc.getNumberOfPages(), "three states of slide 1 and slide 2");
            PDFTextStripper text = new PDFTextStripper();
            for (int i = 1; i <= 4; i++) {
                text.setStartPage(i);
                text.setEndPage(i);
                String page = text.getText(doc);
                if (i <= 3) {
                    assertTrue(page.contains("slide 1 - step " + i + "/3"), "page " + i + ": " + page);
                } else {
                    assertFalse(page.contains("step"), "a slide that does not build has no step label: " + page);
                }
            }
        }
    }
}
