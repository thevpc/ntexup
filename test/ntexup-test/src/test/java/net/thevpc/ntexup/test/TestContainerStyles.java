package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestContainerStyles {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final int WIDTH = 320;

    @Test
    void gridAndTablePassTypographyToNestedContent() {
        String theme = "styles { @report { font-size: 22px, color: red, font-bold } }";
        for (String template : new String[]{
                "grid(2, 1, %s) { text(\"Alpha\") text(\"Beta\", color: blue) }",
                "table(columns: 2, %s) { text(\"Alpha\") text(\"Beta\", color: blue) }",
                "table(columns: 2, %s, data: [\"Alpha\", text(\"Beta\", color: blue)])",
                "table(columns: 1, %s) { grid(2, 1) { text(\"Alpha\") text(\"Beta\", color: blue) } }"
        }) {
            int[] direct = render("", template.formatted("font-size: 22px, color: red, font-bold"));
            assertTrue(count(direct, 0xffff0000) > 20, "missing inherited red in " + template);
            assertTrue(count(direct, 0xff0000ff) > 20, "missing local blue in " + template);
            assertArrayEquals(direct, render(theme, template.formatted("class: report")), template);
            assertArrayEquals(direct, render(theme, template.formatted("class: report")), template);
            assertFalse(Arrays.equals(direct, render(theme, template.formatted("class: report, font-size: 12px"))), template);
        }
    }

    @Test
    void cellAndRowStylesApplyToTextAndAnInlineOverrideWins() {
        String rules = """
                styles {
                    @report {
                        font-size: 20px
                        row(row: 1) { color: red }
                        cell(col: 2) { color: blue }
                    }
                }
                """;
        int[] image = render(rules, "table(class: report, columns: 3) { \"Alpha\" text(\"Beta\") text(\"Gamma\", color: \"#ff00ff\") }");
        for (int color : new int[]{0xffff0000, 0xff0000ff, 0xffff00ff}) {
            assertTrue(count(image, color) > 15, Integer.toHexString(color) + " " + count(image, color));
        }
    }

    @Test
    void gridSelectorReachesNestedContentAndInnerRulesWin() {
        String rules = """
                styles {
                    @outer {
                        grid-cell(col: 1) { font-size: 21px, color: red }
                        grid-cell(col: 2) { color: blue }
                    }
                }
                """;
        String grid = "grid(2, 1, class: outer) { grid(1, 1) { text(\"Nested\") } text(\"Local\", color: green) }";
        int[] image = render(rules, grid);
        assertTrue(count(image, 0xffff0000) > 25);
        assertEquals(0, count(image, 0xff0000ff));
        assertArrayEquals(image, render("", "grid(2, 1) { grid(1, 1) { text(\"Nested\", color: red, font-size: 21px) } "
                + "text(\"Local\", color: green) }"));
    }

    @Test
    void scoreboardThemeAndPaletteFollowStylePrecedence() {
        String board = "scoreboard(title: \"Results\", scores: [{name: \"One\", score: 8}, {name: \"Two\", score: 4}], %s)";
        String props = "theme: light, palette: [\"#ef1010\", \"#2288dd\"], show-rank: false, limit: 1, gap: 0.25";
        String theme = "styles { @ranking { " + props + " } }";
        int[] direct = render("", board.formatted(props));
        long red = Arrays.stream(direct)
                .filter(pixel -> (pixel >> 16 & 255) > 190 && (pixel >> 8 & 255) < 85)
                .count();
        assertTrue(red > 100, "the first palette color should be visible");
        assertArrayEquals(direct, render(theme, board.formatted("class: ranking")));
        assertArrayEquals(direct, render(theme, board.formatted("class: ranking")));
        assertArrayEquals(render("", board.formatted(props.replace("light", "dark"))),
                render(theme, board.formatted("class: ranking, theme: dark")));
        assertFalse(Arrays.equals(direct, render("", board.formatted("theme: dark"))));
    }

    @Test
    void progressSkinCanBeThemedAndOverridden() {
        String theme = "styles { @meter { skin: knob } }";
        String view = "progress-view(value: 0.65, %s)";
        int[] knob = render("", view.formatted("skin: knob"));
        int[] bar = render("", view.formatted("skin: bar"));
        assertFalse(Arrays.equals(knob, bar));
        assertFalse(Arrays.equals(bar, render("", view.replace("0.65", "0.15").formatted("skin: bar"))));
        assertArrayEquals(knob, render(theme, view.formatted("class: meter")));
        assertArrayEquals(bar, render(theme, view.formatted("class: meter, skin: bar")));
    }

    private long count(int[] pixels, int color) {
        return Arrays.stream(pixels).filter(p -> p == color).count();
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
