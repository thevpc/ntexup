package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxPlaced;
import net.thevpc.ntexup.api.renderer.NTxRenderSessionListener;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

public class TestGridWeight {

    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @Test
    public void gridWeightSizesBothGridAxes() {
        RenderResult r = render("page{"
                + " grid(2,2,size:(200px,200px)){"
                + "  rectangle(name:\"a\",grid-weight:3)"
                + "  rectangle(name:\"b\",grid-weight:1)"
                + "  rectangle(name:\"c\",grid-weight:2)"
                + "  rectangle(name:\"d\")"
                + " }"
                + "}");

        NTxPlaced a = r.placed("a");
        NTxPlaced b = r.placed("b");
        NTxPlaced c = r.placed("c");
        NTxPlaced d = r.placed("d");
        assertNotNull(a);
        assertNotNull(b);
        assertNotNull(c);
        assertNotNull(d);
        assertEquals(3 * b.bounds.widthX(), a.bounds.widthX(), 0.002);
        assertEquals(c.bounds.widthX(), a.bounds.widthX(), 0.002);
        assertEquals(d.bounds.widthX(), b.bounds.widthX(), 0.002);
        assertEquals(c.bounds.widthY(), d.bounds.widthY(), 0.002);
        assertEquals(3 * c.bounds.widthY(), 2 * a.bounds.widthY(), 0.002);
    }

    @Test
    public void axisWeightsOverrideGridWeightIndependently() {
        RenderResult r = render("page{"
                + " grid(2,2,size:(200px,200px)){"
                + "  rectangle(name:\"a\",grid-weight:3)"
                + "  rectangle(name:\"b\",grid-weight:1,col-weight:1,row-weight:4)"
                + "  rectangle(name:\"c\",row-weight:2)"
                + "  rectangle(name:\"d\")"
                + " }"
                + "}");

        NTxPlaced a = r.placed("a");
        NTxPlaced b = r.placed("b");
        NTxPlaced c = r.placed("c");
        NTxPlaced d = r.placed("d");
        assertEquals(3 * b.bounds.widthX(), a.bounds.widthX(), 0.002);
        assertEquals(2 * d.bounds.widthY(), b.bounds.widthY(), 0.002);
        assertEquals(c.bounds.widthY(), d.bounds.widthY(), 0.002);
        assertEquals(a.bounds.widthY(), b.bounds.widthY(), 0.002);
    }

    @Test
    public void containerArraysOverrideChildGridWeights() {
        RenderResult r = render("page{"
                + " grid(2,2,size:(200px,200px),columns-weight:[2,1],rows-weight:[1,3]){"
                + "  rectangle(name:\"a\",grid-weight:5)"
                + "  rectangle(name:\"b\",grid-weight:5)"
                + "  rectangle(name:\"c\",grid-weight:5)"
                + "  rectangle(name:\"d\",grid-weight:5)"
                + " }"
                + "}");

        NTxPlaced a = r.placed("a");
        NTxPlaced b = r.placed("b");
        NTxPlaced c = r.placed("c");
        NTxPlaced d = r.placed("d");
        assertEquals(2 * b.bounds.widthX(), a.bounds.widthX(), 0.002);
        assertEquals(3 * a.bounds.widthY(), c.bounds.widthY(), 0.002);
        assertEquals(c.bounds.widthY(), d.bounds.widthY(), 0.002);
    }

    @Test
    public void rowAndColReadChildGridWeights() {
        RenderResult row = render("page{"
                + " row(size:(200px,100px)){"
                + "  rectangle(name:\"a\",grid-weight:1)"
                + "  rectangle(name:\"b\",grid-weight:3)"
                + " }"
                + "}");
        assertEquals(3 * row.placed("a").bounds.widthX(), row.placed("b").bounds.widthX(), 0.002);

        RenderResult col = render("page{"
                + " col(size:(100px,200px)){"
                + "  rectangle(name:\"a\",grid-weight:1)"
                + "  rectangle(name:\"b\",grid-weight:3)"
                + " }"
                + "}");
        assertEquals(3 * col.placed("a").bounds.widthY(), col.placed("b").bounds.widthY(), 0.002);
    }

    @Test
    public void nonPositiveGridWeightsUseTheDefaultTrackWeight() {
        RenderResult r = render("page{"
                + " grid(2,1,size:(200px,100px)){"
                + "  rectangle(name:\"a\",grid-weight:0)"
                + "  rectangle(name:\"b\",grid-weight:-2)"
                + " }"
                + "}");
        assertEquals(r.placed("a").bounds.widthX(), r.placed("b").bounds.widthX(), 0.002);
    }

    @Test
    public void fitTracksUseLargestCellAndGiveRemainingSpaceToFillTracks() {
        var result = render("""
                page {
                    grid(2, 2, size: (240px, 120px), draw-grid) {
                        rectangle(size: (32px, 18px), col-fit: min, row-fit: min)
                        rectangle(size: (20px, 26px))
                        rectangle(size: (48px, 12px))
                        rectangle(name: "rest")
                    }
                }
                """);
        var rest = result.placed("rest").bounds;
        assertEquals(48, rest.minX(), 0.002);
        assertEquals(26, rest.minY(), 0.002);
        assertEquals(192, rest.widthX(), 0.002);
        assertEquals(94, rest.widthY(), 0.002);
    }

    @Test
    public void contentSizedGridFitsBothAxesAndSpans() {
        var result = render("""
                page {
                    grid(2, 2, name: "packed", grid-fit: both) {
                        rectangle(size: (100px, 20px), colspan: 2)
                        rectangle(size: (20px, 12px))
                        rectangle(size: (30px, 16px))
                    }
                }
                """);
        var bounds = result.placed("packed").bounds;
        assertEquals(100, bounds.widthX(), 0.002);
        assertEquals(36, bounds.widthY(), 0.002);
    }

    @Test
    public void childCanFitItsOwnBoxOrItsEntireTrack() {
        var result = render("""
                page {
                    row(size: (240px, 120px), columns-weight: [1, 1, 3]) {
                        rectangle(size: (40px, 10px), col-fit: min)
                        rectangle(name: "small", size: (10px, 8px), cell-fit: both, at: center)
                        rectangle(name: "rest")
                    }
                }
                """);
        var small = result.placed("small").bounds;
        // LAYOUT-04: `at` positions the fitted box inside its 50 x 120 px slot (column 2 starts at x = 40)
        assertEquals(40 + (50 - 10) / 2.0, small.minX(), 0.002);
        assertEquals((120 - 8) / 2.0, small.minY(), 0.002);
        assertEquals(150, result.placed("rest").bounds.widthX(), 0.002);
        // without `at` the box stays in the slot's top-left corner, as before
        var plain = render("""
                page {
                    row(size: (240px, 120px), columns-weight: [1, 1, 3]) {
                        rectangle(size: (40px, 10px), col-fit: min)
                        rectangle(name: "small", size: (10px, 8px), cell-fit: both)
                        rectangle(name: "rest")
                    }
                }
                """).placed("small").bounds;
        assertEquals(40, plain.minX(), 0.002);
        assertEquals(0, plain.minY(), 0.002);
        var column = render("""
                page {
                    column(size: (240px, 120px)) {
                        rectangle(size: (24px, 30px), row-fit: min)
                        rectangle(name: "rest")
                    }
                }
                """);
        assertEquals(90, column.placed("rest").bounds.widthY(), 0.002);
    }

    @Test
    public void fittingOneAxisPreservesTheOtherAxisAndCentersTheGrid() {
        var result = render("""
                page {
                    grid(2, 1, name: "strip", size: (240px, 120px), grid-fit: width, at: center) {
                        rectangle(size: (32px, 18px))
                        rectangle(size: (48px, 26px))
                    }
                }
                """);
        var bounds = result.placed("strip").bounds;
        assertEquals(80, bounds.widthX(), 0.002);
        assertEquals(120, bounds.widthY(), 0.002);
        assertEquals(200, bounds.centerX(), 0.002);
        assertEquals(150, bounds.centerY(), 0.002);
    }

    @Test
    public void textDimensionsAndWrappingUseTheSameCascade() {
        var result = render("""
                styles {
                    @label { width: 125px; height: 48px; font-size: 18px }
                    @compact { size: (76px, 36px); padding: 4px }
                    @wrap { width: 72px; font-size: 14px; text-wrap: wrap; padding: 3px }
                }
                page {
                    text("Owner", name: "styled", class: label)
                    text("Owner", name: "inline", width: 125px, height: 48px, font-size: 18px)
                    text("Code", name: "override", class: compact, width: 84px)
                    text("One two three four five", name: "wrap", class: wrap)
                    text("One two three four five", name: "inlineWrap", width: 72px,
                         font-size: 14px, text-wrap: wrap, padding: 3px)
                }
                """);
        var label = result.placed("styled").bounds;
        assertEquals(125, label.widthX(), 0.002);
        assertEquals(48, label.widthY(), 0.002);
        assertEquals(result.placed("inline").bounds.widthX(), label.widthX(), 0.002);
        assertEquals(result.placed("inline").bounds.widthY(), label.widthY(), 0.002);
        assertEquals(84, result.placed("override").bounds.widthX(), 0.002);
        assertEquals(36, result.placed("override").bounds.widthY(), 0.002);
        assertEquals(72, result.placed("wrap").bounds.widthX(), 0.002);
        assertEquals(result.placed("inlineWrap").bounds.widthY(), result.placed("wrap").bounds.widthY(), 0.002);
    }

    @Test
    public void gridDimensionsCanComeFromTheTheme() {
        var result = render("""
                styles {
                    @cards { columns: 3; rows: 1; size: (300px, 80px) }
                }
                page {
                    grid(class: cards) {
                        rectangle(name: "a")
                        rectangle()
                        rectangle(name: "c")
                    }
                    grid(class: cards, columns: 2) {
                        rectangle(name: "override")
                        rectangle()
                    }
                    grid { rectangle(name: "defaultCell") }
                }
                """);
        assertEquals(100, result.placed("a").bounds.widthX(), 0.002);
        assertEquals(200, result.placed("c").bounds.minX(), 0.002);
        assertEquals(150, result.placed("override").bounds.widthX(), 0.002);
        assertEquals(200, result.placed("defaultCell").bounds.widthX(), 0.002);
    }

    @Test
    public void gridCellSelectorsFollowPlacementAndStayScopedToTheGrid() {
        var r = render("""
                styles {
                    @labels {
                        columns: 3
                        rows: 2
                        grid-cell(col: 1) { col-fit: min }
                        grid-cell(row: 1) { row-fit: min }
                        grid-cell(row: 2, col: 2) { col-weight: 3 }
                    }
                    @form(labels) { size: (240px, 120px) }
                }
                page {
                    grid(class: form) {
                        rectangle(size: (40px, 12px), rowspan: 2)
                        rectangle(size: (20px, 20px), colspan: 2)
                        rectangle(name: "middle")
                        rectangle(name: "right")
                    }
                    grid(3, 1, size: (240px, 120px)) {
                        rectangle(name: "unrelated")
                    }
                }
                """);
        var middle = r.placed("middle").bounds;
        assertEquals(40, middle.minX(), 0.002);
        assertEquals(20, middle.minY(), 0.002);
        assertEquals(150, middle.widthX(), 0.002);
        assertEquals(50, r.placed("right").bounds.widthX(), 0.002);
        assertEquals(80, r.placed("unrelated").bounds.widthX(), 0.002);
    }

    @Test
    public void alternatingCellsUsePlacedCoordinatesAndExactRulesWin() {
        var result = render("""
                styles {
                    @bands {
                        columns: 3
                        rows: 3
                        grid-cell(row: 3, col: 2) { width: 32px }
                        grid-cell(row: odd, col: even) { width: 22px }
                        grid-cell(col: even) { width: 48px }
                        grid-cell(row: even) { height: 26px }
                        grid-cell(row: odd) { height: 38px }
                        grid-cell(col: odd) { width: 12px }
                    }
                }
                page {
                    grid(class: bands, size: (300px, 150px)) {
                        text("X", name: "span", rowspan: 2)
                        text("X", name: "stripe")
                        text("X", name: "third")
                        text("X", name: "second")
                        text("X", name: "fourth")
                        text("X", name: "last")
                        text("X", name: "exception")
                        text("X", name: "end")
                    }
                }
                """);
        assertEquals(12, result.placed("span").bounds.widthX(), 0.002);
        assertEquals(38, result.placed("span").bounds.widthY(), 0.002);
        assertEquals(22, result.placed("stripe").bounds.widthX(), 0.002);
        assertEquals(12, result.placed("third").bounds.widthX(), 0.002);
        assertEquals(48, result.placed("second").bounds.widthX(), 0.002);
        assertEquals(26, result.placed("second").bounds.widthY(), 0.002);
        assertEquals(32, result.placed("exception").bounds.widthX(), 0.002);
    }

    @Test
    public void oneContentTreeReflowsAcrossThemesAndKeepsClassOverrides() {
        String content = """
                page {
                    grid(role: quiz, size: (300px, 160px)) {
                        text("Which port?", name: "question", role: question)
                        text("443", name: "answer", role: answer, class: emphasis)
                    }
                }
                """;
        var handout = render("""
                styles {
                    @quiz {
                        columns: 2
                        rows: 1
                        grid-cell(col: 1) { col-fit: min }
                    }
                    @question { width: 92px; height: 42px }
                    @answer { height: 32px; width: 60px }
                    @emphasis { width: 76px }
                }
                """ + content);
        var screen = render("""
                styles {
                    @quiz { columns: 1; rows: 2 }
                    @question { width: 200px; height: 60px }
                    @answer { width: 128px; height: 68px }
                }
                """ + content);
        assertEquals(92, handout.placed("question").bounds.widthX(), 0.002);
        assertEquals(92, handout.placed("answer").bounds.minX(), 0.002);
        assertEquals(76, handout.placed("answer").bounds.widthX(), 0.002);
        assertEquals(32, handout.placed("answer").bounds.widthY(), 0.002);
        assertEquals(80, screen.placed("answer").bounds.minY(), 0.002);
        assertEquals(128, screen.placed("answer").bounds.widthX(), 0.002);
        assertEquals(68, screen.placed("answer").bounds.widthY(), 0.002);
    }

    private static RenderResult render(String deck) {
        NTxEngine engine = new DefaultNTxEngine();
        NTxCompiledDocument doc = engine.loadDocument(
                new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        List<NTxPlaced> placed = new ArrayList<>();
        NTxNodeRendererConfig config = new NTxNodeRendererConfig(400, 300)
                .withAnimate(false)
                .withPrint(true);
        config.setCapability(NTxRenderSessionListener.CAPABILITY,
                (NTxRenderSessionListener) session -> placed.addAll(session.geometry().placed()));
        BufferedImage image = engine.renderImage(doc.page(0).get(), config);
        assertNotNull(image);
        return new RenderResult(placed);
    }

    private static final class RenderResult {
        final List<NTxPlaced> placed;

        RenderResult(List<NTxPlaced> placed) {
            this.placed = placed;
        }

        NTxPlaced placed(String name) {
            NTxPlaced result = placed.stream().filter(p -> name.equals(p.name)).findFirst().orElse(null);
            assertNotNull(result, "missing placed node " + name + " in " + placed);
            return result;
        }
    }
}
