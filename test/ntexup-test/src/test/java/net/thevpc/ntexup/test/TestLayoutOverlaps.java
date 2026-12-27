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
 * CHECK-04: components that partly cover each other are reported; layering (one fully inside another), touching
 * edges and connectors are not; {@code allow-overlap} on a component, a class or an ancestor permits the overlays
 * of that subtree and nothing else. Page 600 x 400.
 */
class TestLayoutOverlaps {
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

    private static List<NTxLayoutIssue> overlaps(List<NTxLayoutIssue> all) {
        return all.stream().filter(i -> i.kind() == NTxLayoutIssue.Kind.OVERLAP).toList();
    }

    private static String describe(List<NTxLayoutIssue> issues) {
        return issues.stream().map(NTxLayoutIssue::text).toList().toString();
    }

    // r1: x 60..240, y 40..120 ; r2 shifted so that the two share 90 x 60 px
    private static String pair(String firstProps, String secondProps) {
        return "rectangle(name: \"r1\", position: (10, 10), size: (30, 20)" + firstProps + ") "
                + "rectangle(name: \"r2\", position: (25, 15), size: (30, 20)" + secondProps + ")";
    }

    @Test
    void twoSiblingsThatPartlyCoverEachOtherAreReportedWithTheOverlapBox() {
        var found = overlaps(check("page { " + pair("", "") + " }"));
        assertEquals(1, found.size(), describe(found));
        var issue = found.get(0);
        assertTrue(issue.message().contains("rectangle 'r1' overlaps rectangle 'r2' by 90 x 60 px"), issue.message());
        assertEquals(150, issue.measured().getX(), 1);
        assertEquals(90, issue.measured().getWidth(), 1);
        assertEquals(60, issue.measured().getHeight(), 1);
        assertTrue(issue.toJson().contains("\"overlaps\": \"page > rectangle[2] 'r2'\""), issue.toJson());
    }

    @Test
    void layeringTouchingEdgesAndConnectorsAreNotOverlaps() {
        // a badge fully inside a card is layering
        assertEquals(0, overlaps(check("page { rectangle(name: \"card\", position: (10, 10), size: (40, 40)) "
                + "rectangle(name: \"badge\", position: (15, 15), size: (10, 10)) }")).size());
        // edges that only touch
        assertEquals(0, overlaps(check("page { rectangle(name: \"a\", position: (10, 10), size: (20, 20)) "
                + "rectangle(name: \"b\", position: (30, 10), size: (20, 20)) }")).size());
        // a connector crosses the space between two apart rectangles and runs over a third one: not a component
        assertEquals(0, overlaps(check("page { rectangle(name: \"a\", position: (5, 40), size: (10, 20)) "
                + "rectangle(name: \"b\", position: (80, 40), size: (10, 20)) "
                + "connector(from: \"a\", to: \"b\") }")).size());
    }

    @Test
    void textsThatPrintOverEachOtherAreStillReported() {
        var found = overlaps(check("page { text(\"first label\", name: \"t1\", position: (10, 10)) text(\"first label\", name: \"t2\", position: (10, 10)) }"));
        assertEquals(1, found.size(), describe(found));
    }

    @Test
    void allowOverlapOnOnePartyAcceptsTheOverlay() {
        assertEquals(0, overlaps(check("page { " + pair("", ", allow-overlap") + " }")).size());
        assertEquals(0, overlaps(check("page { " + pair(", allow-overlap: true", "") + " }")).size());
        assertEquals(1, overlaps(check("page { " + pair("", ", allow-overlap: false") + " }")).size(), "false is the default");
        var texts = "text(\"first label\", name: \"t1\", position: (10, 10)) text(\"first label\", name: \"t2\", position: (10, 10), allow-overlap)";
        assertEquals(0, overlaps(check("page { " + texts + " }")).size(), "text overlays are allowed the same way");
    }

    @Test
    void allowOverlapOnAContainerCoversEveryoneInsideIt() {
        assertEquals(0, overlaps(check("page { group(allow-overlap) { " + pair("", "") + " } }")).size());
        // the allowance is a subtree: a member overlapping something outside it is covered too, the outside party need not declare
        var outside = overlaps(check("page { group(allow-overlap) { rectangle(name: \"r1\", position: (10, 10), size: (30, 20)) } "
                + "rectangle(name: \"r2\", position: (25, 15), size: (30, 20)) }"));
        assertEquals(0, outside.size(), "different parents are not compared at all: " + describe(outside));
        // the nearest declaration wins: an inner false switches the check back on for that subtree
        var reenabled = overlaps(check("page { group(allow-overlap) { group(allow-overlap: false) { " + pair("", "") + " } } }"));
        assertEquals(1, reenabled.size(), describe(reenabled));
    }

    @Test
    void aClassOrRoleCanDeclareTheOverlayOnceForManyComponents() {
        var source = "styles { @layer { allow-overlap: true } }\n"
                + "page { " + pair(", class: layer", ", class: layer") + " rectangle(name: \"r3\", position: (60, 60), size: (20, 20)) "
                + "rectangle(name: \"r4\", position: (70, 70), size: (20, 20)) }";
        var found = overlaps(check(source));
        assertEquals(1, found.size(), "only the pair without the role is reported: " + describe(found));
        assertTrue(found.get(0).message().contains("'r3'") && found.get(0).message().contains("'r4'"), found.get(0).message());
    }

    @Test
    void allowingOneOverlayLeavesEveryOtherWarningInPlace() {
        var source = "page {\n"
                + "  group(name: \"overlay\", allow-overlap) { " + pair("", "") + " }\n"
                + "  rectangle(name: \"u1\", position: (60, 60), size: (20, 20))\n"
                + "  rectangle(name: \"u2\", position: (70, 70), size: (20, 20))\n"
                + "  rectangle(name: \"edge\", position: (90, 5), size: (20, 10))\n"
                + "  text(\"A label that is much too long for this box\", name: \"tight\", position: (10, 90), size: (10, 5), text-wrap: nowrap)\n"
                + "}";
        var issues = check(source);
        assertEquals(1, overlaps(issues).size(), "only u1 / u2: " + describe(overlaps(issues)));
        assertTrue(overlaps(issues).get(0).message().contains("'u1'"), overlaps(issues).get(0).message());
        assertEquals(1, issues.stream().filter(i -> i.kind() == NTxLayoutIssue.Kind.PAGE_EDGE && i.component().contains("'edge'")).count(), describe(issues));
        assertEquals(1, issues.stream().filter(i -> i.kind() == NTxLayoutIssue.Kind.TEXT_OVERFLOW && i.component().contains("'tight'")).count(), describe(issues));
        assertTrue(issues.stream().noneMatch(i -> i.component().contains("'r1'") || i.component().contains("'r2'")), "the allowed overlay is silent");
    }
}
