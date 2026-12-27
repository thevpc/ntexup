package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxMotionTimeline.Easing;
import net.thevpc.ntexup.api.renderer.NTxPageTransition;
import net.thevpc.ntexup.api.renderer.NTxPageTransition.Frame;
import net.thevpc.ntexup.api.renderer.NTxPageTransition.Kind;
import net.thevpc.ntexup.api.renderer.NTxPageTransition.Run;
import net.thevpc.ntexup.api.renderer.NTxPageTransition.Spec;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** MOTION-07: slide transitions, played by the view and independent of the effects inside the pages. */
class TestPageTransitions {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final Spec SLIDE = new Spec(Kind.SLIDE_LEFT, 1.0, Easing.LINEAR);

    @Test
    void everyKindStartsOnTheEarlierPageAndEndsOnTheLaterOne() {
        for (Kind k : new Kind[]{Kind.FADE, Kind.SLIDE_LEFT, Kind.SLIDE_RIGHT, Kind.SLIDE_UP, Kind.SLIDE_DOWN}) {
            Frame start = NTxPageTransition.frame(k, 0);
            assertEquals(1, start.earlierAlpha(), k.name());
            assertEquals(0, start.earlierX(), k.name());
            assertEquals(0, start.earlierY(), k.name());
            assertTrue(start.laterAlpha() == 0 || Math.abs(start.laterX()) + Math.abs(start.laterY()) == 1, k + " later page is off screen or transparent");
            Frame end = NTxPageTransition.frame(k, 1);
            assertEquals(0, end.laterX(), k.name());
            assertEquals(0, end.laterY(), k.name());
            assertEquals(1, end.laterAlpha(), k.name());
            assertTrue(end.earlierAlpha() == 1 && (Math.abs(end.earlierX()) + Math.abs(end.earlierY()) == 1 || k == Kind.FADE),
                    k + " earlier page is gone or covered");
        }
    }

    @Test
    void slidesMoveBothPagesTogetherAndFadesCrossBlend() {
        Frame left = NTxPageTransition.frame(Kind.SLIDE_LEFT, 0.25);
        assertEquals(-0.25, left.earlierX(), 1e-12);
        assertEquals(0.75, left.laterX(), 1e-12, "the later page is exactly one page width behind the earlier one");
        Frame down = NTxPageTransition.frame(Kind.SLIDE_DOWN, 0.5);
        assertEquals(0.5, down.earlierY(), 1e-12);
        assertEquals(-0.5, down.laterY(), 1e-12);
        Frame fade = NTxPageTransition.frame(Kind.FADE, 0.3);
        assertEquals(0.3, fade.laterAlpha(), 1e-12);
        assertEquals(0, fade.laterX());
    }

    @Test
    void theCompositorDrawsTheTwoPagesAtTheirOffsetsAndOpacity() {
        BufferedImage red = solid(Color.RED);
        BufferedImage blue = solid(Color.BLUE);
        BufferedImage half = canvas();
        paint(half, red, blue, NTxPageTransition.frame(Kind.SLIDE_LEFT, 0.5));
        assertEquals(0xff0000, half.getRGB(20, 50) & 0xffffff, "left half still the earlier page");
        assertEquals(0x0000ff, half.getRGB(80, 50) & 0xffffff, "right half the later page");
        BufferedImage fade = canvas();
        paint(fade, red, blue, NTxPageTransition.frame(Kind.FADE, 0.5));
        int mix = fade.getRGB(50, 50) & 0xffffff;
        assertTrue(Math.abs(((mix >> 16) & 0xff) - 128) <= 2 && Math.abs((mix & 0xff) - 128) <= 2, Integer.toHexString(mix));
        BufferedImage missing = canvas();
        paint(missing, red, null, NTxPageTransition.frame(Kind.SLIDE_LEFT, 0.5));
        assertEquals(0xff0000, missing.getRGB(20, 50) & 0xffffff, "a page not rendered yet is left blank, not an error");
        assertEquals(0x000000, missing.getRGB(80, 50) & 0xffffff);
    }

    private static BufferedImage solid(Color c) {
        BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(c);
        g.fillRect(0, 0, 100, 100);
        g.dispose();
        return img;
    }

    private static BufferedImage canvas() {
        BufferedImage img = new BufferedImage(100, 100, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, 100, 100);
        g.dispose();
        return img;
    }

    private static void paint(BufferedImage target, BufferedImage earlier, BufferedImage later, Frame f) {
        Graphics2D g = target.createGraphics();
        NTxPageTransition.paint(g, earlier, later, f, 100, 100);
        g.dispose();
    }

    @Test
    void forwardRunsFromTheEarlierToTheLaterPageAndBackwardPlaysTheSameEdgeInReverse() {
        Run forward = NTxPageTransition.navigate(null, 0, 1, SLIDE);
        assertNotNull(forward);
        assertEquals(1, forward.destination());
        assertEquals(0, forward.position());
        forward.advance(0.25);
        assertEquals(0.25, forward.position(), 1e-12);
        assertFalse(forward.done());
        forward.advance(5);
        assertTrue(forward.done());
        assertEquals(1, forward.position());

        Run back = NTxPageTransition.navigate(null, 1, 0, SLIDE);
        assertNotNull(back);
        assertEquals(0, back.destination());
        assertEquals(1, back.position(), "starts on the later page");
        back.advance(0.25);
        assertEquals(0.75, back.position(), 1e-12);
        // the frames of the reverse are the forward frames in the opposite order
        Frame f = back.frame();
        assertEquals(NTxPageTransition.frame(Kind.SLIDE_LEFT, 0.75).laterX(), f.laterX(), 1e-12);
    }

    @Test
    void turningAroundMidTransitionContinuesFromWhereItIs() {
        Run run = NTxPageTransition.navigate(null, 0, 1, SLIDE);
        run.advance(0.6);
        Run turned = NTxPageTransition.navigate(run, 1, 0, SLIDE);
        assertEquals(0.6, turned.position(), 1e-12, "no jump when going back");
        assertEquals(0, turned.destination());
        turned.advance(0.2);
        assertEquals(0.4, turned.position(), 1e-12);
        Run again = NTxPageTransition.navigate(turned, 0, 1, SLIDE);
        assertEquals(0.4, again.position(), 1e-12, "and forward again");
        assertEquals(1, again.destination());
    }

    @Test
    void movingOnWhileATransitionRunsFinishesItAndStartsTheNext() {
        Run first = NTxPageTransition.navigate(null, 0, 1, SLIDE);
        first.advance(0.3);
        Run second = NTxPageTransition.navigate(first, 1, 2, SLIDE);
        assertTrue(first.done(), "the old transition is cancelled: snapped to its end");
        assertEquals(1, first.position());
        assertNotSame(first, second);
        assertEquals(1, second.earlier());
        assertEquals(0, second.position(), "the new one starts from its own beginning");
        first.advance(10);
        assertEquals(1, first.position(), "a cancelled transition cannot move again");
        assertEquals(0, second.position(), "and its late ticks do not touch the new one");
    }

    @Test
    void consecutiveAnimatedPagesGoForwardAndBackThroughEachEdgeInTurn() {
        // pages 0, 1, 2, 3; page 1 slides, page 2 fades, page 3 has no transition
        Spec[] entering = {Spec.NONE, SLIDE, new Spec(Kind.FADE, 0.5, Easing.LINEAR), Spec.NONE};
        Run run = null;
        int at = 0;
        String trace = "";
        for (int to : new int[]{1, 2, 3, 2, 1, 0}) {
            int edge = Math.max(at, to);
            run = NTxPageTransition.navigate(run, at, to, entering[edge]);
            trace += run == null ? "-" : run.spec().kind().name().charAt(0) + (to > at ? ">" : "<");
            if (run != null) {
                run.finish();
            }
            at = to;
        }
        // 0->1 slide forward, 1->2 fade forward, 2->3 none, 3->2 back over the (none) edge of page 3, 2->1 fade back, 1->0 slide back
        assertEquals("S>F>--F<S<", trace);
    }

    @Test
    void aJumpOverSeveralPagesOrAMissingTransitionIsImmediate() {
        assertNull(NTxPageTransition.navigate(null, 0, 3, SLIDE), "not adjacent");
        assertNull(NTxPageTransition.navigate(null, 0, 1, Spec.NONE));
        assertNull(NTxPageTransition.navigate(null, 0, 1, null));
        assertNull(NTxPageTransition.navigate(null, 2, 2, SLIDE));
        Run running = NTxPageTransition.navigate(null, 0, 1, SLIDE);
        assertNull(NTxPageTransition.navigate(running, 1, 5, SLIDE), "a jump cancels the running one and shows the target at once");
        assertTrue(running.done());
    }

    @Test
    void theViewersMotionModeReducesOrRemovesTheTransition() {
        Spec slide = new Spec(Kind.SLIDE_LEFT, 0.8, Easing.EASE_IN_OUT);
        assertSame(slide, slide.under(NTxReveal.Motion.FULL));
        Spec reduced = slide.under(NTxReveal.Motion.REDUCED);
        assertEquals(Kind.FADE, reduced.kind());
        assertEquals(NTxReveal.REDUCED_FADE, reduced.duration(), 1e-12);
        assertFalse(slide.under(NTxReveal.Motion.INSTANT).animated());
        assertNull(NTxPageTransition.navigate(null, 0, 1, slide.under(NTxReveal.Motion.INSTANT)), "instant: the page just changes");
    }

    @Test
    void anEasingShapesThePositionButNotTheDuration() {
        Run run = NTxPageTransition.navigate(null, 0, 1, new Spec(Kind.SLIDE_LEFT, 1.0, Easing.EASE_IN));
        run.advance(0.5);
        assertEquals(0.5, run.position(), 1e-12, "linear position, so the end is always reached on time");
        assertEquals(-0.25, run.frame().earlierX(), 1e-12, "eased: a quarter of the way at half the time");
    }

    @Test
    void thePageStylesDeclareTheTransitionThroughTheCascade() {
        var engine = new DefaultNTxEngine();
        String src = "styles { @deck { transition: slide-left, transition-duration: 0.6, transition-easing: ease-out } }\n"
                + "page(class: deck) { text(\"a\") }\npage(transition: fade) { text(\"b\") }\npage { text(\"c\") }";
        var doc = engine.loadDocument(new ByteArrayInputStream(src.getBytes(StandardCharsets.UTF_8)));
        var first = doc.page(0).get().compiledPage();
        var second = doc.page(1).get().compiledPage();
        var third = doc.page(2).get().compiledPage();
        assertEquals("slide-left", engine.<net.thevpc.nuts.elem.NElement>computePropertyValue(first, "transition").get().asStringValue().get());
        assertEquals(0.6, engine.<net.thevpc.nuts.elem.NElement>computePropertyValue(first, "transition-duration").get().asDoubleValue().get(), 1e-12);
        assertEquals("ease-out", engine.<net.thevpc.nuts.elem.NElement>computePropertyValue(first, "transition-easing").get().asStringValue().get());
        assertEquals("fade", engine.<net.thevpc.nuts.elem.NElement>computePropertyValue(second, "transition").get().asStringValue().get());
        assertTrue(engine.<net.thevpc.nuts.elem.NElement>computePropertyValue(third, "transition").isEmpty(), "no transition by default");
    }
}
