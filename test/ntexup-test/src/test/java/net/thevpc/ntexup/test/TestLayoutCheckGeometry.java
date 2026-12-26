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
 * CHECK-03: the layout check and what changes the geometry it measures: clipping, rotation, transformed groups and
 * nested padding. The rule for clipping: a crop the author declared (overflow: hidden, clip or fade) is intentional
 * and is not reported; the same geometry without that declaration is cut off by accident and is. Page 600 x 400.
 */
class TestLayoutCheckGeometry {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static List<NTxLayoutIssue> check(String pageBody) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(("page { " + pageBody + " }").getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(600).setPageHeight(400).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        List<NTxLayoutIssue> issues = new ArrayList<>();
        renderer.setLayoutIssueListener((page, issue) -> issues.add(issue));
        renderer.renderImages(doc);
        return issues;
    }

    private static long count(List<NTxLayoutIssue> issues, NTxLayoutIssue.Kind kind, String component) {
        return issues.stream().filter(i -> i.kind() == kind && i.component().contains(component)).count();
    }

    private static String describe(List<NTxLayoutIssue> issues) {
        return issues.stream().map(NTxLayoutIssue::text).toList().toString();
    }

    // ---- clipping: the same geometry, declared and undeclared ----

    private static String clipBox(String overflow) {
        // the box is 180 px wide (x 360 to 540); its child is 180 px wide and starts half way, so it reaches x 630,
        // beyond the box and beyond the page edge at 600
        return "group(name: \"box\", position: (60, 0), size: (30, 50), origin: top-left" + overflow + ") { "
                + "rectangle(name: \"inner\", position: (50, 10), size: (100, 20)) }";
    }

    @Test
    void aChildCutByThePageEdgeIsReportedUnlessAnAncestorDeclaresTheCrop() {
        var accidental = check(clipBox(""));
        assertEquals(1, count(accidental, NTxLayoutIssue.Kind.PAGE_EDGE, "'inner'"), describe(accidental));
        for (String declared : new String[]{", overflow: hidden", ", overflow: clip", ", overflow: fade"}) {
            var intentional = check(clipBox(declared));
            assertEquals(0, count(intentional, NTxLayoutIssue.Kind.PAGE_EDGE, "'inner'"), declared + " " + describe(intentional));
        }
    }

    @Test
    void aCropThatDoesNotCoverThePageEdgeStillLeavesTheOverflowReported() {
        // the box is clipped but it is itself wider than the page's remaining room: its visible part crosses the edge
        var issues = check("group(name: \"box\", position: (70, 0), size: (60, 50), origin: top-left, overflow: hidden) { "
                + "rectangle(name: \"inner\", position: (0, 10), size: (100, 20)) }");
        assertTrue(count(issues, NTxLayoutIssue.Kind.PAGE_EDGE, "'box'") >= 1, "the clip box itself leaves the page: " + describe(issues));
        assertTrue(count(issues, NTxLayoutIssue.Kind.PAGE_EDGE, "'inner'") >= 1, "and so does the visible part of its child: " + describe(issues));
    }

    @Test
    void aTextCutByItsOwnDeclaredCropIsIntentionalAndTheSameTextWithoutOneIsReported() {
        String text = "text(\"A label that is far too long for its box\", name: \"label\", size: (15, 10), text-wrap: nowrap%s)";
        var accidental = check(String.format(text, ""));
        assertEquals(1, count(accidental, NTxLayoutIssue.Kind.TEXT_OVERFLOW, "'label'"), describe(accidental));
        for (String declared : new String[]{", overflow: hidden", ", overflow: clip", ", overflow: fade"}) {
            var intentional = check(String.format(text, declared));
            assertEquals(0, count(intentional, NTxLayoutIssue.Kind.TEXT_OVERFLOW, "'label'"), declared + " " + describe(intentional));
        }
    }

    @Test
    void aCropMarginWidensWhatIsVisibleSoItCanReachThePageEdgeAgain() {
        // box x 450..600; its child runs from 525 to 675
        String body = "group(name: \"box\", position: (75, 0), size: (25, 50), origin: top-left, overflow: hidden, overflow-margin: %s) { "
                + "rectangle(name: \"inner\", position: (50, 10), size: (100, 20)) }";
        var tight = check(String.format(body, "0"));
        assertEquals(0, count(tight, NTxLayoutIssue.Kind.PAGE_EDGE, "'inner'"), "cropped at 600: " + describe(tight));
        var wide = check(String.format(body, "40"));
        assertEquals(1, count(wide, NTxLayoutIssue.Kind.PAGE_EDGE, "'inner'"), "the margin lets 40 px past the edge show: " + describe(wide));
    }

    // ---- rotation and transformed groups ----

    @Test
    void aRotatedComponentIsJudgedByItsRotatedExtent() {
        var inside = check("rectangle(name: \"r\", position: (50, 50), origin: center, size: (30, 10), rotate: 45)");
        assertEquals(0, count(inside, NTxLayoutIssue.Kind.PAGE_EDGE, "'r'"), describe(inside));
        // flat it fits next to the edge; rotated, its corner goes past it
        var flat = check("rectangle(name: \"r\", position: (86, 50), origin: center, size: (28, 4))");
        assertEquals(0, count(flat, NTxLayoutIssue.Kind.PAGE_EDGE, "'r'"), describe(flat));
        var turned = check("rectangle(name: \"r\", position: (86, 50), origin: center, size: (28, 4), rotate: 90)");
        assertEquals(0, count(turned, NTxLayoutIssue.Kind.PAGE_EDGE, "'r'"), "turned upright it is 16 px wide: " + describe(turned));
        var out = check("rectangle(name: \"r\", position: (95, 50), origin: center, size: (28, 4), rotate: 30)");
        var edge = out.stream().filter(i -> i.kind() == NTxLayoutIssue.Kind.PAGE_EDGE).findFirst().orElseThrow();
        // 168 x 16 px turned by 30 degrees spans about 154 x 98 px: the measured box is the rotated extent
        assertEquals(98, edge.measured().getHeight(), 3, describe(out));
        assertEquals(154, edge.measured().getWidth(), 3, describe(out));
    }

    @Test
    void textInARotatedGroupIsMeasuredInItsOwnFrameSoItNeitherInventsNorHidesAnOverflow() {
        String body = "group(position: (50, 50), origin: center, size: (40, 20), rotate: %s) { "
                + "text(\"fits well\", name: \"t\", size: (100, 100)) }";
        for (String angle : new String[]{"0", "30", "90", "180"}) {
            var issues = check(String.format(body, angle));
            assertEquals(0, count(issues, NTxLayoutIssue.Kind.TEXT_OVERFLOW, "'t'"), angle + " " + describe(issues));
        }
        String tight = "group(position: (50, 50), origin: center, size: (40, 20), rotate: %s) { "
                + "text(\"far too long for this little box\", name: \"t\", size: (20, 10), text-wrap: nowrap) }";
        for (String angle : new String[]{"0", "30", "90"}) {
            var issues = check(String.format(tight, angle));
            assertEquals(1, count(issues, NTxLayoutIssue.Kind.TEXT_OVERFLOW, "'t'"), angle + " " + describe(issues));
        }
    }

    // ---- nested padding ----

    @Test
    void textIsJudgedAgainstTheContentBoxLeftAfterNestedPadding() {
        String body = "group(position: (10, 10), size: (30, 20), origin: top-left, padding: %s) { "
                + "text(\"eighty pixels wide\", name: \"t\", size: (100, 100), text-wrap: nowrap) }";
        // the group is 180 px wide: the text fits without padding, not once 40 px are taken on each side
        var plain = check(String.format(body, "0"));
        assertEquals(0, count(plain, NTxLayoutIssue.Kind.TEXT_OVERFLOW, "'t'"), describe(plain));
        var padded = check(String.format(body, "60px"));
        assertEquals(1, count(padded, NTxLayoutIssue.Kind.TEXT_OVERFLOW, "'t'"), describe(padded));
        var nested = check("group(position: (10, 10), size: (30, 20), origin: top-left, padding: 30px) { group(padding: 30px) { "
                + "text(\"eighty pixels wide\", name: \"t\", size: (100, 100), text-wrap: nowrap) } }");
        assertEquals(1, count(nested, NTxLayoutIssue.Kind.TEXT_OVERFLOW, "'t'"), "two padding levels add up: " + describe(nested));
    }
}
