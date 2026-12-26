package net.thevpc.ntexup.extension.progress.view;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValueByType;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.progress.model.NTxProgress;
import net.thevpc.ntexup.extension.progress.NTxProgressSkin;
import net.thevpc.ntexup.extension.progress.skin.NTxProgressSkinRegistry;
import net.thevpc.nuts.time.NDuration;

/**
 * progress-view: standalone presentational component.
 * No dependency on futures or registry — renders whatever progress-like state it is given.
 *
 * Parameters:
 *   value: number (0..1 or NaN)
 *   indeterminate: boolean
 *   eta: NDuration (optional)
 *   elapsed: NDuration (optional)
 *   skin: sandglass | progressbar | knob | text
 *   on-complete: hide | hold | fade-out
 *   position: coordinates or anchor keywords
 */
public class NTxProgressViewBuilder implements NTxNodeBuilder {

    private static final String[] SKIN_IDS = {"progressbar", "knob", "sandglass", "text"};

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext
                .id("progress-view")
                .parseParam()
                    .matchesNamedPair("value", "indeterminate", "eta", "elapsed", "skin", "on-complete")
                    .end()
                .renderComponent(this::render);
    }

    public void render(NTxRendererContext rendererContext) {
        NTxBounds2D bounds = rendererContext.selfBounds2D();

        // Read properties
        double value = NTxValueByType.getDouble(rendererContext, "value").orElse(Double.NaN);
        boolean indeterminate = NTxValueByType.getBoolean(rendererContext, "indeterminate").orElse(false);
        NDuration eta = readDuration(rendererContext, "eta");
        NDuration elapsed = readDuration(rendererContext, "elapsed");

        // Validate and clamp value
        value = NTxProgress.clampValue(value);

        // Build progress snapshot
        NTxProgress progress = new NTxProgress(value, indeterminate, eta, elapsed);

        // Static export: render a static frame (no animation)
        if (rendererContext.isPrint()) {
            renderSkin(rendererContext, bounds, progress, false);
            return;
        }

        // Animation tick for indeterminate mode: ask the hosting view for a frame;
        // the view owns a single throttled driver, and this is a no-op in static renders.
        if (indeterminate) {
            rendererContext.requestFrame();
        }

        // Completion handling
        if (!indeterminate && value >= 1.0) {
            switch (NTxValueByType.getStringOrName(rendererContext, "on-complete").orElse("hold")) {
                case "hide":
                    // Don't render at all
                    return;
                case "fade-out":
                    // Render with reduced alpha (simplified: just render at full for now)
                    break;
                case "hold":
                default:
                    break;
            }
        }

        renderSkin(rendererContext, bounds, progress, indeterminate);
    }

    private void renderSkin(NTxRendererContext rendererContext, NTxBounds2D bounds,
                            NTxProgress progress, boolean animating) {
        String skinId = NTxValueByType.getStringOrName(rendererContext, "skin").orElse("progressbar");
        NTxProgressSkin skin = NTxProgressSkinRegistry.getInstance().get(skinId);
        if (skin != null) {
            skin.render(rendererContext.graphics(), bounds, progress, animating);
        }
    }

    private NDuration readDuration(NTxRendererContext ctx, String name) {
        String value = NTxValueByType.getStringOrName(ctx, name).orNull();
        return value == null ? null : NDuration.of(value).orNull();
    }
}
