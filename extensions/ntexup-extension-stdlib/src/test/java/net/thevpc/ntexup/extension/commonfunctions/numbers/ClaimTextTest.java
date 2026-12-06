package net.thevpc.ntexup.extension.commonfunctions.numbers;

import net.thevpc.ntexup.api.eval.NTxFunctionArg;
import net.thevpc.ntexup.api.eval.NTxFunctionCallContext;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import java.lang.reflect.Proxy;
import static org.junit.jupiter.api.Assertions.*;

class ClaimTextTest {
    @BeforeAll static void init() { Nuts.require(); }

    private String render(NElement value, String condition, int expectedBranch) {
        NElement[] values = {value, NElement.ofString(condition), NElement.ofString("PASS @v2%"),
                NElement.ofString("FAIL @v2%"), NElement.ofString("UNAVAILABLE")};
        NTxFunctionCallContext ctx = (NTxFunctionCallContext) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class[]{NTxFunctionCallContext.class}, (p,m,a) -> {
                    if (m.getName().equals("size")) return values.length;
                    if (m.getName().equals("arg")) {
                        int i = (Integer) a[0];
                        return Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{NTxFunctionArg.class}, (q,n,b) -> {
                            if (n.getName().equals("eval")) {
                                if (i >= 2) assertEquals(expectedBranch, i, "unselected text must not be evaluated");
                                return values[i];
                            }
                            throw new UnsupportedOperationException(n.getName());
                        });
                    }
                    throw new UnsupportedOperationException(m.getName());
                });
        return new NTxFunctionClaimText().invoke(ctx).asStringValue().get();
    }
    @Test void strictOnePercentThreshold() {
        assertEquals("PASS 0.99%", render(NElement.ofDouble(0.99), "<1", 2));
        assertEquals("FAIL 1.00%", render(NElement.ofDouble(1), "<1", 3));
        assertEquals("FAIL 1.20%", render(NElement.ofDouble(1.2), "<1", 3));
    }
    @Test void unavailableNeverPasses() {
        for (NElement e : new NElement[]{NElement.ofNull(), NElement.ofString(""),
                NElement.ofDouble(Double.NaN), NElement.ofDouble(Double.POSITIVE_INFINITY),
                NElement.ofDouble(Double.NEGATIVE_INFINITY)}) {
            assertEquals("UNAVAILABLE", render(e, "!=0", 4));
        }
    }
    @Test void nestedMetricIsDeferredDuringEarlyCompilation() {
        NElement nested = NElementReader.ofTson().read("spread-pct(a, b)");
        if (nested.isFragment()) nested = nested.asFragment().get().children().get(0);
        assertEquals(net.thevpc.nuts.elem.NElementType.NAMED_TUPLE, nested.type());
        NElement call = NElementReader.ofTson().read("claim-text(spread-pct(a, b), '<1', 'pass', 'fail', 'unavailable')");
        if (call.isFragment()) call = call.asFragment().get().children().get(0);
        final NElement metric = nested;
        final NElement deferred = call;
        NElement[] values = {metric, NElement.ofString("<1"), NElement.ofString("pass"),
                NElement.ofString("fail"), NElement.ofString("unavailable")};
        NTxFunctionCallContext ctx = (NTxFunctionCallContext) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class[]{NTxFunctionCallContext.class}, (proxy, method, args) -> {
                    if (method.getName().equals("size")) return values.length;
                    if (method.getName().equals("callExpression")) return deferred;
                    if (method.getName().equals("arg")) {
                        int index = (Integer) args[0];
                        return Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{NTxFunctionArg.class},
                                (p2, m2, a2) -> {
                                    if (m2.getName().equals("eval")) return values[index];
                                    throw new UnsupportedOperationException(m2.getName());
                                });
                    }
                    throw new UnsupportedOperationException(method.getName());
                });
        assertEquals(deferred, new NTxFunctionClaimText().invoke(ctx));
    }

    @Test void casesRejectsNonFiniteComparisons() {
        for (double v : new double[]{Double.NaN, Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY}) {
            for (String op : new String[]{"!=0", "<1", ">0", "<=1", ">=0", "==0", "0..1"}) {
                assertEquals(false, NTxFunctionCases.matches(op, v), op);
            }
        }
        assertEquals(true, NTxFunctionCases.matches("nan", Double.NaN));
    }
}
