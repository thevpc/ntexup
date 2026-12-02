package net.thevpc.ntexup.engine.repo;

import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElementBuilder;
import net.thevpc.nuts.elem.NPairElement;
import net.thevpc.nuts.util.NBlankable;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Metadata declared by a theme version, normally in
 * {@code <theme>/<version>/ntexup-theme.tson}:
 *
 * <pre>{@code
 * {name, version, binaries, layouts, recommended}
 * {classic, "1.0", "1.2.0.0", [small, medium, large], medium}
 * }</pre>
 *
 * The named {@code theme(...)} and {@code template(...)} shapes are still
 * parsed by {@link #parse(NElement)} for one-time migration in
 * {@code build-repo}; the runtime loader only reads the table shape.
 */
public class NTxThemeMeta {
    private String name;
    private String version;
    private final List<String> binaries = new ArrayList<>();
    private final LinkedHashMap<String, Boolean> layouts = new LinkedHashMap<>();
    private String recommendedLayout;
    private boolean recommendedFlag;

    public static NTxThemeMeta parse(NElement element) {
        NTxThemeMeta meta = new NTxThemeMeta();
        meta.merge(element);
        return meta;
    }

    /**
     * Reads a theme metadata file. The canonical format is a two-row table:
     *
     * <pre>{@code
     * {name, version, binaries, layouts, recommended}
     * {classic, "1.0", "1.2.0.0", [small, medium, large], medium}
     * }</pre>
     *
     * The legacy named {@code theme(...)} form is not read here; only the table
     * shape is the runtime format.
     */
    public static NTxThemeMeta parseThemeFile(NElement element) {
        List<NTxThemeMeta> rows = parseTable(element);
        return rows.isEmpty() ? new NTxThemeMeta() : rows.get(0);
    }

    /**
     * Parses a header-row table fragment. The first row contains the column
     * names; every following row is a data row.
     */
    public static List<NTxThemeMeta> parseTable(NElement element) {
        List<NTxThemeMeta> result = new ArrayList<>();
        if (element == null) {
            return result;
        }
        List<NElement> children;
        if (element.isFragment()) {
            children = element.asFragment().get().children();
        } else if (element.isArray()) {
            children = element.asArray().get().children();
        } else {
            return result;
        }
        if (children.size() < 2) {
            return result;
        }
        NElement header = children.get(0);
        if (!header.isObject() || header.isNamed()) {
            return result;
        }
        List<String> columns = new ArrayList<>();
        for (NElement cell : header.asObject().get().children()) {
            String column = cell.asStringValue().orElse(null);
            if (!NBlankable.isBlank(column)) {
                columns.add(column.trim());
            }
        }
        if (columns.isEmpty()) {
            return result;
        }
        for (int i = 1; i < children.size(); i++) {
            NElement row = children.get(i);
            List<NElement> cells = row.isObject()
                    ? row.asObject().get().children()
                    : row.isArray() ? row.asArray().get().children() : null;
            if (cells != null) {
                result.add(parseRow(columns, cells));
            }
        }
        return result;
    }

    public static NTxThemeMeta parseRow(List<String> columns, List<NElement> cells) {
        NObjectElementBuilder builder = NElement.ofObjectBuilder();
        for (int i = 0; i < columns.size() && i < cells.size(); i++) {
            builder.add(columns.get(i), cells.get(i));
        }
        return parse(builder.build());
    }

    public void merge(NElement element) {
        if (element == null || element.isNull()) {
            return;
        }
        if (element.isFragment()) {
            for (NElement child : element.asFragment().get().children()) {
                merge(child);
            }
            return;
        }
        if (element.isArray()) {
            parseLayouts(element);
            return;
        }
        if (element.isObject()) {
            for (NElement child : element.asObject().get().children()) {
                parseEntry(child);
            }
            return;
        }
        String tupleName = element.isNamed() ? NTxUtils.uid(element.asNamed().get().name().get()) : null;
        if ("theme".equals(tupleName) || "template".equals(tupleName) || "layouts".equals(tupleName)) {
            if ("layouts".equals(tupleName)) {
                parseLayouts(element);
            } else if (element.isNamedTuple()) {
                for (NElement child : element.asTuple().get().params()) {
                    parseEntry(child);
                }
            } else if (element.isObject()) {
                for (NElement child : element.asObject().get().children()) {
                    parseEntry(child);
                }
            }
            return;
        }
        // a bare value at the top level is not meaningful theme metadata
    }

    private void parseEntry(NElement element) {
        if (element == null) {
            return;
        }
        if (element.isNamedPair()) {
            NPairElement pair = element.asNamedPair().get();
            String key = NTxUtils.uid(pair.key().asStringValue().orNull());
            NElement value = pair.value();
            switch (key) {
                case "name":
                    name = text(value);
                    return;
                case "version":
                    version = text(value);
                    return;
                case "binaries":
                case "binary":
                case "binary-versions":
                    parseBinaries(value);
                    return;
                case "layouts":
                case "layout":
                    parseLayouts(value);
                    return;
                case "recommended":
                    if (value != null && value.isBoolean()) {
                        recommendedFlag = value.asBooleanValue().orElse(false);
                    } else {
                        String recommended = text(value);
                        recommendedLayout = recommended == null ? null : recommended.trim();
                    }
                    return;
                default:
                    // unknown metadata is ignored so theme files can carry extra hints
                    return;
            }
        }
        if (element.isName()) {
            if ("recommended".equals(NTxUtils.uid(element.asStringValue().orNull()))) {
                recommendedFlag = true;
            } else {
                addLayout(text(element), false);
            }
            return;
        }
        if (element.isObject() || element.isArray()) {
            parseLayout(element);
        }
    }

    private void parseBinaries(NElement value) {
        if (value == null) {
            return;
        }
        if (value.isArray()) {
            for (NElement child : value.asArray().get().children()) {
                String s = text(child);
                if (!NBlankable.isBlank(s)) {
                    binaries.add(s.trim());
                }
            }
        } else {
            String s = text(value);
            if (!NBlankable.isBlank(s)) {
                for (String part : s.split(",")) {
                    if (!NBlankable.isBlank(part)) {
                        binaries.add(part.trim());
                    }
                }
            }
        }
    }

    private void parseLayouts(NElement value) {
        if (value == null) {
            return;
        }
        if (value.isArray()) {
            for (NElement child : value.asArray().get().children()) {
                parseLayout(child);
            }
        } else if (value.isAnyString()) {
            String s = text(value);
            if (!NBlankable.isBlank(s)) {
                for (String part : s.split(",")) {
                    if (!NBlankable.isBlank(part)) {
                        addLayout(part.trim(), false);
                    }
                }
            }
        } else if (value.isNamedTuple()) {
            parseLayout(value);
        } else if (value.isObject()) {
            parseLayout(value);
        }
    }

    private void parseLayout(NElement value) {
        if (value == null) {
            return;
        }
        if (value.isAnyString()) {
            String s = text(value);
            if (!NBlankable.isBlank(s)) {
                addLayout(s.trim(), false);
            }
            return;
        }
        if (value.isNamedPair()) {
            NPairElement pair = value.asNamedPair().get();
            String key = text(pair.key());
            boolean recommended = pair.value() != null && pair.value().isBoolean()
                    && pair.value().asBooleanValue().orElse(false);
            addLayout(key, recommended);
            return;
        }
        if (value.isArray()) {
            for (NElement child : value.asArray().get().children()) {
                parseLayout(child);
            }
            return;
        }
        String tupleName = value.isNamed() ? NTxUtils.uid(value.asNamed().get().name().get()) : null;
        if (tupleName != null && !"theme".equals(tupleName) && !"template".equals(tupleName)) {
            String layoutName = tupleName;
            boolean recommended = false;
            List<NElement> children = value.isNamedTuple()
                    ? value.asTuple().get().params()
                    : value.isObject() ? value.asObject().get().children() : List.of();
            for (NElement child : children) {
                if (child.isNamedPair()) {
                    NPairElement pair = child.asNamedPair().get();
                    String key = NTxUtils.uid(pair.key().asStringValue().orNull());
                    if ("name".equals(key)) {
                        layoutName = text(pair.value());
                    } else if ("recommended".equals(key)) {
                        recommended = pair.value().isBoolean() && pair.value().asBooleanValue().orElse(false);
                    }
                } else if (child.isName() && "recommended".equals(NTxUtils.uid(child.asStringValue().orNull()))) {
                    recommended = true;
                }
            }
            addLayout(layoutName, recommended);
            return;
        }
        if (value.isObject()) {
            String layoutName = null;
            boolean recommended = false;
            for (NElement child : value.asObject().get().children()) {
                if (child.isNamedPair()) {
                    NPairElement pair = child.asNamedPair().get();
                    String key = NTxUtils.uid(pair.key().asStringValue().orNull());
                    if ("name".equals(key)) {
                        layoutName = text(pair.value());
                    } else if ("recommended".equals(key)) {
                        recommended = pair.value().isBoolean() && pair.value().asBooleanValue().orElse(false);
                    }
                } else if (child.isName() && "recommended".equals(NTxUtils.uid(child.asStringValue().orNull()))) {
                    recommended = true;
                }
            }
            addLayout(layoutName, recommended);
        }
    }

    private void addLayout(String name, boolean recommended) {
        String n = name == null ? null : name.trim();
        if (NBlankable.isBlank(n)) {
            return;
        }
        if (recommended) {
            layouts.put(n, true);
            recommendedLayout = n;
        } else {
            layouts.putIfAbsent(n, false);
        }
    }

    private String text(NElement element) {
        if (element == null) {
            return null;
        }
        return element.asStringValue().orElse(null);
    }

    public String name() {
        return name;
    }

    public String version() {
        return version;
    }

    public List<String> binaries() {
        return List.copyOf(binaries);
    }

    public List<String> layoutNames() {
        return new ArrayList<>(layouts.keySet());
    }

    public Map<String, Boolean> layouts() {
        return new LinkedHashMap<>(layouts);
    }

    public boolean isRecommended(String layout) {
        return layout != null && Boolean.TRUE.equals(layouts.get(layout));
    }

    public boolean isEmpty() {
        return name == null
                && version == null
                && binaries.isEmpty()
                && layouts.isEmpty()
                && recommendedLayout == null
                && !recommendedFlag;
    }

    public String recommendedLayout() {
        if (recommendedLayout != null) {
            return recommendedLayout;
        }
        for (Map.Entry<String, Boolean> e : layouts.entrySet()) {
            if (Boolean.TRUE.equals(e.getValue())) {
                return e.getKey();
            }
        }
        if (recommendedFlag) {
            if (layouts.containsKey("medium")) {
                return "medium";
            }
            return layouts.isEmpty() ? null : layouts.keySet().iterator().next();
        }
        return null;
    }
}
