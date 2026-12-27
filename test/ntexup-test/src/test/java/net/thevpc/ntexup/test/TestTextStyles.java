package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.*;

class TestTextStyles {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @Test
    void textSourceListAndEquationShareStylePrecedence() {
        for (String node : new String[]{
                "text(\"alpha beta gamma delta\", %s)",
                "source(java, \"int alpha = 123;\", %s)",
                "ol(%s) { text(\"first item\") text(\"second item\") }",
                "ul(%s) { text(\"alpha beta gamma delta\", text-wrap: wrap) }",
                "eq(\"x^2+y^2\", %s)"
        }) {
            String style = "font-size: 19px, width: 150px, padding: 8px, text-align: right, text-wrap: wrap";
            String theme = "styles { @sample { " + style + " } }";
            int[] direct = render("", node.formatted(style));
            assertTrue(inkLeft(direct) < WIDTH, node);
            assertArrayEquals(direct, render(theme, node.formatted("class: sample")), node);
            assertArrayEquals(direct, render(theme, node.formatted("class: sample")), node);
            int[] small = render("", node.formatted(style.replace("19px", "12px")));
            assertFalse(Arrays.equals(direct, small), node);
            assertArrayEquals(small, render(theme, node.formatted("class: sample, font-size: 12px")), node);
        }
    }

    @Test
    void listTypographyReachesTheItemAndKeepsItsOwnOverrides() {
        String template = "ul(width: 210px, %s) { text(\"inherited words\", %s) }";
        String typography = "font-size: 22px, font-family: Monospaced, color: red";
        int[] inherited = render("", template.formatted(typography, "text-wrap: wrap"));
        assertTrue(Arrays.stream(inherited).filter(p -> p == 0xffff0000).count() > 50);
        assertArrayEquals(inherited, render("", template.formatted(typography, typography)));
        String childRule = "styles { @ul-item { color: blue } }";
        assertArrayEquals(render("", template.formatted(typography, "color: blue")),
                render(childRule, template.formatted(typography, "text-wrap: wrap")));
    }

    @Test
    void explicitWidthAlignsFormulaInsideThePaddedBox() {
        String deck = "eq(\"x^2\", font-size: 20px, width: 160px, padding: 10px, text-align: %s)";
        int left = inkLeft(render("", deck.formatted("left")));
        int center = inkLeft(render("", deck.formatted("center")));
        int right = inkLeft(render("", deck.formatted("right")));
        assertTrue(right - left > 80, "left=" + left + " right=" + right);
        assertEquals((left + right) / 2.0, center, 1.0);
    }

    @Test
    void itemFontOverridesListTypographyAndListWidthControlsWrapping() {
        String list = "ul(width: %dpx, font-size: %dpx, text-wrap: wrap, padding: 5px) { "
                + "text(\"a short line with many small words\", font-size: 16px) }";
        int[] narrow = render("", list.formatted(135, 18));
        assertArrayEquals(narrow, render("", list.formatted(135, 24)));
        assertTrue(inkBottom(narrow) > inkBottom(render("", list.formatted(290, 18))) + 10);
    }

    @Test
    void blankLinesHaveTheSameHeightAsTheStyledText() {
        for (String type : new String[]{"source", "text"}) {
            String node = type + "(\"first\n%s\nlast\", font-size: 24px)";
            int blank = inkBottom(render("", node.formatted("")));
            int filled = inkBottom(render("", node.formatted("middle")));
            assertTrue(blank > 40, type + " blank=" + blank + " filled=" + filled);
            assertEquals(filled, blank, 1, type);
        }
    }

    private int inkBottom(int[] pixels) {
        for (int i = pixels.length - 1; i >= 0; i--) {
            if ((pixels[i] >>> 24) != 0 && (pixels[i] & 0xffffff) != 0xffffff) {
                return i / WIDTH;
            }
        }
        fail("empty rendering");
        return -1;
    }

    private static final int WIDTH = 320;

    private int inkLeft(int[] pixels) {
        int left = WIDTH;
        for (int i = 0; i < pixels.length; i++) {
            if ((pixels[i] >>> 24) != 0 && (pixels[i] & 0xffffff) != 0xffffff) {
                left = Math.min(left, i % WIDTH);
            }
        }
        return left;
    }

    private int[] render(String styles, String content) {
        var engine = new DefaultNTxEngine();
        String source = styles + "\npage(background-color: white, size: (320px, 240px)) { " + content + " }";
        var page = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)))
                .page(0).get();
        var image = engine.renderImage(page, new NTxNodeRendererConfig(WIDTH, 240).withPrint(true));
        return image.getRGB(0, 0, WIDTH, 240, null, 0, WIDTH);
    }
}
