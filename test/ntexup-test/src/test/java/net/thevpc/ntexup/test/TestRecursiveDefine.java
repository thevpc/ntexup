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

/** A component may call itself with arguments built from its own parameters. */
class TestRecursiveDefine {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final String REC = "import(\"stdlib\" \"layout\" \"text\" \"shapes2d\")\n"
            + "@define rec(level, x, y){\n"
            + "  if(level <= 0){ rectangle(position:(x, y), size:(4, 4), origin:top-left, background-color:\"#d4a017\") }\n"
            + "  if(level > 0){ rec(level - 1, x, y) rec(level - 1, x + 10, y + 10) }\n"
            + "}\n";

    @Test
    void aComponentCanCallItselfBeyondOneLevel() throws Exception {
        long one = gold(1);
        assertEquals(one * 3, gold(2), "level 2 draws three distinct squares");
        assertEquals(one * 4, gold(3), "level 3 draws four distinct squares");
    }

    private static long gold(int level) throws Exception {
        Path f = Files.createTempFile("rec-", ".ntx");
        try {
            Files.writeString(f, REC + "page { rec(" + level + ", 10, 10) }\n");
            var engine = new DefaultNTxEngine();
            var doc = engine.loadDocument(NPath.of(f.toString()));
            BufferedImage img = engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(640, 360).withAnimate(false).withPrint(true));
            long n = 0;
            for (int x = 0; x < img.getWidth(); x++) {
                for (int y = 0; y < img.getHeight(); y++) {
                    int p = img.getRGB(x, y);
                    if ((p >> 16 & 0xff) > 150 && (p >> 8 & 0xff) > 100 && (p & 0xff) < 80) {
                        n++;
                    }
                }
            }
            return level == 1 ? n / 2 : n;
        } finally {
            Files.deleteIfExists(f);
        }
    }
}
