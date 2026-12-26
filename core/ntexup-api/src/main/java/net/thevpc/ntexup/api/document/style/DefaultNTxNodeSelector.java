package net.thevpc.ntexup.api.document.style;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.nuts.elem.NElement;

import java.util.*;
import java.util.stream.Collectors;

public class DefaultNTxNodeSelector implements NTxStyleRuleSelector {

    public static NTxStyleRuleSelectorItem NONE_ITEM = new NTxStyleRuleSelectorItem.NoneItem();
    public static NTxStyleRuleSelectorItem ANY_ITEM = new NTxStyleRuleSelectorItem.AnyItem();
    private static DefaultNTxNodeSelector ANY = new DefaultNTxNodeSelector(new HashSet<>(Arrays.asList(ANY_ITEM)));
    private static DefaultNTxNodeSelector NONE = new DefaultNTxNodeSelector(new HashSet<>(Arrays.asList(NONE_ITEM)));
    private final Set<NTxStyleRuleSelectorItem> items = new HashSet<>();
    private final Set<String> classDefNames;

    public static DefaultNTxNodeSelector ofAny() {
        return ANY;
    }

    public static DefaultNTxNodeSelector of(NTxStyleRuleSelectorItem... items) {
        if (items == null || items.length==0) {
            // An empty selector must never match everything; it is an inert
            // (dead) selector, otherwise a leftover unresolvable item such as a
            // legacy '.name' would silently style every node in the document.
            return NONE;
        }
        if (Arrays.stream(items).anyMatch(x->Objects.equals(x,ANY_ITEM))) {
            return ANY;
        }
        boolean none=false;
        HashSet<NTxStyleRuleSelectorItem> items2 = new HashSet<>();
        for (NTxStyleRuleSelectorItem item : items) {
            if(item!=null){
                if(item.equals(ANY_ITEM)) {
                    return ANY;
                }else if(item.equals(NONE_ITEM)){
                    none=true;
                }else{
                    items2.add(item);
                }
            }
        }
        if(none){
            return NONE;
        }
        if (items2.isEmpty()) {
            // Only null/unresolvable items remained: treat the selector as dead
            // (NONE), never as everything-matching.
            return NONE;
        }
        return new DefaultNTxNodeSelector(items2);
    }


    private DefaultNTxNodeSelector(Set<NTxStyleRuleSelectorItem> items) {
        this.items.addAll(items);
        Set<String> names = new HashSet<>();
        for (NTxStyleRuleSelectorItem item : this.items) {
            if (item instanceof NTxStyleRuleSelectorItem.ClassDefItem) {
                names.add(((NTxStyleRuleSelectorItem.ClassDefItem) item).getName());
            }
        }
        this.classDefNames = Collections.unmodifiableSet(names);
    }

    /**
     * Returns the names of any class definitions ({@code @name}) held in
     * this selector.
     */
    public Set<String> getClassDefNames() {
        return classDefNames;
    }

    public DefaultNTxNodeSelector and(NTxStyleRuleSelectorItem... additional) {
        if (this == NONE || additional == null || additional.length == 0) {
            return this;
        }
        if (this == ANY) {
            return of(additional);
        }
        List<NTxStyleRuleSelectorItem> combined = new ArrayList<>(items);
        combined.addAll(Arrays.asList(additional));
        return of(combined.toArray(new NTxStyleRuleSelectorItem[0]));
    }

    /**
     * Returns the class definition item with the given name if present.
     */
    public NTxStyleRuleSelectorItem.ClassDefItem getClassDef(String name) {
        for (NTxStyleRuleSelectorItem item : items) {
            if (item instanceof NTxStyleRuleSelectorItem.ClassDefItem) {
                NTxStyleRuleSelectorItem.ClassDefItem cd = (NTxStyleRuleSelectorItem.ClassDefItem) item;
                if (Objects.equals(name, cd.getName())) {
                    return cd;
                }
            }
        }
        return null;
    }

    public NTxStyleRuleSelectorItem.ContainerClassItem getContainerClassItem() {
        for (NTxStyleRuleSelectorItem item : items) {
            if (item instanceof NTxStyleRuleSelectorItem.ContainerClassItem scoped) {
                return scoped;
            }
        }
        return null;
    }

    public NTxStyleRuleSelectorItem.TableClassItem getTableClassItem() {
        for (NTxStyleRuleSelectorItem item : items) {
            if (item instanceof NTxStyleRuleSelectorItem.TableClassItem) {
                return (NTxStyleRuleSelectorItem.TableClassItem) item;
            }
        }
        return null;
    }

    @Override
    public boolean acceptNode(NTxNode n) {
        // Conjunction: every item must accept the node. A selector such as
        // table(class: important) therefore means "a table node that also
        // carries the class important".
        for (NTxStyleRuleSelectorItem item : items) {
            if (!item.acceptNode(n)) {
                return false;
            }
        }
        return !items.isEmpty();
    }

    @Override
    public String toString() {
        return "(" + items.stream().map(x -> x.toString()).collect(Collectors.joining(", ")) + ")";
    }

    @Override
    public NElement toElement() {
        return NElement.ofTuple(
                items.stream().map(x -> {
                    if (x instanceof NTxStyleRuleSelectorItem.ClassUseItem) {
                        NTxStyleRuleSelectorItem.ClassUseItem use = (NTxStyleRuleSelectorItem.ClassUseItem) x;
                        return NElement.ofPair("class", NElement.ofNameOrString(use.getName()));
                    }
                    return NElement.ofNameOrString(x.toString());
                }).toArray(NElement[]::new)
        );
    }

    @Override
    public int compareTo(NTxStyleRuleSelector o) {
        if (o == null) return -1;
        if (!(o instanceof DefaultNTxNodeSelector)) return 1;

        DefaultNTxNodeSelector op = (DefaultNTxNodeSelector) o;

        // 1. More constraints (explicit AND terms) = more specific.
        int cThis = constraintCount();
        int cOther = op.constraintCount();
        if (cThis != cOther) {
            // smaller result = higher specificity
            return Integer.compare(cOther, cThis);
        }

        // 2. Same count: compare rank signatures from strongest to weakest term.
        List<Integer> thisRanks = sortedRanks(this.items);
        List<Integer> otherRanks = sortedRanks(op.items);
        int n = Math.min(thisRanks.size(), otherRanks.size());
        for (int i = 0; i < n; i++) {
            int a = thisRanks.get(i);
            int b = otherRanks.get(i);
            if (a != b) {
                return Integer.compare(b, a);
            }
        }
        if (thisRanks.size() != otherRanks.size()) {
            return Integer.compare(otherRanks.size(), thisRanks.size());
        }

        // A numbered coordinate overrides a stripe on the same number of axes.
        int exact = Integer.compare(op.exactCoordinates(), exactCoordinates());
        if (exact != 0) {
            return exact;
        }
        // 3. Fallback: stable lexical order.
        return this.toString().compareTo(o.toString());
    }

    private int exactCoordinates() {
        int count = 0;
        for (NTxStyleRuleSelectorItem item : items) {
            if (item instanceof NTxStyleRuleSelectorItem.CellItem cell) {
                count += cell.exactCount();
            } else if (item instanceof NTxStyleRuleSelectorItem.TableRowItem row && row.getRow() != null) {
                count++;
            }
        }
        return count;
    }

    private int constraintCount() {
        int c = 0;
        for (NTxStyleRuleSelectorItem item : items) {
            if (!(item instanceof NTxStyleRuleSelectorItem.AnyItem)
                    && !(item instanceof NTxStyleRuleSelectorItem.NoneItem)) {
                c++;
            }
        }
        return c;
    }

    private static List<Integer> sortedRanks(Set<NTxStyleRuleSelectorItem> items) {
        List<Integer> ranks = new ArrayList<>();
        for (NTxStyleRuleSelectorItem item : items) {
            ranks.add(specificityRank(item));
        }
        ranks.sort(Collections.reverseOrder());
        return ranks;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        DefaultNTxNodeSelector that = (DefaultNTxNodeSelector) o;
        return Objects.equals(items, that.items);
    }

    @Override
    public int hashCode() {
        return Objects.hash(items);
    }



    private static int specificityRank(NTxStyleRuleSelectorItem it) {
        if (it instanceof NTxStyleRuleSelectorItem.AnyItem) {
            return 1;
        }
        if (it instanceof NTxStyleRuleSelectorItem.NoneItem) {
            return 0;
        }
        if (it instanceof NTxStyleRuleSelectorItem.ClassUseItem
                || it instanceof NTxStyleRuleSelectorItem.ContainerClassItem) {
            return 8;
        }
        if (it instanceof NTxStyleRuleSelectorItem.ClassDefItem) {
            return 0;
        }
        if (it instanceof NTxStyleRuleSelectorItem.TableRowItem) {
            NTxStyleRuleSelectorItem.TableRowItem t = (NTxStyleRuleSelectorItem.TableRowItem) it;
            return (t.getKind() == null || t.getKind().isEmpty()) && t.getIndex() == null ? 2 : 3;
        }
        if (it instanceof NTxStyleRuleSelectorItem.TableHeaderItem) {
            NTxStyleRuleSelectorItem.TableHeaderItem t = (NTxStyleRuleSelectorItem.TableHeaderItem) it;
            return sectionItemRank(t.hasRow(), t.hasCol());
        }
        if (it instanceof NTxStyleRuleSelectorItem.TableFooterItem) {
            NTxStyleRuleSelectorItem.TableFooterItem t = (NTxStyleRuleSelectorItem.TableFooterItem) it;
            return sectionItemRank(t.hasRow(), t.hasCol());
        }
        if (it instanceof NTxStyleRuleSelectorItem.TableColumnItem) {
            return 4;
        }
        if (it instanceof NTxStyleRuleSelectorItem.CellItem) {
            return 4 + ((NTxStyleRuleSelectorItem.CellItem) it).axisCount();
        }
        if (it instanceof NTxStyleRuleSelectorItem.SimpleItem) {
            return 7;
        }
        return 0;
    }

    /**
     * Specificity rank for the hybrid {@code table-header} / {@code table-footer}
     * items: a row-constrained (or bare) form ranks like a sectioned table-row,
     * a col-constrained form like a cell-column selector, and the full
     * {@code row + col} form like an exact table-cell.
     */
    private static int sectionItemRank(boolean row, boolean col) {
        if (row && col) {
            return 6;
        }
        if (col) {
            return 5;
        }
        return 3;
    }

    private int compareSpecificItems(NTxStyleRuleSelectorItem a, NTxStyleRuleSelectorItem b) {
        if (a.equals(b)) return 0;

        int ra = specificityRank(a);
        int rb = specificityRank(b);
        if (ra != rb) {
            // smaller result = higher specificity
            return Integer.compare(rb, ra);
        }

        // Tier 1: SimpleItem (The actual logic-heavy selectors)
        if (a instanceof NTxStyleRuleSelectorItem.SimpleItem && b instanceof NTxStyleRuleSelectorItem.SimpleItem) {
            NTxStyleRuleSelectorItem.SimpleItem sa = (NTxStyleRuleSelectorItem.SimpleItem) a;
            NTxStyleRuleSelectorItem.SimpleItem sb = (NTxStyleRuleSelectorItem.SimpleItem) b;

            // Specificity: Names > Types
            int c = Integer.compare(sb.getNames().size(), sa.getNames().size());
            if (c != 0) return c;

            c = Integer.compare(sb.getTypes().size(), sa.getTypes().size());
            if (c != 0) return c;
        }

        return a.toString().compareTo(b.toString());
    }
}
