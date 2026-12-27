package net.thevpc.ntexup.engine.renderer.screen;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** PLAY-04: the key help lists what the window binds, once each, with nothing missing for keyboard-only use. */
class NTxShortcutsTest {
    @Test
    void everyEntryHasKeysAndAnEffectAndNoKeyIsListedTwice() {
        Set<String> seen = new HashSet<>();
        for (NTxShortcuts.Shortcut s : NTxShortcuts.ALL) {
            assertFalse(s.keys().isBlank(), s.toString());
            assertFalse(s.effect().isBlank(), s.toString());
            assertTrue(seen.add(s.keys()), "listed twice: " + s.keys());
        }
    }

    @Test
    void theHelpTextShowsEveryGroupAndEveryEntry() {
        String text = NTxShortcuts.text();
        for (String group : new String[]{"NAVIGATE", "WINDOW", "PRESENTER", "EXPORT", "DRAW"}) {
            assertTrue(text.contains(group), group);
        }
        for (NTxShortcuts.Shortcut s : NTxShortcuts.ALL) {
            assertTrue(text.contains(s.keys()) && text.contains(s.effect()), s.toString());
        }
    }

    @Test
    void everyListedActionIsBoundByTheWindowAndTheDrawingKeysByTheOverlay() throws Exception {
        Path dir = Path.of("src/main/java/net/thevpc/ntexup/engine/renderer/screen");
        String view = Files.readString(dir.resolve("DocumentView.java"));
        String ink = Files.readString(dir.resolve("InkOverlay.java"));
        // window-level keys
        for (String binding : new String[]{"VK_F11", "VK_ESCAPE", "VK_F5", "VK_F1", "VK_F2", "VK_HOME", "VK_END", "VK_SPACE",
                "VK_D, InputEvent.CTRL_DOWN_MASK", "VK_S, InputEvent.CTRL_DOWN_MASK", "VK_G, InputEvent.CTRL_DOWN_MASK",
                "VK_E, InputEvent.CTRL_DOWN_MASK", "VK_P, InputEvent.CTRL_DOWN_MASK", "VK_F, InputEvent.CTRL_DOWN_MASK"}) {
            assertTrue(view.contains(binding), "DocumentView binds " + binding);
        }
        // tool keys of the drawing mode
        for (String key : new String[]{"VK_P", "VK_M", "VK_L", "VK_C", "VK_E", "VK_V", "VK_OPEN_BRACKET", "VK_CLOSE_BRACKET", "VK_DELETE", "VK_Z", "VK_Y"}) {
            assertTrue(ink.contains("KeyEvent." + key), "InkOverlay handles " + key);
        }
    }
}
