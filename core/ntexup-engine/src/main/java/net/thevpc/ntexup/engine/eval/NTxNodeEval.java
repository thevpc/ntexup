/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package net.thevpc.ntexup.engine.eval;

import java.math.MathContext;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.eval.*;
import net.thevpc.ntexup.api.extension.NTxFunction;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.nuts.elem.*;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NOptional;

/**
 * @author vpc
 */
public class NTxNodeEval implements NTxObjectEvalContext {

    private final NTxResolutionContext context;

    public NTxNodeEval(NTxResolutionContext context) {
        this.context = context;
    }

    public NElement evalVar(String varName) {
        if (context.compiledDocument() != null && varName != null && !varName.isEmpty()) {
            int pageIndex = context.compiledPage() != null ? context.compiledPage().index() : (context.parentContext() != null && context.parentContext().compiledPage() != null ? context.parentContext().compiledPage().index() : -1);
            context.compiledDocument().dependencyGraph().addDependency(
                    varName,
                    context.node() instanceof NTxNode ? (NTxNode) context.node() : null,
                    pageIndex
            );
        }
        NOptional<NTxVar> v = context.getVar(varName);
        if (!v.isPresent()) {
            context.engine().log().log(NMsg.ofC("var not found %s", varName).asWarning(), context.parent().source());
            return null;
        }
        return v.get().get();
    }


    public NElement evalArray(NElement element, NElement[] indices) {
        if (element == null || indices.length == 0) return NElement.ofNull();
        NElement current = element;
        for (int k = 0; k < indices.length; k++) {
            // Evaluate the current index in the loop
            NElement u = eval(indices[k]);
            NOptional<Integer> i = NTxValue.of(u).asInt();
            if (!i.isPresent()) return NElement.ofNull();

            int ii0 = i.get();
            int ii = ii0;

            // Try to see the current level as an array
            NOptional<Object[]> asObjectArray = NTxValue.of(current).asObjectArray();
            if (!asObjectArray.isPresent()) {
                // Die Never: User tried to index into something that isn't an array
                context.engine().log().log(NMsg.ofC("Cannot index into non-array element: %s",
                        current), NTxUtils.sourceOf(context.node()));
                return NElement.ofNull();
            }

            Object[] obj = asObjectArray.get();
            int len = obj.length;

            // Apply 1-based or 0-based logic based on the CURRENT element's metadata
            if (NTxUtils.isOneIndexed(current)) {
                if (ii > 0) ii--;
                else if (ii < 0) ii = len + ii;
                else ii = -1; // Force 0 to fail
            } else {
                if (ii < 0) ii = len + ii;
            }

            // Check bounds for this specific level
            if (ii >= 0 && ii < len) {
                current = (NElement) obj[ii];
                // If there are more indices, the loop continues using 'current'
            } else {
                // Log and break
                String msg = NTxUtils.isOneIndexed(current) ? "invalid (one based) index" : "invalid index";
                context.engine().log().log(NMsg.ofC("%s %s for array of length %s",
                        msg, ii0, len), NTxUtils.sourceOf(context.node()));
                return NElement.ofNull();
            }
        }

        return current; // Return the final leaf element
    }

    @Override
    public NElement eval(NElement elementExpr) {
        if (elementExpr == null) {
            return NElement.ofNull();
        }
        switch (elementExpr.type()) {
            case BACKTICK_STRING:
            case SINGLE_QUOTED_STRING:
            case DOUBLE_QUOTED_STRING:
            case TRIPLE_BACKTICK_STRING:
            case TRIPLE_SINGLE_QUOTED_STRING:
            case TRIPLE_DOUBLE_QUOTED_STRING:
            case LINE_STRING:
            case BLOCK_STRING: {
                String u = elementExpr.asStringValue().get();
                if (u.indexOf("$") >= 0) {
                    NPrimitiveElementBuilder b = elementExpr.asPrimitive().get().builder();
                    b.setString(NMsg.ofV(u, new Function<String, Object>() {
                        @Override
                        public Object apply(String s) {
                            net.thevpc.nuts.util.NOptional<NTxVar> v = context.getVar(s);
                            if (v.isPresent()) {
                                NElement ss = v.get().get();
                                if (ss != null) {
                                    ss = NTxUtils.removeCompilerDeclarationPathAnnotations(ss);
                                }
                                if (ss != null && ss.isAnyString()) {
                                    return ss.asStringValue().get();
                                }
                                return ss;
                            }
                            Object called = evalInterpolatedCall(s);
                            if (called != null) {
                                return called;
                            }
                            return "${" + s + "}";
                        }
                    }).toString());
                    return b.build();
                }
                return elementExpr;

            }
            case NAME: {
                String u = elementExpr.asStringValue().get();
                if (context.compiledDocument() != null && u != null && !u.isEmpty()) {
                    int pageIndex = context.compiledPage() != null ? context.compiledPage().index() : (context.parentContext() != null && context.parentContext().compiledPage() != null ? context.parentContext().compiledPage().index() : -1);
                    context.compiledDocument().dependencyGraph().addDependency(
                            u,
                            context.node() instanceof NTxNode ? (NTxNode) context.node() : null,
                            pageIndex
                    );
                }
                NOptional<NTxVar> vv = context.getVar(u);
                if (vv.isPresent()) {
                    return vv.get().get();
                }
                // not a variable, perhaps some enum value like red, south; etc...?
                return elementExpr;
            }
            case NAMED_TUPLE: {
                NTupleElement ff = ((NTupleElement) elementExpr);
                String functionName = ff.name().get();
                NTxFunctionCallContext args = context.engine().createFunctionArgs(functionName, ff.params().toArray(new NElement[0]), context);
                NOptional<NTxFunction> f = context.getFunction(functionName/*, args.args()*/);
                if (f.isPresent()) {
                    NElement u = f.get().invoke(args);
                    if (u == null) {
                        return NElement.ofNull();
                    }
                    if (u.equals(args.callExpression())) {
                        // function could not be evaluated in the current context
                        // perhaps needs some timeout or rendering context or....
                        return u;
                    }
                    return eval(u);
                } else {
                    if (context.inPage()) {
                        //context.engine().log().log(NMsg.ofC("unsupported function %s in %s", functionName,ff).asError(), context.source());
                    }
                }
                List<NElement> r = ff.params()
                        .stream().map(x -> eval(x)).collect(Collectors.toList());
                return ff.builder().setParams(r).build();
            }
            case EMPTY: {
                return elementExpr;
            }
            case FLAT_EXPR: {
                NFlatExprElement ff1 = ((NFlatExprElement) elementExpr);
                NElement reshaped = ff1.reshape();
                if (reshaped.type() == NElementType.FLAT_EXPR) {
                    // reshape failed (it returns a flat expr carrying diagnostics):
                    // re-evaluating it would recurse forever (StackOverflowError)
                    String why = reshaped.diagnostics().stream().map(d -> String.valueOf(d.message())).collect(Collectors.joining("; "));
                    context.engine().log().log(NMsg.ofC("invalid expression %s%s", NTxUtils.snippet(elementExpr), why.isEmpty() ? "" : (" : " + why)).asError(), NTxUtils.sourceOf(context.node()));
                    return elementExpr;
                }
                return eval(reshaped);
            }
            case BINARY_OPERATOR: {
                NBinaryOperatorElement ff1 = ((NBinaryOperatorElement) elementExpr);
                return _evalBinaryOperator(ff1);
            }
            case UNARY_OPERATOR: {
                NUnaryOperatorElement ff1 = ((NUnaryOperatorElement) elementExpr);
                return _evalUnaryOperator(ff1);
            }
            case TUPLE: {
                NTupleElement ff = ((NTupleElement) elementExpr);
                List<NElement> r = ff.params()
                        .stream().map(x -> eval(x)).collect(Collectors.toList());
                NTupleElement o = ff.builder().setParams(r).build();
                if (o.params().size() == 1) {
                    NElement ee = o.params().get(0);
                    if (ee.isNumber()) {
                        return ee;
                    }
                }
                return o;
            }
            case PAIR: {
                NPairElement ff = ((NPairElement) elementExpr);
                // `name: value` names a property or an argument: a plain name on the left is never a variable,
                // so a page variable called `rows` or `title` cannot rewrite a call that has an argument of that name
                NElement key = ff.key().isName() ? ff.key() : eval(ff.key());
                return ff.builder()
                        .key(key)
                        .value(eval(ff.value()))
                        .build();
            }
            case ARRAY:
            case FULL_ARRAY:
            case PARAM_ARRAY:
            case NAMED_ARRAY: {
                NArrayElement r = elementExpr.asArray().get();
                String u = r.name().orNull();
                if (u != null) {
                    NOptional<NTxVar> v = context.getVar(u);
                    if (v.isPresent()) {
                        NElement arrVal = v.get().get();
                        return evalArray(arrVal, r.children().toArray(new NElement[0]));
                    }
                } else if (u == null) {
                    // this is an implicit array
                    List<NElement> children = r.children();
                    if (children.isEmpty()) {
                        return NElement.ofArray();
                    } else {
                        List<NElement> newChildren = new ArrayList<>();
                        for (int i = 0; i < children.size(); i++) {
                            NElement c = children.get(i);
                            // [a -> b step s] : the step clause follows the interval as two siblings
                            NElement step = null;
                            if (i + 2 < children.size()
                                    && children.get(i + 1).isName()
                                    && "step".equals(children.get(i + 1).asStringValue().orNull())) {
                                step = eval(children.get(i + 2));
                            }
                            NElement[] zz = interpretAsArrayItems_interval(c, step);
                            if (zz != null) {
                                newChildren.addAll(Arrays.asList(zz));
                                if (step != null) {
                                    i += 2;
                                }
                            } else {
                                newChildren.add(eval(c));
                            }
                        }
                        return NElement.ofArray(newChildren.toArray(new NElement[0]));
                    }
                }
                break;
            }
            case FULL_OBJECT:
            case PARAM_OBJECT:
            case OBJECT:
            case NAMED_OBJECT: {
                // this is a complex object
                break;
            }
            case INSTANT:
            case INT:
            case LONG:
            case LOCAL_DATE:
            case CHAR:
            case BYTE:
            case CHAR_STREAM:
            case DOUBLE:
            case FLOAT:
            case FLOAT_COMPLEX:
            case DOUBLE_COMPLEX:
            case NULL:
            case BOOLEAN:
            case LOCAL_DATETIME:
            case LOCAL_TIME:
            case SHORT:
            case UBYTE:
            case UINT:
            case ULONG:
            case USHORT:
            case BIG_INT:
            case BIG_COMPLEX:
            case BIG_DECIMAL:
            case CUSTOM:
            case BINARY_STREAM:
                return elementExpr;
            case ORDERED_LIST:
            case UNORDERED_LIST: {
                NListElementBuilder builder = (NListElementBuilder) elementExpr.builder();
                int size = builder.size();
                for (int i = 0; i < size; i++) {
                    NListItemElement v = builder.get(i);
                    NElement n = v.value().orNull();
                    if (n != null) {
                        NElement n2 = eval(n);
                        if (n2 != n) {
                            builder.setItemAt(i, v.builder().value(n2).build());
                        }
                    }
                }
                return builder.build();
            }

            default: {
                NElementTypeGroup nElementTypeGroup = elementExpr.type().group();
                if (nElementTypeGroup == NElementTypeGroup.NUMBER || nElementTypeGroup == NElementTypeGroup.NULL || nElementTypeGroup == NElementTypeGroup.STRING || nElementTypeGroup == NElementTypeGroup.BOOLEAN || nElementTypeGroup == NElementTypeGroup.CUSTOM) {

                } else if (nElementTypeGroup == NElementTypeGroup.EXPR) {
                    if(elementExpr.asOperator().isPresent()) {
                        context.engine().log().log(NMsg.ofC("unsupported operator %s in %s", elementExpr.asOperator().get().fixity(), NTxUtils.snippet(elementExpr)).asWarning(), context.source());
                    }else if(elementExpr.asFlatExpression().isPresent()) {
                        context.engine().log().log(NMsg.ofC("unsupported flat expression %s", NTxUtils.snippet(elementExpr)).asWarning(), context.source());
                    }
                } else {
                    context.engine().log().log(NMsg.ofC("unsupported expression %s", NTxUtils.snippet(elementExpr)).asWarning(), context.source());
                }
            }
        }
        return elementExpr;
    }

    private static final java.util.regex.Pattern INTERPOLATED_CALL = java.util.regex.Pattern.compile("^\\s*[\\p{L}_][\\p{L}\\p{N}_-]*\\s*\\(.*\\)\\s*$", java.util.regex.Pattern.DOTALL);

    /**
     * {@code ${f(args)}}: a function call inside string interpolation, so a sentence can format,
     * compare or aggregate the values it quotes ({@code "${fixed(oems_frGHz, 3)} GHz"}).
     * Only a call is evaluated: {@code ${name}} keeps its variable lookup and any other text
     * ({@code ${a * 2}}) stays literal, as before. When the call cannot be evaluated yet (an
     * unbound variable among its arguments, which the function signals by handing its own call
     * back) or the function is unknown, the placeholder stays literal, like an unbound variable.
     *
     * @return the text to substitute, or null to keep the placeholder
     */
    private Object evalInterpolatedCall(String s) {
        if (s == null || s.indexOf('(') < 0 || !INTERPOLATED_CALL.matcher(s).matches()) {
            return null;
        }
        NElement parsed;
        try {
            parsed = NElementReader.ofTson().read(s);
        } catch (Exception ex) {
            context.engine().log().log(NMsg.ofC("cannot parse ${%s} : %s", s, ex.getMessage()).asWarning(), NTxUtils.sourceOf(context.node()));
            return null;
        }
        if (parsed != null && parsed.isFragment() && parsed.asFragment().get().children().size() == 1) {
            parsed = parsed.asFragment().get().children().get(0);
        }
        if (parsed == null || parsed.type() != NElementType.NAMED_TUPLE) {
            return null;
        }
        String fname = ((NTupleElement) parsed).name().orNull();
        if (fname == null || !context.getFunction(fname).isPresent()) {
            context.engine().log().log(NMsg.ofC("unknown function %s in ${%s} (missing import?)", fname, s).asWarning(), NTxUtils.sourceOf(context.node()));
            return null;
        }
        NElement r = eval(parsed);
        if (r == null || r.type() == NElementType.NAMED_TUPLE || r.equals(parsed)) {
            return null;
        }
        r = NTxUtils.removeCompilerDeclarationPathAnnotations(r);
        if (r.isAnyString()) {
            return r.asStringValue().get();
        }
        return r;
    }

    private NElement _evalUnaryOperator(NUnaryOperatorElement elem) {
        switch (elem.operatorSymbol()) {
            case MINUS: {
                NElement a = eval(elem.operand());
                return NTxEvalUtils.negate(a).orElse(elem);
            }
            case PLUS: {
                return eval(elem.operand());
            }
            case NOT: {
                return NElement.ofBoolean(!evalBoolean(elem.operand()));
            }
        }
        context.engine().log().log(NMsg.ofC("unsupported operator %s in %s", elem.asOperator().get().fixity(), NTxUtils.snippet(elem)).asError(), NTxUtils.sourceOf(context.node()));
        return NElement.ofNull();
    }

    private boolean evalBoolean(NElement e) {
        return NTxUtils.asBoolean(NTxEvalUtils.simplify(eval(e)));
    }

    /**
     * ordering comparison for &lt; &gt; &lt;= &gt;= ; null when operands are not comparable
     */
    private Integer compareOperands(NBinaryOperatorElement elem) {
        NElement a = NTxEvalUtils.simplify(eval(elem.firstOperand()));
        NElement b = NTxEvalUtils.simplify(eval(elem.secondOperand()));
        if (a.isNumber() && b.isNumber()) {
            return NTxEvalUtils.compareNumbers(a.asNumberValue().get(), b.asNumberValue().get());
        }
        if (a.isString() && b.isString()) {
            return a.asStringValue().get().compareTo(b.asStringValue().get());
        }
        context.engine().log().log(NMsg.ofC("cannot compare %s and %s in %s", a, b, NTxUtils.snippet(elem)).asError(), NTxUtils.sourceOf(context.node()));
        return null;
    }

    private NElement _evalBinaryOperator(NBinaryOperatorElement elem) {
        switch (elem.operatorSymbol()) {
            case EQ:
            case COLON_EQ: {
                // An assignment reached in expression position (typically when the raw
                // body elements of a component slot are packed as an array and evaluated).
                // It must be preserved as-is so it can later be compiled as a CTRL_ASSIGN /
                // CTRL_ASSIGN_DEFAULT node instead of being corrupted to null. This allows
                // variable definitions at any nesting level inside node bodies.
                return elem;
            }
            case MINUS: {
                NElement a = eval(elem.firstOperand());
                NElement b = eval(elem.secondOperand());
                return NTxEvalUtils.substruct(a, b, MathContext.DECIMAL128).orElse(elem);
            }
            case EQ2: {
                NElement a = eval(elem.firstOperand());
                NElement b = eval(elem.secondOperand());
                return NTxEvalUtils.eq(a, b);
            }
            case NOT_EQ:
            case LT_GT: {
                NElement a = eval(elem.firstOperand());
                NElement b = eval(elem.secondOperand());
                return NElement.ofBoolean(!NTxUtils.asBoolean(NTxEvalUtils.eq(a, b)));
            }
            case LT:
            case GT:
            case LTE:
            case GTE: {
                Integer c = compareOperands(elem);
                if (c == null) {
                    return NElement.ofNull();
                }
                switch (elem.operatorSymbol()) {
                    case LT:
                        return NElement.ofBoolean(c < 0);
                    case GT:
                        return NElement.ofBoolean(c > 0);
                    case LTE:
                        return NElement.ofBoolean(c <= 0);
                    default:
                        return NElement.ofBoolean(c >= 0);
                }
            }
            case AND2: {
                // short-circuit
                return NElement.ofBoolean(evalBoolean(elem.firstOperand()) && evalBoolean(elem.secondOperand()));
            }
            case PIPE2: {
                return NElement.ofBoolean(evalBoolean(elem.firstOperand()) || evalBoolean(elem.secondOperand()));
            }
            case REM: {
                NElement a = eval(elem.firstOperand());
                NElement b = eval(elem.secondOperand());
                return NTxEvalUtils.remainder(a, b, MathContext.DECIMAL128).orElse(elem);
            }
            case PLUS: {
                NElement a = eval(elem.firstOperand());
                NElement b = eval(elem.secondOperand());
                return NTxEvalUtils.add(a, b, MathContext.DECIMAL128).orElse(elem);
            }
            case MUL: {
                NElement a = eval(elem.firstOperand());
                NElement b = eval(elem.secondOperand());
                return NTxEvalUtils.mul(a, b, MathContext.DECIMAL128).orElse(elem);
            }
            case DIV: {
                NElement a = eval(elem.firstOperand());
                NElement b = eval(elem.secondOperand());
                return NTxEvalUtils.div(a, b, MathContext.DECIMAL128).orElse(elem);
            }
            case DOT: {
                NElement a = eval(elem.firstOperand());
                String propName = null;
                NElement second = elem.secondOperand();
                if (second.isName() || second.isAnyString()) {
                    propName = second.asStringValue().get();
                } else {
                    NElement b = eval(second);
                    if (b != null && (b.isName() || b.isAnyString())) {
                        propName = b.asStringValue().get();
                    }
                }
                if (a != null && propName != null && a.asListContainer().isPresent()) {
                    NOptional<NElement> v = a.asListContainer().get().get(propName);
                    if (v.isPresent()) {
                        return v.get();
                    }
                }
                if (a != null && propName != null && NTxFutureUtils.isFuture(a)) {
                    if (a.isCustom() && a.asCustom().get().value() instanceof NTxFutureObj) {
                        NTxFutureObj fo = (NTxFutureObj) a.asCustom().get().value();
                        if (context.compiledDocument() != null) {
                            context.compiledDocument().dependencyGraph().addDependency(
                                    fo.name(),
                                    context.node() instanceof NTxNode ? (NTxNode) context.node() : null,
                                    context.compiledPage() != null ? context.compiledPage().index() : -1
                            );
                        }
                        NOptional<NTxObj> childObj = fo.get(propName);
                        if (childObj.isPresent()) {
                            return childObj.get().toElement();
                        }
                    }
                    if (a.asListContainer().isPresent()) {
                        NOptional<NElement> refOpt = a.asListContainer().get().get("ref");
                        if (refOpt.isPresent() && refOpt.get().isCustom()) {
                            Object refObj = refOpt.get().asCustom().get().value();
                            if (refObj instanceof NTxFutureObj) {
                                NTxFutureObj fo = (NTxFutureObj) refObj;
                                if (context.compiledDocument() != null) {
                                    context.compiledDocument().dependencyGraph().addDependency(
                                            fo.name(),
                                            context.node() instanceof NTxNode ? (NTxNode) context.node() : null,
                                            context.compiledPage() != null ? context.compiledPage().index() : -1
                                    );
                                }
                                NOptional<NTxObj> childObj = fo.get(propName);
                                if (childObj.isPresent()) {
                                    return childObj.get().toElement();
                                }
                            }
                        }
                        NOptional<NElement> nameOpt = a.asListContainer().get().get("name");
                        if (nameOpt.isPresent() && nameOpt.get().isAnyStringOrName()) {
                            String parentPath = nameOpt.get().asStringValue().get();
                            String fullPath = parentPath + "." + propName;
                            NOptional<NTxVar> fv = context.getVar(fullPath);
                            if (fv.isPresent()) {
                                return fv.get().get();
                            }
                        }
                    }
                }
                if (propName != null) {
                    String fullPath = NTxUtils.snippet(elem.firstOperand()) + "." + propName;
                    if (context.compiledDocument() != null) {
                        int pageIndex = context.compiledPage() != null ? context.compiledPage().index() : (context.parentContext() != null && context.parentContext().compiledPage() != null ? context.parentContext().compiledPage().index() : -1);
                        context.compiledDocument().dependencyGraph().addDependency(
                                fullPath,
                                context.node() instanceof NTxNode ? (NTxNode) context.node() : null,
                                pageIndex
                        );
                    }
                    NOptional<NTxVar> fv = context.getVar(fullPath);
                    if (fv.isPresent()) {
                        return fv.get().get();
                    }
                }
                return NElement.ofNull();
            }
        }
        context.engine().log().log(NMsg.ofC("unsupported operator %s in %s", elem.asOperator().get().fixity(), NTxUtils.snippet(elem)).asError(), NTxUtils.sourceOf(context.node()));
        return NElement.ofNull();
    }

    private NElement[] interpretAsArrayItems_interval(NElement c, NElement step) {
        if (c.type() == NElementType.FLAT_EXPR) {
            // TSON keeps operator sequences flat ([1 -> 5] holds the flat expr 1,->,5)
            NElement r = ((NFlatExprElement) c).reshape();
            if (r.type() != NElementType.FLAT_EXPR) {
                c = r;
            }
        }
        if (c.isBinaryOperator()
                && c.asBinaryOperator().get().operatorSymbol() == NOperatorSymbol.MINUS_GT) {
            NBinaryOperatorElement g = c.asBinaryOperator().get();
            NElement f = eval(g.firstOperand());
            NElement s = eval(g.secondOperand());
            return step == null ? NTxEvalUtils.evalInterval(f, s) : NTxEvalUtils.evalInterval(f, s, step);
        }
        return null;
    }

}
