package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * The feature showcase (the sibling {@code ntexup-doc-slides} project) must load and draw every page without a
 * warning or an error, and keep its chapters in order. Skipped when the showcase is not checked out beside this
 * repository.
 */
class TestShowcaseDeck {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static Path main() {
        Path here = Path.of("").toAbsolutePath();
        for (Path p = here; p != null; p = p.getParent()) {
            Path candidate = p.resolve("ntexup-doc-slides").resolve("main.ntx");
            if (Files.isRegularFile(candidate)) {
                return candidate;
            }
        }
        return null;
    }

    private static final class Problems implements NTxLogger {
        final List<String> found = new ArrayList<>();

        private void note(NMsg message) {
            if (message.isError() || message.isWarning()) {
                found.add(String.valueOf(message));
            }
        }

        @Override public void log(NTxMsg msg) { note(msg.message()); }
        @Override public void log(NMsg message) { note(message); }
        @Override public void log(NMsg message, NTxSource source) { note(message); }
    }

    @Test
    void everyPageOfTheShowcaseDrawsWithoutWarnings() {
        Path main = main();
        assumeTrue(main != null, "ntexup-doc-slides is not beside this repository");
        var engine = new DefaultNTxEngine();
        Problems problems = new Problems();
        engine.addLog(problems);
        var doc = engine.loadDocument(NPath.of(main.toString()));
        int pages = doc.pages().size();
        for (int i = 0; i < pages; i++) {
            engine.renderImage(doc.pages().get(i), new NTxNodeRendererConfig(640, 360).withAnimate(false).withPrint(true));
        }
        assertTrue(pages >= 85, "the showcase has its ten chapters, got " + pages + " pages");
        assertEquals(List.of(), problems.found, "warnings and errors while drawing the showcase");
    }

    @Test
    void theChaptersAreNumberedInOrderAndEachSlideNamesItsChapter() throws Exception {
        Path main = main();
        assumeTrue(main != null, "ntexup-doc-slides is not beside this repository");
        Path pages = main.getParent().resolve("02-pages");
        List<String> chapters;
        try (var dirs = Files.list(pages)) {
            chapters = dirs.filter(Files::isDirectory).map(p -> p.getFileName().toString()).sorted().toList();
        }
        assertEquals(List.of("0001-cover", "0100-start", "0200-text", "0300-layout", "0400-styling", "0500-graphics",
                "0600-tables", "0700-motion", "0800-data-logic", "0850-components", "0900-checks-export", "0950-rf", "0960-antennas", "0970-languages", "9999-conclusion"), chapters);
        // tables live in one chapter only
        try (var walk = Files.walk(pages)) {
            for (Path p : walk.filter(f -> f.toString().endsWith(".ntx")).toList()) {
                String text = Files.readString(p);
                if (text.contains("table(") && !p.toString().contains("0600-tables") && !p.toString().contains("0700-motion")
                        && !p.toString().contains("0800-data-logic") && !p.toString().contains("0900-checks-export")) {
                    throw new AssertionError("table slide outside the tables chapter: " + p);
                }
            }
        }
    }
}
