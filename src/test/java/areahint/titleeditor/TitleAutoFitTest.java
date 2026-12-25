package areahint.titleeditor;

import areahint.titleeditor.TitleContext.Node;
import areahint.titleeditor.TitleContext.Part;
import areahint.titleeditor.TitleLayout.Bounds;
import areahint.titleeditor.TitleProject.Layer;
import areahint.titleeditor.TitleProject.Source;
import areahint.titleeditor.TitleProject.Style;
import areahint.titleeditor.TitleSequence.Frame;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** 用普通与精细绘制收到的真实坐标检查断行，避免只比较两个相同的空画面。 */
class TitleAutoFitTest implements TitleLayout.Painter {
    private static final String LONG = "港".repeat(40);
    private final TitleProject project = new TitleProject(TitleTiming.DEFAULT);
    private final Style style = project.styles.get(0);
    private final Layer main = new Layer(Source.CURRENT);
    private final List<Bounds> bounds = new ArrayList<>();
    private final List<Draw> draws = new ArrayList<>();
    private record Draw(String text, String color, float left, float right, float y, float scale) {}
    private String font;

    TitleAutoFitTest() {
        style.layers.clear();
        style.layers.add(main);
    }

    @Override public void font(String id) { font = id; }
    @Override public Object metricsKey() { return font; }
    @Override public float width(String s) { return s.codePointCount(0, s.length()) * ("wide.ttf".equals(font) ? 12 : 9); }
    @Override public List<String> wrap(String s, int room, float scale) { return List.of(s.split("\n")); }
    @Override public void decoration(float x, float y, float length, float alpha) { fail(); }
    @Override public void line(List<Part> parts, float x, float y, float scale, float alpha, long ms) {
        float left = x;
        for (Part part : parts) left -= width(part.text) * scale / 2;
        for (Part part : parts) {
            float right = left + width(part.text) * scale;
            draws.add(new Draw(part.text, part.color, left, right, y, scale));
            left = right;
        }
    }

    private TitleContext area(String name, String subtitle) {
        return TitleContext.create("world", null, null, "full",
                new Node(name, 2, "上游", null, "#00FF00", subtitle, null),
                k -> new Node("上游", 1, null, null, "#112233", null, null));
    }

    private List<Draw> paint(List<Frame> frames, boolean preview) {
        bounds.clear();
        draws.clear();
        TitleLayout.draw(frames, 320, 180, 2, 1, 9, this, preview ? bounds::add : null);
        return List.copyOf(draws);
    }

    private List<Draw> seek(TitleContext area) {
        return paint(TitleSequence.preview(style, area, 550), true);
    }

    private void check(String text) {
        assertEquals(text, String.join("", draws.stream().map(Draw::text).toList()));
        for (Draw d : draws) {
            assertTrue(d.left >= 6 && d.right <= 314 && d.y >= 0 && d.y + 9 * d.scale <= 180, d::toString);
        }
    }

    @Test void currentNameFitsWithoutAnyTypographyOverrideAndIgnoresUnrelatedTracks() {
        TitleContext entry = area(LONG, null);
        List<Draw> expected = seek(entry);
        assertEquals(1, bounds.size());
        assertEquals(7, bounds.get(0).left);
        assertEquals(313, bounds.get(0).right);
        check(LONG);
        assertEquals(3, draws.stream().map(Draw::y).distinct().count());
        TitleSequence hud = new TitleSequence();
        hud.trigger(project, entry, TitleProject.Visit.FIRST, 100);
        assertEquals(expected, paint(hud.frames(650), false));
        Layer ignored = new Layer(Source.TEXT);
        ignored.text = "不可见";
        ignored.format.spacing = 4;
        ignored.hidden = true;
        style.layers.add(0, ignored);
        assertEquals(expected, seek(entry));
        ignored.hidden = false;
        main.solo = true;
        assertEquals(expected, seek(entry));
        main.solo = false;
        ignored.clips.clear();
        assertEquals(expected, seek(entry));
        style.layers.remove(ignored);
        main.format.shadow = false;
        assertEquals(expected, seek(entry));
    }

    @Test void pathsColorsLineBreaksAndFontMetricsAreResolvedBeforeFitting() {
        style.layers.add(new Layer(Source.SUBTITLE));
        main.source = Source.PATH;
        TitleContext path = area("§6" + LONG + "§r\n尾", "  ");
        seek(path);
        check("上游·" + LONG + "尾");
        assertEquals(1, bounds.size());
        assertEquals("#112233", draws.get(0).color);
        assertEquals("#FFAA00", draws.get(3).color);
        assertEquals("#00FF00", draws.get(draws.size() - 1).color);
        assertTrue(draws.get(draws.size() - 1).y > draws.get(draws.size() - 2).y);
        main.source = Source.CURRENT;
        TitleContext shortName = area("河", null);
        assertEquals(2, seek(shortName).get(0).scale);
        check("河");
        assertEquals(151, bounds.get(0).left);
        main.format.font = "wide.ttf";
        seek(shortName);
        assertEquals(148, bounds.get(0).left);
        seek(area(LONG, null));
        check(LONG);
        assertEquals(4, draws.stream().map(Draw::y).distinct().count());
    }

    @Test void ordinaryNamesShrinkBeforeWrappingAndKeepTheirColorCodes() {
        seek(area("§c湾", null));
        check("湾");
        assertEquals("#FF5555", draws.get(0).color);
        String name = "城".repeat(20);
        List<Draw> first = seek(area(name, null));
        check(name);
        assertEquals(1, draws.stream().map(Draw::y).distinct().count());
        assertTrue(draws.get(0).scale < 2);
        main.format.shadow = false;
        assertEquals(first, seek(area(name, null)));
        main.format.shadow = true;
        main.source = Source.TEXT;
        main.text = LONG;
        seek(area("湾", null));
        check(LONG);
    }

    @Test void manualOverflowAndLegacyLineRenderingArePreserved() {
        main.format.fit = TitleFormat.Fit.MANUAL;
        seek(area(LONG, null));
        assertEquals(-200, bounds.get(0).left);
        assertEquals(520, bounds.get(0).right);
        assertEquals(1, draws.stream().map(Draw::y).distinct().count());
        Style original = new Style();
        TitleContext context = area("湾", "西/n岸").withStyle("simple");
        List<Draw> expected = paint(TitleSequence.preview(original, context, 550), true);
        assertEquals(List.of("湾", "西", "岸"), expected.stream().map(Draw::text).toList());
        assertEquals(List.of(45f, 67f, 78f), expected.stream().map(Draw::y).toList());
        Layer unused = new Layer(Source.TEXT);
        unused.format.spacing = 3;
        unused.hidden = true;
        original.layers.add(unused);
        assertEquals(expected, paint(TitleSequence.preview(original, context, 550), true));
        assertEquals(3, bounds.size());
    }
}
