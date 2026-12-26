package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Path;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Supplier;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 临时背景只属于编辑窗口。保留小型取色图，不写素材库，也不创建游戏纹理。 */
public final class TitleScene {
    private static final String[] OPTIONS = {"scene_solid", "scene_light", "scene_dark", "scene_grid",
            "scene_live", "scene_freeze", "scene_local"};
    private static final int LIVE = 4, FREEZE = 5, LOCAL = 6;
    private final TitleEditorPanel panel;
    private int mode, solid = 0xff213346;
    private int[] pixels;
    private int cols, rows;
    private boolean world, pending;
    boolean visible, clean;
    private String error;
    private Supplier<BufferedImage> capture;

    TitleScene(TitleEditorPanel panel) { this.panel = panel; }
    private String t(String id) { return panel.t(id); }
    String label() { return t(OPTIONS[mode]); }
    boolean live() { return world && mode == LIVE; }

    // 仅读取当前游戏目标，不访问桌面或其他窗口。RGBA 原点位于左下角。
    public static BufferedImage read(int width, int height, Consumer<ByteBuffer> reader) {
        if (width <= 0 || height <= 0 || (long) width * height > 4096L * 2160) return null;
        ByteBuffer data = ByteBuffer.allocateDirect(4 * width * height);
        reader.accept(data);
        int w = Math.min(160, width), h = Math.min(100, height);
        BufferedImage frame = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int y = 0; y < h; y++) {
            int base = (height - 1 - y * height / h) * width;
            for (int x = 0; x < w; x++) {
                int offset = 4 * (base + x * width / w);
                frame.setRGB(x, y, data.getInt(offset) >>> 8);
            }
        }
        return frame;
    }

    void source(boolean inWorld, Supplier<BufferedImage> sampler) {
        if (!inWorld && world) clear();
        world = inWorld;
        capture = sampler;
        if (!pending) return;
        pending = false;
        try {
            BufferedImage frame = inWorld && sampler != null ? sampler.get() : null;
            if (frame != null) { use(frame, FREEZE); return; }
        } catch (RuntimeException | LinkageError unavailable) {
            // 后端可能在切换窗口或资源重载时失去读取能力，保留其他可用背景。
        }
        error = "scene_unavailable";
    }

    void clear() {
        pixels = null;
        mode = 0;
        visible = clean = pending = false;
        capture = null;
        error = null;
    }

    void open() {
        visible = true;
        error = null;
    }

    void drop(List<Path> files) {
        try {
            if (files.size() != 1) throw new IOException();
            use(TitleMedia.reference(files.get(0)), LOCAL);
        } catch (IOException | RuntimeException invalid) { error = "asset_error"; }
    }

    private void use(BufferedImage image, int next) {
        cols = Math.min(160, image.getWidth());
        rows = Math.min(100, image.getHeight());
        pixels = new int[cols * rows];
        for (int y = 0; y < rows; y++) {
            for (int x = 0; x < cols; x++) {
                int rgb = image.getRGB(x * image.getWidth() / cols, y * image.getHeight() / rows);
                pixels[y * cols + x] = 0xff000000 | rgb & 0x00ffffff;
            }
        }
        mode = next;
        visible = false;
        error = null;
    }

    private void choose(int next) {
        if (next == LOCAL) {
            if (panel.sound() != null) panel.sound().choose();
            else error = "scene_drop";
        } else if ((next == LIVE || next == FREEZE) && !world || next == FREEZE && capture == null) {
            error = "scene_unavailable";
        } else if (next == FREEZE) {
            // 鼠标事件期间没有可靠的帧缓冲，延至下一帧绘制编辑器前取样。
            pending = true;
        } else {
            pixels = null;
            mode = next;
            visible = false;
            if (live()) panel.expandScene();
        }
    }

    void menu(Canvas c, int width, int height) {
        int w = Math.min(width - 12, 420), x = (width - w) / 2, top = (height - 150) / 2;
        c.box(0, 0, width, height, 0xef0d1521);
        panel.label(c, t("background") + " · " + label(), x, top + 3, w, ACCENT);
        for (int i = 0; i < OPTIONS.length; i++) {
            int index = i;
            int pad = i == 0 ? 23 : 0;
            if (i == 0) {
                int before = solid;
                c.box(x, top + 20, x + 20, top + 40, MUTED);
                c.box(x + 1, top + 21, x + 19, top + 39, solid);
                panel.region("swatch_scene_solid", x, top + 20, 20, 20, () ->
                        panel.colors.open(t(OPTIONS[0]), before, false, rgb -> solid = rgb,
                                () -> solid = before, () -> choose(0)));
            }
            panel.option(c, OPTIONS[i], t(OPTIONS[i]), x + i % 2 * (w / 2) + pad, top + 20 + i / 2 * 22,
                    w / 2 - 2 - pad, 20, mode == i, () -> choose(index));
        }
        panel.option(c, "scene_back", t("project_back"), x + w / 2, top + 86, w / 2 - 2, 20, false,
                () -> visible = false);
        panel.label(c, t("scene_drop"), x, top + 112, w, MUTED);
        if (error != null || !world || capture == null)
            panel.label(c, t(error == null ? "scene_unavailable" : error), x, top + 128, w, 0xffffc574);
    }

    // 参考图按相邻同色像素合并绘制，原图在采样完毕后即可释放。
    void solid(Canvas c, int x, int y, int w, int h) {
        c.box(x, y, x + w, y + h, solid);
    }

    void draw(Canvas c, int x, int y, int w, int h, boolean full) {
        if (live() && full) return;
        if (pixels != null) {
            int cw = Math.min(w, cols), ch = Math.min(h, rows);
            panel.colors.source(x, y, w, h, (px, py) -> {
                int ix = ((px - x + 1) * cw - 1) / w, iy = ((py - y + 1) * ch - 1) / h;
                return pixels[iy * rows / ch * cols + ix * cols / cw];
            });
            for (int j = 0; j < ch; j++) {
                int base = j * rows / ch * cols;
                for (int i = 0; i < cw;) {
                    int color = pixels[base + i * cols / cw], end = i + 1;
                    while (end < cw && pixels[base + end * cols / cw] == color) end++;
                    c.box(x + i * w / cw, y + j * h / ch, x + end * w / cw, y + (j + 1) * h / ch, color);
                    i = end;
                }
            }
            return;
        }
        int base = mode == 1 ? 0xffb7c9d2 : mode == 2 ? 0xff10141c : mode == 3 ? 0xff213346 : solid;
        c.box(x, y, x + w, y + h, base);
        if (mode != 3) panel.colors.source(x, y, w, h, (px, py) -> base);
        if (mode == 3) {
            int size = Math.max(8, w / 48);
            for (int i = 0; i < w; i += size) {
                for (int j = i / size % 2 * size; j < h; j += size * 2)
                    c.box(x + i, y + j, x + Math.min(w, i + size), y + Math.min(h, j + size), 0xff425568);
            }
        }
    }
}
