package net.thevpc.ntexup.engine.document;

import net.thevpc.ntexup.api.document.node.NTxItem;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.style.*;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.nuts.util.NOptional;

import java.util.*;
import java.util.stream.Collectors;

public class NTxPropCalculator {

    private NTxEngine engine;
    private static final String LEGACY_PROPERTY = "ntexup.style.legacy";

    public NTxPropCalculator(NTxEngine engine) {
        this.engine = engine;
    }

    public NOptional<NTxProp> computeProperty(NTxNode node, String[] propertyNames) {
        return computePropertyMagnitude(node, propertyNames).map(NTxStyleAndMagnitude::getStyle);
    }

    private static class HStyleRuleResult2 {
        NTxStyleRule rule;
        NTxProp property;
        int distance;
        int index;

        public HStyleRuleResult2(NTxStyleRule rule, NTxProp property, int distance, int index) {
            this.rule = rule;
            this.property = property;
            this.distance = distance;
            this.index = index;
        }

        public HStyleRuleResult2(HStyleRuleResult2 other, int distance, int index) {
            this.rule = other.rule;
            this.property = other.property;
            this.distance = distance;
            this.index = index;
        }

        @Override
        public String toString() {
            return "HStyleRuleResult2{" +
                    "rule=" + rule +
                    ", property=" + property +
                    ", index=" + index +
                    '}';
        }
    }

    private HStyleRuleResult2[] _HStyleRuleResult2s(NTxNode t, NTxNode p) {
        NTxStyleRule[] rules = p.rules();
        List<HStyleRuleResult2> rr = new ArrayList<>();
        for (int j = 0; j < rules.length; j++) {
            NTxStyleRule rule = rules[j];
            if (rule.acceptNode(t)) {
                int i = 0;
                for (NTxProp style : rule.styles().values()) {
                    rr.add(new HStyleRuleResult2(rule, style, 0, i));
                    i++;
                }
            }
        }
        return rr.toArray(new HStyleRuleResult2[0]);
    }

    private HStyleRuleResult2[] _HStyleRuleResult2(NTxNode t, NTxStyleRule[] rules, String[] propertyNames) {
        List<HStyleRuleResult2> rr = new ArrayList<>();
        for (int i = 0; i < rules.length; i++) {
            NTxStyleRule rule = rules[i];
            if (rule.acceptNode(t)) {
                NOptional<NTxProp> ok = rule.styles().get(propertyNames);
                if (ok.isPresent()) {
                    rr.add(new HStyleRuleResult2(rule, ok.get(), 0, i));
//                    break;
                }
            }
        }
        return rr.toArray(new HStyleRuleResult2[0]);
    }

    private HStyleRuleResult2[] _HStyleRuleResult2(NTxNode t, NTxNode p, String[] propertyNames) {
        NTxStyleRule[] rules = p.rules();
        return _HStyleRuleResult2(t, rules, propertyNames);
    }

    private static class ClassFoldResult {
        NTxProperties props;
        NTxStyleMagnitude magn;

        public ClassFoldResult(NTxProperties props, NTxStyleMagnitude magn) {
            this.props = props;
            this.magn = magn;
        }
    }

    static final class ComputedStyleCache {
        private final NTxItem[] dependencyPath;
        private final long[] dependencyEpochs;
        private final Map<String, List<StyleCandidate>> candidatesByName;
        private final List<String> propertyNames;
        private final int groupCount;

        private ComputedStyleCache(NTxItem[] dependencyPath,
                                   long[] dependencyEpochs,
                                   Map<String, List<StyleCandidate>> candidatesByName,
                                   List<String> propertyNames, int groupCount) {
            this.dependencyPath = dependencyPath;
            this.dependencyEpochs = dependencyEpochs;
            this.candidatesByName = candidatesByName;
            this.propertyNames = propertyNames;
            this.groupCount = groupCount;
        }

        private boolean isValid(DefaultNTxNode node) {
            NTxItem current = node;
            int dependencyIndex = 0;
            while (current != null) {
                if (dependencyIndex >= dependencyPath.length
                        || dependencyPath[dependencyIndex] != current) {
                    return false;
                }
                if (current instanceof DefaultNTxNode
                        && dependencyEpochs[dependencyIndex]
                        != ((DefaultNTxNode) current).structuralStyleEpoch()) {
                    return false;
                }
                dependencyIndex++;
                current = current.parent();
            }
            return dependencyIndex == dependencyPath.length;
        }

        private NOptional<NTxStyleAndMagnitude> resolve(String... requestedNames) {
            String[] names = NTxUtils.uids(requestedNames);
            if (names.length == 1) {
                List<StyleCandidate> candidates = candidatesByName.get(names[0]);
                StyleCandidate best = null;
                if (candidates != null) {
                    for (StyleCandidate candidate : candidates) {
                        if (best == null || candidate.magnitude.compareTo(best.magnitude) < 0) {
                            best = candidate;
                        }
                    }
                }
                if (best == null) {
                    return NOptional.ofNamedEmpty("no style : " + Arrays.asList(names));
                }
                return NOptional.of(new NTxStyleAndMagnitude(best.property, best.magnitude));
            }
            StyleCandidate[] selectedByGroup = new StyleCandidate[groupCount];
            int[] selectedNameIndex = new int[groupCount];
            Arrays.fill(selectedNameIndex, -1);
            for (int nameIndex = 0; nameIndex < names.length; nameIndex++) {
                List<StyleCandidate> candidates = candidatesByName.get(names[nameIndex]);
                if (candidates != null) {
                    for (StyleCandidate candidate : candidates) {
                        if (nameIndex > selectedNameIndex[candidate.group]) {
                            selectedByGroup[candidate.group] = candidate;
                            selectedNameIndex[candidate.group] = nameIndex;
                        }
                    }
                }
            }
            StyleCandidate best = null;
            for (StyleCandidate candidate : selectedByGroup) {
                if (candidate != null && (best == null
                        || candidate.magnitude.compareTo(best.magnitude) < 0)) {
                    best = candidate;
                }
            }
            if (best == null) {
                return NOptional.ofNamedEmpty("no style : " + Arrays.asList(names));
            }
            return NOptional.of(new NTxStyleAndMagnitude(best.property, best.magnitude));
        }

        private Map<String, List<StyleCandidate>> candidates() {
            return candidatesByName;
        }

        private List<NTxStyleAndMagnitude> resolveAll() {
            List<NTxStyleAndMagnitude> all = new ArrayList<>(propertyNames.size());
            for (String name : propertyNames) {
                resolve(name).ifPresent(all::add);
            }
            return all;
        }
    }

    private static final class StyleCandidate {
        private final int group;
        private final NTxProp property;
        private final NTxStyleMagnitude magnitude;
        private final NTxStyleRule rule;
        private final NTxStyleCandidate.Kind kind;
        private final String scope;

        private StyleCandidate(int group, NTxProp property, NTxStyleMagnitude magnitude,
                               NTxStyleRule rule, NTxStyleCandidate.Kind kind, String scope) {
            this.group = group;
            this.property = property;
            this.magnitude = magnitude;
            this.rule = rule;
            this.kind = kind;
            this.scope = scope;
        }
    }

    private NTxStyleRuleSelectorItem.ClassDefItem classDefItemOf(NTxStyleRule rule) {
        NTxStyleRuleSelector s = rule.selector();
        if (s instanceof DefaultNTxNodeSelector) {
            Set<String> defs = ((DefaultNTxNodeSelector) s).getClassDefNames();
            if (defs.size() == 1) {
                return ((DefaultNTxNodeSelector) s).getClassDef(defs.iterator().next());
            }
        }
        return null;
    }

    private static class ClassDefRef {
        final NTxStyleRule rule;
        final NTxNode container;

        ClassDefRef(NTxStyleRule rule, NTxNode container) {
            this.rule = rule;
            this.container = container;
        }
    }

    private NTxStyleRule findClassDefIn(NTxNode on, String name) {
        NTxStyleRule[] rules = on.rules();
        for (int i = rules.length - 1; i >= 0; i--) {
            NTxStyleRule rule = rules[i];
            NTxStyleRuleSelector s = rule.selector();
            if (s instanceof DefaultNTxNodeSelector) {
                Set<String> defs = ((DefaultNTxNodeSelector) s).getClassDefNames();
                if (defs.size() == 1 && defs.contains(name)) {
                    return rule;
                }
            }
        }
        return null;
    }

    private ClassDefRef findClassDef(NTxNode from, String name) {
        NTxNode p = from;
        while (p != null) {
            NTxStyleRule r = findClassDefIn(p, name);
            if (r != null) {
                return new ClassDefRef(r, p);
            }
            p = NTxUtils.firstNodeUp(p.parent());
        }
        return null;
    }

    private int distanceTo(NTxNode from, NTxNode container) {
        int d = 0;
        NTxNode p = NTxUtils.firstNodeUp(from.parent());
        while (p != null) {
            d++;
            if (p == container) {
                return d;
            }
            p = NTxUtils.firstNodeUp(p.parent());
        }
        return -1;
    }

    private int indexOfRule(NTxStyleRule rule, NTxNode container) {
        NTxStyleRule[] rules = container.rules();
        for (int i = 0; i < rules.length; i++) {
            if (rules[i] == rule) {
                return i;
            }
        }
        return -1;
    }

    private NTxStyleMagnitude ruleMagnitude(NTxNode node, int distance, int index, NTxStyleRule rule) {
        NTxStyleRuleSelector selector = rule.selector();
        if (selector instanceof DefaultNTxNodeSelector) {
            NTxStyleRuleSelectorItem.ContainerClassItem scope =
                    ((DefaultNTxNodeSelector) selector).getContainerClassItem();
            if (scope != null) {
                int[] precedence = scope.precedence(node);
                if (precedence != null) {
                    return new NTxStyleMagnitude(distance, index, selector,
                            precedence[0], precedence[1]);
                }
            }
        }
        return new NTxStyleMagnitude(distance, index, selector);
    }

    private NTxProperties flattenClassDef(NTxStyleRule def, NTxNode container, Set<NTxStyleRule> visiting,
                                          Map<String, NTxStyleRule> origins) {
        NTxProperties acc = new NTxProperties(container);
        if (visiting.contains(def)) {
            return acc;
        }
        visiting.add(def);
        NTxStyleRuleSelectorItem.ClassDefItem item = classDefItemOf(def);
        if (item != null) {
            List<String> bases = item.getBases();
            if (bases != null) {
                for (String base : bases) {
                    ClassDefRef bd = findClassDef(container, base);
                    if (bd != null) {
                        acc.set(flattenClassDef(bd.rule, bd.container, visiting, origins).values());
                    }
                }
            }
        }
        acc.set(def.styles().values());
        if (origins != null) {
            for (NTxProp declaration : def.styles().values()) {
                origins.put(declaration.getName(), def);
            }
        }
        visiting.remove(def);
        return acc;
    }

    public ClassFoldResult computeClassFoldAll(NTxNode node) {
        return computeClassFoldAll(node, null);
    }

    private ClassFoldResult computeClassFoldAll(NTxNode node, Map<String, NTxStyleRule> origins) {
        String[] cls = node.getEffectiveStyleClasses();
        if (cls == null || cls.length == 0) {
            return null;
        }
        NTxProperties acc = new NTxProperties(node);
        NTxStyleRule bestDef = null;
        int bestDist = Integer.MAX_VALUE;
        int bestIndex = -1;
        for (String c : cls) {
            ClassDefRef ref = findClassDef(node, c);
            if (ref == null) {
                continue;
            }
            NTxStyleRule def = ref.rule;
            int dist = distanceTo(node, ref.container);
            int idx = indexOfRule(def, ref.container);
            if (dist >= 0 && (dist < bestDist || (dist == bestDist && idx > bestIndex))) {
                bestDist = dist;
                bestIndex = idx;
                bestDef = def;
            }
            acc.set(flattenClassDef(def, ref.container, new HashSet<>(), origins).values());
        }
        if (bestDef == null) {
            return null;
        }
        return new ClassFoldResult(acc, new NTxStyleMagnitude(bestDist, bestIndex, DefaultNTxNodeSelector.ofAny()));
    }

    public NOptional<NTxStyleAndMagnitude> computePropertyMagnitude(NTxNode node, String[] propertyNames) {
        if (Boolean.getBoolean(LEGACY_PROPERTY) || !(node instanceof DefaultNTxNode)
                || !hasOnlyDefaultNodeAncestors(node)) {
            return computePropertyMagnitudeLegacy(node, propertyNames);
        }
        DefaultNTxNode defaultNode = (DefaultNTxNode) node;
        return computedStyleCache(defaultNode).resolve(propertyNames);
    }

    private NOptional<NTxStyleAndMagnitude> computePropertyMagnitudeLegacy(NTxNode node, String[] propertyNames) {
        propertyNames = NTxUtils.uids(propertyNames);
        NOptional<NTxProp> u = node.getProperty(propertyNames);
        if (u.isPresent()) {
            return NOptional.of(
                    new NTxStyleAndMagnitude(
                            u.get(),
                            new NTxStyleMagnitude(0, 0, DefaultNTxNodeSelector.ofAny())
                    )
            );
        }
        ClassFoldResult classFold = computeClassFoldAll(node);
        NTxProp bestStyle = null;
        NTxStyleMagnitude bestMag = null;
        if (classFold != null) {
            NOptional<NTxProp> fp = classFold.props.get(propertyNames);
            if (fp.isPresent()) {
                bestStyle = fp.get();
                bestMag = classFold.magn;
            }
        }
        NTxNode p = NTxUtils.firstNodeUp(node.parent());
        int distance = 1;
        List<HStyleRuleResult2> acceptable = new ArrayList<>();
        while (p != null) {
            HStyleRuleResult2[] validRules = _HStyleRuleResult2(node, p, propertyNames);
            for (int i = 0; i < validRules.length; i++) {
                HStyleRuleResult2 rule = validRules[i];
                NTxStyleMagnitude m2 = ruleMagnitude(node, distance, rule.index, rule.rule);
                acceptable.add(new HStyleRuleResult2(rule, distance, rule.index));
                if (bestMag == null || m2.compareTo(bestMag) < 0) {
                    bestMag = m2;
                    bestStyle = rule.property;
                }
            }
            /*
            if (bestMag != null) {
                return NOptional.of(
                        new HStyleAndMagnitude(
                                bestStyle,
                                new HStyleMagnitude(distance, bestMag.getSelector())
                        )
                );
            }
            */
            distance++;
            p = NTxUtils.firstNodeUp(p.parent());
        }
        //finally apply default styles
        {
            HStyleRuleResult2[] validRules = _HStyleRuleResult2(node, engine.getDefaultStyles().toArray(new NTxStyleRule[0]), propertyNames);
            for (int i = 0; i < validRules.length; i++) {
                HStyleRuleResult2 rule = validRules[i];
                NTxStyleMagnitude m2 = ruleMagnitude(node, distance, rule.index, rule.rule);
                acceptable.add(new HStyleRuleResult2(rule, distance, rule.index));
                if (bestMag == null || m2.compareTo(bestMag) < 0) {
                    bestMag = m2;
                    bestStyle = rule.property;
                }
            }
            distance++;
        }

        if (bestMag != null) {
            return NOptional.of(
                    new NTxStyleAndMagnitude(
                            bestStyle,
                            bestMag//new NTxStyleMagnitude(distance, bestMag.getIndex(), bestMag.getSelector())
                    )
            );
        }
        return NOptional.ofNamedEmpty("no style : " + Arrays.asList(propertyNames));
    }

    private ComputedStyleCache computeStyleCache(DefaultNTxNode node) {
        List<NTxItem> dependencyPath = new ArrayList<>();
        NTxItem pathNode = node;
        while (pathNode != null) {
            dependencyPath.add(pathNode);
            pathNode = pathNode.parent();
        }
        NTxItem[] dependencyItems = dependencyPath.toArray(new NTxItem[0]);
        long[] dependencyEpochs = new long[dependencyItems.length];
        for (int i = 0; i < dependencyItems.length; i++) {
            if (dependencyItems[i] instanceof DefaultNTxNode) {
                dependencyEpochs[i] = ((DefaultNTxNode) dependencyItems[i]).structuralStyleEpoch();
            }
        }
        LinkedHashMap<String, List<StyleCandidate>> candidatesByName = new LinkedHashMap<>();
        LinkedHashSet<String> propertyNames = new LinkedHashSet<>();
        int group = 0;
        NTxStyleMagnitude ownMagnitude =
                new NTxStyleMagnitude(0, 0, DefaultNTxNodeSelector.ofAny());
        group = addCandidates(candidatesByName, propertyNames, group,
                node.getProperties(), ownMagnitude, null, NTxStyleCandidate.Kind.INLINE, "self");

        ClassFoldResult classFold = computeClassFoldAll(node);
        if (classFold != null) {
            group = addCandidates(candidatesByName, propertyNames, group,
                    classFold.props.values(), classFold.magn, null, NTxStyleCandidate.Kind.CLASS, "class");
        }

        NTxNode parent = NTxUtils.firstNodeUp(node.parent());
        int distance = 1;
        while (parent != null) {
            NTxStyleRule[] rules = parent.rules();
            for (int i = 0; i < rules.length; i++) {
                NTxStyleRule rule = rules[i];
                if (rule.acceptNode(node)) {
                    group = addCandidates(candidatesByName, propertyNames, group,
                            rule.styles().values(),
                            ruleMagnitude(node, distance, i, rule), rule, NTxStyleCandidate.Kind.RULE,
                            scopeName(parent));
                }
            }
            distance++;
            parent = NTxUtils.firstNodeUp(parent.parent());
        }

        List<NTxStyleRule> defaultStyles = engine.getDefaultStyles();
        for (int i = 0; i < defaultStyles.size(); i++) {
            NTxStyleRule rule = defaultStyles.get(i);
            if (rule.acceptNode(node)) {
                group = addCandidates(candidatesByName, propertyNames, group,
                        rule.styles().values(),
                        ruleMagnitude(node, distance, i, rule), rule, NTxStyleCandidate.Kind.DEFAULT, "default");
            }
        }

        Map<String, List<StyleCandidate>> immutableCandidates = new LinkedHashMap<>();
        for (Map.Entry<String, List<StyleCandidate>> entry : candidatesByName.entrySet()) {
            immutableCandidates.put(entry.getKey(), Collections.unmodifiableList(entry.getValue()));
        }
        return new ComputedStyleCache(dependencyItems, dependencyEpochs,
                Collections.unmodifiableMap(immutableCandidates),
                Collections.unmodifiableList(new ArrayList<>(propertyNames)), group);
    }

    private boolean hasOnlyDefaultNodeAncestors(NTxNode node) {
        net.thevpc.ntexup.api.document.node.NTxItem current = node.parent();
        while (current != null) {
            if (current instanceof NTxNode && !(current instanceof DefaultNTxNode)) {
                return false;
            }
            current = current.parent();
        }
        return true;
    }

    private ComputedStyleCache computedStyleCache(DefaultNTxNode node) {
        ComputedStyleCache cache = node.computedStyleCache();
        while (cache == null || !cache.isValid(node)) {
            cache = computeStyleCache(node);
            if (cache.isValid(node)) {
                node.setComputedStyleCache(cache);
            }
        }
        return cache;
    }

    private int addCandidates(Map<String, List<StyleCandidate>> candidatesByName,
                              Set<String> propertyNames, int group, Collection<NTxProp> properties,
                              NTxStyleMagnitude magnitude, NTxStyleRule rule,
                              NTxStyleCandidate.Kind kind, String scope) {
        for (NTxProp property : properties) {
            String name = property.getName();
            propertyNames.add(name);
            candidatesByName.computeIfAbsent(name, k -> new ArrayList<>())
                    .add(new StyleCandidate(group, property, magnitude, rule, kind, scope));
        }
        return group + 1;
    }

    public List<NTxStyleRule> computeStyles(NTxNode node) {
        List<NTxStyleRule> found = new ArrayList<>();
        NTxNode p = NTxUtils.firstNodeUp(node.parent());
        while (p != null) {
            NTxStyleRule[] rules = p.rules();
            for (NTxStyleRule rule : rules) {
                if (rule.acceptNode(node)) {
                    found.add(rule);
                }
            }
            p = NTxUtils.firstNodeUp(p.parent());
        }
        return found;
    }

    public List<NTxStyleRule> computeDeclaredStyles(NTxNode node) {
        List<NTxStyleRule> found = new ArrayList<>();
        NTxNode p = NTxUtils.firstNodeUp(node.parent());
        while (p != null) {
            NTxStyleRule[] rules = p.rules();
            for (NTxStyleRule rule : rules) {
                found.add(rule);
            }
            p = NTxUtils.firstNodeUp(p.parent());
        }
        return found;
    }

    public List<NTxStyleAndMagnitude> computePropertiesMagnitude(NTxNode node) {
        if (!Boolean.getBoolean(LEGACY_PROPERTY) && node instanceof DefaultNTxNode
                && hasOnlyDefaultNodeAncestors(node)) {
            DefaultNTxNode defaultNode = (DefaultNTxNode) node;
            return computedStyleCache(defaultNode).resolveAll();
        }
        return computePropertiesMagnitudeLegacy(node);
    }

    private List<NTxStyleAndMagnitude> computePropertiesMagnitudeLegacy(NTxNode node) {
        Map<String, NTxStyleAndMagnitude> found = new LinkedHashMap<>();
        for (NTxProp property : node.getProperties()) {
            found.put(property.getName(),
                    new NTxStyleAndMagnitude(
                            property,
                            new NTxStyleMagnitude(0, 0, DefaultNTxNodeSelector.ofAny())
                    )
            );
        }
        ClassFoldResult classFold = computeClassFoldAll(node);
        if (classFold != null) {
            for (NTxProp property : classFold.props.values()) {
                NTxStyleAndMagnitude m2 = new NTxStyleAndMagnitude(property, classFold.magn);
                NTxStyleAndMagnitude existing = found.get(property.getName());
                if (existing == null || m2.getMagnetude().compareTo(existing.getMagnetude()) <= 0) {
                    found.put(property.getName(), m2);
                }
            }
        }
        NTxNode p = NTxUtils.firstNodeUp(node.parent());
        int distance = 1;
        while (p != null) {
            HStyleRuleResult2[] validRules = _HStyleRuleResult2s(node, p);
            for (int i = 0; i < validRules.length; i++) {
                HStyleRuleResult2 rule = validRules[i];
                NTxStyleAndMagnitude m2 = new NTxStyleAndMagnitude(rule.property,
                        ruleMagnitude(node, distance, i, rule.rule));
                NTxStyleAndMagnitude hStyleAndMagnitude = found.get(rule.property.getName());
                if (hStyleAndMagnitude == null || m2.getMagnetude().compareTo(hStyleAndMagnitude.getMagnetude()) <= 0) {
                    found.put(rule.property.getName(), m2);
                }
            }
            distance++;
            p = NTxUtils.firstNodeUp(p.parent());
        }
        return new ArrayList<>(found.values());
    }

    private static String scopeName(NTxNode node) {
        String name = node.name();
        return name == null || name.isEmpty() ? node.type() : node.type() + ":" + name;
    }

    /**
     * Every candidate per property, winner first, for style inspection. Class candidates are
     * attributed to the declaring class rule, and a class declared in an ancestor reports that
     * ancestor as its scope.
     */
    public Map<String, List<NTxStyleCandidate>> computeStyleCandidates(NTxNode node) {
        if (Boolean.getBoolean(LEGACY_PROPERTY) || !(node instanceof DefaultNTxNode)
                || !hasOnlyDefaultNodeAncestors(node)) {
            return Collections.emptyMap();
        }
        Map<String, NTxStyleRule> classOrigins = new HashMap<>();
        computeClassFoldAll(node, classOrigins);
        Map<String, List<NTxStyleCandidate>> result = new LinkedHashMap<>();
        for (Map.Entry<String, List<StyleCandidate>> entry
                : computedStyleCache((DefaultNTxNode) node).candidates().entrySet()) {
            List<StyleCandidate> sorted = new ArrayList<>(entry.getValue());
            sorted.sort((a, b) -> a.magnitude.compareTo(b.magnitude));
            List<NTxStyleCandidate> out = new ArrayList<>();
            for (int i = 0; i < sorted.size(); i++) {
                StyleCandidate c = sorted.get(i);
                NTxStyleRule rule = c.kind == NTxStyleCandidate.Kind.CLASS
                        ? classOrigins.get(entry.getKey()) : c.rule;
                String scope = c.scope;
                if (c.kind == NTxStyleCandidate.Kind.CLASS && rule != null) {
                    NTxNode up = NTxUtils.firstNodeUp(node.parent());
                    int d = 0;
                    while (up != null && ++d <= c.magnitude.getDistance()) {
                        if (d == c.magnitude.getDistance()) {
                            scope = scopeName(up);
                        }
                        up = NTxUtils.firstNodeUp(up.parent());
                    }
                }
                out.add(new NTxStyleCandidate(c.property, c.magnitude, rule, c.kind, scope, i == 0));
            }
            result.put(entry.getKey(), out);
        }
        return result;
    }

    /** Inspect the actual winners. Flattening classes copies their properties,
     * so retain the declaring base class per property only for this request. */
    public Map<String, NTxStyleRule> computeStyleOrigins(NTxNode node) {
        Map<String, NTxStyleRule> classOrigins = new HashMap<>();
        computeClassFoldAll(node, classOrigins);
        // The parser can attach a rule to a new scope without changing
        // the parent of its original properties. Match by declaration identity.
        Map<NTxProp, NTxStyleRule> declarations = new IdentityHashMap<>();
        for (NTxStyleRule rule : computeStyles(node)) {
            for (NTxProp property : rule.styles().values()) {
                declarations.put(property, rule);
            }
        }
        for (NTxStyleRule rule : engine.getDefaultStyles()) {
            for (NTxProp property : rule.styles().values()) {
                declarations.put(property, rule);
            }
        }
        Map<String, NTxStyleRule> result = new LinkedHashMap<>();
        for (NTxProp winner : computeProperties(node)) {
            String name = winner.getName();
            NTxStyleRule rule = declarations.get(winner);
            if (rule == null && !node.getProperty(name).isPresent()) {
                rule = classOrigins.get(name);
            }
            if (rule != null) {
                result.put(name, rule);
            }
        }
        return result;
    }

    public List<NTxProp> computeProperties(NTxNode node) {
        return computePropertiesMagnitude(node).stream().map(x -> x.getStyle()).collect(Collectors.toList());
    }

    public List<NTxProp> computeInheritedProperties(NTxNode node) {
        return computePropertiesMagnitude(node).stream()
                .filter(x -> x.getMagnetude().getDistance() > 0)
                .map(x -> x.getStyle()).collect(Collectors.toList());
    }

    public <T> NOptional<T> computePropertyValue(NTxNode t, String... s) {
        if (t != null) {
            return computeProperty(t, s).map(NTxProp::getValue).map(x -> {
                try {
                    return (T) x;
                } catch (ClassCastException e) {
                    return null;
                }
            }).filter(x -> x != null);
        }
        return NOptional.ofNamedEmpty("style " + Arrays.asList(s));
    }
}
