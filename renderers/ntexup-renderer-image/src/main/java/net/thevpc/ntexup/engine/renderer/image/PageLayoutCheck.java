package net.thevpc.ntexup.engine.renderer.image;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.style.NTxStyleRule;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxLayoutProbe;
import net.thevpc.ntexup.api.renderer.NTxPlaced;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.nuts.elem.NElement;

import java.awt.Shape;
import java.awt.geom.Area;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.StringJoiner;
import java.util.function.Consumer;

/** Measurements collected during final painting of one selected page. */
final class PageLayoutCheck implements NTxLayoutProbe {
    private record TextBox(List<NTxBounds2D> lines, NTxBounds2D ink, NTxBounds2D available) {}
    private record Cell(NTxNode owner, int row, int column, NTxBounds2D allocation) {}
    private record Label(NTxPlaced placed, Shape shape, Rectangle2D rect) {}

    private static final double TOLERANCE = 1;
    private final Map<NTxNode, TextBox> texts = new IdentityHashMap<>();
    private final Map<NTxNode, Cell> cells = new IdentityHashMap<>();
    private final NTxEngine engine;
    private final Consumer<String> warn;

    PageLayoutCheck(NTxEngine engine, Consumer<String> warn) {
        this.engine = engine;
        this.warn = warn;
    }

    @Override
    public void text(NTxNode node, List<NTxBounds2D> lines, NTxBounds2D available) {
        if (lines.isEmpty()) {
            return;
        }
        NTxBounds2D ink = lines.get(0);
        for (int i = 1; i < lines.size(); i++) {
            ink = ink.expand(lines.get(i));
        }
        texts.put(node, new TextBox(lines, ink, available));
    }

    @Override
    public void cell(NTxNode owner, NTxNode child, int row, int col, NTxBounds2D allocation) {
        cells.put(child, new Cell(owner, row, col, allocation));
    }

    void check(List<NTxPlaced> placements, Rectangle2D page) {
        List<Label> labels = new ArrayList<>();
        for (NTxPlaced placed : placements) {
            if (placed.hidden) {
                continue;
            }
            NTxNode node = placed.node;
            TextBox text = texts.get(node);
            Cell cell = cells.get(node);
            Rectangle2D outline = placed.outline().getBounds2D();
            if (outline.isEmpty() && text == null) {
                continue;
            }
            if (!outline.isEmpty() && !page.contains(outline)) {
                warn.accept(label(placed) + " crosses page edge " + box(outline) + styles(node,
                        "position", "origin", "at", "size", "width", "height", "rotation"));
            }
            if (text != null) {
                String extra = excess(text.ink, text.available);
                if (!extra.isEmpty()) {
                    warn.accept(label(placed) + " text exceeds its content box by " + extra
                            + " (available " + size(text.available) + ")" + styles(node,
                            "width", "height", "size", "font-size", "padding", "text-wrap", "wrap"));
                }
                if (placed.obstacle && !isOverlay(node)) {
                    for (NTxBounds2D line : text.lines) {
                        Shape shape = placed.toRoot.createTransformedShape(rect(line));
                        labels.add(new Label(placed, shape, shape.getBounds2D()));
                    }
                }
            }
            if (cell != null) {
                String extra = excess(placed.bounds, cell.allocation);
                if (!extra.isEmpty()) {
                    warn.accept(label(placed) + " exceeds " + cell.owner.type() + " cell (row "
                            + cell.row + ", column " + cell.column + ") by " + extra
                            + " (allocated " + size(cell.allocation) + ")" + styles(node,
                            "position", "origin", "at", "size", "width", "height", "font-size", "padding")
                            + styles(cell.owner, "columns", "rows", "columns-weight", "rows-weight", "grid-fit", "padding"));
                }
            }
        }
        checkOverlaps(labels);
    }

    private boolean isOverlay(NTxNode node) {
        var layout = engine.<NElement>computePropertyValue(node, "layout").orNull();
        return layout != null && "none".equalsIgnoreCase(layout.asStringValue().orElse(""));
    }

    private void checkOverlaps(List<Label> labels) {
        Map<NTxNode, Set<NTxNode>> reported = new IdentityHashMap<>();
        // Sweep in x so a page of disjoint labels avoids all-pairs shape intersections.
        labels.sort(Comparator.comparingDouble(l -> l.rect.getMinX()));
        for (int i = 0; i < labels.size(); i++) {
            Label a = labels.get(i);
            for (int j = i + 1; j < labels.size(); j++) {
                Label b = labels.get(j);
                if (b.rect.getMinX() >= a.rect.getMaxX() - TOLERANCE) {
                    break;
                }
                if (a.placed.node == b.placed.node || parent(a.placed) != parent(b.placed)
                        || !a.rect.intersects(b.rect)
                        || reported.getOrDefault(a.placed.node, Set.of()).contains(b.placed.node)) {
                    continue;
                }
                Area overlap = new Area(a.shape);
                overlap.intersect(new Area(b.shape));
                Rectangle2D common = overlap.getBounds2D();
                if (common.getWidth() > TOLERANCE && common.getHeight() > TOLERANCE) {
                    reported.computeIfAbsent(a.placed.node, k -> Collections.newSetFromMap(new IdentityHashMap<>()))
                            .add(b.placed.node);
                    reported.computeIfAbsent(b.placed.node, k -> Collections.newSetFromMap(new IdentityHashMap<>()))
                            .add(a.placed.node);
                    warn.accept(label(a.placed) + " overlaps " + label(b.placed) + " by "
                            + Math.round(common.getWidth()) + " x " + Math.round(common.getHeight()) + " px"
                            + styles(a.placed.node, "position", "at", "font-size", "size")
                            + styles(b.placed.node, "position", "at", "font-size", "size"));
                }
            }
        }
    }

    private static NTxNode parent(NTxPlaced placed) {
        return placed.ancestors.length == 0 ? null : placed.ancestors[placed.ancestors.length - 1];
    }

    private static Rectangle2D rect(NTxBounds2D b) {
        return new Rectangle2D.Double(b.minX(), b.minY(), b.widthX(), b.widthY());
    }

    private static String excess(NTxBounds2D actual, NTxBounds2D available) {
        StringJoiner edges = new StringJoiner(", ");
        edge(edges, "left", available.minX() - actual.minX());
        edge(edges, "right", actual.maxX() - available.maxX());
        edge(edges, "top", available.minY() - actual.minY());
        edge(edges, "bottom", actual.maxY() - available.maxY());
        return edges.toString();
    }

    private static void edge(StringJoiner edges, String name, double delta) {
        if (delta > TOLERANCE) {
            edges.add(Math.round(delta) + " px " + name);
        }
    }

    private static String box(Rectangle2D bounds) {
        return "(x=" + Math.round(bounds.getX()) + ", y=" + Math.round(bounds.getY())
                + ", width=" + Math.round(bounds.getWidth()) + ", height=" + Math.round(bounds.getHeight()) + " px)";
    }

    private static String size(NTxBounds2D bounds) {
        return Math.round(bounds.widthX()) + " x " + Math.round(bounds.widthY()) + " px";
    }

    private static String label(NTxPlaced placed) {
        NTxNode node = placed.node;
        String name = placed.name;
        if (name == null && node.getPropertyValue("value").isPresent()) {
            String text = node.getPropertyValue("value").get().asStringValue().orElse("").strip().replaceAll("\\s+", " ");
            if (!text.isBlank()) {
                name = text.length() > 36 ? text.substring(0, 35) + "…" : text;
            }
        }
        String result = name == null ? node.type() : node.type() + " '" + name + "'";
        String source = sourceName(node.source());
        return source == null ? result : result + " in " + source;
    }

    private static String sourceName(NTxSource source) {
        String name = source == null ? null : source.shortName();
        return name == null || name.contains("InputStream@") ? null : name;
    }

    private String styles(NTxNode node, String... keys) {
        Map<String, NTxStyleRule> origins = engine.computeStyleOrigins(node);
        StringJoiner properties = new StringJoiner(", ", " [" + node.type() + " ", "]").setEmptyValue("");
        for (String key : keys) {
            NTxStyleRule rule = origins.get(key);
            if (rule != null) {
                String file = sourceName(rule.source());
                String selector = rule.selector().toString();
                if (file != null || !selector.equals("(*)")) {
                    properties.add(key + " from " + selector + (file == null ? "" : " in " + file));
                }
            } else if (node.getProperty(key).isPresent()) {
                properties.add(key + " inline");
            }
        }
        return properties.toString();
    }
}
