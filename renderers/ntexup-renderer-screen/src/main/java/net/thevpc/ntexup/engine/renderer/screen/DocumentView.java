package net.thevpc.ntexup.engine.renderer.screen;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.api.source.NTxSourceMonitor;
import net.thevpc.ntexup.api.renderer.*;


import net.thevpc.ntexup.engine.impl.NTxCompiledDocumentImpl;
import net.thevpc.ntexup.engine.renderer.screen.components.RatioPanel;
import net.thevpc.ntexup.api.util.NTxUtilsImages;

import net.thevpc.ntexup.engine.renderer.screen.components.PresentationHud;
import net.thevpc.ntexup.engine.renderer.screen.search.NTxSlideIndex;
import net.thevpc.ntexup.engine.renderer.screen.search.SlideHighlightManager;
import net.thevpc.ntexup.engine.renderer.screen.search.SlideSearchDialog;
import net.thevpc.ntexup.engine.renderer.screen.navigation.NTxSlideTitleIndex;
import net.thevpc.ntexup.engine.renderer.screen.navigation.SlideGotoDialog;
import net.thevpc.ntexup.engine.renderer.screen.navigation.SlideOutlinePanel;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.util.*;
import java.util.List;
import java.util.Timer;
import java.util.Comparator;

import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NColor;

import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

public class DocumentView implements NTxDocumentView {

    NTxCompiledDocument compiledDocument;
    private NTxDocumentRendererSupplier documentSupplier;
    NTxEngine engine;
    private List<PageView> pageViews = new ArrayList<>();
    JFrame frame;
    DocumentViewContentPanel contentPane;
    PageView currentShowingPage;
    private Map<String, PageView> pagesMapById = new HashMap<>();
    private Map<Integer, PageView> pagesMapByIndex = new HashMap<>();
    private Timer resourceMonitorTimer;
    private javax.swing.Timer loadingAnimationTimer;
    private PresentationHud hud;
    private InkOverlay ink;
    private PresenterWindow presenter;
    private boolean isFullScreen = false;
    private Rectangle windowedBounds;
    private static final ExecutorService ASYNC_LOADER = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "DocumentView-AsyncLoader");
        t.setDaemon(true);
        return t;
    });
    private static final AtomicLong RENDER_SEQ = new AtomicLong();
    static final ExecutorService PAGE_RENDER_LOADER =
            new ThreadPoolExecutor(1, 1, 0L, TimeUnit.MILLISECONDS, new PriorityBlockingQueue<>(64, (a, b) -> {
                if (!(a instanceof RenderTask)) {
                    return 0;
                }
                if (!(b instanceof RenderTask)) {
                    return 0;
                }
                RenderTask ta = (RenderTask) a;
                RenderTask tb = (RenderTask) b;
                int c = Integer.compare(tb.priority, ta.priority);
                return c != 0 ? c : Long.compare(ta.seq, tb.seq);
            }), r -> {
                Thread t = new Thread(r, "DocumentView-PageRenderer");
                t.setDaemon(true);
                return t;
            });

    static void submitRender(Runnable r, boolean priority) {
        PAGE_RENDER_LOADER.execute(new RenderTask(r, priority ? 1 : 0, RENDER_SEQ.incrementAndGet()));
    }

    private static final class RenderTask implements Runnable {
        final Runnable delegate;
        final int priority;
        final long seq;

        RenderTask(Runnable delegate, int priority, long seq) {
            this.delegate = delegate;
            this.priority = priority;
            this.seq = seq;
        }

        @Override
        public void run() {
            delegate.run();
        }
    }
    private boolean inCheckResourcesChanged;
    private boolean inLoadDocument;
    Throwable currentThrowable;
    NTxDocumentRendererListener listener;
    private NTxDocumentRendererContext rendererContext = new NTxDocumentRendererContextImpl();
    private boolean isShown;
    private boolean closed;
    public float defaultDocumentRatio = 842.0F / 595.0F;
    public float documentRatio = defaultDocumentRatio;
    public ScreenDocumentRenderer renderer;
    public NTxDocumentViewManager documentViewManager;
    public List<NTxDocumentViewListener> listeners = new ArrayList<>();
    // ---- Find in Slides (Ctrl+F): MVC highlight model + dialog ----
    private SlideHighlightManager highlightManager;
    private SlideSearchDialog findDialog;
    private long findDialogDismissedAt;
    private boolean searchIndexBuilding;
    // ---- Go to Slide (Ctrl+G): static slide outline + navigator dialog ----
    private NTxSlideTitleIndex slideTitleIndex;
    private SlideGotoDialog gotoDialog;
    private long gotoDialogDismissedAt;
    private boolean slideTitleIndexBuilding;
    // ---- Outline explorer (Ctrl+Shift+O): side panel over the same outline ----
    /** frame content pane: outline (WEST, lazily added) + slides (CENTER) */
    private JPanel rootPanel;
    private SlideOutlinePanel outlinePanel;
    /** outline visibility is remembered separately for windowed / fullscreen */
    private boolean outlineWantedWindowed;
    private boolean outlineWantedFullScreen;

    public DocumentView(NTxDocumentRendererSupplier documentSupplier,
                        NTxEngine engine, NTxDocumentRendererListener listener, ScreenDocumentRenderer renderer) {
        this.documentSupplier = documentSupplier;
        this.listener = listener;
        this.engine = engine;
        this.renderer = renderer;
        documentViewManager = renderer.getProperty(NTxDocumentViewManager.class).orNull();
        frame = new JFrame();
        frame.setTitle("NTexup Viewer");
        frame.setIconImage(
                NTxUtilsImages.resizeImage(
                        new ImageIcon(getClass().getResource("/net/thevpc/ntexup/ntexup-logo.png")).getImage(),
                        512, 512)
        );
        contentPane = new DocumentViewContentPanel(this);
//        contentPane.setFocusTraversalKeysEnabled(false);
        rootPanel = new JPanel(new BorderLayout());
        rootPanel.setBackground(new Color(NColor.GRAY_15.rgb()));
        rootPanel.add(contentPane, BorderLayout.CENTER);
        frame.setContentPane(rootPanel);
        reloadDocumentAsync();
        frame.setSize(PageView.REF_SIZE);
        frame.setDefaultCloseOperation(WindowConstants.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                if (confirmInkSaved()) {
                    close();
                }
            }
        });
        prepareContentPane();
        resourceMonitorTimer = new Timer("DocumentViewResourcesMonitor", true);
        resourceMonitorTimer.scheduleAtFixedRate(new TimerTask() {
            @Override
            public void run() {
                checkResourcesChanged();
            }
        }, 3000, 1000);
        SwingUtilities.invokeLater(() -> frame.setVisible(true));
    }

    @Override
    public void close() {
        if (closed) {
            return;
        }
        closed = true;
        for (PageView pv : pageViews) {
            pv.discard();
        }
        if (findDialog != null) {
            findDialog.dispose();
            findDialog = null;
        }
        if (gotoDialog != null) {
            gotoDialog.dispose();
            gotoDialog = null;
        }
        if (resourceMonitorTimer != null) {
            resourceMonitorTimer.cancel();
        }
        stopLoadingAnimation();
        frame.setVisible(false);
        for (NTxDocumentViewListener nTxDocumentViewListener : listeners.toArray(new NTxDocumentViewListener[0])) {
            nTxDocumentViewListener.documentClosed(this);
        }
        frame.dispose();
    }

    @Override
    public void addDocumentListener(NTxDocumentViewListener r) {
        if (r != null) {
            this.listeners.add(r);
        }
    }

    @Override
    public void removeDocumentListener(NTxDocumentViewListener r) {
        this.listeners.remove(r);
    }

    @Override
    public String getTitle() {
        return frame.getTitle();
    }

    public NTxCompiledDocument compiledDocument() {
        return compiledDocument;
    }

    public boolean isFullScreen() {
        return isFullScreen;
    }

    public void toggleFullScreen() {
        setFullScreen(!isFullScreen);
    }

    public void setFullScreen(boolean fullScreen) {
        if (this.isFullScreen == fullScreen) {
            return;
        }
        this.isFullScreen = fullScreen;
        SwingUtilities.invokeLater(() -> {
            frame.dispose();
            if (isFullScreen) {
                windowedBounds = frame.getBounds();
                frame.setUndecorated(true);
                GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
                GraphicsDevice gd = ge.getDefaultScreenDevice();
                try {
                    if (gd.isFullScreenSupported()) {
                        gd.setFullScreenWindow(frame);
                    } else {
                        frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
                        frame.setVisible(true);
                    }
                } catch (Exception ex) {
                    frame.setExtendedState(JFrame.MAXIMIZED_BOTH);
                    frame.setVisible(true);
                }
            } else {
                GraphicsEnvironment ge = GraphicsEnvironment.getLocalGraphicsEnvironment();
                GraphicsDevice gd = ge.getDefaultScreenDevice();
                if (gd.getFullScreenWindow() == frame) {
                    gd.setFullScreenWindow(null);
                }
                frame.setUndecorated(false);
                frame.setExtendedState(JFrame.NORMAL);
                if (windowedBounds != null) {
                    frame.setBounds(windowedBounds);
                } else {
                    frame.setSize(PageView.REF_SIZE);
                    frame.setLocationRelativeTo(null);
                }
                frame.setVisible(true);
            }
            applyOutlineVisibility();
            repositionHud();
            contentPane.requestFocusInWindow();
        });
    }

    public void repositionHud() {
        if (ink != null) {
            JLayeredPane lp = frame.getLayeredPane();
            ink.setBounds(0, 0, lp.getWidth(), lp.getHeight());
        }
        if (hud != null) {
            int hudW = Math.min(450, frame.getWidth() - 40);
            int hudH = 38;
            int hudX = (frame.getWidth() - hudW) / 2;
            int hudY = frame.getHeight() - hudH - (isFullScreen ? 25 : 55);
            hud.setBounds(hudX, hudY, hudW, hudH);
        }
    }

    private void startLoadingAnimation() {
        SwingUtilities.invokeLater(() -> {
            if (loadingAnimationTimer == null) {
                loadingAnimationTimer = new javax.swing.Timer(40, e -> {
                    if (isPageLoading()) {
                        contentPane.repaint();
                    } else {
                        stopLoadingAnimation();
                    }
                });
            }
            if (!loadingAnimationTimer.isRunning()) {
                loadingAnimationTimer.start();
            }
        });
    }

    private void stopLoadingAnimation() {
        SwingUtilities.invokeLater(() -> {
            if (loadingAnimationTimer != null && loadingAnimationTimer.isRunning()) {
                loadingAnimationTimer.stop();
            }
            contentPane.repaint();
        });
    }

    private void checkResourcesChanged() {
        if (inLoadDocument) {
            return;
        }
        if (inCheckResourcesChanged) {
            return;
        }
        this.inCheckResourcesChanged = true;
        try {
            if (inLoadDocument) {
                return;
            }
            if (compiledDocument != null) {
                NTxSourceMonitor r = compiledDocument.sourceMonitor();
                if (r.changed()) {
                    reloadDocumentAsync();
                }
            }
        } finally {
            this.inCheckResourcesChanged = false;
        }
    }

    public boolean isPageLoading() {
        PageView cp = currentShowingPage;
        return isLoading() || (cp != null && cp.isLoading());
    }

    public boolean isLoading() {
        return inLoadDocument;
    }

    /** The folder holding the deck (the deck itself when it is a folder); null when the source is not a local file. */
    java.nio.file.Path deckFolder() {
        try {
            NTxCompiledDocument d = compiledDocument;
            NPath p = d == null || d.source() == null ? null : d.source().path().orNull();
            if (p == null) {
                return null;
            }
            java.nio.file.Path path = p.toPath().orNull();
            if (path == null) {
                return null;
            }
            path = path.toAbsolutePath().normalize();
            return java.nio.file.Files.isDirectory(path) ? path : path.getParent();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    public String getPageSourceName() {
        Object s = getPageSource();
        if (s == null && currentShowingPage != null && currentShowingPage.page() != null) {
            s = currentShowingPage.page().source();
            if (s == null && currentShowingPage.page().rawPage() != null) {
                s = net.thevpc.ntexup.api.util.NTxUtils.sourceOf(currentShowingPage.page().rawPage());
            }
        }
        if (s != null) {
            if (s instanceof NTxSource) {
                NTxSource src = (NTxSource) s;
                String sn = src.shortName();
                if (sn != null && !sn.isEmpty()) {
                    return sn;
                }
                NPath path = src.path().orNull();
                if (path != null) {
                    return path.name();
                }
            }
            if (s instanceof String) {
                return (String) s;
            }
        }
        return null;
    }

    public int getPageUserIndex() {
        int index = currentShowingPage == null ? 0 : currentShowingPage.index();
        int currentIndex = index + 1;
        return currentIndex;
    }

    public int getPageIndex() {
        int index = currentShowingPage == null ? 0 : currentShowingPage.index();
        return index;
    }

    public Object getPageSource() {
        return currentShowingPage == null ? null : currentShowingPage.source();
    }

    public JFrame getFrame() {
        return frame;
    }

    // ------------------------------------------------------------------
    // Find in Slides
    // ------------------------------------------------------------------

    /**
     * Opens the frameless Find dialog (Ctrl+F / Cmd+F, HUD 🔍 button,
     * popup "Find..." item). Builds the slide index on the async loader
     * thread the first time.
     */
    public void openFindDialog() {
        if (closed) {
            return;
        }
        if (highlightManager == null) {
            highlightManager = new SlideHighlightManager(this);
        }
        if (findDialog == null) {
            findDialog = new SlideSearchDialog(frame, this);
        }
        ensureSearchIndexAsync();
        findDialog.open();
        if (hud != null) {
            hud.ping();
        }
    }

    public SlideHighlightManager highlightManager() {
        return highlightManager;
    }

    /**
     * Builds (once) the full-text slide index on the async loader thread —
     * the same single-thread executor as reloads, so the two serialize —
     * then re-applies active highlights and refreshes an open dialog.
     */
    private void ensureSearchIndexAsync() {
        synchronized (this) {
            if (highlightManager == null || highlightManager.getIndex() != null || searchIndexBuilding) {
                return;
            }
            searchIndexBuilding = true;
        }
        ASYNC_LOADER.submit(() -> {
            NTxSlideIndex built = null;
            try {
                NTxCompiledDocument d = compiledDocument;
                if (d != null) {
                    built = NTxSlideIndex.build(engine, d);
                }
            } catch (Throwable ex) {
                engine.log().log(NMsg.ofC("slide search index build failed: %s", ex).asFinestFail(ex));
            }
            final NTxSlideIndex index = built;
            SwingUtilities.invokeLater(() -> {
                synchronized (DocumentView.this) {
                    searchIndexBuilding = false;
                }
                if (closed || highlightManager == null) {
                    return;
                }
                if (index != null) {
                    highlightManager.setIndex(index);
                }
                if (highlightManager.hasActiveQueries()) {
                    highlightManager.applyToDocument();
                }
                if (findDialog != null && findDialog.isShowing()) {
                    findDialog.onIndexReady();
                }
            });
        });
    }

    /**
     * Repaints the visible page after a highlight-model change. Off-screen
     * pages pick the model up on their next render (navigation forces one).
     */
    public void repaintCurrentPage() {
        PageView pv = currentShowingPage;
        if (pv != null) {
            pv.repaintDirty();
        }
        if (contentPane != null) {
            contentPane.repaint();
        }
    }

    /**
     * Called by the dialog when it closes: records the dismissal time so the
     * click that dismissed it does not also navigate, and restores focus.
     */
    public void onFindDialogClosed() {
        findDialogDismissedAt = System.currentTimeMillis();
        if (contentPane != null) {
            contentPane.requestFocusInWindow();
        }
    }

    /**
     * After a document reload all nodes are new (no highlight spans): drop
     * the stale index, update an open dialog, and rebuild + re-apply when
     * a dialog is open or highlights are active.
     */
    private void onDocumentReloadedForSearch() {
        if (highlightManager == null) {
            return;
        }
        highlightManager.setIndex(null);
        boolean dialogOpen = findDialog != null && findDialog.isShowing();
        if (dialogOpen) {
            findDialog.onDocumentReloaded();
        }
        if (dialogOpen || highlightManager.hasActiveQueries()) {
            ensureSearchIndexAsync();
        }
    }

    // ------------------------------------------------------------------
    // Go to Slide
    // ------------------------------------------------------------------

    /**
     * Opens the frameless "Go to slide" navigator (Ctrl+G / Cmd+G, HUD slide
     * counter, popup item). Builds the static slide outline on the async
     * loader thread the first time.
     */
    /**
     * Opens the export dialog (Ctrl+E, HUD / popup "Export"): images, html,
     * ntxp, sources zip; PDF goes to {@link PdfConfigDialog}.
     */
    public void openExportDialog(ExportDialog.Format format) {
        if (closed) {
            return;
        }
        if (format == ExportDialog.Format.PDF) {
            new PdfConfigDialog(frame, this).setVisible(true);
        } else {
            new ExportDialog(frame, this, format).setVisible(true);
        }
        requestContentPaneFocus();
    }

    public void openGotoDialog() {
        if (closed) {
            return;
        }
        if (gotoDialog == null) {
            gotoDialog = new SlideGotoDialog(frame, this);
        }
        ensureSlideTitleIndexAsync();
        gotoDialog.open();
        if (hud != null) {
            hud.ping();
        }
    }

    /** the cached static slide outline (titles + sections), or null */
    public NTxSlideTitleIndex slideTitleIndex() {
        return slideTitleIndex;
    }

    /**
     * Builds (once) the slide outline on the async loader thread — the same
     * single-thread executor as reloads and the find index, so the three
     * serialize. Titles are resolved statically from the compiled page nodes,
     * never by rendering.
     */
    private void ensureSlideTitleIndexAsync() {
        synchronized (this) {
            if (slideTitleIndex != null || slideTitleIndexBuilding) {
                return;
            }
            slideTitleIndexBuilding = true;
        }
        ASYNC_LOADER.submit(() -> {
            NTxSlideTitleIndex built = null;
            try {
                NTxCompiledDocument d = compiledDocument;
                if (d != null) {
                    built = NTxSlideTitleIndex.build(d);
                }
            } catch (Throwable ex) {
                engine.log().log(NMsg.ofC("slide title index build failed: %s", ex).asFinestFail(ex));
            }
            final NTxSlideTitleIndex index = built;
            SwingUtilities.invokeLater(() -> {
                synchronized (DocumentView.this) {
                    slideTitleIndexBuilding = false;
                }
                if (closed) {
                    return;
                }
                if (index != null) {
                    slideTitleIndex = index;
                }
                if (gotoDialog != null && gotoDialog.isShowing()) {
                    gotoDialog.onIndexReady();
                }
                if (outlinePanel != null && outlinePanel.isVisible()) {
                    outlinePanel.setIndex(slideTitleIndex);
                    outlinePanel.setCurrentPage(getPageIndex());
                }
            });
        });
    }

    /**
     * Called by the navigator when it closes: records the dismissal time so
     * the click that dismissed it does not also navigate, and restores focus.
     */
    public void onGotoDialogClosed() {
        gotoDialogDismissedAt = System.currentTimeMillis();
        if (contentPane != null) {
            contentPane.requestFocusInWindow();
        }
    }

    /** True while a find/goto dialog is open or was just dismissed. */
    private boolean dialogOpenOrJustDismissed() {
        long now = System.currentTimeMillis();
        return (findDialog != null && (findDialog.isShowing() || now - findDialogDismissedAt < 400))
                || (gotoDialog != null && (gotoDialog.isShowing() || now - gotoDialogDismissedAt < 400));
    }

    /**
     * After a document reload the outline is stale: drop it, update an open
     * dialog and rebuild when needed.
     */
    private void onDocumentReloadedForGoto() {
        slideTitleIndex = null;
        boolean dialogOpen = gotoDialog != null && gotoDialog.isShowing();
        if (dialogOpen) {
            gotoDialog.onDocumentReloaded();
        }
        boolean outlineShown = outlinePanel != null && outlinePanel.isVisible() && outlinePanel.getParent() != null;
        if (outlineShown) {
            // keeps the previous tree until the new outline is ready (no blank flash)
            outlinePanel.setIndex(null);
        }
        if (dialogOpen || outlineShown) {
            ensureSlideTitleIndexAsync();
        }
    }

    // ------------------------------------------------------------------
    // Outline explorer
    // ------------------------------------------------------------------

    /** Toggles the outline side panel (Ctrl+Shift+O, HUD ☰, popup item). */
    public void toggleOutline() {
        setOutlineVisible(!isOutlineVisible());
    }

    /** true when the outline panel is shown in the current (windowed/fullscreen) mode */
    public boolean isOutlineVisible() {
        return isFullScreen ? outlineWantedFullScreen : outlineWantedWindowed;
    }

    /**
     * Shows/hides the outline for the current mode. Fullscreen and windowed
     * remember their own state, so the outline stays hidden in fullscreen
     * unless toggled there.
     */
    public void setOutlineVisible(boolean visible) {
        if (closed) {
            return;
        }
        if (isFullScreen) {
            outlineWantedFullScreen = visible;
        } else {
            outlineWantedWindowed = visible;
        }
        applyOutlineVisibility();
        requestContentPaneFocus();
    }

    private void applyOutlineVisibility() {
        boolean want = isOutlineVisible();
        if (!want && outlinePanel == null) {
            return;
        }
        if (outlinePanel == null) {
            outlinePanel = new SlideOutlinePanel(this);
            outlinePanel.setVisible(false);
            rootPanel.add(outlinePanel, BorderLayout.WEST);
        }
        if (outlinePanel.isVisible() == want) {
            return;
        }
        outlinePanel.setVisible(want);
        rootPanel.revalidate();
        rootPanel.repaint();
        if (want) {
            if (slideTitleIndex != null) {
                outlinePanel.setIndex(slideTitleIndex);
            } else {
                ensureSlideTitleIndexAsync();
            }
            outlinePanel.setCurrentPage(getPageIndex());
        }
        if (hud != null) {
            hud.setOutlineActive(want);
        }
    }

    /** moves the outline highlight; cheap (selection only), called per page change */
    private void syncOutlineCurrentPage() {
        if (outlinePanel != null && outlinePanel.isVisible()) {
            outlinePanel.setCurrentPage(getPageIndex());
        }
    }

    public void prepareContentPane() {
        hud = new PresentationHud(this);
        frame.getLayeredPane().add(hud, Integer.valueOf(JLayeredPane.POPUP_LAYER));
        ink = new InkOverlay(this);
        frame.getLayeredPane().add(ink, Integer.valueOf(JLayeredPane.PALETTE_LAYER));
        frame.addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                repositionHud();
            }
        });

        contentPane.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseClicked(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    // a click that just dismissed a find/goto dialog (or lands
                    // outside it) must not navigate the deck as well
                    if (dialogOpenOrJustDismissed()) {
                        return;
                    }
                    if (e.isShiftDown()) {
                        previousPage();
                    } else {
                        nextPage();
                    }
                    if (hud != null) {
                        hud.ping();
                    }
                } else if (SwingUtilities.isRightMouseButton(e)) {
                    new DocumentPopupMenu(DocumentView.this).showPopupMenu(e);
                }
            }
        });

        contentPane.addMouseMotionListener(new MouseMotionAdapter() {
            @Override
            public void mouseMoved(MouseEvent e) {
                if (hud != null) {
                    hud.ping();
                }
            }
        });

        contentPane.setFocusTraversalKeysEnabled(false);
        contentPane.setFocusable(true);
        contentPane.requestFocusInWindow();

        // Make sure the deck keeps focus when the window is re-activated
        // (returning from the Find dialog, a popup, ...). Without this the
        // shortcuts below would still work, but focus would drift to
        // whatever was last clicked.
        frame.addWindowFocusListener(new WindowAdapter() {
            @Override
            public void windowGainedFocus(WindowEvent e) {
                boolean dialogShowing = (findDialog != null && findDialog.isShowing())
                        || (gotoDialog != null && gotoDialog.isShowing());
                if (!dialogShowing) {
                    contentPane.requestFocusInWindow();
                }
            }
        });

        // Shortcuts live on the frame's root pane with WHEN_IN_FOCUSED_WINDOW
        // instead of as a KeyListener on the content pane: a KeyListener only
        // fired while the content pane owned the keyboard focus, so as soon as
        // a HUD button was clicked (and had itself focused) Ctrl+F and the
        // other shortcuts appeared to stop working.
        installShortcuts();
    }

    /**
     * Registers the viewer shortcuts on the root pane with
     * {@link JComponent#WHEN_IN_FOCUSED_WINDOW}, so they fire no matter
     * which component inside the window owns the keyboard focus.
     */
    /**
     * Requests that the content pane regain keyboard focus. This is called
     * by HUD buttons after they perform their action, so navigation shortcuts
     * (including Ctrl+F) keep working even if a button was transiently
     * focused.
     */
    public void requestContentPaneFocus() {
        if (closed || contentPane == null) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            if (!closed && contentPane != null) {
                contentPane.requestFocusInWindow();
            }
        });
    }

    private void installShortcuts() {
        JRootPane root = frame.getRootPane();
        InputMap im = root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW);
        ActionMap am = root.getActionMap();

        // Find in Slides (Ctrl+F / Cmd+F)
        bindShortcut(im, am, "ntexup.find", this::openFindDialog,
                KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_F, InputEvent.META_DOWN_MASK));
        // Go to Slide (Ctrl+G / Cmd+G)
        bindShortcut(im, am, "ntexup.goto", this::openGotoDialog,
                KeyStroke.getKeyStroke(KeyEvent.VK_G, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_G, InputEvent.META_DOWN_MASK));
        // Export (Ctrl+E) and PDF (Ctrl+P)
        bindShortcut(im, am, "ntexup.export", () -> openExportDialog(ExportDialog.Format.HTML_STANDALONE),
                KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_E, InputEvent.META_DOWN_MASK));
        bindShortcut(im, am, "ntexup.pdf", () -> openExportDialog(ExportDialog.Format.PDF),
                KeyStroke.getKeyStroke(KeyEvent.VK_P, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_P, InputEvent.META_DOWN_MASK));
        // Outline explorer (Ctrl+Shift+O / Cmd+Shift+O)
        bindShortcut(im, am, "ntexup.outline", this::toggleOutline,
                KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_O, InputEvent.META_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        // Fullscreen
        bindShortcut(im, am, "ntexup.fullscreen", this::toggleFullScreen,
                KeyStroke.getKeyStroke(KeyEvent.VK_F11, 0));
        // ESC: close Find / clear highlights / leave fullscreen
        bindShortcut(im, am, "ntexup.escape", this::onEscapeKey,
                KeyStroke.getKeyStroke(KeyEvent.VK_ESCAPE, 0));
        // Navigation
        bindShortcut(im, am, "ntexup.first", this::firstPage,
                KeyStroke.getKeyStroke(KeyEvent.VK_HOME, 0),
                KeyStroke.getKeyStroke(KeyEvent.VK_UP, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, InputEvent.CTRL_DOWN_MASK));
        bindShortcut(im, am, "ntexup.last", this::lastPage,
                KeyStroke.getKeyStroke(KeyEvent.VK_END, 0),
                KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, InputEvent.CTRL_DOWN_MASK));
        bindShortcut(im, am, "ntexup.previous", this::previousPage,
                KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_UP, 0),
                KeyStroke.getKeyStroke(KeyEvent.VK_UP, 0),
                KeyStroke.getKeyStroke(KeyEvent.VK_LEFT, 0));
        bindShortcut(im, am, "ntexup.next", this::nextPage,
                KeyStroke.getKeyStroke(KeyEvent.VK_PAGE_DOWN, 0),
                KeyStroke.getKeyStroke(KeyEvent.VK_DOWN, 0),
                KeyStroke.getKeyStroke(KeyEvent.VK_RIGHT, 0),
                KeyStroke.getKeyStroke(KeyEvent.VK_SPACE, 0));
        // Reload
        bindShortcut(im, am, "ntexup.reload", this::reloadDocumentAsync,
                KeyStroke.getKeyStroke(KeyEvent.VK_F5, 0));
        // Drawing on the slide, and the key help (see NTxShortcuts)
        bindShortcut(im, am, "ntexup.ink", this::toggleInk,
                KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.META_DOWN_MASK));
        bindShortcut(im, am, "ntexup.ink.save", () -> saveInk(false),
                KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.META_DOWN_MASK));
        bindShortcut(im, am, "ntexup.ink.saveas", () -> saveInk(true),
                KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_S, InputEvent.META_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        bindShortcut(im, am, "ntexup.ink.load", () -> {
                    if (ink != null) {
                        ink.load();
                    }
                },
                KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK),
                KeyStroke.getKeyStroke(KeyEvent.VK_D, InputEvent.META_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK));
        bindShortcut(im, am, "ntexup.presenter", this::togglePresenter,
                KeyStroke.getKeyStroke(KeyEvent.VK_F2, 0));
        bindShortcut(im, am, "ntexup.help", this::showShortcutHelp,
                KeyStroke.getKeyStroke(KeyEvent.VK_F1, 0),
                KeyStroke.getKeyStroke('?'));
    }

    private void togglePresenter() {
        if (presenter == null) {
            presenter = new PresenterWindow(this, pageViews.size());
        }
        presenter.toggle();
    }

    List<PageView> pageViews() {
        return pageViews;
    }

    JFrame frame() {
        return frame;
    }

    private void toggleInk() {
        if (ink != null) {
            ink.setActive(!ink.isActive());
        }
    }

    private void saveInk(boolean chooseFile) {
        if (ink != null && (chooseFile || ink.session().isDirty() || !ink.session().annotatedSlides().isEmpty())) {
            ink.save(chooseFile);
        }
    }

    /** Offers to save unsaved marks; false when the user cancels the close. */
    private boolean confirmInkSaved() {
        if (ink == null || !ink.session().isDirty() || ink.session().annotatedSlides().isEmpty()) {
            return true;
        }
        int answer = JOptionPane.showConfirmDialog(frame, "Save the marks drawn on the slides?", "Unsaved marks",
                JOptionPane.YES_NO_CANCEL_OPTION);
        if (answer == JOptionPane.CANCEL_OPTION || answer == JOptionPane.CLOSED_OPTION) {
            return false;
        }
        if (answer == JOptionPane.YES_OPTION) {
            ink.save(false);
        }
        return true;
    }

    private void showShortcutHelp() {
        JTextArea area = new JTextArea(NTxShortcuts.text());
        area.setEditable(false);
        area.setFont(new Font(Font.MONOSPACED, Font.PLAIN, 18));
        area.setBorder(BorderFactory.createEmptyBorder(12, 16, 12, 16));
        JOptionPane.showMessageDialog(frame, new JScrollPane(area), "Keys", JOptionPane.PLAIN_MESSAGE);
        requestContentPaneFocus();
    }

    private void bindShortcut(InputMap im, ActionMap am, String key, Runnable action, KeyStroke... strokes) {
        for (KeyStroke stroke : strokes) {
            im.put(stroke, key);
        }
        am.put(key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                if (hud != null) {
                    hud.ping();
                }
                action.run();
            }
        });
    }

    /**
     * ESC, most specific first: close an open Goto navigator, then an open
     * Find dialog (keeping the highlights), then clear active highlights, then
     * leave fullscreen.
     */
    private void onEscapeKey() {
        if (ink != null && ink.isActive()) {
            ink.setActive(false);
            return;
        }
        if (outlinePanel != null && outlinePanel.isTreeFocused()) {
            // ESC in the outline tree hands the keyboard back to the deck
            contentPane.requestFocusInWindow();
            return;
        }
        if (gotoDialog != null && gotoDialog.isShowing()) {
            gotoDialog.closeDialog();
            return;
        }
        if (findDialog != null && findDialog.isShowing()) {
            findDialog.closeDialog();
            return;
        }
        if (highlightManager != null && highlightManager.hasActiveQueries()) {
            highlightManager.clearAll();
            return;
        }
        if (isFullScreen) {
            setFullScreen(false);
        }
    }


    private void reloadDocumentAsync() {
        if (inLoadDocument) {
            return;
        }
        ASYNC_LOADER.submit(() -> {
            reloadDocumentSync();
            if (!isShown && getPagesCount() > 0) {
                isShown = true;
                show();
            }
        });
    }

    private boolean reloadDocumentSync() {
        if (inLoadDocument) {
            return false;
        }
        listener.onStartLoadingDocument();
        startLoadingAnimation();
        this.inLoadDocument = true;
        try {
            PageView oldPage = this.currentShowingPage;
            int oldIndex = 0;
            String oldId = null;
            if (oldPage != null) {
                oldIndex = oldPage.index();
                oldId = oldPage.id();
            }
            this.currentShowingPage = null;
            this.currentThrowable = null;
            try {
                this.compiledDocument = documentSupplier.get(rendererContext);
                SwingUtilities.invokeLater(() -> {
                    frame.setTitle(this.compiledDocument.title());
                });
            } catch (Exception ex) {
                engine.log().log(NMsg.ofC("compile document failed %s", ex));
                this.currentThrowable = ex;
            }
            if (compiledDocument == null) {
                compiledDocument = new NTxCompiledDocumentImpl(engine.documentFactory().ofDocument(null), engine);
            }
            listener.onChangedCompiledDocument(compiledDocument);

            compiledDocument.sourceMonitor().save();
            for (PageView pv : pageViews) {
                pv.discard();
            }
            pageViews.clear();
            contentPane.removeAll();
            pagesMapById.clear();
            pagesMapByIndex.clear();
            List<NTxCompiledPage> pages = compiledDocument.pages();
            for (NTxCompiledPage page : pages) {
                pageViews.add(createPageView(page));
            }
            for (PageView pageView : pageViews) {
                contentPane.add(new RatioPanel(pageView.component(), documentRatio, new Color(NColor.GRAY_15.rgb())), pageView.id());
                pagesMapById.put(pageView.id(), pageView);
                pagesMapByIndex.put(pageView.index(), pageView);
            }
            if (oldId != null) {
                PageView oo = pagesMapById.get(oldId);
                if (oo != null) {
                    showPage(oo.index());
                } else {
                    oo = pagesMapByIndex.get(oldIndex);
                    if (oo != null) {
                        showPage(oo.index());
                    } else {
                        showPage(0);
                    }
                }
            } else {
                showPage(0);
            }
        } finally {
            this.inLoadDocument = false;
            stopLoadingAnimation();
            listener.onEndLoadingDocument();
            if (highlightManager != null) {
                SwingUtilities.invokeLater(this::onDocumentReloadedForSearch);
            }
            if (slideTitleIndex != null || gotoDialog != null || outlinePanel != null) {
                SwingUtilities.invokeLater(this::onDocumentReloadedForGoto);
            }
        }
        return true;
    }

    public void applyRatio(double ratio) {
        for (Component component : contentPane.getComponents()) {
            if (component instanceof RatioPanel) {
                ((RatioPanel) component).setRatio(ratio);
            }
        }
    }

    public void lastPage() {
        showPage(getPagesCount()-1);
    }

    public void firstPage() {
        showPage(0);
    }

    public PageView createPageView(NTxCompiledPage node) {
        PageView view = new PageView(
                compiledDocument,
                node,
                engine()
        );
        // clicks made before the page had painted, beyond its last step, move on to the next page
        view.setSurplusClicks(n -> {
            if (currentShowingPage == view) {
                for (int i = 0; i < n; i++) {
                    nextPage();
                }
            }
        });
        return view;
    }

    public void showPage(PageView pv) {
        showPage(pv, false);
    }

    private void showPage(PageView pv, boolean fromNextPage) {
        synchronized (this) {
            PageView previous = currentShowingPage;
            if (currentShowingPage != null) {
                currentShowingPage.onHide();
            }
            this.currentShowingPage = pv;
            if (pv != null) {
                listener.onChangedPage(pv.page());
                pv.onShow(fromNextPage);
                startTransition(previous, pv);
                refreshPageCache(pv.index());
                SwingUtilities.invokeLater(() -> {
                    contentPane.doShow(pv.id());
                    if (ink != null) {
                        SwingUtilities.invokeLater(ink::slideChanged);
                    }
                    if (presenter != null) {
                        SwingUtilities.invokeLater(presenter::refresh);
                    }
                });
            } else {
                listener.onChangedPage(null);
            }
        }
        if (hud != null) {
            SwingUtilities.invokeLater(() -> {
                hud.updateState(getPageUserIndex(), getPagesCount(), isFullScreen);
                hud.ping();
            });
        }
        if (outlinePanel != null) {
            SwingUtilities.invokeLater(this::syncOutlineCurrentPage);
        }
        SwingUtilities.invokeLater(() -> frame.setVisible(true));
    }

    // ------------------------------------------------------------------
    // Slide transitions (see NTxPageTransition): played here, independent of the effects inside the pages
    // ------------------------------------------------------------------

    private NTxPageTransition.Run transition;
    private PageView transitionEarlier;
    private PageView transitionLater;
    private javax.swing.Timer transitionTimer;
    private long transitionLastNanos;

    private NTxPageTransition.Spec transitionSpec(PageView later) {
        try {
            var node = later.page().compiledPage();
            String kind = engine.<net.thevpc.nuts.elem.NElement>computePropertyValue(node, net.thevpc.ntexup.api.document.style.NTxPropName.TRANSITION)
                    .map(e -> e.asStringValue().orElse(null)).orNull();
            if (kind == null) {
                return NTxPageTransition.Spec.NONE;
            }
            double duration = engine.<net.thevpc.nuts.elem.NElement>computePropertyValue(node, net.thevpc.ntexup.api.document.style.NTxPropName.TRANSITION_DURATION)
                    .map(e -> e.asDoubleValue().orElse(NTxPageTransition.DEFAULT_DURATION)).orElse(NTxPageTransition.DEFAULT_DURATION);
            String easing = engine.<net.thevpc.nuts.elem.NElement>computePropertyValue(node, net.thevpc.ntexup.api.document.style.NTxPropName.TRANSITION_EASING)
                    .map(e -> e.asStringValue().orElse(null)).orNull();
            return new NTxPageTransition.Spec(NTxPageTransition.Kind.parse(kind), duration,
                    easing == null ? net.thevpc.ntexup.api.renderer.NTxMotionTimeline.Easing.EASE_IN_OUT
                            : net.thevpc.ntexup.api.renderer.NTxMotionTimeline.Easing.parse(easing))
                    .under(NTxReveal.viewerMotion());
        } catch (Throwable ex) {
            return NTxPageTransition.Spec.NONE;
        }
    }

    /** Called with the view lock held, after {@code to} became the current page. */
    private void startTransition(PageView from, PageView to) {
        NTxPageTransition.Run running = transition;
        if (from == null || to == null) {
            stopTransition();
            return;
        }
        PageView later = to.index() > from.index() ? to : from;
        PageView earlier = later == to ? from : to;
        NTxPageTransition.Run run = NTxPageTransition.navigate(running, from.index(), to.index(),
                Math.abs(from.index() - to.index()) == 1 ? transitionSpec(later) : null);
        if (run == null) {
            stopTransition();
            return;
        }
        boolean fresh = run != running;
        transition = run;
        transitionEarlier = earlier;
        transitionLater = later;
        // the page arrived at starts its own clock when the transition is over
        to.holdClock();
        if (transitionTimer == null) {
            transitionTimer = new javax.swing.Timer(16, e -> tickTransition());
            transitionTimer.setCoalesce(true);
        }
        transitionLastNanos = System.nanoTime();
        if (!transitionTimer.isRunning()) {
            transitionTimer.start();
        }
        SwingUtilities.invokeLater(() -> contentPane.repaint());
    }

    private void tickTransition() {
        NTxPageTransition.Run run = transition;
        if (run == null) {
            transitionTimer.stop();
            return;
        }
        long now = System.nanoTime();
        run.advance((now - transitionLastNanos) / 1e9);
        transitionLastNanos = now;
        if (run.done()) {
            endTransition(run);
        }
        contentPane.repaint();
    }

    private void endTransition(NTxPageTransition.Run run) {
        // an old tick can only end the transition it belongs to
        if (run != transition) {
            return;
        }
        transition = null;
        transitionEarlier = null;
        transitionLater = null;
        if (transitionTimer != null) {
            transitionTimer.stop();
        }
        PageView shown = currentShowingPage;
        if (shown != null) {
            shown.releaseClock();
        }
    }

    private void stopTransition() {
        NTxPageTransition.Run run = transition;
        if (run != null) {
            run.finish();
            endTransition(run);
        }
    }

    /** Jumps a running transition to its end. */
    synchronized void finishTransition() {
        stopTransition();
    }

    /** Paints the running transition over the page area; false when none runs. */
    boolean paintTransition(Graphics2D g, Dimension size) {
        NTxPageTransition.Run run = transition;
        PageView earlier = transitionEarlier;
        PageView later = transitionLater;
        if (run == null || earlier == null || later == null || size.width <= 0 || size.height <= 0) {
            return false;
        }
        g.setColor(Color.BLACK);
        g.fillRect(0, 0, size.width, size.height);
        NTxPageTransition.paint(g, earlier.currentImage(), later.currentImage(), run.frame(), size.width, size.height);
        return true;
    }

    public int getPagesCount() {
        return pageViews.size();
    }

    public void show() {
        showPage(0);
    }

    public void showPage(int index) {
        int count = getPagesCount();
        if (count <= 0) {
            //JOptionPane.showMessageDialog(contentPane,"No Pages to render","Error",JOptionPane.ERROR_MESSAGE);
//            return;
            this.showPage(null);
            return;
        }
        if (index >= count) {
            index = count-1;
        } else if (index < 0) {
            index = 0;
        }
        PageView pageView = pageViews.get(index);
        this.showPage(pageView);
    }

    private void refreshPageCache(int centerIndex) {
        int evictRadius = 4;
        int prefetchRadius = 3;
        List<PageView> prefetch = new ArrayList<>();
        for (PageView pv : pageViews) {
            int d = Math.abs(pv.index() - centerIndex);
            if (d > evictRadius) {
                pv.evictCache();
            } else if (d > 0 && d <= prefetchRadius) {
                prefetch.add(pv);
            }
        }
        prefetch.sort(Comparator.comparingInt(pv -> Math.abs(pv.index() - centerIndex)));
        for (PageView pv : prefetch) {
            pv.prefetch();
        }
    }

    public NTxEngine engine() {
        return engine;
    }

    public synchronized void nextPage() {
        if (currentShowingPage != null) {
            // a click while a transition runs finishes it, then acts on the page it arrived at
            finishTransition();
            if (currentShowingPage.navigateReveal(true)) {
                return;
            }
            int i = currentShowingPage.index();
            if (i + 1 < pageViews.size()) {
                showPage(i + 1);
            }
        }
    }

    public synchronized void previousPage() {
        if (currentShowingPage != null) {
            if (currentShowingPage.navigateReveal(false)) {
                finishTransition();
                return;
            }
            int i = currentShowingPage.index();
            if (i > 0) {
                showPage(pageViews.get(i - 1), true);
            }
        }
    }


}
