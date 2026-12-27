package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NtxAnimationTimer;
import net.thevpc.ntexup.api.renderer.NtxPageLifecycle;
import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.htmlstatic.HtmlStaticDocumentRenderer;
import net.thevpc.ntexup.engine.renderer.ntxp.NtxpDocumentRenderer;
import net.thevpc.ntexup.lib.paintstream.PaintStreamCodec;
import net.thevpc.ntexup.lib.paintstream.PaintStreamDecoder;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * EXPORT-03: the same cue gives the same picture whether it is rendered from the source, replayed from the html
 * bundle or replayed from the packaged {@code .ntxp}. A cue is a position on the page's clock: the click it is in
 * and how long since that click. The deck builds on clicks (one with a nested sequence), has a flowing connector, a
 * timed wipe, styled text and an embedded picture; the replays use only what the package carries, no engine, no
 * font, no network.
 */
class TestPlaybackEquivalence {
    private static final long PERIOD = 100;
    private static final int WIDTH = 600;

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private final NTxEngine engine = new DefaultNTxEngine();
    private Path assetDir;

    private String deck() throws IOException {
        assetDir = Files.createTempDirectory("playback-assets");
        BufferedImage picture = new BufferedImage(80, 60, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = picture.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(0x1f77b4), 80, 60, new Color(0xff7f0e)));
        g.fillRect(0, 0, 80, 60);
        g.dispose();
        Path png = assetDir.resolve("picture.png");
        ImageIO.write(picture, "png", png.toFile());
        return "styles { @build { reveal-children: step } @enter { wipe-duration: 0.4, reveal-effect: slide-right } }\n"
                + "page(background-color: white) {\n"
                + "  text(\"Offline lesson\", position: (5, 4), origin: top-left, font-size: 26px, font-family: Serif, bold, italic)\n"
                + "  image(\"" + png.toUri() + "\", position: (5, 60), origin: top-left, size: (120px, 90px))\n"
                + "  rectangle(name: \"a\", at: (35, 35), size: (14, 10), background-color: \"#2266aa\")\n"
                + "  rectangle(name: \"b\", at: (85, 35), size: (14, 10), background-color: \"#aa6622\")\n"
                + "  connector(\"a\", \"b\", flow: dots(count: 3, size: 2, period: 5), stroke: 2)\n"
                + "  group(class: build, position: (0, 0), size: (100, 100), origin: top-left) {\n"
                + "    rectangle(class: enter, position: (35, 70), origin: top-left, size: (100px, 40px), background-color: \"#cc0000\")\n"
                + "    group(class: build, position: (0, 0), size: (100, 100), origin: top-left) {\n"
                + "      rectangle(position: (60, 70), origin: top-left, size: (100px, 40px), background-color: \"#00aa44\", reveal-after: 0.2, wipe-duration: 0.3)\n"
                + "      rectangle(position: (60, 85), origin: top-left, size: (100px, 40px), background-color: \"#8800cc\")\n"
                + "    }\n"
                + "  }\n"
                + "}\n"
                + "page { text(\"a page that never moves\", at: center) }\n";
    }

    private static NTxDocumentStreamRendererConfig config() {
        return new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(300).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false);
    }

    private static void tune(net.thevpc.ntexup.api.renderer.NTxDocumentStreamRenderer r) {
        r.setProperty(HtmlStaticDocumentRenderer.PROP_WIDTH, WIDTH);
        r.setProperty(HtmlStaticDocumentRenderer.PROP_PERIOD, (int) PERIOD);
        r.setProperty(HtmlStaticDocumentRenderer.PROP_MAX_SECONDS, 3);
    }

    // ---- the three packages, reduced to what a player gets: entries by name ----

    private Map<String, byte[]> htmlFolder(NTxCompiledDocument doc) throws IOException {
        var renderer = (HtmlStaticDocumentRenderer) engine.newStreamRenderer("html-static").get();
        renderer.setStreamRendererConfig(config());
        tune(renderer);
        NPath folder = NPath.of(Files.createTempDirectory("playback-html").toString());
        renderer.writeBundle(doc, folder);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        Path root = Path.of(folder.toString());
        try (var walk = Files.walk(root)) {
            for (Path p : walk.filter(Files::isRegularFile).toList()) {
                entries.put(root.relativize(p).toString().replace('\\', '/'), Files.readAllBytes(p));
            }
        }
        return entries;
    }

    private Map<String, byte[]> ntxp(NTxCompiledDocument doc) throws IOException {
        var renderer = (NtxpDocumentRenderer) engine.newStreamRenderer("ntxp").get();
        renderer.setStreamRendererConfig(config());
        tune(renderer);
        Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipInputStream zin = new ZipInputStream(new ByteArrayInputStream(renderer.buildContainer(doc)))) {
            for (ZipEntry e; (e = zin.getNextEntry()) != null; ) {
                if (!e.isDirectory()) {
                    entries.put(e.getName(), zin.readAllBytes());
                }
            }
        }
        return entries;
    }

    private static NElement json(byte[] bytes) {
        return NElementReader.ofJson().read(new String(bytes, StandardCharsets.UTF_8));
    }

    private static NElement field(NElement e, String name) {
        return e.asListContainer().flatMap(c -> c.get(name)).orNull();
    }

    /** A page as shipped: the time of each frame, its operations, and the frame where each click starts. */
    private record Shipped(List<Long> times, List<List<NElement>> frames, List<Integer> stepStarts) {
    }

    private static Shipped shipped(Map<String, byte[]> entries, int page) {
        NElement manifest = json(entries.get("manifest.json"));
        NElement pageEntry = field(manifest, "pages").asArray().get().stream().toList().get(page - 1);
        NElement data = json(entries.get(String.format("pages/page-%03d.json", page)));
        List<Long> times = new ArrayList<>();
        for (NElement f : field(data, "frames").asArray().get()) {
            times.add(field(f, "t").asLongValue().get());
        }
        List<Integer> starts = new ArrayList<>();
        NElement s = field(pageEntry, "stepStarts");
        if (s != null) {
            for (NElement e : s.asArray().get()) {
                starts.add(e.asIntValue().get());
            }
        }
        return new Shipped(times, PaintStreamCodec.decode(data), starts);
    }

    private static PaintStreamDecoder.Images images(Map<String, byte[]> entries) {
        Map<String, BufferedImage> cache = new LinkedHashMap<>();
        return sha -> {
            byte[] png = entries.get("assets/img/" + sha + ".png");
            if (png == null) {
                return null;
            }
            return cache.computeIfAbsent(sha, k -> TestPaintStreamDecoder.readPng(png));
        };
    }

    private static BufferedImage replay(List<NElement> ops, PaintStreamDecoder.Images images, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        PaintStreamDecoder decoder = new PaintStreamDecoder(images);
        Graphics2D g = out.createGraphics();
        try {
            decoder.replay(g, ops);
        } finally {
            g.dispose();
        }
        assertEquals(List.of(), List.copyOf(decoder.warnings()), "every shipped operation must be replayable offline");
        return out;
    }

    // ---- the source at a cue ----

    private static final class Clock implements NtxPageLifecycle {
        long elapsed;
        final NtxRevealSteps steps = new NtxRevealSteps();

        @Override public NtxRevealSteps revealSteps() { return steps; }
        @Override public int pageIndex() { return 0; }
        @Override public boolean isShowing() { return true; }
        @Override public long showStartTime() { return System.currentTimeMillis() - elapsed; }
        @Override public long showElapsedMillis() { return elapsed; }
        @Override public void requestFrame() { }
        @Override public NtxAnimationTimer newTimer(Object owner, long periodMs, Runnable tick) { return NtxAnimationTimer.NONE; }
    }

    /** The source rendered at page time {@code t}, after the clicks that had happened by then. */
    private BufferedImage source(NTxCompiledDocument doc, int page, long t, List<Long> clickTimes) {
        var clock = new Clock();
        NTxNodeRendererConfig cfg = new NTxNodeRendererConfig(WIDTH, 450).withAnimate(true);
        cfg.setUseCache(false);
        cfg.setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock);
        engine.renderImage(doc.pages().get(page - 1), cfg); // the first paint reports the click groups
        for (long click : clickTimes) {
            if (click <= t) {
                clock.steps.next(click);
            }
        }
        clock.elapsed = t;
        NTxNodeRendererConfig at = new NTxNodeRendererConfig(WIDTH, 450).withAnimate(true);
        at.setUseCache(false);
        at.setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock);
        return engine.renderImage(doc.pages().get(page - 1), at);
    }

    private static void dump(BufferedImage a, BufferedImage b, int i) throws IOException {
        if (System.getProperty("playback.dump") != null) {
            ImageIO.write(a, "png", new java.io.File(System.getProperty("playback.dump"), "src-" + i + ".png"));
            ImageIO.write(b, "png", new java.io.File(System.getProperty("playback.dump"), "html-" + i + ".png"));
        }
    }

    private static List<Long> clickTimes(Shipped s) {
        List<Long> clicks = new ArrayList<>();
        for (int start : s.stepStarts()) {
            clicks.add(s.times().get(start));
        }
        return clicks;
    }

    // ---- tests ----

    @Test
    void theHtmlBundleAndThePackageShipTheSameFramesForEveryPage() throws Exception {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck().getBytes(StandardCharsets.UTF_8)));
        var html = htmlFolder(doc);
        var packaged = ntxp(doc);
        for (String page : new String[]{"pages/page-001.json", "pages/page-002.json"}) {
            assertArrayEquals(html.get(page), packaged.get(page), page + ": the container carries exactly the bundle's frames");
        }
        assertEquals(new TreeSet<>(html.keySet().stream().filter(k -> k.startsWith("assets/")).toList()),
                new TreeSet<>(packaged.keySet().stream().filter(k -> k.startsWith("assets/")).toList()),
                "and the same embedded pictures");
    }

    @Test
    void everyShippedFrameReplaysWhatTheSourceDrawsAtTheSameCue() throws Exception {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck().getBytes(StandardCharsets.UTF_8)));
        var packaged = ntxp(doc);
        var data = shipped(packaged, 1);
        assertEquals(4, data.stepStarts().size(),
                "four clicks: the first child, the nested group, and its two children (found " + data.stepStarts() + ")");
        List<Long> clicks = clickTimes(data);
        var pixels = images(packaged);
        int checked = 0;
        for (int i = 0; i < data.frames().size(); i++) {
            long t = data.times().get(i);
            BufferedImage played = replay(data.frames().get(i), pixels, WIDTH, 450);
            BufferedImage expected = source(doc, 1, t, clicks);
            dump(expected, played, i);
            TestPaintStreamDecoder.assertLowFrequencyEqual(expected, played, "page 1 at " + t + " ms (frame " + i + ")");
            checked++;
        }
        assertTrue(checked >= 20, "the cues cover the clicks and their motion, " + checked + " frames");
    }

    @Test
    void theClickBoundariesAreCuesToo() throws Exception {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck().getBytes(StandardCharsets.UTF_8)));
        var html = htmlFolder(doc);
        var data = shipped(html, 1);
        var pixels = images(html);
        List<Long> clicks = clickTimes(data);
        assertFalse(clicks.isEmpty());
        for (int k = 0; k < data.stepStarts().size(); k++) {
            int first = data.stepStarts().get(k);
            // the first frame of a click, its midpoint and the last frame before the next click
            int last = (k + 1 < data.stepStarts().size() ? data.stepStarts().get(k + 1) : data.frames().size()) - 1;
            for (int i : new int[]{first, (first + last) / 2, last}) {
                long t = data.times().get(i);
                TestPaintStreamDecoder.assertLowFrequencyEqual(source(doc, 1, t, clicks),
                        replay(data.frames().get(i), pixels, WIDTH, 450), "click " + (k + 1) + " at " + t + " ms");
            }
        }
    }

    @Test
    void theConnectorFlowAndTheNestedMotionActuallyMoveBetweenCues() throws Exception {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck().getBytes(StandardCharsets.UTF_8)));
        var data = shipped(ntxp(doc), 1);
        // before the first click only the flow moves: two later cues in that stretch differ
        int stop = data.stepStarts().get(0);
        assertTrue(stop >= 3, "a stretch of flow frames before the first click, got " + stop);
        assertNotEquals(data.frames().get(0).toString(), data.frames().get(1).toString(), "the dots advance between cues");
        // the nested wipe (delay 0.2 s, 0.3 s long) gives frames that are neither hidden nor finished
        long distinct = data.frames().stream().map(Object::toString).distinct().count();
        assertTrue(distinct >= data.frames().size() / 2, distinct + " distinct frames of " + data.frames().size());
    }

    @Test
    void aPageThatNeverMovesShipsOneFrameThatEqualsTheSource() throws Exception {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck().getBytes(StandardCharsets.UTF_8)));
        var packaged = ntxp(doc);
        var data = shipped(packaged, 2);
        assertEquals(1, data.frames().size());
        TestPaintStreamDecoder.assertLowFrequencyEqual(source(doc, 2, 0, List.of()),
                replay(data.frames().get(0), images(packaged), WIDTH, 450), "page 2");
    }

    @Test
    void textTravelsAsGlyphOutlinesSoNoFontIsNeededToPlayIt() throws Exception {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck().getBytes(StandardCharsets.UTF_8)));
        var html = htmlFolder(doc);
        int textOps = 0;
        for (int page = 1; page <= 2; page++) {
            for (List<NElement> frame : shipped(html, page).frames()) {
                for (NElement op : frame) {
                    NElement kind = field(op, "k");
                    if (kind != null && "text".equals(kind.asStringValue().orElse(""))) {
                        textOps++;
                        assertNotNull(field(op, "outline"), "a text operation without its outline would need the viewer's own font: " + op);
                    }
                }
            }
        }
        assertTrue(textOps > 0, "the deck paints text");
        // the family named in the deck survives only as description beside the outline; the player draws the outline
        String player = new String(html.get("ntexup-player.js"), StandardCharsets.UTF_8);
        assertFalse(player.contains("@font-face"), "the player loads no font file");
    }

    @Test
    void theBundleAndThePackageAreSelfContainedOffline() throws Exception {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck().getBytes(StandardCharsets.UTF_8)));
        var html = htmlFolder(doc);
        var packaged = ntxp(doc);
        Pattern external = Pattern.compile("(?:src|href)\\s*=\\s*[\"']\\s*(?:https?:)?//|url\\(\\s*[\"']?(?:https?:)?//|import\\s+[^;]*from\\s*[\"']https?:|fetch\\(\\s*[\"']https?:");
        for (String file : List.of("index.html", "ntexup-player.js")) {
            String text = new String(html.get(file), StandardCharsets.UTF_8);
            Matcher m = external.matcher(text);
            assertFalse(m.find(), file + " must not load anything from the network: " + (m.hitEnd() ? "" : text.substring(Math.max(0, m.start() - 20), Math.min(text.length(), m.end() + 40))));
        }
        // every picture the pages paint travels with them, in the bundle and in the package
        NElement manifest = json(html.get("manifest.json"));
        NElement index = field(manifest, "imageAssets");
        assertNotNull(index);
        assertTrue(index.asArray().get().size() >= 1, "the deck paints one picture");
        for (var entries : List.of(html, packaged)) {
            Pattern sha = Pattern.compile("\"([0-9a-f]{64})\"");
            Matcher m = sha.matcher(new String(entries.get("pages/page-001.json"), StandardCharsets.UTF_8));
            int found = 0;
            while (m.find()) {
                assertTrue(entries.containsKey("assets/img/" + m.group(1) + ".png"), "picture " + m.group(1) + " is missing from the package");
                found++;
            }
            assertTrue(found >= 1, "the page refers to its picture by content hash");
        }
    }

    @Test
    void theStandaloneFileCarriesItsPicturesInsideItself() throws Exception {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck().getBytes(StandardCharsets.UTF_8)));
        var renderer = (HtmlStaticDocumentRenderer) engine.newStreamRenderer("html-static").get();
        renderer.setStreamRendererConfig(config());
        tune(renderer);
        renderer.setProperty(HtmlStaticDocumentRenderer.PROP_STANDALONE, Boolean.TRUE);
        NPath folder = NPath.of(Files.createTempDirectory("playback-standalone").toString());
        renderer.writeBundle(doc, folder);
        Path root = Path.of(folder.toString());
        List<String> files;
        try (var walk = Files.walk(root)) {
            files = walk.filter(Files::isRegularFile).map(p -> root.relativize(p).toString()).sorted().toList();
        }
        String html = Files.readString(root.resolve("index.html"));
        assertTrue(html.contains("data:image/png;base64,"), "the picture is inside the page");
        assertTrue(files.stream().noneMatch(f -> f.startsWith("assets")), "nothing else to carry: " + files);
        assertTrue(html.length() > 20_000, "pages, player and picture in one file");
    }
}
