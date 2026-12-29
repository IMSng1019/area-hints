package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import static areahint.titleeditor.TitleEditorPanel.*;

/** 按编辑情境分组的操作速查。窄屏按页查看，保留完整操作名作为悬停提示。 */
final class TitleHelp {
    private static final String[] TABS = {"quick", "create", "tracks", "paint", "color"};
    private static final String[][][] ROWS = {
            {
                    {"Ctrl+S", "save"}, {"Ctrl+Shift+S", "project_save_as"}, {"Ctrl+Z / Ctrl+Y", "undo", "redo"},
                    {"Ctrl+O", "projects", "project_open"}, {"Ctrl+N", "project_new"}, {"Tab / Shift+Tab", "help_fields"},
                    {"Ctrl+X/C/V", "help_clipboard"}, {"Ctrl+A", "select_all"}, {"Shift+Enter", "help_line"},
                    {"Space", "play", "pause"}, {"Page Up / Down", "help_tick"}, {"Home / End", "start", "end"},
                    {"I / O", "range_in", "range_out"}, {"Alt+X", "range_clear"},
                    {"@drag", "help_numeric"}, {"↑ ↓ / Shift", "help_step"}, {"Esc", "help_cancel"}
            }, {
                    {"Ctrl + @drag", "duplicate"}, {"Ctrl / Shift", "multi"}, {"Shift + @drag", "help_constrain"},
                    {"Alt", "pick_below"}, {"Alt + @drag", "help_free"},
                    {"Ctrl+F", "find_track"}, {"Ctrl+R", "track_rename"}, {"Tab / Shift+Tab", "help_fields"},
                    {"← ↑ ↓ →", "help_nudge"}, {"Shift + ← ↑ ↓ →", "help_nudge10"},
                    {"@wheel", "zoom"}, {"@middle", "help_pan"}, {"@right", "content", "view"},
                    {"Ctrl+G / Ctrl+Shift+G", "group", "ungroup"}, {"Ctrl+D", "duplicate"},
                    {"Ctrl+Shift+C / V", "help_format"}, {"Ctrl+X/C/V", "help_clipboard"}, {"Esc", "help_cancel"}
            }, {
                    {"@right", "timeline_menu"}, {"C / V", "razor", "trim"},
                    {"C", "razor_hint"}, {"Shift + @drag", "clip_pick"}, {"Ctrl + @drag", "clip_copy_drag"},
                    {"Alt + ← / →", "clip_nudge"},
                    {"I / O", "range_in", "range_out"}, {"Shift+Space", "loop_selection"}, {"Alt+X", "range_clear"},
                    {"Ctrl+F", "find_track"}, {"Ctrl+R", "track_rename"}, {"Tab / Shift+Tab", "help_fields"},
                    {"@drag", "marker_drag"},
                    {"Ctrl+K", "split", "clip"}, {"Ctrl+Shift+K", "help_split_all"}, {"M", "marker"},
                    {"Ctrl+← / →", "help_markers"}, {"J / K", "help_keys"}, {"↑ / ↓", "help_edges"},
                    {"Shift / Ctrl + @drag", "key_marquee"}, {"Alt + @drag", "key_stretch"},
                    {"Alt + ← / →", "key_nudge"}, {"Ctrl / Shift", "key_select_channel"},
                    {"Shift+U", "batch", "batch_hint"},
                    {"U", "help_animated"}, {"F9", "ease"}, {"Shift+Del", "help_ripple_delete"},
                    {"S", "snap"}, {"Alt + @drag", "help_free"}, {"Ctrl + @wheel", "zoom"},
                    {"Shift + @wheel", "help_pan"}, {"@middle", "help_pan"}, {"+ / − / \\", "zoom", "fit_auto"},
                    {"V / B", "trim", "ripple"}, {"N / R", "roll", "stretch_time"},
                    {"Ctrl+X/C/V", "help_clipboard"}, {"Ctrl+D / Del", "duplicate", "remove"}
            }, {
                    {"B / Shift+B", "paint_brush", "paint_pencil"}, {"E / I", "paint_erase", "paint_pick"},
                    {"G / Shift+G", "paint_fill", "paint_gradient"}, {"[ / ]", "paint_size"},
                    {"X / D", "help_swap"}, {"@right", "paint_pick"}, {"Shift + @right", "picker_secondary"},
                    {"V / H", "paint_move", "help_pan"}, {"@wheel / Ctrl+0", "zoom", "fit_auto"},
                    {"M / W / L", "select", "paint_wand", "paint_lasso"}, {"Shift / Alt", "help_add_subtract"},
                    {"Shift+Alt", "help_intersect"}, {"Ctrl+Shift+I", "help_inverse"}, {"Ctrl+D", "help_deselect"},
                    {"Ctrl+J", "help_layer_copy"}, {"Ctrl+X/C/V", "help_clipboard"}, {"Del", "help_erase"},
                    {"P / J", "paint_pen", "paint_heal"}, {"U / Shift+U", "paint_rect", "paint_ellipse"},
                    {"G / Shift+G", "ramp_axis_hint"}, {"Ctrl+Shift+E", "project_export", "paint_vector"},
                    {"Page Up / Down", "paint_frame"}, {"Esc", "help_cancel"}
            }, {
                    {"H / S / V", "picker_h", "picker_s", "picker_v"}, {"R / G / B", "picker_r", "picker_g", "picker_b"},
                    {"A", "picker_a"}, {"#AARRGGBB", "picker_primary", "picker_secondary"},
                    {"Ctrl+C / Ctrl+V", "help_hex"}, {"I", "picker_sample"}, {"Tab / Shift+Tab", "help_fields"},
                    {"@wheel", "help_step"}, {"Enter / Esc", "project_confirm", "cancel"}, {"◆", "keys"},
                    {"Ctrl+D / Alt + @drag", "ramp_copy_stop"}, {"Shift + @drag", "ramp_snap"},
                    {"Ctrl+Z / Ctrl+Y", "undo", "redo"}, {"Tab / @wheel", "ramp_stop"}, {"☆", "ramp_save_hint"},
                    {"A", "ramp", "opacity"}, {"← → / ↑ ↓", "ramp_alpha_hint"}
            }
    };

    private final TitleEditorPanel panel;
    private int tab, offset, rows;
    boolean visible;

    TitleHelp(TitleEditorPanel panel) { this.panel = panel; }

    void open(boolean paint, boolean color, TitleStudioPanel studio) {
        visible = true;
        boolean timeline = studio.audio() || studio.creating() && panel.workspace.shortcuts.timelineFocus();
        select(color ? 4 : paint ? 3 : timeline ? 2 : studio.creating() ? 1 : 0);
    }

    private void select(int page) {
        tab = Math.floorMod(page, TABS.length);
        offset = 0;
    }

    private void move(int delta) {
        offset = Math.max(0, Math.min(ROWS[tab].length - rows, offset + delta));
    }

    void key(int key) {
        if (key == 256 || key == 290) visible = false;
        else if (key == 263 || key == 262) select(tab + (key == 262 ? 1 : -1));
        else if (key >= 49 && key <= 53) select(key - 49);
        else if (key == 264 || key == 265) move(key == 264 ? 1 : -1);
        else if (key == 266 || key == 267) move(key == 267 ? rows : -rows);
    }

    void draw(Canvas c, int width, int height) {
        int w = Math.min(width - 18, 540), h = Math.min(height - 14, 348);
        int x = (width - w) / 2, y = (height - h) / 2, bottom = y + h;
        c.box(0, 0, width, height, 0xf00a111b);
        c.box(x - 4, y - 3, x + w + 4, bottom + 3, 0xff142134);
        c.box(x - 4, y - 3, x - 1, y + 16, ACCENT);
        panel.label(c, panel.t("shortcuts") + "   F1", x + 5, y + 4, w - 65, WHITE);
        panel.option(c, "help_close", "Esc  ×", x + w - 52, y, 52, 16, false, () -> visible = false);
        for (int i = 0; i < TABS.length; i++) {
            int page = i, l = x + w * i / TABS.length, r = x + w * (i + 1) / TABS.length;
            panel.option(c, "help_" + TABS[i], panel.t(TABS[i]), l, y + 19, r - l - 1, 17,
                    page == tab, () -> select(page));
        }
        int room = h - 60;
        rows = Math.max(1, Math.min(12, room / 16));
        move(0);
        int col = w * 42 / 100, count = ROWS[tab].length;
        for (int i = 0; i < rows && offset + i < count; i++) {
            int a = y + 39 + i * room / rows, b = y + 39 + (i + 1) * room / rows;
            String[] entry = ROWS[tab][offset + i];
            String shortcut = entry[0].replace("@wheel", panel.t("help_wheel")).replace("@middle", panel.t("help_middle"))
                    .replace("@right", panel.t("help_right")).replace("@drag", panel.t("help_drag"));
            StringBuilder action = new StringBuilder(panel.t(entry[1]));
            for (int j = 2; j < entry.length; j++) action.append(" / ").append(panel.t(entry[j]));
            c.box(x, a, x + w, b - 1, i % 2 == 0 ? 0xff1c2d43 : 0xff19283b);
            panel.label(c, shortcut, x + 6, (a + b - 8) / 2, col - 10, ACCENT);
            panel.label(c, action.toString(), x + col, (a + b - 8) / 2, w - col - 6, WHITE);
        }
        panel.wheel("help", x, y, w, h, delta -> move(-delta * 2));
        panel.option(c, "help_prev", "<", x, bottom - 17, 40, 17, false, () -> move(-rows));
        panel.option(c, "help_next", ">", x + w - 40, bottom - 17, 40, 17, false, () -> move(rows));
        String range = (offset + 1) + "–" + Math.min(count, offset + rows) + " / " + count;
        panel.label(c, range, x + (w - c.width(range)) / 2, bottom - 13, w - 80, MUTED);
    }
}
