package net.thevpc.ntexup.cmdline;

import net.thevpc.ntexup.cmdline.options.*;
import net.thevpc.ntexup.config.NTxViewerConfigManager;
import net.thevpc.nuts.cmdline.NCmdLineMatcher;
import net.thevpc.nuts.platform.NSysEditorFamily;
import net.thevpc.nuts.core.NSession;
import net.thevpc.nuts.cmdline.NCmdLine;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.util.NBlankable;
import net.thevpc.nuts.util.NLiteral;
import net.thevpc.nuts.util.NOptional;
import net.thevpc.nuts.util.NStringUtils;
import net.thevpc.nuts.util.NIllegalArgumentException;
import net.thevpc.nuts.text.NMsg;

import java.util.*;

/**
 * Parses an ntexup command line. Rendering commands chain :
 * <pre>ntexup -i deck.ntx -o dist/ pdf image --dpi 96 -o dist/png/ show</pre>
 * <ul>
 *     <li>{@code -i} names the one document of the command (none = current folder)</li>
 *     <li>every bare word is a command ; each rendering command (pdf, image, show, ...) adds a target</li>
 *     <li>options keep their value until redefined ; a target takes them as they stand when the next
 *     command starts or the line ends, so the options written after a command configure it and the
 *     targets after it</li>
 * </ul>
 * The other commands (new, normalize, build-repo, ...) take the rest of the line, as before.
 */
public class NTexupOptionsParser {
    private static final String DOCUMENTATION_URL = "https://github.com/thevpc/ntexup-doc-slides.git";
    private static final List<String> RENDER_COMMANDS = Arrays.asList(
            "show", "open", "play", "html", "pdf", "image", "html-folder", "html-standalone", "ntxp", "check", "dump",
            "zip", "ntxb", "ntxn");
    private static final List<String> OTHER_COMMANDS = Arrays.asList(
            "documentation", "documentation-pdf", "reopen", "build-repo", "list-templates", "normalize", "vendor",
            "bundle","portable", "check-portable", "new", "install-editor-syntax");

    /**
     * Running state of a chained command line. Options update {@link #state} ; a target
     * is a snapshot of it taken when its segment (from its command to the next one) ends.
     * Options written before the first command belong to the first segment.
     */
    private static class Chain {
        final Options options;
        final GenerateActionOptions state = new GenerateActionOptions();
        /** directory part of -o : kept until -o is redefined */
        NPath outputDir;
        /** file part of -o : the current target only */
        NPath outputFile;
        boolean segmentStarted;
        /** format of the target being parsed ; null for show (or before the first command) */
        OutputFormat pendingFormat;
        boolean pendingStandalone;
        /** --dpi given in the current segment (an inherited dpi must not turn a pdf raster) */
        boolean dpiTouched;
        /** dump given in the current segment : the target becomes a primitives dump */
        boolean dumpTouched;
        /** format specific option -> formats using it, to warn about options no target uses */
        final Map<String, EnumSet<OutputFormat>> formatOptions = new LinkedHashMap<>();

        Chain(Options options) {
            this.options = options;
        }

        void startTarget(OutputFormat format, boolean standalone) {
            endSegment();
            segmentStarted = true;
            pendingFormat = format;
            pendingStandalone = standalone;
        }

        void startShow() {
            endSegment();
            segmentStarted = true;
            options.getOrCreate(ShowFrameActionOptions.class).ifNoProjectViewCurrentDirectory = true;
            options.getOrCreate(ShowActionOptions.class);
        }

        void endSegment() {
            if (pendingFormat != null) {
                GenerateActionOptions t = state.copy();
                t.outputFormat = dumpTouched ? OutputFormat.DUMP : pendingFormat;
                t.htmlStandalone = pendingStandalone;
                if (outputFile != null) {
                    t.output = outputFile;
                    t.outputDirectory = false;
                } else if (outputDir != null) {
                    t.output = outputDir;
                    t.outputDirectory = true;
                }
                t.dpiOwn = dpiTouched && t.dpi != null;
                options.actionOptions.add(t);
            } else if (segmentStarted && dumpTouched) {
                //dump next to show : the engine dump, as before
                options.getOrCreate(DumpDocumentOptions.class);
            }
            if (segmentStarted) {
                dpiTouched = false;
                dumpTouched = false;
                outputFile = null;
            }
            pendingFormat = null;
        }

        void finish() {
            endSegment();
            if (!segmentStarted && dumpTouched) {
                //a lone 'dump' dumps the engine
                options.getOrCreate(DumpDocumentOptions.class);
            }
            List<GenerateActionOptions> targets = options.targets();
            for (Map.Entry<String, EnumSet<OutputFormat>> e : formatOptions.entrySet()) {
                if (targets.stream().noneMatch(t -> e.getValue().contains(t.outputFormat))) {
                    StringJoiner commands = new StringJoiner(", ");
                    for (OutputFormat f : e.getValue()) {
                        commands.add(f == OutputFormat.HTML_STATIC ? "html-folder, html-standalone" : f.name().toLowerCase());
                    }
                    options.parseWarnings.add(NMsg.ofC("option %s is ignored : no target uses it (it applies to %s)",
                            e.getKey(), commands).asWarning());
                }
            }
        }

        void formatOption(String name, OutputFormat... formats) {
            formatOptions.computeIfAbsent(name, k -> EnumSet.noneOf(OutputFormat.class)).addAll(Arrays.asList(formats));
        }

        void setOutput(String value) {
            if (NBlankable.isBlank(value)) {
                outputDir = null;
                outputFile = null;
            } else if (value.endsWith("/") || value.endsWith("\\")) {
                outputDir = NPath.of(value);
                outputFile = null;
            } else {
                outputFile = NPath.of(value);
                outputDir = outputFile.parent();
            }
        }
    }

    public void parse(NCmdLine cmdLine, Options options) {
        Chain c = new Chain(options);
        while (!cmdLine.isEmpty()) {
            NCmdLineMatcher m = cmdLine.matcher()
                    .when("show", "open", "play").asArg(a -> {
                        c.startShow();
                        if (a.getStringValue().isPresent()) {
                            options.setSource(NPath.of(a.stringValue()));
                        }
                    })
                    .when("html").asArg(a -> {
                        c.startTarget(OutputFormat.HTML, false);
                        if (a.getStringValue().isPresent()) {
                            c.setOutput(a.stringValue());
                        }
                    })
                    .when("pdf").asFlag(a -> c.startTarget(OutputFormat.PDF, false))
                    .when("image").asFlag(a -> c.startTarget(OutputFormat.IMAGE, false))
                    .when("html-folder").asFlag(a -> c.startTarget(OutputFormat.HTML_STATIC, false))
                    .when("html-standalone").asFlag(a -> c.startTarget(OutputFormat.HTML_STATIC, true))
                    .when("check").asFlag(a -> c.startTarget(OutputFormat.CHECK, false))
                    .when("ntxp").asFlag(a -> c.startTarget(OutputFormat.NTXP, false))
                    .when("zip").asFlag(a -> c.startTarget(OutputFormat.ZIP, false))
                    .when("ntxb").asFlag(a -> c.startTarget(OutputFormat.BUNDLE, false))
                    .when("ntxn").asFlag(a -> c.startTarget(OutputFormat.NORMALIZED, false))
                    .when("dump", "--dump").asFlag(a -> c.dumpTouched = a.booleanValue())
                    .when("documentation").asTrueFlag(a -> {
                        options.getOrCreate(ShowFrameActionOptions.class);
                        options.getOrCreate(ShowActionOptions.class).addPath(NPath.of(DOCUMENTATION_URL));
                        continueShowDoc(cmdLine, options);
                    })
                    .when("documentation-pdf").asTrueFlag(a -> {
                        options.setSource(NPath.of(DOCUMENTATION_URL));
                        c.startTarget(OutputFormat.PDF, false);
                    })
                    .when("reopen").asTrueFlag(a -> {
                        NTxViewerConfigManager cm = new NTxViewerConfigManager();
                        NPath p = cm.getLatestProjectPath();
                        if (p != null) {
                            options.getOrCreate(ShowActionOptions.class).addPath(p);
                        }
                        continueParsingReopen(cmdLine, options);
                    })
                    .when("build-repo").asArg(a -> {
                        options.getOrCreate(BuildRepoActionOptions.class);
                        if (a.getStringValue().isPresent()) {
                            options.getOrCreate(BuildRepoActionOptions.class).addPath(NPath.of(a.stringValue()));
                        }
                        continueParsingBuildRepository(cmdLine, options);
                    })
                    .when("list-templates").asFlag(a -> {
                        options.getOrCreate(ListTemplatesActionOptions.class);
                        continueParsingListTemplates(cmdLine, options);
                    })
                    .when("normalize", "vendor").asArg(a -> {
                        NormalizeActionOptions n = options.getOrCreate(NormalizeActionOptions.class);
                        n.mode = net.thevpc.ntexup.engine.repo.NTxPortabilityTool.Mode.NORMALIZED;
                        if (a.getStringValue().isPresent()) {
                            n.addPath(NPath.of(a.stringValue()));
                        }
                        continueParsingNormalize(cmdLine, options);
                    })
                    .when("bundle").asArg(a -> {
                        // deprecated spelling of ntxb (kept so existing scripts keep working)
                        NormalizeActionOptions n = options.getOrCreate(NormalizeActionOptions.class);
                        n.mode = net.thevpc.ntexup.engine.repo.NTxPortabilityTool.Mode.BUNDLE;
                        if (a.getStringValue().isPresent()) {
                            n.addPath(NPath.of(a.stringValue()));
                        }
                        continueParsingNormalize(cmdLine, options);
                    })
                    .when("portable", "check-portable").asArg(a -> {
                        PortableActionOptions p = options.getOrCreate(PortableActionOptions.class);
                        if (a.getStringValue().isPresent()) {
                            p.addPath(NPath.of(a.stringValue()));
                        }
                        continueParsingPortable(cmdLine, options);
                    })
                    .when("new").asTrueFlag(a -> options.getOrCreate(NewActionOptions.class))
                    .when("--template", "-t").asEntry(a -> requireNew(options, "--template").templateUrl = a.stringValue())
                    .when("--show").asFlag(a -> {
                        requireNew(options, "--show");
                        options.parseWarnings.add(NMsg.ofC("new --show is deprecated, use : new ... show").asWarning());
                        c.startShow();
                    })
                    .when("--pdf").asFlag(a -> {
                        requireNew(options, "--pdf");
                        options.parseWarnings.add(NMsg.ofC("new --pdf is deprecated, use : new ... pdf [-o <file>]").asWarning());
                        c.startTarget(OutputFormat.PDF, false);
                        if (a.getStringValue().isPresent()) {
                            c.setOutput(a.stringValue());
                        }
                    })
                    .when("--documentation").asFlag(a -> {
                        requireNew(options, "--documentation");
                        options.getOrCreate(ShowFrameActionOptions.class);
                        options.getOrCreate(ShowActionOptions.class).addPath(NPath.of(DOCUMENTATION_URL));
                    })
                    .when("--documentation-pdf").asFlag(a -> {
                        requireNew(options, "--documentation-pdf");
                        options.setSource(NPath.of(DOCUMENTATION_URL));
                        GenerateActionOptions t = new GenerateActionOptions();
                        if (a.getStringValue().isPresent()) {
                            t.output = NPath.of(a.stringValue());
                        }
                        options.actionOptions.add(t);
                    })
                    .when("--gui").asFlag(a -> {
                        options.getOrCreate(ShowFrameActionOptions.class);
                        NSession.of().gui(a.booleanValue());
                    })
                    .when("install-editor-syntax").asEntry(a -> {
                        EditorActionOptions w = options.getOrCreate(EditorActionOptions.class);
                        String s = NStringUtils.firstNonBlank(a.getStringValue().orNull(), "all");
                        if (NStringUtils.strip(s).equalsIgnoreCase("all")) {
                            w.getSyntaxInfo().addAll(Arrays.asList(NSysEditorFamily.values()));
                        } else {
                            w.getSyntaxInfo().addAll(NSysEditorFamily.parseSet(s).get());
                        }
                        while (!cmdLine.isEmpty()) {
                            cmdLine.matcher()
                                    .whenNonOption().asArg(aa -> {
                                        String ss = NStringUtils.strip(aa.asString().orNull());
                                        if (NStringUtils.strip(ss).equalsIgnoreCase("all")) {
                                            w.getSyntaxInfo().addAll(Arrays.asList(NSysEditorFamily.values()));
                                        } else {
                                            w.getSyntaxInfo().addAll(NSysEditorFamily.parseSet(ss).get());
                                        }
                                    })
                                    .withDefaults()
                                    .require()
                            ;
                        }
                    });
            matchRenderOptions(m, c)
                    .whenArg(u -> !u.isOption() && u.isNonOption() && options.get(NewActionOptions.class) != null).asArg(a -> {
                        //new [path] : the folder of the project to create
                        options.get(NewActionOptions.class).addPath(NPath.of(a.image()));
                    })
                    .whenArg(u -> !u.isOption() && u.isNonOption() && looksLikePath(u.image())).asArg(a -> {
                        if (options.contains(Action.SHOW_DOCUMENT) && a.image().toLowerCase(Locale.ROOT).endsWith(".ntxp")) {
                            options.setSource(NPath.of(a.image()));
                            return;
                        }
                        options.parseWarnings.add(NMsg.ofC("a positional source ('%s') is deprecated, use -i %s", a.image(), a.image()).asWarning());
                        options.setSource(NPath.of(a.image()));
                    })
                    .whenNonOption().asArg(a -> {
                        throw unknownCommand(a.image());
                    })
                    .withDefaults()
                    .require()
            ;
        }
        c.finish();
        NewActionOptions newProject = options.get(NewActionOptions.class);
        if (newProject != null && options.source == null
                && (!options.targets().isEmpty() || options.contains(Action.SHOW_DOCUMENT))) {
            //new myproject show pdf : the rendering commands apply to the created project
            if (newProject.paths.size() > 1) {
                throw new NIllegalArgumentException(NMsg.ofC("rendering after new needs a single project, got %s", newProject.paths));
            }
            if (!newProject.paths.isEmpty()) {
                options.setSource(newProject.paths.get(0));
            }
        }
        if (options.isEmpty()) {
            options.getOrCreate(ShowFrameActionOptions.class).ifNoProjectViewCurrentDirectory = true;
            options.getOrCreate(ShowActionOptions.class);
        }
    }

    private static boolean looksLikePath(String word) {
        return word.equals(".") || word.equals("..") || word.contains("/") || word.contains("\\") || word.contains(".");
    }

    private NIllegalArgumentException unknownCommand(String word) {
        String best = null;
        int bestDistance = Integer.MAX_VALUE;
        List<String> all = new ArrayList<>(RENDER_COMMANDS);
        all.addAll(OTHER_COMMANDS);
        for (String command : all) {
            int d = editDistance(word.toLowerCase(Locale.ROOT), command);
            if (d < bestDistance) {
                bestDistance = d;
                best = command;
            }
        }
        if (best != null && bestDistance <= 2) {
            return new NIllegalArgumentException(NMsg.ofC(
                    "unknown command '%s' ; did you mean '%s' ? (a source is given with -i, e.g. -i ./%s)", word, best, word));
        }
        return new NIllegalArgumentException(NMsg.ofC(
                "unknown command '%s' (a source is given with -i, e.g. -i ./%s)", word, word));
    }

    private static int editDistance(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] curr = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) {
            prev[j] = j;
        }
        for (int i = 1; i <= a.length(); i++) {
            curr[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                curr[j] = Math.min(Math.min(curr[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = curr;
            curr = t;
        }
        return prev[b.length()];
    }

    private void continueShowDoc(NCmdLine cmdLine, Options options) {
        cmdLine.skipAll();
    }

    private static NewActionOptions requireNew(Options options, String option) {
        NewActionOptions n = options.get(NewActionOptions.class);
        if (n == null) {
            throw new NIllegalArgumentException(NMsg.ofC("%s is an option of the new command", option));
        }
        return n;
    }

    private void continueParsingReopen(NCmdLine cmdLine, Options options) {
        while (!cmdLine.isEmpty()) {
            cmdLine.matcher()
                    .when("--dump").asFlag(a -> options.getOrCreate(DumpDocumentOptions.class))
                    .when("--git-provider").asEntry(a -> options.gitProvider = parseGitProvider(a.stringValue()))
                    .when("--prefer-system-git").asTrueFlag(a -> options.gitProvider = net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM)
                    .when("--documentation").asFlag(a -> {
                        options.getOrCreate(ShowFrameActionOptions.class);
                        options.getOrCreate(ShowActionOptions.class).addPath(NPath.of("https://github.com/thevpc/ntexup-doc-slides.git"));
                    })
                    .whenNonOption().asArg(a -> options.getOrCreate(ShowActionOptions.class).addPath(NPath.of(a.image())))
                    .withDefaults()
                    .require()
            ;
        }
    }

    private void continueParsingBuildRepository(NCmdLine cmdLine, Options options) {
        while (!cmdLine.isEmpty()) {
            cmdLine.matcher()
                    .when("--thumbnails").asFlag(a -> options.getOrCreate(BuildRepoActionOptions.class).thumbnails = a.booleanValue())
                    .when("--no-thumbnails").asTrueFlag(a -> options.getOrCreate(BuildRepoActionOptions.class).thumbnails = false)
                    .when("--dump").asFlag(a -> options.getOrCreate(DumpDocumentOptions.class))
                    .when("--git-provider").asEntry(a -> options.gitProvider = parseGitProvider(a.stringValue()))
                    .when("--prefer-system-git").asTrueFlag(a -> options.gitProvider = net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM)
                    .whenNonOption().asArg(a -> options.getOrCreate(BuildRepoActionOptions.class).addPath(NPath.of(a.image())))
                    .withDefaults()
                    .require()
            ;
        }
    }

    private void continueParsingNormalize(NCmdLine cmdLine, Options options) {
        while (!cmdLine.isEmpty()) {
            cmdLine.matcher()
                    .when("--output", "-o").asEntry(a -> {
                        options.getOrCreate(NormalizeActionOptions.class).output = NPath.of(a.stringValue());
                    })
                    .when("--force", "-f").asTrueFlag(a -> {
                        options.getOrCreate(NormalizeActionOptions.class).force = true;
                    })
                    .when("--dump").asFlag(a -> options.getOrCreate(DumpDocumentOptions.class))
                    .when("--git-provider").asEntry(a -> options.gitProvider = parseGitProvider(a.stringValue()))
                    .when("--prefer-system-git").asTrueFlag(a -> options.gitProvider = net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM)
                    .whenNonOption().asArg(a -> options.getOrCreate(NormalizeActionOptions.class).addPath(NPath.of(a.image())))
                    .withDefaults()
                    .require()
            ;
        }
    }

    private void continueParsingPortable(NCmdLine cmdLine, Options options) {
        while (!cmdLine.isEmpty()) {
            cmdLine.matcher()
                    .when("--strict").asTrueFlag(a -> {
                        options.getOrCreate(PortableActionOptions.class).strict = true;
                    })
                    .when("--dump").asFlag(a -> options.getOrCreate(DumpDocumentOptions.class))
                    .when("--git-provider").asEntry(a -> options.gitProvider = parseGitProvider(a.stringValue()))
                    .when("--prefer-system-git").asTrueFlag(a -> options.gitProvider = net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM)
                    .whenNonOption().asArg(a -> options.getOrCreate(PortableActionOptions.class).addPath(NPath.of(a.image())))
                    .withDefaults()
                    .require()
            ;
        }
    }

    private void continueParsingListTemplates(NCmdLine cmdLine, Options options) {
        while (!cmdLine.isEmpty()) {
            cmdLine.matcher()
                    .when("--dump").asFlag(a -> options.getOrCreate(DumpDocumentOptions.class))
                    .when("--git-provider").asEntry(a -> options.gitProvider = parseGitProvider(a.stringValue()))
                    .when("--prefer-system-git").asTrueFlag(a -> options.gitProvider = net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM)
                    .withDefaults()
                    .require()
            ;
        }
    }


    /**
     * The options rendering commands share. They update the running state ; an empty
     * value ({@code --dpi=}) resets an option to its built-in default.
     */
    private NCmdLineMatcher matchRenderOptions(NCmdLineMatcher m, Chain c) {
        Options options = c.options;
        GenerateActionOptions s = c.state;
        return m
                .when("-i", "--input", "--source").asEntry(a -> options.setSource(NPath.of(a.stringValue())))
                .when("--output", "-o").asEntry(a -> c.setOutput(a.getStringValue().orNull()))
                .when("--pages", "-p").asEntry(a -> s.pages = parsePages(a.getStringValue().orNull()))
                .when("--dpi").asEntry(a -> {
                    s.dpi = parseIntOrNull(a.getStringValue().orNull(), "--dpi");
                    c.dpiTouched = true;
                })
                .when("--locale").asEntry(a -> {
                    // the language of the run: messages and generated text; a node's own locale still wins
                    String locale = a.getStringValue().orNull();
                    if (locale == null || locale.isBlank()) {
                        throw new IllegalArgumentException("--locale needs a language tag, e.g. ar, ar-MA, fr");
                    }
                    System.setProperty(net.thevpc.ntexup.api.i18n.NTxMessages.SYSTEM_PROPERTY, locale.strip());
                })
                .when("--motion").asEntry(a -> {
                    // a viewer setting for the whole run (the window and every html bake), never raised by the deck
                    String mode = a.getStringValue().orNull();
                    if (net.thevpc.ntexup.api.renderer.NTxReveal.Motion.parse(mode) == null) {
                        throw new IllegalArgumentException("invalid value for --motion: " + mode + " (full, reduced or instant)");
                    }
                    System.setProperty(net.thevpc.ntexup.api.renderer.NTxReveal.SYSTEM_PROPERTY_MOTION, mode.strip().toLowerCase());
                })
                .when("--html-width").asEntry(a -> {
                    s.htmlWidth = parseIntOrNull(a.getStringValue().orNull(), "--html-width");
                    c.formatOption("--html-width", OutputFormat.HTML_STATIC, OutputFormat.NTXP);
                })
                .when("--html-no-animate").asFlag(a -> {
                    s.htmlNoAnimate = a.booleanValue();
                    c.formatOption("--html-no-animate", OutputFormat.HTML_STATIC, OutputFormat.NTXP);
                })
                .when("--html-no-minify").asFlag(a -> {
                    s.htmlNoMinify = a.booleanValue();
                    c.formatOption("--html-no-minify", OutputFormat.HTML_STATIC);
                })
                .when("--pdf-mode").asEntry(a -> {
                    String v = a.getStringValue().orNull();
                    if (NBlankable.isBlank(v)) {
                        s.pdfMode = null;
                        return;
                    }
                    switch (v.toLowerCase()) {
                        case "vector":
                        case "native":
                            s.pdfMode = net.thevpc.ntexup.api.renderer.NTxPdfMode.VECTOR;
                            break;
                        case "raster":
                        case "image":
                            s.pdfMode = net.thevpc.ntexup.api.renderer.NTxPdfMode.RASTER;
                            break;
                        default:
                            throw new NIllegalArgumentException(NMsg.ofC("unsupported --pdf-mode %s (expected 'vector' or 'raster')", v));
                    }
                    c.formatOption("--pdf-mode", OutputFormat.PDF);
                })
                .when("--pdf-vector").asTrueFlag(a -> {
                    s.pdfMode = net.thevpc.ntexup.api.renderer.NTxPdfMode.VECTOR;
                    c.formatOption("--pdf-vector", OutputFormat.PDF);
                })
                .when("--pdf-raster").asTrueFlag(a -> {
                    s.pdfMode = net.thevpc.ntexup.api.renderer.NTxPdfMode.RASTER;
                    c.formatOption("--pdf-raster", OutputFormat.PDF);
                })
                .when("--type", "--format").asEntry(a -> {
                    s.imageFormat = NStringUtils.stripToNull(a.getStringValue().orNull());
                    c.formatOption("--format", OutputFormat.IMAGE);
                })
                .when("--size").asEntry(a -> {
                    String v = a.getStringValue().orNull();
                    if (NBlankable.isBlank(v)) {
                        s.pageWidth = null;
                        s.pageHeight = null;
                        return;
                    }
                    String[] w = v.split("[xX]");
                    if (w.length == 2) {
                        s.pageWidth = parseIntEntry(w[0], "--size");
                        s.pageHeight = parseIntEntry(w[1], "--size");
                    }
                })
                .when("--page-width").asEntry(a -> s.pageWidth = parseIntOrNull(a.getStringValue().orNull(), "--page-width"))
                .when("--page-height").asEntry(a -> s.pageHeight = parseIntOrNull(a.getStringValue().orNull(), "--page-height"))
                .when("--page-size").asEntry(a -> {
                    String v = a.getStringValue().orNull();
                    if (NBlankable.isBlank(v)) {
                        s.pageWidth = null;
                        s.pageHeight = null;
                        return;
                    }
                    int[] size = resolvePageSize(v);
                    s.pageWidth = size[0];
                    s.pageHeight = size[1];
                })
                .when("--grid").asEntry(a -> {
                    String v = a.getStringValue().orNull();
                    if (NBlankable.isBlank(v)) {
                        s.gridX = null;
                        s.gridY = null;
                        return;
                    }
                    String[] w = v.split("[xX]");
                    if (w.length == 2) {
                        s.gridX = parseIntEntry(w[0], "--grid");
                        s.gridY = parseIntEntry(w[1], "--grid");
                    }
                })
                .when("--grid-x").asEntry(a -> s.gridX = parseIntOrNull(a.getStringValue().orNull(), "--grid-x"))
                .when("--grid-y").asEntry(a -> s.gridY = parseIntOrNull(a.getStringValue().orNull(), "--grid-y"))
                .when("--margin").asEntry(a -> {
                    Float f = parseFloatOrNull(a.getStringValue().orNull(), "--margin");
                    s.marginTop = f;
                    s.marginBottom = f;
                    s.marginLeft = f;
                    s.marginRight = f;
                })
                .when("--margin-top").asEntry(a -> s.marginTop = parseFloatOrNull(a.getStringValue().orNull(), "--margin-top"))
                .when("--margin-bottom").asEntry(a -> s.marginBottom = parseFloatOrNull(a.getStringValue().orNull(), "--margin-bottom"))
                .when("--margin-left").asEntry(a -> s.marginLeft = parseFloatOrNull(a.getStringValue().orNull(), "--margin-left"))
                .when("--margin-right").asEntry(a -> s.marginRight = parseFloatOrNull(a.getStringValue().orNull(), "--margin-right"))
                .when("--landscape").asFlag(a ->
                        s.orientation = a.booleanValue() ? net.thevpc.ntexup.api.renderer.NTxPageOrientation.LANDSCAPE : null)
                .when("--portrait").asFlag(a ->
                        s.orientation = a.booleanValue() ? net.thevpc.ntexup.api.renderer.NTxPageOrientation.PORTRAIT : null)
                .when("--show-page-number").asFlag(a -> s.showPageNumber = a.booleanValue())
                .when("--ink").asEntry(a -> {
                    s.inkFile = NStringUtils.stripToNull(a.getStringValue().orNull());
                    c.formatOption("--ink", OutputFormat.IMAGE, OutputFormat.PDF);
                })
                .when("--steps").asFlag(a -> {
                    s.exportSteps = a.booleanValue();
                    c.formatOption("--steps", OutputFormat.IMAGE, OutputFormat.PDF);
                })
                .when("--page-labels").asFlag(a -> {
                    s.pageLabels = a.booleanValue();
                    c.formatOption("--page-labels", OutputFormat.IMAGE);
                })
                .when("--dump-level").asEntry(a -> {
                    s.dumpLevel = NStringUtils.stripToNull(a.getStringValue().orNull());
                    c.dumpTouched = true;
                })
                .when("--dump-image").asFlag(a -> {
                    s.dumpWithImage = a.booleanValue();
                    c.dumpTouched = true;
                })
                .when("--check-layout").asFlag(a -> {
                    s.checkLayout = a.booleanValue();
                    c.formatOption("--check-layout", OutputFormat.CHECK);
                })
                .when("--dump-styles").asFlag(a -> {
                    s.dumpStyles = a.booleanValue();
                    c.dumpTouched = true;
                })
                .when("--dump-no-infos").asFlag(a -> {
                    s.dumpNoInfos = a.booleanValue();
                    c.dumpTouched = true;
                })
                .when("--strict").asFlag(a -> options.strict = a.booleanValue())
                .when("--diagnostics").asEntry(a -> {
                    String v = a.getStringValue().orNull();
                    options.diagnosticsFile = NBlankable.isBlank(v) ? null : NPath.of(v);
                })
                .when("--git-provider").asEntry(a -> options.gitProvider = parseGitProvider(a.stringValue()))
                .when("--prefer-system-git").asTrueFlag(a -> options.gitProvider = net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM)
                .whenArg(a -> a.isOption() && a.key().startsWith("--var-")).asEntry(a -> {
                    options.vars.put(a.key().substring("--var-".length()), a.stringValue());
                });
    }

    private int[] resolvePageSize(String value) {
        String n = NStringUtils.strip(value).toLowerCase(Locale.ROOT);
        switch (n) {
            case "a0": return new int[]{2384, 3370};
            case "a1": return new int[]{1684, 2384};
            case "a2": return new int[]{1191, 1684};
            case "a3": return new int[]{842, 1191};
            case "a4": return new int[]{595, 842};
            case "a5": return new int[]{420, 595};
            case "a6": return new int[]{298, 420};
            case "b0": return new int[]{2835, 4008};
            case "b1": return new int[]{2004, 2835};
            case "b2": return new int[]{1417, 2004};
            case "b3": return new int[]{1001, 1417};
            case "b4": return new int[]{709, 1001};
            case "b5": return new int[]{499, 709};
            case "b6": return new int[]{354, 499};
            case "letter": return new int[]{612, 792};
            case "legal": return new int[]{612, 1008};
            case "ledger":
            case "tabloid": return new int[]{792, 1224};
            case "executive": return new int[]{522, 756};
            case "statement":
            case "halfletter": return new int[]{396, 612};
            case "folio": return new int[]{612, 936};
            default: {
                String[] parts = n.split("[xX]");
                if (parts.length == 2) {
                    NOptional<Integer> w = NLiteral.of(parts[0]).asInt();
                    NOptional<Integer> h = NLiteral.of(parts[1]).asInt();
                    if (w.isPresent() && h.isPresent()) {
                        return new int[]{w.get(), h.get()};
                    }
                }
                throw new IllegalArgumentException("unknown page size: " + value + " (supported: A0-A6, B0-B6, Letter, Legal, Ledger/Tabloid, Executive, Statement, Folio or WxH in points)");
            }
        }
    }

    /**
     * {@code 1,3-5} ; blank = every page (null)
     */
    private List<Integer> parsePages(String value) {
        if (NBlankable.isBlank(value)) {
            return null;
        }
        List<Integer> pages = new ArrayList<>();
        for (String part : value.split(",")) {
            part = NStringUtils.strip(part);
            if (!part.isEmpty()) {
                int dash = part.indexOf('-');
                if (dash > 0) {
                    int a = parseIntEntry(part.substring(0, dash), "--pages");
                    int b = parseIntEntry(part.substring(dash + 1), "--pages");
                    for (int i = a; i <= b; i++) {
                        pages.add(i);
                    }
                } else {
                    pages.add(parseIntEntry(part, "--pages"));
                }
            }
        }
        return pages;
    }

    private Integer parseIntOrNull(String value, String option) {
        return NBlankable.isBlank(value) ? null : parseIntEntry(value, option);
    }

    private Float parseFloatOrNull(String value, String option) {
        return NBlankable.isBlank(value) ? null : parseFloatEntry(value, option);
    }

    private int parseIntEntry(String value, String option) {
        return NLiteral.of(NStringUtils.strip(value)).asInt()
                .orElseThrow(() -> new IllegalArgumentException("invalid integer value for " + option + ": " + value));
    }

    private float parseFloatEntry(String value, String option) {
        return NLiteral.of(NStringUtils.strip(value)).asFloat()
                .orElseThrow(() -> new IllegalArgumentException("invalid number value for " + option + ": " + value));
    }

    private String parseGitProvider(String value) {
        String v = NStringUtils.strip(value);
        if (v.equalsIgnoreCase(net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM)) {
            return net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM;
        }
        if (v.equalsIgnoreCase(net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_JGIT)) {
            return net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_JGIT;
        }
        throw new IllegalArgumentException("invalid git provider '" + value + "' (supported: "
                + net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_JGIT + ", "
                + net.thevpc.ntexup.engine.eval.git.NTxGitProviderFactory.PROVIDER_SYSTEM + ")");
    }

}
