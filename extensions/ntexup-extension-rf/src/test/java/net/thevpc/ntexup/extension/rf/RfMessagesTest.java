package net.thevpc.ntexup.extension.rf;

import org.junit.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

/**
 * The text of the rf components lives in {@code META-INF/ntexup/i18n/rf.<language>.tson}: every key the code asks for
 * exists, and English, French and Arabic define the same keys.
 */
public class RfMessagesTest {
    private static Set<String> keysOf(String lang) throws Exception {
        try (InputStream in = RfMessagesTest.class.getClassLoader().getResourceAsStream("META-INF/ntexup/i18n/rf." + lang + ".tson")) {
            assertTrue("missing bundle for " + lang, in != null);
            Matcher m = Pattern.compile("\"(rf\\.[^\"]+)\"\\s*:").matcher(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            Set<String> keys = new TreeSet<>();
            while (m.find()) {
                keys.add(m.group(1));
            }
            return keys;
        }
    }

    private static Set<String> keysUsedInSources() throws Exception {
        Path src = Path.of("src/main/java");
        Set<String> used = new TreeSet<>();
        Pattern p = Pattern.compile("\"(rf\\.[a-z0-9.-]+)\"");
        try (Stream<Path> files = Files.walk(src)) {
            for (Path f : (Iterable<Path>) files.filter(x -> x.toString().endsWith(".java"))::iterator) {
                for (String line : Files.readAllLines(f)) {
                    if (line.contains("CACHE_KEY")) {
                        continue; // "rf.smith-chart.model" is a cache key, not a message
                    }
                    Matcher m = p.matcher(line);
                    while (m.find()) {
                        used.add(m.group(1));
                    }
                }
            }
        }
        return used;
    }

    @Test
    public void everyKeyTheCodeUsesIsDefined() throws Exception {
        Set<String> used = keysUsedInSources();
        assertTrue("keys used: " + used.size(), used.size() > 100);
        Set<String> missing = new TreeSet<>(used);
        missing.removeAll(keysOf("en"));
        assertEquals("used but not defined in rf.en.tson", Set.of(), missing);
    }

    @Test
    public void noKeyIsDefinedButUnused() throws Exception {
        Set<String> unused = new TreeSet<>(keysOf("en"));
        unused.removeAll(keysUsedInSources());
        assertEquals("defined in rf.en.tson but not used by the code", Set.of(), unused);
    }

    @Test
    public void everyLanguageDefinesTheSameKeys() throws Exception {
        Set<String> en = keysOf("en");
        for (String lang : new String[]{"fr", "ar"}) {
            Set<String> k = keysOf(lang);
            Set<String> missing = new TreeSet<>(en);
            missing.removeAll(k);
            Set<String> extra = new TreeSet<>(k);
            extra.removeAll(en);
            assertEquals(lang + " lacks keys", Set.of(), missing);
            assertEquals(lang + " has keys english does not", Set.of(), extra);
        }
    }
}
