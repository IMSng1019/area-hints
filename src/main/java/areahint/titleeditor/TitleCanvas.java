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
    private float screenScale = 1;
    private int guideX = -1, guideY = -1;
    private int[] marquee;
    private long clickAt;
    private Layer clicked;
    private Layer pickedBelow;
    boolean guides = true, safe;
    boolean pan;
    float zoom = 1, viewX, viewY;

    TitleCanvas(TitleWorkspace work) { this.work = work; }

    private static final class Box {
        float l = Float.POSITIVE_INFINITY, t = l, r = -l, b = -l;
        int flowY;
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
        Box object = objects.computeIfAbsent(box.layer, key -> new Box());
        object.include(box.left, box.top, box.right, box.bottom);
        object.flowY = box.flowY;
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
        int w = Math.round(screenW / screenScale), h = Math.round(screenH / screenScale);
        float scale = Math.min(1, Math.min(Math.max(1, w - 2f * layer.format.padding) / layer.art.width,
                Math.max(1, h * .7f - 2 * layer.format.padding) / layer.art.height));
        layer.x = limit(u(px) / screenScale - w / 2);
        layer.y = limit(v(py) / screenScale - h / 4 - layer.art.height * scale / 2);
    }

    void zoom(float next) {
        Box focus = union();
        float cx = focus == null ? u(x + width / 2) : focus.edge(false, 1);
        float cy = focus == null ? v(y + height / 2) : focus.edge(true, 1);
        zoom = Math.max(1, Math.min(8, next));
        if (zoom == 1) pan = false;
        origin(cx - screenW / (2 * zoom), cy - screenH / (2 * zoom));
    }

    private void wheel(int amount) {
        int px = work.mouseX, py = work.mouseY;
        float cx = u(px), cy = v(py);
        zoom = Math.max(1, Math.min(8, (float) (zoom * Math.pow(1.25, amount))));
        if (zoom == 1) pan = false;
        origin(cx - (px - x) * screenW / (width * zoom), cy - (py - y) * screenH / (height * zoom));
    }

    void panFrom(int sx, int sy) {
        if (zoom <= 1) return;
        float a = viewX, b = viewY;
        clicked = null;
        work.drag((mx, my) -> origin(a + (sx - mx) * screenW / (width * zoom),
                b + (sy - my) * screenH / (height * zoom)));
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
        screenScale = TitleLayout.screenScale(work.style(), screenW, screenH);
        origin(viewX, viewY);
        float scale = Math.min((w - 4f) / screenW, (h - 4f) / screenH);
        width = Math.max(1, Math.round(screenW * scale));
        height = Math.max(1, Math.round(screenH * scale));
        x = left + (w - width) / 2;
        y = top + (h - height) / 2;
        c.box(left, top, left + w, top + h, 0xff070e18);
        c.box(x - 1, y - 1, x + width + 1, y + height + 1, 0xff49647e);
        work.panel.scene.draw(c, x, y, width, height, false);
        if (safe) {
            int cx = px(screenW / 2f), cy = py(screenH / 2f);
            rect(c, cx - 4, cy, cx + 5, cy + 1, MUTED);
            rect(c, cx, cy - 4, cx + 1, cy + 5, MUTED);
            rect(c, px(screenW / 2f - 91), py(screenH - 23), px(screenW / 2f + 91), y + height, 0x70454059);
            rect(c, px(screenW / 2f - 91), py(screenH - 40), cx - 9, py(screenH - 29), 0x85cf5c65);
            rect(c, cx + 9, py(screenH - 40), px(screenW / 2f + 91), py(screenH - 29), 0x85bd955d);
            rect(c, x, py(screenH - 85), px(screenW * .42f), py(screenH - 42), 0x70454059);
            rect(c, px(screenW * .3f), y + 1, px(screenW * .7f), py(16), 0x70454059);
            rect(c, px(screenW - 76), y, x + width, py(76), 0x70454059);
            rect(c, px(screenW - 130), y + 1, px(screenW - 77), py(25), 0x806898bf);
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
        work.panel.wheel("canvas", x, y, width, height, this::wheel);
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

    void nudge(int key, int step) {
        List<Layer> roots = new ArrayList<>();
        for (Layer layer : work.selected) if (!layer.locked) roots.add(layer);
        for (Layer layer : roots) {
            if (TitleFormat.followsSelection(work.style().layers, layer, roots)) continue;
            if (key == 262 || key == 263) layer.x = limit(layer.x + (key == 262 ? step : -step));
            else layer.y = limit(layer.y + (key == 264 ? step : -step));
        }
    }

    void inspect(int sx, int sy) {
        clicked = null;
        List<Layer> stack = stack(sx, sy);
        if (!stack.isEmpty()) {
            work.select(target(stack), false);
            work.showProperties(TitleInspector.CONTENT);
            return;
        }
        work.showProperties(6);
    }

    // 同一图层可有多行、多个片段或字形框。按实际绘制顺序去重，只在鼠标命中处轮选。
    private List<Layer> stack(int sx, int sy) {
        LinkedHashSet<Layer> hits = new LinkedHashSet<>();
        float x = u(sx), y = v(sy);
        for (int i = lines.size() - 1; i >= 0; i--) {
            Bounds box = lines.get(i);
            if (!box.layer.locked && box.contains(x, y)) hits.add(box.layer);
        }
        return new ArrayList<>(hits);
    }

    private Layer target(List<Layer> stack) {
        if (pickedBelow == work.layer() && stack.contains(pickedBelow)) return pickedBelow;
        pickedBelow = null;
        return stack.get(0);
    }

    private void press() {
        int sx = work.mouseX, sy = work.mouseY;
        if (pan && zoom > 1) {
            panFrom(sx, sy);
            return;
        }
        work.transport.seek(work.transport.position(), work.style());
        if (!work.multi || work.shift && !work.ctrl) {
            for (Map.Entry<Integer, int[]> e : handles.entrySet()) {
                int[] p = e.getValue();
                if (Math.abs(sx - p[0]) <= 2 && Math.abs(sy - p[1]) <= 2) {
                    transform(e.getKey(), sx, sy);
                    return;
                }
            }
        }
        List<Layer> stack = stack(sx, sy);
        if (!stack.isEmpty()) {
            Layer hit = target(stack);
            // Alt 单击松手才换层，开始拖动则仍然移动原对象且暂时关闭吸附。
            if (work.alt && !work.multi && stack.size() > 1) {
                clicked = null;
                int current = stack.indexOf(work.layer());
                Layer next = stack.get((current + 1) % stack.size());
                work.drag((mx, my) -> {
                    if (Math.max(Math.abs(mx - sx), Math.abs(my - sy)) < 2) return;
                    if (!work.selected.contains(hit)) work.select(hit, false);
                    if (union() == null) return;
                    transform(-1, sx, sy);
                    work.move(mx, my);
                }, () -> {
                    pickedBelow = next;
                    work.select(next, false);
                });
                return;
            }
            if (work.multi) {
                int[] prior = work.selection();
                work.select(hit, true);
                clicked = null;
                if (work.ctrl || work.shift) modifiedDrag(hit, prior, sx, sy, work.ctrl);
                return;
            }
            if (!work.selected.contains(hit)) work.select(hit, false);
            else work.focus(hit);
            if (clicked == hit && work.now - clickAt < 320) {
                if (hit.source == TitleProject.Source.COMPONENT) {
                    clicked = null;
                    work.panel.openComponent(hit.n - 1);
                    return;
                }
                if (hit.art != null && work.panel.canPaint()) {
                    clicked = null;
                    work.panel.paint(null, true);
                    return;
                }
                work.showProperties(TitleInspector.CONTENT);
                if (hit.source == TitleProject.Source.TEXT) work.studio.editFixed(hit);
                clicked = null;
            } else {
                clicked = hit;
                clickAt = work.now;
                transform(-1, sx, sy);
            }
            return;
        }
        pickedBelow = null;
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

    // 点击仍切换多选。越过拖动阈值后再恢复按下时的选择，Ctrl 只生成一次副本。
    private void modifiedDrag(Layer hit, int[] prior, int sx, int sy, boolean duplicate) {
        work.drag((mx, my) -> {
            if (Math.max(Math.abs(mx - sx), Math.abs(my - sy)) < 3) return;
            work.restore(prior);
            if (!work.selected.contains(hit)) work.select(hit, false);
            if (duplicate) {
                if (!work.editable()) return;
                List<Layer> rows = work.style().layers;
                int offset = rows.size();
                List<Layer> ordered = new ArrayList<>();
                for (Layer layer : rows) if (work.selected.contains(layer)) ordered.add(layer);
                work.insert(work.copies(), false, false);
                if (rows.size() == offset) return;
                for (int i = 0; i < ordered.size(); i++) {
                    Box box = objects.get(ordered.get(i));
                    if (box == null) continue;
                    Layer copy = rows.get(offset + i);
                    // 追加到末尾的流式层会自动换行，拖出副本时保留原行高度，原层仍使用动态排版。
                    if (!copy.floating && copy.format.anchor == TitleFormat.Anchor.FLOW && !copy.format.backdrop.union) {
                        copy.floating = true;
                        copy.y = limit(copy.y + box.flowY);
                    }
                    objects.put(copy, box);
                }
                work.focus(rows.get(offset + ordered.indexOf(hit)));
            }
            if (union() == null) return;
            transform(-1, sx, sy);
            work.move(mx, my);
        });
    }

    void release() {
        guideX = guideY = -1;
        marquee = null;
    }

    // 只在三像素内吸附到画面中心、默认高度和其他对象的边或中心。
    private float snap(Box b, float delta, boolean vertical) {
        if (!guides || work.alt) return delta;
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
                if (work.shift) {
                    if (Math.abs(dx) >= Math.abs(dy)) dy = 0;
                    else dx = 0;
                }
                if (dx != 0) dx = snap(b, dx, false);
                if (dy != 0) dy = snap(b, dy, true);
            }
            double angle = Math.atan2(v(my) - cy, u(mx) - cx) - Math.atan2(v(sy) - cy, u(sx) - cx);
            if (handle == 9 && work.shift) angle = Math.toRadians(Math.round(Math.toDegrees(angle) / 15) * 15);
            for (Map.Entry<Layer, Layer> entry : before.entrySet()) {
                Layer layer = entry.getKey(), start = entry.getValue();
                Box rect = initial.get(layer);
                if (handle == -1) {
                    // 同选的参照层已带动子层移动，不能把拖动位移再加一遍。
                    if (TitleFormat.followsSelection(work.style().layers, layer, before.keySet())) continue;
                    // 命中框和吸附线使用实际 GUI 坐标，写回图层时还原为工程单位。
                    layer.x = limit(start.x + dx / screenScale);
                    layer.y = limit(start.y + dy / screenScale);
                } else if (rect != null && handle == 9) {
                    float a = (rect.edge(false, 1) - cx) / screenScale, d = (rect.edge(true, 1) - cy) / screenScale;
                    layer.rotation = (start.rotation + (float) Math.toDegrees(angle)) % 360;
                    layer.x = limit(start.x + (float) (a * Math.cos(angle) - d * Math.sin(angle)) - a);
                    layer.y = limit(start.y + (float) (a * Math.sin(angle) + d * Math.cos(angle)) - d);
                } else if (rect != null) {
                    int hx = handle % 3 - 1, hy = handle / 3 - 1;
                    float fx = Math.max(.01f, 1 + dx * hx / (b.r - b.l));
                    float fy = Math.max(.01f, 1 + dy * hy / (b.b - b.t));
                    if (work.shift && hx != 0 && hy != 0) {
                        float ratio = Math.abs(fx - 1) > Math.abs(fy - 1) ? fx : fy;
                        fx = fy = ratio;
                    }
                    layer.scale = factor(start.scale * fx);
                    layer.stretch = factor(start.stretch * fy * start.scale / layer.scale);
                    float anchorX = b.edge(false, 1 - hx), anchorY = b.edge(true, 1 - hy);
                    layer.x = limit(start.x + (rect.edge(false, 1) - anchorX) * (fx - 1) / screenScale);
                    layer.y = limit(start.y + (rect.t - anchorY) * (fy - 1) / screenScale);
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
            float delta = (target - box.edge(vertical, edge == 3 ? 0 : edge)) / screenScale;
            if (vertical) layer.y = limit(layer.y + delta);
            else layer.x = limit(layer.x + delta);
            cursor += box.edge(vertical, 2) - box.edge(vertical, 0) + gap;
        }
    }
}
