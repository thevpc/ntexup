package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.ink.NTxInkController;
import net.thevpc.ntexup.api.ink.NTxInkSession;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** INK-03: one deck gives a clean export and an annotated copy; the marks are the saved session, not the deck. */
class TestInkExport {
    private static final String DECK = "page(background-color: white) { text(\"one\", at: center) }\n"
            + "page(background-color: white) { text(\"two\", at: center) }\n";

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private final DefaultNTxEngine engine = new DefaultNTxEngine();

    private NTxCompiledDocument load() {
        return engine.loadDocument(new ByteArrayInputStream(DECK.getBytes(StandardCharsets.UTF_8)));
    }

    private Path sidecar() throws Exception {
        NTxInkSession session = new NTxInkSession();
        NTxInkController ink = new NTxInkController(session);
        ink.showSlide(2, 16.0 / 9, "two");
        ink.setWidth(0.02);
        ink.setColor(0xFFFF0000);
        ink.setTool(NTxInkController.Tool.LINE);
        ink.press(0.1, 0.1);
        ink.drag(0.9, 0.1, false);
        ink.release();
        Path file = Files.createTempFile("deck", ".ntxink.json");
        session.write(file);
        assertFalse(session.isDirty(), "writing marks the session saved");
        return file;
    }

    private static NTxDocumentStreamRendererConfig config(String ink) {
        return new NTxDocumentStreamRendererConfig().setPageWidth(640).setPageHeight(360).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false).setInkFile(ink);
    }

    private BufferedImage[] images(String ink) throws Exception {
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(config(ink));
        Path dir = Files.createTempDirectory("ink-export");
        renderer.renderImages(load(), NPath.of(dir.toString()));
        return new BufferedImage[]{ImageIO.read(dir.resolve("page-01.png").toFile()), ImageIO.read(dir.resolve("page-02.png").toFile())};
    }

    private static int red(BufferedImage img) {
        int n = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int c = img.getRGB(x, y) & 0xffffff;
                if (((c >> 16) & 0xff) > 200 && ((c >> 8) & 0xff) < 60 && (c & 0xff) < 60) {
                    n++;
                }
            }
        }
        return n;
    }

    @Test
    void theCleanExportHasNoMarksAndTheAnnotatedCopyHasThemOnTheirSlideOnly() throws Exception {
        BufferedImage[] clean = images(null);
        assertEquals(0, red(clean[0]));
        assertEquals(0, red(clean[1]));
        BufferedImage[] annotated = images(sidecar().toString());
        assertEquals(0, red(annotated[0]), "slide 1 has no marks in the session");
        assertTrue(red(annotated[1]) > 1500, "slide 2 carries the line: " + red(annotated[1]));
        // the line is where it was drawn: a tenth down from the top, from a tenth to nine tenths across
        assertTrue(red(sub(annotated[1], 0.1, 0.05, 0.9, 0.15)) > 1500);
        assertEquals(0, red(sub(annotated[1], 0.0, 0.5, 1.0, 1.0)));
    }

    private static BufferedImage sub(BufferedImage img, double x0, double y0, double x1, double y1) {
        return img.getSubimage((int) (x0 * img.getWidth()), (int) (y0 * img.getHeight()),
                (int) ((x1 - x0) * img.getWidth()), (int) ((y1 - y0) * img.getHeight()));
    }

    @Test
    void theSameMarksFitAnotherOutputSize() throws Exception {
        Path file = sidecar();
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(1280).setPageHeight(720).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false).setInkFile(file.toString()));
        Path dir = Files.createTempDirectory("ink-export-big");
        renderer.renderImages(load(), NPath.of(dir.toString()));
        BufferedImage big = ImageIO.read(dir.resolve("page-02.png").toFile());
        assertTrue(red(sub(big, 0.1, 0.05, 0.9, 0.15)) > 6000, "about four times the pixels of the small export");
    }

    private byte[] pdf(String ink) {
        var renderer = engine.newStreamRenderer("pdf").get();
        renderer.setStreamRendererConfig(config(ink).setPageWidth(640).setPageHeight(360));
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        renderer.setOutput(out);
        renderer.render(load());
        return out.toByteArray();
    }

    @Test
    void thePdfCarriesTheMarksToo() throws Exception {
        byte[] clean = pdf(null);
        byte[] annotated = pdf(sidecar().toString());
        int cleanRed;
        int annotatedRed;
        try (PDDocument d = Loader.loadPDF(clean)) {
            cleanRed = red(new PDFRenderer(d).renderImageWithDPI(1, 72));
        }
        try (PDDocument d = Loader.loadPDF(annotated)) {
            assertEquals(2, d.getNumberOfPages());
            assertEquals(0, red(new PDFRenderer(d).renderImageWithDPI(0, 72)), "slide 1 unmarked");
            annotatedRed = red(new PDFRenderer(d).renderImageWithDPI(1, 72));
        }
        assertEquals(0, cleanRed);
        assertTrue(annotatedRed > 300, "the line shows on page 2 of the pdf: " + annotatedRed);
    }
}
