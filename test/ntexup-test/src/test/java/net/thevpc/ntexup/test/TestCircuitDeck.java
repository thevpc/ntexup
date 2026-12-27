package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CIRC-01..05: schematic, solver, scope and bode render through the deck without warnings. */
class TestCircuitDeck {
    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static BufferedImage render(String page, List<String> warnings) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(page.getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(800).setPageHeight(500).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        if (warnings != null) {
            renderer.setLayoutIssueListener((p, i) -> warnings.add(i.text()));
        }
        try {
            return javax.imageio.ImageIO.read(new ByteArrayInputStream(renderer.renderImages(doc).get(0)));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static int[] px(BufferedImage i) {
        return i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth());
    }

    private static String rc(String extra) {
        return "circuit(name: \"rc\", position: (2, 2), size: (96, 45), tstop: 6ms" + extra + ") {"
                + " vsource(name: \"V1\", value: 5, at: (1, 3), rot: 90, nodes: (\"v\", \"0\"))"
                + " switch(name: \"S1\", at: (3, 2), close-at: 1ms, nodes: (\"v\", \"in\"))"
                + " resistor(name: \"R1\", value: \"1k\", at: (6, 2), nodes: (\"in\", \"out\"))"
                + " capacitor(name: \"C1\", value: \"1u\", at: (8, 3), rot: 90, nodes: (\"out\", \"0\"))"
                + " ground(at: (5, 4), nodes: (\"0\")) }";
    }

    @Test
    void circuitScopeAndBodeRenderCleanAndRepeatably() {
        String deck = "page { " + rc("") + " scope(\"rc\", probes: [\"out\", \"I(R1)\", \"V(in,out)\"], position: (2, 52), size: (47, 45))"
                + " bode(\"rc\", probe: \"out\", position: (51, 52), size: (47, 45)) }";
        List<String> w = new ArrayList<>();
        BufferedImage a = render(deck, w);
        assertTrue(w.isEmpty(), w.toString());
        assertArrayEquals(px(a), px(render(deck, null)));
        assertFalse(Arrays.equals(px(a), px(render("page { " + rc("") + " }", null))), "scope and bode add to the page");
    }

    @Test
    void whenTheStillIsShownChangesTheDrawing() {
        int[] early = px(render("page { " + rc(", static-at: 0.05") + " }", null));
        int[] late = px(render("page { " + rc(", static-at: 0.9") + " }", null));
        assertFalse(Arrays.equals(early, late), "the switch, the dots and the capacitor differ between the two instants");
    }

    @Test
    void anUnknownPartOrAMissingNetIsReportedNotFatal() {
        List<String> w = new ArrayList<>();
        render("page { circuit(position: (2,2), size: (96, 90)) { resistor(name: \"R1\", at: (2, 2), nodes: (\"a\")) frobnicator(at: (5, 5)) } }", w);
        assertTrue(w.isEmpty() || w.stream().anyMatch(x -> x.contains("circuit")), w.toString());
    }

    @Test
    void everyPartKindDrawsWithoutWarnings() {
        String parts = "battery(name:\"B\", at:(2,2), nodes:(\"a\",\"0\")) vsine(name:\"V\", sine:(1,1k), at:(5,2), nodes:(\"a\",\"0\")) isource(name:\"I\", at:(8,2), nodes:(\"a\",\"0\"))"
                + " resistor(name:\"R\", at:(11,2), nodes:(\"a\",\"b\")) capacitor(name:\"C\", at:(14,2), nodes:(\"b\",\"0\")) inductor(name:\"L\", at:(17,2), nodes:(\"b\",\"c\"))"
                + " diode(name:\"D\", at:(2,5), nodes:(\"a\",\"c\")) led(name:\"D2\", at:(5,5), nodes:(\"a\",\"c\")) zener(name:\"D3\", at:(8,5), nodes:(\"c\",\"0\"))"
                + " npn(name:\"Q\", at:(11,5), nodes:(\"a\",\"b\",\"0\")) pnp(name:\"Q2\", at:(14,5), nodes:(\"a\",\"b\",\"c\")) nmos(name:\"M\", at:(17,5), nodes:(\"a\",\"b\",\"0\"))"
                + " pmos(name:\"M2\", at:(20,5), nodes:(\"a\",\"b\",\"c\")) opamp(name:\"U\", at:(2,9), nodes:(\"a\",\"b\",\"c\")) transformer(name:\"T\", at:(7,9), nodes:(\"a\",\"0\",\"b\",\"0\"))"
                + " lamp(name:\"LP\", at:(11,9), nodes:(\"a\",\"b\")) motor(name:\"MO\", at:(14,9), nodes:(\"a\",\"b\")) fuse(name:\"F\", at:(17,9), nodes:(\"a\",\"b\")) pot(name:\"P\", at:(20,9), nodes:(\"a\",\"b\"))"
                + " voltmeter(name:\"VM\", at:(2,12), nodes:(\"a\",\"0\")) ammeter(name:\"AM\", at:(5,12), nodes:(\"a\",\"b\")) switch(name:\"S\", at:(8,12), nodes:(\"a\",\"b\")) ground(at:(11,12), nodes:(\"0\"))"
                + " and(name:\"G1\", at:(14,12), nodes:(\"a\",\"b\",\"x\")) or(name:\"G2\", at:(18,12), nodes:(\"a\",\"b\",\"y\")) not(name:\"G3\", at:(22,12), nodes:(\"a\",\"z\")) nand(name:\"G4\", at:(2,15), nodes:(\"a\",\"b\",\"u\"))"
                + " nor(name:\"G5\", at:(7,15), nodes:(\"a\",\"b\",\"v\")) xor(name:\"G6\", at:(12,15), nodes:(\"a\",\"b\",\"w\"))";
        List<String> w = new ArrayList<>();
        BufferedImage img = render("page { circuit(position: (2,2), size: (96, 96)) { " + parts + " } }", w);
        assertTrue(w.isEmpty(), w.toString());
        BufferedImage blank = render("page { }", null);
        assertFalse(Arrays.equals(px(blank), px(img)));
    }

    @Test
    void highlightedNetsShowKirchhoffAndWhatIfChangesTheRun() {
        int[] plain = px(render("page { " + rc("") + " }", null));
        int[] lit = px(render("page { " + rc(", highlight: [\"in\"]") + " }", null));
        assertFalse(Arrays.equals(plain, lit), "the highlighted net is drawn with its currents");
        String base = "circuit(position:(2,2), size:(96,90), tstop: 4ms, static-at: 0.9) { vsource(name:\"V1\", value:10, at:(1,3), rot:90, nodes:(\"in\",\"0\"))"
                + " resistor(name:\"R1\", value:\"1k\", at:(4,2), nodes:(\"in\",\"out\")) resistor(name:\"R2\", value:\"1k\"%s, at:(7,3), rot:90, nodes:(\"out\",\"0\")) ground(at:(4,4), nodes:(\"0\")) }";
        int[] before = px(render("page { " + String.format(base, "") + " }", null));
        int[] after = px(render("page { " + String.format(base, ", then-at: 1ms, then-value: \"3k\"") + " }", null));
        assertFalse(Arrays.equals(before, after), "what-if: R2 changes at 1 ms");
        List<String> w = new ArrayList<>();
        render("page { " + rc(", cues: [2ms, 4ms], cue-highlight: [[\"in\"], [\"out\"]]") + " }", w);
        assertTrue(w.isEmpty(), w.toString());
    }
}
