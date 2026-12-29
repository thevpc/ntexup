package net.thevpc.ntexup.extension.layout.container.util;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxDouble2;
import net.thevpc.ntexup.api.document.elem2d.NTxInt2;
import net.thevpc.ntexup.api.document.elem2d.NTxMargin;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.document.style.NTxStyleRuleSelectorItem.GridCellItem;
import net.thevpc.ntexup.api.document.NTxSizeRequirements;
import net.thevpc.ntexup.api.eval.NTxValueByName;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxLayoutProbe;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.eval.NTxValue;

import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;

public class NTxGridRendererHelper {
    boolean drawBackground = true;
    boolean drawGrid = true;
    java.util.List<NTxNode> children;

    public NTxGridRendererHelper(List<NTxNode> children) {
        this.children = children;
    }

    public NTxBounds2D computeBound(NTxNode p, NTxRendererContext ctx, NTxBounds2D expectedBounds) {
        ctx = NTxValueByName.withTextDefaults(ctx);
        NTxGridRendererHelper.ComputePositionsResult r = computePositions(p, expectedBounds, ctx);
        if (r.fit) {
            return NTxBounds2D.ofWidth(r.xOffset, r.yOffset, r.childrenWidth, r.childrenHeight);
        }
        for (ItemWithPosition<HPagePartExtInfo> eee : r.effPositions.items()) {
            HPagePartExtInfo ee = eee.getUserObject();
            if (ee.colRow != null) {
                expectedBounds = ee.bounds.expand(expectedBounds);
            }
        }
        return expectedBounds;
    }

    public static class ComputePositionsResult {
        boolean fit;
        /** cells were reflected for right-to-left layout */
        boolean mirrored;
        public double[] rowWeights;
        public double[] columnWeights;
        public double[] rowWeightsStack;
        public double[] columWeightsStack;
        GridMap<HPagePartExtInfo> effPositions;
        double xOffset;
        double yOffset;
        double childrenWidth;
        double childrenHeight;
        public List<NTxNode> noneNodes;
        /** Space between tracks. */
        double gapX;
        double gapY;
        /** Extent that the track percentages (or fitted sizes) refer to: the grid size without the gaps. */
        double baseW;
        double baseH;
    }

    public void render(NTxRendererContext ctx, NTxBounds2D expectedBounds) {
        ctx = NTxValueByName.withTextDefaults(ctx);
        if (ctx.isDry()) {
            return;
        }
        NTxGraphics g = ctx.graphics();
        NTxNode p = ctx.node();
        if (drawBackground) {
            if (ctx.applyBackgroundColor()) {
                g.fillRect(expectedBounds);
            }
        }

        NTxGridRendererHelper.ComputePositionsResult r = computePositions(p, expectedBounds, ctx);
        java.util.Map<NTxNode, HPagePartExtInfo> boundsMap = new java.util.IdentityHashMap<>();
        NTxLayoutProbe probe = ctx.layoutProbe();
        for (ItemWithPosition<HPagePartExtInfo> eee : r.effPositions.items()) {
            HPagePartExtInfo ee = eee.getUserObject();
            if (probe != null) {
                probe.cell(p, ee.node, eee.getY() + 1, eee.getX() + 1, ee.bounds);
            }
            boundsMap.put(ee.node, ee);
        }
        for (NTxNode child : children) {
            HPagePartExtInfo ee = boundsMap.get(child);
            if (ee != null) {
                NTxRendererContext ctx3 = ctx.withParentBounds(ee.bounds);
                if (!ctx.isDry()) {
                    if (ctx.isDebug()) {
                        g.setColor(ctx.getDebugColor());
                        g.setFont(new Font("Verdana", Font.PLAIN, 8));
                        g.drawString(String.valueOf(ee.index), ee.bounds.centerX(), ee.bounds.centerY());
                    }
                }
                ctx3.withNode(ee.node).render();
            } else {
                NTxRendererContext ctx3 = ctx.resolveNode(child, NTxBounds2D.ZERO);
                ctx3.render();
            }
        }
        drawGrid(p, r, ctx);
        ctx.paintBorderLine(expectedBounds);
    }


    /**
     * The tracks and cells of the grid. Under {@code dir:rtl} the first column is the rightmost one:
     * the layout is computed left to right, then reflected across the grid's own box, so weights,
     * spans and gaps keep their meaning in reading order.
     */
    private ComputePositionsResult computePositions(NTxNode node, NTxBounds2D expectedBounds, NTxRendererContext ctx) {
        ComputePositionsResult r = computePositionsLeftToRight(node, expectedBounds, ctx);
        if (NTxValueByName.isMirrored(ctx)) {
            r.mirrored = true;
            double sum = 2 * r.xOffset + r.childrenWidth;
            for (ItemWithPosition<HPagePartExtInfo> eee : r.effPositions.items()) {
                HPagePartExtInfo ee = eee.getUserObject();
                if (ee.bounds != null) {
                    ee.bounds = NTxBounds2D.ofWidth(sum - ee.bounds.minX() - ee.bounds.widthX(), ee.bounds.minY(),
                            ee.bounds.widthX(), ee.bounds.widthY());
                }
            }
        }
        return r;
    }

    private ComputePositionsResult computePositionsLeftToRight(NTxNode node, NTxBounds2D expectedBounds, NTxRendererContext ctx) {
        int cols = ctx.getColumns();
        int rows = ctx.getRows();
        // Defaults come after the cascade so a grid class can select its shape.
        if (NTxNodeType.GRID.equals(node.type())) {
            if (cols < 0 && rows < 0) {
                cols = rows = 2;
            } else if (cols < 0) {
                cols = rows;
            } else if (rows < 0) {
                rows = cols;
            }
        }
        if (cols < 0) {
            cols = -1;
        }
        if (rows < 0) {
            rows = -1;
        }
        List<NTxNode> layoutChildren = new ArrayList<>();
        List<NTxNode> noneChildren = new ArrayList<>();
        for (NTxNode cc : children) {
            NTxRendererContext chctx = ctx.resolveNode(cc, ctx.defaultSelfBounds2D());
            if (chctx.isLayoutNone()) {
                noneChildren.add(cc);
            } else {
                layoutChildren.add(cc);
            }
        }

        if (cols <= 0 && rows <= 0) {
            int cc = (int) Math.floor(Math.sqrt(layoutChildren.size()));
            cols = cc;
            rows = cc;
        } else if (cols < 0 && rows > 0) {
            cols = (int) Math.floor((double) layoutChildren.size() / rows);
        } else if (cols > 0 && rows < 0) {
            rows = (int) Math.floor((double) layoutChildren.size() / cols);
        }
        if (cols <= 0 && rows <= 0) {
            cols=1;
            rows=-1;
        }

        GridMap<HPagePartExtInfo> effPositions = new GridMap<>(cols, rows);
        boolean customFit = false;
        List<HPagePartExtInfo> placedInfos = new ArrayList<>();
        List<NTxInt2> anchors = new ArrayList<>();
        // Pass 1 places every child by its authored spans, so the grid extent is known
        // before any coordinate rule runs (it is what `last` refers to).
        for (int i = 0; i < layoutChildren.size(); i++) {
            NTxNode cc = layoutChildren.get(i);
            HPagePartExtInfo e = new HPagePartExtInfo();
            e.node = cc;
            NTxRendererContext chctx = ctx.resolveNode(cc, ctx.defaultSelfBounds2D());
            e.colspan = NTxValueByName.getColSpan(chctx);
            e.rowspan = NTxValueByName.getRowSpan(chctx);
            anchors.add(effPositions.add(e.colspan, e.rowspan, e));
            placedInfos.add(e);
        }
        int extentRows = effPositions.rows();
        int extentCols = effPositions.columns();
        // Pass 2: positional rules now see the real anchor, including gaps left by earlier
        // spans and skipped children, together with the grid extent.
        for (int i = 0; i < layoutChildren.size(); i++) {
            NTxNode cc = layoutChildren.get(i);
            HPagePartExtInfo e = placedInfos.get(i);
            NTxInt2 anchor = anchors.get(i);
            NTxRendererContext chctx = ctx.resolveNode(cc, ctx.defaultSelfBounds2D());
            GridCellItem.locate(cc, anchor.getY() + 1, anchor.getX() + 1, extentRows, extentCols);
            // Spans are fixed by pass 1. A coordinate rule can only be matched once the cell has a
            // position, so a span it sets is a request that depends on its own result: report it.
            reportLateSpan(ctx, cc, i + 1, NTxPropName.COLSPAN, e.colspan, uncachedSpan(chctx, NTxPropName.COLSPAN, "col-span", "colSpan"));
            reportLateSpan(ctx, cc, i + 1, NTxPropName.ROWSPAN, e.rowspan, uncachedSpan(chctx, NTxPropName.ROWSPAN, "row-span", "rowSpan"));
            double gridWeight = NTxValueByName.getGridWeight(chctx);
            e.colweight = NTxValueByName.getColWeight(chctx);
            if (e.colweight <= 0) {
                e.colweight = gridWeight;
            }
            e.rowweight = NTxValueByName.getRowWeight(chctx);
            if (e.rowweight <= 0) {
                e.rowweight = gridWeight;
            }
            e.cellFit = fitAxes(chctx, NTxPropName.CELL_FIT);
            e.fitColumn = minimum(chctx.computePropertyValue(NTxPropName.COL_FIT).orNull());
            e.fitRow = minimum(chctx.computePropertyValue(NTxPropName.ROW_FIT).orNull());
            customFit |= e.cellFit != 0 || e.fitColumn || e.fitRow;
            NTxDouble2 at = NTxValue.of(chctx.computePropertyValue(NTxPropName.AT).orNull()).asDouble2OrHAlign().orNull();
            if (at != null) {
                e.alignX = at.getX();
                e.alignY = at.getY();
            }
            e.index = i;
        }
        rows=effPositions.rows();
        cols=effPositions.columns();
        double[] rowWeights = new double[rows];
        double[] columnWeights = new double[cols];
        double[] rowWeightsStack = new double[rows];
        double[] columWeightsStack = new double[cols];
        double minRowWeights = 0;
        double minColWeights = 0;
        for (ItemWithPosition<HPagePartExtInfo> item : effPositions.items()) {
            int x = item.getX();
            int y = item.getY();
            int w = item.getWidth();
            int h = item.getHeight();
            double factor = 1.0 / w / h;
            HPagePartExtInfo uo = item.getUserObject();
            double nw = uo.colweight;
            if (minColWeights <= 0) {
                minColWeights = nw;
            } else {
                minColWeights = Math.min(minColWeights, nw);
            }
            for (int xi = 0; xi < w; xi++) {
                columnWeights[xi + x] = Math.max(columnWeights[xi + x], nw * factor / uo.colspan);
            }
            nw = uo.rowweight;
            if (minRowWeights <= 0) {
                minRowWeights = nw;
            } else {
                minRowWeights = Math.min(minRowWeights, nw);
            }
            for (int yi = 0; yi < h; yi++) {
                rowWeights[yi + y] = Math.max(rowWeights[yi + y], nw * factor / uo.rowspan);
            }
        }
        if (minRowWeights <= 0) {
            minRowWeights = 1;
        }
        if (minColWeights <= 0) {
            minColWeights = 1;
        }
        double[] gridColWeights = NTxValueByName.getColumnsWeight(ctx);
        double[] gridRowWeights = NTxValueByName.getRowsWeight(ctx);

        double sumColumnWeights = 0;
        for (int i = 0, columnWeightsLength = columnWeights.length; i < columnWeightsLength; i++) {
            if (gridColWeights != null && gridColWeights.length > 0) {
                double w = gridColWeights[i % gridColWeights.length];
                if (w > 0) {
                    columnWeights[i] = w;
                } else if (columnWeights[i] <= 0) {
                    columnWeights[i] = 1;
                }
            } else if (columnWeights[i] <= 0) {
                columnWeights[i] = 1;
            }
            sumColumnWeights += columnWeights[i];
        }

        double sumRowWeights = 0;
        for (int i = 0, rowWeightsLength = rowWeights.length; i < rowWeightsLength; i++) {
            if (gridRowWeights != null && gridRowWeights.length > 0) {
                double w = gridRowWeights[i % gridRowWeights.length];
                if (w > 0) {
                    rowWeights[i] = w;
                } else if (rowWeights[i] <= 0) {
                    rowWeights[i] = 1;
                }
            } else if (rowWeights[i] <= 0) {
                rowWeights[i] = 1;
            }
            sumRowWeights += rowWeights[i];
        }

        for (int i = 0, columnWeightsLength = columnWeights.length; i < columnWeightsLength; i++) {
            columnWeights[i] = columnWeights[i] * 100 / sumColumnWeights;
            if (i == 0) {
                columWeightsStack[i] = 0;
            } else {
                columWeightsStack[i] = columWeightsStack[i - 1] + columnWeights[i - 1];
            }
        }

        for (int i = 0, rowWeightsLength = rowWeights.length; i < rowWeightsLength; i++) {
            rowWeights[i] = rowWeights[i] * 100 / sumRowWeights;
            if (i == 0) {
                rowWeightsStack[i] = 0;
            } else {
                rowWeightsStack[i] = rowWeightsStack[i - 1] + rowWeights[i - 1];
            }
        }


        int fit = fitAxes(ctx, NTxPropName.GRID_FIT);
        if (customFit || fit != 0) {
            boolean[] fitX = new boolean[cols];
            boolean[] fitY = new boolean[rows];
            Arrays.fill(fitX, (fit & WIDTH) != 0);
            Arrays.fill(fitY, (fit & HEIGHT) != 0);
            return fitPositions(ctx, ctx.defaultSelfBounds2D(), effPositions, noneChildren,
                    fitX, fitY, columnWeights, rowWeights, gaps(ctx, ctx.defaultSelfBounds2D()));
        }

        rows = effPositions.rows();
        cols = effPositions.columns();

        double childrenWidth = expectedBounds.widthX();
        double childrenHeight = expectedBounds.widthY();
        double xOffset = expectedBounds.minX();
        double yOffset = expectedBounds.minY();
        double[] gap0 = gaps(ctx, expectedBounds);
        double usableW0 = Math.max(0, childrenWidth - gap0[0] * (cols - 1));
        double usableH0 = Math.max(0, childrenHeight - gap0[1] * (rows - 1));

        for (ItemWithPosition<HPagePartExtInfo> eee : effPositions.items()) {
            HPagePartExtInfo ee = eee.getUserObject();
            int ix = eee.getX();
            int iy = eee.getY();
            ee.colRow = new NTxInt2(ix, iy);
            ee.width = 0;
            for (int i = 0; i < ee.colspan; i++) {
                ee.width += columnWeights[ix + i];
            }
            ee.height = 0;
            for (int i = 0; i < ee.rowspan; i++) {
                ee.height += rowWeights[iy + i];
            }

            double jx = columWeightsStack[ix] / 100.0 * usableW0 + xOffset + ix * gap0[0];
            double jy = rowWeightsStack[iy] / 100.0 * usableH0 + yOffset + iy * gap0[1];
            ee.bounds = NTxBounds2D.ofWidth(jx, jy, ee.width / 100.0 * usableW0 + (ee.colspan - 1) * gap0[0],
                    ee.height / 100.0 * usableH0 + (ee.rowspan - 1) * gap0[1]);
            ee.sizeRequirements = ctx.engine().getRenderer(ee.node.type()).get().sizeRequirements(ctx.resolveNode(ee.node, ee.bounds));
        }

        //re-evaluate paintable zone
        NTxDouble2 posAnchor = NTxValue.of(ctx.computePropertyValue(NTxPropName.ORIGIN).orNull()).asDouble2OrHAlign().orElse(null);

        if (posAnchor != null) {
            double[] preferredRowsWeight = new double[effPositions.count()];
            double minPref = 0;
            double maxPref = 0;
            for (ItemWithPosition<HPagePartExtInfo> eee : effPositions.items()) {
                HPagePartExtInfo ee = eee.getUserObject();
                double newY = ee.sizeRequirements.minY;
                if (newY > 0) {
                    preferredRowsWeight[ee.colRow.getY()] = newY;
                    if (minPref == 0 || minPref > newY) {
                        minPref = newY;
                    }
                    if (maxPref == 0 || maxPref < newY) {
                        maxPref = newY;
                    }
                }
            }
            if (minPref > 0) {
                double sumY = 0;
                for (ItemWithPosition<HPagePartExtInfo> eee : effPositions.items()) {
                    HPagePartExtInfo ee = eee.getUserObject();
                    int y = ee.colRow.getY();
                    if (preferredRowsWeight[y] == 0) {
                        preferredRowsWeight[y] = minPref;
                    }
                    sumY += preferredRowsWeight[y];
                }

                double extraOffset = childrenHeight - sumY;
                childrenHeight = sumY;
                xOffset += posAnchor.getX() / 100.0 * extraOffset;
                yOffset += posAnchor.getY() / 100.0 * extraOffset;
//                switch (posAnchor) {
//                    case CENTER:
//                    case LEFT:
//                    case RIGHT: {
//                        yOffset += extraOffset / 2;
//                        break;
//                    }
//                    case BOTTOM:
//                    case BOTTOM_LEFT:
//                    case BOTTOM_RIGHT: {
//                        yOffset += extraOffset;
//                        break;
//                    }
//                    case TOP:
//                    case TOP_LEFT:
//                    case TOP_RIGHT: {
//                        //do nothing
//                        break;
//                    }
//                }
            }
        }
        ComputePositionsResult r = new ComputePositionsResult();
        r.noneNodes = noneChildren;
        r.effPositions = effPositions;
        r.xOffset = xOffset;
        r.yOffset = yOffset;
        r.childrenWidth = childrenWidth;
        r.childrenHeight = childrenHeight;
        r.rowWeights = rowWeights;
        r.columnWeights = columnWeights;
        r.rowWeightsStack = rowWeightsStack;
        r.columWeightsStack = columWeightsStack;
        r.gapX = gap0[0];
        r.gapY = gap0[1];
        r.baseW = Math.max(0, r.childrenWidth - gap0[0] * (cols - 1));
        r.baseH = Math.max(0, r.childrenHeight - gap0[1] * (rows - 1));

        for (ItemWithPosition<HPagePartExtInfo> eee : r.effPositions.items()) {
            int ix = eee.getX();
            int iy = eee.getY();
            HPagePartExtInfo ee = eee.getUserObject();
            double ww = r.baseW * (ee.width / 100) + (ee.colspan - 1) * r.gapX;
            double hh = r.baseH * (ee.height / 100) + (ee.rowspan - 1) * r.gapY;
            double jx = columWeightsStack[ix] / 100.0 * r.baseW + r.xOffset + ix * r.gapX;
            double jy = rowWeightsStack[iy] / 100.0 * r.baseH + r.yOffset + iy * r.gapY;
            ee.bounds = NTxBounds2D.ofWidth(jx, jy, ww, hh);
        }

        return r;
    }


    private static final java.util.Map<NTxNode, java.util.Set<String>> LATE_SPAN_REPORTED = new java.util.WeakHashMap<>();

    /** The span as the cascade gives it now, bypassing the value cached by {@link NTxValueByName#getColSpan}. */
    private static int uncachedSpan(NTxRendererContext ctx, String... names) {
        Integer i = net.thevpc.ntexup.api.eval.NTxValueByType.getInt(ctx, names[0], java.util.Arrays.copyOfRange(names, 1, names.length)).orElse(1);
        return i == null || i <= 0 ? 1 : i;
    }

    private static void reportLateSpan(NTxRendererContext ctx, NTxNode cell, int ordinal, String property, int used, int nowResolved) {
        if (used == nowResolved) {
            return;
        }
        synchronized (LATE_SPAN_REPORTED) {
            if (!LATE_SPAN_REPORTED.computeIfAbsent(cell, k -> new java.util.HashSet<>()).add(property + nowResolved)) {
                return;
            }
        }
        ctx.log(net.thevpc.nuts.text.NMsg.ofC("circular placement request: %s of child %s (%s%s) is %s once the cell has a position, but the position depends on the span (a grid-cell, table-cell or table-row rule cannot set a span); %s is kept",
                property, ordinal, cell.type(), cell.name() == null || cell.name().isEmpty() ? "" : " \"" + cell.name() + "\"", nowResolved, used).asWarning(), net.thevpc.ntexup.api.util.NTxUtils.sourceOf(cell));
    }

    private static double[] gaps(NTxRendererContext ctx, NTxBounds2D box) {
        return NTxValueByName.getGaps(ctx, box);
    }

    private static final int WIDTH = 1;
    private static final int HEIGHT = 2;

    private static int fitAxes(NTxRendererContext ctx, String property) {
        NElement value = ctx.computePropertyValue(property).orNull();
        if (value == null) {
            return 0;
        }
        return switch (value.asStringValue().orElse("")) {
            case "width" -> WIDTH;
            case "height" -> HEIGHT;
            case "min", "both" -> WIDTH | HEIGHT;
            default -> 0;
        };
    }

    private static boolean minimum(NElement value) {
        return value != null && "min".equals(value.asStringValue().orNull());
    }

    // With fitting enabled, the original weighted slots are measurement
    // constraints. Measure heights at the assigned widths to allow wrapping.
    private ComputePositionsResult fitPositions(NTxRendererContext ctx, NTxBounds2D box,
            GridMap<HPagePartExtInfo> grid, List<NTxNode> none,
            boolean[] fitX, boolean[] fitY, double[] wx, double[] wy, double[] gap) {
        List<ItemWithPosition<HPagePartExtInfo>> items = new ArrayList<>(grid.items());
        for (var item : items) {
            HPagePartExtInfo cell = item.getUserObject();
            if (cell.fitColumn) {
                Arrays.fill(fitX, item.getX(), item.getX() + item.getWidth(), true);
            }
            if (cell.fitRow) {
                Arrays.fill(fitY, item.getY(), item.getY() + item.getHeight(), true);
            }
        }
        double[] xs = new double[wx.length];
        double[] ys = new double[wy.length];
        // Satisfy single-track cells before distributing a span's deficit.
        items.sort(Comparator.comparingInt(ItemWithPosition::getWidth));
        for (var item : items) {
            var cell = item.getUserObject();
            int x = item.getX();
            int span = item.getWidth();
            double probeW = box.widthX() * sum(wx, x, span) / 100;
            double probeH = box.widthY() * sum(wy, item.getY(), item.getHeight()) / 100;
            cell.width = measure(ctx, cell, probeW, probeH, true);
            reserve(xs, fitX, x, span, cell.width);
        }
        distribute(xs, fitX, wx, Math.max(0, box.widthX() - gap[0] * (wx.length - 1)));
        items.sort(Comparator.comparingInt(ItemWithPosition::getHeight));
        for (var item : items) {
            var cell = item.getUserObject();
            int y = item.getY();
            int span = item.getHeight();
            double width = sum(xs, item.getX(), item.getWidth());
            if ((cell.cellFit & WIDTH) != 0) {
                width = Math.min(width, cell.width);
            }
            cell.height = measure(ctx, cell, width, box.widthY() * sum(wy, y, span) / 100, false);
            reserve(ys, fitY, y, span, cell.height);
        }
        distribute(ys, fitY, wy, Math.max(0, box.widthY() - gap[1] * (wy.length - 1)));

        ComputePositionsResult result = new ComputePositionsResult();
        result.fit = true;
        result.effPositions = grid;
        result.noneNodes = none;
        result.gapX = gap[0];
        result.gapY = gap[1];
        result.baseW = Arrays.stream(xs).sum();
        result.baseH = Arrays.stream(ys).sum();
        result.childrenWidth = result.baseW + gap[0] * (xs.length - 1);
        result.childrenHeight = result.baseH + gap[1] * (ys.length - 1);
        NTxBounds2D fitted = ctx.selfBounds2D(new NTxDouble2(result.childrenWidth, result.childrenHeight), null);
        result.xOffset = fitted.minX();
        result.yOffset = fitted.minY();
        result.columnWeights = xs;
        result.rowWeights = ys;
        result.columWeightsStack = revalidateWeightStart(xs);
        result.rowWeightsStack = revalidateWeightStart(ys);
        for (var item : items) {
            var cell = item.getUserObject();
            int x = item.getX();
            int y = item.getY();
            double width = sum(xs, x, item.getWidth());
            double height = sum(ys, y, item.getHeight());
            width += (item.getWidth() - 1) * gap[0];
            height += (item.getHeight() - 1) * gap[1];
            double cw = (cell.cellFit & WIDTH) != 0 ? Math.min(width, cell.width) : width;
            double ch = (cell.cellFit & HEIGHT) != 0 ? Math.min(height, cell.height) : height;
            // a compact child sits where its own `at` says inside the slot, the top-left corner by default
            double ax = cell.alignX == null ? 0 : cell.alignX / 100.0;
            double ay = cell.alignY == null ? 0 : cell.alignY / 100.0;
            cell.bounds = NTxBounds2D.ofWidth(result.xOffset + result.columWeightsStack[x] + x * gap[0] + (width - cw) * ax,
                    result.yOffset + result.rowWeightsStack[y] + y * gap[1] + (height - ch) * ay,
                    cw, ch);
        }
        normalizeTracks(xs, result.columWeightsStack, result.baseW);
        normalizeTracks(ys, result.rowWeightsStack, result.baseH);
        return result;
    }

    private static void normalizeTracks(double[] sizes, double[] offsets, double total) {
        if (total > 0) {
            for (int i = 0; i < sizes.length; i++) {
                sizes[i] = sizes[i] * 100 / total;
                offsets[i] = offsets[i] * 100 / total;
            }
        }
    }

    private static double measure(NTxRendererContext ctx, HPagePartExtInfo cell, double width, double height, boolean horizontal) {
        NTxRendererContext child = ctx.resolveNode(cell.node, NTxBounds2D.ofWidth(0, 0, width, height));
        NTxSizeRequirements req = child.sizeRequirementsOf();
        NTxMargin margin = NTxValueByName.getMargin(child);
        double minimum = horizontal ? req.minX : req.minY;
        double preferred = horizontal ? req.preferredX : req.preferredY;
        double size = minimum > 0 ? minimum : preferred;
        double inset = horizontal ? margin.getLeft() + margin.getRight() : margin.getTop() + margin.getBottom();
        return Double.isFinite(size) ? Math.max(0, size + inset) : 0;
    }

    private static double sum(double[] sizes, int start, int count) {
        double total = 0;
        for (int i = start; i < start + count; i++) {
            total += sizes[i];
        }
        return total;
    }

    private static void reserve(double[] sizes, boolean[] fitted, int start, int count, double needed) {
        for (int i = start; i < start + count; i++) {
            if (!fitted[i]) {
                return;
            }
        }
        double extra = needed - sum(sizes, start, count);
        if (extra > 0) {
            for (int i = start; i < start + count; i++) {
                sizes[i] += extra / count;
            }
        }
    }

    private static void distribute(double[] sizes, boolean[] fitted, double[] weights, double available) {
        double remaining = Math.max(0, available - Arrays.stream(sizes).sum());
        double total = 0;
        for (int i = 0; i < sizes.length; i++) {
            if (!fitted[i]) {
                total += weights[i];
            }
        }
        for (int i = 0; i < sizes.length; i++) {
            if (!fitted[i]) {
                sizes[i] = remaining * weights[i] / total;
            }
        }
    }

    public static class HPagePartExtInfo {
        NTxInt2 colRow;
        double width;
        double height;
        NTxNode node;
        NTxSizeRequirements sizeRequirements;
        int colspan;
        int rowspan;
        double colweight;
        double rowweight;
        int index;
        int cellFit;
        boolean fitColumn;
        boolean fitRow;
        /** In-slot alignment from `at`, in percent, or null when the child has none. */
        Double alignX;
        Double alignY;
        NTxRendererContext ctx;

        NTxBounds2D bounds;
    }

    public static class WeightInfo {
        double[] colsWeight;
        double[] colStart;
        double[] rowsWeight;
        double[] rowStart;

        public double width(int colIndex, int colspan) {
            double width = 0;
            for (int i = 0; i < colspan; i++) {
                width += colsWeight[colIndex + i];
            }
            return width;
        }

        public double height(int rowIndex, int rowspan) {
            double height = 0;
            for (int i = 0; i < rowspan; i++) {
                height += rowsWeight[rowIndex + i];
            }
            return height;
        }
    }

    private static double[] revalidateWeights(int cols, double[] colsWeight) {
        double[] colsWeight2 = new double[cols];

        double cwSum = 0;
        int validColumns = 0;
        for (int i = 0; i < colsWeight2.length; i++) {
            int ii = colsWeight.length == 0 ? 0 : i % colsWeight.length;
            if (ii < colsWeight.length) {
                if (colsWeight[ii] > 0 && Double.isFinite(colsWeight[ii])) {
                    colsWeight2[i] = colsWeight[ii];
                    cwSum += colsWeight2[i];
                    validColumns++;
                }
            }
        }
        if (validColumns < colsWeight2.length) {
            double r = validColumns == 0 ? (100 / colsWeight2.length) : cwSum / validColumns;
            cwSum = 0;
            for (int i = 0; i < colsWeight2.length; i++) {
                if (colsWeight2[i] == 0) {
                    colsWeight2[i] = r;
                }
                cwSum += colsWeight2[i];
            }
        }
        if (cwSum > 0) {
            for (int i = 0; i < colsWeight2.length; i++) {
                colsWeight2[i] = colsWeight2[i] * 100 / cwSum;
            }
        }
        return colsWeight2;
    }


    private void drawGrid(NTxNode p, NTxGridRendererHelper.ComputePositionsResult r, NTxRendererContext ctx) {
        if (ctx.isDry()) {
            return;
        }
        NTxGraphics g = ctx.graphics();
        if (ctx.requireDrawGrid()) {
            if (ctx.applyGridColor(true)) {
                // inner lines sit in the middle of a gap (on the track boundary when there is none)
                for (int i = 0; i < r.columnWeights.length; i++) {
                    double x = r.columWeightsStack[i] / 100 * r.baseW + r.xOffset + i * r.gapX - (i > 0 ? r.gapX / 2 : 0);
                    if (r.mirrored) {
                        x = 2 * r.xOffset + r.childrenWidth - x;
                    }
                    g.drawLine((int) x, (int) r.yOffset, (int) x, (int) (r.yOffset + r.childrenHeight));
                }
                g.drawLine(
                        (int) (r.childrenWidth + r.xOffset),
                        (int) r.yOffset,
                        (int) (r.childrenWidth + r.xOffset),
                        (int) (r.yOffset + r.childrenHeight)
                );
                for (int i = 0; i < r.rowWeights.length; i++) {
                    double y = r.rowWeightsStack[i] / 100 * r.baseH + r.yOffset + i * r.gapY - (i > 0 ? r.gapY / 2 : 0);
                    g.drawLine((int) r.xOffset, (int) y, (int) (r.xOffset + r.childrenWidth), (int) y);
                }
                g.drawLine(
                        (int) r.xOffset,
                        (int) (r.childrenHeight + r.yOffset),
                        (int) (r.xOffset + r.childrenWidth),
                        (int) (r.childrenHeight + r.yOffset)
                );
            }
        }
    }


    private double[] revalidateWeightStart(double[] colsWeight) {
        double[] colsWeight2 = new double[colsWeight.length];
        for (int i = 0; i < colsWeight.length; i++) {
            if (i == 0) {
                colsWeight2[i] = 0;
            } else {
                colsWeight2[i] = colsWeight[i - 1] + colsWeight2[i - 1];
            }
        }
        return colsWeight2;
    }


}
