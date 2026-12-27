package net.thevpc.ntexup.engine.renderer.screen;

import java.util.List;

/**
 * The keys of the presentation window, in one place: the help window shows exactly this table, and the window
 * binds these actions, so what is documented is what works. Groups keep the list readable on a projector.
 */
public final class NTxShortcuts {
    private NTxShortcuts() {
    }

    public record Shortcut(String group, String keys, String effect) {
    }

    public static final List<Shortcut> ALL = List.of(
            new Shortcut("Navigate", "Space, Right, Down, Page Down", "next step, then next slide"),
            new Shortcut("Navigate", "Left, Up, Page Up", "previous step, then previous slide"),
            new Shortcut("Navigate", "Home, End", "first, last slide"),
            new Shortcut("Navigate", "Ctrl+G", "go to a slide"),
            new Shortcut("Navigate", "Ctrl+Shift+O", "outline"),
            new Shortcut("Navigate", "Ctrl+F", "find in slides"),
            new Shortcut("Window", "F11", "full screen"),
            new Shortcut("Window", "Esc", "leave drawing, close a dialog, leave full screen"),
            new Shortcut("Window", "F5", "reload the deck"),
            new Shortcut("Window", "F1 or ?", "this help"),
            new Shortcut("Presenter", "F2", "presenter window: next slide, notes, timer (T pause, R reset, Esc close)"),
            new Shortcut("Export", "Ctrl+E", "export: html, images, ntxp..."),
            new Shortcut("Export", "Ctrl+P", "export as pdf"),
            new Shortcut("Draw", "Ctrl+D", "FIRST: turn drawing on (again to turn off); the keys below work only while it is on"),
            new Shortcut("Draw", "P, M, L, C", "drawing on: pen, marker, line, curve"),
            new Shortcut("Draw", "E, V", "drawing on: eraser, move a mark or bend a curve"),
            new Shortcut("Draw", "1 to 6", "drawing on: colour"),
            new Shortcut("Draw", "[  ]", "drawing on: thinner, thicker"),
            new Shortcut("Draw", "Shift while dragging a line", "drawing on: snap to 45 degrees"),
            new Shortcut("Draw", "Ctrl+Z, Ctrl+Shift+Z (Ctrl+Y)", "drawing on: undo, redo on this slide"),
            new Shortcut("Draw", "Delete", "drawing on: clear this slide's marks (undoable)"),
            new Shortcut("Draw", "Ctrl+S", "save the marks beside the deck"),
            new Shortcut("Draw", "Ctrl+Shift+D", "load saved marks"));

    /** The table as text, grouped; what the help window shows. */
    public static String text() {
        StringBuilder sb = new StringBuilder();
        String group = null;
        for (Shortcut s : ALL) {
            if (!s.group().equals(group)) {
                group = s.group();
                sb.append(sb.length() == 0 ? "" : "\n").append(group.toUpperCase()).append('\n');
            }
            sb.append(String.format("  %-34s %s%n", s.keys(), s.effect()));
        }
        return sb.toString();
    }
}
