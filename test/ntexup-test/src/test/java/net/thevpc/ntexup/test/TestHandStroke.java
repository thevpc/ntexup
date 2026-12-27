package net.thevpc.ntexup.test;

import net.thevpc.ntexup.engine.renderer.elem2d.strokes.HandStroke;
import net.thevpc.ntexup.engine.renderer.elem2d.strokes.SloppyStroke;
import net.thevpc.ntexup.engine.renderer.elem2d.strokes.WobbleStroke;
import org.junit.jupiter.api.Test;

import java.awt.*;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Rectangle2D;

import static org.junit.jupiter.api.Assertions.*;

/** Hand-drawn strokes draw the same shape the same way every time, and stay near the geometry they trace. */
class TestHandStroke {
    private static boolean same(Shape a, Shape b) {
        return a.getBounds2D().equals(b.getBounds2D())
                && a.getPathIterator(null).getWindingRule() == b.getPathIterator(null).getWindingRule()
                && area(a) == area(b);
    }

    private static long area(Shape s) {
        Rectangle r = s.getBounds();
        long hits = 0;
        for (int x = r.x; x < r.x + r.width; x += 2) {
            for (int y = r.y; y < r.y + r.height; y += 2) {
                if (s.contains(x, y)) {
                    hits++;
                }
            }
        }
        return hits;
    }

    @Test
    void theSameShapeIsDrawnTheSameWayEveryTime() {
        Shape box = new Rectangle2D.Double(10, 10, 200, 80);
        assertTrue(same(new HandStroke(2.5f, 1.2f, 2).createStrokedShape(box), new HandStroke(2.5f, 1.2f, 2).createStrokedShape(box)));
        assertTrue(same(new SloppyStroke(null, 4).createStrokedShape(box), new SloppyStroke(null, 4).createStrokedShape(box)));
        assertTrue(same(new WobbleStroke(2, 2, 1).createStrokedShape(box), new WobbleStroke(2, 2, 1).createStrokedShape(box)));
        // one stroke object reused for many renders keeps drawing the same thing
        Stroke s = new HandStroke(2f, 1f, 2);
        assertTrue(same(s.createStrokedShape(box), s.createStrokedShape(box)));
    }

    @Test
    void differentShapesGetDifferentHands() {
        Stroke s = new HandStroke(2f, 2f, 2);
        Shape a = new Rectangle2D.Double(10, 10, 200, 80);
        Shape b = new Rectangle2D.Double(30, 50, 200, 80);
        Rectangle2D ba = s.createStrokedShape(a).getBounds2D();
        Rectangle2D bb = s.createStrokedShape(b).getBounds2D();
        assertNotEquals(ba.getWidth(), bb.getWidth(), 1e-6, "the drift depends on the geometry");
    }

    @Test
    void theDriftStaysCloseToTheLine() {
        Shape oval = new Ellipse2D.Double(10, 10, 160, 80);
        Rectangle2D b = new HandStroke(2.5f, 1f, 2).createStrokedShape(oval).getBounds2D();
        Rectangle2D o = oval.getBounds2D();
        assertTrue(b.getMinX() > o.getMinX() - 6 && b.getMaxX() < o.getMaxX() + 6, b.toString());
        assertTrue(b.getMinY() > o.getMinY() - 6 && b.getMaxY() < o.getMaxY() + 6, b.toString());
        assertTrue(b.getWidth() > o.getWidth() - 2, "it still goes all the way around");
    }
}
