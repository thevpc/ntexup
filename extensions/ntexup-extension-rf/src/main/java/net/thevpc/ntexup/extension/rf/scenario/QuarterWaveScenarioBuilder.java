package net.thevpc.ntexup.extension.rf.scenario;

import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.rf.chart.ChartProps;
import net.thevpc.ntexup.extension.rf.chart.ComplexLiteral;
import net.thevpc.ntexup.extension.rf.chart.SmithCircles;
import net.thevpc.ntexup.extension.rf.math.Complex;
import net.thevpc.ntexup.extension.rf.math.MatchingSolvers;
import net.thevpc.ntexup.extension.rf.math.QuarterWaveSolution;

import java.util.List;

/**
 * {@code smith-quarter-wave} — quarter-wave transformer design.
 *
 * <pre>
 *   smith-quarter-wave(zL:"100" z0:50)
 *   smith-quarter-wave(zL:"50+j30" solution:1)
 * </pre>
 */
public class QuarterWaveScenarioBuilder extends AbstractScenarioBuilder {

    @Override
    protected String id() {
        return "smith-quarter-wave";
    }

    @Override
    protected String[] specificParams() {
        return new String[]{"z-l", "zn-l", "solution"};
    }

    @Override
    protected ScenarioModel buildModel(NTxRendererContext rc) {
        double z0 = z0(rc);
        Complex zL = loadZ(rc, z0);
        List<QuarterWaveSolution> sols = MatchingSolvers.quarterWave(zL, z0);
        ScenarioModel m = new ScenarioModel("quarter-wave")
                .title(ChartProps.string(rc, "title", ChartProps.msg(rc, "rf.quarter-wave.title")))
                .subtitle(ChartProps.string(rc, "subtitle",
                        "Z_L = " + ComplexLiteral.format(zL.mul(z0), "\u03a9")));
        if (sols.isEmpty()) {
            m.step(ChartProps.msg(rc, "rf.quarter-wave.no-crossing.title"), ChartProps.msg(rc, "rf.quarter-wave.no-crossing.text"), 1);
            m.add(ScenarioItem.text(1, new Complex(0, 0), ChartProps.msg(rc, "rf.scenario.no-solution")));
            return m;
        }
        QuarterWaveSolution sol = sols.get(Math.min(sols.size(), solutionIndex(rc, sols.size())) - 1);
        Complex gZ = gammaZ(zL);
        Complex zAt = new Complex(sol.loadResistanceNormalized(), 0);
        Complex gAt = gammaZ(zAt);
        Complex zT = new Complex(sol.transformerImpedanceNormalized(), 0);
        Complex gT = gammaZ(zT);

        m.step(ChartProps.msg(rc, "rf.scenario.load"), ChartProps.msg(rc, "rf.quarter-wave.load.text"), 1.2);
        m.add(ScenarioItem.point(1, gZ).label("Z_L").badge());
        m.add(ScenarioItem.circle(1, SmithCircles.gammaCircle(gZ.abs())).dashed(true).color("muted"));
        m.key("z-l", gZ);

        m.step(ChartProps.msg(rc, "rf.quarter-wave.rotate.title"), ChartProps.msg(rc, "rf.quarter-wave.rotate.text", pct(sol.distanceWavelengths()), f(sol.loadResistanceNormalized(), 4)), 1.6);
        m.add(ScenarioItem.arc(2, SmithCircles.gammaCircle(gZ.abs()), gZ, gAt)
                .direction("cw").color("highlight").arrow(true).badge());
        m.add(ScenarioItem.point(2, gAt).label("R = " + f(sol.loadResistanceNormalized(), 3)));
        m.add(ScenarioItem.line(2, new Complex(-1, 0), new Complex(1, 0)).dashed(true).color("muted").progressive(false));
        m.key("realAxis", gAt);

        m.step(ChartProps.msg(rc, "rf.quarter-wave.section.title"), "Z_T = √(Z0·R) = " + f(sol.transformerImpedanceOhms(), 2)
                + " Ω.", 1.5);
        m.add(ScenarioItem.point(3, gT).label("Z_T").badge());
        m.add(ScenarioItem.line(3, gAt, gT).dashed(true).color("accent"));
        m.key("zt", gT);

        m.step(ChartProps.msg(rc, "rf.scenario.matched"), ChartProps.msg(rc, "rf.quarter-wave.matched.text"), 1.4);
        m.add(ScenarioItem.point(4, Complex.ZERO).label("Γ=0").badge());
        m.key("final", Complex.ZERO);

        m.footer("d = " + pct(sol.distanceWavelengths()) + " λ");
        m.footer("R = " + f(sol.loadResistanceNormalized(), 4) + " Z0 = "
                + f(sol.loadResistanceNormalized() * z0, 2) + " Ω");
        m.footer("Z_T = " + f(sol.transformerImpedanceOhms(), 2) + " Ω");
        return m;
    }
}
