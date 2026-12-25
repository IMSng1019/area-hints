package areahint.titleeditor;

import areahint.data.ConfigData;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Function;
import static org.junit.jupiter.api.Assertions.*;

/** 通过真实面板绘制、命中与键盘入口操作，检查小窗的控件可见性。 */
class TitleControls implements TitleEditorPanel.Canvas {
    TitleEditorPanel panel;
    int width = 427, height = 240;
    long now = 500;
    TitleControls() { open(new ConfigData(), key -> key.substring(key.lastIndexOf('.') + 1)); }

    void open(ConfigData config, Function<String, String> translate) {
        panel = new TitleEditorPanel(config, "Minecraft", false, translate);
    }

    public void box(int l, int t, int r, int b, int color) {
        assertTrue(l >= 0 && t >= 0 && r > l && b > t && r <= width && b <= height, l + "," + t + "-" + r + "," + b);
    }

    public void text(String s, int x, int y, int color) {
        assertTrue(x >= 0 && y >= 0 && x + width(s) <= width && y + 8 <= height, s);
    }

    public int width(String text) { return text.codePoints().map(c -> c > 255 ? 9 : 5).sum(); }
    public void preview(int x, int y, int w, int h, String main, String sub, TitleTiming.Frame frame, long ms) {}

    static Object get(Object target, String key) {
        try {
            Field field = target.getClass().getDeclaredField(key);
            field.setAccessible(true);
            return field.get(target);
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }

    int[] point(String id) {
        panel.draw(this, width, height, 0, 0, now);
        List<?> hits = (List<?>) get(panel, "hits");
        for (Object hit : hits) if (id.equals(get(hit, "id"))) {
            int x = (int) get(hit, "x") + (int) get(hit, "w") / 2;
            int y = (int) get(hit, "y") + (int) get(hit, "h") / 2;
            assertTrue(x >= 0 && y >= 0 && x < width && y < height, id);
            return new int[]{x, y};
        }
        throw new AssertionError(id + " " + hits.stream().map(h -> get(h, "id")).toList());
    }

    TitleEditorPanel.Action click(String... names) {
        var action = TitleEditorPanel.Action.NONE;
        for (String id : names) {
            int[] pt = point(id);
            action = panel.press(pt[0], pt[1], 0, now);
            panel.release();
        }
        return action;
    }

    void enter(String id, String text) {
        click(id);
        text.codePoints().forEach(cp -> assertTrue(panel.type(cp), id));
        assertTrue(panel.key(257, now));
    }
}
