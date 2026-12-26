package net.thevpc.ntexup.api.document.style;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NOptional;
import net.thevpc.nuts.util.NStringUtils;

import java.util.*;
import java.util.stream.Collectors;

public abstract class NTxStyleRuleSelectorItem {

    public abstract boolean acceptNode(NTxNode n);

    public static class AnyItem extends NTxStyleRuleSelectorItem {
        @Override
        public boolean acceptNode(NTxNode n) {
            return true;
        }

        @Override
        public boolean equals(Object o) {
            return o != null && getClass() == o.getClass();
        }

        @Override
        public int hashCode() {
            return "AnyItem".hashCode();
        }

        @Override
        public String toString() {
            return "*";
        }
    }

    public static class NoneItem extends NTxStyleRuleSelectorItem {
        @Override
        public boolean acceptNode(NTxNode n) {
            return false;
        }

        @Override
        public boolean equals(Object o) {
            return o != null && getClass() == o.getClass();
        }

        @Override
        public int hashCode() {
            return "NoneItem".hashCode();
        }

        @Override
        public String toString() {
            return "!";
        }
    }

    public static class SimpleItem extends NTxStyleRuleSelectorItem {
        private Set<String> types;
        private Set<String> names;

        public SimpleItem(Set<String> types, Set<String> names) {
            this.types = types;
            this.names = names;
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            if (!types.isEmpty() && !types.contains(n.type())) return false;
            if (!names.isEmpty() && !names.contains(n.name())) return false;
            return true;
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) return false;
            SimpleItem item = (SimpleItem) o;
            return Objects.equals(types, item.types) && Objects.equals(names, item.names);
        }

        @Override
        public int hashCode() {
            return Objects.hash(types, names);
        }

        @Override
        public String toString() {
            String nc = names.stream().map(x -> ":" + x).collect(Collectors.joining());
            if (types.isEmpty()) {
                return nc;
            } else if (types.size() == 1) {
                return types.toArray()[0].toString() + nc;
            } else {
                return types.stream().map(x -> "$" + x).collect(Collectors.joining()) + nc;
            }
        }

        public Set<String> getNames() {
            return names;
        }

        public Set<String> getTypes() {
            return types;
        }
    }

    /**
     * Class definition: {@code @name(<base>, <base>, ...)}.
     * This is a <b>definition</b>, not a matcher: {@link #acceptNode} always
     * returns false. Resolution folds the flattened definition into nodes that
     * reference the class by name (usage-site {@code @(name)} classes).
     */
    public static class ClassDefItem extends NTxStyleRuleSelectorItem {
        private final String name;
        private final List<String> bases;

        public ClassDefItem(String name, List<String> bases) {
            this.name = name == null ? "" : name;
            this.bases = bases == null ? Collections.emptyList() : Collections.unmodifiableList(new ArrayList<>(bases));
        }

        public String getName() {
            return name;
        }

        public List<String> getBases() {
            return bases;
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            return false;
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) return false;
            ClassDefItem item = (ClassDefItem) o;
            return Objects.equals(name, item.name) && Objects.equals(bases, item.bases);
        }

        @Override
        public int hashCode() {
            return Objects.hash(name, bases);
        }

        @Override
        public String toString() {
            if (bases.isEmpty()) {
                return "@" + name;
            }
            return "@" + name + "(" + String.join(", ", bases) + ")";
        }
    }

    /**
     * Class <b>usage</b>: {@code class: name} referenced inside another
     * selector, e.g. {@code table(class: important)}. Matches nodes that carry
     * the class in their style-class list. This is a pure constraint, never a
     * definition.
     */
    public static class ClassUseItem extends NTxStyleRuleSelectorItem {
        private final String name;

        public ClassUseItem(String name) {
            this.name = name == null ? "" : name;
        }

        public String getName() {
            return name;
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            for (String c : n.getEffectiveStyleClasses()) {
                if (c != null && c.equals(name)) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) return false;
            ClassUseItem item = (ClassUseItem) o;
            return Objects.equals(name, item.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash("ClassUseItem", name);
        }

        @Override
        public String toString() {
            return "class: " + name;
        }
    }

    /** Resolve class inheritance and precedence on the owner of a structural rule. */
    public abstract static class ContainerClassItem extends NTxStyleRuleSelectorItem {
        private final String name;

        protected ContainerClassItem(String name) {
            this.name = name == null ? "" : name;
        }

        public String getName() {
            return name;
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            return precedence(n) != null;
        }

        public int[] precedence(NTxNode n) {
            NTxNode table = owner(n);
            if (table == null) {
                return null;
            }
            String[] actualClasses = table.getEffectiveStyleClasses();
            int bestOrder = -1;
            int bestDepth = Integer.MAX_VALUE;
            for (int order = 0; order < actualClasses.length; order++) {
                int depth = inheritanceDepth(table, actualClasses[order], name, new HashSet<>());
                if (depth >= 0 && (order > bestOrder
                        || (order == bestOrder && depth < bestDepth))) {
                    bestOrder = order;
                    bestDepth = depth;
                }
            }
            return bestOrder < 0 ? null : new int[]{bestOrder, bestDepth};
        }

        private static int inheritanceDepth(NTxNode table, String actual, String expected, Set<String> visiting) {
            if (Objects.equals(actual, expected)) {
                return 0;
            }
            if (!visiting.add(actual)) {
                return -1;
            }
            try {
                NTxStyleRuleSelectorItem.ClassDefItem def = findClassDef(table, actual);
                if (def != null) {
                    int bestDepth = Integer.MAX_VALUE;
                    for (String base : def.getBases()) {
                        int depth = inheritanceDepth(table, base, expected, visiting);
                        if (depth >= 0) {
                            bestDepth = Math.min(bestDepth, depth + 1);
                        }
                    }
                    if (bestDepth != Integer.MAX_VALUE) {
                        return bestDepth;
                    }
                }
                return -1;
            } finally {
                visiting.remove(actual);
            }
        }

        private static NTxStyleRuleSelectorItem.ClassDefItem findClassDef(NTxNode from, String name) {
            NTxNode current = from;
            while (current != null) {
                NTxStyleRule[] rules = current.rules();
                for (int i = rules.length - 1; i >= 0; i--) {
                    NTxStyleRuleSelector selector = rules[i].selector();
                    if (selector instanceof DefaultNTxNodeSelector) {
                        NTxStyleRuleSelectorItem.ClassDefItem def = ((DefaultNTxNodeSelector) selector).getClassDef(name);
                        if (def != null) {
                            return def;
                        }
                    }
                }
                current = NTxUtils.firstNodeUp(current.parent());
            }
            return null;
        }

        protected abstract NTxNode owner(NTxNode node);

        @Override
        public boolean equals(Object o) {
            return o != null && getClass() == o.getClass() && Objects.equals(name, ((ContainerClassItem) o).name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(getClass(), name);
        }
    }

    public static class TableClassItem extends ContainerClassItem {
        public TableClassItem(String name) {
            super(name);
        }

        @Override
        protected NTxNode owner(NTxNode from) {
            NTxNode current = from;
            while (current != null) {
                if (NTxNodeType.TABLE.equals(current.type())) {
                    return current;
                }
                current = NTxUtils.firstNodeUp(current.parent());
            }
            return null;
        }

        @Override
        public String toString() {
            return "table(@" + getName() + ")";
        }
    }

    public static final class GridClassItem extends ContainerClassItem {
        public GridClassItem(String name) {
            super(name);
        }

        @Override
        protected NTxNode owner(NTxNode node) {
            return NTxUtils.firstNodeUp(node.parent());
        }

        @Override
        public String toString() {
            return "grid(@" + getName() + ")";
        }
    }

    /**
     * Structural selector on table rows: {@code table-row(row: n)} (nth data
     * row, 1-based over the body), {@code table-row(row: header|even|odd)} or
     * bare {@code table-row}. Matches the nearest enclosing {@code table-row}
     * (the row itself or any node rendered inside it). This is what lets cell
     * content inherit the row-level styles (e.g. {@code table-header} foreground
     * color flowing into the text of every header cell).
     */
    public static class TableRowItem extends NTxStyleRuleSelectorItem {
        private final String kind;  // header | even | odd | null
        private final Integer row;  // 1-based data (body) row, null when kind-based
        private final CellIndex index;  // last, first or periodic body rows, null otherwise

        public TableRowItem(String kind, Integer row) {
            this(kind, row, null);
        }

        public TableRowItem(String kind, Integer row, CellIndex index) {
            this.kind = kind == null ? null : kind.trim();
            this.row = row;
            this.index = index;
        }

        public CellIndex getIndex() {
            return index;
        }

        public String getKind() {
            return kind;
        }

        public Integer getRow() {
            return row;
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            NTxNode ctx = firstNodeUpOfType(n, NTxNodeType.TABLE_ROW);
            if (ctx == null) {
                return false;
            }
            String section = NTxStringProp.of(ctx, NTxPropName.SECTION).orElse("");
            int sectionRow = NTxIntProp.of(ctx, NTxPropName.SECTION_ROW).orElse(-1);
            if (row != null) {
                return "body".equals(section) && sectionRow == row;
            }
            if (index != null) {
                return "body".equals(section)
                        && index.matches(NTxIntProp.of(ctx, NTxPropName.BODY_ROW).orElse(-1),
                        NTxIntProp.of(ctx, NTxPropName.SECTION_ROWS).orElse(0));
            }
            if (kind == null || kind.isEmpty()) {
                return true;
            }
            int bodyRow = NTxIntProp.of(ctx, NTxPropName.BODY_ROW).orElse(-1);
            switch (kind) {
                case "header": {
                    return "header".equals(section);
                }
                case "even": {
                    return "body".equals(section) && bodyRow > 0 && (bodyRow % 2) == 0;
                }
                case "odd": {
                    return "body".equals(section) && bodyRow > 0 && (bodyRow % 2) == 1;
                }
            }
            return false;
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) return false;
            TableRowItem item = (TableRowItem) o;
            return Objects.equals(kind, item.kind) && Objects.equals(row, item.row)
                    && Objects.equals(index, item.index);
        }

        @Override
        public int hashCode() {
            return Objects.hash("TableRowItem", kind, row, index);
        }

        @Override
        public String toString() {
            if (row != null) {
                return "table-row(row: " + row + ")";
            }
            if (index != null) {
                return "table-row(row: " + index + ")";
            }
            return kind == null || kind.isEmpty() ? "table-row" : "table-row(" + kind + ")";
        }
    }

    /**
     * A position along one axis, 1-based: an exact number ({@code 3}, {@code first}), the final
     * position ({@code last}), an alternating band ({@code odd}, {@code even}) or a periodic
     * expression {@code an+b} ({@code 3n} is 3, 6, 9 ...; {@code 3n+1} is 1, 4, 7 ...; {@code n+2} is 2, 3, 4 ...).
     * A missing axis matches all positions.
     */
    public record CellIndex(Integer number, String parity, int step, int offset) {
        public CellIndex {
            boolean exact = number != null && number > 0 && parity == null && step == 0;
            boolean band = number == null && step == 0
                    && ("odd".equals(parity) || "even".equals(parity) || "last".equals(parity));
            boolean periodic = number == null && parity == null && step >= 1 && offset >= 0;
            if (!exact && !band && !periodic) {
                throw new IllegalArgumentException("Expected a positive index, first, last, odd, even or an+b");
            }
        }

        public CellIndex(Integer number, String parity) {
            this(number, parity, 0, 0);
        }

        static CellIndex exact(Integer number) {
            return number == null ? null : new CellIndex(number, null, 0, 0);
        }

        public static CellIndex parse(String value) {
            if (value == null) {
                return null;
            }
            String v = value.trim().toLowerCase(Locale.ROOT).replace(" ", "");
            switch (v) {
                case "odd":
                case "even":
                case "last":
                    return new CellIndex(null, v, 0, 0);
                case "first":
                    return exact(1);
            }
            java.util.regex.Matcher m = PERIODIC.matcher(v);
            if (m.matches()) {
                int step = m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1));
                int offset = m.group(2) == null ? 0 : Integer.parseInt(m.group(2));
                return step >= 1 ? new CellIndex(null, null, step, offset) : null;
            }
            try {
                int index = Integer.parseInt(v);
                return index > 0 ? exact(index) : null;
            } catch (NumberFormatException ex) {
                return null;
            }
        }

        private static final java.util.regex.Pattern PERIODIC =
                java.util.regex.Pattern.compile("(\\d*)n(?:\\+(\\d+))?");

        /** True for {@code first}/numbers: the selector names one position, so it ranks as exact. */
        public boolean isExact() {
            return number != null;
        }

        /**
         * @param index 1-based position of the cell anchor
         * @param total number of positions on the axis, or 0 when unknown ({@code last} then never matches)
         */
        public boolean matches(int index, int total) {
            if (index < 1) {
                return false;
            }
            if (number != null) {
                return number == index;
            }
            if (step > 0) {
                int d = index - offset;
                return d >= 0 && d % step == 0;
            }
            switch (parity) {
                case "odd":
                    return index % 2 == 1;
                case "even":
                    return index % 2 == 0;
                default:
                    return total > 0 && index == total;
            }
        }

        @Override
        public String toString() {
            if (number != null) {
                return number.toString();
            }
            if (step > 0) {
                return (step == 1 ? "" : String.valueOf(step)) + "n" + (offset > 0 ? "+" + offset : "");
            }
            return parity;
        }
    }

    public static CellItem cellSelector(boolean grid, CellIndex row, CellIndex col) {
        return grid ? new GridCellItem(row, col) : new TableCellItem(row, col);
    }

    public abstract static class CellItem extends NTxStyleRuleSelectorItem {
        protected final CellIndex row;
        protected final CellIndex col;

        protected CellItem(CellIndex row, CellIndex col) {
            this.row = row;
            this.col = col;
        }

        public Integer getRow() {
            return row == null ? null : row.number();
        }

        public Integer getCol() {
            return col == null ? null : col.number();
        }

        public int axisCount() {
            return (row == null ? 0 : 1) + (col == null ? 0 : 1);
        }

        public int exactCount() {
            return (getRow() == null ? 0 : 1) + (getCol() == null ? 0 : 1);
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) return false;
            CellItem item = (CellItem) o;
            return Objects.equals(row, item.row) && Objects.equals(col, item.col);
        }

        @Override
        public int hashCode() {
            return Objects.hash(getClass(), row, col);
        }

        protected abstract String selectorName();

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder(selectorName()).append('(');
            boolean first = true;
            if (row != null) {
                sb.append("row: ").append(row);
                first = false;
            }
            if (col != null) {
                if (!first) {
                    sb.append(", ");
                }
                sb.append("col: ").append(col);
            }
            sb.append(')');
            return sb.toString();
        }
    }

    /** Coordinates refer to the 1-based anchor of the immediate layout child. */
    public static final class GridCellItem extends CellItem {
        private record Position(int row, int col, int rows, int cols) {}

        private static final String POSITION = GridCellItem.class.getName();

        public GridCellItem(Integer row, Integer col) {
            this(CellIndex.exact(row), CellIndex.exact(col));
        }

        private GridCellItem(CellIndex row, CellIndex col) {
            super(row, col);
        }

        public static void locate(NTxNode child, int row, int col) {
            locate(child, row, col, 0, 0);
        }

        /** {@code rows} and {@code cols} are the grid extent; they let {@code last} resolve. */
        public static void locate(NTxNode child, int row, int col, int rows, int cols) {
            Position position = new Position(row, col, rows, cols);
            if (!position.equals(child.getRenderCache(POSITION).orNull())) {
                child.setRenderCache(POSITION, position);
                // Span and layout lookups may already have evaluated the cascade.
                child.onStyleRuleMutation();
            }
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            Object current = n.getRenderCache(POSITION).orNull();
            return current instanceof Position cell
                    && (row == null || row.matches(cell.row(), cell.rows()))
                    && (col == null || col.matches(cell.col(), cell.cols()));
        }

        @Override
        protected String selectorName() {
            return "grid-cell";
        }
    }

    /**
     * Structural selector on table cells: {@code table-cell(row: r, col: c)}.
     * Either coordinate may be omitted (matches any row/column index).
     * {@code row:} is 1-based over the <b>body</b> (data) rows only — so
     * cell 1,1 is the first data cell and header/footer rows are never
     * counted. When any coordinate is given the selector restricts to data
     * (body) cells; header/footer cells are addressed with
     * {@code table-header(row: n, col: m)} / {@code table-footer(row: n, col: m)}
     * instead. Matches the nearest enclosing {@code table-cell} (the cell
     * itself or any node rendered inside it) so cell styles cascade into the
     * cell content.
     */
    public static class TableCellItem extends CellItem {
        public TableCellItem(Integer row, Integer col) {
            this(CellIndex.exact(row), CellIndex.exact(col));
        }

        private TableCellItem(CellIndex row, CellIndex col) {
            super(row, col);
        }

        @Override
        protected String selectorName() {
            return "table-cell";
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            NTxNode ctx = firstNodeUpOfType(n, NTxNodeType.TABLE_CELL);
            if (ctx == null) {
                return false;
            }
            if (row != null || col != null) {
                // coordinate-constrained table-cell targets the body (data) only
                if (!"body".equals(NTxStringProp.of(ctx, NTxPropName.SECTION).orElse(""))) {
                    return false;
                }
            }
            return (row == null || row.matches(NTxIntProp.of(ctx, NTxPropName.SECTION_ROW).orElse(-1),
                    NTxIntProp.of(ctx, NTxPropName.SECTION_ROWS).orElse(0)))
                    && (col == null || col.matches(NTxIntProp.of(ctx, NTxPropName.COL_INDEX).orElse(-1),
                    NTxIntProp.of(ctx, NTxPropName.COL_COUNT).orElse(0)));
        }

    }

    /**
     * Structural selector on header rows/cells: {@code table-header},
     * {@code table-header(row: n)}, {@code table-header(col: m)} or
     * {@code table-header(row: n, col: m)}. {@code row:} counts header rows
     * only (1-based within the header section); {@code col:} counts columns.
     * Without a {@code col:} it matches the nearest enclosing
     * {@code table-row} (the header row itself or any node rendered inside
     * it), so row-level styles/weights flow into the header cells. With a
     * {@code col:} it matches the nearest enclosing {@code table-cell}, which
     * is how a header cell gets its own weight (e.g.
     * {@code table-header(row: 1, col: 3): { column-weight: 2 }}).
     */
    public static class TableHeaderItem extends NTxStyleRuleSelectorItem {
        private final CellIndex row;  // 1-based within the header section
        private final CellIndex col;  // 1-based column index

        public TableHeaderItem(Integer row, Integer col) {
            this(CellIndex.exact(row), CellIndex.exact(col));
        }

        public TableHeaderItem(CellIndex row, CellIndex col) {
            this.row = row;
            this.col = col;
        }

        public boolean hasRow() {
            return row != null;
        }

        public boolean hasCol() {
            return col != null;
        }

        public Integer getRow() {
            return row == null ? null : row.number();
        }

        public Integer getCol() {
            return col == null ? null : col.number();
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            if (col != null) {
                NTxNode ctx = firstNodeUpOfType(n, NTxNodeType.TABLE_CELL);
                if (ctx == null) {
                    return false;
                }
                if (!"header".equals(NTxStringProp.of(ctx, NTxPropName.SECTION).orElse(""))) {
                    return false;
                }
                if (row != null && !row.matches(NTxIntProp.of(ctx, NTxPropName.SECTION_ROW).orElse(-1),
                        NTxIntProp.of(ctx, NTxPropName.SECTION_ROWS).orElse(0))) {
                    return false;
                }
                return col.matches(NTxIntProp.of(ctx, NTxPropName.COL_INDEX).orElse(-1),
                        NTxIntProp.of(ctx, NTxPropName.COL_COUNT).orElse(0));
            }
            NTxNode ctx = firstNodeUpOfType(n, NTxNodeType.TABLE_ROW);
            if (ctx == null) {
                return false;
            }
            if (!"header".equals(NTxStringProp.of(ctx, NTxPropName.SECTION).orElse(""))) {
                return false;
            }
            return row == null || row.matches(NTxIntProp.of(ctx, NTxPropName.SECTION_ROW).orElse(-1),
                    NTxIntProp.of(ctx, NTxPropName.SECTION_ROWS).orElse(0));
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) return false;
            TableHeaderItem item = (TableHeaderItem) o;
            return Objects.equals(row, item.row) && Objects.equals(col, item.col);
        }

        @Override
        public int hashCode() {
            return Objects.hash("TableHeaderItem", row, col);
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder("table-header(");
            String inner = rowColInner(row, col);
            sb.append(inner).append(')');
            return inner.isEmpty() ? "table-header" : sb.toString();
        }
    }

    /**
     * Structural selector on footer rows/cells: {@code table-footer},
     * {@code table-footer(row: n)}, {@code table-footer(col: m)} or
     * {@code table-footer(row: n, col: m)}, mirroring {@code table-header}
     * for the footer section.
     */
    public static class TableFooterItem extends NTxStyleRuleSelectorItem {
        private final CellIndex row;  // 1-based within the footer section
        private final CellIndex col;  // 1-based column index

        public TableFooterItem(Integer row, Integer col) {
            this(CellIndex.exact(row), CellIndex.exact(col));
        }

        public TableFooterItem(CellIndex row, CellIndex col) {
            this.row = row;
            this.col = col;
        }

        public boolean hasRow() {
            return row != null;
        }

        public boolean hasCol() {
            return col != null;
        }

        public Integer getRow() {
            return row == null ? null : row.number();
        }

        public Integer getCol() {
            return col == null ? null : col.number();
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            if (col != null) {
                NTxNode ctx = firstNodeUpOfType(n, NTxNodeType.TABLE_CELL);
                if (ctx == null) {
                    return false;
                }
                if (!"footer".equals(NTxStringProp.of(ctx, NTxPropName.SECTION).orElse(""))) {
                    return false;
                }
                if (row != null && !row.matches(NTxIntProp.of(ctx, NTxPropName.SECTION_ROW).orElse(-1),
                        NTxIntProp.of(ctx, NTxPropName.SECTION_ROWS).orElse(0))) {
                    return false;
                }
                return col.matches(NTxIntProp.of(ctx, NTxPropName.COL_INDEX).orElse(-1),
                        NTxIntProp.of(ctx, NTxPropName.COL_COUNT).orElse(0));
            }
            NTxNode ctx = firstNodeUpOfType(n, NTxNodeType.TABLE_ROW);
            if (ctx == null) {
                return false;
            }
            if (!"footer".equals(NTxStringProp.of(ctx, NTxPropName.SECTION).orElse(""))) {
                return false;
            }
            return row == null || row.matches(NTxIntProp.of(ctx, NTxPropName.SECTION_ROW).orElse(-1),
                    NTxIntProp.of(ctx, NTxPropName.SECTION_ROWS).orElse(0));
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) return false;
            TableFooterItem item = (TableFooterItem) o;
            return Objects.equals(row, item.row) && Objects.equals(col, item.col);
        }

        @Override
        public int hashCode() {
            return Objects.hash("TableFooterItem", row, col);
        }

        @Override
        public String toString() {
            StringBuilder sb = new StringBuilder("table-footer(");
            String inner = rowColInner(row, col);
            sb.append(inner).append(')');
            return inner.isEmpty() ? "table-footer" : sb.toString();
        }
    }

    private static String rowColInner(CellIndex row, CellIndex col) {
        StringBuilder sb = new StringBuilder();
        boolean first = true;
        if (row != null) {
            sb.append("row: ").append(row);
            first = false;
        }
        if (col != null) {
            if (!first) {
                sb.append(", ");
            }
            sb.append("col: ").append(col);
        }
        return sb.toString();
    }

    /**
     * Structural selector on table columns: {@code table-column(n)}, 1-based.
     * Matches nodes whose nearest enclosing {@code table-cell} has column
     * index n (the cell itself, or any node rendered inside it).
     */
    public static class TableColumnItem extends NTxStyleRuleSelectorItem {
        private final int col;

        public TableColumnItem(int col) {
            this.col = col;
        }

        public int getCol() {
            return col;
        }

        @Override
        public boolean acceptNode(NTxNode n) {
            NTxNode ctx = firstNodeUpOfType(n, NTxNodeType.TABLE_CELL);
            return ctx != null && col == NTxIntProp.of(ctx, NTxPropName.COL_INDEX).orElse(-1);
        }

        @Override
        public boolean equals(Object o) {
            if (o == null || getClass() != o.getClass()) return false;
            TableColumnItem item = (TableColumnItem) o;
            return col == item.col;
        }

        @Override
        public int hashCode() {
            return Objects.hash("TableColumnItem", col);
        }

        @Override
        public String toString() {
            return "table-column(" + col + ")";
        }
    }

    public static NTxStyleRuleSelectorItem of(String[] types, String[] names) {
        Set<String> stypes = types == null ? Collections.emptySet() : Arrays.stream(types).map(x -> NStringUtils.strip(x)).filter(x -> x.length() > 0).collect(Collectors.toSet());
        Set<String> snames = names == null ? Collections.emptySet() : Arrays.stream(names).map(x -> NStringUtils.strip(x)).filter(x -> x.length() > 0).collect(Collectors.toSet());
        if (stypes.isEmpty() && snames.isEmpty()) {
            return DefaultNTxNodeSelector.ANY_ITEM;
        }
        return new SimpleItem(stypes, snames);
    }

    /**
     * Returns the nearest node up the tree (starting at {@code n} itself)
     * whose type equals {@code targetType}, or {@code null} when the node is
     * outside any table structure. The search stops at a {@code table}
     * boundary, which makes nested tables shadow their ancestors: content of a
     * table living inside a cell of another table only ever sees the innermost
     * table's row/cell context.
     */
    private static NTxNode firstNodeUpOfType(NTxNode n, String targetType) {
        NTxNode cur = n;
        while (cur != null) {
            if (NTxNodeType.TABLE.equals(cur.type())) {
                return null;
            }
            if (targetType.equals(cur.type())) {
                return cur;
            }
            cur = NTxUtils.firstNodeUp(cur.parent());
        }
        return null;
    }

    public static NTxStyleRuleSelectorItem ofClassDef(String name, List<String> bases) {
        return new ClassDefItem(name, bases);
    }

    public static NTxStyleRuleSelectorItem ofClassUse(String name) {
        return new ClassUseItem(name);
    }

    public static NTxStyleRuleSelectorItem ofTableClassUse(String name) {
        return new TableClassItem(name);
    }

    public static NTxStyleRuleSelectorItem ofTableRow(String kind) {
        return new TableRowItem(kind, null);
    }

    public static NTxStyleRuleSelectorItem ofTableRow(String kind, Integer row) {
        return new TableRowItem(kind, row);
    }

    public static NTxStyleRuleSelectorItem ofTableRowIndex(CellIndex index) {
        return new TableRowItem(null, null, index);
    }

    public static NTxStyleRuleSelectorItem ofTableCell(Integer row, Integer col) {
        return new TableCellItem(row, col);
    }

    public static NTxStyleRuleSelectorItem ofTableHeaderIndex(CellIndex row, CellIndex col) {
        return new TableHeaderItem(row, col);
    }

    public static NTxStyleRuleSelectorItem ofTableFooterIndex(CellIndex row, CellIndex col) {
        return new TableFooterItem(row, col);
    }

    public static NTxStyleRuleSelectorItem ofTableHeader(Integer row, Integer col) {
        return new TableHeaderItem(row, col);
    }

    public static NTxStyleRuleSelectorItem ofTableFooter(Integer row, Integer col) {
        return new TableFooterItem(row, col);
    }

    public static NTxStyleRuleSelectorItem ofTableColumn(int col) {
        return new TableColumnItem(col);
    }

    public static NOptional<NTxStyleRuleSelectorItem> of(String item, NTxLogger log) {
        item = NStringUtils.strip(item);
        if (item.isEmpty() || item.equals("*") || item.equals("all")) {
            return NOptional.of(DefaultNTxNodeSelector.ANY_ITEM);
        }
        if (item.equals("!")) {
            return NOptional.of(DefaultNTxNodeSelector.NONE_ITEM);
        }

        // Legacy '.name' class selectors are rejected outright by design.
        if (item.charAt(0) == '.') {
            return rejectLegacyDotSelector(item, log);
        }
        if (item.startsWith("class-")) {
            return rejectLegacyClassSelector(item, log);
        }
        if (item.startsWith("class:")) {
            String name = NStringUtils.strip(item.substring("class:".length()));
            return name.isEmpty() ? _err(log, "invalid class usage selector '%s'", item)
                    : NOptional.of(ofClassUse(name));
        }
        if (item.charAt(0) == '@') {
            return parseAnnotatedClassDef(item, log);
        }

        if (isSpecialSelectorPrefix(item)) {
            return parseSpecialSelector(item, log);
        }

        Set<String> types = new HashSet<>();
        Set<String> names = new TreeSet<>();

        // We use a regex-free scan for maximum performance (Skippy style)
        int length = item.length();
        int start = 0;

        char firstChar = item.charAt(0);
        if (firstChar != ':' && firstChar != '$') {
            int end = findNextDelimiter(item, 1);
            types.add(item.substring(0, end));
            start = end;
        }
        // 2. Parse the rest (Names)
        while (start < length) {
            char prefix = item.charAt(start);
            int end = findNextDelimiter(item, start + 1);
            String value = item.substring(start + 1, end);

            if (prefix == '.') {
                return rejectLegacyDotSelector(item, log);
            }
            if (!value.isEmpty()) {
                if (prefix == ':') {
                    names.add(value);
                } else if (prefix == '$') {
                    types.add(value);
                }
            }
            start = end;
        }
        if (types.isEmpty() && names.isEmpty()) {
            return NOptional.of(DefaultNTxNodeSelector.ANY_ITEM);
        }
        return NOptional.of(new SimpleItem(types, names));
    }

    private static NOptional<NTxStyleRuleSelectorItem> rejectLegacyDotSelector(String item, NTxLogger log) {
        if (log != null) {
            int dot = item.indexOf('.');
            String name = dot >= 0 ? item.substring(dot + 1) : item;
            log.log(NMsg.ofC("invalid style rule selector '%s': legacy class selector '.%s' is no longer supported; declare @%s in a styles{} block and use @(%s) at the usage site", item, name, name, name));
        }
        return NOptional.ofEmpty(NMsg.ofC("invalid style rule selector '%s'", item));
    }

    private static NOptional<NTxStyleRuleSelectorItem> rejectLegacyClassSelector(String item, NTxLogger log) {
        if (log != null) {
            String name = item.substring("class-".length());
            log.log(NMsg.ofC("invalid style rule selector '%s': class- definitions are no longer supported; declare @%s in a styles{} block and use @(%s) or class: %s at the usage site", item, name, name, name));
        }
        return NOptional.ofEmpty(NMsg.ofC("invalid style rule selector '%s'", item));
    }

    private static NOptional<NTxStyleRuleSelectorItem> parseAnnotatedClassDef(String item, NTxLogger log) {
        String rest = item.substring(1);
        int open = rest.indexOf('(');
        String name;
        List<String> bases = Collections.emptyList();
        if (open >= 0) {
            if (!rest.endsWith(")")) {
                return _err(log, "invalid class definition '%s'", item);
            }
            name = NStringUtils.strip(rest.substring(0, open));
            bases = new ArrayList<>();
            for (String base : rest.substring(open + 1, rest.length() - 1).split(",")) {
                String value = NStringUtils.strip(base);
                if (!value.isEmpty()) {
                    bases.add(value);
                }
            }
        } else {
            name = NStringUtils.strip(rest);
        }
        if (name.isEmpty()) {
            return _err(log, "invalid class definition '%s'", item);
        }
        return NOptional.of(ofClassDef(name, bases));
    }

    private static boolean isSpecialSelectorPrefix(String item) {
        return item.startsWith("grid(@") || item.startsWith("grid-cell(") || item.equals("grid-cell")
                || item.startsWith("table(@")
                || item.startsWith("table-header")
                || item.startsWith("table-footer")
                || item.startsWith("table-row")
                || item.startsWith("table-column")
                || item.startsWith("table-cell");
    }

    private static void _warn(NTxLogger log, String msg, Object... args) {
        if (log != null) {
            log.log(NMsg.ofC(msg, args));
        }
    }

    private static NOptional<NTxStyleRuleSelectorItem> parseSpecialSelector(String item, NTxLogger log) {
        if (item.startsWith("grid(@") && item.endsWith(")")) {
            String name = NStringUtils.strip(item.substring("grid(@".length(), item.length() - 1));
            return name.isEmpty() ? _err(log, "invalid grid class selector '%s'", item) : NOptional.of(new GridClassItem(name));
        }
        if (item.startsWith("table(@") && item.endsWith(")")) {
            String name = NStringUtils.strip(item.substring("table(@".length(), item.length() - 1));
            return name.isEmpty() ? _err(log, "invalid table class selector '%s'", item) : NOptional.of(ofTableClassUse(name));
        }
        if (item.startsWith("table-header")) {
            String rest = item.substring("table-header".length());
            if (rest.isEmpty()) {
                return NOptional.of(ofTableHeader(null, null));
            }
            if (rest.startsWith("(") && rest.endsWith(")")) {
                Integer[] rc = parseRowCol(rest, item, log);
                if (rc == null) {
                    return NOptional.ofEmpty(NMsg.ofC("invalid table-header selector '%s'", item));
                }
                return NOptional.of(ofTableHeader(rc[0], rc[1]));
            }
            return _err(log, "invalid table-header selector '%s', expected table-header(row: n[, col: m])", item);
        }
        if (item.startsWith("table-footer")) {
            String rest = item.substring("table-footer".length());
            if (rest.isEmpty()) {
                return NOptional.of(ofTableFooter(null, null));
            }
            if (rest.startsWith("(") && rest.endsWith(")")) {
                Integer[] rc = parseRowCol(rest, item, log);
                if (rc == null) {
                    return NOptional.ofEmpty(NMsg.ofC("invalid table-footer selector '%s'", item));
                }
                return NOptional.of(ofTableFooter(rc[0], rc[1]));
            }
            return _err(log, "invalid table-footer selector '%s', expected table-footer(row: n[, col: m])", item);
        }
        if (item.startsWith("table-row")) {
            String rest = item.substring("table-row".length());
            if (rest.isEmpty()) {
                return NOptional.of(ofTableRow(null, null));
            }
            if (rest.startsWith("(") && rest.endsWith(")")) {
                String inner = NStringUtils.strip(rest.substring(1, rest.length() - 1));
                int ci = inner.indexOf(':');
                if (ci > 0 && !inner.contains(",")) {
                    String k = NStringUtils.strip(inner.substring(0, ci));
                    String v = NStringUtils.strip(inner.substring(ci + 1));
                    if (k.equalsIgnoreCase("row") || k.equalsIgnoreCase("r")) {
                        if (v.isEmpty() || v.matches("header|even|odd")) {
                            return NOptional.of(ofTableRow(v.isEmpty() ? null : v, null));
                        }
                        try {
                            int bodyRow = Integer.parseInt(v);
                            if (bodyRow > 0) {
                                return NOptional.of(ofTableRow(null, bodyRow));
                            }
                        } catch (NumberFormatException e) {
                            // fallthrough
                        }
                    }
                    return _err(log, "invalid table-row selector '%s', expected table-row(row: header|even|odd) or table-row(row: n) with n a 1-based data-row index", item);
                }
                // legacy positional form, kept as a best-effort migration
                _warn(log, "table-row(%s): positional form is deprecated; use table-row(row: %s)%s",
                        inner, inner.isEmpty() ? "header" : inner, inner.equals("header") ? " or table-header" : "");
                if (inner.isEmpty() || inner.matches("header|even|odd")) {
                    return NOptional.of(ofTableRow(inner.isEmpty() ? null : inner, null));
                }
            }
            return _err(log, "invalid table-row selector '%s', expected header, even, odd or a 1-based data-row index", item);
        }
        if (item.startsWith("table-column")) {
            String rest = item.substring("table-column".length());
            if (rest.startsWith("(") && rest.endsWith(")")) {
                String inner = NStringUtils.strip(rest.substring(1, rest.length() - 1));
                int ci = inner.indexOf(':');
                if (ci > 0 && !inner.contains(",")) {
                    String k = NStringUtils.strip(inner.substring(0, ci));
                    String v = NStringUtils.strip(inner.substring(ci + 1));
                    if (k.equalsIgnoreCase("col") || k.equalsIgnoreCase("c")) {
                        try {
                            return NOptional.of(ofTableColumn(Integer.parseInt(v)));
                        } catch (NumberFormatException e) {
                            // fallthrough
                        }
                    }
                    return _err(log, "invalid table-column selector '%s', expected table-column(col: n)", item);
                }
                // legacy positional form, kept as a best-effort migration
                _warn(log, "table-column(%s): positional form is deprecated; use table-column(col: %s)", inner, inner);
                try {
                    return NOptional.of(ofTableColumn(Integer.parseInt(inner)));
                } catch (NumberFormatException e) {
                    // fallthrough
                }
            }
            return _err(log, "invalid table-column selector '%s', expected a 1-based column index", item);
        }
        if (item.startsWith("table-cell") || item.startsWith("grid-cell")) {
            boolean grid = item.startsWith("grid-cell");
            String rest = item.substring(grid ? "grid-cell".length() : "table-cell".length());
            if (rest.isEmpty()) {
                return NOptional.of(cellSelector(grid, null, null));
            }
            if (rest.startsWith("(") && rest.endsWith(")")) {
                CellIndex[] rc = parseCoordinates(rest, item, log, true);
                if (rc == null) {
                    return NOptional.ofEmpty(NMsg.ofC("invalid cell selector '%s'", item));
                }
                return NOptional.of(cellSelector(grid, rc[0], rc[1]));
            }
            return _err(log, "invalid cell selector '%s'", item);
        }
        return _err(log, "invalid special selector '%s'", item);
    }

    /**
     * Parses the {@code (row: n, col: m)} inner body shared by the
     * {@code table-cell}, {@code table-header} and {@code table-footer}
     * selector forms. Both coordinates are optional. Returns
     * {@code [row, col]} (either may be null) or {@code null} after logging
     * whenever the inner text is malformed (never-fail parsing).
     */
    private static Integer[] parseRowCol(String rest, String item, NTxLogger log) {
        CellIndex[] rc = parseCoordinates(rest, item, log, false);
        return rc == null ? null : new Integer[]{rc[0] == null ? null : rc[0].number(),
                rc[1] == null ? null : rc[1].number()};
    }

    private static CellIndex[] parseCoordinates(String rest, String item, NTxLogger log, boolean allowParity) {
        String inner = rest.substring(1, rest.length() - 1);
        CellIndex row = null;
        CellIndex col = null;
        for (String kv : inner.split(",")) {
            int ci = kv.indexOf(':');
            if (ci < 0) {
                return _errNull(log, "invalid selector '%s', expected row: and/or col: 1-based indices", item);
            }
            String k = NStringUtils.strip(kv.substring(0, ci));
            String v = NStringUtils.strip(kv.substring(ci + 1));
            CellIndex iv = CellIndex.parse(v);
            if (iv == null || (!allowParity && iv.parity() != null)) {
                return _errNull(log, "invalid coordinate in selector '%s'", item);
            }
            if (k.equalsIgnoreCase("row") || k.equalsIgnoreCase("r")) {
                row = iv;
            } else if (k.equalsIgnoreCase("col") || k.equalsIgnoreCase("c")) {
                col = iv;
            } else {
                return _errNull(log, "invalid selector '%s', expected row: and/or col: 1-based indices", item);
            }
        }
        return new CellIndex[]{row, col};
    }

    private static CellIndex[] _errNull(NTxLogger log, String msg, String item) {
        if (log != null) {
            log.log(NMsg.ofC(msg, item));
        }
        return null;
    }

    private static NOptional<NTxStyleRuleSelectorItem> _err(NTxLogger log, String msg, String item) {
        if (log != null) {
            log.log(NMsg.ofC(msg, item));
        }
        return NOptional.ofEmpty(NMsg.ofC(msg, item));
    }

    private static int findNextDelimiter(String s, int start) {
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '.' || c == ':' || c == '$') {
                return i;
            }
        }
        return s.length();
    }

    public static final class NTxStringProp {
        public static NOptional<String> of(NTxNode n, String prop) {
            return n.getPropertyValue(prop).map(x -> x.asStringValue().orNull());
        }
    }

    public static final class NTxIntProp {
        public static NOptional<Integer> of(NTxNode n, String prop) {
            return n.getPropertyValue(prop).map(x -> asIntSafe(x));
        }

        private static Integer asIntSafe(NElement x) {
            try {
                return x.asIntValue().orNull();
            } catch (Throwable t) {
                return null;
            }
        }
    }
}