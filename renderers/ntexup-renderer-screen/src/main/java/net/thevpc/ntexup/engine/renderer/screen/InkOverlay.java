package net.thevpc.ntexup.engine.renderer.screen;

import net.thevpc.ntexup.api.ink.NTxInkController;
import net.thevpc.ntexup.api.ink.NTxInkController.Tool;
import net.thevpc.ntexup.api.ink.NTxInkPainter;
import net.thevpc.ntexup.api.ink.NTxInkSession;
import net.thevpc.ntexup.api.ink.NTxInkStroke;
import net.thevpc.ntexup.api.ink.NTxInkView;

import javax.swing.*;
import java.awt.*;
import java.awt.event.*;
import java.nio.file.Path;

/**
 * The presenter's marks over the slide being shown. It always paints the marks of the current slide; it takes the
 * mouse and the tool keys only while drawing is on, so the deck's own clicks are untouched the rest of the time.
 * All geometry is done by {@link NTxInkController} and {@link NTxInkView}: this class maps pointer events to slide
 * fractions and paints.
 */
final class InkOverlay extends JComponent {
    private static final int[] COLORS = {0xFFD62828, 0xFF1D3557, 0xFF2A9D8F, 0xFFFFB703, 0xFF111111, 0xFFFFFFFF};

    private final DocumentView view;
    private final NTxInkSession session = new NTxInkSession();
    private final NTxInkController ctl = new NTxInkController(session);
    private boolean active;
    private int slide = -1;
    private Path file;

    InkOverlay(DocumentView view) {
        this.view = view;
        setOpaque(false);
        setFocusable(true);
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                requestFocusInWindow();
                double[] p = toSlide(e);
                if (p != null && SwingUtilities.isLeftMouseButton(e)) {
                    ctl.press(p[0], p[1]);
                    repaint();
                }
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                double[] p = toSlide(e);
                if (p != null) {
                    ctl.drag(p[0], p[1], e.isShiftDown());
                    repaint();
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                ctl.release();
                repaint();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
    }

    /**
     * Tool keys must work whichever component has the focus (the content pane takes it back after clicks and
     * navigation), so they are read before dispatch while drawing is on, and only for the deck's own window.
     */
    private final KeyEventDispatcher keys = this::dispatchKey;

    private boolean dispatchKey(KeyEvent e) {
        if (!active || e.getID() != KeyEvent.KEY_PRESSED) {
            return false;
        }
        Window w = SwingUtilities.getWindowAncestor(e.getComponent());
        if (w == null || w != view.frame()) {
            return false;
        }
        return onKey(e);
    }

    boolean isActive() {
        return active;
    }

    NTxInkSession session() {
        return session;
    }

    /** Only drawing mode captures the mouse; otherwise the clicks reach the slide. */
    @Override
    public boolean contains(int x, int y) {
        return active && super.contains(x, y);
    }

    void setActive(boolean on) {
        if (on == active) {
            return;
        }
        active = on;
        ctl.cancel();
        if (on) {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().addKeyEventDispatcher(keys);
            slideChanged();
            requestFocusInWindow();
        } else {
            KeyboardFocusManager.getCurrentKeyboardFocusManager().removeKeyEventDispatcher(keys);
            view.requestContentPaneFocus();
        }
        repaint();
    }

    /** The slide on screen changed (navigation, replay, reload): edit and show its own marks. */
    void slideChanged() {
        PageView pv = view.currentShowingPage;
        if (pv == null) {
            return;
        }
        slide = pv.index() + 1;
        Rectangle r = pageRect();
        double aspect = r == null || r.height == 0 ? 16.0 / 9 : r.width / (double) r.height;
        ctl.showSlide(slide, aspect, null);
        repaint();
    }

    private Rectangle pageRect() {
        PageView pv = view.currentShowingPage;
        if (pv == null || pv.getParent() == null || !pv.isShowing()) {
            return null;
        }
        return SwingUtilities.convertRectangle(pv.getParent(), pv.getBounds(), this);
    }

    private double[] toSlide(MouseEvent e) {
        Rectangle r = pageRect();
        if (r == null || r.width <= 0 || r.height <= 0 || !active) {
            return null;
        }
        // the slide fills its view; the transform is kept so zoom and bars can be added without touching the rest
        NTxInkView v = NTxInkView.fit(r.width, r.height, r.width / (double) r.height);
        return v.toSlide(e.getX() - r.x, e.getY() - r.y);
    }

    private boolean onKey(KeyEvent e) {
        if (!active) {
            return false;
        }
        boolean handled = true;
        boolean ctrl = e.isControlDown() || e.isMetaDown();
        if (ctrl && e.getKeyCode() != KeyEvent.VK_Z && e.getKeyCode() != KeyEvent.VK_Y) {
            return false;
        }
        switch (e.getKeyCode()) {
            case KeyEvent.VK_P: ctl.setTool(Tool.PEN); break;
            case KeyEvent.VK_M: ctl.setTool(Tool.MARKER); break;
            case KeyEvent.VK_L: ctl.setTool(Tool.LINE); break;
            case KeyEvent.VK_C: ctl.setTool(Tool.CURVE); break;
            case KeyEvent.VK_E: ctl.setTool(Tool.ERASER); break;
            case KeyEvent.VK_V: ctl.setTool(Tool.MOVE); break;
            case KeyEvent.VK_OPEN_BRACKET: ctl.setWidth(ctl.width() / 1.25); break;
            case KeyEvent.VK_CLOSE_BRACKET: ctl.setWidth(ctl.width() * 1.25); break;
            case KeyEvent.VK_DELETE: ctl.page().clear(); break;
            case KeyEvent.VK_Z:
                if (ctrl) {
                    if (e.isShiftDown()) {
                        ctl.page().redo();
                    } else {
                        ctl.page().undo();
                    }
                }
                break;
            case KeyEvent.VK_Y:
                if (ctrl) {
                    ctl.page().redo();
                }
                break;
            default: {
                int d = e.getKeyCode() - KeyEvent.VK_1;
                if (!ctrl && d >= 0 && d < COLORS.length) {
                    ctl.setColor(COLORS[d]);
                } else {
                    handled = false;
                }
            }
        }
        repaint();
        return handled;
    }

    void undo() {
        ctl.page().undo();
        repaint();
    }

    /** A file dialog that opens in the deck's folder, not in the user's home. */
    private JFileChooser chooser(String title) {
        Path dir = view.deckFolder();
        JFileChooser chooser = dir == null ? new JFileChooser() : new JFileChooser(dir.toFile());
        chooser.setDialogTitle(title);
        return chooser;
    }

    /** Ctrl+S: writes the marks beside the deck, asking for the place the first time. */
    void save(boolean chooseFile) {
        if (file == null || chooseFile) {
            JFileChooser chooser = chooser("Save marks");
            chooser.setSelectedFile(file != null ? file.toFile() : new java.io.File(chooser.getCurrentDirectory(), "deck.ntxink.json"));
            if (chooser.showSaveDialog(this) != JFileChooser.APPROVE_OPTION) {
                return;
            }
            file = chooser.getSelectedFile().toPath();
        }
        session.write(file);
        repaint();
    }

    /** Ctrl+Shift+D: replaces the marks of this session by saved ones. */
    void load() {
        JFileChooser chooser = chooser("Load marks");
        if (chooser.showOpenDialog(this) != JFileChooser.APPROVE_OPTION) {
            return;
        }
        file = chooser.getSelectedFile().toPath();
        NTxInkSession loaded = NTxInkSession.read(file);
        for (int n : loaded.annotatedSlides()) {
            NTxInkPageCopy.copy(loaded, session, n);
        }
        slideChanged();
    }

    @Override
    protected void paintComponent(Graphics g0) {
        Rectangle r = pageRect();
        if (r == null || ctl.page() == null) {
            return;
        }
        Graphics2D g = (Graphics2D) g0.create(r.x, r.y, r.width, r.height);
        try {
            NTxInkPainter.paint(g, ctl.page().strokes(), r.width, r.height);
            NTxInkStroke preview = ctl.preview();
            if (preview != null) {
                NTxInkPainter.paint(g, java.util.List.of(preview), r.width, r.height);
            }
            if (active) {
                paintHandles(g, r);
                paintStatus(g, r);
            }
        } finally {
            g.dispose();
        }
    }

    private void paintHandles(Graphics2D g, Rectangle r) {
        for (NTxInkStroke s : ctl.page().strokes()) {
            double[] h = NTxInkPainter.controlHandle(s, r.width, r.height);
            if (h != null) {
                g.setColor(new Color(0x7000A0FF, true));
                g.fill(new java.awt.geom.Ellipse2D.Double(h[0] - 6, h[1] - 6, 12, 12));
            }
        }
    }

    private void paintStatus(Graphics2D g, Rectangle r) {
        String text = "Drawing: " + ctl.tool().name().toLowerCase() + "   (F1: keys, Esc: leave)"
                + (session.isDirty() ? "   unsaved marks" : "");
        g.setFont(g.getFont().deriveFont(Font.BOLD, Math.max(12f, r.height / 45f)));
        FontMetrics fm = g.getFontMetrics();
        int w = fm.stringWidth(text) + 20;
        int h = fm.getHeight() + 8;
        g.setColor(new Color(0xB0101820, true));
        g.fillRoundRect(10, r.height - h - 10, w, h, 10, 10);
        g.setColor(Color.WHITE);
        g.drawString(text, 20, r.height - 10 - 4 - fm.getDescent());
        g.setColor(new Color(ctl.color(), true));
        g.fillOval(w - 6, r.height - h - 2, 14, 14);
    }
}
