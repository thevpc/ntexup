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
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Antenna components render without layout issues, also in narrow boxes and with long titles. */
class TestAntennasDeck {
    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static int colors(String page, List<String> warnings) throws Exception {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(("import(\"stdlib\" \"layout\" \"text\" \"rf\" \"antennas\")\n" + page).getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(800).setPageHeight(500).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        renderer.setLayoutIssueListener((p, i) -> warnings.add(i.text()));
        BufferedImage img = javax.imageio.ImageIO.read(new ByteArrayInputStream(renderer.renderImages(doc).get(0)));
        Set<Integer> s = new HashSet<>();
        for (int y = 0; y < img.getHeight(); y += 2) {
            for (int x = 0; x < img.getWidth(); x += 2) {
                s.add(img.getRGB(x, y));
            }
        }
        return s.size();
    }

    @Test
    void yagiShowsTheInputImpedanceAndArrayFactorTitlesFitTheirBox() throws Exception {
        List<String> w = new ArrayList<>();
        assertTrue(colors("page { yagi-uda(position:(2,2), size:(96,90), directors:1, show:\"all\") }", w) > 50);
        assertTrue(colors("page { array-factor(position:(2,2), size:(30,60), n:6, beta-d:180, alpha:90, psi:30, animate:false, theme:light, show-header) }", w) > 50);
        assertTrue(w.isEmpty(), w.toString());
    }
}
