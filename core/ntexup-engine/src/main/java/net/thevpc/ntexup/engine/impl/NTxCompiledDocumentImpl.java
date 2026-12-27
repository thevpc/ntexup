package net.thevpc.ntexup.engine.impl;

import net.thevpc.ntexup.api.document.NTxDocument;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeDef;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.security.NTxManifest;
import net.thevpc.ntexup.api.document.security.NTxManifestOptions;
import net.thevpc.ntexup.api.document.security.NTxManifestResourceType;
import net.thevpc.ntexup.api.document.style.NTxProp;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.document.style.NTxStyleRule;
import net.thevpc.ntexup.api.engine.*;
import net.thevpc.ntexup.api.eval.NTxObj;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.eval.NTxVar;
import net.thevpc.ntexup.api.extension.NTxFunction;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.api.source.NTxSourceMonitor;
import net.thevpc.ntexup.engine.document.DefaultNTxDocument;
import net.thevpc.ntexup.engine.document.NTxSourceMonitored;
import net.thevpc.ntexup.engine.eval.NTxCompiler;
import net.thevpc.ntexup.engine.security.NTxManifestElementMetaDataBuilder;
import net.thevpc.nuts.artifact.NDefinition;
import net.thevpc.nuts.elem.*;
import net.thevpc.nuts.io.NClosable;
import net.thevpc.nuts.io.NDigest;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.*;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;

import net.thevpc.ntexup.api.document.security.NTxManifestResource;
import net.thevpc.nuts.collections.NCollections;

public class NTxCompiledDocumentImpl implements NTxCompiledDocument {
    public static final int DEFAULT_MAX_PAGE_COUNT = 1024 * 64;
    public static final int DEFAULT_WARN_PAGE_COUNT = 1024;
    private final NTxDocument rawDocument;
    private NTxDocument document;
    private final NTxEngine engine;
    private final List<NTxCompiledPage> compiledPages = new ArrayList<>();
    private Throwable currentThrowable;
    private final Deque<NTxNodeAndContext> unparsed = new ArrayDeque<>();
    private final List<NTxNodeAndContext> trailingInstrs = new ArrayList<>();
    private int warnPageCount = DEFAULT_WARN_PAGE_COUNT;
    private int maxPageCount = DEFAULT_MAX_PAGE_COUNT;
    private boolean maxExceeded;
    private boolean allPagesLoaded;
    private final NTxSourceMonitor resources = new NTxSourceMonitored();
    private boolean successfullyLoaded = true;
    private volatile String currentDocumentChapter;
    private final FingerprintBuilder fingerPrintBuilder = new FingerprintBuilder();
    private final Map<String, NTxObj> globalObjects = new ConcurrentHashMap<>();
    private final NTxDependencyGraph dependencyGraph = new net.thevpc.ntexup.engine.eval.DefaultNTxDependencyGraph();
    private final Set<Object> registeredFutures = Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Map<Object, NTxPendingTask> pendingTasks = new ConcurrentHashMap<>();
    private NTxProgressBindingHandler progressBindingHandler;
    private boolean progressBindingHandlerResolved = false;
    private List<NTxRepository> repositories;
    private NTxSource repositoriesSource;
    private List<NTxRepository> extensionRepositories;
    private NTxSource extensionRepositoriesSource;
    private final List<ThemeUse> usedThemes = Collections.synchronizedList(new ArrayList<>());
    private final List<ImportUse> usedImports = Collections.synchronizedList(new ArrayList<>());
    private final List<ResourceRef> resourceRefs = Collections.synchronizedList(new ArrayList<>());
    private final Set<String> resourceRefKeys = ConcurrentHashMap.newKeySet();

    /**
     * A theme declaration resolved while compiling the document.
     */
    public static class ThemeUse {
        private final NTxSource source;
        private final String declaredId;
        private final NTxThemeId themeId;
        private final String repositoryName;
        private final String repositoryLocation;
        private final NPath themePath;

        public ThemeUse(NTxSource source, String declaredId, NTxThemeId themeId,
                        String repositoryName, String repositoryLocation, NPath themePath) {
            this.source = source;
            this.declaredId = declaredId;
            this.themeId = themeId;
            this.repositoryName = repositoryName;
            this.repositoryLocation = repositoryLocation;
            this.themePath = themePath;
        }

        public NTxSource source() {
            return source;
        }

        public String declaredId() {
            return declaredId;
        }

        public NTxThemeId themeId() {
            return themeId;
        }

        public String repositoryName() {
            return repositoryName;
        }

        public String repositoryLocation() {
            return repositoryLocation;
        }

        public NPath themePath() {
            return themePath;
        }
    }

    /**
     * An import declaration resolved while compiling the document.
     */
    public static class ImportUse {
        private final NTxSource source;
        private final String declaredId;
        private final String resolvedId;

        public ImportUse(NTxSource source, String declaredId, String resolvedId) {
            this.source = source;
            this.declaredId = declaredId;
            this.resolvedId = resolvedId;
        }

        public NTxSource source() {
            return source;
        }

        public String declaredId() {
            return declaredId;
        }

        public String resolvedId() {
            return resolvedId;
        }
    }

    /**
     * A path reference found while compiling or rendering the document. Keeping
     * the declaring source is what lets normalization rewrite the reference in the
     * file that owns it, not blindly in every file.
     */
    public static class ResourceRef {
        private final NTxSource source;
        private final String rawPath;
        private final NPath resolvedPath;

        public ResourceRef(NTxSource source, String rawPath, NPath resolvedPath) {
            this.source = source;
            this.rawPath = rawPath;
            this.resolvedPath = resolvedPath;
        }

        public NTxSource source() {
            return source;
        }

        public String rawPath() {
            return rawPath;
        }

        public NPath resolvedPath() {
            return resolvedPath;
        }
    }

    public class FingerprintBuilder {
        private final Map<String, NDefinition> effectiveDependencies = new HashMap<>();
        private final Map<String, NTxManifestResource> effectiveResources = new LinkedHashMap<>();
        private final LinkedHashMap<String, DefaultNTxDocument.NamedPart> contentFiles = new LinkedHashMap<>();
        private final List<byte[]> sourceFingerprintSources = new ArrayList<>();

        public FingerprintBuilder addLoadedDependency(NDefinition def) {
            if (def != null) {
                effectiveDependencies.put(def.id().shortName(), def);
            }
            return this;
        }

        public Map<String, NDefinition> getEffectiveDependencies() {
            return effectiveDependencies;
        }

        public Map<String, NTxManifestResource> getEffectiveResource() {
            return effectiveResources;
        }

        public FingerprintBuilder addContent(NPath path) {
            List<NPath> paths=new ArrayList<>();
            if (path.toString().contains("*")) {
                paths.addAll(path.walkGlob().toList());
            }else{
                paths.add(path);
            }
            for (NPath nPath : paths) {
                String normalized = nPath.normalize().toString();
                if (!contentFiles.containsKey(normalized)) {
                    if (nPath.exists()) {
                        if (nPath.isDirectory()) {
                            for (NPath pp : nPath.list()) {
                                addContent(pp);
                            }
                        } else if (nPath.isRegularFile()) {
                            NPath s = source().path().orNull();
                            if (s != null && nPath.startsWith(s)) {
                                NOptional<String> r = nPath.stripParent(s);
                                if (!r.isEmpty()) {
                                    if (!contentFiles.containsKey(normalized)) {
                                        contentFiles.put(normalized, new DefaultNTxDocument.NamedPart(
                                                r.get(),
                                                nPath.readBytes()
                                        ));
                                        return this;
                                    }
                                }
                            }
                            contentFiles.put(normalized, new DefaultNTxDocument.NamedPart(
                                    nPath.toString(),
                                    nPath.readBytes()
                            ));
                        }
                    }
                }
            }
            return this;
        }


        public void addSource(byte[] bytes) {
            sourceFingerprintSources.add(bytes);
        }

        public List<byte[]> getSourceFingerprintSources() {
            return sourceFingerprintSources;
        }

        public LinkedHashMap<String, DefaultNTxDocument.NamedPart> getContentFiles() {
            return contentFiles;
        }

        public void addResource(NPath pp, String pathStr) {
            addResource(pp, pathStr, source());
        }

        public void addResource(NPath pp, String pathStr, NTxSource declaringSource) {
            if (pp != null || pathStr != null) {
                String sourceKey = declaringSource == null ? "" : declaringSource.path().map(Object::toString).orElse("");
                String resolvedKey = pp == null ? "" : pp.toString();
                String refKey = sourceKey + "\u0000" + pathStr + "\u0000" + resolvedKey;
                if (resourceRefKeys.add(refKey)) {
                    resourceRefs.add(new ResourceRef(declaringSource, pathStr, pp));
                }
            }
            if (pp == null || pathStr == null) {
                return;
            }
            // If we haven't tracked this logical path yet
            if (!effectiveResources.containsKey(pathStr)) {
                NTxManifestResourceType t = NTxManifestResourceType.LOCAL;
                String sval = (pathStr != null) ? pathStr : pp.toString();
                String pps = pp.toString();

                // 1. Protocol Identification
                if (pps.startsWith("http:") || pps.startsWith("https:")) {
                    // Strict check for non-portable hostnames
                    if (pps.contains("://localhost") ||
                            pps.contains("://127.") ||
                            pps.contains("://192.168.")) {
                        t = NTxManifestResourceType.DETACHED;
                    } else {
                        t = NTxManifestResourceType.EXTERNAL;
                    }
                }
                // 2. File System Boundary Identification
                else {
                    NPath sp = source().path().orNull();
                    // A resource is LOCAL only if it exists within the project folder
                    if (sp != null && pp.isFile() && pp.startsWith(sp)) {
                        t = NTxManifestResourceType.LOCAL;
                        // Store as relative path to ensure the ZIP remains portable
                        sval = pp.stripParent(sp).toString();
                    } else {
                        // It's an absolute path outside the project: cannot be easily bundled
                        t = NTxManifestResourceType.DETACHED;
                    }
                }

                // 3. Register with Hash
                if(pp.exists()) {
                    effectiveResources.put(pathStr, new NTxManifestResource()
                            .setFingerprint(NDigest.of().source(pp).computeString())
                            .setType(t)
                            .setLastVisited(Instant.now())
                            .setValue(sval)
                    );
                }
            }
        }
    }

    public NTxCompiledDocumentImpl(NTxDocument rawDocument, NTxEngine engine) {
        this.rawDocument = rawDocument;
        this.engine = engine;
        int _warnPageCount = this.engine.getEnv("warnPageCount").flatMap(x -> NLiteral.of(x).asInt()).orElse(DEFAULT_WARN_PAGE_COUNT);
        int _maxPageCount = this.engine.getEnv("maxPageCount").flatMap(x -> NLiteral.of(x).asInt()).orElse(DEFAULT_MAX_PAGE_COUNT);
        if (_maxPageCount < _warnPageCount) {
            _maxPageCount = _warnPageCount;
        }
        if (_warnPageCount <= 0) {
            _warnPageCount = DEFAULT_WARN_PAGE_COUNT;
        }
        if (_maxPageCount <= 0) {
            _maxPageCount = DEFAULT_MAX_PAGE_COUNT;
        }
        if (_maxPageCount < _warnPageCount) {
            _maxPageCount = _warnPageCount;
        }
        this.maxPageCount = _maxPageCount;
        this.warnPageCount = _warnPageCount;
    }

    @Override
    public NOptional<NTxObj> getGlobalObject(String name) {
        return NOptional.ofNamed(globalObjects.get(name), name);
    }

    @Override
    public NTxCompiledDocument setGlobalObject(String name, NTxObj obj) {
        NTxObj previous = globalObjects.get(name);
        if (java.util.Objects.equals(previous, obj)) {
            return this;
        }
        if (previous instanceof net.thevpc.ntexup.api.eval.NTxFutureObj && obj instanceof net.thevpc.ntexup.api.eval.NTxFutureObj) {
            if (java.util.Objects.equals(((net.thevpc.ntexup.api.eval.NTxFutureObj) previous).rawFuture(), ((net.thevpc.ntexup.api.eval.NTxFutureObj) obj).rawFuture())) {
                return this;
            }
        }
        if (obj == null) {
            globalObjects.remove(name);
        } else {
            globalObjects.put(name, obj);
            if (net.thevpc.ntexup.api.eval.NTxFutureUtils.isFuture(obj)) {
                registerFuture(obj);
            }
            if (obj instanceof net.thevpc.ntexup.api.eval.NTxFutureObj) {
                ((net.thevpc.ntexup.api.eval.NTxFutureObj) obj).addListener(() -> {
                    dependencyGraph.notifyBindingUpdated(name);
                });
            }
        }
        if (previous instanceof net.thevpc.ntexup.api.eval.NTxFutureObj) {
            ((net.thevpc.ntexup.api.eval.NTxFutureObj) previous).triggerListeners();
        }
        dependencyGraph.notifyBindingUpdated(name);
        return this;
    }

    @Override
    public void registerFuture(Object future) {
        if (future != null) {
            if (!net.thevpc.ntexup.api.eval.NTxFutureUtils.isReady(future)) {
                registeredFutures.add(future);
            }
        }
    }

    @Override
    public void registerTask(String name, Object future) {
        registerFuture(future);
        if (future != null && name != null && !net.thevpc.ntexup.api.eval.NTxFutureUtils.isReady(future)) {
            pendingTasks.computeIfAbsent(future, f -> new NTxPendingTask(name, f));
        }
    }

    @Override
    public List<NTxPendingTask> pendingTasks() {
        pendingTasks.values().removeIf(NTxPendingTask::isDone);
        List<NTxPendingTask> tasks = new ArrayList<>(pendingTasks.values());
        tasks.sort(Comparator.comparingLong(NTxPendingTask::elapsedMillis).reversed());
        return tasks;
    }

    @Override
    public void registerProgressBinding(String name, net.thevpc.ntexup.api.eval.NTxFuture<?> future) {
        if (name == null || future == null) return;
        NTxProgressBindingHandler handler = resolveProgressBindingHandler();
        if (handler != null) {
            handler.register(this, name, future);
        }
    }

    private NTxProgressBindingHandler resolveProgressBindingHandler() {
        if (progressBindingHandlerResolved) {
            return progressBindingHandler;
        }
        progressBindingHandlerResolved = true;
        try {
            ClassLoader cl = engine.getEngineClassLoader().asClassLoader();
            java.util.ServiceLoader<NTxProgressBindingHandler> loader =
                    java.util.ServiceLoader.load(NTxProgressBindingHandler.class, cl);
            for (NTxProgressBindingHandler h : loader) {
                progressBindingHandler = h;
                break;
            }
        } catch (Exception ignored) {
        }
        return progressBindingHandler;
    }

    @Override
    public boolean hasPendingFutures() {
        registeredFutures.removeIf(net.thevpc.ntexup.api.eval.NTxFutureUtils::isReady);
        for (Object f : registeredFutures) {
            if (net.thevpc.ntexup.api.eval.NTxFutureUtils.isFuture(f) && !net.thevpc.ntexup.api.eval.NTxFutureUtils.isReady(f)) {
                return true;
            }
        }
        for (NTxObj obj : globalObjects.values()) {
            if (net.thevpc.ntexup.api.eval.NTxFutureUtils.isFuture(obj) && !net.thevpc.ntexup.api.eval.NTxFutureUtils.isReady(obj)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public void awaitFutures() {
        awaitFutures(1, TimeUnit.HOURS);
    }

    @Override
    public void awaitFutures(long timeout, TimeUnit unit) {
        long endNanos = System.nanoTime() + unit.toNanos(timeout);
        boolean anyPending = true;
        while (anyPending) {
            anyPending = false;
            for (Object f : new ArrayList<>(registeredFutures)) {
                if (net.thevpc.ntexup.api.eval.NTxFutureUtils.isFuture(f) && !net.thevpc.ntexup.api.eval.NTxFutureUtils.isReady(f)) {
                    anyPending = true;
                    long remainingMs = Math.max(1, TimeUnit.NANOSECONDS.toMillis(endNanos - System.nanoTime()));
                    try {
                        net.thevpc.ntexup.api.eval.NTxFutureUtils.await(f, remainingMs, TimeUnit.MILLISECONDS);
                    } catch (Throwable ignored) {
                    }
                }
            }
            for (NTxObj obj : new ArrayList<>(globalObjects.values())) {
                if (net.thevpc.ntexup.api.eval.NTxFutureUtils.isFuture(obj) && !net.thevpc.ntexup.api.eval.NTxFutureUtils.isReady(obj)) {
                    anyPending = true;
                    long remainingMs = Math.max(1, TimeUnit.NANOSECONDS.toMillis(endNanos - System.nanoTime()));
                    try {
                        net.thevpc.ntexup.api.eval.NTxFutureUtils.await(obj, remainingMs, TimeUnit.MILLISECONDS);
                    } catch (Throwable ignored) {
                    }
                }
            }
            if (System.nanoTime() >= endNanos) {
                break;
            }
        }
    }

    @Override
    public NTxDependencyGraph dependencyGraph() {
        return dependencyGraph;
    }

    public boolean isSuccessfullyLoaded() {
        return successfullyLoaded;
    }

    public NTxCompiledDocumentImpl setSuccessfullyLoaded(boolean successfullyLoaded) {
        this.successfullyLoaded = successfullyLoaded;
        return this;
    }

    public void addDependencyFingerprintPart(NDefinition dependency) {
        fingerPrintBuilder.addLoadedDependency(dependency);
    }

    public void addSourceFingerprintPart(String name, byte[] bytes) {
        fingerPrintBuilder.addSource(bytes);
    }

    public FingerprintBuilder getFingerPrintBuilder() {
        return fingerPrintBuilder;
    }

    /**
     * The ordered repositories declared by the document, or the built-in
     * {@code default} GitHub repository when the document declared none.
     */
    public List<NTxRepository> getRepositories() {
        if (repositories == null || repositories.isEmpty()) {
            return List.of(NTxRepository.defaultRepository());
        }
        return Collections.unmodifiableList(repositories);
    }

    /**
     * The repositories explicitly declared by the document, or {@code null}.
     */
    public List<NTxRepository> getDeclaredRepositories() {
        return repositories == null ? null : Collections.unmodifiableList(repositories);
    }

    public NTxSource getRepositoriesSource() {
        return repositoriesSource;
    }

    public void setRepositories(List<NTxRepository> repositories, NTxSource source) {
        this.repositories = repositories == null ? new ArrayList<>() : new ArrayList<>(repositories);
        this.repositoriesSource = source;
    }

    public List<NTxRepository> getExtensionRepositories() {
        if (extensionRepositories == null) {
            return List.of();
        }
        return Collections.unmodifiableList(extensionRepositories);
    }

    public NTxSource getExtensionRepositoriesSource() {
        return extensionRepositoriesSource;
    }

    public void setExtensionRepositories(List<NTxRepository> repositories, NTxSource source) {
        this.extensionRepositories = repositories == null ? new ArrayList<>() : new ArrayList<>(repositories);
        this.extensionRepositoriesSource = source;
    }

    public void addThemeUse(ThemeUse use) {
        if (use != null) {
            usedThemes.add(use);
        }
    }

    public List<ThemeUse> getUsedThemes() {
        return new ArrayList<>(usedThemes);
    }

    public void addImportUse(ImportUse use) {
        if (use != null) {
            usedImports.add(use);
        }
    }

    public List<ImportUse> getUsedImports() {
        return new ArrayList<>(usedImports);
    }

    public List<ResourceRef> getResourceRefs() {
        return new ArrayList<>(resourceRefs);
    }

    public void addMonitoredSource(NPath path) {
        sourceMonitor().add(path);
        fingerPrintBuilder.addContent(path);
    }

    @Override
    public NTxSourceMonitor sourceMonitor() {
        return resources;
    }

    @Override
    public NTxSource source() {
        return rawDocument.root().source();
    }

    @Override
    public NTxDocument document() {
        if (document == null) {
            try {
                document = new NTxCompiler(engine()).compileDocument(this).get();
                unparsed.push(new NTxNodeAndContext(document.root(), null));
            } catch (Exception ex) {
                ex.printStackTrace();
                engine.log().log(NMsg.ofC("compile document failed %s", ex));
                this.currentThrowable = ex;
            }
        }
        if (document == null) {
            document = engine.documentFactory().ofDocument(null);
        }
        return document;
    }

    @Override
    public boolean isCompiled() {
        return document != null;
    }

    @Override
    public NTxDocument rawDocument() {
        return rawDocument;
    }

    @Override
    public String title() {
        if (rawDocument == null) {
            return "New Document";
        }
        NTxSource source = source();

        if (source == null) {
            return ("New Document");
        } else {
            return (String.valueOf(source));
        }
    }

    @Override
    public NTxEngine engine() {
        return engine;
    }

    @Override
    public List<NTxCompiledPage> pages() {
        return NCollections.list(pagesIterator());
    }

//    public NOptional<NTxManifestVerificationResult> verifyManifestElement(NElement element) {
//        return new NTxManifestElementMetaDataBuilder(this, engine).verifyManifest(element);
//    }

    public void saveManifest(NTxManifestOptions options) {

    }

    public NTxManifest computeManifest(NTxManifestOptions options) {
        return new NTxManifestElementMetaDataBuilder(this, engine).computeManifestElement(options);
    }

    @Override
    public NElement toElement(boolean semantic) {
        NObjectElementBuilder ob = NElement.ofObjectBuilder();
        ob.add("pages",
                NElement.ofArray(
                        pages().stream().map(x -> x.toElement(semantic)).toArray(NElement[]::new)
                )
        );
        return ob.build();
    }

    public NOptional<NTxCompiledPage> page(int index) {
        if (index < 0) {
            return NOptional.ofNamedEmpty("page " + index);
        }
        // check cache first before iterating
        if (index < compiledPages.size()) {
            return NOptional.of(compiledPages.get(index));
        }
        return NClosable.callWith(pagesIterator(), it -> {
            int currIndex = 0;
            while (it.hasNext()) {
                NTxCompiledPage o = it.next();
                if (index == currIndex) {
                    return NOptional.of(o);
                }
                currIndex++;
            }
            return NOptional.ofNamedEmpty("page " + index);
        });
    }

    @Override
    public Iterator<NTxCompiledPage> pagesIterator() {
        return new Iterator<NTxCompiledPage>() {
            int index = 0;

            @Override
            public boolean hasNext() {
                document();
                while (true) {
                    if (index < compiledPages.size()) {
                        return true;
                    } else {
                        if (!readMore()) {
                            onAfterLoadingAllPages();
                            return false;
                        }
                    }
                }
            }

            @Override
            public NTxCompiledPage next() {
                NTxCompiledPage p = compiledPages.get(index);
                index++;
                return p;
            }
        };
    }

    private class PendingAutoPage {
        NTxNode newPage;
        public NTxResolutionContext context;

        public PendingAutoPage(NTxResolutionContext context) {
            this.context = context;
            newPage = engine.documentFactory().ofPage();
            newPage.setParent(context.node());
        }

        public void addChild(NTxNodeAndContext part) {
            if (newPage.source() == null) {
                newPage.setSource(part.node.source());
            }
            newPage.add(part.node);
        }
    }

    /** The context a node was generated in (a loop iteration, a call), or the one it was queued with. */
    private static NTxResolutionContext contextOf(NTxNodeAndContext part) {
        Object generated = part.node.getUserObject(NTxCompiler.GENERATION_CONTEXT).orNull();
        return generated instanceof NTxResolutionContext gc ? gc : part.context;
    }

    private boolean readMore() {
        if (maxExceeded) {
            return false;
        }
        List<NTxNodeAndContext> pendingInstr = new ArrayList<>();
        PendingAutoPage pendingAutoPage = null;
        MyNTxPageCompileListener onCompile = new MyNTxPageCompileListener();
        while (!unparsed.isEmpty()) {
            NTxNodeAndContext part = unparsed.pop();
            if (part.node.isDisabled()) {
                continue;
            }
            switch (part.node.type()) {
                case NTxNodeType.PAGE: {
                    if (pendingAutoPage != null) {
                        safeAddPage(new NTxCompiledPageImpl(pendingAutoPage.newPage, this, compiledPages.size(), pendingAutoPage.context, pendingInstr, onCompile));
                        pendingInstr.clear();
                        pendingAutoPage = null;
                    }
                    NTxResolutionContext pageContext = contextOf(part);
                    safeAddPage(new NTxCompiledPageImpl(part.node, this, compiledPages.size(), pageContext, pendingInstr, onCompile));
                    pendingInstr.clear();
                    return true;
                }
                case NTxNodeType.CTRL_ASSIGN:
                case NTxNodeType.CTRL_ASSIGN_DEFAULT:
                case NTxNodeType.CTRL_DEFINE: {
                    if (pendingAutoPage != null) {
                        safeAddPage(new NTxCompiledPageImpl(pendingAutoPage.newPage, this, compiledPages.size(), pendingAutoPage.context, pendingInstr, onCompile));
                        pendingInstr.clear();
                        pendingAutoPage = null;
                    }
                    part.run(document(), engine, this, null, false);
                    captureDocumentChapter(part);
                    pendingInstr.add(part);
                    break;
                }
                case NTxNodeType.PAGE_GROUP:
                {
                    if (pendingAutoPage != null) {
                        safeAddPage(new NTxCompiledPageImpl(pendingAutoPage.newPage, this, compiledPages.size(), pendingAutoPage.context, pendingInstr, onCompile));
                        pendingInstr.clear();
                        pendingAutoPage = null;
                    }
                    NTxResolutionContext c = engine.newContext(part.node, document, this, null, part.context);
                    List<NTxNode> children = part.node.children();
                    Object callSource = part.node.getUserObject("callSource").orNull();
                    for (int i = children.size() - 1; i >= 0; i--) {
                        NTxNode child = children.get(i);
                        if (callSource != null && !child.getUserObject("callSource").isPresent()) {
                            child.setUserObject("callSource", callSource);
                        }
                        unparsed.push(new NTxNodeAndContext(child, c));
                    }
                    break;
                }
                case NTxNodeType.BLOCK: {
                    NTxResolutionContext c = engine.newContext(part.node, document, this, null, contextOf(part));
                    List<NTxNode> children = part.node.children();
                    Object callSource = part.node.getUserObject("callSource").orNull();
                    for (int i = children.size() - 1; i >= 0; i--) {
                        NTxNode child = children.get(i);
                        if (callSource != null && !child.getUserObject("callSource").isPresent()) {
                            child.setUserObject("callSource", callSource);
                        }
                        unparsed.push(new NTxNodeAndContext(child, c));
                    }
                    break;
                }
                case NTxNodeType.FRAGMENT: {
                    NTxResolutionContext c = part.context;
                    List<NTxNode> children = part.node.children();
                    for (int i = children.size() - 1; i >= 0; i--) {
                        unparsed.push(new NTxNodeAndContext(children.get(i), c));
                    }
                    break;
                }
                case NTxNodeType.CTRL_CALL: {
                    if (part.context.inPage()) {
                        if (pendingAutoPage == null) {
                            pendingAutoPage = new PendingAutoPage(part.context);
                            pendingAutoPage.addChild(part);
                        } else if (pendingAutoPage.context != part.context) {
                            safeAddPage(new NTxCompiledPageImpl(pendingAutoPage.newPage, this, compiledPages.size(), pendingAutoPage.context, pendingInstr, onCompile));
                            pendingInstr.clear();

                            pendingAutoPage = new PendingAutoPage(part.context);
                            pendingAutoPage.addChild(part);
                            // keep reading: returning here dropped the page just started
                            continue;
                        } else {
                            pendingAutoPage.addChild(part);
                        }
                    } else {
                        // a call made inside a document-level loop is expanded in the context of its iteration
                        NTxResolutionContext c = contextOf(part).copy();
                        List<NTxNode> pushMe = new ArrayList<>();
                        c.doWithChild(part.node, null, cc -> {
                            engine.compileNode(cc, new CompileNodeVisitor() {
                                @Override
                                public void visitNode(NTxNode node, NTxResolutionContext context) {
                                    Object cs = part.node.getUserObject("callSource").orNull();
                                    if (cs == null) {
                                        cs = part.node.source();
                                    }
                                    if (cs != null && !node.getUserObject("callSource").isPresent()) {
                                        node.setUserObject("callSource", cs);
                                    }
                                    pushMe.add(node);
                                }

                                @Override
                                public void visitRule(NTxStyleRule a, NTxResolutionContext context) {
                                    part.node.addRule(a);
                                }

                                @Override
                                public void visitDefinition(NTxNodeDef a, NTxResolutionContext context) {
                                    pushMe.add(a);
                                }

                                @Override
                                public void visitFunction(NTxFunction a, NTxResolutionContext context) {

                                }

                                @Override
                                public void visitProperty(NTxProp a, NTxResolutionContext context) {
                                    part.node.setProperty(a);
                                }

                                @Override
                                public void visitVar(String varName, NTxVar nTxVar, NTxResolutionContext context) {

                                }
                            });
                        });
                        for (int i = pushMe.size() - 1; i >= 0; i--) {
                            NTxNodeAndContext pp = new NTxNodeAndContext(pushMe.get(i), c);
                            if (pp.node == part.node) {
                                engine.log().log(NMsg.ofC("unable to compile %s", part.node));
                                if (pendingAutoPage == null) {
                                    pendingAutoPage = new PendingAutoPage(pp.context);
                                    pendingAutoPage.addChild(pp);
                                } else if (pendingAutoPage.context != pp.context) {
                                    safeAddPage(new NTxCompiledPageImpl(pendingAutoPage.newPage, this, compiledPages.size(), pendingAutoPage.context, pendingInstr, onCompile));
                                    pendingInstr.clear();

                                    pendingAutoPage = new PendingAutoPage(pp.context);
                                    pendingAutoPage.addChild(pp);
                                } else {
                                    pendingAutoPage.addChild(pp);
                                }
                            } else {
                                unparsed.push(pp);
                            }
                        }
                    }
                    break;
                }
                case NTxNodeType.GROUP:
                default: {
                    if (pendingAutoPage == null) {
                        pendingAutoPage = new PendingAutoPage(part.context);
                        pendingAutoPage.addChild(part);
                    } else if (pendingAutoPage.context != part.context) {
                        safeAddPage(new NTxCompiledPageImpl(pendingAutoPage.newPage, this, compiledPages.size(), pendingAutoPage.context, pendingInstr, onCompile));
                        pendingInstr.clear();

                        pendingAutoPage = new PendingAutoPage(part.context);
                        pendingAutoPage.addChild(part);
                    } else {
                        pendingAutoPage.addChild(part);
                    }
                }
            }
        }
        if (pendingAutoPage != null) {
            safeAddPage(new NTxCompiledPageImpl(pendingAutoPage.newPage, this, compiledPages.size(), pendingAutoPage.context, pendingInstr, onCompile));
            pendingInstr.clear();
            pendingAutoPage = null;
            return true;
        }
        trailingInstrs.addAll(pendingInstr);
        return false;
    }

    private void onAfterLoadingAllPages() {
        if (!allPagesLoaded) {
            allPagesLoaded = true;
        }
    }

    /**
     * Tracks the conventional {@code documentChapter="..."} assignment as pages
     * are scheduled in source order, so each page can carry its chapter as
     * slide metadata (used by search results and the go-to-slide outline).
     */
    private void captureDocumentChapter(NTxNodeAndContext part) {
        NTxProp nameProp = part.node.getProperty(NTxPropName.NAME).orNull();
        if (nameProp == null) {
            return;
        }
        String name = nameProp.getValue().asStringValue().orNull();
        if (!"documentChapter".equals(name)) {
            return;
        }
        NTxProp valueProp = part.node.getProperty(NTxPropName.VALUE).orNull();
        if (valueProp == null) {
            return;
        }
        NElement value = part.context.evalExpression(valueProp.getValue()).orNull();
        String s = value == null ? null : value.asStringValue().orNull();
        if (s != null) {
            currentDocumentChapter = s.trim();
        }
    }

    private boolean safeAddPage(NTxCompiledPageImpl a) {
        // chapter convention: a top-level `documentChapter="..."` assignment
        // applies to every page that follows it in source order
        NTxSlideMeta.setIfBetter(a.rawPage(), NTxSlideMeta.CHAPTER, currentDocumentChapter, Integer.MAX_VALUE);
        compiledPages.add(a);
        try {
            scanPageDependencies(a.rawPage(), a.index());
        } catch (Exception e) {
            this.engine.log().log(NMsg.ofC("unexpected error : %s", e).asWarning(e));
        }
// soft limit — warn but continue
        if (compiledPages.size() > warnPageCount) {
            this.engine.log().log(NMsg.ofC("page count %d exceeds warning threshold", compiledPages.size()).asWarning());
        }
// hard limit — stop generating
        if (compiledPages.size() > maxPageCount) {
            this.engine.log().log(NMsg.ofC("page count %d exceeds maximum, stopping", compiledPages.size()).asError());
            maxExceeded = true;
            return false; // in readMore()
        }
        return true;
    }

    private void scanPageDependencies(NTxNode node, int pageIndex) {
        if (node == null) return;
        scanElementDependencies(node.getRaw(), pageIndex);
        for (NTxProp prop : node.getProperties()) {
            if (prop != null) {
                scanElementDependencies(prop.getValue(), pageIndex);
            }
        }
        for (NTxNode child : node.children()) {
            scanPageDependencies(child, pageIndex);
        }
    }

    private void scanElementDependencies(NElement elem, int pageIndex) {
        if (elem == null) return;
        if (elem.isName() || elem.type() == NElementType.NAME) {
            String name = elem.asStringValue().orElse(null);
            if (name != null && !name.isEmpty()) {
                dependencyGraph.addDependency(name, null, pageIndex);
            }
        }
        if (elem.type() == NElementType.FLAT_EXPR) {
            NFlatExprElement flat = (NFlatExprElement) elem;
            for (NElement child : flat.children()) {
                scanElementDependencies(child, pageIndex);
            }
        }
        if (elem.type() == NElementType.BINARY_OPERATOR) {
            NBinaryOperatorElement bin = (NBinaryOperatorElement) elem;
            if (bin.operatorSymbol() == NOperatorSymbol.DOT) {
                String dotted = toDottedString(bin);
                if (dotted != null && !dotted.isEmpty()) {
                    dependencyGraph.addDependency(dotted, null, pageIndex);
                }
            }
            scanElementDependencies(bin.firstOperand(), pageIndex);
            scanElementDependencies(bin.secondOperand(), pageIndex);
        }
        if (elem.isPair() || elem.type() == NElementType.PAIR) {
            NPairElement p = (NPairElement) elem;
            scanElementDependencies(p.key(), pageIndex);
            scanElementDependencies(p.value(), pageIndex);
        }
        if (elem.asParametrizedContainer().isPresent()) {
            for (NElement param : elem.asParametrizedContainer().get().params().orElse(Collections.emptyList())) {
                scanElementDependencies(param, pageIndex);
            }
        }
        if (elem.asObject().isPresent()) {
            for (NElement child : elem.asObject().get().children()) {
                scanElementDependencies(child, pageIndex);
            }
        }
        if (elem.asArray().isPresent()) {
            for (NElement child : elem.asArray().get().children()) {
                scanElementDependencies(child, pageIndex);
            }
        }
    }

    private String toDottedString(NElement elem) {
        if (elem == null) return null;
        if (elem.isName() || elem.isAnyString()) {
            return elem.asStringValue().orElse(null);
        }
        if (elem.type() == NElementType.FLAT_EXPR) {
            try {
                return toDottedString(((NFlatExprElement) elem).reshape());
            } catch (Exception ignored) {}
        }
        if (elem.type() == NElementType.BINARY_OPERATOR) {
            NBinaryOperatorElement bin = (NBinaryOperatorElement) elem;
            if (bin.operatorSymbol() == NOperatorSymbol.DOT) {
                String left = toDottedString(bin.firstOperand());
                String right = toDottedString(bin.secondOperand());
                if (left != null && right != null) {
                    return left + "." + right;
                }
            }
        }
        return null;
    }

    public void onBeforeCompileImpl(NTxCompiledPage a) {
        for (int i = 0; i < compiledPages.size(); i++) {
            if (i < a.index()) {
                NTxCompiledPageImpl nTxCompiledPage = (NTxCompiledPageImpl) compiledPages.get(i);
                nTxCompiledPage.initialize();
            } else {
                break;
            }
        }
    }

    public void onAfterCompileImpl(NTxCompiledPage a) {
        for (int i = 0; i < compiledPages.size(); i++) {
            if (!compiledPages.get(i).isCompiled()) {
                return;
            }
        }
        if (!unparsed.isEmpty()) {
            return;
        }
        for (NTxNodeAndContext trailingInstr : trailingInstrs) {
            trailingInstr.run(document, engine, this, a, false);
        }
    }

    @Override
    public Throwable currentThrowable() {
        return currentThrowable;
    }

    private class MyNTxPageCompileListener implements NTxPageCompileListener {
        @Override
        public void onBeforeCompile(NTxCompiledPage a) {
            onBeforeCompileImpl(a);
        }

        @Override
        public void onAfterCompile(NTxCompiledPage a) {
            onAfterCompileImpl(a);
        }
    }
}
