package net.thevpc.ntexup.cmdline;

import com.formdev.flatlaf.FlatLightLaf;
import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.engine.NTxTemplateFilter;
import net.thevpc.ntexup.api.engine.NTxTemplateInfo;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRenderer;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxPdfMode;
import net.thevpc.ntexup.cmdline.options.*;
import net.thevpc.ntexup.engine.eval.NTxGitHelper;
import net.thevpc.ntexup.engine.repo.NTxPortabilityTool;
import net.thevpc.ntexup.engine.repo.RepoBuilderTool;
import net.thevpc.ntexup.engine.renderer.dump.DumpDocumentRenderer;
import net.thevpc.ntexup.engine.renderer.htmlstatic.HtmlStaticDocumentRenderer;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.ntexup.main.MainFrame;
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

import java.util.*;
import java.util.stream.Collectors;

public class NTexupOptionsProcessor {

    private static class Info {
        Options options;
        Set<Action> visitedOptions;
        NTxEngine engine;
        MainFrame mainFrame;
    }

    public void process(Options options, NTxEngine engine) {

        Info info = new Info();
        info.options = options;
        info.visitedOptions = new HashSet<>();
        info.engine = engine;
        if (options.gitProvider != null) {
            engine.setEnv(NTxGitHelper.CONFIG_GIT_PROVIDER, options.gitProvider);
        }
        LinkedHashMap<Action, ActionOptions> optionsMap = options.actionOptions.stream().collect(Collectors.toMap(x -> x.action, x -> x, (v1, v2) -> v2, LinkedHashMap::new));

        if (optionsMap.remove(Action.DUMP) != null) {
            if (optionsMap.containsKey(Action.GENERATE)) {
                //rendered primitives dump is produced by the generate action itself
            } else if (info.visitedOptions.add(Action.DUMP)) {
                engine.dump();
            }
        }
        if (optionsMap.remove(Action.LIST_TEMPLATES) != null) {
            if (info.visitedOptions.add(Action.LIST_TEMPLATES)) {
                runActionListTemplates(options, engine);
            }
        }
        if (optionsMap.remove(Action.BUILD_REPO) != null) {
            if (info.visitedOptions.add(Action.BUILD_REPO)) {
                runActionBuildRepo(options, engine);
            }
        }
        if (optionsMap.remove(Action.NORMALIZE) != null) {
            if (info.visitedOptions.add(Action.NORMALIZE)) {
                runActionNormalize(options, engine);
            }
        }
        if (optionsMap.remove(Action.PORTABLE) != null) {
            if (info.visitedOptions.add(Action.PORTABLE)) {
                runActionPortable(options, engine);
            }
        }
        for (Map.Entry<Action, ActionOptions> a : new LinkedHashMap<>(optionsMap).entrySet()) {
            switch (a.getKey()) {
                case DUMP:
                case LIST_TEMPLATES:
                case BUILD_REPO:
                case NORMALIZE:
                case PORTABLE: {
                    //wil be handled later!
                    break;
                }
                case SHOW_FRAME: {
                    optionsMap.remove(a.getKey());
                    runActionShowFrame(info);
                    break;
                }
                case SHOW_HTML: {
                    optionsMap.remove(a.getKey());
                    runActionShowHtml(info);
                    break;
                }
                case NEW: {
                    optionsMap.remove(a.getKey());
                    runActionNew(info);
                    break;
                }
                case SHOW_DOCUMENT: {
                    optionsMap.remove(a.getKey());
                    runActionOpenInViewer(info);
                    break;
                }
                case GENERATE: {
                    optionsMap.remove(a.getKey());
                    runActionGenerate(info);
                    break;
                }
                case EDITOR: {
                    EditorActionOptions v = (EditorActionOptions) a.getValue();
                    NSysEditorSupportCmd.of()
                            .source(NPath.of("https://github.com/thevpc/ntexup/raw/refs/heads/main/documentation/integration/ntx-support"))
                            .languageId("ntexup")
                            .languageName("NTexUp")
                            .languageVersion("1.0.0")
                            .fileExtension("ntx")
                            .fileName("*.ntx")
                            .addEditorFamilies(v.getSyntaxInfo().toArray(new NSysEditorFamily[0]))
                            .run();
                    break;
                }
            }
        }
    }

    private void runActionShowFrame(Info info) {
        if (info.mainFrame == null) {
            NSwingUtils.setSharedWorkspaceInstance();
            FlatLightLaf.setup();
            info.mainFrame = new MainFrame(info.engine);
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

    private void runActionShowHtml(Info info) {
        ShowHtmlActionOptions showFrameActionOptions = info.options.getOrCreate(ShowHtmlActionOptions.class);
        if (showFrameActionOptions != null && showFrameActionOptions.html) {
            NPath expecteOutput=showFrameActionOptions.path;
            if (expecteOutput == null) {
                expecteOutput = NPath.of(".").resolve("dist/html").toAbsolute();
            }
            List<NPath> paths = info.options.get(ShowActionOptions.class).paths;
            for (NPath path : paths) {
                NChronometer ch = NChronometer.of();
                NTxCompiledDocument doc = info.engine.loadDocument(path);
                if (doc.pages().isEmpty()) {
                    info.engine.log().log(NMsg.ofC("no pages to render : %s", path.normalize().toAbsolute()).asError());
                    return;
                }
                NTxDocumentStreamRendererConfig renderConfig = new NTxDocumentStreamRendererConfig();
                NTxDocumentStreamRenderer renderer = info.engine.newHtmlRenderer().get();
                renderer.setStreamRendererConfig(renderConfig);
                NPath output = null;
                if (paths.size() == 1) {
                    output = expecteOutput;
                } else {
                    output = expecteOutput.resolve(path.name());
                }
                renderer.setOutput(output);
                renderer.render(doc);
                ch.stop();
                info.engine.log().log(NMsg.ofC("generated : %s (%s) in %s", output.normalize().toAbsolute(), NMemoryFormat.DEFAULT.format(NMemorySize.ofBytes(output.contentLength()).normalize()), ch).asInfo().withDurationMillis(ch.durationMs()));

            }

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
        for (NPath path : paths) {
            NPath output = na.output;
            if (output != null && output.name().endsWith(".zip")) {
                if (output.exists()) {
                    if (!na.force) {
                        throw new NIllegalArgumentException(NMsg.ofC(
                                "normalize output '%s' already exists (use --force to overwrite)", output));
                    }
                    output.deleteTree();
                }
                NPath temp = NPath.ofTempFolder();
                try {
                    NTxPortabilityTool.NormalizeResult r = tool.normalize(engine, path, temp);
                    output.mkParentDirs();
                    NCompress.of().source(temp).skipRoot(true).to(output).run();
                    printNormalizeResult(r, output);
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
                                "normalize output '%s' must not be the project folder or one of its parents", output));
                    }
                    if (output.exists() && !output.list().isEmpty()) {
                        if (!na.force) {
                            throw new NIllegalArgumentException(NMsg.ofC(
                                    "normalize output '%s' is not empty (use --force to overwrite)", output));
                        }
                        output.deleteTree();
                    }
                }
                NTxPortabilityTool.NormalizeResult r = tool.normalize(engine, path, output);
                printNormalizeResult(r, output == null ? path : output);
            }
        }
    }

    private void printNormalizeResult(NTxPortabilityTool.NormalizeResult r, NPath target) {
        NOut.println(NMsg.ofC("normalized %s : %s copied, %s rewritten, %s warning(s)",
                target, r.copied().size(), r.rewritten().size(), r.warnings().size()));
        for (String s : r.copied()) {
            NOut.println(NMsg.ofC("  copied    %s", s));
        }
        for (String s : r.rewritten()) {
            NOut.println(NMsg.ofC("  rewritten %s", s));
        }
        for (NTxPortabilityTool.Issue w : r.warnings()) {
            NOut.println(NMsg.ofC("  warning   %s", w));
        }
        if (r.hasErrors()) {
            throw new NExecutionException(
                    NMsg.ofC("ntexup: normalize could not complete; see the errors above"), null, 1);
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
     * Runs the generation while collecting every warning/error the engine logs, then
     * prints a summary, optionally writes it as json (--diagnostics=FILE) and fails
     * with exit code 1 when errors were logged (or warnings, with --strict). The engine
     * keeps going after most errors, so without this a broken deck "succeeds".
     */
    private void runActionGenerate(List<NPath> paths, NPath expecteOutput, Info info) {
        GenerateActionOptions ga = info.options.get(GenerateActionOptions.class);
        NTxDiagnosticsCollector diagnostics = new NTxDiagnosticsCollector();
        info.engine.addLog(diagnostics);
        RuntimeException failure = null;
        try {
            runActionGenerate0(paths, expecteOutput, info, diagnostics);
        } catch (RuntimeException ex) {
            failure = ex;
            diagnostics.log(NMsg.ofC("%s", ex).asError());
        } finally {
            info.engine.removeLog(diagnostics);
        }
        reportDiagnostics(diagnostics, ga, failure);
    }

    private void reportDiagnostics(NTxDiagnosticsCollector diagnostics, GenerateActionOptions ga, RuntimeException failure) {
        List<NTxDiagnosticsCollector.Diagnostic> errors = diagnostics.errors();
        List<NTxDiagnosticsCollector.Diagnostic> warnings = diagnostics.warnings();
        if (ga != null && ga.diagnosticsFile != null) {
            ga.diagnosticsFile.mkParentDirs().writeString(diagnostics.toJson());
        }
        NOut.println(NMsg.ofC("ntexup: %s error(s), %s warning(s)", errors.size(), warnings.size()));
        List<NTxDiagnosticsCollector.Diagnostic> all = new ArrayList<>(errors);
        all.addAll(warnings);
        for (NTxDiagnosticsCollector.Diagnostic d : all) {
            NOut.println(NMsg.ofC("  %-7s [%s] %s", d.level, d.source, d.message));
        }
        boolean strict = ga != null && ga.strict;
        if (!errors.isEmpty() || (strict && !warnings.isEmpty())) {
            throw new NExecutionException(
                    NMsg.ofC("ntexup finished with %s error(s) and %s warning(s)", errors.size(), warnings.size()),
                    failure, 1);
        }
    }

    private void runActionGenerate0(List<NPath> paths, NPath expecteOutput, Info info, NTxDiagnosticsCollector diagnostics) {
        if (expecteOutput == null) {
            expecteOutput = NPath.of(".");
        }
        GenerateActionOptions ga = info.options.get(GenerateActionOptions.class);
        boolean image = ga != null && ga.outputFormat == OutputFormat.IMAGE;
        boolean check = ga != null && ga.outputFormat == OutputFormat.CHECK;
        boolean htmlStatic = ga != null && ga.outputFormat == OutputFormat.HTML_STATIC;
        boolean ntxp = ga != null && ga.outputFormat == OutputFormat.NTXP;
        DumpDocumentOptions dumpOptions = info.options.get(DumpDocumentOptions.class);
        boolean dump = dumpOptions != null;
        NTxDocumentStreamRendererConfig renderConfig = createStreamRendererConfig(ga);
        for (NPath path : paths) {
            NChronometer ch = NChronometer.of();
            NTxCompiledDocument doc = info.engine.loadDocument(path);
            if (doc.pages().isEmpty()) {
                info.engine.log().log(NMsg.ofC("no pages to render : %s", path.normalize().toAbsolute()).asError());
                continue;
            }
            if (check) {
                // render every page in memory and discard it: compiling alone would miss
                // render-time errors. A low resolution keeps it fast.
                NTxDocumentStreamRendererConfig checkConfig = renderConfig.copy();
                if (checkConfig.getDpi() <= 0) {
                    checkConfig.setDpi(24);
                }
                ImageDocumentRenderer checker = (ImageDocumentRenderer) info.engine.newImageRenderer().get();
                checker.setStreamRendererConfig(checkConfig);
                checker.setProperty(ImageDocumentRenderer.PROP_PAGES, ga.pages);
                int n = checker.renderImages(doc).size();
                ch.stop();
                info.engine.log().log(NMsg.ofC("checked %s page(s) of %s in %s", n, path.normalize().toAbsolute(), ch).asInfo());
                continue;
            }
            NTxDocumentStreamRenderer renderer = dump
                    ? info.engine.newStreamRenderer("dump").get()
                    : image
                    ? info.engine.newImageRenderer().get()
                    : htmlStatic
                    ? info.engine.newStreamRenderer("html-static").get()
                    : ntxp
                    ? info.engine.newStreamRenderer("ntxp").get()
                    : info.engine.newPdfRenderer().get();
            renderer.setStreamRendererConfig(renderConfig);
            if (image) {
                renderer.setProperty(ImageDocumentRenderer.PROP_PAGES, ga == null ? null : ga.pages);
                renderer.setProperty(ImageDocumentRenderer.PROP_FORMAT, ga == null ? null : ga.imageFormat);
                renderer.setProperty(ImageDocumentRenderer.PROP_LABELS, ga != null && ga.pageLabels);
            }
            if (htmlStatic || ntxp) {
                //an ntxp container holds html-static paint streams, so it takes the same knobs
                if (ga.htmlWidth > 0) {
                    renderer.setProperty(HtmlStaticDocumentRenderer.PROP_WIDTH, ga.htmlWidth);
                }
                if (ga.htmlNoAnimate) {
                    renderer.setProperty(HtmlStaticDocumentRenderer.PROP_ANIMATE, Boolean.FALSE);
                }
                if (htmlStatic && ga.htmlStandalone) {
                    renderer.setProperty(HtmlStaticDocumentRenderer.PROP_STANDALONE, Boolean.TRUE);
                }
                if (htmlStatic && ga.htmlNoMinify) {
                    //only the html bundle ships a player ; a container ships no javascript to minify
                    renderer.setProperty(HtmlStaticDocumentRenderer.PROP_MINIFY, Boolean.FALSE);
                }
            }
            if (dump) {
                renderer.setProperty(DumpDocumentRenderer.PROP_PAGES, ga == null ? null : ga.pages);
                renderer.setProperty(DumpDocumentRenderer.PROP_LEVEL, dumpOptions.level);
                if (dumpOptions.withImage) {
                    renderer.setProperty(DumpDocumentRenderer.PROP_WITH_IMAGE, Boolean.TRUE);
                }
                if (dumpOptions.noInfos) {
                    renderer.setProperty(DumpDocumentRenderer.PROP_INFOS, Boolean.FALSE);
                }
            }
            NPath output;
            if (htmlStatic || ntxp) {
                //a folder export is a directory (or a zip of one), a standalone export is
                //one html file and a container is one ntxp file. Only what the user typed
                //(-o dir/ , --output-dir, several documents) says 'container' : testing the
                //target for isDirectory() would make a second identical run nest one level
                //deeper than the first, because the first run created that directory
                //a container (and a standalone html export) is a single file, so an
                //existing directory output can only mean "write it inside". A bundle
                //export, on the other hand, keeps its target as-is: testing isDirectory()
                //there would make a second identical run nest one level deeper than the
                //first, because the first run created that directory
                boolean singleFile = ntxp || (htmlStatic && ga.htmlStandalone);
                boolean intoFolder = ga.output == null
                        || ga.outputDirectory
                        || paths.size() > 1
                        || (singleFile && expecteOutput.isDirectory());
                if (ntxp) {
                    output = namedTarget(expecteOutput, intoFolder, documentBaseName(path), ".ntxp");
                } else if (ga.htmlStandalone) {
                    output = namedTarget(expecteOutput, intoFolder, documentBaseName(path), ".html", ".zip");
                } else {
                    output = intoFolder ? expecteOutput.resolve(documentBaseName(path)) : expecteOutput;
                }
            } else if (paths.size() == 1) {
                if (expecteOutput.isDirectory() || (image && ga != null && ga.outputDirectory)) {
                    if (image) {
                        output = expecteOutput.mkdirs();
                    } else if (dump) {
                        output = expecteOutput.mkdirs().resolve(path.name()).resolveSibling(NPathRenameOptions.ofExtension("tson"));
                    } else {
                        output = expecteOutput.resolve(path.name()).resolveSibling(NPathRenameOptions.ofExtension("pdf"));
                    }
                } else {
                    if (image) {
                        output = expecteOutput;
                    } else if (dump) {
                        output = expecteOutput;
                    } else {
                        output = expecteOutput.resolveSibling(NPathRenameOptions.ofExtension("pdf"));
                    }
                }
            } else {
                if (image) {
                    output = expecteOutput.resolve(path.name());
                } else if (dump) {
                    output = expecteOutput.resolve(path.name()).resolveSibling(NPathRenameOptions.ofExtension("tson"));
                } else {
                    output = expecteOutput.resolve(path.name()).resolveSibling(NPathRenameOptions.ofExtension("pdf"));
                }
            }
            renderer.setOutput(output);
            renderer.render(doc);
            diagnostics.addOutput(output);
            ch.stop();
            info.engine.log().log(NMsg.ofC("generated : %s in %s", output.normalize().toAbsolute(), ch).asInfo().withDurationMillis(ch.durationMs()));

        }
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

    private NTxDocumentStreamRendererConfig createStreamRendererConfig(GenerateActionOptions ga) {
        NTxDocumentStreamRendererConfig c = new NTxDocumentStreamRendererConfig();
        if (ga != null) {
            c.setDpi(ga.dpi);
            c.setGridX(ga.gridX);
            c.setGridY(ga.gridY);
            NTxPdfMode pdfMode = ga.pdfMode;
            if (pdfMode == null && ga.dpi > 0) {
                pdfMode = NTxPdfMode.RASTER;
            }
            if (pdfMode != null) {
                c.setPdfMode(pdfMode);
            }
            if (ga.marginTop >= 0) {
                c.setMarginTop(ga.marginTop);
            }
            if (ga.marginBottom >= 0) {
                c.setMarginBottom(ga.marginBottom);
            }
            if (ga.marginLeft >= 0) {
                c.setMarginLeft(ga.marginLeft);
            }
            if (ga.marginRight >= 0) {
                c.setMarginRight(ga.marginRight);
            }
            if (ga.pageWidth != null) {
                c.setPageWidth(ga.pageWidth);
            }
            if (ga.pageHeight != null) {
                c.setPageHeight(ga.pageHeight);
            }
            c.setOrientation(ga.orientation);
            c.setShowPageNumber(ga.showPageNumber);
        }
        return c;
    }

    private void runActionGenerate(Info info) {
        List<NPath> paths = new ArrayList<>();

        NewActionOptions newActionOptions = info.options.get(NewActionOptions.class);
        if (newActionOptions != null) {
            paths.addAll(newActionOptions.paths);
        }
        if (info.options.get(ShowActionOptions.class) != null) {
            paths.addAll(info.options.get(ShowActionOptions.class).paths);
        }
        paths.addAll(info.options.get(GenerateActionOptions.class).paths);

        if (paths.isEmpty()) {
            paths.add(NPath.ofUserDirectory());
        }
        NPath expecteOutput = info.options.get(GenerateActionOptions.class).output;
        if (expecteOutput == null) {
            expecteOutput = NPath.of(".");
        }
        runActionGenerate(paths, expecteOutput, info);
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
        if (info.options.get(NewActionOptions.class).openViewer) {
            if (info.mainFrame == null) {
                runActionShowFrame(info);
            }
            for (NPath path : info.options.get(NewActionOptions.class).paths) {
                info.mainFrame.getService().openProject(path);
            }
        }
        if (info.options.get(NewActionOptions.class).generatePdf) {
            runActionGenerate(info.options.get(NewActionOptions.class).paths, null, info);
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
            if (info.options.get(ShowFrameActionOptions.class).ifNoProjectViewCurrentDirectory) {
                paths.add(NPath.ofUserDirectory());
            }
        }

        for (NPath path : paths) {
            info.mainFrame.getService().openProject(path);
        }
    }


}
