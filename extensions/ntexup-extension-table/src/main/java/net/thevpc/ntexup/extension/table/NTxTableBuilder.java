package net.thevpc.ntexup.extension.table;

import net.thevpc.ntexup.api.document.NTxSizeRequirements;
import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxDouble2;
import net.thevpc.ntexup.api.document.elem2d.NTxMargin;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxProp;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.eval.NTxValueByType;
import net.thevpc.ntexup.api.eval.NTxValueByName;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxLayoutProbe;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.nuts.elem.NElement;

import java.awt.Color;
import java.awt.FontMetrics;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.ntexup.api.util.NTxUtils;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;

/**
 * Table builder for ntexup.
 * Creates a table node that renders tabular data.
 */
public class NTxTableBuilder implements NTxNodeBuilder {

    /**
     * Transparent paint used to neutralize background leakage on cell content
     * nodes: cell/row background rules (e.g. {@code table-row(row: even)})
     * cascade into content descendants through the structural selectors, but
     * only the cell/row itself may paint a visible background. Giving the
     * content an explicit, fully transparent background keeps the generic text
     * renderer from painting a box over the cell background / grid lines.
     */
    private static final NElement NO_BACKGROUND = NElement.ofCustom(new Color(0, 0, 0, 0));
    private static final NElement NO_PADDING = NElement.ofDouble(0, "px");

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext
                .id("table")
                .parseParam().matchesNamedPair(
                        "header-data",
                        "footer-data",
                        "data"
                ).end()
                .compileNode(this::compileTable)
                .selfBounds2D(this::selfBounds2D)
                .sizeRequirements(this::sizeRequirements)
                .renderComponent(this::renderMain)
        ;
    }

    private static String asStr(NElement e) {
        if (e == null || e.isNull()) {
            return "";
        }
        if (e.isAnyStringOrName()) {
            return e.asStringValue().orElse("");
        }
        return e.toString();
    }

    private void renderMain(NTxRendererContext rendererContext) {
        NTxNode node = rendererContext.node();

        List<NTxNode> rowNodes = node.children();
        if (rowNodes.isEmpty()) {
            return;
        }
        int rows = rowNodes.size();
        int cols = NTxValue.ofProp(node, NTxPropName.COLUMNS).asInt().get();
        TableMeasure m = measure(rendererContext);
        NTxMargin padding = m.padding;

        double[] colWidths = m.colWidths;
        double[] rowHeights = m.rowHeights;

        NTxGraphics g = rendererContext.graphics();
        // Draw background
        boolean someBG = rendererContext.applyBackgroundColor();
        if (someBG) {
            // Color already set by applyBackgroundColor
            g.fillRect(rendererContext.selfBounds2D().minX(),
                    rendererContext.selfBounds2D().minY(),
                    rendererContext.selfBounds2D().widthX(),
                    rendererContext.selfBounds2D().widthY());
        }

        // under dir:rtl the first column is the rightmost: cells are reflected across the table's box,
        // and a table narrower than its box sits against the right edge
        final boolean mirrored = NTxValueByName.isMirrored(rendererContext);
        NTxBounds2D self = rendererContext.selfBounds2D();
        double x0 = mirrored && m.tableWidth < self.widthX() ? self.maxX() - m.tableWidth : self.minX();
        double y0 = self.minY();

        double[] xs = starts(x0, colWidths, m.gapX);
        double[] ys = starts(y0, rowHeights, m.gapY);
        final double reflect = 2 * x0 + m.tableWidth;
        double[] xe = ends(xs, colWidths);
        double[] ye = ends(ys, rowHeights);
        // Paint every row first so later rows cannot obscure a spanning cell.
        for (int r = 0; r < rows; r++) {
            NTxBounds2D rect = NTxBounds2D.ofWidth(x0, ys[r], m.tableWidth, rowHeights[r]);
            NTxRendererContext rowBg = rendererContext.resolveNode(rowNodes.get(r), rect);
            double shown = NTxReveal.progress(rowBg);
            if (shown <= 0) {
                continue;
            }
            try (NTxReveal.Scope scope = NTxReveal.paint(rowBg, shown, rect)) {
                scope.context().paintBackground(rect);
            }
        }
        NTxRendererContext tableCtx = NTxValueByName.withTextDefaults(rendererContext);
        NTxLayoutProbe probe = rendererContext.layoutProbe();
        boolean grid = rendererContext.requireDrawGrid();
        for (int r = 0; r < rows; r++) {
            NTxBounds2D rowRect = NTxBounds2D.ofWidth(x0, ys[r], m.tableWidth, rowHeights[r]);
            NTxRendererContext rowCtx = NTxValueByName.withTextDefaults(tableCtx.resolveNode(rowNodes.get(r), rowRect));
            // a row is one item of the table's reveal sequence: its background and cells enter together
            double rowShown = NTxReveal.progress(rowCtx);
            NTxReveal.Scope rowScope = rowShown <= 0 ? null : NTxReveal.paint(rowCtx, rowShown, rowRect);
            if (rowScope != null) {
                rowCtx = rowScope.context();
            }
            for (NTxNode cell : rowShown <= 0 ? List.<NTxNode>of() : rowNodes.get(r).children()) {
                int c = column(cell);
                int endCol = c + colSpan(cell);
                int endRow = r + rowSpan(cell);
                double width = xe[endCol - 1] - xs[c];
                double height = ye[endRow - 1] - ys[r];
                double cellX = mirrored ? reflect - xs[c] - width : xs[c];
                NTxBounds2D rect = NTxBounds2D.ofWidth(cellX, ys[r], width, height);
                NTxRendererContext cellCtx = NTxValueByName.withTextDefaults(rowCtx.resolveNode(cell, rect));
                cellCtx.paintBackground(rect);
                NTxMargin inset = NTxValueByName.getPadding(cellCtx);
                double left = mirrored ? padding.getRight() + inset.getRight() : padding.getLeft() + inset.getLeft();
                double top = padding.getTop() + inset.getTop();
                double innerW = width - left - (mirrored ? padding.getLeft() + inset.getLeft() : padding.getRight() + inset.getRight());
                double innerH = height - top - padding.getBottom() - inset.getBottom();
                if (innerW > 0 && innerH > 0) {
                    NTxBounds2D inner = NTxBounds2D.ofWidth(cellX + left, ys[r] + top, innerW, innerH);
                    for (NTxNode child : cell.children()) {
                        if (probe != null) {
                            probe.cell(rendererContext.node(), child, r + 1, c + 1, inner);
                        }
                        renderContentChild(cellCtx, child, inner);
                    }
                }
                if (grid) {
                    rendererContext.applyGridColor(true);
                    // inner lines sit in the middle of a gap, on the cell border when there is none
                    double lx = xs[c] - (c > 0 ? m.gapX / 2 : 0);
                    double ty = ys[r] - (r > 0 ? m.gapY / 2 : 0);
                    double rx = endCol == cols ? xe[cols - 1] : xs[endCol] - m.gapX / 2;
                    double by = endRow == rows ? ye[rows - 1] : ys[endRow] - m.gapY / 2;
                    if (mirrored) {
                        lx = reflect - lx;
                        rx = reflect - rx;
                    }
                    g.drawLine(lx, ty, rx, ty);
                    g.drawLine(lx, ty, lx, by);
                    if (endCol == cols) {
                        g.drawLine(rx, ty, rx, by);
                    }
                    if (endRow == rows) {
                        g.drawLine(lx, by, rx, by);
                    }
                }
            }
            if (rowScope != null) {
                rowScope.close();
            }
        }

        // Draw contour if enabled
        rendererContext.drawContour();
    }

    /**
     * Self-sizing bounds: the table measures its own content (widest cell
     * per column, tallest cell per row) and reports a compact box anchored at
     * the standard top-left position, exactly like text/flow nodes do. Without
     * this, the table would fill its whole parent area and its rows would grow
     * to hundreds of pixels inside grid cells.
     */
    public NTxBounds2D selfBounds2D(NTxRendererContext ctx) {
        TableMeasure m = measure(ctx);
        if (m == null || m.tableWidth <= 0 || m.tableHeight <= 0) {
            return ctx.defaultSelfBounds2D();
        }
        return NTxValueByName.selfBounds2D(new NTxDouble2(m.tableWidth, m.tableHeight), null, ctx);
    }

    /**
     * Size requirements consistent with the self-sizing bounds, so laying
     * containers (grids, columns, pages) can pack rows to the table content.
     */
    public NTxSizeRequirements sizeRequirements(NTxRendererContext ctx) {
        TableMeasure m = measure(ctx);
        if (m == null || m.tableWidth <= 0 || m.tableHeight <= 0) {
            return new NTxSizeRequirements(0, 0, 0, 0, 0, 0);
        }
        return new NTxSizeRequirements(
                0, m.tableWidth, m.tableWidth,
                0, m.tableHeight, m.tableHeight
        );
    }

    private void compileTable(NTxNode table, NTxResolutionContext context) {
        NTxEngine engine = context.engine();
        // Lazy page compilation can revisit a table expanded by the document
        // compiler. Its rows are internal layout nodes, never authored components.
        if (!table.children().isEmpty() && table.children().stream()
                .allMatch(child -> NTxNodeType.TABLE_ROW.equals(child.type()))) {
            return;
        }
        engine.defaultCompileNodeProperties(table, context);
        engine.defaultCompileNodeChildren(table, context);
        List<NTxNode> children = new ArrayList<>(table.children());
        table.clearChildren();

        List<Row> rows = new ArrayList<>();
        addRows(rows, context, "header", "header-data");
        addRows(rows, context, "body", "data");
        int columns = NTxValue.of(engine.computePropertyValue(table, NTxPropName.COLUMNS).orNull()).asInt().orElse(0);
        if (!children.isEmpty()) {
            List<NTxNode> cells = new ArrayList<>();
            for (NTxNode child : children) {
                NTxNode cell = engine.newDefaultNode(NTxNodeType.TABLE_CELL);
                cell.setSource(table.source());
                cell.append(child);
                applyCellProperties(cell, table, engine);
                cells.add(cell);
            }
            rows.add(new Row("body", cells, true));
        }
        int modelWidth = rows.stream().filter(row -> !row.flow).mapToInt(Row::width).max().orElse(0);
        if (columns > 0 && modelWidth > columns) {
            context.log(NMsg.ofC("table columns: %s is smaller than its widest row (%s); using %s", columns, modelWidth, modelWidth).asWarning(),
                    NTxUtils.sourceOf(table));
        }
        columns = Math.max(columns, modelWidth);
        if (columns <= 0) {
            // With no header or explicit width, keep flat data on one row.
            columns = rows.stream().mapToInt(Row::width).max().orElse(1);
        }
        addRows(rows, context, "footer", "footer-data");
        materializeTable(context, table, rows, Math.max(1, columns));
    }

    private record Row(String section, List<NTxNode> cells, boolean flow) {
        int width() {
            return cells.stream().mapToInt(NTxTableBuilder::colSpan).sum();
        }
    }

    private void addRows(List<Row> rows, NTxResolutionContext context, String section, String property) {
        NElement outer = context.node().getPropertyValue(property).orNull();
        if (outer == null) {
            return;
        }
        if (!outer.isListContainer() || outer.isNamed()) {
            context.log(NMsg.ofC("table %s must be an array of cells or of rows; %s is ignored", property, NTxUtils.snippet(outer)).asWarning(),
                    NTxUtils.sourceOf(context.node()));
            return;
        }
        List<NElement> values = outer.asListContainer().get().children();
        if (values.isEmpty()) {
            return;
        }
        if (values.stream().noneMatch(NTxTableBuilder::isRow)) {
            // A flat array is one header row, one footer row, or body cells wrapped at the table width; all use
            // the same span-aware placement as direct children.
            rows.add(modelRow(context, section, values, "body".equals(section)));
            return;
        }
        for (NElement row : values) {
            if (isRow(row)) {
                rows.add(modelRow(context, section, row.asListContainer().get().children(), false));
            } else {
                context.log(NMsg.ofC("table %s mixes rows and single values; %s is taken as a one-cell row", property, NTxUtils.snippet(row)).asWarning(),
                        NTxUtils.sourceOf(context.node()));
                rows.add(modelRow(context, section, List.of(row), false));
            }
        }
    }

    private static boolean isRow(NElement value) {
        return value.isListContainer() && !value.isNamed();
    }

    private Row modelRow(NTxResolutionContext context, String section, List<NElement> values, boolean flow) {
        NTxNode row = context.engine().newDefaultNode(NTxNodeType.TABLE_ROW);
        row.setSource(context.node().source());
        for (NElement value : values) {
            NTxNode cell = context.engine().newDefaultNode(NTxNodeType.TABLE_CELL);
            cell.setSource(row.source());
            populateCell(context, row, cell, value);
            applyCellProperties(cell, context.node(), context.engine());
            row.append(cell);
        }
        return new Row(section, row.children(), flow);
    }

    private static int span(NTxNode cell, String name, String alias) {
        return Math.max(1, NTxValue.of(cell.getPropertyValue(name, alias).orNull()).asInt().orElse(1));
    }

    private static int rowSpan(NTxNode cell) {
        return span(cell, NTxPropName.ROWSPAN, NTxPropName.ROW_SPAN);
    }

    private static int colSpan(NTxNode cell) {
        return span(cell, NTxPropName.COLSPAN, NTxPropName.COL_SPAN);
    }

    private static int column(NTxNode cell) {
        return NTxValue.ofProp(cell, NTxPropName.COL_INDEX).asInt().get() - 1;
    }

    private static void applyCellProperties(NTxNode cell, NTxNode table, NTxEngine engine) {
        if (cell.children().isEmpty() || cell.getProperty(NTxPropName.VALUE).isPresent()) {
            return;
        }
        // Measure the authored component in its original scope. Attaching a
        // synthetic cell first makes table-cell defaults override its class
        // before we can transfer explicit spans and insets to the cell.
        NTxNode component = cell.children().get(0);
        component.setParent(table);
        try {
            if (NTxNodeType.TEXT.equals(component.type())) {
                NElement background = engine.<NElement>computePropertyValue(component, NTxPropName.BACKGROUND_COLOR).orNull();
                if (background != null) {
                    cell.setProperty(NTxPropName.BACKGROUND_COLOR, background);
                    component.setProperty(NTxPropName.BACKGROUND_COLOR, NO_BACKGROUND);
                }
            }
            for (String key : CELL_PROPERTIES) {
                NElement value = engine.<NElement>computePropertyValue(component, key).orNull();
                if (value != null) {
                    cell.setProperty(key, value);
                    component.unsetProperty(key);
                }
            }
        } finally {
            component.setParent(cell);
        }
        // Structural styles can also match descendants. Apply the inset once.
        component.setProperty(NTxPropName.PADDING, NO_PADDING);
    }

    private static final List<String> CELL_PROPERTIES = List.of(
            NTxPropName.ROWSPAN, NTxPropName.ROW_SPAN, NTxPropName.COLSPAN, NTxPropName.COL_SPAN,
            NTxPropName.PADDING, NTxPropName.ALIGN, NTxPropName.ROW_WEIGHT, NTxPropName.COL_WEIGHT, "column-weight",
            NTxPropName.ROWWEIGHT, NTxPropName.COLWEIGHT);

    private TableMeasure measure(NTxRendererContext ctx) {
        List<NTxNode> rowNodes = ctx.node().children();
        int rows = rowNodes.size();
        if (rows == 0) {
            return null;
        }
        NTxMargin padding = NTxValueByName.getPadding(ctx);
        double horizontalPadding = padding.getLeft() + padding.getRight();
        double verticalPadding = padding.getTop() + padding.getBottom();
        // Measure the cells as they are painted: through the materialized cell
        // nodes, so each text gets its own cascaded font (table-cell /
        // table-header / table-column rules, px or %P), and with ${...}
        // interpolated, since a template is usually far longer than its value.
        int cols = NTxValue.ofProp(ctx.node(), NTxPropName.COLUMNS).asInt().get();
        NTxBounds2D probe = NTxBounds2D.ofWidth(0, 0, 1, 1);
        ctx.applyFont();
        FontMetrics fmBase = ctx.graphics().getFontMetrics();
        double baseLineH = Math.max(fmBase.getAscent() + fmBase.getDescent(), 1);
        double[] colWidths = new double[cols];
        double[] rowHeights = new double[rows];
        Arrays.fill(colWidths, horizontalPadding);
        Arrays.fill(rowHeights, verticalPadding);
        ctx = NTxValueByName.withTextDefaults(ctx);
        // Size ordinary cells first. Merged cells need only the additional
        // space beyond what the individual rows and columns already provide.
        for (boolean merged : new boolean[]{false, true}) {
            if (merged) {
                for (int r = 0; r < rows; r++) {
                    if (rowHeights[r] == verticalPadding) {
                        rowHeights[r] += baseLineH;
                    }
                }
            }
            for (int r = 0; r < rows; r++) {
                NTxRendererContext rowCtx = NTxValueByName.withTextDefaults(ctx.resolveNode(rowNodes.get(r), probe));
                for (NTxNode cell : rowNodes.get(r).children()) {
                    int c = column(cell);
                    int w = colSpan(cell);
                    int h = rowSpan(cell);
                    if (merged != (w > 1 || h > 1)) {
                        continue;
                    }
                    NTxRendererContext cellCtx = NTxValueByName.withTextDefaults(rowCtx.resolveNode(cell, probe),
                            NTxValueByName.isMirrored(rowCtx) ? java.util.Map.of(NTxPropName.TEXT_ALIGN, net.thevpc.nuts.elem.NElement.ofString("left")) : null);
                    double width = 0;
                    double height = 0;
                    for (NTxNode content : cell.children()) {
                        NTxBounds2D size = contentSize(cellCtx, content, ctx.parentBounds2D(), cols, rows);
                        width = Math.max(width, Math.ceil(size.widthX()) + 1);
                        height = Math.max(height, size.widthY());
                    }
                    width += horizontalPadding;
                    height += verticalPadding;
                    NTxBounds2D bounds = NTxBounds2D.ofWidth(0, 0, width, Math.max(height, baseLineH));
                    NTxMargin inset = NTxValueByName.getPadding(rowCtx.resolveNode(cell, bounds));
                    grow(colWidths, c, w, width + inset.getLeft() + inset.getRight());
                    grow(rowHeights, r, h, height + inset.getTop() + inset.getBottom());
                }
            }
        }
        // Weights and an explicit size reshape the content-driven tracks, like a grid's.
        NTxBounds2D box = ctx.defaultSelfBounds2D();
        double[] gap = NTxValueByName.getGaps(ctx, box);
        double gapsW = gap[0] * (cols - 1);
        double gapsH = gap[1] * (rows - 1);
        boolean sizeW = ctx.computePropertyValue(NTxPropName.SIZE).isPresent() || ctx.computePropertyValue(NTxPropName.WIDTH).isPresent();
        boolean sizeH = ctx.computePropertyValue(NTxPropName.SIZE).isPresent() || ctx.computePropertyValue(NTxPropName.HEIGHT).isPresent();
        TableWeights w = computeWeights(ctx, rowNodes, rows, cols);
        resize(colWidths, w.colWeights, w.haveColWeights, sizeW ? Math.max(0, box.widthX() - gapsW) : -1);
        resize(rowHeights, w.rowWeights, w.haveRowWeights, sizeH ? Math.max(0, box.widthY() - gapsH) : -1);
        double tableWidth = Arrays.stream(colWidths).sum() + gapsW;
        double tableHeight = Arrays.stream(rowHeights).sum() + gapsH;
        TableMeasure m = new TableMeasure();
        m.gapX = gap[0];
        m.gapY = gap[1];
        m.colWidths = colWidths;
        m.rowHeights = rowHeights;
        m.padding = padding;
        m.tableWidth = tableWidth;
        m.tableHeight = tableHeight;
        return m;
    }

    /**
     * Applies weights to the content-driven track sizes. With {@code available < 0} (no explicit size) weights only
     * redistribute the content total, as before. With an explicit size, weighted tracks share the available
     * space in proportion, and without weights the surplus over the content is added equally to every track.
     */
    private static void resize(double[] sizes, double[] weights, boolean haveWeights, double available) {
        double content = Arrays.stream(sizes).sum();
        double total = available >= 0 ? available : content;
        double sumWeights = Arrays.stream(weights).sum();
        if (haveWeights && sumWeights > 0 && total > 0) {
            for (int i = 0; i < sizes.length; i++) {
                sizes[i] = weights[i] / sumWeights * total;
            }
        } else if (available > content && sizes.length > 0) {
            double extra = (available - content) / sizes.length;
            for (int i = 0; i < sizes.length; i++) {
                sizes[i] += extra;
            }
        }
    }

    private static double[] starts(double start, double[] sizes, double gap) {
        double[] out = new double[sizes.length];
        double at = start;
        for (int i = 0; i < sizes.length; i++) {
            out[i] = at;
            at += sizes[i] + gap;
        }
        return out;
    }

    private static double[] ends(double[] starts, double[] sizes) {
        double[] out = new double[sizes.length];
        for (int i = 0; i < sizes.length; i++) {
            out[i] = starts[i] + sizes[i];
        }
        return out;
    }

    private static double[] boundaries(double start, double[] sizes) {
        double[] edges = new double[sizes.length + 1];
        edges[0] = start;
        for (int i = 0; i < sizes.length; i++) {
            edges[i + 1] = edges[i] + sizes[i];
        }
        return edges;
    }

    private static void grow(double[] sizes, int start, int count, double required) {
        for (int i = start; i < start + count; i++) {
            required -= sizes[i];
        }
        if (required > 0) {
            for (int i = start; i < start + count; i++) {
                sizes[i] += required / count;
            }
        }
    }

    private static final NTxBounds2D UNBOUNDED = NTxBounds2D.ofWidth(0, 0, 1e6, 1e6);

    /**
     * The size a cell content node is painted at, asked of its own renderer:
     * for text that is the theme's text font and padding, the cascaded size
     * and weight, and the ${...}-interpolated value. The graphics font
     * (applyFont) is a different, smaller font, so measuring with it wraps
     * the wider cells. Laid out unbounded, so it is the unwrapped size.
     */
    private static NTxBounds2D contentSize(NTxRendererContext cellCtx, NTxNode content,
                                            NTxBounds2D parent, int cols, int rows) {
        // A shape without an intrinsic size fills its parent. Give it a finite
        // share of the available area, while keeping text unwrapped.
        NTxBounds2D bounds = NTxNodeType.TEXT.equals(content.type()) ? UNBOUNDED
                : NTxBounds2D.ofWidth(0, 0, parent.widthX() / cols, parent.widthY() / rows);
        return cellCtx.resolveNode(content, bounds).selfBounds2D();
    }

    private void renderContentChild(NTxRendererContext cellCtx, NTxNode contentChild, NTxBounds2D innerRect) {
        var align = NTxValueByType.getNNumberElement2Or1OrHAlign(cellCtx, NTxPropName.ALIGN);
        boolean text = NTxNodeType.TEXT.equals(contentChild.type());
        if (!text && !align.isPresent()) {
            cellCtx.resolveNode(contentChild, innerRect).render();
            return;
        }
        NTxBounds2D size = cellCtx.resolveNode(contentChild, text ? UNBOUNDED : innerRect).selfBounds2D();
        double ax = align.map(a -> a.getX().asDoubleValue().get() / 100.0).orElse(0.5);
        double ay = align.map(a -> a.getY().asDoubleValue().get() / 100.0).orElse(0.5);
        double tw = size.widthX();
        double th = size.widthY();
        double bw = Math.min(tw, innerRect.widthX());
        double bh = Math.min(th, innerRect.widthY());
        double bx = innerRect.minX() + Math.max(0, (innerRect.widthX() - tw) * ax);
        double by = innerRect.minY() + Math.max(0, (innerRect.widthY() - th) * ay);
        NTxBounds2D contentBox = text
                ? NTxBounds2D.ofWidth(bx, by, Math.max(1, bw), Math.max(1, bh))
                : NTxBounds2D.ofWidth(bx - (size.minX() - innerRect.minX()),
                        by - (size.minY() - innerRect.minY()), innerRect.widthX(), innerRect.widthY());
        cellCtx.resolveNode(contentChild, contentBox).render();
    }

    private static int nextColumn(List<BitSet> occupied, int row, int start, int width) {
        if (row >= occupied.size()) {
            return start;
        }
        BitSet slots = occupied.get(row);
        int column = slots.nextClearBit(start);
        int next = slots.nextSetBit(column);
        while (next >= 0 && next - column < width) {
            column = slots.nextClearBit(next);
            next = slots.nextSetBit(column);
        }
        return column;
    }

    // Each cell occurs only at its top-left corner. Covered slots have no
    // renderer or background of their own.
    private void materializeTable(NTxResolutionContext context, NTxNode table, List<Row> data, int cols) {
        NTxEngine engine = context.engine();
        List<BitSet> occupied = new ArrayList<>();
        List<Row> placed = new ArrayList<>();
        for (Row input : data) {
            int r = placed.size();
            int c = 0;
            List<NTxNode> anchors = new ArrayList<>();
            placed.add(new Row(input.section, anchors, false));
            for (NTxNode cell : input.cells) {
                int width = colSpan(cell);
                if (input.flow && width > cols) {
                    width = cols;
                    cell.setProperty(NTxProp.ofInt(NTxPropName.COLSPAN, width));
                }
                c = nextColumn(occupied, r, c, width);
                while (input.flow && c + width > cols) {
                    anchors = new ArrayList<>();
                    placed.add(new Row(input.section, anchors, false));
                    r++;
                    c = nextColumn(occupied, r, 0, width);
                }
                cell.setProperty(NTxProp.ofInt(NTxPropName.COL_INDEX, c + 1));
                anchors.add(cell);
                int end = r + rowSpan(cell);
                while (occupied.size() < end) {
                    occupied.add(new BitSet());
                }
                for (int y = r; y < end; y++) {
                    occupied.get(y).set(c, c + width);
                }
                c += width;
                cols = Math.max(cols, c);
            }
        }
        while (placed.size() < occupied.size()) {
            placed.add(new Row(placed.get(placed.size() - 1).section, List.of(), false));
        }
        table.setProperty(NTxProp.ofInt(NTxPropName.COLUMNS, cols));
        int headerCounter = 0;
        int bodyCounter = 0;
        int footerCounter = 0;
        // totals let `last` resolve in table-row / table-cell / table-header / table-footer selectors
        java.util.Map<String, Integer> sectionRows = new java.util.HashMap<>();
        for (Row placedRow : placed) {
            sectionRows.merge(placedRow.section, 1, Integer::sum);
        }
        for (int r = 0; r < placed.size(); r++) {
            String section = placed.get(r).section;
            List<NTxNode> rowData = placed.get(r).cells;
            NTxNode row = engine.newDefaultNode(NTxNodeType.TABLE_ROW);
            row.setSource(table.source());
            row.setProperty(NTxProp.ofString(NTxPropName.SECTION, section));
            row.setProperty(NTxProp.ofInt(NTxPropName.ROW_INDEX, r + 1));
            int sectionRow;
            if ("header".equals(section)) {
                sectionRow = ++headerCounter;
            } else if ("footer".equals(section)) {
                sectionRow = ++footerCounter;
            } else {
                sectionRow = ++bodyCounter;
            }
            row.setProperty(NTxProp.ofInt(NTxPropName.SECTION_ROW, sectionRow));
            row.setProperty(NTxProp.ofInt(NTxPropName.SECTION_ROWS, sectionRows.get(section)));
            if ("body".equals(section)) {
                row.setProperty(NTxProp.ofInt(NTxPropName.BODY_ROW, bodyCounter));
            }
            int index = 0;
            for (int c = 0; c < cols; c++) {
                NTxNode cell;
                if (index < rowData.size() && column(rowData.get(index)) == c) {
                    cell = rowData.get(index++);
                } else if (r < occupied.size() && occupied.get(r).get(c)) {
                    continue;
                } else {
                    cell = engine.newDefaultNode(NTxNodeType.TABLE_CELL);
                }
                cell.setSource(table.source());
                cell.setProperty(NTxProp.ofString(NTxPropName.SECTION, section));
                cell.setProperty(NTxProp.ofInt(NTxPropName.SECTION_ROW, sectionRow));
                cell.setProperty(NTxProp.ofInt(NTxPropName.SECTION_ROWS, sectionRows.get(section)));
                cell.setProperty(NTxProp.ofInt(NTxPropName.COL_COUNT, cols));
                if ("body".equals(section)) {
                    cell.setProperty(NTxProp.ofInt(NTxPropName.BODY_ROW, bodyCounter));
                }
                cell.setProperty(NTxProp.ofInt(NTxPropName.ROW_INDEX, r + 1));
                cell.setProperty(NTxProp.ofInt(NTxPropName.COL_INDEX, c + 1));
                row.append(cell);
            }
            table.append(row);
        }
    }

    private void populateCell(NTxResolutionContext context, NTxNode row, NTxNode cell, NElement value) {
        NTxEngine engine = context.engine();
        if (value.isNamedTuple() || (value.isListContainer() && value.isNamed())) {
            context.doWithChild(row, rc -> rc.doWithChild(cell, cc -> {
                engine.parseNode(value, cc, item -> {
                    if (item.orNull() instanceof NTxNode component) {
                        cell.append(component);
                    }
                });
                engine.defaultCompileNodeChildren(cell, cc);
            }));
            return;
        }
        String text = asStr(value);
        cell.setProperty(NTxProp.ofString(NTxPropName.VALUE, text));
        if (!text.isEmpty()) {
            NTxNode content = engine.newDefaultNode(NTxNodeType.TEXT);
            content.setSource(cell.source());
            content.setProperty(NTxProp.ofString(NTxPropName.VALUE, text));
            content.setProperty(NTxProp.ofObject(NTxPropName.BACKGROUND_COLOR, NO_BACKGROUND));
            content.setProperty(NTxProp.ofObject(NTxPropName.PADDING, NO_PADDING));
            cell.append(content);
        }
    }

    /**
     * Computes per-row/column weights: a {@code row-weight} may live on the
     * row node itself (set through {@code table-row(row: n)},
     * {@code table-header(row: n)} or {@code table-footer(row: n)} rules) or on
     * any of its cells, and a {@code column-weight} may live on any cell of the
     * column (set through {@code table-column(col: n)},
     * {@code table-cell(row: r, col: c)} or section selectors) — the row
     * weight is the max of the row's own weight and its cells' weights, the
     * column weight the max of its cells' weights (per-cell equivalent of the
     * grid's {@code rows-weight: [1, 1, 3]} list). Rows/columns with no explicit
     * weight default to 1, so every row and column — header, body and footer —
     * participates in the proportional sizing. Global {@code columns-weight} /
     * {@code rows-weight} lists on the table node still override the per-cell
     * values when present (grid convention).
     */
    private TableWeights computeWeights(NTxRendererContext rendererContext, List<NTxNode> rowNodes, int rows, int cols) {
        TableWeights w = new TableWeights();
        w.colWeights = new double[cols];
        w.rowWeights = new double[rows];
        if (rowNodes.isEmpty() || rows == 0 || cols == 0) {
            Arrays.fill(w.colWeights, 1.0);
            Arrays.fill(w.rowWeights, 1.0);
            return w;
        }
        for (int r = 0; r < rows; r++) {
            NTxNode rowNode = r < rowNodes.size() ? rowNodes.get(r) : null;
            if (rowNode == null) {
                continue;
            }
            // the row node itself may carry a row-weight (table-row(row: n) /
            // table-header(row: n) / table-footer(row: n) rules)
            NTxRendererContext rowCtx = rendererContext.resolveNode(rowNode, NTxBounds2D.ofWidth(0, 0, 1, 1));
            double rowNodeWeight = NTxValueByName.getRowWeight(rowCtx);
            if (rowNodeWeight > 0) {
                w.haveRowWeights = true;
                w.rowWeights[r] = Math.max(w.rowWeights[r], rowNodeWeight);
            }
            for (NTxNode cell : rowNode.children()) {
                int c = column(cell);
                if (c >= cols) {
                    break;
                }
                NTxRendererContext cellCtx = rowCtx.resolveNode(cell, NTxBounds2D.ofWidth(0, 0, 1, 1));
                double rw = NTxValueByName.getRowWeight(cellCtx);
                double cw = NTxValueByName.getColWeight(cellCtx);
                if (rw > 0) {
                    w.haveRowWeights = true;
                    w.rowWeights[r] = Math.max(w.rowWeights[r], rw);
                }
                if (cw > 0) {
                    w.haveColWeights = true;
                    w.colWeights[c] = Math.max(w.colWeights[c], cw);
                }
            }
        }
        // Global weight lists on the table node win when present (grid convention)
        double[] globalColWeights = NTxValueByName.getColumnsWeight(rendererContext);
        if (globalColWeights != null && globalColWeights.length > 0) {
            w.haveColWeights = true;
            for (int i = 0; i < cols; i++) {
                double gw = globalColWeights[i % globalColWeights.length];
                w.colWeights[i] = gw > 0 ? gw : 1.0;
            }
        }
        double[] globalRowWeights = NTxValueByName.getRowsWeight(rendererContext);
        if (globalRowWeights != null && globalRowWeights.length > 0) {
            w.haveRowWeights = true;
            for (int i = 0; i < rows; i++) {
                double gw = globalRowWeights[i % globalRowWeights.length];
                w.rowWeights[i] = gw > 0 ? gw : 1.0;
            }
        }
        for (int i = 0; i < cols; i++) {
            if (w.colWeights[i] <= 0) {
                w.colWeights[i] = 1.0;
            }
        }
        for (int i = 0; i < rows; i++) {
            if (w.rowWeights[i] <= 0) {
                w.rowWeights[i] = 1.0;
            }
        }
        return w;
    }

    /** Per-cell-derived row/column weights of a table. */
    private static class TableWeights {
        double[] colWeights;
        double[] rowWeights;
        boolean haveColWeights;
        boolean haveRowWeights;
    }

    /** Content-driven geometry of a measured table. */
    private static class TableMeasure {
        double[] colWidths;
        double[] rowHeights;
        NTxMargin padding;
        double tableWidth;
        double tableHeight;
        double gapX;
        double gapY;
    }
}
