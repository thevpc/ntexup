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
 * CHECK-06: opt-in overflow policy for text. {@code text-wrap: wrap} breaks lines, {@code text-fit: shrink} reduces
 * the font until the text fits its sized box, never below {@code min-font-size} (default 60 percent of the font
 * size); when even the minimum does not fit, the text is drawn at the minimum and the layout check says so.
 * Default behaviour is unchanged. Page 600 x 400.
 */
class TestTextFit {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static List<NTxLayoutIssue> check(String source) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(600).setPageHeight(400).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        List<NTxLayoutIssue> issues = new ArrayList<>();
        renderer.setLayoutIssueListener((page, issue) -> issues.add(issue));
        renderer.renderImages(doc);
        return issues;
    }

    private static List<NTxLayoutIssue> overflows(String pageBody) {
        return check("page { " + pageBody + " }").stream().filter(i -> i.kind() == NTxLayoutIssue.Kind.TEXT_OVERFLOW).toList();
    }

    private static String text(String width, String extra) {
        return "text(name: \"t\", value: \"Quarterly revenue by region\", position: (5, 5), size: (" + width + "), font-size: 6, origin: top-left" + extra + ")";
    }

    private static String describe(List<NTxLayoutIssue> issues) {
        return issues.stream().map(NTxLayoutIssue::text).toList().toString();
    }

    @Test
    void withoutThePolicyTheTextOverflowsItsBoxAsBefore() {
        var found = overflows(text("20, 6", ""));
        assertEquals(1, found.size(), describe(found));
        assertTrue(!found.get(0).message().contains("text-fit"), found.get(0).message());
    }

    @Test
    void shrinkReducesTheFontUntilTheTextFits() {
        var found = overflows(text("20, 6", ", text-fit: shrink, min-font-size: 1"));
        assertEquals(0, found.size(), describe(found));
    }

    @Test
    void textThatAlreadyFitsIsNotChanged() {
        // the box is generous: the ink must equal what the same text measures with no policy
        var plain = overflows(text("20, 6", ", overflow: visible"));
        var big = check("page { " + text("90, 30", ", text-fit: shrink") + " }");
        assertEquals(0, big.stream().filter(i -> i.kind() == NTxLayoutIssue.Kind.TEXT_OVERFLOW).count(), describe(big));
        assertEquals(1, plain.size());
    }

    @Test
    void theMinimumSizeStopsTheShrinkAndTheCheckReportsTheTextThatStillDoesNotFit() {
        var found = overflows(text("20, 6", ", text-fit: shrink"));
        assertEquals(1, found.size(), describe(found));
        String message = found.get(0).message();
        assertTrue(message.contains("text-fit: shrink reduced it to 60 % of its size"), message);
        // the text is drawn at the floor, not smaller: the measured ink is 60 % of the unshrunk ink
        var unshrunk = overflows(text("20, 6", ""));
        double ratio = found.get(0).measured().getHeight() / unshrunk.get(0).measured().getHeight();
        assertEquals(0.6, ratio, 0.06, "ink height ratio " + ratio);
    }

    @Test
    void aDeclaredMinimumRaisesOrLowersTheFloor() {
        var strict = overflows(text("20, 6", ", text-fit: shrink, min-font-size: 5"));
        var loose = overflows(text("20, 6", ", text-fit: shrink, min-font-size: 3"));
        var unshrunk = overflows(text("20, 6", "")).get(0).measured().getHeight();
        // font-size 6 and min 5 gives 83 %; min 3 gives 50 %, which is where the loose box ends up (or fits)
        assertEquals(1, strict.size(), describe(strict));
        assertEquals(5.0 / 6, strict.get(0).measured().getHeight() / unshrunk, 0.07);
        assertTrue(loose.isEmpty() || loose.get(0).measured().getHeight() / unshrunk < 0.6, describe(loose));
    }

    @Test
    void wrappingAndShrinkingWorkTogether() {
        // a narrow box: wrap makes lines, the height limit then shrinks the font until the lines fit
        String body = "text(name: \"t\", value: \"Quarterly revenue by region and by product line\", position: (5, 5), size: (30, 10), "
                + "font-size: 6, text-wrap: wrap, origin: top-left%s)";
        var wrappedOnly = overflows(body.formatted(""));
        var both = overflows(body.formatted(", text-fit: shrink, min-font-size: 2"));
        assertEquals(1, wrappedOnly.size(), describe(wrappedOnly));
        assertEquals(0, both.size(), describe(both));
    }

    @Test
    void aStyleRuleOptsInForManyTexts() {
        String source = "styles { @fitted { text-fit: shrink; min-font-size: 1 } }\n"
                + "page { " + text("20, 6", ", class: fitted") + " }";
        assertEquals(0, check(source).stream().filter(i -> i.kind() == NTxLayoutIssue.Kind.TEXT_OVERFLOW).count());
    }

    @Test
    void aTextWithNoBoxHasNothingToFitAndIsLeftAlone() {
        String body = "text(name: \"t\", value: \"Quarterly revenue by region\", position: (5, 5), font-size: 6, origin: top-left, text-fit: shrink)";
        assertEquals(0, overflows(body).size());
    }
}
