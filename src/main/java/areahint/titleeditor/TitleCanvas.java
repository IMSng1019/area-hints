package areahint.titleeditor;

import areahint.titleeditor.TitleEditorPanel.Canvas;
import areahint.titleeditor.TitleLayout.Bounds;
import areahint.titleeditor.TitleProject.Layer;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static areahint.titleeditor.TitleEditorPanel.*;

/** 命中、对齐和拖移均使用预览实际绘制的字形框；游戏像素与界面像素只在这里换算。 */
final class TitleCanvas {
    private final TitleWorkspace work;
    private final List<Bounds> lines = new ArrayList<>();
    private final Map<Layer, Box> objects = new LinkedHashMap<>();
    private final Map<Integer, int[]> handles = new LinkedHashMap<>();
    private int x, y, width, height, screenW, screenH;
    private int guideX = -1, guideY = -1;
    private int[] marquee;
    private long clickAt;
    private Layer clicked;
    boolean guides = true, safe;
    int background;
    boolean pan;
    float zoom = 1, viewX, viewY;

    TitleCanvas(TitleWorkspace work) { this.work = work; }

    private static final class Box {
        float l = Float.POSITIVE_INFINITY, t = l, r = -l, b = -l;
        void include(float left, float top, float right, float bottom) {
            l = Math.min(l, left);
            t = Math.min(t, top);
            r = Math.max(r, right);
            b = Math.max(b, bottom);
        }
        float edge(boolean vertical, int i) {
            float min = vertical ? t : l, max = vertical ? b : r;
            return i == 0 ? min : i == 1 ? (min + max) / 2 : max;
        }
    }

    void bounds(Bounds box) {
        lines.add(box);
        objects.computeIfAbsent(box.layer, key -> new Box()).include(box.left, box.top, box.right, box.bottom);
    }

    private int px(float value) { return x + Math.round((value - viewX) * zoom * width / screenW); }
    private int py(float value) { return y + Math.round((value - viewY) * zoom * height / screenH); }
    private float u(int pixel) { return viewX + (pixel - x) * screenW / (width * zoom); }
    private float v(int pixel) { return viewY + (pixel - y) * screenH / (height * zoom); }

    boolean contains(int px, int py) {
        return px >= x && px < x + width && py >= y && py < y + height;
    }

    // 图片中心落在松手点，先逆变换画布缩放和平移，再扣除自动适配后的半高。
    void positionImage(Layer layer, int px, int py) {
        float scale = Math.min(1, Math.min(Math.max(1, screenW - 2f * layer.format.padding) / layer.art.width,
                Math.max(1, screenH * .7f - 2 * layer.format.padding) / layer.art.height));
        layer.x = limit(u(px) - screenW / 2);
        layer.y = limit(v(py) - screenH / 4 - layer.art.height * scale / 2);
    }

    void zoom(float next) {
        Box focus = union();
        float cx = focus == null ? u(x + width / 2) : focus.edge(false, 1);
        float cy = focus == null ? v(y + height / 2) : focus.edge(true, 1);
        zoom = Math.max(1, Math.min(8, next));
        if (zoom == 1) pan = false;
        origin(cx - screenW / (2 * zoom), cy - screenH / (2 * zoom));
    }

    private void origin(float left, float top) {
        viewX = Math.max(0, Math.min(left, screenW - screenW / zoom));
        viewY = Math.max(0, Math.min(top, screenH - screenH / zoom));
    }
    static int limit(float value) { return Math.max(-4096, Math.min(4096, Math.round(value))); }
    private static float factor(float value) { return Math.max(.1f, Math.min(10, value)); }

    void draw(Canvas c, int left, int top, int w, int h, int gameWidth, int gameHeight) {
        screenW = gameWidth;
        screenH = gameHeight;
        origin(viewX, viewY);
        float scale = Math.min((w - 4f) / screenW, (h - 4f) / screenH);
        width = Math.max(1, Math.round(screenW * scale));
        height = Math.max(1, Math.round(screenH * scale));
        x = left + (w - width) / 2;
        y = top + (h - height) / 2;
        c.box(left, top, left + w, top + h, 0xff070e18);
        c.box(x - 1, y - 1, x + width + 1, y + height + 1, 0xff49647e);
        c.box(x, y, x + width, y + height, background == 1 ? 0xffb7c9d2 : background == 2 ? 0xff10141c : 0xff213346);
        if (background == 3) {
            int size = Math.max(8, width / 48);
            for (int i = 0; i < width; i += size) {
                for (int j = i / size % 2 * size; j < height; j += size * 2)
                    c.box(x + i, y + j, x + Math.min(width, i + size), y + Math.min(height, j + size), 0xff425568);
            }
        }
        if (safe) {
            int cx = px(screenW / 2f), cy = py(screenH / 2f);
            rect(c, cx - 4, cy, cx + 5, cy + 1, MUTED);
            rect(c, cx, cy - 4, cx + 1, cy + 5, MUTED);
            rect(c, px(screenW / 2f - 91), py(screenH - 40), px(screenW / 2f + 91), y + height, 0x70454059);
            rect(c, x, py(screenH - 85), px(screenW * .42f), py(screenH - 42), 0x70454059);
            rect(c, px(screenW * .3f), y + 1, px(screenW * .7f), py(16), 0x70454059);
            rect(c, px(screenW - 76), y, x + width, py(76), 0x70454059);
        }
        lines.clear();
        objects.clear();
        handles.clear();
        TitleDraft draft = work.panel.draft();
        long pos = work.transport.position();
        c.preview(x, y, width, height, draft.titleSize(), draft.subtitleSize(), draft.timing().at(pos), pos);
        if (work.studio.audio()) return;
        if (!work.transport.playing()) selection(c);
        if (guideX >= 0) rect(c, guideX, y, guideX + 1, y + height, 0xffffb676);
        if (guideY >= 0) rect(c, x, guideY, x + width, guideY + 1, 0xffffb676);
        if (marquee != null) {
            rect(c, marquee[0], marquee[1], marquee[2], marquee[3], 0x405cceee);
            outline(c, marquee[0], marquee[1], marquee[2], marquee[3], ACCENT);
        }
        work.region("canvas", x, y, width, height, this::press);
    }

    private void rect(Canvas c, int l, int t, int r, int b, int color) {
        l = Math.max(x, l);
        t = Math.max(y, t);
        r = Math.min(x + width, r);
        b = Math.min(y + height, b);
        if (l < r && t < b) c.box(l, t, r, b, color);
    }

    private void outline(Canvas c, int l, int t, int r, int b, int color) {
        rect(c, l, t, r, t + 1, color);
        rect(c, l, b - 1, r, b, color);
        rect(c, l, t, l + 1, b, color);
        rect(c, r - 1, t, r, b, color);
    }

    private Box union() {
        Box sum = new Box();
        for (Layer layer : work.selected) {
            Box b = objects.get(layer);
            if (b != null && !layer.locked) sum.include(b.l, b.t, b.r, b.b);
        }
        return sum.r > sum.l && sum.b > sum.t ? sum : null;
    }

    private void selection(Canvas c) {
        for (Layer layer : work.selected) {
            Box b = objects.get(layer);
            if (b == null) continue;
            outline(c, px(b.l) - 2, py(b.t) - 2, px(b.r) + 2, py(b.b) + 2, layer.locked ? MUTED : ACCENT);
        }
        Box b = union();
        if (b == null) return;
        int l = px(b.l) - 2, r = px(b.r) + 2, t = py(b.t) - 2, bottom = py(b.b) + 2;
        if (work.selected.size() > 1) outline(c, l, t, r, bottom, 0x887fdafa);
        for (int i = 0; i < 9; i++) {
            if (i == 4) continue;
            handle(c, i, l + (r - l) * (i % 3) / 2, t + (bottom - t) * (i / 3) / 2);
        }
        int mid = (l + r) / 2;
        rect(c, mid, t - 9, mid + 1, t, ACCENT);
        handle(c, 9, mid, t - 9);
    }

    private void handle(Canvas c, int id, int mx, int my) {
        handles.put(id, new int[]{mx, my});
        rect(c, mx - 1, my - 1, mx + 2, my + 2, id == 9 ? 0xffffb676 : WHITE);
    }

    private void press() {
        int sx = work.mouseX, sy = work.mouseY;
        if (pan && zoom > 1) {
            float a = viewX, b = viewY;
            work.drag((mx, my) -> origin(a + (sx - mx) * screenW / (width * zoom),
                    b + (sy - my) * screenH / (height * zoom)));
            return;
        }
        work.transport.seek(work.transport.position(), work.style());
        if (!work.multi) {
            for (Map.Entry<Integer, int[]> e : handles.entrySet()) {
                int[] p = e.getValue();
                if (Math.abs(sx - p[0]) <= 2 && Math.abs(sy - p[1]) <= 2) {
                    transform(e.getKey(), sx, sy);
                    return;
                }
            }
        }
        // 后画的图层遮住前面的层，锁定项允许穿透点选。
        for (int i = lines.size() - 1; i >= 0; i--) {
            Bounds box = lines.get(i);
            if (box.layer.locked || !box.contains(u(sx), v(sy))) continue;
            if (work.multi || !work.selected.contains(box.layer)) work.select(box.layer, work.multi);
            else work.focus(box.layer);
            if (work.multi) return;
            if (clicked == box.layer && work.now - clickAt < 320) {
                if (box.layer.art != null && work.panel.canPaint()) {
                    clicked = null;
                    work.panel.paint(null, true);
                    return;
                }
                work.showProperties(TitleInspector.CONTENT);
                if (box.layer.source == TitleProject.Source.TEXT) work.studio.editFixed(box.layer);
                clicked = null;
            } else {
                clicked = box.layer;
                clickAt = work.now;
                transform(-1, sx, sy);
            }
            return;
        }
        clicked = null;
        if (!work.multi) work.select(null, false);
        LinkedHashSet<Layer> prior = new LinkedHashSet<>(work.selected);
        work.drag((mx, my) -> {
            marquee = new int[]{Math.min(sx, mx), Math.min(sy, my), Math.max(sx, mx), Math.max(sy, my)};
            work.selected.clear();
            work.selected.addAll(prior);
            for (Map.Entry<Layer, Box> entry : objects.entrySet()) {
                Box b = entry.getValue();
                if (entry.getKey().locked || px(b.r) < marquee[0] || py(b.b) < marquee[1]
                        || px(b.l) > marquee[2] || py(b.t) > marquee[3]) continue;
                Layer item = entry.getKey();
                work.selected.add(item);
                if (item.group != 0) for (Layer peer : work.style().layers)
                    if (item.group == peer.group && !peer.locked) work.selected.add(peer);
            }
            work.focus(work.selected.isEmpty() ? null : work.selected.iterator().next());
        });
    }

    void release() {
        guideX = guideY = -1;
        marquee = null;
    }

    // 只在三像素内吸附到画面中心、默认高度和其他对象的边或中心。
    private float snap(Box b, float delta, boolean vertical) {
        if (!guides) return delta;
        float best = Float.MAX_VALUE, target = 0;
        for (int i = 0; i < 3; i++) {
            float at = b.edge(vertical, i) + delta;
            float screen = vertical && i == 0 ? screenH / 4f : (vertical ? screenH : screenW) / 2f;
            if (Math.abs(screen - at) < Math.abs(best)) {
                best = screen - at;
                target = screen;
            }
            for (Map.Entry<Layer, Box> e : objects.entrySet()) {
                if (work.selected.contains(e.getKey())) continue;
                float line = e.getValue().edge(vertical, i);
                if (Math.abs(line - at) < Math.abs(best)) {
                    best = line - at;
                    target = line;
                }
            }
        }
        if (Math.abs(best) > 3 / zoom * (vertical ? screenH / (float) height : screenW / (float) width)) return delta;
        if (vertical) guideY = py(target);
        else guideX = px(target);
        return delta + best;
    }

    private void transform(int handle, int sx, int sy) {
        Box b = union();
        if (b == null) return;
        Map<Layer, Layer> before = new LinkedHashMap<>();
        Map<Layer, Box> initial = new LinkedHashMap<>(objects);
        for (Layer layer : work.selected) if (!layer.locked) before.put(layer, layer.copy());
        float cx = b.edge(false, 1), cy = b.edge(true, 1);
        work.drag((mx, my) -> {
            clicked = null;
            float dx = u(mx) - u(sx), dy = v(my) - v(sy);
            guideX = guideY = -1;
            if (handle == -1) {
                if (dx != 0) dx = snap(b, dx, false);
                if (dy != 0) dy = snap(b, dy, true);
            }
            double angle = Math.atan2(v(my) - cy, u(mx) - cx) - Math.atan2(v(sy) - cy, u(sx) - cx);
            for (Map.Entry<Layer, Layer> entry : before.entrySet()) {
                Layer layer = entry.getKey(), start = entry.getValue();
                Box rect = initial.get(layer);
                if (handle == -1) {
                    // 同选的参照层已带动子层移动，不能把拖动位移再加一遍。
                    if (before.containsKey(TitleFormat.parent(work.style().layers, layer))) continue;
                    layer.x = limit(start.x + dx);
                    layer.y = limit(start.y + dy);
                } else if (rect != null && handle == 9) {
                    float a = rect.edge(false, 1) - cx, d = rect.edge(true, 1) - cy;
                    layer.rotation = (start.rotation + (float) Math.toDegrees(angle)) % 360;
                    layer.x = limit(start.x + (float) (a * Math.cos(angle) - d * Math.sin(angle)) - a);
                    layer.y = limit(start.y + (float) (a * Math.sin(angle) + d * Math.cos(angle)) - d);
                } else if (rect != null) {
                    int hx = handle % 3 - 1, hy = handle / 3 - 1;
                    float fx = Math.max(.01f, 1 + dx * hx / (b.r - b.l));
                    float fy = Math.max(.01f, 1 + dy * hy / (b.b - b.t));
                    layer.scale = factor(start.scale * fx);
                    layer.stretch = factor(start.stretch * fy * start.scale / layer.scale);
                    float anchorX = b.edge(false, 1 - hx), anchorY = b.edge(true, 1 - hy);
                    layer.x = limit(start.x + (rect.edge(false, 1) - anchorX) * (fx - 1));
                    layer.y = limit(start.y + (rect.t - anchorY) * (fy - 1));
                }
            }
        });
    }

    // 单选时对齐屏幕，多选时对齐选区；等距分布保留两端位置。
    void align(boolean vertical, int edge) {
        Box sum = union();
        if (sum == null) return;
        List<Layer> order = new ArrayList<>();
        for (Layer layer : work.selected) if (objects.containsKey(layer) && !layer.locked) order.add(layer);
        if (edge == 3 && order.size() < 3) return;
        order.sort(Comparator.comparingDouble(layer -> objects.get(layer).edge(vertical, 1)));
        float start = sum.edge(vertical, 0), end = sum.edge(vertical, 2), room = end - start;
        for (Layer layer : order) room -= objects.get(layer).edge(vertical, 2) - objects.get(layer).edge(vertical, 0);
        float gap = room / Math.max(1, order.size() - 1), cursor = start;
        for (Layer layer : order) {
            Box box = objects.get(layer);
            float target = edge == 3 ? cursor : order.size() == 1 ? (vertical ? screenH : screenW) * edge / 2f : sum.edge(vertical, edge);
            float delta = target - box.edge(vertical, edge == 3 ? 0 : edge);
            if (vertical) layer.y = limit(layer.y + delta);
            else layer.x = limit(layer.x + delta);
            cursor += box.edge(vertical, 2) - box.edge(vertical, 0) + gap;
        }
    }
}
