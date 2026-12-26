package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.ntexup.engine.renderer.image.NTxLayoutIssue;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CHECK-05: the layout check's tolerance follows the rendered page, so the same deck gives the same findings at
 * any page size and resolution. A difference of a rounded pixel or two passes, a visibly cut label does not.
 */
class TestCheckTolerances {
    /** width, height (points) and dpi: small, standard, wide screen, 4K, and a print sheet. */
    private static final int[][] SETUPS = {
            {300, 200, 72}, {600, 400, 72}, {600, 400, 200}, {1920, 1080, 72}, {3840, 2160, 72}, {842, 595, 300}
    };

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static List<NTxLayoutIssue> check(int[] setup, String pageBody) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(("page { " + pageBody + " }").getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(setup[0]).setPageHeight(setup[1])
                .setDpi(setup[2]).setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        List<NTxLayoutIssue> issues = new ArrayList<>();
        renderer.setLayoutIssueListener((page, issue) -> issues.add(issue));
        renderer.renderImages(doc);
        return issues;
    }

    private static String label(int[] s) {
        return s[0] + "x" + s[1] + "@" + s[2];
    }

    private static long count(List<NTxLayoutIssue> issues, NTxLayoutIssue.Kind kind) {
        return issues.stream().filter(i -> i.kind() == kind).count();
    }

    private static String rect(double widthPercent) {
        return "rectangle(name: \"bar\", position: (0, 10), size: (" + widthPercent + ", 20), origin: top-left)";
    }

    @Test
    void aRoundingSizedOvershootAtThePageEdgePassesAtEveryPageSize() {
        // 0.1 percent of the page width: 0.3 px on the smallest page, 3.8 px on the 4K one
        for (int[] s : SETUPS) {
            var issues = check(s, rect(100.1));
            assertEquals(0, count(issues, NTxLayoutIssue.Kind.PAGE_EDGE), label(s) + " " + issues.stream().map(NTxLayoutIssue::text).toList());
        }
    }

    @Test
    void anOvershootOfOnePercentIsReportedAtEveryPageSize() {
        for (int[] s : SETUPS) {
            var issues = check(s, rect(101));
            assertEquals(1, count(issues, NTxLayoutIssue.Kind.PAGE_EDGE), label(s) + " " + issues.stream().map(NTxLayoutIssue::text).toList());
        }
    }

    @Test
    void theToleranceGrowsWithThePageButNeverBelowOnePixel() throws Exception {
        var m = Class.forName("net.thevpc.ntexup.engine.renderer.image.PageLayoutCheck").getDeclaredMethod("toleranceFor", double.class, double.class);
        m.setAccessible(true);
        assertEquals(1.0, (double) m.invoke(null, 300.0, 200.0), 1e-9);
        assertEquals(1.0, (double) m.invoke(null, 600.0, 400.0), 1e-9);
        assertEquals(2.16, (double) m.invoke(null, 1920.0, 1080.0), 1e-9);
        assertEquals(4.32, (double) m.invoke(null, 3840.0, 2160.0), 1e-9);
        // the shorter side decides, so a banner is not judged by its length
        assertEquals(1.0, (double) m.invoke(null, 5000.0, 100.0), 1e-9);
    }

    /** Ink height of one line of text, measured by asking for a box too small for it. */
    private static double inkHeight(int[] s, String text) {
        var issues = check(s, "text(name: \"t\", value: \"" + text + "\", position: (5, 5), size: (60, 1), font-size: 12, origin: top-left)");
        var found = issues.stream().filter(i -> i.kind() == NTxLayoutIssue.Kind.TEXT_OVERFLOW).findFirst().orElse(null);
        assertTrue(found != null, label(s) + " probe text should overflow a one percent box");
        return found.measured().getHeight();
    }

    private static String sizedText(int[] s, String text, double boxPx) {
        double percent = boxPx / (s[1] * s[2] / 72.0) * 100;
        return "text(name: \"t\", value: \"" + text + "\", position: (5, 5), size: (60, " + percent + "), font-size: 12, origin: top-left)";
    }

    @Test
    void aLabelCutByAFewPercentOfItsHeightPassesAndAVisiblyCutOneFailsAtEveryResolution() {
        for (int[] s : SETUPS) {
            double ink = inkHeight(s, "Total revenue");
            var rounding = check(s, sizedText(s, "Total revenue", ink * 0.97));
            assertEquals(0, count(rounding, NTxLayoutIssue.Kind.TEXT_OVERFLOW), label(s) + " 3% of the height: " + rounding.stream().map(NTxLayoutIssue::text).toList());
            var cut = check(s, sizedText(s, "Total revenue", ink * 0.8));
            assertEquals(1, count(cut, NTxLayoutIssue.Kind.TEXT_OVERFLOW), label(s) + " 20% of the height: " + cut.stream().map(NTxLayoutIssue::text).toList());
        }
    }

    @Test
    void aTextBoxThatHoldsItsInkNeverReports() {
        for (int[] s : SETUPS) {
            double ink = inkHeight(s, "Total revenue");
            var fine = check(s, sizedText(s, "Total revenue", ink * 1.2));
            assertEquals(0, fine.size(), label(s) + " " + fine.stream().map(NTxLayoutIssue::text).toList());
        }
    }
}
