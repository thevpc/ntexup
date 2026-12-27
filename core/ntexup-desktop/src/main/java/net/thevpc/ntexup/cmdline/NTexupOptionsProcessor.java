package net.thevpc.ntexup.cmdline;

import com.formdev.flatlaf.FlatLightLaf;
import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.engine.NTxTemplateFilter;
import net.thevpc.ntexup.api.engine.NTxTemplateInfo;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRenderer;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxPdfMode;
import net.thevpc.ntexup.cmdline.options.*;
import net.thevpc.ntexup.engine.eval.NTxGitHelper;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.repo.NTxPortabilityTool;
import net.thevpc.ntexup.engine.repo.NTxSourceArchive;
import net.thevpc.ntexup.engine.repo.RepoBuilderTool;
import net.thevpc.ntexup.engine.renderer.dump.DumpDocumentRenderer;
import net.thevpc.ntexup.engine.renderer.htmlstatic.HtmlStaticDocumentRenderer;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.ntexup.main.MainFrame;
import net.thevpc.ntexup.player.swing.PaintStreamContainer;
import net.thevpc.ntexup.player.swing.SwingNtxpPlayer;
import net.thevpc.ntexup.util.NTexupUtils;
import net.thevpc.nuts.artifact.NId;
import net.thevpc.nuts.command.NExecutionException;
import net.thevpc.nuts.platform.NSysEditorFamily;
import net.thevpc.nuts.command.NSysEditorSupportCmd;
import net.thevpc.nuts.io.*;
import net.thevpc.nuts.core.NSession;
import net.thevpc.nuts.swing.NSwingUtils;
import net.thevpc.nuts.text.*;
import net.thevpc.nuts.mon.NChronometer;
import net.thevpc.nuts.util.NValidationException;
import net.thevpc.nuts.util.*;

import java.awt.GraphicsEnvironment;
import java.util.*;

public class NTexupOptionsProcessor {

    private static class Info {
        Options options;
        NTxEngine engine;
        /** the viewer's own engine when render targets run next to it ; else {@link #engine} */
        NTxEngine viewerEngine;
        MainFrame mainFrame;
    }

    public void process(Options options) {
        if (isArchiveViewer(options)) {
            if (!options.targets().isEmpty()) {
                throw new NExecutionException(NMsg.ofC("an .ntxp archive supports playback only. Use the source deck for exports"), null, 1);
            }
            play(options.source);
            return;
        }
        process(options, new DefaultNTxEngine());
    }

    private static boolean isArchiveViewer(Options options) {
        return options.source != null && options.source.name().toLowerCase(Locale.ROOT).endsWith(".ntxp") && !options.source.isDirectory()
                && options.contains(Action.SHOW_DOCUMENT);
    }

    private static void play(NPath path) {
        if (!path.isFile()) {
            throw new NExecutionException(NMsg.ofC("ntexup play: file not found or not a regular file: %s", path), null, 1);
        }
        PaintStreamContainer archive;
        try {
            archive = PaintStreamContainer.open(path);
        } catch (RuntimeException ex) {
            throw new NExecutionException(NMsg.ofC("ntexup play: cannot read %s: %s", path, ex.getMessage()), ex, 1);
        }
        try {
            if (GraphicsEnvironment.isHeadless()) {
                throw new NExecutionException(NMsg.ofC("ntexup play: playback requires a graphical display"), null, 1);
            }
            NSwingUtils.setSharedWorkspaceInstance();
            NTexupUtils.runUiAndWait(() -> {
                FlatLightLaf.setup();
                SwingNtxpPlayer.open(archive).show();
            });
        } catch (RuntimeException | Error ex) {
            archive.close();
            throw ex;
        }
    }

    public void process(Options options, NTxEngine engine) {

        Info info = new Info();
        info.options = options;
        info.engine = engine;
        info.viewerEngine = engine;
        for (NMsg w : options.parseWarnings) {
            engine.log().log(w);
        }
        if (options.gitProvider != null) {
            engine.setEnv(NTxGitHelper.CONFIG_GIT_PROVIDER, options.gitProvider);
        }
        applyInitialVars(options, engine);
        if (options.contains(Action.DUMP)) {
            engine.dump();
        }
        if (options.contains(Action.LIST_TEMPLATES)) {
            runActionListTemplates(options, engine);
        }
        if (options.contains(Action.BUILD_REPO)) {
            runActionBuildRepo(options, engine);
        }
        if (options.contains(Action.NORMALIZE)) {
            runActionNormalize(options, engine);
        }
        if (options.contains(Action.PORTABLE)) {
            runActionPortable(options, engine);
        }
        EditorActionOptions editor = options.get(EditorActionOptions.class);
        if (editor != null) {
            NSysEditorSupportCmd.of()
                    .source(NPath.of("https://github.com/thevpc/ntexup/raw/refs/heads/main/documentation/integration/ntx-support"))
                    .languageId("ntexup")
                    .languageName("NTexUp")
                    .languageVersion("1.0.0")
                    .fileExtension("ntx")
                    .fileName("*.ntx")
                    .addEditorFamilies(editor.getSyntaxInfo().toArray(new NSysEditorFamily[0]))
                    .run();
        }
        if (options.contains(Action.NEW)) {
            runActionNew(info);
        }
        // the viewer starts first and does not block (its window loads the document
        // asynchronously) ; the render targets then run in command line order. The
        // viewer gets its own engine so that both never share one engine's state
        List<GenerateActionOptions> targets = options.targets();
        boolean viewer = options.contains(Action.SHOW_DOCUMENT) || options.contains(Action.SHOW_FRAME);
        boolean viewerSkipped = viewer && !targets.isEmpty() && GraphicsEnvironment.isHeadless();
        boolean viewerOpen = false;
        if (viewerSkipped) {
            engine.log().log(NMsg.ofC("the screen viewer needs a display : rendering the other targets only").asError());
        }
        if (viewer && !viewerSkipped) {
            if (!targets.isEmpty()) {
                info.viewerEngine = newViewerEngine(options);
            }
            runActionShowFrame(info);
            if (options.contains(Action.SHOW_DOCUMENT)) {
                runActionOpenInViewer(info);
                viewerOpen = true;
            }
        }
        if (!targets.isEmpty()) {
            runTargets(targets, options.sourceOrCurrentFolder(), info, viewerOpen);
        }
        if (viewerSkipped) {
            throw new NExecutionException(
                    NMsg.ofC("ntexup: the screen viewer needs a display ; the other targets were rendered"), null, 1);
        }
    }

    private NTxEngine newViewerEngine(Options options) {
        NTxEngine e = new DefaultNTxEngine();
        if (options.gitProvider != null) {
            e.setEnv(NTxGitHelper.CONFIG_GIT_PROVIDER, options.gitProvider);
        }
        applyInitialVars(options, e);
        return e;
    }

    /**
     * {@code --var-NAME=VALUE} acts as if the document began with
     * {@code NAME = VALUE}: a later {@code NAME = ...} replaces it, {@code NAME := ...}
     * keeps it. VALUE is read as a
     * TSON expression ({@code 1.0mm}, {@code 3}, {@code "a b"}, {@code red}) ; text
     * that is not a single TSON value is taken as a plain string.
     */
    static void applyInitialVars(Options options, NTxEngine engine) {
        for (java.util.Map.Entry<String, String> v : options.vars.entrySet()) {
            engine.setInitialVar(v.getKey(), parseVarValue(v.getValue()));
        }
    }

    static net.thevpc.nuts.elem.NElement parseVarValue(String text) {
        if (text == null) {
            return net.thevpc.nuts.elem.NElement.ofString("");
        }
        try {
            net.thevpc.nuts.elem.NElement e = net.thevpc.nuts.elem.NElementReader.ofTson().read(text);
            if (e != null && e.isFragment()) {
                java.util.List<net.thevpc.nuts.elem.NElement> c = e.asFragment().get().children();
                e = c.size() == 1 ? c.get(0) : null;
            }
            if (e != null) {
                return e;
            }
        } catch (Exception ignored) {
            // not TSON : plain string
        }
        return net.thevpc.nuts.elem.NElement.ofString(text);
    }

    private void runActionShowFrame(Info info) {
        if (info.mainFrame == null) {
            NSwingUtils.setSharedWorkspaceInstance();
            FlatLightLaf.setup();
            info.mainFrame = new MainFrame(info.viewerEngine);
            info.mainFrame.setAppMode(true);
        }
        ShowFrameActionOptions showFrameActionOptions = info.options.getOrCreate(ShowFrameActionOptions.class);
        if (showFrameActionOptions != null && showFrameActionOptions.viewLog) {
            info.mainFrame.getService().showDebug();
        }
        if(false){
            info.mainFrame.displayFrame();
        }
    }

    private void runActionListTemplates(Options options, NTxEngine engine) {
        NTxTemplateInfo[] templates = engine.getTemplates();
        if (NSession.of().isPlainOut()) {
            int idLayoutWidth = Math.max(Arrays.stream(templates).mapToInt(x -> x.id().length()).max().orElse(0), 3);
            int nameLayoutWidth = Math.max(Arrays.stream(templates).mapToInt(x -> NStringUtils.strip(x.name()).length()).max().orElse(0), 3);
            for (NTxTemplateInfo template : templates) {
                NId id = NId.get(template.id()).orNull();
                if (id != null) {
                    NOut.println(NMsg.ofC("%-" + idLayoutWidth + "s %-" + nameLayoutWidth + "s %-3s %s",
                            id,
                            NMsg.ofStyledPrimary3(NStringUtils.strip(template.name())),
                            template.recommended() ? NMsg.ofStyledError(" (*)") : "",
                            NMsg.ofStyledPath(template.url())
                    ));
                } else {
                    NOut.println(NMsg.ofC("%-" + idLayoutWidth + "s %-" + nameLayoutWidth + "s %-3s %s",
                            NMsg.ofStyledPrimary1(template.id()),
                            NMsg.ofStyledPrimary3(NStringUtils.strip(template.name())),
                            template.recommended() ? NMsg.ofStyledError(" (*)") : "",
                            NMsg.ofStyledPath(template.url())
                    ));
                }
            }
        } else {
            NOut.println(templates);
        }
    }

    private void runActionBuildRepo(Options options, NTxEngine engine) {
        BuildRepoActionOptions bo = options.get(BuildRepoActionOptions.class);
        RepoBuilderTool tool = new RepoBuilderTool(engine.log(), bo.thumbnails ? engine : null);
        List<NPath> paths = new ArrayList<>(bo.paths);
        if (paths.isEmpty()) {
            paths.add(NPath.of("."));
        }
        for (NPath path : paths) {
            if (tool.buildRepository(path)) {
                engine.log().log(NMsg.ofC("repository built successfully at %s", path));
            }
        }
    }

    private void runActionNormalize(Options options, NTxEngine engine) {
        NormalizeActionOptions na = options.get(NormalizeActionOptions.class);
        List<NPath> paths = new ArrayList<>(na.paths);
        if (paths.isEmpty()) {
            paths.add(NPath.of("."));
        }
        NTxPortabilityTool tool = new NTxPortabilityTool();
        boolean dry = NSession.of().isDry();
        for (NPath path : paths) {
            NPath output = na.output;
            boolean archive = output != null && isSourceArchive(output.name());
            if (archive) {
                if (output.exists() && !na.force && !dry) {
                    throw new NIllegalArgumentException(NMsg.ofC(
                            "%s output '%s' already exists (use --force to overwrite)",
                            modeName(na.mode), output));
                }
                NPath temp = NPath.ofTempFolder();
                try {
                    NTxPortabilityTool.NormalizeResult r = tool.normalize(engine, path, temp, na.mode, dry);
                    NTxSourceArchive.write(temp, output, dry);
                    printNormalizeResult(r, output, na.mode, dry);
                } finally {
                    temp.deleteTree();
                }
            } else {
                if (output != null) {
                    NPath sourceRoot = path.normalize().toAbsolute().isDirectory()
                            ? path.normalize().toAbsolute()
                            : path.normalize().toAbsolute().parent();
                    if (output.normalize().toAbsolute().equals(sourceRoot)
                            || sourceRoot.startsWith(output.normalize().toAbsolute())) {
                        throw new NIllegalArgumentException(NMsg.ofC(
                                "%s output '%s' must not be the project folder or one of its parents",
                                modeName(na.mode), output));
                    }
                    if (output.exists() && !output.list().isEmpty()) {
                        if (!na.force) {
                            throw new NIllegalArgumentException(NMsg.ofC(
                                    "%s output '%s' is not empty (use --force to overwrite)",
                                    modeName(na.mode), output));
                        }
                        if (!dry) {
                            output.deleteTree();
                        }
                    }
                }
                NTxPortabilityTool.NormalizeResult r = tool.normalize(engine, path, output, na.mode, dry);
                printNormalizeResult(r, output == null ? path : output, na.mode, dry);
            }
        }
    }

    private static boolean isSourceArchive(String name) {
        return name != null && (name.endsWith(".zip") || name.endsWith(".ntxb") || name.endsWith(".ntxn"));
    }

    private static String modeName(NTxPortabilityTool.Mode mode) {
        return mode == NTxPortabilityTool.Mode.BUNDLE ? "ntxb" : "ntxn";
    }

    private void printNormalizeResult(NTxPortabilityTool.NormalizeResult r, NPath target,
                                      NTxPortabilityTool.Mode mode, boolean dry) {
        NOut.println(NMsg.ofC("%s%s %s : %s copied, %s rewritten, %s warning(s)",
                dry ? "would " : "",
                mode == NTxPortabilityTool.Mode.BUNDLE ? "bundle" : "normalize",
                target, r.copied().size(), r.rewritten().size(), r.warnings().size()));
        for (String s : r.copied()) {
            NOut.println(NMsg.ofC("  %s %s", dry ? "would copy    " : "copied    ", s));
        }
        for (String s : r.rewritten()) {
            NOut.println(NMsg.ofC("  %s %s", dry ? "would rewrite " : "rewritten ", s));
        }
        for (NTxPortabilityTool.Issue w : r.warnings()) {
            NOut.println(NMsg.ofC("  warning   %s", w));
        }
        if (r.hasErrors()) {
            throw new NExecutionException(
                    NMsg.ofC("ntexup: %s could not complete; see the errors above", modeName(mode)), null, 1);
        }
    }

    private void runActionPortable(Options options, NTxEngine engine) {
        PortableActionOptions pa = options.get(PortableActionOptions.class);
        List<NPath> paths = new ArrayList<>(pa.paths);
        if (paths.isEmpty()) {
            paths.add(NPath.of("."));
        }
        NTxPortabilityTool tool = new NTxPortabilityTool();
        boolean failed = false;
        for (NPath path : paths) {
            NTxPortabilityTool.CheckResult r = tool.check(engine, path);
            if (r.isPortable()) {
                NOut.println(NMsg.ofC("portable : %s", path));
            } else {
                NOut.println(NMsg.ofC("not portable : %s", path));
            }
            for (NTxPortabilityTool.Issue issue : r.issues()) {
                NOut.println(NMsg.ofC("  %-7s [%s] %s", issue.isError() ? "error" : "warning",
                        issue.source(), issue.message()
                                + (issue.reference() == null ? "" : " : " + issue.reference())));
                if (issue.isError() || pa.strict) {
                    failed = true;
                }
            }
        }
        if (failed) {
            throw new NExecutionException(
                    NMsg.ofC("ntexup: the document is not portable; run 'ntexup normalize' to fix it"),
                    null, 1);
        }
    }

    /**
     * Compiles the source once and renders it for every target, while collecting every
     * warning/error the engine logs ; then prints a summary, optionally writes it as json
     * (--diagnostics=FILE) and fails with exit code 1 when errors were logged (or warnings,
     * with --strict). The engine keeps going after most errors, so without this a broken
     * deck "succeeds". A failing target does not stop the next ones.
     */
    private void runTargets(List<GenerateActionOptions> targets, NPath source, Info info, boolean viewerOpen) {
        NTxDiagnosticsCollector diagnostics = new NTxDiagnosticsCollector();
        info.engine.addLog(diagnostics);
        RuntimeException failure = null;
        try {
            List<NPath> outputs = new ArrayList<>();
            for (GenerateActionOptions t : targets) {
                outputs.add(resolveOutput(t, source));
            }
            checkOutputConflicts(targets, outputs);
            boolean hasRender = targets.stream().anyMatch(t -> !isSourceArchiveFormat(t.outputFormat));
            NTxCompiledDocument doc = null;
            if (hasRender) {
                doc = info.engine.loadDocument(source);
                if (doc.pages().isEmpty()) {
                    info.engine.log().log(NMsg.ofC("no pages to render : %s", source.normalize().toAbsolute()).asError());
                    doc = null;
                }
            }
            boolean dry = NSession.of().isDry();
            for (int i = 0; i < targets.size(); i++) {
                GenerateActionOptions t = targets.get(i);
                if (isSourceArchiveFormat(t.outputFormat)) {
                    try {
                        renderSourceTarget(t, outputs.get(i), source, info, dry, diagnostics);
                    } catch (RuntimeException ex) {
                        if (failure == null) {
                            failure = ex;
                        }
                        diagnostics.log(NMsg.ofC("%s : %s", formatName(t), ex).asError());
                    }
                } else if (doc != null) {
                    try {
                        renderTarget(t, outputs.get(i), source, doc, info, diagnostics);
                    } catch (RuntimeException ex) {
                        if (failure == null) {
                            failure = ex;
                        }
                        diagnostics.log(NMsg.ofC("%s : %s", formatName(t), ex).asError());
                    }
                }
            }
        } catch (RuntimeException ex) {
            failure = ex;
            diagnostics.log(NMsg.ofC("%s", ex).asError());
        } finally {
            info.engine.removeLog(diagnostics);
        }
        reportDiagnostics(diagnostics, info.options, failure, viewerOpen);
    }

    private static boolean isSourceArchiveFormat(OutputFormat f) {
        return f == OutputFormat.ZIP || f == OutputFormat.BUNDLE || f == OutputFormat.NORMALIZED;
    }

    /**
     * A source-archive target. {@code zip} packs the project as-is; {@code ntxb}
     * and {@code ntxn} normalize it first. Like {@code pdf}, these verbs always
     * write an output and never modify the source; the in-place transforms are the
     * explicit {@code bundle}/{@code normalize} verbs.
     */
    private void renderSourceTarget(GenerateActionOptions t, NPath resolved, NPath source, Info info,
                                    boolean dry, NTxDiagnosticsCollector diagnostics) {
        NChronometer ch = NChronometer.of();
        NPath projectRoot = localProjectRoot(source);
        if (t.outputFormat == OutputFormat.ZIP) {
            int n = NTxSourceArchive.write(projectRoot, resolved, dry);
            ch.stop();
            if (!dry) {
                diagnostics.addOutput(resolved);
            }
            info.engine.log().log(NMsg.ofC("%s : %s : %s file(s) in %s",
                    dry ? "would write" : "zipped", resolved.normalize().toAbsolute(), n, ch).asInfo()
                    .withDurationMillis(ch.durationMs()));
            return;
        }
        NTxPortabilityTool.Mode mode = t.outputFormat == OutputFormat.BUNDLE
                ? NTxPortabilityTool.Mode.BUNDLE
                : NTxPortabilityTool.Mode.NORMALIZED;
        NPath temp = NPath.ofTempFolder();
        try {
            NTxPortabilityTool.NormalizeResult r = new NTxPortabilityTool()
                    .normalize(info.engine, source, temp, mode, dry);
            NTxSourceArchive.write(temp, resolved, dry);
            logNormalizeWarnings(info.engine, r);
            ch.stop();
            if (!dry) {
                diagnostics.addOutput(resolved);
            }
            info.engine.log().log(NMsg.ofC("%s %s : %s copied, %s rewritten in %s",
                    dry ? "would write" : "wrote",
                    resolved.normalize().toAbsolute(), r.copied().size(), r.rewritten().size(), ch).asInfo()
                    .withDurationMillis(ch.durationMs()));
        } finally {
            temp.deleteTree();
        }
    }

    private static NPath localProjectRoot(NPath source) {
        NPath abs = source.normalize().toAbsolute();
        if (abs.isDirectory()) {
            return abs;
        }
        if (abs.isRegularFile()) {
            return abs.parent();
        }
        throw new NIllegalArgumentException(NMsg.ofC(
                "source archives need a local project folder, got '%s'", source));
    }

    private static void logNormalizeWarnings(NTxEngine engine, NTxPortabilityTool.NormalizeResult r) {
        for (NTxPortabilityTool.Issue w : r.warnings()) {
            engine.log().log(NMsg.ofC("%s", w).asWarning());
        }
    }

    private void reportDiagnostics(NTxDiagnosticsCollector diagnostics, Options options, RuntimeException failure, boolean viewerOpen) {
        List<NTxDiagnosticsCollector.Diagnostic> errors = diagnostics.errors();
        List<NTxDiagnosticsCollector.Diagnostic> warnings = diagnostics.warnings();
        if (options.diagnosticsFile != null) {
            options.diagnosticsFile.mkParentDirs().writeString(diagnostics.toJson());
        }
        NOut.println(NMsg.ofC("ntexup: %s error(s), %s warning(s)", errors.size(), warnings.size()));
        List<NTxDiagnosticsCollector.Diagnostic> all = new ArrayList<>(errors);
        all.addAll(warnings);
        for (NTxDiagnosticsCollector.Diagnostic d : all) {
            NOut.println(NMsg.ofC("  %-7s [%s] %s", d.level, d.source, d.message));
        }
        if (!errors.isEmpty() || (options.strict && !warnings.isEmpty())) {
            if (viewerOpen) {
                // failing the process would close the viewer that was just opened
                NOut.println(NMsg.ofC("ntexup: the viewer stays open ; no failing exit code is set"));
                return;
            }
            throw new NExecutionException(
                    NMsg.ofC("ntexup finished with %s error(s) and %s warning(s)", errors.size(), warnings.size()),
                    failure, 1);
        }
    }

    /**
     * Where a target writes, before anything is rendered (no side effect). A null
     * {@link GenerateActionOptions#output} means the current folder.
     */
    private NPath resolveOutput(GenerateActionOptions t, NPath source) {
        String baseName = documentBaseName(source);
        NPath out = t.output;
        // a standard output folder keeps generated files out of the sources ; -o
        // is the only way to write somewhere else (including the current folder)
        NPath defaultRoot = NPath.of("target");
        NPath target = out == null ? defaultRoot : out;
        boolean intoFolder = out == null || t.outputDirectory;
        switch (t.outputFormat) {
            case CHECK:
                return null;
            case IMAGE:
                //a folder (pages are named after their number) or a file pattern
                return out == null ? target.resolve(baseName) : target;
            case DUMP:
                return intoFolder || target.isDirectory() ? target.resolve(baseName + ".tson") : target;
            case HTML:
                if (out == null) {
                    return defaultRoot.resolve("html").toAbsolute();
                }
                return intoFolder ? target.resolve(baseName) : target;
            case HTML_STATIC:
            case NTXP: {
                //a folder export is a directory (or a zip of one), a standalone export is
                //one html file and a container is one ntxp file. Only what the user typed
                //(-o dir/) says 'container' for a bundle : testing the target for
                //isDirectory() would make a second identical run nest one level deeper
                //than the first, because the first run created that directory. A single
                //file (container or standalone html), on the other hand, can only go
                //inside an existing directory
                boolean ntxp = t.outputFormat == OutputFormat.NTXP;
                boolean singleFile = ntxp || t.htmlStandalone;
                boolean into = intoFolder || (singleFile && target.isDirectory());
                if (ntxp) {
                    return namedTarget(target, into, baseName, ".ntxp");
                }
                if (t.htmlStandalone) {
                    return namedTarget(target, into, baseName, ".html", ".zip");
                }
                return into ? target.resolve(baseName) : target;
            }
            case ZIP:
                return namedTarget(target, intoFolder || target.isDirectory(), baseName, ".zip");
            case BUNDLE:
                return namedTarget(target, intoFolder || target.isDirectory(), baseName, ".ntxb", ".ntxb", ".zip");
            case NORMALIZED:
                return namedTarget(target, intoFolder || target.isDirectory(), baseName, ".ntxn", ".ntxn", ".zip");
            case PDF:
            default:
                return namedTarget(target, intoFolder || target.isDirectory(), baseName, ".pdf");
        }
    }

    /**
     * Two targets writing the same file would silently overwrite one another : fail
     * before rendering anything. Image targets may share a folder.
     */
    private void checkOutputConflicts(List<GenerateActionOptions> targets, List<NPath> outputs) {
        Map<NPath, GenerateActionOptions> seen = new HashMap<>();
        for (int i = 0; i < targets.size(); i++) {
            GenerateActionOptions t = targets.get(i);
            NPath o = outputs.get(i);
            if (o == null || t.outputFormat == OutputFormat.IMAGE) {
                continue;
            }
            NPath key = o.normalize().toAbsolute();
            GenerateActionOptions other = seen.put(key, t);
            if (other != null) {
                throw new NIllegalArgumentException(NMsg.ofC(
                        "%s and %s would both write %s ; give one of them its own -o", formatName(other), formatName(t), key));
            }
        }
    }

    private static String formatName(GenerateActionOptions t) {
        switch (t.outputFormat) {
            case HTML_STATIC:
                return t.htmlStandalone ? "html-standalone" : "html-folder";
            case BUNDLE:
                return "ntxb";
            case NORMALIZED:
                return "ntxn";
            default:
                return t.outputFormat.name().toLowerCase();
        }
    }

    private void renderTarget(GenerateActionOptions t, NPath output, NPath source, NTxCompiledDocument doc, Info info, NTxDiagnosticsCollector diagnostics) {
        NChronometer ch = NChronometer.of();
        NTxDocumentStreamRendererConfig renderConfig = createStreamRendererConfig(t);
        List<Integer> pages = t.pages == null ? new ArrayList<>() : t.pages;
        if (t.outputFormat == OutputFormat.CHECK) {
            // Plain checks can use thumbnails. Layout checks need enough pixels
            // to distinguish font rounding from real overflow at slide scale.
            if (renderConfig.getDpi() <= 0) {
                renderConfig.setDpi(t.checkLayout ? 96 : 24);
            }
            ImageDocumentRenderer checker = (ImageDocumentRenderer) info.engine.newImageRenderer().get();
            checker.setStreamRendererConfig(renderConfig);
            checker.setProperty(ImageDocumentRenderer.PROP_PAGES, pages);
            if (t.checkLayout) {
                var allPages = doc.pages();
                checker.setLayoutIssueListener((page, issue) -> {
                    Object pageSource = allPages.get(page - 1).source();
                    diagnostics.logLayoutIssue(issue, pageSource instanceof NTxSource file ? file : null);
                });
            }
            int n = checker.renderImages(doc).size();
            ch.stop();
            info.engine.log().log(NMsg.ofC("checked %s page(s) of %s in %s", n, source.normalize().toAbsolute(), ch).asInfo());
            return;
        }
        NTxDocumentStreamRenderer renderer;
        switch (t.outputFormat) {
            case DUMP: {
                renderer = info.engine.newStreamRenderer("dump").get();
                renderer.setProperty(DumpDocumentRenderer.PROP_PAGES, pages);
                renderer.setProperty(DumpDocumentRenderer.PROP_LEVEL, t.dumpLevel);
                if (t.dumpWithImage) {
                    renderer.setProperty(DumpDocumentRenderer.PROP_WITH_IMAGE, Boolean.TRUE);
                }
                if (t.dumpStyles) {
                    if (t.dumpNoInfos) {
                        throw new NIllegalArgumentException(NMsg.ofC("--dump-styles requires layout information. Remove --dump-no-infos"));
                    }
                    renderer.setProperty(DumpDocumentRenderer.PROP_STYLES, Boolean.TRUE);
                }
                if (t.dumpNoInfos) {
                    renderer.setProperty(DumpDocumentRenderer.PROP_INFOS, Boolean.FALSE);
                }
                break;
            }
            case IMAGE: {
                renderer = info.engine.newImageRenderer().get();
                renderer.setProperty(ImageDocumentRenderer.PROP_PAGES, pages);
                renderer.setProperty(ImageDocumentRenderer.PROP_FORMAT, t.imageFormat);
                renderer.setProperty(ImageDocumentRenderer.PROP_LABELS, t.pageLabels);
                break;
            }
            case HTML: {
                renderer = info.engine.newHtmlRenderer().get();
                break;
            }
            case HTML_STATIC:
            case NTXP: {
                //an ntxp container holds html-static paint streams, so it takes the same knobs
                boolean htmlStatic = t.outputFormat == OutputFormat.HTML_STATIC;
                renderer = info.engine.newStreamRenderer(htmlStatic ? "html-static" : "ntxp").get();
                if (t.htmlWidth != null && t.htmlWidth > 0) {
                    renderer.setProperty(HtmlStaticDocumentRenderer.PROP_WIDTH, t.htmlWidth);
                }
                if (t.htmlNoAnimate) {
                    renderer.setProperty(HtmlStaticDocumentRenderer.PROP_ANIMATE, Boolean.FALSE);
                }
                if (htmlStatic && t.htmlStandalone) {
                    renderer.setProperty(HtmlStaticDocumentRenderer.PROP_STANDALONE, Boolean.TRUE);
                }
                if (htmlStatic && t.htmlNoMinify) {
                    //only the html bundle ships a player ; a container ships no javascript to minify
                    renderer.setProperty(HtmlStaticDocumentRenderer.PROP_MINIFY, Boolean.FALSE);
                }
                break;
            }
            case PDF:
            default: {
                renderer = info.engine.newPdfRenderer().get();
                break;
            }
        }
        renderer.setStreamRendererConfig(renderConfig);
        if (t.outputFormat == OutputFormat.IMAGE && (t.output == null || t.outputDirectory)) {
            output.mkdirs();
        } else {
            NPath parent = output.toAbsolute().parent();
            if (parent != null) {
                parent.mkdirs();
            }
        }
        renderer.setOutput(output);
        renderer.render(doc);
        diagnostics.addOutput(output);
        ch.stop();
        info.engine.log().log(NMsg.ofC("generated : %s in %s", output.normalize().toAbsolute(), ch).asInfo().withDurationMillis(ch.durationMs()));
    }

    /**
     * A single-file target keeps the name the user typed when it already ends in
     * one of the extensions this format may ship as, and otherwise takes the
     * document's base name with its own extension : -o deck writes deck.html,
     * -o deck.shrunk writes deck.shrunk.html, -o s.zip writes s.zip.
     */
    private static NPath namedTarget(NPath expectedOutput, boolean intoFolder, String baseName,
                                     String extension, String... acceptedExtensions) {
        if (intoFolder) {
            return expectedOutput.resolve(baseName + extension);
        }
        String name = expectedOutput.name();
        for (String accepted : acceptedExtensions) {
            if (name.endsWith(accepted)) {
                return expectedOutput;
            }
        }
        return name.endsWith(extension)
                ? expectedOutput
                : expectedOutput.resolveSibling(NPathRenameOptions.ofExtension(extension.substring(1)));
    }

    /**
     * A bundle folder is named after the document without its extension, the way
     * a pdf is : main.ntx exports to main/ rather than main.ntx/.
     */
    private static String documentBaseName(NPath document) {
        String name = document.name();
        if (document.isDirectory() || name.isEmpty() || name.equals(".") || name.equals("..")) {
            // a folder document is named after the folder itself, not after "." or ".."
            NPath abs = document.toAbsolute();
            name = abs.name();
            if (name.isEmpty() || name.equals(".") || name.equals("..")) {
                NPath parent = abs.parent();
                name = parent == null ? "" : parent.name();
            }
            return name.isEmpty() ? "document" : name;
        }
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) : name;
    }

    private NTxDocumentStreamRendererConfig createStreamRendererConfig(GenerateActionOptions t) {
        NTxDocumentStreamRendererConfig c = new NTxDocumentStreamRendererConfig();
        int dpi = t.dpi == null ? 0 : t.dpi;
        if (t.outputFormat == OutputFormat.PDF && !t.dpiOwn && t.pdfMode != NTxPdfMode.RASTER) {
            //a dpi inherited from an earlier target (image --dpi 96 pdf) is not meant for a vector pdf
            dpi = 0;
        }
        c.setDpi(dpi);
        c.setGridX(t.gridX == null ? 1 : t.gridX);
        c.setGridY(t.gridY == null ? 1 : t.gridY);
        NTxPdfMode pdfMode = t.pdfMode;
        if (pdfMode == null && t.dpiOwn && dpi > 0) {
            pdfMode = NTxPdfMode.RASTER;
        }
        if (pdfMode != null) {
            c.setPdfMode(pdfMode);
        }
        if (t.marginTop != null) {
            c.setMarginTop(t.marginTop);
        }
        if (t.marginBottom != null) {
            c.setMarginBottom(t.marginBottom);
        }
        if (t.marginLeft != null) {
            c.setMarginLeft(t.marginLeft);
        }
        if (t.marginRight != null) {
            c.setMarginRight(t.marginRight);
        }
        if (t.pageWidth != null) {
            c.setPageWidth(t.pageWidth);
        }
        if (t.pageHeight != null) {
            c.setPageHeight(t.pageHeight);
        }
        c.setOrientation(t.orientation);
        c.setShowPageNumber(t.showPageNumber);
        c.setExportSteps(t.exportSteps);
        c.setInkFile(t.inkFile);
        return c;
    }

    private void runActionNew(Info info) {
        if (info.mainFrame == null) {
            String templateUrl = info.options.get(NewActionOptions.class).templateUrl;
            if (info.options.get(NewActionOptions.class).paths.isEmpty()) {
                info.options.get(NewActionOptions.class).paths.add(NPath.of("."));
            }
            for (NPath f : info.options.get(NewActionOptions.class).paths) {
                if (info.engine.isNtxProject(f)) {
                    throw new NIllegalArgumentException(NMsg.ofC("unable to create ntexup project. Project file or folder already exists at %s", f.normalize().toAbsolute()));
                }
            }
            if (NBlankable.isBlank(templateUrl)) {
                NTxTemplateInfo[] templates = info.engine.getTemplates();
                NTextBuilder sb = NTextBuilder.of();
                sb.append("Enter template url. You can choose from the following :").newLine();
                for (int i = 0; i < templates.length; i++) {
                    NTxTemplateInfo template = templates[i];
                    sb.append(NMsg.ofC("[%-3s] %s %-25s : %s", NText.ofStyled("#" + (i + 1), NTextStyle.number()),
                                    template.recommended() ? NMsg.ofStyledError("*") : " ",
                                    NMsg.ofStyledPrimary1(template.id()), NMsg.ofStyledPath(template.url())))
                            .newLine();
                }
                String value = NIn.ask().forString(NMsg.ofC("%s", sb))
                        .validator((sval, a) -> {
                            return NTxTemplateFilter.of(templates).selectOneUrl(sval);
                        })
                        .value();
                if (value == null) {
                    throw new NValidationException(NMsg.ofC("Invalid template url: %s", value));
                }
                templateUrl = value;
            } else {
                templateUrl = NTxTemplateFilter.of(() -> info.engine.getTemplates()).selectOneUrl(templateUrl);
            }
            for (NPath f : info.options.get(NewActionOptions.class).paths) {
                info.engine.createProject(f, NBlankable.isBlank(templateUrl) ? null : NPath.of(templateUrl), x -> info.options.vars.get(x));
            }
        } else {
            if (info.options.get(NewActionOptions.class).paths.isEmpty()) {
                info.mainFrame.getService().showNewProject(null);
            } else {
                for (NPath path : info.options.get(NewActionOptions.class).paths) {
                    info.mainFrame.getService().showNewProject(path.toString());
                }
            }
        }
    }


    private void runActionOpenInViewer(Info info) {
        List<NPath> paths = new ArrayList<>();
        if (info.mainFrame == null) {
            runActionShowFrame(info);
        }

        if (info.options.get(ShowActionOptions.class) != null) {
            paths.addAll(info.options.get(ShowActionOptions.class).paths);
        }

        if (paths.isEmpty()) {
            //documentation and reopen name their own document ; show opens the source
            paths.add(info.options.sourceOrCurrentFolder());
        }

        for (NPath path : paths) {
            info.mainFrame.getService().openProject(path);
        }
    }


}
