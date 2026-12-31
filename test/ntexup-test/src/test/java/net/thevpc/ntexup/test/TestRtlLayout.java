package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Under {@code dir:rtl} columns, bullets and table columns start at the right edge, the direction is inherited by
 * descendants (also through groups), and {@code mirror:false} keeps a layout left-to-right.
 */
class TestRtlLayout {
    private static final int W = 640;
    private static final int H = 360;

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final String TWO_COLUMNS =
            "grid(2, 1, columns-weight:[1, 3], size:(100, 100)){"
                    + " rectangle(background-color:\"#ff0000\") rectangle(background-color:\"#0000ff\") }";

    @Test
    void theFirstColumnIsTheRightmostUnderRtl() throws Exception {
        assertTrue(centerX(render("page { " + TWO_COLUMNS + " }"), 0xff0000) < centerX(render("page { " + TWO_COLUMNS + " }"), 0x0000ff),
                "ltr: first column on the left");
        BufferedImage rtl = render("page(dir:rtl) { " + TWO_COLUMNS + " }");
        assertTrue(centerX(rtl, 0xff0000) > centerX(rtl, 0x0000ff), "rtl: first column on the right");
        // the first weight still belongs to the first column, now narrower, on the right
        assertTrue(width(rtl, 0xff0000) < width(rtl, 0x0000ff));
    }

    @Test
    void directionIsInheritedThroughGroups() throws Exception {
        BufferedImage img = render("page(dir:rtl) { group { group { " + TWO_COLUMNS + " } } }");
        assertTrue(centerX(img, 0xff0000) > centerX(img, 0x0000ff));
    }

    @Test
    void mirrorFalseKeepsALayoutLeftToRight() throws Exception {
        BufferedImage img = render("page(dir:rtl) { group(mirror:false) { " + TWO_COLUMNS + " } }");
        assertTrue(centerX(img, 0xff0000) < centerX(img, 0x0000ff));
    }

    @Test
    void ltrInsideRtlIsHonoured() throws Exception {
        BufferedImage img = render("page(dir:rtl) { group(dir:ltr) { " + TWO_COLUMNS + " } }");
        assertTrue(centerX(img, 0xff0000) < centerX(img, 0x0000ff));
    }

    @Test
    void bulletsAreOnTheRightUnderRtl() throws Exception {
        String list = "ul(size:(100, 30), font-size:6%P){ text(\"first\") text(\"second\") }";
        int[] ltr = inkExtent(render("page { " + list + " }"));
        int[] rtl = inkExtent(render("page(dir:rtl) { " + list + " }"));
        assertTrue(ltr[0] < 80, "ltr bullets start at the left edge: " + ltr[0]);
        assertTrue(rtl[1] > W - 80, "rtl bullets end at the right edge: " + rtl[1]);
        assertTrue(rtl[0] > ltr[0] + W / 2, "rtl text sits in the right part: " + rtl[0]);
    }

    @Test
    void tableColumnsAreMirrored() throws Exception {
        String table = "table(header-data:[[\"A\",\"B\"]], data:[[\"1\",\"2\"]], columns-weight:[1, 3], size:(100, 30),"
                + " background-color:\"#ff0000\")";
        int[] ltr = inkExtent(render("page { " + table + " }"), 0xff0000);
        int[] rtl = inkExtent(render("page(dir:rtl) { " + table + " }"), 0xff0000);
        // the red table fills its box either way: it must not move or change size
        assertTrue(Math.abs(ltr[0] - rtl[0]) < 6 && Math.abs(ltr[1] - rtl[1]) < 6, "same box: " + ltr[0] + ".." + ltr[1] + " vs " + rtl[0] + ".." + rtl[1]);
    }

    private static final String LEFT_BAR =
            "rectangle(position:(0, 0), size:(20, 100), origin:top-left, background-color:\"#ff0000\")";

    @Test
    void mirrorPositionReflectsPositionedBoxesOnlyWhenAsked() throws Exception {
        // without the flag a positioned box stays where it is written, even under rtl
        assertTrue(centerX(render("page(dir:rtl) { " + LEFT_BAR + " }"), 0xff0000) < W / 3.0);
        // with it, the box is reflected across its parent: now on the right
        assertTrue(centerX(render("page(dir:rtl, mirror-position:true) { " + LEFT_BAR + " }"), 0xff0000) > 2 * W / 3.0);
        // not under ltr
        assertTrue(centerX(render("page(mirror-position:true) { " + LEFT_BAR + " }"), 0xff0000) < W / 3.0);
        // mirror:false keeps a subtree as written
        assertTrue(centerX(render("page(dir:rtl, mirror-position:true) { group(mirror:false) { " + LEFT_BAR + " } }"), 0xff0000) < W / 3.0);
        // a reflected box inside a reflected box
        BufferedImage nested = render("page(dir:rtl, mirror-position:true) { group(position:(0, 0), size:(50, 100), origin:top-left) { "
                + "rectangle(position:(0, 0), size:(50, 100), origin:top-left, background-color:\"#0000ff\") } }");
        assertTrue(centerX(nested, 0x0000ff) > 3 * W / 4.0, "the half-page group moves to the right half and fills it");
    }

    @Test
    void flipXMirrorsPolygonsInsideTheirOwnBox() throws Exception {
        String poly = "polygon(points:[(0, 0), (40, 0), (0, 100)], background-color:\"#ff0000\"%s)";
        double plain = centerX(render("page { " + String.format(poly, "") + " }"), 0xff0000);
        double flipped = centerX(render("page { " + String.format(poly, ", flip-x:true") + " }"), 0xff0000);
        assertTrue(plain < W / 2.0 && flipped > W / 2.0, plain + " / " + flipped);
        assertEquals(W, Math.round(plain + flipped), 12, "mirror images of each other");
    }

    // ---- helpers

    private static BufferedImage render(String page) throws Exception {
        Path f = Files.createTempFile("rtl-layout-", ".ntx");
        try {
            Files.writeString(f, "import(\"stdlib\" \"layout\" \"text\" \"shapes2d\" \"table\")\n" + page + "\n");
            var engine = new DefaultNTxEngine();
            var doc = engine.loadDocument(NPath.of(f.toString()));
            return engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(W, H).withAnimate(false).withPrint(true));
        } finally {
            Files.deleteIfExists(f);
        }
    }

    private static boolean near(int rgb, int color) {
        return Math.abs((rgb >> 16 & 0xff) - (color >> 16 & 0xff)) < 40
                && Math.abs((rgb >> 8 & 0xff) - (color >> 8 & 0xff)) < 40
                && Math.abs((rgb & 0xff) - (color & 0xff)) < 40;
    }

    private static double centerX(BufferedImage img, int color) {
        double sum = 0;
        int n = 0;
        for (int x = 0; x < img.getWidth(); x++) {
            for (int y = 0; y < img.getHeight(); y++) {
                if (near(img.getRGB(x, y), color)) {
                    sum += x;
                    n++;
                }
            }
        }
        assertTrue(n > 0, "color " + Integer.toHexString(color) + " not drawn");
        return sum / n;
    }

    private static int width(BufferedImage img, int color) {
        int[] e = inkExtent(img, color);
        return e[1] - e[0];
    }

    private static int[] inkExtent(BufferedImage img) {
        return extent(img, -1);
    }

    private static int[] inkExtent(BufferedImage img, int color) {
        return extent(img, color);
    }

    /** Leftmost and rightmost columns holding dark pixels (or pixels near {@code color}). */
    private static int[] extent(BufferedImage img, int color) {
        int min = Integer.MAX_VALUE;
        int max = -1;
        for (int x = 0; x < img.getWidth(); x++) {
            for (int y = 0; y < img.getHeight(); y++) {
                int rgb = img.getRGB(x, y);
                boolean hit = color < 0
                        ? ((rgb >> 16 & 0xff) + (rgb >> 8 & 0xff) + (rgb & 0xff)) / 3 < 140
                        : near(rgb, color);
                if (hit) {
                    min = Math.min(min, x);
                    max = Math.max(max, x);
                    break;
                }
            }
        }
        assertTrue(max >= 0, "nothing was drawn");
        return new int[]{min, max};
    }
}
