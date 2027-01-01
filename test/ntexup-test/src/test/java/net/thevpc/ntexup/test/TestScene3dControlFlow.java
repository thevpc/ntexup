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

import static org.junit.jupiter.api.Assertions.assertTrue;

/** scene3d accepts control flow and custom components, and solids draw feature edges. */
class TestScene3dControlFlow {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static BufferedImage render(String body) throws Exception {
        Path f = Files.createTempFile("s3d-", ".ntx");
        try {
            Files.writeString(f, "import(\"stdlib\" \"layout\" \"text\" \"shapes3d\")\n" + body);
            var engine = new DefaultNTxEngine();
            var doc = engine.loadDocument(NPath.of(f.toString()));
            return engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(640, 360).withAnimate(false).withPrint(true));
        } finally {
            Files.deleteIfExists(f);
        }
    }

    private static long count(BufferedImage img, java.util.function.IntPredicate test) {
        long n = 0;
        for (int x = 0; x < img.getWidth(); x++) {
            for (int y = 0; y < img.getHeight(); y++) {
                if (test.test(img.getRGB(x, y))) {
                    n++;
                }
            }
        }
        return n;
    }

    private static boolean gold(int p) {
        return (p >> 16 & 0xff) > 150 && (p >> 8 & 0xff) > 100 && (p & 0xff) < 80;
    }

    private static boolean dark(int p) {
        return (p >> 16 & 0xff) < 60 && (p >> 8 & 0xff) < 60 && (p & 0xff) < 60;
    }

    private static final String BOX = "box(position:(0,0,0), size:(20,4,20), background-color:\"#d4a017\")";

    @Test
    void ifAndCustomComponentsDrawInsideAScene() throws Exception {
        String scene = "@define slab(){ " + BOX + " }\n"
                + "page { scene3d(size:(100%P,100%P)) { if(true){ slab() } } }\n";
        assertTrue(count(render(scene), TestScene3dControlFlow::gold) > 200, "the component inside if draws");
        String none = "@define slab(){ " + BOX + " }\n"
                + "page { scene3d(size:(100%P,100%P)) { if(false){ slab() } } }\n";
        assertTrue(count(render(none), TestScene3dControlFlow::gold) == 0, "a false if draws nothing");
    }

    @Test
    void contourDrawsEdgesOnSolids() throws Exception {
        String plain = "page { scene3d(size:(100%P,100%P)) { extrude(outline:[(0,0),(20,0),(20,20),(0,20)], depth:4, position:(0,0,0), background-color:\"#d4a017\") } }\n";
        String edged = "page { scene3d(size:(100%P,100%P)) { extrude(outline:[(0,0),(20,0),(20,20),(0,20)], depth:4, position:(0,0,0), background-color:\"#d4a017\", draw-contour) } }\n";
        long a = count(render(plain), TestScene3dControlFlow::dark);
        long b = count(render(edged), TestScene3dControlFlow::dark);
        assertTrue(b > a, "edges add dark pixels: " + a + " -> " + b);
    }
}
