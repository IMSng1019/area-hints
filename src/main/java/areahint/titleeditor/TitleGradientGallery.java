package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleGradientLibrary.Entry;

import java.io.IOException;
import java.util.List;
import java.util.function.Consumer;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 以色带而非名称展示内置渐变及玩家的本机收藏。选择后仍可在色标页调整或取消。 */
final class TitleGradientGallery {
    private final TitleEditorPanel panel;
    private final TitleGradientLibrary library;
    private final Entry current;
    private final Consumer<Entry> choose;
    private boolean favorites;
    private int cursor, perPage = 6;
    private String error;

    TitleGradientGallery(TitleEditorPanel panel, Entry current, Consumer<Entry> choose) {
        this.panel = panel;
        library = panel.gradients;
        this.current = current;
        this.choose = choose;
    }

    private List<Entry> entries() { return favorites ? library.saved() : TitleGradientLibrary.BUILTINS; }

    private void select(boolean saved) {
        favorites = saved;
        cursor = 0;
        error = null;
    }

    private void move(int delta) {
        cursor = Math.max(0, Math.min(entries().size() - 1, cursor + delta));
    }

    void key(int key) {
        if (key == 256) choose.accept(null);
        else if (key == 258) select(!favorites);
        else if (key == 263 || key == 262) move(key == 263 ? -1 : 1);
        else if (key == 265 || key == 264) move(key == 265 ? -2 : 2);
        else if (key == 266 || key == 267) move(key == 266 ? -perPage : perPage);
        else if ((key == 257 || key == 335) && !entries().isEmpty()) choose.accept(entries().get(cursor));
    }

    private void toggle(Entry item) {
        if (library.saved().size() >= TitleGradientLibrary.LIMIT && library.index(item) < 0) {
            error = panel.t("limit") + " " + TitleGradientLibrary.LIMIT;
            return;
        }
        try {
            library.toggle(item);
            error = null;
            move(0);
        } catch (IOException | RuntimeException invalid) {
            error = panel.t("project_write_error");
        }
    }

    private void strip(Canvas c, Entry entry, int x, int y, int w, int h) {
        // 对带透明度的原稿以两行棋盘格显示实际混色，限制每格提交的矩形数量。
        int cols = Math.min(w, 96);
        for (int i = 0; i < cols; i++) {
            int l = x + w * i / cols, r = x + w * (i + 1) / cols;
            int argb = entry.ramp.sample(entry.start, entry.end, i / (double) (cols - 1));
            if (argb >>> 24 == 255) c.box(l, y, r, y + h, argb);
            else for (int j = 0; j < 2; j++) {
                int base = ((l - x) / (h / 2) + j) % 2 == 0 ? 0xff59647a : 0xffbfcede;
                c.box(l, y + h * j / 2, r, y + h * (j + 1) / 2, TitlePaintComposite.over(base, argb, 0));
            }
        }
    }

    void draw(Canvas c, int x, int y, int w, int h, boolean text) {
        int top = y + 46, bottom = y + h - 25, part = w / 4;
        String title = panel.t("ramp_gallery");
        panel.label(c, title, x + 2, y + 4, w / 2 - 4, ACCENT);
        if (h >= 200) panel.label(c, panel.t(text ? "ramp_apply_text" : "ramp_apply_art"), x + 2, top,
                w - 4, MUTED);
        if (h >= 200) top += 14;
        panel.option(c, "ramp_back", panel.t("project_back"), x + w - part, y, part, 17, false, () -> choose.accept(null));
        boolean marked = library.index(current) >= 0;
        panel.option(c, "ramp_star", (marked ? "★ " : "☆ ") + panel.t("asset_favorites"),
                x + w - part * 2, y, part - 2, 17, marked, () -> toggle(current));
        panel.option(c, "ramp_builtins", panel.t("ramp_builtin"), x, y + 21, w / 2 - 1, 19, !favorites,
                () -> select(false));
        panel.option(c, "ramp_favorites", panel.t("asset_favorites") + " · " + library.saved().size(),
                x + w / 2 + 1, y + 21, w - w / 2 - 1, 19, favorites, () -> select(true));
        List<Entry> entries = entries();
        int rows = Math.max(1, Math.min(6, (bottom - top) / 28));
        perPage = rows * 2;
        int start = cursor / perPage * perPage;
        int end = Math.min(entries.size(), start + perPage);
        if (entries.isEmpty()) panel.label(c, "☆ " + panel.t("ramp_save_hint"), x + 4, top + 9, w - 8, MUTED);
        for (int i = start; i < end; i++) {
            int n = i - start;
            int l = x + (n % 2) * (w / 2 + 1), t = top + n / 2 * (bottom - top) / rows;
            int width = w / 2 - 2, height = (bottom - top) / rows - 3;
            Entry entry = entries.get(i);
            if (favorites) {
                width -= 21;
                panel.option(c, "ramp_unstar_" + i, "★", l + width + 1, t, 20, height, true, () -> toggle(entry));
            }
            int mx = panel.workspace.mouseX, my = panel.workspace.mouseY;
            boolean hover = mx >= l && mx < l + width && my >= t && my < t + height;
            c.box(l, t, l + width, t + height, hover ? WHITE : cursor == i ? ACCENT : 0xff324458);
            strip(c, entry, l + 2, t + 2, width - 4, height - 4);
            panel.region("ramp_choice_" + i, l, t, width, height, () -> choose.accept(entry));
            if (hover) panel.hint(TitleColor.hex(entry.start, !text) + " → " + TitleColor.hex(entry.end, !text)
                    + " · " + (entry.ramp.stops.size() + 2) + " " + panel.t("ramp_stop"));
        }
        if (entries.size() > perPage) {
            panel.option(c, "ramp_page_prev", "<", x, bottom + 5, part, 19, false, () -> move(-perPage));
            panel.option(c, "ramp_page_next", ">", x + w - part, bottom + 5, part, 19, false, () -> move(perPage));
            String count = (start + 1) + "–" + end + " / " + entries.size();
            panel.label(c, count, x + (w - c.width(count)) / 2, bottom + 10, w / 2, MUTED);
            panel.wheel("ramp_gallery", x, top, w, bottom - top, delta -> move(-delta * perPage));
        } else strip(c, current, x, bottom + 6, w, 14);
        if (error != null) panel.hint(error);
    }
}
