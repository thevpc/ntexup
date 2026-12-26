package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.cmdline.NTxDiagnosticsCollector;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.ntexup.engine.renderer.image.NTxLayoutIssue;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * CHECK-02: layout findings carry their page, component path, file (and line when it can be told), call site for
 * reusable components, and expected and measured bounds, in the text report and in the json diagnostics.
 */
class TestLayoutIssues {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final String LIB = "@define badge(label) {\n"
            + "    rectangle(name: \"badge-box\", position: (92, 5), size: (20, 10), background-color: red)\n"
            + "}\n";
    private static final String PART = "page {\n"
            + "    text(\"on the second page\")\n"
            + "    rectangle(name: \"wide\", position: (50, 40), size: (80, 20), background-color: blue)\n"
            + "}\n";
    private static final String MAIN = "include(\"lib.ntx\")\n"
            + "page {\n"
            + "    grid(columns: 1, rows: 1, size: (100, 20), position: (0, 0), origin: top-left) {\n"
            + "        text(\"A rather long label that cannot possibly fit\", name: \"label\", size: (20, 20), text-wrap: nowrap)\n"
            + "    }\n"
            + "    badge(\"x\")\n"
            + "}\n"
            + "include(\"part.ntx\")\n";

    private List<NTxLayoutIssue> run(Path dir, List<String> textReport) throws IOException {
        Files.writeString(dir.resolve("lib.ntx"), LIB, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("part.ntx"), PART, StandardCharsets.UTF_8);
        Files.writeString(dir.resolve("main.ntx"), MAIN, StandardCharsets.UTF_8);
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(NPath.of(dir.resolve("main.ntx").toString()));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig()
                .setPageWidth(600).setPageHeight(400).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        List<NTxLayoutIssue> issues = new ArrayList<>();
        renderer.setLayoutIssueListener((page, issue) -> issues.add(issue));
        renderer.setLayoutWarningListener((page, text) -> textReport.add("page " + page + " " + text));
        renderer.renderImages(doc);
        return issues;
    }

    private static NTxLayoutIssue find(List<NTxLayoutIssue> issues, NTxLayoutIssue.Kind kind, String component) {
        return issues.stream().filter(i -> i.kind() == kind && i.component().contains(component)).findFirst()
                .orElseThrow(() -> new AssertionError("no " + kind + " for " + component + " in " + issues.stream().map(NTxLayoutIssue::text).toList()));
    }

    @Test
    void anIssueInAnIncludedFileNamesThatFileItsLineAndItsPage(@TempDir Path dir) throws IOException {
        var text = new ArrayList<String>();
        var wide = find(run(dir, text), NTxLayoutIssue.Kind.PAGE_EDGE, "'wide'");
        assertTrue(wide.file().endsWith("part.ntx"), wide.file());
        assertEquals(3, wide.line(), "the only line that says name: \"wide\"");
        assertEquals(2, wide.page());
        assertEquals("page > rectangle[2] 'wide'", wide.path());
        // expected: the page; measured: the rectangle, which goes past the right edge by 30 px (600 * (50 + 80 - 100) / 100 = 180)
        assertEquals(-1, wide.expected().getX(), 0.5);
        assertEquals(602, wide.expected().getWidth(), 0.5);
        assertEquals(300, wide.measured().getX(), 1);
        assertEquals(480, wide.measured().getWidth(), 1);
        assertTrue(wide.excess().contains("right"), wide.excess());
        assertTrue(wide.calledFrom() == null, "not from a reusable component");
    }

    @Test
    void anIssueInAReusableComponentNamesTheFileThatDefinesItAndTheCaller(@TempDir Path dir) throws IOException {
        var badge = find(run(dir, new ArrayList<>()), NTxLayoutIssue.Kind.PAGE_EDGE, "'badge-box'");
        assertTrue(badge.file().endsWith("lib.ntx"), "written in the library: " + badge.file());
        assertEquals(2, badge.line());
        assertNotNull(badge.calledFrom(), "the call site is reported");
        assertTrue(badge.calledFrom().endsWith("main.ntx"), badge.calledFrom());
        assertEquals(1, badge.page());
    }

    @Test
    void aTextOverflowReportsTheAvailableBoxAsExpectedAndTheInkAsMeasured(@TempDir Path dir) throws IOException {
        var label = find(run(dir, new ArrayList<>()), NTxLayoutIssue.Kind.TEXT_OVERFLOW, "'label'");
        assertEquals("page > grid[1] > text 'label'", label.path());
        assertNotNull(label.expected());
        assertTrue(label.measured().getWidth() > label.expected().getWidth(), label.expected() + " vs " + label.measured());
        assertTrue(label.excess().contains("right"), label.excess());
        assertTrue(label.file().endsWith("main.ntx"));
        assertEquals(4, label.line());
    }

    @Test
    void theTextReportCarriesTheSameLocationAndBounds(@TempDir Path dir) throws IOException {
        var text = new ArrayList<String>();
        run(dir, text);
        String line = text.stream().filter(l -> l.contains("'wide'") && l.contains("crosses page edge")).findFirst().orElseThrow();
        assertTrue(line.contains("path: page > rectangle[2] 'wide'"), line);
        assertTrue(line.contains("file: ") && line.contains("part.ntx:3"), line);
        assertTrue(line.contains("expected: (x=-1, y=-1, width=602"), line);
        assertTrue(line.contains("measured: (x=300"), line);
        assertTrue(line.startsWith("page 2 "), line);
        // the older wording is still there, so existing tooling that greps it keeps working
        assertTrue(line.contains("rectangle 'wide' in part.ntx crosses page edge (x=300"), line);
    }

    @Test
    void theJsonDiagnosticsCarryTheStructuredFields(@TempDir Path dir) throws IOException {
        var issues = run(dir, new ArrayList<>());
        var collector = new NTxDiagnosticsCollector();
        for (var i : issues) {
            collector.logLayoutIssue(i, null);
        }
        String json = collector.toJson();
        assertTrue(json.contains("\"layout\": {\"kind\": \"crosses-page-edge\", \"page\": 2"), json);
        assertTrue(json.contains("\"path\": \"page > rectangle[2] 'wide'\""), json);
        assertTrue(json.contains("\"line\": 3"), json);
        assertTrue(json.contains("\"expected\": {\"x\": -1, \"y\": -1, \"width\": 602"), json);
        assertTrue(json.contains("\"measured\": {\"x\": 300"), json);
        assertTrue(json.contains("\"calledFrom\": "), "the reusable component reports its caller");
        assertEquals(json.chars().filter(c -> c == '{').count(), json.chars().filter(c -> c == '}').count(), "balanced braces");
    }

    @Test
    void anAmbiguousOrAnonymousComponentGivesNoLineRatherThanAWrongOne(@TempDir Path dir) throws IOException {
        Files.writeString(dir.resolve("main.ntx"), "page {\n  rectangle(name: \"dup\", position: (95, 5), size: (20, 10))\n  rectangle(name: \"dup\", position: (95, 30), size: (20, 10))\n  rectangle(position: (95, 60), size: (20, 10))\n}\n");
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(NPath.of(dir.resolve("main.ntx").toString()));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(600).setPageHeight(400).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        List<NTxLayoutIssue> issues = new ArrayList<>();
        renderer.setLayoutIssueListener((page, issue) -> issues.add(issue));
        renderer.renderImages(doc);
        assertTrue(issues.size() >= 3, issues.size() + " issues");
        for (var i : issues) {
            assertNull(i.line(), i.text());
            assertTrue(i.file().endsWith("main.ntx"));
        }
    }
}
