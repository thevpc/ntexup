package net.thevpc.ntexup.engine.renderer.screen;

import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.presenter.NTxPresenterModel;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import net.thevpc.nuts.elem.NElement;

import javax.swing.*;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The presenter's window: the slide on screen, the next one, the page's {@code notes}, what the next click does and
 * a timer. It goes to a second display when there is one. The decisions (what "next" means, the clock) are in
 * {@link NTxPresenterModel}; this class lays them out and keeps them current.
 */
final class PresenterWindow {
    private final DocumentView view;
    private final NTxPresenterModel model;
    private final JFrame frame = new JFrame("NTexup presenter");
    private final SlidePicture current = new SlidePicture();
    private final SlidePicture next = new SlidePicture();
    private final JLabel position = label(26, true);
    private final JLabel cue = label(24, false);
    private final JLabel clock = label(44, true);
    private final JTextArea notes = new JTextArea();
    private final Timer ticker;
    private final Map<Integer, BufferedImage> nextImages = new HashMap<>();

    PresenterWindow(DocumentView view, int slides) {
        this.view = view;
        this.model = new NTxPresenterModel(slides);
        frame.setLayout(new BorderLayout(12, 12));
        ((JComponent) frame.getContentPane()).setBorder(BorderFactory.createEmptyBorder(14, 14, 14, 14));
        frame.getContentPane().setBackground(new Color(0x101820));

        JPanel center = new JPanel(new GridLayout(1, 2, 14, 0));
        center.setOpaque(false);
        center.add(titled("On screen", current));
        center.add(titled("Next", next));
        frame.add(center, BorderLayout.CENTER);

        notes.setLineWrap(true);
        notes.setWrapStyleWord(true);
        notes.setEditable(false);
        notes.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 24));
        notes.setBackground(new Color(0x1B2733));
        notes.setForeground(Color.WHITE);
        JScrollPane notesPane = new JScrollPane(notes);
        notesPane.setPreferredSize(new Dimension(100, 180));
        frame.add(notesPane, BorderLayout.SOUTH);

        JPanel top = new JPanel(new GridLayout(1, 3, 12, 0));
        top.setOpaque(false);
        top.add(position);
        top.add(cue);
        top.add(clock);
        frame.add(top, BorderLayout.NORTH);

        bind(KeyEvent.VK_RIGHT, view::nextPage);
        bind(KeyEvent.VK_SPACE, view::nextPage);
        bind(KeyEvent.VK_DOWN, view::nextPage);
        bind(KeyEvent.VK_LEFT, view::previousPage);
        bind(KeyEvent.VK_UP, view::previousPage);
        bind(KeyEvent.VK_T, () -> {
            model.toggle(System.currentTimeMillis());
            refresh();
        });
        bind(KeyEvent.VK_R, () -> {
            model.reset();
            refresh();
        });
        bind(KeyEvent.VK_ESCAPE, this::close);
        frame.setDefaultCloseOperation(WindowConstants.HIDE_ON_CLOSE);
        ticker = new Timer(500, e -> refresh());
    }

    private static JLabel label(int size, boolean bold) {
        JLabel l = new JLabel(" ");
        l.setForeground(Color.WHITE);
        l.setFont(new Font(Font.SANS_SERIF, bold ? Font.BOLD : Font.PLAIN, size));
        return l;
    }

    private static JComponent titled(String title, JComponent c) {
        JPanel p = new JPanel(new BorderLayout(0, 6));
        p.setOpaque(false);
        JLabel t = label(18, false);
        t.setText(title);
        t.setForeground(new Color(0x9FB3C8));
        p.add(t, BorderLayout.NORTH);
        p.add(c, BorderLayout.CENTER);
        return p;
    }

    private void bind(int key, Runnable action) {
        JRootPane root = frame.getRootPane();
        root.getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW).put(KeyStroke.getKeyStroke(key, 0), "p" + key);
        root.getActionMap().put("p" + key, new AbstractAction() {
            @Override
            public void actionPerformed(ActionEvent e) {
                action.run();
            }
        });
    }

    boolean isOpen() {
        return frame.isVisible();
    }

    void toggle() {
        if (isOpen()) {
            close();
        } else {
            open();
        }
    }

    void open() {
        placeOnAnotherDisplay();
        model.start(System.currentTimeMillis());
        frame.setVisible(true);
        ticker.start();
        refresh();
    }

    void close() {
        ticker.stop();
        frame.setVisible(false);
        view.requestContentPaneFocus();
    }

    private void placeOnAnotherDisplay() {
        GraphicsDevice[] devices = GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices();
        GraphicsDevice audience = view.frame().getGraphicsConfiguration() == null ? null : view.frame().getGraphicsConfiguration().getDevice();
        for (GraphicsDevice d : devices) {
            if (devices.length > 1 && d != audience) {
                Rectangle b = d.getDefaultConfiguration().getBounds();
                frame.setBounds(b);
                return;
            }
        }
        frame.setSize(1280, 800);
        frame.setLocationRelativeTo(null);
    }

    /** Called when the slide or the click changes, and by the timer. */
    void refresh() {
        PageView pv = view.currentShowingPage;
        if (pv == null || !isOpen()) {
            return;
        }
        List<PageView> all = view.pageViews();
        int index = pv.index();
        NtxRevealSteps steps = pv.reveals();
        PageView following = index + 1 < all.size() ? all.get(index + 1) : null;
        model.show(index, steps == null ? 0 : steps.cueCount(), steps == null ? 0 : steps.cueIndex(), following == null ? null : titleOf(following.page()));
        long now = System.currentTimeMillis();
        position.setText(model.position());
        cue.setText(model.nextCue());
        clock.setText(model.clock(now));
        clock.setForeground(model.isOvertime(now) ? new Color(0xFF6B6B) : Color.WHITE);
        String text = textOf(pv.page(), "notes");
        notes.setText(text == null ? "" : text);
        notes.setCaretPosition(0);
        current.setImage(pv.currentImage());
        next.setImage(following == null ? null : nextImage(following));
    }

    private String titleOf(NTxCompiledPage page) {
        String t = textOf(page, "title");
        return t == null ? "slide " + (page.index() + 1) : t;
    }

    private String textOf(NTxCompiledPage page, String property) {
        try {
            return view.engine().<NElement>computePropertyValue(page.compiledPage(), property)
                    .map(e -> e.asStringValue().orElse(null)).orNull();
        } catch (RuntimeException ex) {
            return null;
        }
    }

    /** The next slide, drawn once at a small size on a worker thread; its own image if it was already shown. */
    private BufferedImage nextImage(PageView following) {
        BufferedImage shown = following.currentImage();
        if (shown != null) {
            return shown;
        }
        BufferedImage cached = nextImages.get(following.index());
        if (cached == null && !nextImages.containsKey(following.index())) {
            nextImages.put(following.index(), null);
            DocumentView.submitRender(() -> {
                try {
                    BufferedImage img = view.engine().renderImage(following.page(), new NTxNodeRendererConfig(640, 360).withPrint(true));
                    SwingUtilities.invokeLater(() -> {
                        nextImages.put(following.index(), img);
                        refresh();
                    });
                } catch (RuntimeException ignored) {
                    // the preview is a convenience
                }
            }, false);
        }
        return cached;
    }

    private static final class SlidePicture extends JComponent {
        private BufferedImage image;

        void setImage(BufferedImage image) {
            if (this.image != image) {
                this.image = image;
                repaint();
            }
        }

        @Override
        protected void paintComponent(Graphics g) {
            g.setColor(new Color(0x1B2733));
            g.fillRect(0, 0, getWidth(), getHeight());
            if (image == null) {
                return;
            }
            double s = Math.min(getWidth() / (double) image.getWidth(), getHeight() / (double) image.getHeight());
            int w = (int) (image.getWidth() * s);
            int h = (int) (image.getHeight() * s);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            g2.drawImage(image, (getWidth() - w) / 2, (getHeight() - h) / 2, w, h, null);
        }
    }
}
