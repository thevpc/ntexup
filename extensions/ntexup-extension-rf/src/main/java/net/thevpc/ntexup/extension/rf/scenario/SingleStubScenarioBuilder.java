package net.thevpc.ntexup.extension.rf.scenario;

import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.rf.chart.ChartProps;
import net.thevpc.ntexup.extension.rf.chart.ComplexLiteral;
import net.thevpc.ntexup.extension.rf.chart.SmithCircles;
import net.thevpc.ntexup.extension.rf.math.Complex;
import net.thevpc.ntexup.extension.rf.math.MatchingSolvers;
import net.thevpc.ntexup.extension.rf.math.SingleStubSolution;
import net.thevpc.ntexup.extension.rf.math.StubMath;

import java.util.List;

/**
 * {@code smith-single-stub} — animated single-stub matching.
 *
 * <pre>
 *   smith-single-stub(znL:"2" stub:"short" solution:1 position:"shunt")
 *   smith-single-stub(zL:"100+j50" stub:"open" solution:2)
 * </pre>
 */
public class SingleStubScenarioBuilder extends AbstractScenarioBuilder {

    @Override
    protected String id() {
        return "smith-single-stub";
    }

    @Override
    protected String[] specificParams() {
        return new String[]{"z-l", "zn-l", "y-l", "yn-l", "stub", "stub-position", "solution", "show-both"};
    }

    @Override
    protected ScenarioModel buildModel(NTxRendererContext rc) {
        double z0 = z0(rc);
        Complex zL = loadZ(rc, z0);
        Complex yL = zL.inv();
        MatchingSolvers.StubPosition position = position(rc);
        StubMath.StubType stubType = stubType(rc);
        boolean shunt = position == MatchingSolvers.StubPosition.SHUNT;
        Complex valueLoad = shunt ? yL : zL;
        List<SingleStubSolution> solutions = MatchingSolvers.singleStub(valueLoad, position, stubType);
        ScenarioModel m = new ScenarioModel("single-stub")
                .title(ChartProps.string(rc, "title",
                        ChartProps.msg(rc, shunt ? "rf.single-stub.title.shunt" : "rf.single-stub.title.series")))
                .subtitle(ChartProps.string(rc, "subtitle",
                        ChartProps.msg(rc, shunt ? "rf.single-stub.subtitle.shunt" : "rf.single-stub.subtitle.series", ComplexLiteral.format(shunt ? yL : zL))));
        if (solutions.isEmpty()) {
            m.step(ChartProps.msg(rc, "rf.scenario.no-solution.title"), ChartProps.msg(rc, "rf.single-stub.none.text"), 1);
            m.add(ScenarioItem.text(1, new Complex(0.0, 0.0), ChartProps.msg(rc, "rf.scenario.no-solution")));
            return m;
        }
        SingleStubSolution sol = solutions.get(Math.min(solutions.size(), solutionIndex(rc, solutions.size())) - 1);
        Complex gZ = gammaZ(zL);
        Complex gY = gammaY(yL);
        Complex gStart = shunt ? gY : gZ;
        Complex gAt = shunt ? gammaY(sol.valueAtStub()) : gammaZ(sol.valueAtStub());
        SmithCircles.Circle vswr = SmithCircles.gammaCircle(gStart.abs());
        double len = sol.stubLengthWavelengths();

        int step = 1;
        m.step(ChartProps.msg(rc, "rf.scenario.load"), ChartProps.msg(rc, "rf.single-stub.load.text", ComplexLiteral.format(zL.mul(z0), "\u03a9")), 1.2);
        m.add(ScenarioItem.point(step, gZ).label("Z_L").badge());
        m.add(ScenarioItem.circle(step, vswr).dashed(true).color("muted"));
        m.key("z-l", gZ);

        if (shunt) {
            step++;
            m.step(ChartProps.msg(rc, "rf.single-stub.admittance.title"),
                    ChartProps.msg(rc, "rf.single-stub.admittance.text"),
                    1.2);
            m.add(ScenarioItem.circle(step, SmithCircles.gCircle(yL.re())).dashed(true).color("g"));
            m.add(ScenarioItem.text(step, new Complex(0.62, -0.42),
                    "g = " + f(yL.re(), 3)));
            m.key("y-l", gY);
        }
        step++;
        int rotateStep = step;
        m.step(ChartProps.msg(rc, "rf.single-stub.rotate.title"),
                ChartProps.msg(rc, "rf.single-stub.rotate.text", pct(sol.distanceWavelengths())), 1.5);
        m.add(ScenarioItem.circle(step, SmithCircles.gCircle(1.0)).dashed(true).color("highlight"));
        m.add(ScenarioItem.arc(step, vswr, gStart, gAt).direction("cw").color("highlight").arrow(true).badge());
        m.add(ScenarioItem.point(step, gAt).label(ChartProps.msg(rc, "rf.single-stub.rotate.after")));
        m.key("atStub", gAt);

        step++;
        int stubStep = step;
        m.step(ChartProps.msg(rc, stubType == StubMath.StubType.SHORT ? "rf.single-stub.stub.short" : "rf.single-stub.stub.open"),
                ChartProps.msg(rc, "rf.single-stub.stub.text", shunt ? "g" : "r"), 1.5);
        if (shunt) {
            String dir = sol.stubValue() >= 0 ? "cw" : "ccw";
            m.add(ScenarioItem.arc(step, SmithCircles.gCircle(1.0), gAt, Complex.ZERO)
                    .direction(dir).color("accent").arrow(true).badge());
        } else {
            String dir = sol.stubValue() >= 0 ? "ccw" : "cw";
            m.add(ScenarioItem.arc(step, SmithCircles.rCircle(1.0), gAt, Complex.ZERO)
                    .direction(dir).color("accent").arrow(true).badge());
        }
        m.add(ScenarioItem.text(step, new Complex(0.58, 0.32),
                (shunt ? "b = " : "x = ") + f(sol.stubValue(), 4) + "   l = " + pct(len) + " λ"));

        step++;
        m.step(ChartProps.msg(rc, "rf.scenario.matched"), "Γ = 0, VSWR = 1.", 1.4);
        m.add(ScenarioItem.point(step, Complex.ZERO).label("Γ=0").badge());
        m.key("final", Complex.ZERO);

        if (ChartProps.bool(rc, "show-both", false) && solutions.size() > 1) {
            SingleStubSolution other = solutions.get(0) == sol ? solutions.get(1) : solutions.get(0);
            Complex gOther = shunt ? gammaY(other.valueAtStub()) : gammaZ(other.valueAtStub());
            m.add(ScenarioItem.arc(rotateStep, vswr, gStart, gOther).direction("cw").color("muted").dashed(true).progressive(false));
            m.add(ScenarioItem.arc(stubStep, shunt ? SmithCircles.gCircle(1.0) : SmithCircles.rCircle(1.0),
                    gOther, Complex.ZERO).direction(shunt ? (other.stubValue() >= 0 ? "cw" : "ccw")
                    : (other.stubValue() >= 0 ? "ccw" : "cw")).color("muted").dashed(true).progressive(false));
            m.footer(ChartProps.msg(rc, "rf.single-stub.solution2", pct(other.distanceWavelengths()), pct(other.stubLengthWavelengths())));
        }

        m.footer("d = " + pct(sol.distanceWavelengths()) + " λ");
        m.footer((shunt ? "b" : "x") + " = " + f(sol.stubValue(), 4));
        m.footer(ChartProps.msg(rc, stubType == StubMath.StubType.SHORT ? "rf.single-stub.length.short" : "rf.single-stub.length.open", pct(len)));
        m.footer("|Γ| = 0   VSWR = 1");
        return m;
    }
}
