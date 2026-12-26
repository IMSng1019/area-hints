package areahint.titleeditor;

import areahint.titleeditor.TitleArtwork.Plane;

import java.awt.Polygon;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import static areahint.titleeditor.TitlePaintComposite.*;
import static areahint.titleeditor.TitlePaint.Tool.*;

/** 原稿草稿。一笔一次快照，像素按写入复制，取消不会把预览中的每个动作写进素材库。 */
final class TitlePaint {
    enum Tool { PENCIL, BRUSH, ERASE, PICK, FILL, GRADIENT, RECT, ELLIPSE, PEN, SELECT, WAND, LASSO, REPLACE, HEAL, CUTOUT, CLEAR }
    private final TitleMedia media;
    private final TitleArtwork initial;
    private Plane clipboard;
    private final Map<String, BufferedImage> edits = new HashMap<>();
    private final List<State> undo = new ArrayList<>(), redo = new ArrayList<>();
    private int serial;
    TitleArtwork art;
    TitlePaintComposite raster;
    int selected, frame, revision, activePath;
    TitleGradient ramp = new TitleGradient();
    int color = 0xffffce57, secondary = 0xff8b4819, size = 1, tolerance = 16;
    boolean symmetryX, symmetryY, mask;
    Tool tool = PENCIL;
    BitSet selection;
    private Stroke stroke;
    private State beforeInput;
    private int anchor = -1;

    private static final class State {
        final TitleArtwork art;
        final int selected, frame, path;
        State(TitleArtwork art, int selected, int frame, int path) {
            this.path = path;
            this.art = art;
            this.selected = selected;
            this.frame = frame;
        }
    }

    TitlePaint(TitleArtwork original, TitleMedia media) {
        this.media = media;
        art = original.copy();
        for (TitleArtwork old : art.history) {
            int index = old.layers.size() - 1;
            undo.add(new State(old, index, Math.max(0, old.layers.get(index).frame), 0));
        }
        art.history.clear();
        initial = art.copy();
        raster = new TitlePaintComposite(art, this::lookup);
        select(art.layers.size() - 1);
    }

    boolean dirty() { return !TitleArtwork.same(initial, art); }

    Plane plane() { return art.layers.get(selected); }
    TitlePath path() {
        activePath = Math.max(0, Math.min(activePath, plane().count() - 1));
        return plane().path(activePath);
    }
    BufferedImage preview(int frame) { return raster.image(raster.composite(art, frame)); }

    private BufferedImage lookup(String key) {
        return edits.containsKey(key) ? edits.get(key) : media.image(key);
    }

    private String edit(int[] pixels) {
        String id = ":" + ++serial;
        edits.put(id, raster.image(pixels));
        return id;
    }

    private String store(String key, Map<String, String> stored) throws IOException {
        if (!edits.containsKey(key)) return key;
        if (!stored.containsKey(key)) stored.put(key, media.store(edits.get(key)));
        return stored.get(key);
    }

    private TitleArtwork persist(TitleArtwork data, Map<String, String> stored) throws IOException {
        TitleArtwork result = data.copy();
        for (Plane p : result.layers) {
            p.source = store(p.source, stored);
            p.ink = store(p.ink, stored);
            p.mask = store(p.mask, stored);
        }
        return result;
    }

    TitleArtwork save() throws IOException {
        release();
        Map<String, String> stored = new HashMap<>();
        TitleArtwork data = persist(art, stored);
        for (int i = Math.max(0, undo.size() - TitleArtwork.MAX_HISTORY); i < undo.size(); i++)
            data.history.add(persist(undo.get(i).art, stored));
        return data;
    }

    private static void collect(Set<String> active, TitleArtwork art) {
        for (Plane p : art.layers) {
            active.add(p.source);
            active.add(p.ink);
            active.add(p.mask);
        }
    }

    // 历史最多保留 32 步。历史被裁掉后，不再持有仅由旧步骤引用的临时缓冲。
    private void trim() {
        if (undo.size() > 32) undo.remove(0);
        Set<String> live = new HashSet<>();
        collect(live, art);
        for (State item : undo) collect(live, item.art);
        for (State item : redo) collect(live, item.art);
        if (clipboard != null) {
            live.add(clipboard.source);
            live.add(clipboard.ink);
            live.add(clipboard.mask);
        }
        edits.keySet().retainAll(live);
    }

    private State snapshot() { return new State(art.copy(), selected, frame, activePath); }
    private void commit(State before) {
        if (TitleArtwork.same(before.art, art)) return;
        undo.add(before);
        redo.clear();
        trim();
        revision++;
    }

    void change(Runnable update) {
        release();
        State before = snapshot();
        update.run();
        commit(before);
    }

    // 输入值随打字即时预览，保持整个数字为一次历史。取消输入恢复原值后不占历史。
    void editValue(Runnable update) {
        if (beforeInput == null) beforeInput = snapshot();
        update.run();
        revision++;
    }

    void restore(boolean forward) {
        release();
        List<State> history = forward ? redo : undo;
        if (history.isEmpty()) return;
        State prior = history.remove(history.size() - 1);
        (forward ? undo : redo).add(snapshot());
        boolean keepMask = mask && !plane().adjustment && selected == prior.selected;
        art = prior.art;
        raster = new TitlePaintComposite(art, this::lookup);
        select(prior.selected);
        activePath = prior.path;
        if (keepMask) mask = true;
        if (plane().frame < 0) frame = prior.frame;
        revision++;
    }

    void clearSelection() {
        selection = null;
        anchor = -1;
    }

    void selectAll(boolean inverse) {
        anchor = -1;
        if (selection == null || !inverse) selection = new BitSet();
        selection.flip(0, art.width * art.height);
    }

    // 清除选区只修改本层蒙版，保留可替换原图、笔迹及路径，撤销时一次还原。
    void eraseSelection() {
        if (selection == null || selection.isEmpty()) return;
        change(() -> {
            int[] values = raster.read(plane().mask, -1);
            boolean changed = false;
            for (int i = selection.nextSetBit(0); i >= 0; i = selection.nextSetBit(i + 1)) {
                if (coverage(values[i]) != 0) changed = true;
                values[i] = 0xff000000;
            }
            if (changed) plane().mask = edit(values);
        });
    }

    // 剪贴板保存在本次绘画窗口内。选区采用本层局部坐标，透视和镜像后的副本仍在原来的位置。
    void copySelection(boolean cut) {
        if (selection != null && selection.isEmpty() || cut && selection == null) return;
        clipboard = plane().copy();
        if (selection != null) {
            int[] values = raster.read(clipboard.mask, -1);
            for (int i = 0; i < values.length; i++) if (!selection.get(i)) values[i] = 0xff000000;
            clipboard.mask = edit(values);
        }
        trim();
        if (cut) eraseSelection();
    }

    void paste() {
        if (clipboard == null || art.layers.size() >= TitleArtwork.MAX_LAYERS) return;
        change(() -> {
            Plane copy = clipboard.copy();
            copy.group = 0;
            if (copy.frame >= 0) copy.frame = frame;
            art.layers.add(selected + 1, copy);
            select(selected + 1);
        });
    }

    // 拖动图层时按初始坐标计算，不累加视口取整误差，也不改变其他帧独立层的位置。
    void translate(int dx, int dy, boolean dragging) {
        if (dx == 0 && dy == 0 && beforeInput == null) return;
        editValue(() -> {
            int group = plane().group;
            for (int i = 0; i < art.layers.size(); i++) {
                Plane item = art.layers.get(i), old = beforeInput.art.layers.get(i);
                if (i != selected && (group == 0 || item.group != group)) continue;
                item.x = TitleCanvas.limit(old.x + dx);
                item.y = TitleCanvas.limit(old.y + dy);
            }
        });
        if (!dragging) release();
    }

    void select(int index) {
        selected = index;
        activePath = 0;
        clearSelection();
        if (plane().frame >= 0) frame = plane().frame;
        mask = plane().adjustment;
        revision++;
    }

    void add(String id) {
        if (art.layers.size() == TitleArtwork.MAX_LAYERS) return;
        change(() -> {
            Plane p = new Plane();
            p.source = id;
            art.layers.add(selected + 1, p);
            select(selected + 1);
        });
    }

    void addFrame() {
        if (art.frames == TitleArtwork.MAX_FRAMES || art.layers.size() == TitleArtwork.MAX_LAYERS) return;
        change(() -> {
            Plane p = new Plane();
            p.frame = art.frames++;
            art.layers.add(p);
            select(art.layers.size() - 1);
        });
    }

    void chooseFrame(int index) {
        int shared = -1;
        for (int i = art.layers.size() - 1; i >= 0; i--) {
            if (art.layers.get(i).frame == index) {
                select(i);
                return;
            }
            if (shared < 0 && art.layers.get(i).frame == -1) shared = i;
        }
        if (shared >= 0) select(shared);
        frame = index;
        revision++;
    }

    void group(Consumer<Plane> update) {
        int group = plane().group;
        for (Plane p : art.layers) if (plane() == p || group > 0 && group == p.group) update.accept(p);
    }

    // 以原蒙版和选区的交集拆层，两边共享原始来源，选区外不会写入新像素。
    void split() {
        if (selection == null || selection.isEmpty() || art.layers.size() == TitleArtwork.MAX_LAYERS) return;
        change(() -> {
            Plane p = plane(), part = p.copy();
            int[] old = raster.read(p.mask, -1), next = old.clone();
            for (int i = 0; i < old.length; i++) {
                if (selection.get(i)) old[i] = 0xff000000;
                else next[i] = 0xff000000;
            }
            p.mask = edit(old);
            part.mask = edit(next);
            art.layers.add(selected + 1, part);
            select(selected + 1);
        });
    }

    // 两层必须能在独立画布合成，且不能改变上方剪贴图层所依赖的基底透明度。
    boolean canMerge() {
        if (selected == 0) return false;
        Plane bottom = art.layers.get(selected - 1), top = plane();
        if (top.path != null || bottom.path != null) return false;
        if (bottom.frame != top.frame || bottom.clip || bottom.adjustment || bottom.hidden || top.hidden) return false;
        if (selected > 1 && (bottom.blend != 0 || top.blend != 0 || top.adjustment)) return false;
        for (int i = selected + 1; i < art.layers.size(); i++) {
            Plane next = art.layers.get(i);
            if (next.clip) return false;
            if (!next.adjustment) break;
        }
        return true;
    }

    // 同类轮廓共同决定填充结果，一次栅格化只烘焙这一类的可见路径；隐藏项和运动路径保留可编辑性。
    void rasterize() {
        Plane plane = plane();
        TitlePath active = path();
        if (active == null || active.hidden || active.mode == TitlePath.Mode.MOTION) return;
        change(() -> {
            if (active.mode == TitlePath.Mode.MASK) plane.mask = edit(raster.mask(plane));
            else plane.ink = edit(raster.marks(plane, new int[art.width * art.height]));
            for (int i = plane.count() - 1; i >= 0; i--) {
                TitlePath item = plane.path(i);
                if (item.mode == active.mode && !item.hidden) plane.removePath(i);
            }
            activePath = 0;
        });
    }

    void merge() {
        if (!canMerge()) return;
        change(() -> {
            TitleArtwork pair = new TitleArtwork(art.width, art.height);
            pair.layers.add(art.layers.remove(selected - 1));
            pair.layers.add(art.layers.remove(selected - 1));
            Plane result = new Plane();
            result.frame = pair.layers.get(0).frame;
            result.source = edit(raster.composite(pair, Math.max(0, result.frame)));
            art.layers.add(selected - 1, result);
            select(selected - 1);
        });
    }

    void crop() {
        if (selection == null || selection.isEmpty()) return;
        change(() -> {
            int[] old = raster.read(plane().mask, -1);
            for (int i = 0; i < old.length; i++) if (!selection.get(i)) old[i] = 0xff000000;
            plane().mask = edit(old);
            clearSelection();
        });
    }

    void begin(int x, int y) { begin(x, y, false, false); }

    void begin(int x, int y, boolean add, boolean subtract) {
        release();
        if (tool == PICK) {
            // 合成取色按画布坐标，与当前图层的位移、缩放、选区完全无关。
            if (x >= 0 && x < art.width && y >= 0 && y < art.height)
                color = raster.composite(art, frame)[y * art.width + x];
            return;
        }
        Plane p = plane();
        int at = raster.new Mapping(p).source(x, y);
        if (at < 0) return;
        if (tool != PEN) anchor = -1;
        if (tool == CLEAR) { clearSelection(); return; }
        if (p.frame >= 0 && p.frame != frame) return;
        stroke = new Stroke(at, add, subtract);
        stroke.paint(at);
    }

    void move(int x, int y) {
        if (stroke == null) return;
        int at = stroke.mapping.source(x, y);
        if (at >= 0 && at != stroke.last) stroke.paint(at);
    }

    void cancelGesture() {
        State previous = stroke == null ? beforeInput : stroke.before;
        if (previous == null) return;
        if (stroke != null) selection = stroke.previousSelection;
        art = previous.art;
        selected = previous.selected;
        activePath = previous.path;
        frame = previous.frame;
        raster = new TitlePaintComposite(art, this::lookup);
        stroke = null;
        beforeInput = null;
        revision++;
        trim();
    }

    void release() {
        if (beforeInput != null) {
            commit(beforeInput);
            beforeInput = null;
        }
        if (stroke != null) {
            if (tool == PEN) anchor = stroke.last;
            stroke.finish();
            commit(stroke.before);
            stroke = null;
        }
    }

    private boolean similar(int a, int b) {
        if ((a >>> 24) == 0 && (b >>> 24) == 0) return true;
        for (int shift = 0; shift <= 24; shift += 8)
            if (Math.abs((a >>> shift & 255) - (b >>> shift & 255)) > tolerance) return false;
        return true;
    }

    // 广度优先只沿四邻域扩展，小画笔围成的对角边也不会漏色。
    private BitSet flood(int[] data, int first, boolean all) {
        int width = art.width;
        BitSet area = new BitSet(data.length);
        if (all) {
            for (int i = 0; i < data.length; i++) if (similar(data[i], data[first])) area.set(i);
            return area;
        }
        int[] queue = new int[data.length];
        int tail = 1;
        queue[0] = first;
        area.set(first);
        for (int head = 0; head < tail; head++) {
            int i = queue[head];
            for (int d = 0; d < 4; d++) {
                if (d == 0 && i % width == 0 || d == 1 && i % width == width - 1) continue;
                int j = i + (d == 0 ? -1 : d == 1 ? 1 : d == 2 ? -width : width);
                if (j < 0 || j >= data.length || area.get(j) || !similar(data[j], data[first])) continue;
                area.set(j);
                queue[tail++] = j;
            }
        }
        return area;
    }

    private final class Stroke {
        final Plane layer = plane();
        final int w = art.width, h = art.height;
        final State before = snapshot();
        final TitlePaintComposite.Mapping mapping = raster.new Mapping(layer);
        final boolean masking = mask || layer.adjustment || tool == CUTOUT;
        final int start;
        final int[] old, pixels, reference;
        final byte[] pressure;
        final BitSet erased = new BitSet();
        final String id;
        final Polygon lasso = new Polygon();
        final BitSet previousSelection = selection;
        final boolean add, subtract;
        int last;
        Stroke(int first, boolean add, boolean subtract) {
            this.add = add;
            this.subtract = subtract;
            last = start = first;
            old = raster.read(masking ? layer.mask : layer.ink, masking ? -1 : 0);
            pixels = old.clone();
            pressure = tool == BRUSH ? new byte[pixels.length] : null;
            reference = raster.raw(layer);
            id = ":" + ++serial;
        }

        private void dot(int x, int y, int argb, int strength) {
            if (x < 0 || y < 0 || x >= w || y >= h) return;
            int i = y * w + x;
            if (selection != null && !selection.get(i)) return;
            // 同一笔取最强的覆盖，镜像轴上的半透明笔迹不会被重复叠色或被边缘冲淡。
            if (pressure != null) {
                if ((pressure[i] & 255) >= strength) return;
                pressure[i] = (byte) strength;
            }
            if (masking) {
                int grey = tool == ERASE ? 255 : tool == GRADIENT ? argb & 255 : 0;
                pixels[i] = mix(old[i], 0xff000000 | grey * 0x10101, strength);
            } else if (tool == ERASE) {
                pixels[i] = 0;
                erased.set(i);
            } else {
                pixels[i] = over(old[i], alpha(argb, strength), 0);
            }
        }

        private void reflect(int x, int y, int argb, int strength) {
            dot(x, y, argb, strength);
            if (symmetryX) dot(w - 1 - x, y, argb, strength);
            if (symmetryY) dot(x, h - 1 - y, argb, strength);
            if (symmetryX && symmetryY) dot(w - 1 - x, h - 1 - y, argb, strength);
        }

        private int healed(int x, int y, int distance) {
            int r = 0, g = 0, b = 0, total = 0;
            for (int i = 0; i < 8; i++) {
                int u = x + distance * (i % 3 - 1);
                int v = y + distance * (i < 3 ? -1 : i < 6 ? 1 : 0);
                if (i == 7) u = x + distance;
                if (u < 0 || v < 0 || u >= w || v >= h) continue;
                int sample = reference[v * w + u];
                if ((sample >>> 24) == 0) continue;
                r += sample >>> 16 & 255;
                g += sample >>> 8 & 255;
                b += sample & 255;
                total++;
            }
            return total == 0 ? 0 : 0xff000000 | r / total << 16 | g / total << 8 | b / total;
        }

        private void stamp(int x, int y) {
            int radius = tool == BRUSH ? Math.max(1, size) : size - 1;
            int ink = tool == HEAL ? healed(x, y, radius + 1) : color;
            for (int v = -radius; v <= radius; v++) {
                for (int u = -radius; u <= radius; u++) {
                    int strength = 255;
                    if (tool == BRUSH) {
                        double d = Math.sqrt(u * u + v * v);
                        strength = (int) (255 * (1 - d / (radius + 1)));
                        if (strength <= 0) continue;
                    }
                    reflect(x + u, y + v, ink, strength);
                }
            }
        }

        private void segment(int ax, int ay, int bx, int by) {
            int steps = Math.max(1, Math.max(Math.abs(ax - bx), Math.abs(ay - by)));
            for (int i = 0; i <= steps; i++)
                stamp(ax + Math.round((bx - ax) * (float) i / steps), ay + Math.round((by - ay) * (float) i / steps));
        }

        private void flood(int at) {
            int[] source = masking && tool != CUTOUT ? old : reference;
            BitSet picked = TitlePaint.this.flood(source, at, tool == REPLACE);
            if (tool == WAND) selection = picked;
            else for (int i = picked.nextSetBit(0); i >= 0; i = picked.nextSetBit(i + 1))
                reflect(i % w, i / w, color, 255);
        }

        private void gradient(int a, int b, int x, int y) {
            int dx = x - a, dy = y - b, norm = Math.max(1, dx * dx + dy * dy);
            for (int v = 0; v < h; v++) for (int u = 0; u < w; u++) {
                int sx = symmetryX && (u < w / 2) != (a < w / 2) ? w - 1 - u : u;
                int sy = symmetryY && (v < h / 2) != (b < h / 2) ? h - 1 - v : v;
                int ratio = Math.max(0, Math.min(255, 255 * ((sx - a) * dx + (sy - b) * dy) / norm));
                if (masking && ramp.usesOpacity()) {
                    int at = ramp.position(ramp.projection(sx - a, sy - b, dx, dy));
                    dot(u, v, (int) Math.round(ramp.opacityAt(at) * 255), 255);
                } else if (ramp.used() && !masking) {
                    dot(u, v, ramp.sample(color, secondary, ramp.projection(sx - a, sy - b, dx, dy)), 255);
                } else dot(u, v, masking ? ratio : mix(color, secondary, ratio), 255);
            }
        }

        // 钢笔按下位置是控制点，松开位置是终点；连续单击也可绘制折线。
        private void pen(int a, int b, int x, int y) {
            if (anchor < 0) { segment(a, b, x, y); return; }
            int u = anchor % w, v = anchor / w, prevX = u, prevY = v;
            int n = Math.max(1, Math.abs(u - a) + Math.abs(v - b) + Math.abs(a - x) + Math.abs(b - y));
            for (int i = 1; i <= n; i++) {
                double t = i / (double) n, s = 1 - t;
                int nx = (int) Math.round(s * s * u + 2 * s * t * a + t * t * x);
                int ny = (int) Math.round(s * s * v + 2 * s * t * b + t * t * y);
                segment(prevX, prevY, nx, ny);
                prevX = nx;
                prevY = ny;
            }
        }

        // 扫描线只在每行计算一次边交点，避免长套索对画布上每个像素重新遍历整条路径。
        private void lasso(int x, int y) {
            if (lasso.npoints < 2048) lasso.addPoint(x, y);
            selection = new BitSet(pixels.length);
            int[] crossings = new int[lasso.npoints];
            for (int row = 0; row < h; row++) {
                int count = 0;
                for (int i = 0, j = lasso.npoints - 1; i < lasso.npoints; j = i++) {
                    int y0 = lasso.ypoints[j], y1 = lasso.ypoints[i];
                    if ((row < y0) == (row < y1)) continue;
                    int x0 = lasso.xpoints[j], x1 = lasso.xpoints[i];
                    double edge = x0 + (x1 - x0) * (row + .5 - y0) / (y1 - y0);
                    crossings[count++] = (int) Math.ceil(edge - .5);
                }
                Arrays.sort(crossings, 0, count);
                for (int i = 1; i < count; i += 2)
                    selection.set(row * w + crossings[i - 1], row * w + crossings[i]);
            }
        }

        void paint(int at) {
            int a = start % w, b = start / w, x = at % w, y = at / w;
            if (tool != PENCIL && tool != BRUSH && tool != ERASE && tool != HEAL)
                System.arraycopy(old, 0, pixels, 0, old.length);
            switch (tool) {
                case SELECT:
                    selection = new BitSet(pixels.length);
                    for (int v = Math.min(y, b); v <= Math.max(y, b); v++)
                        selection.set(v * w + Math.min(a, x), v * w + Math.max(a, x) + 1);
                    break;
                case LASSO: lasso(x, y); break;
                case FILL: case WAND: case REPLACE: case CUTOUT:
                    flood(at);
                    break;
                case GRADIENT: gradient(a, b, x, y); break;
                case RECT:
                    segment(a, b, a, y);
                    segment(x, b, x, y);
                    segment(a, b, x, b);
                    segment(a, y, x, y);
                    break;
                case ELLIPSE:
                    int steps = 8 * (Math.abs(a - x) + Math.abs(b - y) + 1);
                    for (int i = 0; i < steps; i++) {
                        double t = 2 * Math.PI * i / steps;
                        stamp((int) Math.round((a + x + (x - a) * Math.cos(t)) / 2),
                                (int) Math.round((b + y + (y - b) * Math.sin(t)) / 2));
                    }
                    break;
                case PEN: pen(a, b, x, y); break;
                default: segment(last % w, last / w, x, y);
            }
            last = at;
            if (tool == SELECT || tool == LASSO || tool == WAND) {
                // 每帧只与按下前的选区合并，拖回去时不会遗留途中扫过的矩形。
                if (previousSelection != null) {
                    if (add && subtract) selection.and(previousSelection);
                    else if (add) selection.or(previousSelection);
                    else if (subtract) {
                        BitSet remaining = (BitSet) previousSelection.clone();
                        remaining.andNot(selection);
                        selection = remaining;
                    }
                }
                return;
            }
            if (masking) layer.mask = id;
            else layer.ink = id;
            edits.put(id, raster.image(pixels));
            // 普通橡皮擦到导入的底图时，另存蒙版，不改写原始文件。
            if (!masking && tool == ERASE && (!layer.source.isEmpty()
                    || layer.has(TitlePath.Mode.DRAW))) {
                int[] opacity = raster.read(layer.mask, -1);
                for (int i = erased.nextSetBit(0); i >= 0; i = erased.nextSetBit(i + 1)) opacity[i] = 0xff000000;
                layer.mask = id + ":mask";
                edits.put(layer.mask, raster.image(opacity));
            }
            revision++;
        }
        void finish() {
            if (!edits.containsKey(id) || !Arrays.equals(old, pixels)) return;
            Plane previous = before.art.layers.get(selected);
            if (masking) layer.mask = previous.mask;
            else layer.ink = previous.ink;
            edits.remove(id);
            if (erased.isEmpty() && layer.mask.equals(id + ":mask")) {
                edits.remove(layer.mask);
                layer.mask = previous.mask;
            }
        }
    }
}
