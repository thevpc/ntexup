package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

/**
 * THEME-03: one network-design lesson (src/test/resources/network-lesson) built as a handout, a projected
 * lecture and a group exercise. The three builds share content.ntx and styles.ntx; only the value file in
 * front of them differs.
 */
class TestNetworkLessonThemes {
    private static final String DIR = "src/test/resources/network-lesson/";

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static class Build {
        final List<List<String>> texts = new ArrayList<>();
        final List<String> styles = new ArrayList<>();
    }

    private Build build(String theme) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(NPath.of(DIR + theme + ".ntx"));
        Build b = new Build();
        for (int i = 0; i < doc.pages().size(); i++) {
            var page = doc.page(i).get();
            engine.renderImage(page, new NTxNodeRendererConfig(320, 240).withPrint(true));
            List<String> texts = new ArrayList<>();
            List<NTxNode> stack = new ArrayList<>(List.of(doc.pages().get(i).compiledPage()));
            while (!stack.isEmpty()) {
                NTxNode n = stack.remove(0);
                stack.addAll(n.children());
                if ("text".equals(n.type())) {
                    texts.add(n.getPropertyValue("value").map(v -> v.asStringValue().orElse("")).orElse("?"));
                    for (String p : new String[]{"color", "font-size", "padding", "reveal-after", "disabled"}) {
                        b.styles.add(p + "=" + engine.computeProperty(n, p).map(x -> x.getValue().isString() ? x.getValue().asStringValue().get() : String.valueOf(x.getValue())).orElse("-"));
                    }
                }
            }
            b.texts.add(texts);
        }
        return b;
    }

    @Test
    void authoredContentIsIdenticalInAllThreeBuilds() {
        Build handout = build("handout");
        Build lecture = build("lecture");
        Build exercise = build("exercise");
        assertEquals(3, handout.texts.size());
        assertEquals(List.of("Design a branch network", "Goal: 50 hosts, one guest VLAN, one uplink"), handout.texts.get(0));
        assertEquals(handout.texts, lecture.texts);
        assertEquals(handout.texts, exercise.texts);
    }

    @Test
    void appearanceAndBehaviourComeFromTheTheme() {
        Build handout = build("handout");
        Build lecture = build("lecture");
        Build exercise = build("exercise");
        assertNotEquals(handout.styles, lecture.styles);
        assertNotEquals(handout.styles, exercise.styles);
        assertNotEquals(lecture.styles, exercise.styles);
        // spot checks: the lecture is large and timed, the exercise hides the answers, the handout shows them at once
        assertEquals(true, lecture.styles.contains("font-size=5%P") && lecture.styles.contains("reveal-after=1"), lecture.styles.toString());
        assertEquals(true, exercise.styles.contains("disabled=true"));
        assertEquals(false, handout.styles.contains("disabled=true"));
        assertEquals(true, handout.styles.contains("font-size=2.5%P") && handout.styles.contains("color=#075985"));
    }
}
