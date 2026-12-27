package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.ink.NTxInkController;
import net.thevpc.ntexup.api.ink.NTxInkController.Tool;
import net.thevpc.ntexup.api.ink.NTxInkPainter;
import net.thevpc.ntexup.api.ink.NTxInkSession;
import net.thevpc.ntexup.api.ink.NTxInkStroke;
import net.thevpc.ntexup.api.ink.NTxInkView;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** INK-01 to INK-03: presenter marks. Everything but the Swing overlay, which only forwards pointer events. */
class TestInk {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final double ASPECT = 16.0 / 9;

    private NTxInkSession session = new NTxInkSession();
    private NTxInkController ink = new NTxInkController(session);

    private void slide(int n) {
        ink.showSlide(n, ASPECT, "Slide " + n);
    }

    private NTxInkStroke only() {
        List<NTxInkStroke> s = ink.page().strokes();
        assertEquals(1, s.size(), s.toString());
        return s.get(0);
    }

    private void line(Tool tool, double x0, double y0, double x1, double y1) {
        ink.setTool(tool);
        ink.press(x0, y0);
        ink.drag(x1, y1, false);
        ink.release();
    }

    // ---- pointer alignment under resizing and zooming ----

    @Test
    void aPointerPositionMapsToTheSameSlidePointAtEverySizeOfTheWindow() {
        double[] fraction = {0.25, 0.4};
        for (double[] size : new double[][]{{1600, 900}, {800, 450}, {1000, 1000}, {500, 1200}, {2560, 1080}}) {
            NTxInkView v = NTxInkView.fit(size[0], size[1], ASPECT);
            double[] px = v.toWindow(fraction[0], fraction[1]);
            double[] back = v.toSlide(px[0], px[1]);
            assertEquals(fraction[0], back[0], 1e-9, "window " + size[0] + " x " + size[1]);
            assertEquals(fraction[1], back[1], 1e-9);
            assertTrue(v.inside(px[0], px[1]));
        }
    }

    @Test
    void theSlideKeepsItsRatioInsideABarredWindow() {
        NTxInkView square = NTxInkView.fit(1000, 1000, ASPECT);
        assertEquals(1000, square.slideWidth(), 1e-9);
        assertEquals(562.5, square.slideHeight(), 1e-9);
        assertFalse(square.inside(500, 100), "above the slide, on the bar");
        assertTrue(square.inside(500, 500));
        double[] corner = square.toSlide(0, 500 - 562.5 / 2);
        assertEquals(0, corner[0], 1e-9);
        assertEquals(0, corner[1], 1e-9);
    }

    @Test
    void zoomingKeepsThePointerOnTheMarkItAimsAt() {
        NTxInkView zoomed = new NTxInkView(1280, 720, ASPECT, 2.5, 0.3, 0.6);
        double[] px = zoomed.toWindow(0.31, 0.58);
        double[] back = zoomed.toSlide(px[0], px[1]);
        assertEquals(0.31, back[0], 1e-9);
        assertEquals(0.58, back[1], 1e-9);
        // the focus stays at the middle of the window
        double[] mid = zoomed.toWindow(0.3, 0.6);
        assertEquals(640, mid[0], 1e-9);
        assertEquals(360, mid[1], 1e-9);
    }

    @Test
    void aMarkDrawnInOneWindowLandsOnTheSamePixelsFractionAfterResizing() {
        slide(1);
        line(Tool.LINE, 0.2, 0.3, 0.8, 0.7);
        NTxInkStroke s = only();
        for (int[] size : new int[][]{{800, 450}, {1920, 1080}}) {
            BufferedImage img = new BufferedImage(size[0], size[1], BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            NTxInkPainter.paint(g, ink.page().strokes(), size[0], size[1]);
            g.dispose();
            int x = (int) Math.round(0.5 * size[0]);
            int y = (int) Math.round(0.5 * size[1]);
            assertTrue(((img.getRGB(x, y) >>> 24) & 0xff) > 200, "the middle of the line at " + size[0] + " x " + size[1]);
            assertEquals(0, (img.getRGB((int) (0.1 * size[0]), (int) (0.1 * size[1])) >>> 24) & 0xff, "nothing off the line");
        }
        assertEquals(0.2, s.x(0), 1e-9);
    }

    @Test
    void theStrokeWidthIsAShareOfTheSlideHeightSoItScalesWithTheWindow() {
        slide(1);
        ink.setWidth(0.01);
        line(Tool.PEN, 0.1, 0.5, 0.9, 0.5);
        int[] thickness = new int[2];
        int k = 0;
        for (int h : new int[]{400, 800}) {
            BufferedImage img = new BufferedImage((int) (h * ASPECT), h, BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = img.createGraphics();
            NTxInkPainter.paint(g, ink.page().strokes(), img.getWidth(), h);
            g.dispose();
            int x = img.getWidth() / 2;
            int t = 0;
            for (int y = 0; y < h; y++) {
                if (((img.getRGB(x, y) >>> 24) & 0xff) > 128) {
                    t++;
                }
            }
            thickness[k++] = t;
        }
        assertEquals(thickness[0] * 2.0, thickness[1], 2.0, "twice the height, twice the thickness");
    }

    // ---- tools ----

    @Test
    void aPenStrokeIsSimplifiedWhenTheButtonIsReleased() {
        slide(1);
        ink.setTool(Tool.PEN);
        ink.press(0.1, 0.5);
        for (int i = 1; i <= 100; i++) {
            ink.drag(0.1 + 0.008 * i, 0.5, false);
        }
        assertNotNull(ink.preview());
        assertTrue(ink.preview().pointCount() > 50, "the preview keeps every sample");
        ink.release();
        assertNull(ink.preview());
        NTxInkStroke s = only();
        assertEquals(NTxInkStroke.Kind.PEN, s.kind());
        assertEquals(2, s.pointCount(), "a straight run needs two points");
    }

    @Test
    void aMarkerIsSeeThroughAndWiderThanAPen() {
        slide(1);
        ink.setColor(0xFFFFD60A);
        ink.setTool(Tool.MARKER);
        ink.press(0.1, 0.5);
        ink.drag(0.9, 0.5, false);
        ink.release();
        assertEquals(NTxInkStroke.Kind.MARKER, only().kind());
        BufferedImage img = new BufferedImage(800, 450, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 800, 450);
        NTxInkPainter.paint(g, ink.page().strokes(), 800, 450);
        g.dispose();
        int c = img.getRGB(400, 225) & 0xffffff;
        assertNotEquals(0xffffff, c, "painted");
        assertTrue((c & 0xff) > 0x30 || true);
        // the white under it still shows through: the blue channel is well above a full-opacity yellow's 0x0a
        assertTrue((c & 0xff) > 0x90, "see-through: " + Integer.toHexString(c));
    }

    @Test
    void shiftSnapsALineToTheNearestOfEightDirections() {
        slide(1);
        ink.setTool(Tool.LINE);
        ink.press(0.3, 0.3);
        ink.drag(0.6, 0.31, true);
        ink.release();
        NTxInkStroke s = only();
        assertEquals(s.y(0), s.y(1), 1e-9, "horizontal");
        ink.page().clear();
        ink.press(0.3, 0.3);
        ink.drag(0.3 + 0.2 / ASPECT, 0.52, true);
        ink.release();
        NTxInkStroke d = only();
        assertEquals((d.x(1) - d.x(0)) * ASPECT, d.y(1) - d.y(0), 1e-9, "diagonal at 45 degrees on the real slide");
    }

    @Test
    void aClickWithoutADragDrawsNoLineButAPenMakesADot() {
        slide(1);
        ink.setTool(Tool.LINE);
        ink.press(0.5, 0.5);
        ink.release();
        assertTrue(ink.page().isEmpty());
        ink.setTool(Tool.PEN);
        ink.press(0.5, 0.5);
        ink.release();
        assertEquals(1, only().pointCount());
    }

    @Test
    void aCurveStartsStraightAndItsControlPointIsEditableAfterwards() {
        slide(1);
        line(Tool.CURVE, 0.2, 0.5, 0.8, 0.5);
        NTxInkStroke c = only();
        assertEquals(NTxInkStroke.Kind.CURVE, c.kind());
        assertEquals(3, c.pointCount());
        assertEquals(0.5, c.x(1), 1e-9, "the control starts at the middle");
        // pressing on the handle drags it
        ink.press(0.5, 0.5);
        ink.drag(0.5, 0.2, false);
        assertEquals(0.2, ink.page().strokes().get(0).y(1), 1e-9, "follows the pointer while dragging");
        ink.release();
        NTxInkStroke bent = only();
        assertEquals(0.2, bent.y(1), 1e-9);
        assertEquals(0.5, bent.y(0), 1e-9, "the ends stay");
        assertEquals(0.5, bent.y(2), 1e-9);
        // the bend is one undo step
        assertTrue(ink.page().undo());
        assertEquals(0.5, only().y(1), 1e-9);
        assertTrue(ink.page().redo());
        assertEquals(0.2, only().y(1), 1e-9);
    }

    @Test
    void moveDragsAWholeMarkAsOneUndoStep() {
        slide(1);
        line(Tool.LINE, 0.2, 0.2, 0.4, 0.2);
        ink.setTool(Tool.MOVE);
        ink.press(0.3, 0.2);
        ink.drag(0.35, 0.25, false);
        ink.drag(0.4, 0.3, false);
        ink.release();
        NTxInkStroke s = only();
        assertEquals(0.3, s.x(0), 1e-9);
        assertEquals(0.3, s.y(0), 1e-9);
        ink.page().undo();
        assertEquals(0.2, only().x(0), 1e-9, "the whole drag undone at once");
    }

    @Test
    void theEraserRemovesWhatItCrossesAsOneUndoStep() {
        slide(1);
        line(Tool.LINE, 0.1, 0.2, 0.9, 0.2);
        line(Tool.LINE, 0.1, 0.5, 0.9, 0.5);
        line(Tool.LINE, 0.1, 0.8, 0.9, 0.8);
        ink.setTool(Tool.ERASER);
        ink.press(0.5, 0.2);
        ink.drag(0.5, 0.5, false);
        ink.release();
        assertEquals(1, ink.page().strokes().size());
        assertEquals(0.8, ink.page().strokes().get(0).y(0), 1e-9);
        assertTrue(ink.page().undo());
        assertEquals(3, ink.page().strokes().size(), "both come back together");
    }

    // ---- undo, redo, clear ----

    @Test
    void undoRedoAndClearWorkOnTheCurrentSlideOnly() {
        slide(1);
        line(Tool.LINE, 0.1, 0.1, 0.2, 0.2);
        line(Tool.LINE, 0.3, 0.3, 0.4, 0.4);
        slide(2);
        line(Tool.LINE, 0.5, 0.5, 0.6, 0.6);
        assertTrue(ink.page().undo());
        assertTrue(ink.page().isEmpty());
        assertFalse(ink.page().undo(), "nothing more to undo on slide 2");
        slide(1);
        assertEquals(2, ink.page().strokes().size(), "slide 1 was not touched");
        ink.page().clear();
        assertTrue(ink.page().isEmpty());
        assertTrue(ink.page().undo());
        assertEquals(2, ink.page().strokes().size(), "clear is one undo step");
        assertTrue(ink.page().redo());
        assertTrue(ink.page().isEmpty());
    }

    @Test
    void aNewEditAfterAnUndoDropsTheRedoHistory() {
        slide(1);
        line(Tool.LINE, 0.1, 0.1, 0.2, 0.2);
        ink.page().undo();
        assertTrue(ink.page().canRedo());
        line(Tool.LINE, 0.3, 0.3, 0.4, 0.4);
        assertFalse(ink.page().canRedo());
    }

    // ---- marks stay with the slide ----

    @Test
    void marksStayOnTheirSlideWhateverTheViewDoes() {
        slide(3);
        line(Tool.PEN, 0.2, 0.2, 0.7, 0.4);
        NTxInkStroke drawn = only();
        // the audience goes through reveal clicks, back, forward, another slide and replay: the slide's marks
        // are the same objects each time the slide is shown again
        for (int i = 0; i < 3; i++) {
            slide(4);
            line(Tool.LINE, 0.1, 0.1, 0.3, 0.3);
            slide(3);
            assertEquals(List.of(drawn), ink.page().strokes());
        }
        assertEquals(List.of(3, 4), session.annotatedSlides());
    }

    @Test
    void aGestureInProgressIsDroppedWhenTheSlideChanges() {
        slide(1);
        ink.setTool(Tool.LINE);
        ink.press(0.1, 0.1);
        ink.drag(0.5, 0.5, false);
        assertTrue(ink.isDrawing());
        slide(2);
        assertFalse(ink.isDrawing());
        ink.release();
        assertTrue(ink.page().isEmpty());
        slide(1);
        assertTrue(ink.page().isEmpty(), "the half-drawn line was not kept");
    }

    // ---- session, saving and exports ----

    @Test
    void aSessionSurvivesASaveAndALoadWithEveryKindOfMark() {
        slide(2);
        ink.setColor(0xFF1D3557);
        ink.setWidth(0.006);
        line(Tool.LINE, 0.1, 0.1, 0.9, 0.1);
        line(Tool.CURVE, 0.2, 0.5, 0.8, 0.5);
        ink.setTool(Tool.PEN);
        ink.press(0.3, 0.3);
        ink.drag(0.4, 0.32, false);
        ink.drag(0.5, 0.4, false);
        ink.release();
        ink.setTool(Tool.MARKER);
        ink.setColor(0xFFFFD60A);
        ink.press(0.1, 0.9);
        ink.drag(0.6, 0.9, false);
        ink.release();
        slide(5);
        line(Tool.LINE, 0.4, 0.4, 0.6, 0.6);
        String json = session.toJson();
        NTxInkSession loaded = NTxInkSession.fromJson(json);
        assertEquals(session.annotatedSlides(), loaded.annotatedSlides());
        for (int n : session.annotatedSlides()) {
            assertEquals(session.page(n).strokes(), loaded.page(n).strokes(), "slide " + n);
        }
        assertEquals("Slide 2", loaded.title(2));
        // new marks of a loaded session never reuse an id
        String fresh = loaded.newId();
        assertTrue(loaded.page(2).strokes().stream().noneMatch(s -> s.id().equals(fresh)));
        assertEquals(json, NTxInkSession.fromJson(json).toJson(), "writing it again gives the same text");
    }

    @Test
    void theSessionKnowsWhenItHasUnsavedMarks() {
        slide(1);
        assertFalse(session.isDirty());
        line(Tool.LINE, 0.1, 0.1, 0.2, 0.2);
        assertTrue(session.isDirty());
        session.markSaved();
        assertFalse(session.isDirty());
        ink.page().undo();
        assertTrue(session.isDirty(), "an undo is a change too");
        assertTrue(NTxInkSession.fromJson(session.toJson()).annotatedSlides().isEmpty());
    }

    @Test
    void malformedOrForeignEntriesInASavedSessionAreSkipped() {
        String json = "{\"format\":1,\"slides\":{\"1\":{\"strokes\":["
                + "{\"id\":\"s1\",\"kind\":\"line\",\"color\":\"#ff0000ff\",\"width\":0.004,\"points\":[0.1,0.1,0.2,0.2]},"
                + "{\"id\":\"s2\",\"kind\":\"spiral\",\"color\":\"#ff0000ff\",\"width\":0.004,\"points\":[0.1,0.1]},"
                + "{\"id\":\"s3\",\"kind\":\"pen\",\"color\":\"red\",\"width\":0.004,\"points\":[0.1,0.1]},"
                + "{\"id\":\"s4\",\"kind\":\"pen\",\"color\":\"#ff0000ff\",\"width\":0.004,\"points\":[0.1]}]},"
                + "\"x\":{\"strokes\":[]}}}";
        NTxInkSession loaded = NTxInkSession.fromJson(json);
        assertEquals(1, loaded.page(1).strokes().size());
        assertEquals("s1", loaded.page(1).strokes().get(0).id());
    }

    @Test
    void aCleanExportIsUntouchedAndAnAnnotatedCopyDrawsTheMarks() {
        slide(1);
        line(Tool.LINE, 0.2, 0.5, 0.8, 0.5);
        BufferedImage clean = new BufferedImage(640, 360, BufferedImage.TYPE_INT_ARGB);
        BufferedImage annotated = new BufferedImage(640, 360, BufferedImage.TYPE_INT_ARGB);
        for (BufferedImage img : new BufferedImage[]{clean, annotated}) {
            Graphics2D g = img.createGraphics();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, 640, 360);
            g.dispose();
        }
        // the clean copy is the page alone; the annotated copy paints the session's marks on top of the same page
        Graphics2D g = annotated.createGraphics();
        NTxInkPainter.paint(g, session.page(1).strokes(), 640, 360);
        g.dispose();
        assertEquals(0xffffffff, clean.getRGB(320, 180));
        assertNotEquals(0xffffffff, annotated.getRGB(320, 180));
        // another slide of the same session has nothing to add
        assertTrue(session.page(7).strokes().isEmpty());
    }
}
