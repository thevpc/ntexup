package net.thevpc.ntexup.api.i18n;

import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Message lookup for decks and for the components that generate text (legends, headers, captions).
 *
 * <p>Messages live in TSON files holding one flat object, {@code {"antennas.visible-region": "Visible region: [{0}, {1}]"}}.
 * A key is looked up, first hit wins, in
 * <ol>
 *   <li>the deck bundle: {@code messages.<locale>.tson} next to the main file of the deck;</li>
 *   <li>the bundle of the key's namespace (the text before the first dot), shipped by an extension as the
 *       classpath resource {@code META-INF/ntexup/i18n/<namespace>.<locale>.tson}.</li>
 * </ol>
 * each over the locale chain {@code ar-MA, ar, en}. A key nobody defines answers the key itself and is reported.
 *
 * <p>The locale is, from the strongest: a {@code locale} property on the node (inherited), the
 * {@value #SYSTEM_PROPERTY} system property (the {@code --locale} option) or {@code NTEXUP_LOCALE}, the deck variable {@code locale},
 * then {@value #DEFAULT_LOCALE}.
 */
public final class NTxMessages {
    public static final String DEFAULT_LOCALE = "en";
    public static final String SYSTEM_PROPERTY = "ntexup.locale";
    /** deck bundle base name; override with the deck variable {@code messages} */
    public static final String DECK_BUNDLE = "messages";
    public static final String RESOURCE_DIR = "META-INF/ntexup/i18n/";

    private static final List<ClassLoader> LOADERS = new CopyOnWriteArrayList<>();
    private static final Map<String, Map<String, String>> FILE_CACHE = new ConcurrentHashMap<>();
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private NTxMessages() {
    }

    /** An extension's class loader, searched for {@link #RESOURCE_DIR} bundles. The engine registers every extension. */
    public static void registerLoader(ClassLoader loader) {
        if (loader != null && !LOADERS.contains(loader)) {
            LOADERS.add(loader);
        }
    }

    // ------------------------------------------------------------------ locale

    /** The locale for deck code (functions, directives): the option, the deck variable, the default. */
    public static String locale(NTxResolutionContext ctx) {
        String s = runLocale();
        if (isBlank(s) && ctx != null) {
            s = ctx.getVarValue("locale").map(NTxMessages::string).orElse(null);
        }
        return isBlank(s) ? DEFAULT_LOCALE : s.trim();
    }

    /** The locale asked for the whole run: the {@code --locale} option (a system property), or {@code NTEXUP_LOCALE}. */
    private static String runLocale() {
        Object option = System.getProperties().get(SYSTEM_PROPERTY);
        if (option != null && !isBlank(option.toString())) {
            return option.toString();
        }
        return System.getenv("NTEXUP_LOCALE");
    }

    /** The locale for a node being drawn: its {@code locale} property (inherited) wins over the rest. */
    public static String locale(NTxRendererContext ctx) {
        NElement e = ctx.computePropertyValue(NTxPropName.LOCALE).orNull();
        String s = e == null ? null : string(e);
        return isBlank(s) ? locale((NTxResolutionContext) ctx) : s.trim();
    }

    /** {@code ar-MA} gives {@code [ar-MA, ar, en]}. */
    public static List<String> chain(String locale) {
        List<String> r = new ArrayList<>();
        String l = isBlank(locale) ? DEFAULT_LOCALE : locale.trim().replace('_', '-');
        r.add(l);
        int dash = l.indexOf('-');
        if (dash > 0) {
            r.add(l.substring(0, dash));
        }
        if (!r.contains(DEFAULT_LOCALE)) {
            r.add(DEFAULT_LOCALE);
        }
        return r;
    }

    // ------------------------------------------------------------------ lookup

    /** The message of {@code key} for the locale, without reporting anything when it is missing. */
    public static Optional<String> find(NTxResolutionContext ctx, String locale, String key) {
        List<String> chain = chain(locale);
        Path deck = deckDirectory(ctx);
        String base = ctx == null ? DECK_BUNDLE : ctx.getVarValue("messages").map(NTxMessages::string).orElse(DECK_BUNDLE);
        for (String l : chain) {
            if (deck != null) {
                String v = fileBundle(deck.resolve(base + "." + l + ".tson")).get(key);
                if (v != null) {
                    return Optional.of(v);
                }
            }
        }
        String namespace = key.indexOf('.') > 0 ? key.substring(0, key.indexOf('.')) : key;
        for (String l : chain) {
            String v = resourceBundle(namespace, l).get(key);
            if (v != null) {
                return Optional.of(v);
            }
        }
        return Optional.empty();
    }

    /** The message with its {@code {0}}, {@code {1}} placeholders filled. A missing key is reported once and answered as itself. */
    public static String text(NTxResolutionContext ctx, String locale, String key, Object... args) {
        Optional<String> m = find(ctx, locale, key);
        if (m.isEmpty()) {
            if (ctx != null && REPORTED.add(locale + "|" + key)) {
                NMsg msg = NMsg.ofC("i18n: no message '%s' for locale %s (searched %s)", key, locale, chain(locale)).asWarning();
                try {
                    ctx.log(msg, ctx.source());
                } catch (RuntimeException noNode) {
                    ctx.log(msg, null);
                }
            }
            return key;
        }
        return format(m.get(), locale, args);
    }

    /** {@link #text(NTxResolutionContext, String, String, Object...)} for the locale of the node being drawn. */
    public static String text(NTxRendererContext ctx, String key, Object... args) {
        return text(ctx, locale(ctx), key, args);
    }

    // ------------------------------------------------------------------ formatting

    static String format(String pattern, String locale, Object[] args) {
        if (args == null || args.length == 0) {
            return pattern;
        }
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < pattern.length(); i++) {
            char c = pattern.charAt(i);
            int close;
            if (c == '{' && (close = pattern.indexOf('}', i)) > i + 1 && isDigits(pattern, i + 1, close)) {
                int n = Integer.parseInt(pattern.substring(i + 1, close));
                sb.append(n < args.length ? arg(args[n], locale) : pattern.substring(i, close + 1));
                i = close;
            } else {
                sb.append(c);
            }
        }
        return sb.toString();
    }

    /** Numbers use the locale's separators but Latin digits: digit shapes belong to the {@code digits} property. */
    private static String arg(Object o, String locale) {
        if (o instanceof Integer || o instanceof Long || o instanceof Short || o instanceof Byte) {
            return String.valueOf(o);
        }
        if (o instanceof Number) {
            NumberFormat f = NumberFormat.getNumberInstance(Locale.forLanguageTag(locale + "-u-nu-latn"));
            f.setMaximumFractionDigits(2);
            f.setGroupingUsed(false);
            return f.format(((Number) o).doubleValue());
        }
        return String.valueOf(o);
    }

    private static boolean isDigits(String s, int from, int to) {
        for (int i = from; i < to; i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return to > from;
    }

    // ------------------------------------------------------------------ bundles

    private static Path deckDirectory(NTxResolutionContext ctx) {
        try {
            if (ctx == null) {
                return null;
            }
            // the main file of the deck: included pages have their own document sources
            NTxSource source = ctx.compiledDocument() != null ? ctx.compiledDocument().source() : null;
            if (source == null && ctx.document() != null) {
                source = ctx.document().source();
            }
            if (source != null) {
                NPath p = source.path().orNull();
                if (p != null) {
                    Path path = p.toPath().orNull();
                    if (path == null) {
                        return null;
                    }
                    // a deck is a main file, or a folder holding main.ntx
                    return Files.isDirectory(path) ? path.toAbsolutePath() : path.toAbsolutePath().getParent();
                }
            }
        } catch (RuntimeException ignored) {
            // no deck directory: only extension bundles are searched
        }
        return null;
    }

    private static Map<String, String> fileBundle(Path file) {
        try {
            if (!Files.isRegularFile(file)) {
                return Map.of();
            }
            String id = file.toAbsolutePath() + "@" + Files.getLastModifiedTime(file).toMillis();
            return FILE_CACHE.computeIfAbsent(id, k -> parse(read(file), file.toString()));
        } catch (java.io.IOException | RuntimeException e) {
            return Map.of();
        }
    }

    private static String read(Path file) {
        try {
            return Files.readString(file, StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }

    private static Map<String, String> resourceBundle(String namespace, String locale) {
        String resource = RESOURCE_DIR + namespace + "." + locale + ".tson";
        return FILE_CACHE.computeIfAbsent("res:" + resource + "#" + LOADERS.size(), k -> {
            List<ClassLoader> loaders = new ArrayList<>(LOADERS);
            loaders.add(NTxMessages.class.getClassLoader());
            Map<String, String> all = new LinkedHashMap<>();
            for (ClassLoader cl : loaders) {
                try (InputStream in = cl.getResourceAsStream(resource)) {
                    if (in != null) {
                        parse(new String(in.readAllBytes(), StandardCharsets.UTF_8), resource).forEach(all::putIfAbsent);
                    }
                } catch (java.io.IOException | RuntimeException ignored) {
                    // an unreadable bundle is an absent bundle
                }
            }
            return all;
        });
    }

    static Map<String, String> parse(String tson, String origin) {
        Map<String, String> r = new LinkedHashMap<>();
        NElement root = NElementReader.ofTson().read(tson);
        for (NElement child : root.asObject().get().children()) {
            NElement key = child.asPair().get().key();
            NElement value = child.asPair().get().value();
            String k = string(key);
            String v = string(value);
            if (k != null && v != null) {
                r.put(k, v);
            }
        }
        return r;
    }

    private static String string(NElement e) {
        return e == null ? null : e.asStringValue().orNull();
    }

    private static boolean isBlank(String s) {
        return s == null || s.trim().isEmpty();
    }
}
