package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Classes are applied by writing {@code @name} in front of a component. There is no separate "role": the old
 * {@code role: name} argument is refused with a message and has no effect.
 */
class TestClassAnnotations {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final String STYLES = "styles { @red { background-color: \"#ff0000\" } @green { background-color: \"#00ff00\" } }\n";

    private int color(String component) {
        var engine = new DefaultNTxEngine();
        String src = STYLES + "page(background-color: white) { " + component + " }";
        var page = engine.loadDocument(new ByteArrayInputStream(src.getBytes(StandardCharsets.UTF_8))).page(0).get();
        var img = engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(false).withPrint(true));
        return img.getRGB(50, 50) & 0xffffff;
    }

    private static final String BOX = "rectangle(position: (0, 0), origin: top-left, size: (100px, 100px)%s)";

    @Test
    void anAnnotationInFrontOfTheComponentAppliesTheClass() {
        assertEquals(0xff0000, color("@red " + BOX.formatted("")));
        assertEquals(0xffffff, color(BOX.formatted("")), "without it the rectangle has no fill");
    }

    @Test
    void severalAnnotationsAnAnnotationListAndTheClassArgumentAreTheSame() {
        int viaArgument = color(BOX.formatted(", class: [red, green]"));
        assertEquals(0x00ff00, viaArgument, "the later class wins");
        assertEquals(viaArgument, color("@red @green " + BOX.formatted("")));
        assertEquals(viaArgument, color("@(red, green) " + BOX.formatted("")));
        assertEquals(0xff0000, color("@green @red " + BOX.formatted("")), "order decides, not the list");
    }

    @Test
    void anInlinePropertyStillBeatsAClass() {
        assertEquals(0x0000ff, color("@red " + BOX.formatted(", background-color: \"#0000ff\"")));
    }

    @Test
    void theOldRoleArgumentIsRefusedAndStylesNothing() {
        assertEquals(0xffffff, color(BOX.formatted(", role: red")), "role: red must not apply @red any more");
    }

    @Test
    void annotationsWorkOnContainersAndTheirChildren() {
        String quiz = "styles { @quiz { columns: 2; rows: 1 } @answer { background-color: \"#ff0000\" } }\n"
                + "page(background-color: white) { @quiz grid(position: (0, 0), origin: top-left, size: (200px, 100px)) {"
                + " rectangle(size: (50px, 50px)) @answer rectangle(size: (50px, 50px)) } }";
        var engine = new DefaultNTxEngine();
        var page = engine.loadDocument(new ByteArrayInputStream(quiz.getBytes(StandardCharsets.UTF_8))).page(0).get();
        var img = engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(false).withPrint(true));
        int red = 0;
        for (int y = 0; y < 400; y++) {
            for (int x = 0; x < 600; x++) {
                if ((img.getRGB(x, y) & 0xffffff) == 0xff0000) {
                    red++;
                }
            }
        }
        assertTrue(red > 500, "the answer cell is red, got " + red);
    }
}
