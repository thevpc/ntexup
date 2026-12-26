package net.thevpc.ntexup.engine.renderer.image;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.style.NTxOverflow;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxValueByName;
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

    /** Smallest tolerance: one pixel, what a rounded coordinate can be off by. */
    static final double MIN_TOLERANCE = 1;
    /** Share of the page's shorter side that a difference may reach and still be rounding, not layout. */
    static final double PAGE_TOLERANCE = 0.002;
    /** Share of a text line's height that its ink may exceed the box by before the label is visibly cut. */
    static final double TEXT_TOLERANCE = 0.05;

    /**
     * Distance, in pixels, below which two edges count as the same. It follows the rendered size of the page,
     * so the same deck gives the same findings at 72 dpi, at 300 dpi and on a 4K canvas, where font metrics
     * and rounded coordinates drift by more than one pixel without the layout having changed.
     */
    static double toleranceFor(double pageWidth, double pageHeight) {
        return Math.max(MIN_TOLERANCE, PAGE_TOLERANCE * Math.min(pageWidth, pageHeight));
    }

    private double tolerance = MIN_TOLERANCE;
    private final Map<NTxNode, TextBox> texts = new IdentityHashMap<>();
    private final Map<NTxNode, Cell> cells = new IdentityHashMap<>();
    private final NTxEngine engine;
    private final Consumer<NTxLayoutIssue> report;
    private final SourceLines lines = new SourceLines();

    PageLayoutCheck(NTxEngine engine, Consumer<NTxLayoutIssue> report) {
        this.engine = engine;
        this.report = report;
    }

    private NTxLayoutIssue issue(NTxLayoutIssue.Kind kind, NTxPlaced placed, Rectangle2D expected, Rectangle2D measured,
                                 String excess, String message, NTxPlaced other) {
        NTxNode node = placed.node;
        String text = null;
        if (node.getPropertyValue("value").isPresent()) {
            text = node.getPropertyValue("value").get().asStringValue().orElse(null);
        }
        NTxSource source = node.source();
        String file = sourceName(source);
        Object call = node.getUserObject("callSource").orNull();
        String calledFrom = call instanceof NTxSource cs ? sourceName(cs) : null;
        Integer line = file == null || source.path().isEmpty() ? null : lines.find(source.path().get(), placed.name, text);
        return new NTxLayoutIssue(kind, 0, label(placed), node.type(), placed.name, path(placed), file,
                calledFrom == null || calledFrom.equals(file) ? null : calledFrom, line, expected, measured, excess,
                message, other == null ? null : path(other));
    }

    /** {@code page > grid[2] > text[3] 'Total'}: type, 1-based position among siblings and name or text. */
    private static String path(NTxPlaced placed) {
        StringBuilder sb = new StringBuilder();
        NTxNode[] chain = new NTxNode[placed.ancestors.length + 1];
        System.arraycopy(placed.ancestors, 0, chain, 0, placed.ancestors.length);
        chain[chain.length - 1] = placed.node;
        for (int i = 0; i < chain.length; i++) {
            NTxNode n = chain[i];
            if (sb.length() > 0) {
                sb.append(" > ");
            }
            sb.append(n.type());
            if (n.parent() instanceof NTxNode parent && parent.children().size() > 1) {
                int index = parent.children().indexOf(n);
                if (index >= 0) {
                    sb.append('[').append(index + 1).append(']');
                }
            }
            String name = i == chain.length - 1 ? placed.name : n.name();
            if (name != null && !name.isEmpty()) {
                sb.append(" '").append(name).append('\'');
            } else if (i == chain.length - 1 && n.getPropertyValue("value").isPresent()) {
                String t = n.getPropertyValue("value").get().asStringValue().orElse("").strip().replaceAll("\\s+", " ");
                if (!t.isBlank()) {
                    sb.append(" '").append(t.length() > 24 ? t.substring(0, 23) + "…" : t).append('\'');
                }
            }
        }
        return sb.toString();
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

    /** The crop a node declares for itself (overflow: hidden, clip or fade); VISIBLE when it declares none. */
    private NTxOverflow overflowOf(NTxNode node) {
        return NTxValueByName.readStyleAsOverflow(name -> engine.<NElement>computePropertyValue(node, name).orNull());
    }

    /**
     * What is left of a component's box after every declared crop above it. A crop is the author's decision, so
     * what it hides is not a finding; what remains is what the page shows. Null when nothing remains.
     */
    private Rectangle2D visible(NTxPlaced placed, Map<NTxNode, NTxPlaced> byNode, Map<NTxNode, NTxOverflow> overflows) {
        Rectangle2D visible = placed.outline().getBounds2D();
        for (NTxNode ancestor : placed.ancestors) {
            NTxPlaced a = byNode.get(ancestor);
            if (a == null) {
                continue;
            }
            NTxOverflow overflow = overflows.computeIfAbsent(ancestor, this::overflowOf);
            if (overflow.isVisible()) {
                continue;
            }
            Rectangle2D crop = a.toRoot.createTransformedShape(overflow.clipShape(a.bounds)).getBounds2D();
            Rectangle2D cut = visible.createIntersection(crop);
            if (cut.getWidth() <= 0 || cut.getHeight() <= 0) {
                return null;
            }
            visible = cut;
        }
        return visible;
    }

    void check(List<NTxPlaced> placements, Rectangle2D page) {
        // the page arrives padded by one pixel on every side; the tolerance is measured from the real edge
        tolerance = toleranceFor(page.getWidth() - 2, page.getHeight() - 2);
        Rectangle2D edge = new Rectangle2D.Double(page.getX() - (tolerance - 1), page.getY() - (tolerance - 1),
                page.getWidth() + 2 * (tolerance - 1), page.getHeight() + 2 * (tolerance - 1));
        List<Label> labels = new ArrayList<>();
        Map<NTxNode, NTxPlaced> byNode = new IdentityHashMap<>();
        for (NTxPlaced p : placements) {
            byNode.put(p.node, p);
        }
        Map<NTxNode, NTxOverflow> overflows = new IdentityHashMap<>();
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
            // a declared crop above this component is intentional: only what stays visible can cross the edge
            Rectangle2D shown = outline.isEmpty() ? outline : visible(placed, byNode, overflows);
            if (shown != null && !shown.isEmpty() && !edge.contains(shown)) {
                report.accept(issue(NTxLayoutIssue.Kind.PAGE_EDGE, placed, page, shown,
                        excess(shown, page, tolerance - 1),
                        label(placed) + " crosses page edge " + box(shown) + styles(node,
                                "position", "origin", "at", "size", "width", "height", "rotation"), null));
            }
            if (text != null) {
                // a crop declared on the text itself (overflow: hidden, clip, fade) is the author's choice
                double visibly = Math.max(tolerance, TEXT_TOLERANCE * text.lines.get(0).widthY());
                String extra = overflows.computeIfAbsent(node, this::overflowOf).isVisible() ? excess(text.ink, text.available, visibly) : "";
                if (!extra.isEmpty()) {
                    report.accept(issue(NTxLayoutIssue.Kind.TEXT_OVERFLOW, placed, rect(text.available), rect(text.ink), extra,
                            label(placed) + " text exceeds its content box by " + extra
                                    + " (available " + size(text.available) + ")" + fitNote(node) + styles(node,
                                    "width", "height", "size", "font-size", "padding", "text-wrap", "wrap"), null));
                }
                if (placed.obstacle && !isOverlay(node)) {
                    for (NTxBounds2D line : text.lines) {
                        Shape shape = placed.toRoot.createTransformedShape(rect(line));
                        labels.add(new Label(placed, shape, shape.getBounds2D()));
                    }
                }
            }
            if (cell != null) {
                String extra = excess(placed.bounds, cell.allocation, tolerance);
                if (!extra.isEmpty()) {
                    report.accept(issue(NTxLayoutIssue.Kind.CELL_OVERFLOW, placed, rect(cell.allocation), rect(placed.bounds), extra,
                            label(placed) + " exceeds " + cell.owner.type() + " cell (row "
                                    + cell.row + ", column " + cell.column + ") by " + extra
                                    + " (allocated " + size(cell.allocation) + ")" + styles(node,
                                    "position", "origin", "at", "size", "width", "height", "font-size", "padding")
                                    + styles(cell.owner, "columns", "rows", "columns-weight", "rows-weight", "grid-fit", "padding"), null));
                }
            }
        }
        checkOverlaps(labels);
        checkShapeOverlaps(placements);
    }

    /** What {@code text-fit: shrink} did when the text still overflows: it already went down to the minimum. */
    private static String fitNote(NTxNode node) {
        Object result = node.getUserObject("textFitResult").orNull();
        if (result instanceof double[] r && r.length == 3 && r[1] == 0) {
            return "; text-fit: shrink reduced it to " + Math.round(r[0] * 100)
                    + " % of its size, the minimum (min-font-size), and it still does not fit";
        }
        return "";
    }

    private final Map<NTxNode, Boolean> allowCache = new IdentityHashMap<>();

    /** The nearest {@code allow-overlap} declaration on the component or an ancestor; false when there is none. */
    private boolean overlapAllowed(NTxPlaced placed) {
        NTxNode[] chain = new NTxNode[placed.ancestors.length + 1];
        System.arraycopy(placed.ancestors, 0, chain, 0, placed.ancestors.length);
        chain[chain.length - 1] = placed.node;
        for (int i = chain.length - 1; i >= 0; i--) {
            NTxNode n = chain[i];
            Boolean declared = allowCache.computeIfAbsent(n, k -> {
                NElement v = engine.<NElement>computePropertyValue(k, NTxPropName.ALLOW_OVERLAP).orNull();
                if (v == null) {
                    return null;
                }
                return v.isBoolean() ? Boolean.valueOf(v.asBooleanValue().orElse(false))
                        : Boolean.valueOf("true".equalsIgnoreCase(v.asStringValue().orElse("")));
            });
            if (declared != null) {
                return declared;
            }
        }
        return false;
    }

    /**
     * Components that sit side by side in one container should not partly cover each other. Full containment is
     * layering (a badge on a card), so only a partial overlap counts. Boxes are the components' bounding boxes
     * in the page frame; text is judged by its ink in {@link #checkOverlaps}.
     */
    private void checkShapeOverlaps(List<NTxPlaced> placements) {
        Map<NTxNode, List<NTxPlaced>> byParent = new IdentityHashMap<>();
        for (NTxPlaced p : placements) {
            if (p.hidden || !p.obstacle || texts.containsKey(p.node) || isOverlay(p.node) || p.outline().getBounds2D().isEmpty()) {
                continue;
            }
            byParent.computeIfAbsent(parent(p), k -> new ArrayList<>()).add(p);
        }
        for (List<NTxPlaced> siblings : byParent.values()) {
            for (int i = 0; i < siblings.size(); i++) {
                for (int j = i + 1; j < siblings.size(); j++) {
                    NTxPlaced a = siblings.get(i);
                    NTxPlaced b = siblings.get(j);
                    Rectangle2D ra = a.outline().getBounds2D();
                    Rectangle2D rb = b.outline().getBounds2D();
                    Rectangle2D common = ra.createIntersection(rb);
                    if (common.getWidth() <= tolerance || common.getHeight() <= tolerance
                            || contains(ra, rb) || contains(rb, ra) || overlapAllowed(a) || overlapAllowed(b)) {
                        continue;
                    }
                    report.accept(issue(NTxLayoutIssue.Kind.OVERLAP, a, null, common, "",
                            label(a) + " overlaps " + label(b) + " by "
                                    + Math.round(common.getWidth()) + " x " + Math.round(common.getHeight()) + " px"
                                    + styles(a.node, "position", "at", "size")
                                    + styles(b.node, "position", "at", "size"), b));
                }
            }
        }
    }

    private boolean contains(Rectangle2D outer, Rectangle2D inner) {
        return outer.getMinX() - tolerance <= inner.getMinX() && outer.getMinY() - tolerance <= inner.getMinY()
                && outer.getMaxX() + tolerance >= inner.getMaxX() && outer.getMaxY() + tolerance >= inner.getMaxY();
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
                if (b.rect.getMinX() >= a.rect.getMaxX() - tolerance) {
                    break;
                }
                if (a.placed.node == b.placed.node || parent(a.placed) != parent(b.placed)
                        || overlapAllowed(a.placed) || overlapAllowed(b.placed)
                        || !a.rect.intersects(b.rect)
                        || reported.getOrDefault(a.placed.node, Set.of()).contains(b.placed.node)) {
                    continue;
                }
                Area overlap = new Area(a.shape);
                overlap.intersect(new Area(b.shape));
                Rectangle2D common = overlap.getBounds2D();
                if (common.getWidth() > tolerance && common.getHeight() > tolerance) {
                    reported.computeIfAbsent(a.placed.node, k -> Collections.newSetFromMap(new IdentityHashMap<>()))
                            .add(b.placed.node);
                    reported.computeIfAbsent(b.placed.node, k -> Collections.newSetFromMap(new IdentityHashMap<>()))
                            .add(a.placed.node);
                    report.accept(issue(NTxLayoutIssue.Kind.OVERLAP, a.placed, null, common, "",
                            label(a.placed) + " overlaps " + label(b.placed) + " by "
                                    + Math.round(common.getWidth()) + " x " + Math.round(common.getHeight()) + " px"
                                    + styles(a.placed.node, "position", "at", "font-size", "size")
                                    + styles(b.placed.node, "position", "at", "font-size", "size"), b.placed));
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

    private static String excess(Rectangle2D actual, Rectangle2D available, double allowed) {
        StringJoiner edges = new StringJoiner(", ");
        edge(edges, "left", available.getMinX() - actual.getMinX(), allowed);
        edge(edges, "right", actual.getMaxX() - available.getMaxX(), allowed);
        edge(edges, "top", available.getMinY() - actual.getMinY(), allowed);
        edge(edges, "bottom", actual.getMaxY() - available.getMaxY(), allowed);
        return edges.toString();
    }

    private static String excess(NTxBounds2D actual, NTxBounds2D available, double allowed) {
        StringJoiner edges = new StringJoiner(", ");
        edge(edges, "left", available.minX() - actual.minX(), allowed);
        edge(edges, "right", actual.maxX() - available.maxX(), allowed);
        edge(edges, "top", available.minY() - actual.minY(), allowed);
        edge(edges, "bottom", actual.maxY() - available.maxY(), allowed);
        return edges.toString();
    }

    private static void edge(StringJoiner edges, String name, double delta, double allowed) {
        if (delta > allowed) {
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
