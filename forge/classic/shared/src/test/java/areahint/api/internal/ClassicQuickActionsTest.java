package areahint.api.internal;

import areahint.api.v1.*;
import areahint.classic.ClassicMenuFlow;
import areahint.classic.ClassicMenuLayout;
import java.util.*;

/** 使用经典版的真实菜单和点击逻辑验证滚动列表、禁用状态和撤销。 */
public final class ClassicQuickActionsTest implements ClassicMenuFlow.Host, ClassicMenuLayout.Paint {
    private final List<String> calls = new ArrayList<>();
    private final List<String> lines = new ArrayList<>();
    private boolean enabled;

    public static void verify() { new ClassicQuickActionsTest().check(); }

    private void check() {
        ClassicMenuFlow ui = new ClassicMenuFlow(this);
        ClassicMenuLayout layout = new ClassicMenuLayout(ui, this);
        try (Subscription toggle = QuickActions.register("music", "toggle", new QuickAction() {
            public String label() { return "Toggle"; }
            public boolean enabled() { return enabled; }
            public String tooltip() { return "Hint"; }
            public boolean closeOnClick() { return false; }
            public void execute(QuickActionContext context) { calls.add("toggle"); }
        }); Subscription open = QuickActions.register("music", "open", () -> "Open", () -> calls.add("open"))) {
            ui.start(null, null);
            int y = 29 + 5 * 22 + 4;
            layout.draw(320, 240, 100, y);
            if (!lines.contains("Hint")) throw new AssertionError("应显示禁用原因");
            layout.click(100, y);
            if (!calls.isEmpty()) throw new AssertionError(calls);
            enabled = true;
            for (int i = 0; i < 5; i++) ui.tick();
            layout.draw(320, 240, 100, y);
            layout.click(100, y);
            if (!calls.equals(Arrays.asList("toggle"))) throw new AssertionError(calls);
            open.close();
            layout.click(100, y + 22);
            if (!calls.equals(Arrays.asList("toggle"))) throw new AssertionError("旧按钮关闭了菜单");
            for (int i = 0; i < 5; i++) ui.tick();
            if (ui.page.entries.size() != 6) throw new AssertionError("撤销后未刷新");
        }
    }

    public boolean personal() { return false; }
    public String translate(String key) { return key; }
    public boolean request(String body) { return false; }
    public void command(String command) { throw new AssertionError(command); }
    public void close() { calls.add("close"); }
    public void applySettings() {}
    public Iterable<String> soundIds() { return Collections.emptyList(); }
    public String keyName(int key) { return ""; }
    public void previewSound(String id, float pitch) {}
    public void box(int l, int t, int r, int b, int color) {}
    public void text(String line, int x, int y, int color) { lines.add(line); }
    public int width(String text) { return text.length(); }
    public String trim(String text, int width) { return text.substring(0, Math.min(width, text.length())); }
}
